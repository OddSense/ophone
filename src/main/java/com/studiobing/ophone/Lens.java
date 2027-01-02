package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.DynamicUniforms;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.BlockRenderLayer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RawProjectionMatrix;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.fog.FogRenderer;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Util;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.attribute.EnvironmentAttributes;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/** A phone's camera: what somebody looks like from their own hand, or what's in front of them, in a picture of its own. */
final class Lens {
    /** How much fits next to each other, one block away: a player from arm to arm. */
    private static final float WIDE = 0.52F;
    private static final float ARM = Reach.FAR, NEAR = 0.05F;
    /** Others that are farther away than this aren't in the picture. */
    private static final float OTHERS = 40;
    private static final int MOST = 40;
    /** Not more pictures than this many milliseconds apart. */
    private static final int PACE = 30;

    private final Scenery scenery;
    private final RawProjectionMatrix projection = new RawProjectionMatrix("oPhone camera");
    private final BufferAllocator memory = new BufferAllocator(16 * 1024);
    private final GpuBuffer fog = RenderSystem.getDevice().createBuffer(() -> "oPhone camera fog", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, FogRenderer.FOG_UBO_SIZE);
    private @Nullable GpuTexture color, depth;
    private @Nullable GpuTextureView colorView, depthView;
    private long last, lastTurn;
    private @Nullable Object seen;
    /** Where the camera is, which follows the player a little late like a real hand. */
    private float yaw, pitch;
    /** How much of the arm's length there's room for, which is less in front of a wall. */
    private float room = 1;
    /** How the last picture was made, for whatever comes on top of it. */
    Vec3d eye = Vec3d.ZERO;
    Matrix4f turned = new Matrix4f(), through = new Matrix4f();
    /** Who was in it, by their numbers in the world, to draw one of them once more. */
    final java.util.Map<Integer, EntityRenderState> who = new java.util.HashMap<>();

    Lens(Scenery scenery) {
        this.scenery = scenery;
    }

    /** What it saw last. It's upside down, like everything the graphics chip draws. */
    @Nullable GpuTextureView view() {
        return colorView;
    }

    @Nullable GpuTextureView depth() {
        return depthView;
    }

    @Nullable GpuTexture picture() {
        return color;
    }

    // ---------------------------------------------------------------- what's in the picture

    /** Films a player from their own hand, or what they see. */
    void film(AbstractClientPlayerEntity who, boolean front, int width, int height) {
        film(who, front, width, height, 1);
    }

    /** @param zoom how many times larger everything is, or less than 1 for more of it */
    void film(AbstractClientPlayerEntity who, boolean front, int width, int height, float zoom) {
        long now = Util.getMeasuringTimeMs();
        if (!ready(now, who.getUuid() + (front ? "front" : "back"), width, height)) return;
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        if (world == null) return;
        Awake.filmed(who);
        float part = client.getRenderTickCounter().getTickProgress(true);
        float headYaw = MathHelper.lerpAngleDegrees(part, who.lastHeadYaw, who.headYaw), headPitch = who.getLerpedPitch(part);
        long since = lastTurn == 0 ? Integer.MAX_VALUE : now - lastTurn;
        follow(now, headYaw, front ? headPitch * 0.55F : headPitch);
        Vec3d feet = new Vec3d(MathHelper.lerp(part, who.lastRenderX, who.getX()), MathHelper.lerp(part, who.lastRenderY, who.getY()), MathHelper.lerp(part, who.lastRenderZ, who.getZ()));
        Vec3d eyes = feet.add(0, who.getStandingEyeHeight(), 0);
        Vector3f way = way(yaw, pitch), look = front ? new Vector3f(way).negate() : way;
        float far = front ? ARM * who.getScale() : 0.25F;
        // A little above the eyes, like everybody holds it.
        Vector3f off = new Vector3f(way).mul(far).add(0, front ? 0.06F : 0, 0);
        Vec3d at = eyes.add(off.x, off.y, off.z);
        HitResult wall = world.raycast(new RaycastContext(eyes, at, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, who));
        float most = wall.getType() == HitResult.Type.MISS ? 1 : (float) Math.min(1, 0.85 * wall.getPos().distanceTo(eyes) / at.distanceTo(eyes));
        // Never in the wall, but back from it slowly, or the picture would jump with every block that somebody walks past.
        room = most < room ? most : room + (most - room) * (1 - (float) Math.exp(-since / 260F));
        at = eyes.lerp(at, room);
        Vector3f aim = front ? new Vector3f((float) (eyes.x - at.x), (float) (eyes.y - 0.1 - at.y), (float) (eyes.z - at.z)).normalize() : look;

        List<EntityRenderState> all = new ArrayList<>();
        this.who.clear();
        for (Entity one : world.getEntities()) {
            if (one == who && !front || one.isInvisible() || one.squaredDistanceTo(at) > OTHERS * OTHERS || all.size() > MOST) continue;
            if (one != who && one instanceof LivingEntity == false && one.squaredDistanceTo(at) > OTHERS * OTHERS / 4) continue;
            if (one == who) continue;
            if (one instanceof LivingEntity living) Awake.filmed(living);
            EntityRenderState state = state(client, one, part);
            all.add(state);
            this.who.put(one.getId(), state);
        }
        if (front && !who.isSpectator()) {
            EntityRenderState state = state(client, who, part);
            if (state instanceof PlayerEntityRenderState player) hold(player, new Vector3f((float) (at.x - feet.x), (float) (at.y - feet.y), (float) (at.z - feet.z)), aim);
            all.add(state);
            this.who.put(who.getId(), state);
        }
        draw(world, at, aim, all, width, height, zoom);
    }

