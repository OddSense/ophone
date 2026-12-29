package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.junit.jupiter.api.Test;

import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The files that videos are kept in. */
class ReelTest {
    /** A picture that says which one it is by its color. */
    static NativeImage plain(int width, int height, int color) {
        NativeImage image = new NativeImage(width, height, false);
        image.fillRect(0, 0, width, height, 0xFF000000 | color);
        return image;
    }

    private static Path make(int frames, boolean finish) throws Exception {
        Path file = Files.createTempDirectory("ophone-reel").resolve("one.mov");
        Reel.Writer writer = new Reel.Writer(file, 96, 128);
        for (int i = 0; i < frames; i++) {
            try (NativeImage image = plain(96, 128, i * 2 << 16 | 128 << 8 | 255 - i * 2)) {
                writer.frame(Jpeg.pack(image, 90), i * 33 + i % 3);
            }
        }
        if (!finish) return file;
        short[] sound = new short[Reel.RATE * 2 * 3];
        for (int i = 0; i < Reel.RATE * 3; i++) {
            sound[i * 2] = (short) (Math.sin(i * 2 * Math.PI * 440 / Reel.RATE) * 9000);
            sound[i * 2 + 1] = (short) (i % 1000);
        }
        writer.sound(sound, Reel.RATE * 3);
        writer.finish(3000);
        return file;
    }

    @Test
    void writesAndReads() throws Exception {
        Path file = make(90, true);
        try (Reel reel = Reel.open(file)) {
            assertEquals(90, reel.count());
            assertEquals(96, reel.width);
            assertEquals(128, reel.height);
            assertEquals(3000, reel.length);
            assertEquals(Reel.RATE * 3, reel.samples);
            assertEquals(33 * 7 + 1, reel.time(7));
            assertEquals(0, reel.at(-1));
            assertEquals(7, reel.at(33 * 7 / 1000.0 + 0.004));
            assertEquals(89, reel.at(100));
            for (int i : new int[]{0, 41, 89}) try (NativeImage image = Jpeg.read(reel.frame(i))) {
                assertEquals(96, image.getWidth());
                int color = image.getColorArgb(50, 60);
                assertEquals(i * 2, color >> 16 & 255, 4);
                assertEquals(255 - i * 2, color & 255, 4);
            }
            short[] some = new short[8];
            reel.sound(Reel.RATE - 2, some, 4);
            assertArrayEquals(new short[]{(short) ((Reel.RATE - 2) % 1000), 99, 100, 101}, new short[]{some[1], some[3], some[5], some[7]});
            reel.sound(Reel.RATE * 3 - 1, some, 4);
            assertEquals(0, some[2]);
        }
        String to = System.getProperty("pictures");
        if (to != null) Files.copy(file, Path.of(to, "reel.mov"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** The game went away in the middle of it, and in the middle of a picture. */
    @Test
    void mends() throws Exception {
        Path file = make(40, false), part = file.resolveSibling("one.mov.part");
        try (RandomAccessFile end = new RandomAccessFile(part.toFile(), "rw")) {
            end.setLength(end.length() - 100);
        }
        assertEquals(file, Reel.mend(part));
        try (Reel reel = Reel.open(file)) {
            assertEquals(39, reel.count());
            assertEquals(0, reel.samples);
            try (NativeImage image = Jpeg.read(reel.frame(38))) {
                assertEquals(76, image.getColorArgb(5, 5) >> 16 & 255, 4);
            }
        }
        try (var left = Files.list(file.getParent())) {
            assertEquals(1, left.count());
        }
    }

    /** How large a minute is, and how long packing it takes. */
    @Test
    void size() throws Exception {
        String behind = System.getProperty("behind");
        if (behind == null) return;
        try (NativeImage world = Jpeg.read(Files.readAllBytes(Path.of(behind)))) {
            for (int[] shape : new int[][]{{720, 1280}, {720, 960}, {600, 800}}) {
                int high = world.getHeight(), wide = high * shape[0] / shape[1];
                try (NativeImage part = new NativeImage(wide, high, false)) {
                    world.copyRect(part, (world.getWidth() - wide) / 2, 0, 0, 0, wide, high, false, false);
                    try (NativeImage image = Photos.shrink(part, shape[0]); Jpeg.Press press = new Jpeg.Press()) {
                        for (int quality : new int[]{40, 55, 70, 85}) {
                            long start = System.nanoTime();
                            byte[] packed = null;
                            for (int i = 0; i < 20; i++) packed = press.pack(Jpeg.pixels(image), image.getWidth(), image.getHeight(), quality);
                            long middle = System.nanoTime();
                            for (int i = 0; i < 20; i++) Jpeg.read(packed).close();
                            System.out.printf("LIVE %dx%d at %d: %d KB, %.1f ms to pack and %.1f ms to unpack%n", image.getWidth(), image.getHeight(), quality, packed.length / 1024, (middle - start) / 2e7, (System.nanoTime() - middle) / 2e7);
                        }
                    }
                }
            }
        }
        assertTrue(true);
    }
}
