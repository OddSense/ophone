package com.studiobing.ophone;

import net.minecraft.util.Util;

/** One step deeper into an app comes in from the right over the one before, and the way back goes out there. */
final class Slide {
    private static final int LONG = 260;
    private long since = -LONG;
    private boolean deeper;

    void go(boolean deeper) {
        this.deeper = deeper;
        since = Util.getMeasuringTimeMs();
    }

    /** Whether there are two to be seen. */
    boolean moves() {
        return Util.getMeasuringTimeMs() - since < LONG;
    }

    /** How much of what's deeper is there, from 0 to 1. */
    float depth() {
        float part = Math.min(1, (Util.getMeasuringTimeMs() - since) / (float) LONG);
        part = 1 - (1 - part) * (1 - part) * (1 - part);
        return deeper ? part : 1 - part;
    }

    void stop() {
        since = -LONG;
    }

    /** @param before what was there, and what's there now. Each fills the glass. */
    void draw(Canvas c, Runnable before, Runnable now) {
        float part = Math.min(1, (Util.getMeasuringTimeMs() - since) / (float) LONG);
        if (part >= 1) {
            now.run();
            return;
        }
        part = 1 - (1 - part) * (1 - part) * (1 - part);
        float right = Canvas.WIDTH * (deeper ? 1 - part : part);
        aside(c, (right - Canvas.WIDTH) * 0.3F, Canvas.X, Canvas.X + right, deeper ? before : now);
        c.rect(Canvas.X, Canvas.Y, right, Canvas.HEIGHT, Math.round(0x40 * (1 - right / Canvas.WIDTH)) << 24);
        aside(c, right, Canvas.X + right, Canvas.RIGHT, deeper ? now : before);
        c.cover();
    }

    /** Draws a page this far to the right, and only what's between two places of the glass. */
    private static void aside(Canvas c, float far, float from, float to, Runnable what) {
        if (to <= from) return;
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + far * was.size(), was.y(), was.size()));
        c.sides(from - far, to - far);
        what.run();
        c.sides(Canvas.X, Canvas.RIGHT);
        c.paint.shift(was);
    }
}