    /** Somebody who's too far away to know what's around them. There's only the sky behind them. */
    void pretend(SkinTextures skin, String name, int width, int height) {
        long now = Util.getMeasuringTimeMs();
        if (!ready(now, name, width, height)) return;
        PlayerEntityRenderState state = new PlayerEntityRenderState();
        state.entityType = EntityType.PLAYER;
        state.skinTextures = skin;
        state.width = 0.6F;
        state.height = 1.8F;
        state.standingEyeHeight = 1.62F;
        state.age = now / 50F % 100_000;
        // Nobody holds completely still.
        float time = now / 1000F;
        state.relativeHeadYaw = MathHelper.sin(time * 0.43F) * 7 + MathHelper.sin(time * 1.1F) * 2;
        state.pitch = MathHelper.sin(time * 0.61F) * 4;
        state.light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        Vector3f way = way(0, 0), at = new Vector3f(way).mul(ARM).add(0, 1.62F + 0.06F, 0), aim = new Vector3f(way).negate().sub(0, 0.11F, 0).normalize();
        hold(state, at, aim);
        draw(null, new Vec3d(at.x, at.y, at.z), aim, List.of(state), width, height, 1);
    }

    static EntityRenderState state(MinecraftClient client, Entity one, float part) {
        EntityRenderState state = client.getEntityRenderDispatcher().getAndUpdateRenderState(one, part);
        // Names belong on the screen, and shadows would need the ground to be there.
        state.displayName = null;
        state.shadowPieces.clear();
        state.outlineColor = EntityRenderState.NO_OUTLINE;
        if (state instanceof PlayerEntityRenderState player) player.playerName = null;
        return state;
    }

    /** Puts the phone in their hand. */
    private static void hold(PlayerEntityRenderState state, Vector3f camera, Vector3f look) {
        Reach.face(state);
        Arm arm = state.mainArm.getOpposite();
        state.setData(Reach.KEY, Reach.toward(arm, camera, look));
        state.setData(Held.KEY, null);
        if (arm == Arm.LEFT) {
            state.leftHandItemState.clear();
            state.leftHandItem = ItemStack.EMPTY;
            state.leftArmPose = BipedEntityModel.ArmPose.EMPTY;
        } else {
            state.rightHandItemState.clear();
            state.rightHandItem = ItemStack.EMPTY;
            state.rightArmPose = BipedEntityModel.ArmPose.EMPTY;
        }
        // The screen lights up their face.
        int block = LightmapTextureManager.getBlockLightCoordinates(state.light), sky = LightmapTextureManager.getSkyLightCoordinates(state.light);
        state.light = LightmapTextureManager.pack(Math.max(block, 9), sky);
    }

