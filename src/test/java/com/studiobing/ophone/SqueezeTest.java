package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Photos and videos made small enough to be sent, and what comes in from others. */
class SqueezeTest {
    /** Something that moves, with a tone. */
    private record Film(int wide, int high, int length, int each, boolean loud) implements Squeeze.From {
        @Override
        public int count() {
            return length / each;
        }

        @Override
        public int time(int at) {
            return at * each;
        }

        @Override
        public byte[] picture(int at) throws IOException {
            BufferedImage image = new BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB);
            var g = image.createGraphics();
            g.setPaint(new java.awt.GradientPaint(0, 0, Color.ORANGE, wide, high, Color.BLUE));
            g.fillRect(0, 0, wide, high);
            Random random = new Random(at / 10);
            for (int i = 0; i < 300; i++) {
                g.setColor(new Color(random.nextInt(0xFFFFFF)));
                g.fillRect((random.nextInt(wide) + at * 7) % wide, random.nextInt(high), 30, 30);
            }
            g.dispose();
            return Prints.jpeg(image, 0.9F);
        }

        @Override
        public long samples() {
            return (long) length * Squeeze.RATE / 1000;
        }

        static double tone(long at) {
            return Math.sin(at * 2 * Math.PI * 440 / Squeeze.RATE) * 9000;
        }

        @Override
        public void sound(long from, short[] to, int count) {
            for (int i = 0; i < count; i++) to[i * 2] = to[i * 2 + 1] = loud ? (short) tone(from + i) : 0;
        }
    }

    private static final class Out implements Squeeze.To {
        final List<Integer> times = new ArrayList<>();
        final List<Short> sound = new ArrayList<>();
        int length;

        @Override
        public void picture(byte[] jpeg, int time) {
            times.add(time);
        }

        @Override
        public void sound(short[] both, int count) {
            for (int i = 0; i < count; i++) sound.add(both[i * 2]);
        }

        @Override
        public void finish(int length) {
            this.length = length;
        }
    }

    @Test
    void videos() throws Exception {
        Path folder = Files.createTempDirectory("ophone-squeeze"), packed = folder.resolve("one.packed");
        Film film = new Film(720, 960, 4000, 33, true);
        Squeeze.pack(film, packed, 1_200_000);
        assertTrue(Files.size(packed) <= 1_200_000 && Files.size(packed) > 300_000, "" + Files.size(packed));
        Out out = new Out();
        int[] size = new int[2];
        Squeeze.unpack(packed, (wide, high) -> {
            size[0] = wide;
            size[1] = high;
            return out;
        });
        assertEquals(4000, out.length);
        assertEquals(0.75F, (float) size[0] / size[1], 0.01F);
        assertTrue(out.times.getLast() > 3800 && out.times.size() > 20, out.times.toString());
        assertEquals(4000 * Squeeze.RATE / 1000, out.sound.size(), 2);
        // The tone is still the same one, and nearly as clean.
        double off = 0, all = 0;
        for (int i = 2000; i < out.sound.size() - 2000; i++) {
            off += Math.pow(out.sound.get(i) - Film.tone(i - 1), 2);
            all += Math.pow(Film.tone(i - 1), 2);
        }
        assertTrue(Math.sqrt(off / all) < 0.12, "how far off: " + Math.sqrt(off / all));

        // Very long, with very little room.
        Squeeze.pack(new Film(320, 240, 90_000, 200, false), packed, 1_500_000);
        assertTrue(Files.size(packed) <= 1_500_000);
        Out lots = new Out();
        Squeeze.unpack(packed, (wide, high) -> lots);
        assertEquals(Squeeze.LONGEST, lots.length);
        assertTrue(lots.times.getLast() > 50_000, "it doesn't stop early: " + lots.times.getLast());
    }

    /** Whatever somebody sends instead of a video. */
    @Test
    void broken() throws Exception {
        Path folder = Files.createTempDirectory("ophone-squeeze"), packed = folder.resolve("one.packed"), bad = folder.resolve("bad.packed");
        Squeeze.pack(new Film(300, 400, 600, 50, true), packed, 400_000);
        byte[] fine = Files.readAllBytes(packed);
        Random random = new Random(5);
        int refused = 0;
        for (int i = 0; i < 120; i++) {
            byte[] changed = i < 60 ? java.util.Arrays.copyOf(fine, random.nextInt(fine.length)) : fine.clone();
            if (i >= 60) for (int j = 0; j < 4; j++) changed[random.nextInt(i < 90 ? 40 : changed.length)] = (byte) random.nextInt();
            Files.write(bad, changed);
            try {
                Squeeze.unpack(bad, (wide, high) -> new Out());
            } catch (IOException e) {
                refused++;
            }
        }
        assertTrue(refused > 80, "only ever refused, and nothing else: " + refused);
        for (byte[] what : new byte[][]{{}, "GIF89a".getBytes(), new byte[5000], "<svg/>".getBytes()}) assertThrows(IOException.class, () -> Prints.read(what, 100));
    }
}
