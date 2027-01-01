package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RawProjectionMatrix;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pictures of mobs, as the game itself draws them, so they follow the resource pack. Each is drawn once for every size that somebody looks at it in, and
 * kept until there are too many, like the pictures of items in {@link Wares}. The mob for that was never in the world, so nobody meets it.
 */
final class Creatures {
    private static final int[] SIZES = {48, 96, 160, 256, 400};
    private static final int MOST = 60;

    private record Key(String mob, boolean whole, int size) {
    }

    /** Without anything in it if the game couldn't draw it. */
    private static final class Picture {
        @Nullable GpuTexture color;
        @Nullable GpuTextureView view;

        void close() {
            if (view != null) view.close();
            if (color != null) color.close();
            view = null;
            color = null;
        }
    }

    private static final Map<Key, Picture> ALL = new LinkedHashMap<>(32, 0.75F, true);
    /** What's no longer needed, but might still be on its way to the window in this frame. */
    private static final List<Picture> OLD = new ArrayList<>();
    private static final Map<String, Thing.Mood> MOODS = new HashMap<>();
    private static @Nullable RawProjectionMatrix lens;
    private static @Nullable Object models;
    private static long swept;

    private Creatures() {
    }

    private static @Nullable Entity make(String mob) {
        ClientWorld world = MinecraftClient.getInstance().world;
        Identifier id = Identifier.tryParse(mob);
        if (world == null || id == null || !Registries.ENTITY_TYPE.containsId(id)) return null;
        try {
            return Registries.ENTITY_TYPE.get(id).create(world, SpawnReason.LOAD);
        } catch (RuntimeException e) {
            OPhone.LOG.debug("oPhone can't look at {}", mob, e);
            return null;
        }
    }

    /** What to expect from one. */
    static Thing.Mood mood(String mob) {
        Thing.Mood known = MOODS.get(mob);
        if (known != null) return known;
        Entity one = make(mob);
        if (one == null) return Thing.Mood.FRIENDLY;
        Thing.Mood mood = Thing.mood(one);
        MOODS.put(mob, mood);
        return mood;
    }

    /** @param whole all of it, or only its face, which is better for something small. @return whether there's a picture of it */
    static boolean draw(Canvas c, String mob, float x, float y, float size, boolean whole) {
        GpuTextureView view = of(mob, whole, size * c.paint.scale() * 1.3F);
        if (view == null) return false;
        c.cut(view, x, y, size);
        return true;
    }

    private static @Nullable GpuTextureView of(String mob, boolean whole, float size) {
        long now = Util.getMeasuringTimeMs();
        sweep(now);
        int wide = SIZES[SIZES.length - 1];
        for (int i = SIZES.length - 1; i >= 0 && SIZES[i] >= size * 0.98F; i--) wide = SIZES[i];
        Key key = new Key(mob, whole, wide);
        Picture picture = ALL.get(key);
        if (picture != null) return picture.view;
        Entity one = make(mob);
        // Without a world there's none to look at, but there may be one later.
        if (one == null) return null;
        ALL.put(key, picture = new Picture());
        try {
            paint(picture, one, mob, whole, wide);
        } catch (RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't draw {}", mob, e);
            picture.close();
        }
        return picture.view;
    }

    private static void sweep(long now) {
        // Resource packs have changed.
        Object models = MinecraftClient.getInstance().getBakedModelManager().getMissingModel();
        if (models != Creatures.models) {
            OLD.addAll(ALL.values());
            ALL.clear();
            Creatures.models = models;
            swept = now;
        }
        while (ALL.size() > MOST) {
            var first = ALL.entrySet().iterator();
            OLD.add(first.next().getValue());
            first.remove();
            swept = now;
        }
        if (!OLD.isEmpty() && now - swept > 2000) {
            OLD.forEach(Picture::close);
            OLD.clear();
        }
    }

    /** For those whose looks have little to do with how much room they take: how much of the world fits into the picture, and how high its middle is. */
    private static final Map<String, float[]> WHOLE = Map.ofEntries(Map.entry("ender_dragon", new float[]{13, 2.2F}), Map.entry("ghast", new float[]{6.6F, 1.5F}), Map.entry("happy_ghast", new float[]{6, 1.9F}), Map.entry("squid", new float[]{2.1F, 0.15F}),
        Map.entry("glow_squid", new float[]{2.1F, 0.15F}), Map.entry("nautilus", new float[]{1.9F, 0.55F}), Map.entry("zombie_nautilus", new float[]{1.9F, 0.55F}), Map.entry("tadpole", new float[]{0.75F, 0.14F}), Map.entry("armadillo", new float[]{1.15F, 0.35F}),
        Map.entry("chicken", new float[]{1.35F, 0.5F}), Map.entry("horse", new float[]{2.7F, 1.05F}), Map.entry("skeleton_horse", new float[]{2.7F, 1.05F}), Map.entry("goat", new float[]{2.1F, 0.85F}), Map.entry("mooshroom", new float[]{2.3F, 0.95F}),
        Map.entry("llama", new float[]{2.75F, 1.05F}), Map.entry("trader_llama", new float[]{2.75F, 1.05F}), Map.entry("copper_golem", new float[]{1.6F, 0.66F}), Map.entry("husk", new float[]{2.6F, 1.05F}));
    /** The same for a face that isn't where the eyes are. */
    private static final Map<String, float[]> FACES = Map.of("warden", new float[]{2.3F, 2.2F}, "breeze", new float[]{1.1F, 1.25F}, "wither", new float[]{3.2F, 2.4F}, "creaking", new float[]{1.9F, 2.05F}, "copper_golem", new float[]{0.95F, 0.72F});