    private static Vector3f way(float yaw, float pitch) {
        float a = yaw * MathHelper.RADIANS_PER_DEGREE, b = pitch * MathHelper.RADIANS_PER_DEGREE;
        return new Vector3f(-MathHelper.sin(a) * MathHelper.cos(b), -MathHelper.sin(b), MathHelper.cos(a) * MathHelper.cos(b));
    }

    private void follow(long now, float toYaw, float toPitch) {
        float off = MathHelper.wrapDegrees(toYaw - yaw), much = 1 - (float) Math.exp(-Math.min(now - lastTurn, 1000) / 110F);
        lastTurn = now;
        yaw += off * (Math.abs(off) > 100 ? 1 : much);
        pitch += (toPitch - pitch) * much;
    }

    // ---------------------------------------------------------------- drawing it

    /** @return whether it's time for the next one */
    private boolean ready(long now, Object what, int width, int height) {
        boolean other = !what.equals(seen) || color == null || color.getWidth(0) != width || color.getHeight(0) != height;
        if (!other && now - last < PACE) return false;
        if (!what.equals(seen)) lastTurn = 0;
        seen = what;
        last = now;
        if (color != null && (color.getWidth(0) != width || color.getHeight(0) != height)) close();
        if (color == null) {
            var device = RenderSystem.getDevice();
            color = device.createTexture("oPhone camera", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST, TextureFormat.RGBA8, width, height, 1, 1);
            depth = device.createTexture("oPhone camera depth", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, TextureFormat.DEPTH32, width, height, 1, 1);
            colorView = device.createTextureView(color);
            depthView = device.createTextureView(depth);
        }
        return true;
    }

    void away() {
        close();
        projection.close();
        fog.close();
        memory.close();
    }

    private void close() {
        for (AutoCloseable one : new AutoCloseable[]{colorView, depthView, color, depth}) {
            try {
                if (one != null) one.close();
            } catch (Exception e) {
                OPhone.LOG.warn("oPhone couldn't put its camera away", e);
            }
        }
        color = depth = null;
        colorView = depthView = null;
    }

    private void draw(@Nullable ClientWorld world, Vec3d at, Vector3f look, List<EntityRenderState> all, int width, int height, float zoom) {
        // Something as wide as high would only show a face.
        float shape = (float) width / height, tall = (float) (2 * Math.atan(WIDE / Math.min(shape, 0.8F) / zoom));
        Matrix4f turn = new Matrix4f().lookAlong(look, new Vector3f(0, 1, 0)), lens = new Matrix4f().setPerspective(tall, shape, NEAR, Scenery.FAR * 2);
        eye = at;
        turned = turn;
        through = lens;
        int up = 0xFF5C8FE8, across = 0xFFC3DAFA;
        boolean open = world == null || world.getDimension().hasSkyLight();
        if (world != null) {
            var attributes = world.getEnvironmentAttributes();
            across = 0xFF000000 | attributes.getAttributeValue(EnvironmentAttributes.FOG_COLOR_VISUAL, at);
            up = open ? 0xFF000000 | attributes.getAttributeValue(EnvironmentAttributes.SKY_COLOR_VISUAL, at) : across;
        }

        var stack = RenderSystem.getModelViewStack();
        GpuBufferSlice fogBefore = RenderSystem.getShaderFog(), lightsBefore = RenderSystem.getShaderLights();
        GpuTextureView colorBefore = RenderSystem.outputColorTextureOverride, depthBefore = RenderSystem.outputDepthTextureOverride;
        RenderSystem.backupProjectionMatrix();
        stack.pushMatrix();
        try {
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(color, across, depth, 1);
            RenderSystem.setProjectionMatrix(projection.set(lens), ProjectionType.PERSPECTIVE);
            stack.set(turn);
            RenderSystem.outputColorTextureOverride = colorView;
            RenderSystem.outputDepthTextureOverride = depthView;
            sky(up, across, open);
            RenderSystem.getDevice().createCommandEncoder().clearDepthTexture(depth, 1);
            fog(across, world != null);
            List<Scenery.Section> sections = world == null ? List.of() : scenery.seen(world, at, new FrustumIntersection(new Matrix4f(lens).mul(turn)));
            blocks(sections, at, turn, false);
            everybody(all, sections, at, turn);
            blocks(sections, at, turn, true);
        } finally {
            RenderSystem.outputColorTextureOverride = colorBefore;
            RenderSystem.outputDepthTextureOverride = depthBefore;
            stack.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.setShaderFog(fogBefore);
            if (lightsBefore != null) RenderSystem.setShaderLights(lightsBefore);
        }
    }

