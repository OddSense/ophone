package com.studiobing.ophone;

/**
 * What goes on in a furnace while nobody looks into it. It does one tick after the other in the same order as the game, so it's still right after hours.
 * Only what somebody puts in or takes out in the meantime is missing, until the furnace is opened again.
 */
final class Oven {
    enum End { DONE, EMPTY, FULL }

    /** What's still to cook, the pieces of fuel, what's ready, and how much of that has room. */
    int in, fuel, out, most = 64;
    /** How long the fire still burns, how long one more piece of fuel does, how long this piece is in it, and how long each takes. */
    int burn, lasts, spent, total = 200;
    /** How many come out of one. */
    int each = 1;

    private boolean fits() {
        return in > 0 && out + each <= most;
    }

    /** @return how many got ready */
    int step() {
        if (burn > 0) burn--;
        if (burn == 0 && (fuel == 0 || in == 0)) {
            spent = Math.max(0, spent - 2);
            return 0;
        }
        if (burn == 0 && fits() && lasts > 0) {
            burn = lasts;
            fuel--;
        }
        if (burn == 0 || !fits()) {
            spent = 0;
            return 0;
        }
        if (++spent < total) return 0;
        spent = 0;
        in--;
        out += each;
        return each;
    }

    /** Why nothing happens in it anymore, or null while something does. */
    @org.jspecify.annotations.Nullable End end() {
        return in == 0 ? End.DONE : !fits() ? End.FULL : burn > 1 || fuel > 0 && lasts > 0 ? null : End.EMPTY;
    }

    /** For how many ticks it can still cook, with what's in it. */
    private int fire() {
        return Math.max(0, burn - 1) + (int) Math.min(1_000_000, (long) fuel * lasts);
    }

    private int needs() {
        int count = Math.min(in, (most - out) / each);
        return count == 0 ? 0 : total - spent + (count - 1) * total;
    }

    /** Whether the fire goes out before everything's ready. */
    boolean lacks() {
        return fire() < needs();
    }

    /** In ticks, until it stops for one reason or another. */
    int left() {
        return Math.min(fire(), needs());
    }

    /** How much of it all is ready, from 0 to 1. */
    float part() {
        int all = in * each + out;
        return all == 0 ? 0 : (out + (float) spent / total * each) / all;
    }
}
