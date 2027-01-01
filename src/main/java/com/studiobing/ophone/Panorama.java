package com.studiobing.ophone;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImage;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Arrays;
import java.util.OptionalInt;
import java.util.function.Consumer;

/**
 * A photo that goes around the camera. A phone has to guess how its pictures fit together, but the game knows exactly which way it was looking, so every pixel
 * goes right where it belongs: on a cylinder around the camera, which is unrolled in the end. Every picture only adds the thin part from its middle that
 * nobody has seen yet, where it's the sharpest and isn't bent.
 *
 * <p>Angles go to the right, in radians, like the ones of the game. Up is how high something is for each block that it's away, so straight up doesn't exist.
 */
final class Panorama implements AutoCloseable {
    private static final RenderPipeline STRIP = RenderPipeline.builder().withLocation(OPhone.id("pipeline/panorama")).withVertexShader("core/screenquad").withFragmentShader(OPhone.id("core/panorama"))
        .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER).withSampler("Sampler0").withBlend(BlendFunction.TRANSLUCENT).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
        .withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES).build();
    private static final double TURN = Math.PI * 2;
    /** How wide all the way around is at most, how much is left above and below for a hand that isn't quite still, and how wide the soft edge is. */
    private static final int WIDEST = 8192;
    private static final float ROOM = 0.22F, SOFT = 0.026F, STEEPEST = 3.2F;

    /** How many pixels there are for each radian, and for each step up. */
    final float dense;
    final int width, height;
    /** What the left edge and the bottom of all of it are. */
    final double from;
    final float low;
    /** Which part of each column was seen from top to bottom. */
    private final float[] bottoms, tops;
    /** The first column that's in it, and the one after the last. */
    private int first, last;
    private float bottom = -100, top = 100;
    private final GpuTexture picture;
    private final GpuTextureView view;

    /**
     * @param dense how many pixels the camera has for a radian in its middle
     * @param from  the angle at the left edge of the canvas, which goes all the way around from there
     * @param low   how far down and up the first picture goes
     */
    Panorama(float dense, double from, float low, float high) {
        var device = RenderSystem.getDevice();
        width = Math.min(Math.min(WIDEST, device.getMaxTextureSize()), Math.max(64, (int) Math.round(TURN * dense)));
        this.dense = (float) (width / TURN);
        this.from = from;
        float room = (high - low) * ROOM;
        this.low = Math.max(-STEEPEST, low - room);
        height = Within.of(Math.round((Math.min(STEEPEST, high + room) - this.low) * this.dense), 16, device.getMaxTextureSize());
        bottoms = new float[width];
        tops = new float[width];
        Arrays.fill(bottoms, -100);
        Arrays.fill(tops, 100);
        first = width;
        picture = Gauge.texture("panorama", width, height);
        view = device.createTextureView(picture);
        device.createCommandEncoder().clearColorTexture(picture, 0xFF000000);
    }

    GpuTextureView view() {
        return view;
    }

    float left() {
        return (float) first / width;
    }

    float right() {
        return (float) last / width;
    }

    boolean empty() {
        return last <= first;
    }

    /** What's in every column so far, and how much of that there was in the first one. */
    float bottom() {
        return Math.max(bottom, low);
    }

    float top() {
        return Math.min(top, low + height / dense);
    }

    private int column(double angle) {
        return Within.of(Math.round((angle - from) * dense), 0, width);
    }

    /**
     * From how far down to how far up a picture shows something in one direction, or null if it doesn't at all.
     *
     * @param all what the game draws the world with
     */
    static float @org.jspecify.annotations.Nullable [] range(Matrix4f all, double angle) {
        // Every place above or below each other is on one line in the picture, so where that leaves it is easy to say.
        Vector4f ahead = all.transform(new Vector4f((float) -Math.sin(angle), 0, (float) Math.cos(angle), 0)), up = all.transform(new Vector4f(0, 1, 0, 0));
        if (ahead.w <= 0) return null;
        float one = (-ahead.w - ahead.y) / (up.y + up.w), other = (ahead.w - ahead.y) / (up.y - up.w);
        float middle = (one + other) / 2, w = ahead.w + up.w * middle, x = (ahead.x + up.x * middle) / w;
        return w <= 0 || Math.abs(x) > 1 || !(other > one) ? null : new float[]{one, other};
    }

    /**
     * Adds what a picture shows between two angles, the smaller one first.
     *
     * @param soft on which side it fades into what's there already: 1 is the left one, -1 the right one, and 0 none
     */
    void add(GpuTextureView color, Matrix4f all, double least, double most, int soft) {
        int edge = Math.round(SOFT * dense), start = Math.max(0, column(least) - (soft > 0 ? edge : 0)), end = Math.min(width, column(most) + (soft < 0 ? edge : 0));
        if (end <= start) return;
        for (int i = start; i < end; i++) {
            float[] seen = range(all, from + (i + 0.5) / dense);
            if (seen == null) continue;
            bottoms[i] = Math.max(bottoms[i], seen[0]);
            tops[i] = Math.min(tops[i], seen[1]);
            bottom = Math.max(bottom, bottoms[i]);
            top = Math.min(top, tops[i]);
        }
        first = Math.min(first, start);
        last = Math.max(last, end);
        float begins = soft > 0 ? start : soft < 0 ? end : 0, step = soft == 0 ? 0 : (float) soft / edge;
        var numbers = RenderSystem.getDynamicUniforms().write(all, new Vector4f((float) from, low, 1 / dense, 0), new Vector3f(begins, step, 0), new Matrix4f());
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "oPhone panorama", view, OptionalInt.empty())) {
            pass.setPipeline(STRIP);
            pass.setUniform("DynamicTransforms", numbers);
            pass.bindTexture("Sampler0", color, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
            pass.enableScissor(start, 0, end - start, height);
            pass.draw(0, 3);
        }
    }

    /**
     * What's left in the end: only the rows that every column has.
     *
     * @param from the angle of its left edge
     * @param low  how far down it goes
     */
    record Part(int x, int y, int width, int height, double from, double to, float low, float high) {
        /** Where something is in it, from 0 to 1 if it is. */
        float[] place(double angle, float up) {
            double turn = angle;
            while (turn < from) turn += TURN;
            while (turn > from + TURN) turn -= TURN;
            // What's just left of it isn't almost all the way around.
            if (turn - to > from + TURN - turn) turn -= TURN;
            return new float[]{(float) ((turn - from) / (to - from)), (high - up) / (high - low)};
        }
    }

    Part part() {
        int y = Within.of((long) Math.ceil((bottom() - low) * dense + 0.5), 0, height - 1), end = Within.of((long) Math.floor((top() - low) * dense - 0.5), y + 1, height);
        return new Part(first, y, last - first, end - y, from + first / dense, from + last / dense, low + y / dense, low + end / dense);
    }

    void take(Part part, Consumer<NativeImage> to) {
        Gauge.bring(picture, part.x, part.y, part.width, part.height, to);
    }

    @Override
    public void close() {
        view.close();
        picture.close();
    }
}
