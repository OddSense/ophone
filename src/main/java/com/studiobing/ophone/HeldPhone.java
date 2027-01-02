package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Draws the phone that's in a player's hand, see {@link Model}. It uses what the game draws players with, so shaders and other mods see nothing new. Where the
 * light catches the metal is worked out for each corner, which costs next to nothing.
 */
final class HeldPhone extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
    /** The same pictures in three sizes, because small things in a large picture would flicker far away. */
    private static final RenderLayer[] LAYERS = {layer("phone"), layer("phone_medium"), layer("phone_small")};
    /** Closer than this, small parts can be seen, in blocks. */
    private static final float SMALL = 14;

    private static RenderLayer layer(String name) {
        return layer(name, OPhone.id("textures/entity/" + name + ".png"));
    }

    static RenderLayer layer(String name, Identifier texture) {
        return RenderLayer.of("ophone_" + name, RenderSetup.builder(RenderPipelines.ENTITY_CUTOUT_NO_CULL)
            .texture("Sampler0", texture, () -> RenderSystem.getSamplerCache().get(FilterMode.LINEAR)).useLightmap().useOverlay().build());
    }

    /** The one for close up. */
    static RenderLayer large() {
        return LAYERS[0];
    }

    HeldPhone(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> of) {
        super(of);
    }

    @Override
    public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, PlayerEntityRenderState state, float limbAngle, float limbDistance) {
        Held held = state.getData(Held.KEY);
        // The phone is what takes the picture.
        if (held == null || state.invisible || state.getData(Reach.KEY) != null) return;
        matrices.push();
        getContextModel().getRootPart().applyTransform(matrices);
        ModelPart arm = getContextModel().getArm(held.arm()), head = getContextModel().getHead();
        // It stands on the hand and leans back toward the eyes, but not all the way, so others see more of it than its edge. Down is up in here.
        Vector3f base = new Vector3f(held.arm() == Arm.LEFT ? 1 : -1, 9.2F, -1.1F).rotate(new Quaternionf().rotationZYX(arm.roll, arm.yaw, arm.pitch)).add(arm.originX, arm.originY, arm.originZ);
        Vector3f eyes = new Vector3f(0, -4, -4).rotate(new Quaternionf().rotationZYX(0, head.yaw * 0.5F, 0)).add(head.originX, head.originY, head.originZ);
        Vector3f out = eyes.sub(base.x, base.y - 3, base.z).mul(0.4F, 0.55F, 1).normalize(), right = new Vector3f(0, -1, 0).cross(out).normalize(), up = new Vector3f(out).cross(right);
        Model model = Model.of(held.wear().what());
        base.fma(MathHelper.lerp(held.turn(), model.high, model.wide(held.open())) / 2, up).fma(model.deep / 2, out).div(16);
        // Turned for something wide, it's on its left side.
        matrices.multiplyPositionMatrix(new Matrix4f(right.x, right.y, right.z, 0, up.x, up.y, up.z, 0, out.x, out.y, out.z, 0, base.x, base.y, base.z, 1).rotateZ(held.turn() * MathHelper.HALF_PI).scale(1 / 16F));
        submit(matrices, queue, light, held.wear(), held.open(), held.lit(), OPhone.phone() == null ? null : held.mine() ? OPhone.phone().mirror : OPhone.phone().facades.of(held.who(), held.wear(), held.open()));
        matrices.pop();
    }

    /** @param on what's on its screen, or null for the usual home screen, which is also there until the other one is ready */
    static void submit(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, Wear wear, float open, boolean lit, @Nullable Lit on) {
        Vector3f at = matrices.peek().getPositionMatrix().getTranslation(new Vector3f());
        float far = at.length(), size = matrices.peek().getPositionMatrix().getScale(at).y * Model.of(wear.what()).high;
        // About how many pixels high it is on the screen.
        float pixels = MinecraftClient.getInstance().getWindow().getFramebufferHeight() * 0.72F * size / Math.max(far, 0.2F);
        int step = pixels > 330 ? 0 : pixels > 130 ? 1 : 2;
        boolean small = far < SMALL;
        RenderLayer live = on == null ? null : on.layer(step);
        queue.submitCustom(matrices, LAYERS[step], (entry, to) -> draw(entry.getPositionMatrix(), to, light, wear, open, lit, small, live == null, true));
        if (live != null) queue.submitCustom(matrices, live, (entry, to) -> draw(entry.getPositionMatrix(), to, light, wear, open, lit, small, true, false));
    }

    /**
     * @param open   how far it's open, from 0 to 1, for one that opens
     * @param screen whether to draw that
     * @param rest   and everything else. A screen alone is upside down, like everything the graphics chip draws.
     */
    static void draw(Matrix4f place, VertexConsumer to, int light, Wear wear, float open, boolean lit, boolean small, boolean screen, boolean rest) {
        Model model = Model.of(wear.what());
        Vector3f at = new Vector3f(), out = new Vector3f(), eye = new Vector3f();
        boolean folds = wear.what().folds();
        // Only one of its two screens is on.
        Model.Kind on = folds && open < 0.5F ? Model.Kind.COVER : Model.Kind.SCREEN;
        float closed = 1 - open, turn = closed * MathHelper.PI, cos = MathHelper.cos(turn), sin = MathHelper.sin(turn);
        for (Model.Side side : model.sides) {
            boolean picture = side.kind() == Model.Kind.SCREEN || side.kind() == Model.Kind.COVER, glows = side.kind() == on, flash = lit && side.kind() == Model.Kind.FLASH;
            if (glows ? !screen : !rest || side.small() && !small) continue;
            Model.Kind kind = picture && !glows ? Model.Kind.BLACK : side.kind();
            for (int i = 0; i < 4; i++) {
                float x = side.x()[i], y = side.y()[i], z = side.z()[i];
                at.set(x, y, z);
                out.set(side.outX()[i], side.outY()[i], side.outZ()[i]);
                if (folds) model.fold(at, out, side.moves(), closed, cos, sin);
                place.transformPosition(at);
                place.transformDirection(out).normalize();
                int tint = glows ? 0xFFFFFFFF : shine(kind, wear, x / model.wide, y / model.high, at, out, eye);
                float u = side.u()[i], v = side.v()[i];
                if (glows && rest) {
                    float[] one = model.others(side, i);
                    u = one[0];
                    v = one[1];
                } else if (glows) v = 1 - v;
                else if (picture) u = v = 0.9F;
                to.vertex(at.x, at.y, at.z).color(flash ? 0xFFFFFFFF : tint).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(glows || flash ? LightmapTextureManager.MAX_LIGHT_COORDINATE : light);
                // The screen has its own light, and it's as bright from every side.
                if (glows || flash) to.normal(0, 1, 0);
                else to.normal(out.x, out.y, out.z);
            }
        }
        if (folds && rest && closed > 0.02F) spine(model, place, to, light, wear, closed, turn);
    }

    /** What's around the hinge, which can only be seen while it isn't quite open: part of a circle from the back of one half to the back of the other. */
    private static void spine(Model model, Matrix4f place, VertexConsumer to, int light, Wear wear, float closed, float turn) {
        Vector3f at = new Vector3f(), out = new Vector3f(), eye = new Vector3f();
        float half = model.high / 2 - 0.02F;
        int steps = 8;
        for (int i = 0; i < steps; i++) for (int part = 0; part < 3; part++) {
            for (int corner = 0; corner < 4; corner++) {
                boolean second = corner == 1 || corner == 2;
                float angle = turn * (i + (second ? 1 : 0)) / steps, sin = MathHelper.sin(angle), cos = MathHelper.cos(angle);
                // The curve, and a lid on both of its ends.
                boolean low = corner > 1;
                float y = part == 0 ? low ? -half : half : part == 1 ? half : -half, in = part == 0 || !low ? 1 : 0;
                at.set(-model.bulge(closed) * sin * in, y, model.hinge - (model.hinge + model.back) * cos * in);
                if (part == 0) out.set(-sin, 0, -cos);
                else out.set(0, part == 1 ? 1 : -1, 0);
                model.shift(at, closed);
                place.transformPosition(at);
                place.transformDirection(out).normalize();
                to.vertex(at.x, at.y, at.z).color(shine(Model.Kind.METAL, wear, 0, y / model.high, at, out, eye)).texture(0.62F, 0.85F).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(out.x, out.y, out.z);
            }
        }
    }

    /** What the light does on each part: a streak of it wanders over polished metal when that's turned or looked at from somewhere else, and glass only has a little of it. */
    private static int shine(Model.Kind kind, Wear wear, float x, float y, Vector3f at, Vector3f out, Vector3f eye) {
        Finish.Coat coat = wear.finish().on(wear.what());
        boolean first = wear.what() == Handset.PRO_16 && wear.finish().plain();
        float gloss, bright = 1;
        int color;
        switch (kind) {
            case METAL -> {
                color = coat.metal();
                gloss = 1;
                if (!first) bright = 1.16F;
            }
            case CHROME -> {
                color = Canvas.mix(coat.metal(), 0xFFFFFF, 0.12F);
                bright = 1.22F;
                gloss = 1.35F;
            }
            case RING -> {
                color = coat.metal();
                gloss = 1;
                bright = 1.12F;
            }
            case LINE -> {
                color = Canvas.mix(coat.metal(), 0x8E8E93, 0.45F);
                bright = 0.72F;
                gloss = 0.3F;
            }
            case BACK -> {
                color = Canvas.mix(coat.back(), 0xFFFFFF, first ? 0.08F : 0);
                gloss = 0.13F;
                if (!first) bright = 1.34F;
            }
            case PLATE -> {
                color = Canvas.mix(coat.back(), 0xFFFFFF, first ? 0.12F : 0.05F);
                gloss = 0.4F;
                if (!first) bright = 1.36F;
            }
            case OTHER -> {
                color = coat.metal();
                gloss = 0.16F;
                bright = 1.3F;
            }
            case MARK -> {
                int back = coat.back();
                boolean pale = (back >> 8 & 255) > 90;
                color = Canvas.mix(back, pale ? 0 : 0xFFFFFF, pale ? 0.2F : 0.32F);
                gloss = 0.7F;
            }
            case FRONT -> {
                color = coat.front();
                bright = 1.34F;
                gloss = 0.12F;
            }
            case BLACK, SCREEN, COVER -> {
                color = 0x0C0C0E;
                gloss = 0.1F;
            }
            default -> {
                return 0xFFFFFFFF;
            }
        }
        eye.set(at).negate().normalize();
        float mirror = 2 * out.dot(eye), up = mirror * out.y - eye.y, side = mirror * out.x - eye.x + (mirror * out.z - eye.z) * 0.6F;
        float along = up * 2.4F + side * 1.3F + (y + x * 0.5F) * 1.5F, wave = MathHelper.sin(along * 2.2F);
        float white = Math.min(0.9F, 0.62F * gloss * (float) Math.pow(Math.max(0, wave), 7)), shade = bright * (0.8F + 0.16F * MathHelper.sin(along * 1.1F + 0.6F));
        return 0xFF000000 | part(color >> 16 & 255, shade, white) << 16 | part(color >> 8 & 255, shade, white) << 8 | part(color & 255, shade, white);
    }

    private static int part(int color, float shade, float white) {
        float dark = Math.min(255, color * shade);
        return Math.round(dark + (255 - dark) * white);
    }
}
