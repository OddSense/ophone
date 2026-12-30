package com.studiobing.ophone;

/**
 * Keeps a number between two others. Java's own way ends the game if the least is more than the most, and that's quickly so for something that has just
 * enough room, as numbers like these are never quite exact. Here the least counts then.
 */
public final class Within {
    private Within() {
    }

    public static float of(float value, float least, float most) {
        return Math.max(least, Math.min(most, value));
    }

    public static double of(double value, double least, double most) {
        return Math.max(least, Math.min(most, value));
    }

    public static int of(long value, int least, int most) {
        return (int) Math.max(least, Math.min(most, value));
    }

    public static long of(long value, long least, long most) {
        return Math.max(least, Math.min(most, value));
    }
}
