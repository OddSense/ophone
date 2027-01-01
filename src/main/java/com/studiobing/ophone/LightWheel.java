package com.studiobing.ophone;

import org.joml.Vector2f;

/**
 * The lights for a portrait: small cubes on a large wheel, each lit the way somebody would be. The chosen one is on top of it, and the others only come out
 * while a finger turns it.
 */
final class LightWheel {
    private static final float ROUND = 92, STEP = 11.2F, LARGE = 3.9F, SMALL = 2.9F;
    private static final float[] X = {0, 0.866F, 0.866F, 0, -0.866F, -0.866F}, Y = {-1, -0.5F, 0.5F, 1, 0.5F, -0.5F};
    /** The top, the left, and the right of each cube. */
    private static final int[][] SHADES = {
        {0xFFF4F4F6, 0xFFC6C6CB, 0xFF8A8A90}, {0xFFFFFFFF, 0xFFF1F1F3, 0xFFDCDCE0}, {0xFFF4F4F6, 0xFF9A9AA0, 0xFF333337},
        {0xFFFFE9B8, 0xFF2B2B2E, 0xFF1B1B1D}, {0xFFE4E4E8, 0xFF2B2B2E, 0xFF1B1B1D}, {0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF}};

    /** Where the wheel is on its way to the chosen one. */
    private float row = -1, from;
    private boolean held, moved;
    private final Pull open = new Pull();

    static boolean has(Vector2f at, float y) {
        return Math.abs(at.y - y) < 6.5F;
    }

    void down() {
        held = true;
        moved = false;
        from = row;
    }

    /**
     * @param right how far the finger is from where it started
     * @return the one that's on top now, which can be seen right away
     */
    Portrait.Light drag(float right) {
        moved = true;
        row = Within.of(from - right / STEP, -0.4F, Portrait.Light.values().length - 0.6F);
        return Portrait.Light.values()[Within.of(Math.round(row), 0, Portrait.Light.values().length - 1)];
    }

    /** @return the one that's chosen now */
    Portrait.Light up(Vector2f at, Portrait.Light was) {
        held = false;
        int to = moved ? Math.round(row) : Math.round(row + (at.x - Canvas.MIDDLE) / STEP);
        return Math.abs(at.x - Canvas.MIDDLE) > 34 && !moved ? was : Portrait.Light.values()[Within.of(to, 0, Portrait.Light.values().length - 1)];
    }

    static Portrait.Light next(Portrait.Light from, int by) {
        return Portrait.Light.values()[Within.of(from.ordinal() + by, 0, Portrait.Light.values().length - 1)];
    }

    /** @param all whether every one of them always shows */
    void draw(Canvas c, Portrait.Light chosen, float y, float seconds, boolean all) {
        if (row < 0 || !held) row = row < -0.5F ? chosen.ordinal() : Phone.toward(row, chosen.ordinal(), seconds * 14);
        boolean near = c.mouse != null && has(c.mouse, y) && Math.abs(c.mouse.x - Canvas.MIDDLE) < 30;
        open.go(all || held || near, seconds * 11);
        for (Portrait.Light one : Portrait.Light.values()) {
            float off = one.ordinal() - row, angle = off * STEP / ROUND, away = Math.abs(off), clear = Math.max(1 - away, open.part) * Within.of(3.1F - away, 0, 1);
            if (clear < 0.02F) continue;
            float size = LARGE + (SMALL - LARGE) * Math.min(1, away), x = Canvas.MIDDLE + (float) Math.sin(angle) * ROUND, down = y + (1 - (float) Math.cos(angle)) * ROUND;
            c.disc(x, down, size + 1.5F, Math.round(0x66 * clear) << 24);
            cube(c, one, x, down, size, clear);
        }
    }

    /** Three sides of a cube, seen from one of its corners. */
    static void cube(Canvas c, Portrait.Light light, float x, float y, float size, float clear) {
        int[] shades = SHADES[light.ordinal()];
        side(c, x, y, size, new int[]{0, 1, -1, 5}, shades[0], clear);
        side(c, x, y, size, new int[]{5, -1, 3, 4}, shades[1], clear);
        side(c, x, y, size, new int[]{-1, 1, 2, 3}, shades[2], clear);
        // Without a line between them, the last one's just white, and the ones on a stage would be lost in the dark.
        int line = Math.round(255 * clear) << 24 | (light == Portrait.Light.HIGH_KEY ? 0x9A9AA0 : light.alone() ? 0xB4B4BA : 0x1C1C1E);
        float thin = size * (light.alone() ? 0.09F : 0.06F);
        for (int i = 1; i < 6; i += 2) c.line(x, y, x + X[i] * size, y + Y[i] * size, thin, line);
        if (light.alone()) for (int i = 0; i < 6; i++) c.line(x + X[i] * size, y + Y[i] * size, x + X[(i + 1) % 6] * size, y + Y[(i + 1) % 6] * size, thin, line);
    }

    /** @param corners around it, where -1 is the middle */
    private static void side(Canvas c, float x, float y, float size, int[] corners, int color, float clear) {
        float[] xs = new float[4], ys = new float[4];
        for (int i = 0; i < 4; i++) {
            xs[i] = x + (corners[i] < 0 ? 0 : X[corners[i]] * size);
            ys[i] = y + (corners[i] < 0 ? 0 : Y[corners[i]] * size);
        }
        c.shape(xs, ys, Math.round(255 * clear) << 24 | color & 0xFFFFFF);
    }
}