    /** From the ground up: how high, in degrees, and how much of the sky's color is there. */
    private static final float[][] SKY = {{-90, 0}, {-4, 0}, {4, 0.05F}, {14, 0.4F}, {32, 0.85F}, {60, 1}, {90, 1}};

    private void sky(int up, int across, boolean open) {
        BufferBuilder corners = new BufferBuilder(memory, VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        int sides = 12;
        for (int i = 0; i + 1 < SKY.length; i++) {
            float low = SKY[i][0] * MathHelper.RADIANS_PER_DEGREE, high = SKY[i + 1][0] * MathHelper.RADIANS_PER_DEGREE;
            int below = Canvas.mix(across, up, open ? SKY[i][1] : 0), above = Canvas.mix(across, up, open ? SKY[i + 1][1] : 0);
            for (int j = 0; j < sides; j++) {
                float a = j * MathHelper.TAU / sides, b = (j + 1) * MathHelper.TAU / sides;
                // Only seen from the inside.
                dot(corners, a, low, below);
                dot(corners, a, high, above);
                dot(corners, b, high, above);
                dot(corners, b, low, below);
            }
        }
        try (var made = corners.end()) {
            var device = RenderSystem.getDevice();
            GpuBuffer buffer = VertexFormats.POSITION_COLOR.uploadImmediateVertexBuffer(made.getBuffer());
            GpuBufferSlice where = RenderSystem.getDynamicUniforms().write(RenderSystem.getModelViewMatrix(), new Vector4f(1), new Vector3f(), new Matrix4f());
            var order = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
            int count = made.getDrawParameters().indexCount();
            GpuBuffer indices = order.getIndexBuffer(count);
            try (RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "oPhone camera sky", colorView, OptionalInt.empty(), depthView, OptionalDouble.empty())) {
                pass.setPipeline(RenderPipelines.GUI);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", where);
                pass.setVertexBuffer(0, buffer);
                pass.setIndexBuffer(indices, order.getIndexType());
                pass.drawIndexed(0, 0, count, 1);
            }
        }
    }

    private static void dot(BufferBuilder corners, float around, float high, int color) {
        float out = MathHelper.cos(high) * 20;
        corners.vertex(MathHelper.sin(around) * out, MathHelper.sin(high) * 20, MathHelper.cos(around) * out).color(color);
    }

    /** What's far away fades into the sky, so nobody sees where the blocks end. */
    private void fog(int color, boolean any) {
        float start = any ? Scenery.FAR * 0.6F : Float.MAX_VALUE, end = any ? Scenery.FAR : Float.MAX_VALUE;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var data = Std140Builder.onStack(stack, FogRenderer.FOG_UBO_SIZE).putVec4((color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, 1)
                .putFloat(start).putFloat(end).putFloat(start).putFloat(end).putFloat(end).putFloat(end).get();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(fog.slice(), data);
        }
        RenderSystem.setShaderFog(fog.slice());
    }

    private static final BlockRenderLayer[] SOLID = {BlockRenderLayer.SOLID, BlockRenderLayer.CUTOUT}, CLEAR = {BlockRenderLayer.TRANSLUCENT, BlockRenderLayer.TRIPWIRE};

    private static RenderPipeline pipeline(BlockRenderLayer layer) {
        return switch (layer) {
            case SOLID -> RenderPipelines.SOLID_BLOCK;
            case CUTOUT -> RenderPipelines.CUTOUT_BLOCK;
            // The one for moving water and glass ignores where a section is.
            case TRANSLUCENT, TRIPWIRE -> RenderPipelines.TRIPWIRE_BLOCK;
        };
    }

