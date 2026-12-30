package com.studiobing.ophone;

import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What recordings and montages sound like. All of it is only looked at, never played. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class HearTest {
    private static final Identifier BOW = Identifier.ofVanilla("sounds/random/bow.ogg"), LEVEL = Identifier.ofVanilla("sounds/random/levelup.ogg");

    private static Identifier file(Identifier id) {
        return id;
    }

    /** How loud each ear is in a part of it. */
    private static double[] loud(short[] samples, double from, double to) {
        double[] all = new double[2];
        int first = (int) (from * Reel.RATE), last = (int) (to * Reel.RATE);
        for (int i = first; i < last; i++) for (int ear = 0; ear < 2; ear++) all[ear] += (double) samples[i * 2 + ear] * samples[i * 2 + ear];
        return new double[]{Math.sqrt(all[0] / (last - first)), Math.sqrt(all[1] / (last - first))};
    }

    @Test
    @SuppressWarnings("unchecked")
    void world() throws Exception {
        Studio.open();
        Hearing ears = new Hearing();
        ears.files = id -> MusicTest.asset(id.getNamespace() + "/" + id.getPath());
        Hearing.Take take = ears.listen(1000);
        Field head = Hearing.Take.class.getDeclaredField("head");
        head.setAccessible(true);
        // Looks south, so west is on the right.
        ((List<double[]>) head.get(take)).add(new double[]{0, 0, 64, 0, 0});
        ears.hear(file(BOW), 2000, -5, 64, 0, 1, 1, 16);
        ears.hear(file(BOW), 3000, 5, 64, 0, 1, 1, 16);
        ears.hear(file(LEVEL), 4000, 0, 64, 1, 0.5F, 1, 16);
        ears.hear(file(BOW), 6000, 100, 64, 0, 1, 1, 16);
        take.end();
        Path to = Files.createTempFile("ophone", ".mov");
        try (Reel.Writer writer = new Reel.Writer(to, 16, 16)) {
            writer.frame(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9}, 0);
            take.write(writer, 7000);
            writer.finish(7000);
        }
        try (Reel reel = Reel.open(to)) {
            assertEquals(7 * Reel.RATE, reel.samples);
            short[] all = new short[(int) reel.samples * 2];
            reel.sound(0, all, (int) reel.samples);
            double[] quiet = loud(all, 0, 0.98), right = loud(all, 1, 1.3), left = loud(all, 2, 2.3), level = loud(all, 3, 3.6), far = loud(all, 5.5, 7);
            System.out.printf("HEARD quiet %.0f, right %.0f %.0f, left %.0f %.0f, level %.0f %.0f, far %.0f%n", quiet[0], right[0], right[1], left[0], left[1], level[0], level[1], far[0]);
            assertTrue(quiet[0] < 1 && far[0] < 1);
            assertTrue(right[1] > 2 * right[0], "it's on the right");
            assertTrue(left[0] > 2 * left[1], "it's on the left");
            assertEquals(level[0], level[1], level[0] / 5, "it's in front");
            assertTrue(level[0] > 200);
        }
        Files.delete(to);
    }

    /** A second after the other while it goes on, as for a live, is the same as all of it afterwards. */
    @Test
    @SuppressWarnings("unchecked")
    void parts() throws Exception {
        Studio.open();
        Hearing ears = new Hearing();
        ears.files = id -> MusicTest.asset(id.getNamespace() + "/" + id.getPath());
        Hearing.Take take = ears.listen(1000), whole = ears.listen(1000);
        Field head = Hearing.Take.class.getDeclaredField("head");
        head.setAccessible(true);
        for (Hearing.Take one : List.of(take, whole)) ((List<double[]>) head.get(one)).add(new double[]{0, 0, 64, 0, 0});
        short[][] parts = new short[6][];
        for (int i = 0; i < 6; i++) {
            if (i == 1) ears.hear(file(BOW), 2300, -5, 64, 0, 1, 1, 16);
            if (i == 2) ears.hear(file(LEVEL), 3700, 0, 64, 1, 0.5F, 1, 16);
            var part = take.part((long) i * Reel.RATE, Reel.RATE);
            parts[i] = part == null ? null : part.get();
        }
        assertEquals(null, parts[0], "nothing to hear");
        double[] bow = loud(parts[1], 0.3, 0.6);
        assertTrue(bow[1] > 2 * bow[0], "it's on the right");
        Path to = Files.createTempFile("ophone", ".mov");
        try (Reel.Writer writer = new Reel.Writer(to, 16, 16)) {
            writer.frame(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9}, 0);
            whole.write(writer, 6000);
            writer.finish(6000);
        }
        try (Reel reel = Reel.open(to)) {
            short[] all = new short[6 * Reel.RATE * 2];
            reel.sound(0, all, 6 * Reel.RATE);
            for (int i = 1; i < 6; i++) if (parts[i] != null) for (int at = 0; at < parts[i].length; at++) assertEquals(all[i * Reel.RATE * 2 + at], parts[i][at], 2, "part " + i + " at " + at);
            assertTrue(loud(parts[3], 0, 0.3)[0] > 100, "it goes on into the next part");
        }
        Files.delete(to);
        take.end();
        whole.end();
    }

    @Test
    void montage() throws Exception {
        Studio.open();
        Path film = LibraryTest.film(Files.createTempFile("ophone", ".mov"), 3, 1);
        Montage montage = new Montage();
        Montage.Piece one = new Montage.Piece(), two = new Montage.Piece(), three = new Montage.Piece();
        one.file = two.file = "film.mov";
        one.whole = one.to = two.whole = two.to = 3;
        two.speed = 2;
        two.reversed = true;
        three.file = "still.png";
        montage.pieces.addAll(List.of(one, two, three));
        Montage.Song song = new Montage.Song();
        song.path = "music/game/sweden";
        song.start = 40;
        song.whole = 215;
        song.from = 4.5;
        song.to = 7.5;
        montage.songs.add(song);
        assertEquals(7.5, montage.seconds(), 0.001);
        Mixer mixer = new Mixer(montage, name -> film, id -> MusicTest.asset(id.getNamespace() + "/" + id.getPath()));
        int all = (int) mixer.samples();
        short[] whole = new short[all * 2];
        long began = System.nanoTime();
        mixer.read(0, whole, all);
        System.out.printf("MIXED 7.5 s in %.0f ms%n", (System.nanoTime() - began) / 1e6);
        // The tone is loud at the start of each second, and backwards at twice the speed that's half a second later.
        assertTrue(loud(whole, 1.02, 1.1)[0] > 3 * loud(whole, 1.5, 1.9)[0]);
        System.out.printf("BACKWARDS %.0f %.0f %.0f%n", loud(whole, 3.02, 3.3)[0], loud(whole, 3.45, 3.49)[0], loud(whole, 3.52, 3.8)[0]);
        assertTrue(loud(whole, 3.45, 3.49)[0] > 3 * loud(whole, 3.1, 3.3)[0]);
        assertTrue(loud(whole, 5, 6)[0] > 50, "the song");
        // Any part of it is the same as in all of it, also after going back.
        for (double from : new double[]{5.2, 0.4, 6.1, 4.4}) {
            short[] part = new short[Reel.RATE];
            mixer.read((long) (from * Reel.RATE), part, Reel.RATE / 2);
            int first = (int) (from * Reel.RATE) * 2;
            if (from < 4) assertArrayEquals(java.util.Arrays.copyOfRange(whole, first, first + part.length), part, "from " + from);
            else {
                double a = loud(part, 0, 0.5)[0], b = loud(whole, from, from + 0.5)[0];
                assertEquals(b, a, b * 0.05 + 5, "from " + from);
            }
        }
        mixer.close();
        short[] after = new short[200];
        after[0] = 9;
        mixer.read(0, after, 100);
        assertEquals(0, after[0]);
    }
}
