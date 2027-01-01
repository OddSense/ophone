package com.studiobing.ophone;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * Shows what a portrait will look like while somebody looks through the camera. It does what {@link Bokeh} does for the photo, but on the graphics chip and
 * with fewer dots, in pictures that are only as large as the phone's own: a small one, a soft one, and the finished one.
 */
final class Darkroom implements AutoCloseable {
    private static final int WIDE = 972, HIGH = 1296;
    private static final String NUMBERS = "DynamicTransforms";
    private static final RenderPipeline SHRINK = Gauge.pipeline("shrink", 1, NUMBERS), WASH = Gauge.pipeline("wash", 2, NUMBERS), PRINT = Gauge.pipeline("portrait", 3, NUMBERS);
    private static final FilterMode[] SMOOTH = {FilterMode.LINEAR, FilterMode.NEAREST, FilterMode.NEAREST};
    private final GpuTexture[] pictures = new GpuTexture[3];
    private final GpuTextureView[] views = new GpuTextureView[3];

    /**
     * @param color what the camera sees, and how far away that is, both as large as the window
     * @param wide  how much of its width is in the photo, from 0 to 1, always from the middle
     * @param much  how much of it is there already, from 0 to 1
     * @return the finished one, upside down like everything the graphics chip draws
     */
    GpuTextureView develop(GpuTextureView color, GpuTextureView far, float wide, float high, Portrait how, float much) {
        if (views[0] == null) for (int i = 0; i < 3; i++) {
            pictures[i] = Gauge.texture("portrait", i == 2 ? WIDE : WIDE / 2, i == 2 ? HIGH : HIGH / 2);
            views[i] = RenderSystem.getDevice().createTextureView(pictures[i]);
        }
        float strong = how.strong(how.style().f()) * much, reach = Math.min(Portrait.MOST, Math.max(0.002F, strong * how.least() * 1.02F));
        Matrix4f numbers = new Matrix4f().zero();
        numbers.setColumn(0, new Vector4f(how.least(), how.most(), strong, reach));
        numbers.setColumn(1, new Vector4f(how.light(how.style()).ordinal(), much, 0, 0));
        numbers.setColumn(2, new Vector4f(how.left(), how.top(), how.right(), how.bottom()));
        for (int i = 0; i < 3; i++) {
            var all = RenderSystem.getDynamicUniforms().write(new Matrix4f(), new Vector4f(wide / 2, high / 2, 0, 0), new Vector3f((float) WIDE / HIGH, i == 2 ? HIGH : HIGH / 2F, 0), numbers);
            if (i == 0) Gauge.fill(SHRINK, views[0], NUMBERS, all, SMOOTH, color);
            else if (i == 1) Gauge.fill(WASH, views[1], NUMBERS, all, SMOOTH, views[0], far);
            else Gauge.fill(PRINT, views[2], NUMBERS, all, SMOOTH, color, far, views[1]);
        }
        return views[2];
    }

    @Nullable GpuTexture finished() {
        return pictures[2];
    }

    @Override
    public void close() {
        for (int i = 0; i < 3; i++) {
            if (views[i] != null) views[i].close();
            if (pictures[i] != null) pictures[i].close();
            views[i] = null;
            pictures[i] = null;
        }
    }
}