    private void blocks(List<Scenery.Section> sections, Vec3d at, Matrix4f turn, boolean clear) {
        BlockRenderLayer[] layers = clear ? CLEAR : SOLID;
        List<Scenery.Section> all = new ArrayList<>();
        int most = 0;
        for (Scenery.Section section : sections) {
            boolean any = false;
            for (BlockRenderLayer layer : layers) {
                Scenery.Part part = section.parts.get(layer);
                if (part == null) continue;
                any = true;
                most = Math.max(most, part.count());
            }
            if (any) all.add(section);
        }
        if (all.isEmpty()) return;
        // What can be seen through needs what's behind it to be there first.
        if (clear) java.util.Collections.reverse(all);
        var places = new DynamicUniforms.TransformsValue[all.size()];
        for (int i = 0; i < places.length; i++) {
            Scenery.Section section = all.get(i);
            places[i] = new DynamicUniforms.TransformsValue(turn, new Vector4f(1), new Vector3f((float) (section.x * 16 - at.x), (float) (section.y * 16 - at.y), (float) (section.z * 16 - at.z)), new Matrix4f());
        }
        GpuBufferSlice[] slices = RenderSystem.getDynamicUniforms().writeTransforms(places);
        var order = RenderSystem.getSequentialBuffer(VertexFormat.DrawMode.QUADS);
        GpuBuffer indices = order.getIndexBuffer(most);
        MinecraftClient client = MinecraftClient.getInstance();
        GpuTextureView atlas = client.getTextureManager().getTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE).getGlTextureView(), light = client.gameRenderer.getLightmapTextureManager().getGlTextureView();
        var samplers = RenderSystem.getSamplerCache();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "oPhone camera blocks", colorView, OptionalInt.empty(), depthView, OptionalDouble.empty())) {
            for (BlockRenderLayer layer : layers) {
                pass.setPipeline(pipeline(layer));
                RenderSystem.bindDefaultUniforms(pass);
                pass.bindTexture("Sampler0", atlas, samplers.get(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.NEAREST, true));
                pass.bindTexture("Sampler2", light, samplers.get(FilterMode.LINEAR));
                pass.setIndexBuffer(indices, order.getIndexType());
                for (int i = 0; i < all.size(); i++) {
                    Scenery.Part part = all.get(i).parts.get(layer);
                    if (part == null) continue;
                    pass.setUniform("DynamicTransforms", slices[i]);
                    pass.setVertexBuffer(0, part.corners());
                    pass.drawIndexed(0, 0, part.count(), 1);
                }
            }
        }
    }

    /** Only them, and nothing else of the world. */
    static void everybody(List<EntityRenderState> all, List<Scenery.Section> sections, Vec3d at, Matrix4f turn) {
        MinecraftClient client = MinecraftClient.getInstance();
        client.gameRenderer.getDiffuseLighting().setShaderLights(DiffuseLighting.Type.LEVEL);
        var dispatcher = client.gameRenderer.getEntityRenderDispatcher();
        CameraRenderState camera = new CameraRenderState();
        camera.pos = at;
        camera.entityPos = at;
        camera.initialized = true;
        camera.orientation = turn.getNormalizedRotation(new Quaternionf()).conjugate();
        MatrixStack matrices = new MatrixStack();
        for (EntityRenderState state : all) {
            client.getEntityRenderDispatcher().render(state, camera, state.x - at.x, state.y - at.y, state.z - at.z, matrices, dispatcher.getQueue());
        }
        var things = client.getBlockEntityRenderDispatcher();
        float part = client.getRenderTickCounter().getTickProgress(true);
        for (Scenery.Section section : sections) {
            for (BlockEntity thing : section.things) {
                if (thing.isRemoved()) continue;
                var state = things.getRenderState(thing, part, null);
                if (state == null) continue;
                matrices.push();
                matrices.translate(thing.getPos().getX() - at.x, thing.getPos().getY() - at.y, thing.getPos().getZ() - at.z);
                things.render(state, matrices, dispatcher.getQueue(), camera);
                matrices.pop();
            }
        }
        dispatcher.render();
        client.getBufferBuilders().getEntityVertexConsumers().draw();
    }
}
