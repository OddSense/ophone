package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The player's voice in videos, with a microphone that's made up. */
class SpeechTest {
    private static final int RATE = Reel.RATE, PIECE = RATE / 25;

    /** A microphone and a clock that only go on when they're told to. */
    private static final class Room implements Microphone {
        Ear ear;
        long now = 5000, at;
        boolean closed;

        @Override
        public Open listen(int rate, Ear ear) {
            assertEquals(RATE, rate);
            this.ear = ear;
            return () -> closed = true;
        }

        /** @param loud from 0 to 1, on top of the noise of any room */
        void hear(double seconds, double loud, double noise) {
            java.util.Random random = new java.util.Random(at);
            for (int i = 0; i < Math.round(seconds * 25); i++) {
                short[] some = new short[PIECE];
                for (int j = 0; j < PIECE; j++, at++) some[j] = (short) Math.round(32767 * (loud * Math.sin(at * 2 * Math.PI * 300 / RATE) + noise * random.nextGaussian()));
                now += 40;
                ear.heard(some, PIECE);
            }
        }
    }

    private static double loud(float[] mix, double from, double to) {
        double sum = 0;
        int first = (int) (from * RATE), last = (int) (to * RATE);
        for (int i = first; i < last; i++) sum += mix[i * 2] * mix[i * 2];
        return Math.sqrt(sum / (last - first));
    }

    private static float[] all(Speech speech, double seconds) throws Exception {
        speech.end();
        float[] mix = new float[(int) (seconds * RATE) * 2];
        // In pieces, like it's done for a long video.
        for (int from = 0; from < mix.length / 2; from += 70_001) {
            int some = Math.min(70_001, mix.length / 2 - from);
            float[] part = new float[some * 2];
            speech.add(part, from, some);
            System.arraycopy(part, 0, mix, from * 2, part.length);
        }
        speech.close();
        return mix;
    }

    private static long files() throws Exception {
        try (var all = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return all.filter(file -> file.toString().endsWith(".voice")).count();
        }
    }

    @Test
    void words() throws Exception {
        long before = files();
        Room room = new Room();
        Speech speech = new Speech(room, () -> room.now, 5000);
        // It takes a moment to wake up, and then there's a word in the third second.
        room.now += 400;
        room.hear(1.6, 0, 0.002);
        room.hear(1, 0.05, 0.002);
        room.hear(2, 0, 0.002);
        float[] mix = all(speech, 5);
        assertTrue(room.closed);
        System.out.printf("SPEECH before %.4f, word %.4f, after %.4f%n", loud(mix, 0.5, 1.8), loud(mix, 2.1, 2.9), loud(mix, 3.6, 5));
        assertEquals(0, loud(mix, 0, 0.39), "nothing was heard yet");
        assertEquals(0.13, loud(mix, 2.1, 2.9), 0.03, "as loud as voices are in videos");
        assertTrue(loud(mix, 0.5, 1.8) < 0.002 && loud(mix, 3.6, 5) < 0.002, "the room isn't louder because of that");
        assertTrue(loud(mix, 2.0, 2.04) > 0.09, "it doesn't miss the start");
        for (int i = 0; i < mix.length; i += 2) assertEquals(mix[i], mix[i + 1], "it's in the middle");
        assertEquals(before, files(), "nothing's left of it");
    }

    @Test
    void whispers() throws Exception {
        Room room = new Room();
        Speech speech = new Speech(room, () -> room.now, 5000);
        room.hear(1, 0, 0.0005);
        room.hear(1, 0.015, 0.0005);
        room.hear(1, 0, 0.0005);
        float[] mix = all(speech, 3);
        assertTrue(loud(mix, 1.1, 1.9) > 0.07, "a quiet microphone gets louder, " + loud(mix, 1.1, 1.9));
        // Somebody who shouts all the time.
        Room loud = new Room();
        speech = new Speech(loud, () -> loud.now, 5000);
        loud.hear(3, 0.9, 0.001);
        mix = all(speech, 3);
        assertTrue(loud(mix, 0.2, 2.8) > 0.2 && loud(mix, 0.2, 2.8) < 0.5, "" + loud(mix, 0.2, 2.8));
        // And nobody at all.
        Room empty = new Room();
        speech = new Speech(empty, () -> empty.now, 5000);
        empty.hear(3, 0, 0.002);
        assertTrue(loud(all(speech, 3), 0, 3) < 0.002);
    }

    /** Every word stays where it belongs, also when the microphone's clock is another one or something got lost. */
    @Test
    void time() throws Exception {
        Room room = new Room();
        Speech speech = new Speech(room, () -> room.now, 5000);
        room.hear(1, 0, 0.001);
        room.now += 1000;
        room.hear(0.4, 0.1, 0.001);
        // It's faster than the computer for a while.
        for (int i = 0; i < 20; i++) {
            room.hear(0.04, 0, 0.001);
            room.now -= 40;
        }
        room.now += 1000;
        room.hear(0.4, 0.1, 0.001);
        room.hear(1, 0, 0.001);
        double end = (room.now - 5000) / 1000.0;
        float[] mix = all(speech, end);
        assertTrue(loud(mix, 2.05, 2.35) > 0.09 && loud(mix, 1.2, 1.9) < 0.002);
        assertTrue(loud(mix, end - 1.35, end - 1.05) > 0.09, "the second one, " + loud(mix, end - 1.35, end - 1.05));
        assertTrue(loud(mix, end - 0.5, end) < 0.002);
    }

    /** Without a sign on the phone it's as if nobody was there. */
    @Test
    void unseen() throws Exception {
        Room room = new Room();
        Speech speech = new Speech(room, () -> room.now, 5000);
        room.hear(0.6, 0.1, 0);
        Thread.sleep(1100);
        room.hear(0.6, 0.1, 0);
        speech.seen();
        room.hear(0.6, 0.1, 0);
        float[] mix = all(speech, 1.8);
        assertTrue(loud(mix, 0.1, 0.55) > 0.09 && loud(mix, 1.3, 1.75) > 0.09);
        assertEquals(0, loud(mix, 0.61, 1.19), 1e-3);
    }

    @Test
    void nobody() throws Exception {
        Room room = new Room();
        Speech speech = new Speech(room, () -> room.now, 5000);
        assertTrue(!speech.silent());
        // Without permission it's nothing at all.
        room.hear(3.2, 0, 0);
        assertTrue(speech.silent());
        room.hear(0.2, 0.1, 0);
        assertTrue(!speech.silent());
        room.ear.gone();
        assertTrue(speech.silent());
        speech.close();
        speech.close();
        room.ear.heard(new short[PIECE], PIECE);
    }
}
