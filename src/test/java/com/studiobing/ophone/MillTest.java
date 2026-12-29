package com.studiobing.ophone;

import com.studiobing.ophone.web.Mill;
import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.texture.NativeImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Videos to .mp4 and back, in a real browser that nobody sees or hears. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class MillTest {
    private static void mill(Web web, Web.Milling job) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> wrong = new AtomicReference<>();
        web.mill(mill -> {
            job.with(mill);
            done.countDown();
        }, e -> {
            wrong.set(e);
            done.countDown();
        });
        assertTrue(done.await(100, TimeUnit.SECONDS), "it's done");
        if (wrong.get() != null) throw wrong.get();
    }

    static int unpack(Mill mill, Path from, Path to) throws IOException {
        Reel.Writer[] writer = new Reel.Writer[1];
        int length = mill.unpack(from, new Mill.Taker() {
            @Override
            public void shape(int width, int height) throws IOException {
                writer[0] = new Reel.Writer(to, width, height);
            }

            @Override
            public void picture(byte[] jpeg, int milliseconds) throws IOException {
                writer[0].frame(jpeg, milliseconds);
            }

            @Override
            public void sound(short[] samples, int count) throws IOException {
                writer[0].sound(samples, count);
            }
        }, part -> {
        });
        writer[0].finish(length);
        return length;
    }

    /** The color in the middle of a picture. */
    private static int middle(Reel reel, double seconds) throws IOException {
        try (NativeImage image = Jpeg.read(reel.frame(reel.at(seconds)))) {
            return image.getColorArgb(image.getWidth() / 2, image.getHeight() / 2);
        }
    }

    private static double loud(Reel reel, double from, double to) throws IOException {
        int count = (int) ((to - from) * Reel.RATE);
        short[] some = new short[count * 2];
        reel.sound(Math.round(from * Reel.RATE), some, count);
        double all = 0;
        for (short one : some) all += (double) one * one;
        return Math.sqrt(all / some.length);
    }

    @Test
    void there() throws Exception {
        Path pictures = Path.of(System.getProperty("pictures")), folder = Files.createTempDirectory("ophone-mill");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Web web = new Web(folder, new Web.Memory() {
            @Override
            public boolean linked(Site site) {
                return false;
            }

            @Override
            public void linked(Site site, boolean linked) {
            }
        }, List.of("--mute-audio"));
        try {
            Path from = LibraryTest.film(folder.resolve("from.mov"), 5, 1), to = pictures.resolve("mill.mp4"), quiet = pictures.resolve("mill-opus.mp4"), again = folder.resolve("again.mov");
            String index;
            try (Reel reel = Reel.open(from)) {
                index = reel.index();
            }
            long began = System.nanoTime();
            mill(web, mill -> {
                long start = System.nanoTime();
                mill.pack(from, index, to, false, part -> {
                });
                System.out.println("PACKED 5 s in " + (System.nanoTime() - start) / 1e9 + " s, " + Files.size(to) / 1000 + " KB, with the browser's start " + (System.nanoTime() - began) / 1e9 + " s");
                mill.pack(from, index, quiet, true, part -> {
                });
            });
            byte[] head = Files.readAllBytes(to);
            assertEquals("ftyp", new String(head, 4, 4));
            assertEquals("moov", new String(head, 32 + 4, 4), "the list comes first");
            mill(web, mill -> {
                long start = System.nanoTime();
                unpack(mill, to, again);
                System.out.println("UNPACKED in " + (System.nanoTime() - start) / 1e9 + " s");
            });
            try (Reel first = Reel.open(from); Reel second = Reel.open(again)) {
                assertEquals(first.width, second.width);
                assertEquals(first.height, second.height);
                assertEquals(first.seconds(), second.seconds(), 0.05);
                assertEquals(first.count(), second.count(), 1);
                assertTrue(second.samples > 4.9 * Reel.RATE, "" + second.samples);
                for (double at : new double[]{0.1, 1.5, 3, 4.9}) {
                    int a = middle(first, at), b = middle(second, at);
                    System.out.printf("AT %.1f %08x %08x, loud %.0f %.0f%n", at, a, b, loud(first, at - 0.05, at + 0.05), loud(second, at - 0.05, at + 0.05));
                    for (int shift = 0; shift < 24; shift += 8) assertEquals(a >> shift & 255, b >> shift & 255, 14, "at " + at);
                }
                // The tone starts with every second and is much quieter after a while.
                assertTrue(loud(second, 1.05, 1.1) > 3 * loud(second, 1.4, 1.5), "in time");
                assertTrue(loud(second, 0.8, 0.95) * 3 < loud(second, 1.05, 1.1), "in time");
            }
            // What other programs make, if there are some to try.
            for (String name : List.of("other.mp4", "turned.mp4", "hevc.mov")) {
                Path other = pictures.resolve(name);
                if (!Files.exists(other)) continue;
                mill(web, mill -> unpack(mill, other, pictures.resolve(name.replaceAll("\\..*", "") + "-back.mov")));
                try (Reel reel = Reel.open(pictures.resolve(name.replaceAll("\\..*", "") + "-back.mov"))) {
                    System.out.println("OTHER " + name + " " + reel.width + "x" + reel.height + " " + reel.seconds() + " s, " + reel.count() + " pictures, " + reel.samples + " samples");
                }
            }
            Path broken = folder.resolve("broken.mp4");
            Files.write(broken, new byte[5000]);
            Exception wrong = null;
            try {
                mill(web, mill -> unpack(mill, broken, folder.resolve("nothing.mov")));
            } catch (IOException e) {
                wrong = e;
            }
            assertTrue(wrong != null && wrong.getMessage().contains("Not a video"), "" + wrong);
            assertEquals(Web.State.FINE, web.state());
        } finally {
            web.close();
        }
    }
}
