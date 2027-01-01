package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Portraits out of made-up pictures: what's sharp, what isn't, and what's kept next to them. */
class BokehTest {
    private static final int WIDE = 300, HIGH = 400;
    private static final Portrait HOW = new Portrait(2.8F, 3.2F, true, 0.3F, 0.25F, 0.7F, 1, Portrait.Style.USUAL);

    /** Somebody red with thin stripes in the middle, three blocks away, in front of a wall of blue and white squares that's far away. */
    private static NativeImage picture() {
        NativeImage image = new NativeImage(WIDE, HIGH, false);
        for (int y = 0; y < HIGH; y++) for (int x = 0; x < WIDE; x++) image.setColorArgb(x, y, them(x, y) ? x % 4 < 2 ? 0xFFE02020 : 0xFF601010 : (x / 6 + y / 6) % 2 == 0 ? 0xFF2030E0 : 0xFFFFFFFF);
        return image;
    }

    private static boolean them(int x, int y) {
        return x >= 90 && x < 210 && y >= 100;
    }

    private static Depth depth(int by) {
        Depth depth = new Depth(WIDE / by, HIGH / by);
        for (int y = 0; y < depth.height; y++) for (int x = 0; x < depth.width; x++) {
            boolean them = them(x * by, y * by);
            depth.over[y * depth.width + x] = them ? 1 / 3F : 1 / 30F;
            depth.who[y * depth.width + x] = them ? 1 : 0;
        }
        return depth;
    }

    /** How much neighbors differ, on average. */
    private static double rough(NativeImage image, int left, int top, int right, int bottom, int shift) {
        double sum = 0;
        for (int y = top; y < bottom; y++) for (int x = left; x < right; x++) sum += Math.abs((image.getColorArgb(x, y) >> shift & 255) - (image.getColorArgb(x + 1, y) >> shift & 255));
        return sum / (right - left) / (bottom - top);
    }

    @Test
    void blursOnlyWhatIsBehind() throws Exception {
        try (NativeImage from = picture(); NativeImage to = Bokeh.make(from, depth(1), HOW, HOW.style())) {
            for (int y = 104; y < HIGH; y += 9) for (int x = 91; x < 209; x++) assertEquals(from.getColorArgb(x, y), to.getColorArgb(x, y), "sharp up to the very edge, at " + x + " " + y);
            assertTrue(rough(to, 10, 10, 70, 300, 16) < rough(from, 10, 10, 70, 300, 16) * 0.12, "soft behind: " + rough(to, 10, 10, 70, 300, 16) + " of " + rough(from, 10, 10, 70, 300, 16));
            // None of the red gets into what's behind them.
            for (int y = 150; y < 350; y += 5) for (int x : new int[]{86, 80, 70, 214, 220}) {
                int color = to.getColorArgb(x, y);
                assertTrue((color >> 16 & 255) <= (color & 255) + 3, "clean next to them, " + Integer.toHexString(color));
            }
            String folder = System.getProperty("pictures");
            if (folder != null) to.writeTo(Path.of(folder, "bokeh.png"));
        }
    }

    /** With the lens almost closed, everything's nearly as sharp as it was. */
    @Test
    void lessWithASmallerOpening() {
        try (NativeImage from = picture()) {
            double last = -1;
            for (float f : new float[]{1.4F, 2.8F, 5.6F, 16}) try (NativeImage to = Bokeh.make(from, depth(1), HOW, HOW.style().f(f))) {
                double rough = rough(to, 10, 10, 70, 300, 16);
                assertTrue(rough > last, f + ": " + rough);
                last = rough;
            }
            assertTrue(last > rough(from, 10, 10, 70, 300, 16) * 0.35, "still something to see at the end, " + last);
        }
    }

    /** Something close in front of them gets soft too, and over their edge. */
    @Test
    void softInFront() {
        try (NativeImage from = picture()) {
            Depth depth = depth(1);
            for (int y = 300; y < HIGH; y++) for (int x = 0; x < WIDE; x++) {
                from.setColorArgb(x, y, 0xFF10C020);
                depth.over[y * WIDE + x] = 1 / 0.6F;
                depth.who[y * WIDE + x] = 0;
            }
            try (NativeImage to = Bokeh.make(from, depth, HOW, HOW.style().f(1.4F))) {
                assertTrue((to.getColorArgb(150, 296) >> 8 & 255) > 60, "green comes over the edge, " + Integer.toHexString(to.getColorArgb(150, 296)));
                assertEquals(from.getColorArgb(150, 200), to.getColorArgb(150, 200));
            }
        }
    }

    /** A soft roof in front of a soft sky has no line around it: what's in front covers as much just outside of its edge as just inside. */
    @Test
    void noLineAroundAnything() {
        for (float over : new float[]{1 / 20F, 1 / 8F, 1 / 5F}) try (NativeImage from = new NativeImage(600, 800, false)) {
            Depth depth = new Depth(600, 800);
            for (int y = 0; y < 800; y++) for (int x = 0; x < 600; x++) {
                boolean roof = x >= 301;
                from.setColorArgb(x, y, roof ? 0xFF401810 : 0xFF80B0FF);
                depth.over[y * 600 + x] = roof ? over : 0;
            }
            try (NativeImage to = Bokeh.make(from, depth, HOW, HOW.style().f(2))) {
                StringBuilder all = new StringBuilder();
                for (int x = 281; x < 321; x += 2) all.append(to.getColorArgb(x, 400) & 255).append(x == 299 ? " | " : " ");
                System.out.println("LIVE edge at " + over + ": " + all);
                int around = 0, there = 0;
                for (int x = 292; x < 309; x++) {
                    int step = Math.abs((to.getColorArgb(x, 400) & 255) - (to.getColorArgb(x + 1, 400) & 255));
                    if (x >= 299 && x <= 301) there = Math.max(there, step);
                    else around = Math.max(around, step);
                }
                assertTrue(there <= around * 1.2 + 2, over + ": a line, " + there + " and only " + around + " around it, " + all);
            }
        }
    }

