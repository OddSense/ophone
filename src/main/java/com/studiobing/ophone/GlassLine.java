package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import java.util.List;
import java.util.function.Consumer;

/**
 * A handwritten word made of clear glass. All other glass on the phone is a flat piece with what's behind it blurred, but a thin line that's round on top
 * bends what's behind it instead. So the word is drawn as a landscape first, where it's the highest in the middle of the line, and a shader makes glass of
 * that, see glassline.fsh. That way the line is one piece of glass wherever it crosses itself.
 */
final class GlassLine {
    private static final RenderPipeline GLASS = Gauge.pipeline("glassline", 2, "Word");
    private static final int SIZE = 32, ROUNDS = 24;
    /** The most pixels for each of the phone's, and the most next to each other. */
    private static final int FINE = 16, WIDEST = 2400;
    private @Nullable Easel line, wall;
    private @Nullable GpuTexture picture;
    private @Nullable GpuTextureView view;
    private @Nullable GpuBuffer numbers;

    /**
     * @param lines  where the line goes, x and y after each other, on a piece of glass that starts at its top
     * @param wide   how wide the line is
     * @param top    where the piece is that the word is on, which goes from the left side to the right one
     * @param behind draws what's behind it, all of the glass
     */
    void draw(Canvas c, List<float[]> lines, float wide, float top, float high, Consumer<Canvas> behind) {
        // Glass isn't there for other glass.
        if (lines.isEmpty() || Canvas.bare) return;
        // In steps, so nothing's made anew with every picture while the phone comes closer.
        int fine = Math.max(2, Math.min(Within.of((int) Math.ceil(c.paint.scale() / 2) * 2, 4, FINE), WIDEST / Canvas.WIDTH)), width = Canvas.WIDTH * fine, height = Math.round(high * fine);
        if (line == null || line.width != width || line.height != height) {
            close();
            int soft = Math.min(fine, 8);
            line = new Easel(width, height);
            wall = new Easel(Canvas.WIDTH * soft, Canvas.HEIGHT * soft);
            picture = Gauge.texture("glass word", width, height);
            view = RenderSystem.getDevice().createTextureView(picture);
            numbers = RenderSystem.getDevice().createBuffer(() -> "oPhone glass word", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, SIZE);
        }
        wall.draw(behind);
        line.draw(on -> {
            for (int i = 0; i < ROUNDS; i++) {
                float up = (float) i / ROUNDS;
                int color = 0xFF00FF00 | Math.round(255 * up) << 16;
                for (float[] one : lines) on.path(one, wide * (1 - up), false, color);
            }
        });
        try (MemoryStack stack = MemoryStack.stackPush()) {
            float from = 1 - (top - Canvas.Y) / Canvas.HEIGHT;
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(numbers.slice(),
                Std140Builder.onStack(stack, SIZE).putVec4(width, height, wide * fine, 1).putVec4(from, from - high / Canvas.HEIGHT, 0, 0).get());
        }
        Gauge.fill(GLASS, view, "Word", numbers.slice(), new FilterMode[]{FilterMode.LINEAR, FilterMode.LINEAR}, line.view(), wall.view());
        c.image(view, FilterMode.LINEAR, Canvas.X, top, Canvas.WIDTH, high, 0, 0, 1, 1, 0);
    }

    void close() {
        if (line == null) return;
        line.close();
        wall.close();
        view.close();
        picture.close();
        numbers.close();
        line = wall = null;
        picture = null;
        view = null;
        numbers = null;
    }
}
