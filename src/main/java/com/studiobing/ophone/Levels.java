package com.studiobing.ophone;

import java.util.Arrays;

/** How loud a sound is, several times a second, which is all that a picture of it needs. It grows while something's recorded. */
final class Levels {
    /** How many there are for each second. */
    static final int RATE = 20;
    /** The quietest that can still be seen, in decibels. */
    private static final float FLOOR = -46;
    /** Whoever draws them reads them while more are added, so the count always comes last. */
    private volatile byte[] all = new byte[RATE * 60];
    private volatile int count;
    private final int piece;
    private int peak, inside;

    /** @param rate of the sound */
    Levels(int rate) {
        piece = Math.max(1, rate / RATE);
    }

    void add(short[] sound, int length) {
        for (int i = 0; i < length; i++) {
            peak = Math.max(peak, Math.abs(sound[i]));
            if (++inside < piece) continue;
            byte[] now = all;
            if (count == now.length) all = now = Arrays.copyOf(now, now.length * 2);
            now[count] = (byte) Math.round(high(peak) * 255);
            count = count + 1;
            peak = inside = 0;
        }
    }

    /** Ears hear steps that are twice as loud as the same step, so that's how it's drawn. */
    private static float high(int peak) {
        if (peak <= 0) return 0;
        float part = 1 - (float) (20 * Math.log10(peak / 32768.0)) / FLOOR;
        return (float) Math.pow(Math.clamp(part, 0, 1), 1.5);
    }

    int count() {
        return count;
    }

    /** From 0 to 1, and 0 where there's nothing. */
    float at(int i) {
        return i < 0 || i >= count ? 0 : (all[i] & 255) / 255F;
    }
}
