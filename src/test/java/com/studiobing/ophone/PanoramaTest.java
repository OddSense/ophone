package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.texture.NativeImage;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Pictures of a made-up world that's only colors, put together to one that goes around. Every pixel has to have the color of the way it's in. */
class PanoramaTest {
    private static final int WIDE = 960, HIGH = 600;
    private static final Matrix4f THROUGH = new Matrix4f().perspective((float) Math.toRadians(70), (float) WIDE / HIGH, 0.05F, 500);

    /** Something soft, but different in every way, with lines around it that would show the smallest step. */
    private static int color(double x, double y, double z) {
        double around = Math.atan2(-x, z), up = y / Math.hypot(x, z);
        int red = (int) (127.5 + 90 * Math.sin(around * 3 + up)), green = (int) (127.5 + 90 * Math.cos(around * 5 - up * 4)), blue = (int) (127.5 + 90 * Math.sin(up * 9 + 2 * Math.sin(around)));
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    /** What the game would have drawn, turned that way and swaying a little like somebody who walks. */
    private static Matrix4f look(double yaw, double pitch, double lean) {
        return new Matrix4f().rotateZ((float) lean).rotateX((float) pitch).rotateY((float) (yaw + Math.PI));
    }

    private static void draw(GpuTexture to, Matrix4f all) {
        Matrix4f back = new Matrix4f(all).invert();
        try (NativeImage image = new NativeImage(WIDE, HIGH, false)) {
            Vector4f a = new Vector4f(), b = new Vector4f();
            for (int y = 0; y < HIGH; y++) for (int x = 0; x < WIDE; x++) {
                float u = (x + 0.5F) / WIDE * 2 - 1, v = (y + 0.5F) / HIGH * 2 - 1;
                back.transform(a.set(u, v, 0.2F, 1)).div(a.w);
                back.transform(b.set(u, v, 0.8F, 1)).div(b.w);
                // The graphics chip starts at the bottom.
                image.setColorArgb(x, y, color(b.x - a.x, b.y - a.y, b.z - a.z));
            }
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(to, image);
        }
    }

    private interface Way {
        double at(int step);
    }

    private NativeImage made;
    private Panorama.Part part;

    private void take(int steps, double half, boolean right, Way yaw, Way pitch, Way lean) {
        GpuTexture window = Gauge.texture("test", WIDE, HIGH);
        GpuTextureView view = RenderSystem.getDevice().createTextureView(window);
        float dense = HIGH / 2F * THROUGH.m11();
        Panorama all = null;
        double edge = yaw.at(0);
        for (int i = 0; i <= steps; i++) {
            Matrix4f seen = new Matrix4f(THROUGH).mul(look(yaw.at(i), pitch.at(i), lean.at(i)));
            draw(window, seen);
            double now = yaw.at(i);
            if (all == null) {
                float[] range = Panorama.range(seen, now);
                all = new Panorama(dense, right ? now - half : now + half - Math.PI * 2, range[0], range[1]);
                all.add(view, seen, right ? now - half : now, right ? now : now + half, 0);
                continue;
            }
            all.add(view, seen, Math.min(edge, now), Math.max(edge, now), right ? 1 : -1);
            edge = now;
            if (i == steps) all.add(view, seen, right ? edge : edge - half, right ? edge + half : edge, right ? 1 : -1);
        }
        part = all.part();
        all.take(part, image -> made = image);
        org.lwjgl.opengl.GL11.glFinish();
        RenderSystem.executePendingTasks();
        for (int i = 0; i < 50 && made == null; i++) RenderSystem.executePendingTasks();
        assertNotNull(made);
        all.close();
        view.close();
        window.close();
    }

    /** By how much the worst pixel is off, and how much they are on average. */
    private double[] off() {
        double worst = 0, sum = 0;
        for (int y = 0; y < made.getHeight(); y++) for (int x = 0; x < made.getWidth(); x++) {
            double way = part.from() + (part.to() - part.from()) * (x + 0.5) / made.getWidth(), up = part.high() + (part.low() - part.high()) * (y + 0.5) / made.getHeight();
            int want = color(-Math.sin(way), up, Math.cos(way)), is = made.getColorArgb(x, y);
            for (int shift = 0; shift < 24; shift += 8) {
                double one = Math.abs((want >> shift & 255) - (is >> shift & 255));
                worst = Math.max(worst, one);
                sum += one / 3;
            }
        }
        return new double[]{worst, sum / made.getWidth() / made.getHeight()};
    }

    private void save(String name) throws Exception {
        String folder = System.getProperty("pictures");
        if (folder != null) made.writeTo(java.nio.file.Path.of(folder, name + ".png"));
    }

    @Test
    void turnsRight() throws Exception {
        Studio.open();
        take(40, 0.4, true, i -> 0.7 + i * 0.055, i -> -0.1 + 0.04 * Math.sin(i * 0.4), i -> 0.02 * Math.sin(i * 0.9));
        double[] off = off();
        save("panorama-right");
        System.out.printf("LIVE panorama to the right: %dx%d, worst %.1f, average %.3f%n", made.getWidth(), made.getHeight(), off[0], off[1]);
        assertEquals((40 * 0.055 + 0.8) * HIGH / 2 * THROUGH.m11(), made.getWidth(), 3);
        assertTrue(off[0] <= 4 && off[1] < 0.7, off[0] + " and " + off[1]);
        assertTrue(made.getHeight() > HIGH * 0.8, "" + made.getHeight());
        made.close();
    }

    @Test
    void turnsLeft() throws Exception {
        Studio.open();
        take(30, 0.4, false, i -> 6.1 - i * 0.06, i -> 0.25, i -> 0);
        double[] off = off();
        save("panorama-left");
        assertEquals((30 * 0.06 + 0.8) * HIGH / 2 * THROUGH.m11(), made.getWidth(), 3);
        assertTrue(off[0] <= 4 && off[1] < 0.7, off[0] + " and " + off[1]);
        made.close();
    }

    /** All the way, so the right edge goes on where the left one starts. */
    @Test
    void turnsAround() throws Exception {
        Studio.open();
        double whole = Math.PI * 2 - 0.8;
        take(110, 0.4, true, i -> -2 + whole * i / 110, i -> 0, i -> 0);
        double[] off = off();
        save("panorama-around");
        assertTrue(off[0] <= 4 && off[1] < 0.7, off[0] + " and " + off[1]);
        assertEquals(Math.PI * 2, part.to() - part.from(), 0.003);
        assertEquals(Math.round(Math.PI * 2 * HIGH / 2 * THROUGH.m11()), made.getWidth(), 2);
        for (int y = 5; y < made.getHeight(); y += 40) for (int shift = 0; shift < 24; shift += 8) assertEquals(made.getColorArgb(0, y) >> shift & 255, made.getColorArgb(made.getWidth() - 1, y) >> shift & 255, 5);
        made.close();
    }

    @Test
    void knowsPlaces() {
        Panorama.Part part = new Panorama.Part(0, 0, 400, 100, 1, 3, -0.5F, 0.5F);
        assertArrayEquals(new float[]{0.5F, 0.5F}, part.place(2, 0), 0.0001F);
        assertArrayEquals(new float[]{0.25F, 0}, part.place(1.5 - Math.PI * 2, 0.5F), 0.0001F);
        assertTrue(part.place(0.9, 0)[0] < 0, "just left of it");
        assertTrue(part.place(3.2 + Math.PI * 4, 0)[0] > 1, "just right of it");
    }

    /** The range is what the picture really shows. */
    @Test
    void knowsHowFarUp() {
        Matrix4f all = new Matrix4f(THROUGH).mul(look(1.1, -0.3, 0.05));
        float[] range = Panorama.range(all, 1.25);
        assertNotNull(range);
        for (float up : range) {
            Vector4f at = all.transform(new Vector4f((float) -Math.sin(1.25), up, (float) Math.cos(1.25), 0));
            assertEquals(1, Math.abs(at.y / at.w), 0.001);
        }
        assertTrue(range[0] < range[1]);
        assertNull(Panorama.range(all, 1.1 + Math.PI), "behind it");
        assertNull(Panorama.range(all, 1.1 + 1.2), "next to it");
    }
}
