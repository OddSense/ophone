package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Slow motion: when everything is, and the video that's made of it. */
class SlowTest {
    @Test
    void onlyAsSlowAsItCan() {
        Slow full = Slow.of(960, 4000, 240), half = Slow.of(400, 4000, 240), asked = Slow.of(960, 4000, 120);
        assertNotNull(full);
        assertEquals(240, full.rate());
        assertEquals(8, full.much(), 0.001);
        assertNotNull(half);
        assertEquals(100, half.rate());
        assertEquals(3.333, half.much(), 0.001);
        assertNotNull(asked);
        assertEquals(4, asked.much(), 0.001);
        assertNull(Slow.of(120, 4000, 240), "30 pictures a second aren't slow");
        assertNull(Slow.of(0, 0, 240));
    }

    @Test
    void timeOnlyGoesForward() {
        for (Slow slow : new Slow[]{new Slow(240, 8, 700, 3300, 4000), new Slow(120, 4, 0, 4000, 4000), new Slow(120, 4, 0, 900, 4000), new Slow(100, 3.33F, 3500, 4000, 4000), new Slow(240, 8, 1000, 1100, 4000), new Slow(240, 8, 2000, 2000, 4000)}) {
            assertEquals(0, slow.out(0), 0.001);
            double last = 0;
            for (int raw = 1; raw <= slow.length(); raw++) {
                double out = slow.out(raw), step = out - last;
                assertTrue(step >= 0.999 && step <= slow.much() + 0.001, slow + " at " + raw + ": " + step);
                assertEquals(raw, slow.raw(out), 0.01);
                last = out;
            }
        }
        Slow slow = new Slow(240, 8, 700, 3300, 4000);
        assertEquals(8, slow.out(2001) - slow.out(2000), 0.001);
        assertEquals(1, slow.out(300) - slow.out(299), 0.001);
        // Both ways to get slow take half as long as they'd do at once.
        assertEquals(4000 + 7 * (2600 - 260), slow.out(4000), 1);
        assertEquals(16000, new Slow(120, 4, 0, 4000, 4000).out(4000), 0.001);
        assertEquals(4000, new Slow(240, 8, 2000, 2000, 4000).out(4000), 0.001);
    }

    /** Whether four threads can pack as many pictures as there are at most, on this computer. */
    @Test
    void keepsUp() throws Exception {
        var workers = java.util.concurrent.Executors.newFixedThreadPool(4);
        try (NativeImage image = new NativeImage(Films.WIDTH, Films.HEIGHT, false)) {
            java.util.Random random = new java.util.Random(4);
            for (int y = 0; y < Films.HEIGHT; y += 8) for (int x = 0; x < Films.WIDTH; x += 8) {
                int color = 0xFF000000 | random.nextInt(0x1000000);
                for (int j = 0; j < 8; j++) for (int i = 0; i < 8; i++) image.setColorArgb(x + i, y + j, color);
            }
            var pixels = Jpeg.pixels(image);
            ThreadLocal<Jpeg.Press> press = ThreadLocal.withInitial(Jpeg.Press::new);
            java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(480);
            long start = System.nanoTime();
            for (int i = 0; i < 480; i++) workers.execute(() -> {
                press.get().pack(pixels.duplicate(), Films.WIDTH, Films.HEIGHT, 60);
                done.countDown();
            });
            assertTrue(done.await(60, java.util.concurrent.TimeUnit.SECONDS));
            System.out.printf("LIVE %.0f pictures a second can be packed%n", 480 / ((System.nanoTime() - start) / 1e9));
        } finally {
            workers.shutdown();
        }
    }