    @Test
    void lights() throws Exception {
        try (NativeImage from = picture()) {
            for (Portrait.Light light : Portrait.Light.values()) try (NativeImage to = Bokeh.make(from, depth(1), HOW, HOW.style().light(light))) {
                String folder = System.getProperty("pictures");
                if (folder != null) to.writeTo(Path.of(folder, "bokeh-" + light.name().toLowerCase() + ".png"));
                int behind = to.getColorArgb(30, 200), them = to.getColorArgb(150, 200), was = from.getColorArgb(150, 200);
                switch (light) {
                    case NATURAL -> assertEquals(was, them);
                    case STUDIO -> assertTrue((them >> 16 & 255) > (was >> 16 & 255), "brighter");
                    case CONTOUR -> assertTrue((to.getColorArgb(96, 200) >> 16 & 255) < (from.getColorArgb(96, 200) >> 16 & 255) * 0.7, "dark at the side");
                    case STAGE -> assertEquals(0xFF000000, behind);
                    case STAGE_MONO -> {
                        assertEquals(0xFF000000, behind);
                        assertEquals(them >> 16 & 255, them & 255, "no color");
                    }
                    case HIGH_KEY -> {
                        assertTrue((behind & 255) > 240 && (behind & 255) == (behind >> 16 & 255), "white");
                        assertEquals(them >> 16 & 255, them & 255, "no color");
                    }
                }
            }
            // It's nobody, so there's nothing to light.
            Portrait nobody = new Portrait(2.8F, 3.2F, false, 0, 0, 1, 1, HOW.style().light(Portrait.Light.STAGE));
            try (NativeImage to = Bokeh.make(from, depth(1), nobody, nobody.style())) {
                assertNotEquals(0xFF000000, to.getColorArgb(30, 200));
            }
        }
    }

    @Test
    void keepsDistances() throws Exception {
        Path folder = Files.createTempDirectory("ophone-depth");
        Depth depth = depth(1);
        depth.over[5] = 1 / 0.4F;
        depth.over[6] = 1 / 123F;
        depth.over[7] = 0;
        depth.write(folder, Path.of("2026-12-30_10.00.00.png"));
        Depth read = Depth.read(folder, Path.of("2026-12-30_10.00.00.png"));
        assertNotNull(read);
        assertArrayEquals(depth.over, read.over, 0.0001F);
        assertArrayEquals(depth.who, read.who, 0.002F);
        assertNull(Depth.read(folder, Path.of("other.png")));
        // Never something in between two of them.
        Depth small = read.fit(77, 91);
        for (float one : small.over) assertTrue(Math.abs(one - 1 / 3F) < 0.001 || Math.abs(one - 1 / 30F) < 0.001 || one > 1 || one < 0.01, "" + one);
    }

    @Test
    void mendsStyles() {
        assertTrue(HOW.fine());
        assertFalse(new Portrait(0, 1, true, 0, 0, 1, 1, HOW.style()).fine());
        assertFalse(new Portrait(1, 2, true, 0, 0, 1, 1, HOW.style().f(0.2F)).fine());
        assertFalse(new Portrait(1, 2, true, 0, 0, 1, 1, null).fine());
        Edit edit = new Edit();
        assertTrue(edit.plain());
        edit.portrait = HOW.style().f(5.6F);
        assertFalse(edit.plain());
        assertTrue(edit.same(edit.copy()));
        edit.portrait = HOW.style().f(99);
        assertNull(edit.mended().portrait);
        assertEquals("ƒ2.8", Portrait.label(2.8F));
        assertEquals("ƒ16", Portrait.label(16));
        assertEquals(2.8F, Portrait.STOPS[Portrait.stop(2.9F)]);
    }

    /** As large as the window of a large screen, and on a computer that does other things too. */
    @Test
    void takesNoTime() {
        int wide = 1385, high = 1846;
        try (NativeImage large = new NativeImage(wide, high, false)) {
            Depth depth = new Depth(wide, high);
            for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) {
                boolean them = x > 400 && x < 950 && y > 500;
                large.setColorArgb(x, y, 0xFF000000 | x * y * 31);
                depth.over[y * wide + x] = them ? 0.33F : 0.05F * y / high;
                depth.who[y * wide + x] = them ? 1 : 0;
            }
            long start = System.nanoTime();
            Bokeh.make(large, depth, HOW, HOW.style().f(1.4F)).close();
            double seconds = (System.nanoTime() - start) / 1e9;
            System.out.printf("LIVE a portrait of %dx%d took %.2f seconds%n", wide, high, seconds);
            assertTrue(seconds < 12, "" + seconds);
        }
    }
}