    /** Somebody who stands upright is known by their face, and everybody else by all of them. */
    private static float[] fits(String mob, Entity one, boolean whole) {
        float tall = one.getHeight(), wide = one.getWidth();
        boolean upright = tall > wide * 1.9F;
        if (!whole && FACES.containsKey(mob)) return FACES.get(mob);
        if (!whole && upright) return new float[]{Math.max(0.6F, wide * 1.3F), one.getStandingEyeHeight()};
        if (WHOLE.containsKey(mob)) return WHOLE.get(mob);
        return upright ? new float[]{Math.max(tall * 1.2F, wide * 1.6F), tall / 2} : new float[]{Math.max(tall * 1.45F, wide * 1.95F), tall * 0.53F};
    }

    private static void paint(Picture to, Entity one, String mob, boolean whole, int size) {
        MinecraftClient client = MinecraftClient.getInstance();
        one.setPos(0, 0, 0);
        one.lastRenderX = one.lastRenderY = one.lastRenderZ = 0;
        one.age = 20;
        // They look past whoever looks at them, as somebody on a photo does.
        float turn = whole ? 30 : 22;
        one.setYaw(turn);
        one.lastYaw = turn;
        if (one instanceof LivingEntity living) living.bodyYaw = living.lastBodyYaw = living.headYaw = living.lastHeadYaw = turn;
        // A dragon follows its own path, and faces the other way.
        if (one instanceof EnderDragonEntity dragon) for (int i = 0; i < 64; i++) dragon.frameTracker.tick(0, turn + 180);
        EntityRenderState state = client.getEntityRenderDispatcher().getAndUpdateRenderState(one, 1);
        state.displayName = null;
        state.shadowPieces.clear();
        state.outlineColor = EntityRenderState.NO_OUTLINE;
        state.light = LightmapTextureManager.MAX_LIGHT_COORDINATE;
        state.x = state.y = state.z = 0;

        float[] fits = fits(mob, one, whole);
        // From far away with a long lens, so nothing's bent, and from a little above.
        float room = fits[0], far = room * 4 + one.getWidth() * 2, down = whole ? 0.2F : 0.1F;
        Vector3f eye = new Vector3f(0, fits[1] + far * down, far), look = new Vector3f(0, -down, -1).normalize();
        Matrix4f way = new Matrix4f().lookAlong(look, new Vector3f(0, 1, 0)), through = new Matrix4f().setPerspective((float) (2 * Math.atan(room / 2 / far)), 1, 0.05F, far * 3);

        var device = RenderSystem.getDevice();
        to.color = device.createTexture("oPhone mob", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, TextureFormat.RGBA8, size, size, 1, 1);
        to.view = device.createTextureView(to.color);
        GpuTexture depth = device.createTexture("oPhone mob depth", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST, TextureFormat.DEPTH32, size, size, 1, 1);
        GpuTextureView deep = device.createTextureView(depth);
        if (lens == null) lens = new RawProjectionMatrix("oPhone mobs");
        var stack = RenderSystem.getModelViewStack();
        GpuBufferSlice fogBefore = RenderSystem.getShaderFog(), lightsBefore = RenderSystem.getShaderLights();
        GpuTextureView colorBefore = RenderSystem.outputColorTextureOverride, depthBefore = RenderSystem.outputDepthTextureOverride;
        RenderSystem.backupProjectionMatrix();
        stack.pushMatrix();
        try {
            device.createCommandEncoder().clearColorAndDepthTextures(to.color, 0, depth, 1);
            RenderSystem.setProjectionMatrix(lens.set(through), ProjectionType.PERSPECTIVE);
            stack.set(way);
            RenderSystem.outputColorTextureOverride = to.view;
            RenderSystem.outputDepthTextureOverride = deep;
            RenderSystem.setShaderFog(Wares.clear());
            client.gameRenderer.getDiffuseLighting().setShaderLights(DiffuseLighting.Type.LEVEL);
            var dispatcher = client.gameRenderer.getEntityRenderDispatcher();
            CameraRenderState camera = new CameraRenderState();
            camera.pos = camera.entityPos = new Vec3d(eye.x, eye.y, eye.z);
            camera.initialized = true;
            camera.orientation = way.getNormalizedRotation(new Quaternionf()).conjugate();
            client.getEntityRenderDispatcher().render(state, camera, -eye.x, -eye.y, -eye.z, new MatrixStack(), dispatcher.getQueue());
            dispatcher.render();
            client.getBufferBuilders().getEntityVertexConsumers().draw();
        } finally {
            RenderSystem.outputColorTextureOverride = colorBefore;
            RenderSystem.outputDepthTextureOverride = depthBefore;
            stack.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.setShaderFog(fogBefore);
            if (lightsBefore != null) RenderSystem.setShaderLights(lightsBefore);
            deep.close();
            depth.close();
        }
    }
}