    static Path film(int rate, int seconds) throws Exception {
        Path file = Files.createTempDirectory("ophone-slow").resolve("filmed.mov");
        try (Reel.Writer writer = new Reel.Writer(file, 64, 96)) {
            int count = rate * seconds;
            for (int i = 0; i < count; i++) try (NativeImage image = ReelTest.plain(64, 96, i * 255 / count << 16 | 0x4000 | 255 - i * 255 / count)) {
                writer.frame(Jpeg.pack(image, 85), i * 1000 / rate);
            }
            short[] tone = new short[Reel.RATE * 2 * seconds];
            for (int i = 0; i < tone.length; i++) tone[i] = (short) (Math.sin(i / 2 * 880 * Math.PI * 2 / Reel.RATE) * 8000);
            writer.sound(tone, tone.length / 2);
            writer.finish(seconds * 1000);
        }
        return file;
    }

    /** How high a tone is, from how often it goes through zero. */
    private static double pitch(Reel reel, double from) throws Exception {
        short[] some = new short[Reel.RATE];
        reel.sound((long) (from * Reel.RATE), some, some.length / 2);
        int turns = 0;
        for (int i = 2; i < some.length; i += 2) if (some[i] >= 0 != some[i - 2] >= 0) turns++;
        return turns / 2.0 / (some.length / 2.0 / Reel.RATE);
    }

    @Test
    void makesTheVideo() throws Exception {
        Path filmed = film(120, 3), to = filmed.resolveSibling("slow.mov");
        Slow slow = Slow.of(360, 3000, 240);
        assertNotNull(slow);
        assertEquals(120, slow.rate());
        slow.make(filmed, to);
        try (Reel reel = Reel.open(to); Reel before = Reel.open(filmed)) {
            assertEquals(slow.out(3000), reel.length, 2);
            assertEquals(64, reel.width);
            // Every picture where it's slow, and never less than about 30 a second.
            int last = -1, most = 0, slowly = 0;
            for (int i = 0; i < reel.count(); i++) {
                int time = reel.time(i);
                assertTrue(time > last, "they come one after the other");
                if (last >= 0) most = Math.max(most, time - last);
                if (time > slow.out(1000) && time < slow.out(2000)) slowly++;
                last = time;
            }
            assertTrue(most <= 36, "no picture stays longer than " + most);
            assertEquals(120, slowly, 2);
            // In the middle of it there's what was filmed in the middle.
            try (NativeImage image = Jpeg.read(reel.frame(reel.at(slow.out(1500) / 1000)))) {
                assertEquals(127, image.getColorArgb(30, 40) >> 16 & 255, 6);
            }
            assertEquals(slow.out(3000) / 1000 * Reel.RATE, reel.samples, Reel.RATE / 100.0);
            assertEquals(880, pitch(before, 1), 8);
            assertEquals(880, pitch(reel, 0.01), 40);
            assertEquals(220, pitch(reel, slow.out(1300) / 1000), 8);
        }
    }

    /** A time-lapse that goes on and on keeps one of two pictures, and goes by twice as fast. */
    @Test
    void thins() throws Exception {
        Path file = Files.createTempDirectory("ophone-lapse").resolve("lapse.mov");
        try (Reel.Writer writer = new Reel.Writer(file, 64, 96)) {
            for (int i = 0; i < 40; i++) try (NativeImage image = ReelTest.plain(64, 96, i * 6 << 16)) {
                writer.frame(Jpeg.pack(image, 90), i * 33);
            }
            writer.thin();
            for (int i = 20; i < 30; i++) try (NativeImage image = ReelTest.plain(64, 96, i * 6 << 8)) {
                writer.frame(Jpeg.pack(image, 90), i * 33);
            }
            writer.finish(30 * 33);
        }
        try (Reel reel = Reel.open(file)) {
            assertEquals(30, reel.count());
            assertEquals(0, reel.samples);
            for (int i = 0; i < 30; i++) {
                assertEquals(i * 33, reel.time(i), 1);
                try (NativeImage image = Jpeg.read(reel.frame(i))) {
                    int color = image.getColorArgb(20, 20);
                    assertEquals(i < 20 ? i * 12 : 0, color >> 16 & 255, 8);
                    assertEquals(i < 20 ? 0 : i * 6, color >> 8 & 255, 8);
                }
            }
        }
    }
}
