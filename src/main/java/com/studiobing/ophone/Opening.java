package com.studiobing.ophone;

import org.joml.Vector2f;

/** How far open the lens is, which decides how soft everything behind somebody gets: a row of ticks under a mark, from a lot to hardly anything. */
final class Opening {
    private static final float STEP = 2.7F;
    /** Where the finger took it, and where the row is on its way to what's chosen. */
    private float from, row = -1;

    static boolean has(Vector2f at, float y) {
        return Math.abs(at.y - y) < 5.5F;
    }

    void down(float f) {
        from = Portrait.stop(f);
    }

    float drag(float right) {
        return Portrait.STOPS[Within.of(Math.round(from - right / STEP), 0, Portrait.STOPS.length - 1)];
    }

    static float next(float f, int by) {
        return Portrait.STOPS[Within.of(Portrait.stop(f) + by, 0, Portrait.STOPS.length - 1)];
    }

    /** @param usual what gets a dot, as that's how it was */
    void draw(Canvas c, float f, float usual, float y, float seconds) {
        int chosen = Portrait.stop(f), dot = Portrait.stop(usual);
        row = row < 0 ? chosen : Phone.toward(row, chosen, seconds * 22);
        for (int i = 0; i < Portrait.STOPS.length; i++) {
            float x = Canvas.MIDDLE + (i - row) * STEP, far = Math.abs(x - Canvas.MIDDLE), clear = 1 - Math.max(0, far - 12) / 14;
            if (clear <= 0) continue;
            c.box(x - 0.13F, y - 1.6F, 0.26F, 3.2F, 0.13F, Math.round((i % 3 == 0 ? 235 : 120) * clear) << 24 | 0xFFFFFF);
            if (i == dot && dot != chosen) c.disc(x, y - 3, 0.55F, Math.round(255 * clear) << 24 | 0xFFFFFF);
        }
        c.box(Canvas.MIDDLE - 0.25F, y - 2.8F, 0.5F, 5.6F, 0.25F, Canvas.YELLOW);
    }
}
