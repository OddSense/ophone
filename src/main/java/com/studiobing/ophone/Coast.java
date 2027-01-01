package com.studiobing.ophone;

/** Where a piece of the map ends: what's known of it and right around it. The line along that is smooth, and it's found out once for all of its pictures. */
final class Coast {
    /** What's known starts and ends in steps of this many places. */
    static final int CELL = 8, CELLS = Atlas.SIZE / CELL;
    /** How many of those steps away something unknown still counts for the shape of the edge. */
    static final int AROUND = 7;
    private static final int WIDE = CELLS + 2 * AROUND, CORNERS = CELLS + 1;

    interface Known {
        boolean at(int x, int v);
    }

    private final boolean[] known = new boolean[WIDE * WIDE];
    /** At each corner of a cell how many cells away the next one is that isn't known, and how much of what's around there isn't. */
    private float[] corners;

    Coast(Known all) {
        for (int j = 0; j < WIDE; j++) for (int i = 0; i < WIDE; i++) known[j * WIDE + i] = all.at(i - AROUND, j - AROUND);
    }

    /** Whether nothing is different for a part of the piece. */
    boolean same(Coast other, int x, int v, int size) {
        int left = x / CELL, top = v / CELL, over = 2 * AROUND + Math.max(1, size / CELL);
        for (int j = top; j < top + over; j++) for (int i = left; i < left + over; i++) if (known[j * WIDE + i] != other.known[j * WIDE + i]) return false;
        return true;
    }

    /** Takes a moment, so it's only done in the background. */
    void find() {
        if (corners != null) return;
        float[] found = new float[CORNERS * CORNERS * 2], weights = new float[AROUND * 2];
        float all = 0;
        for (int i = 0; i < weights.length; i++) {
            float off = i - AROUND + 0.5F;
            all += weights[i] = (float) Math.exp(-off * off / 2 / 2.4F / 2.4F);
        }
        boolean clear = true;
        for (boolean one : known) clear &= one;
        for (int j = 0; j < CORNERS; j++) {
            for (int i = 0; i < CORNERS; i++) {
                float next = 9, part = 0;
                if (!clear) for (int b = 0; b < AROUND * 2; b++) {
                    for (int a = 0; a < AROUND * 2; a++) {
                        if (known[(j + b) * WIDE + i + a]) continue;
                        float dx = Math.max(0, Math.abs(a - AROUND + 0.5F) - 0.5F), dy = Math.max(0, Math.abs(b - AROUND + 0.5F) - 0.5F);
                        next = Math.min(next, (float) Math.sqrt(dx * dx + dy * dy));
                        part += weights[a] * weights[b];
                    }
                }
                found[(j * CORNERS + i) * 2] = next;
                found[(j * CORNERS + i) * 2 + 1] = part / all / all;
            }
        }
        corners = found;
    }

    /** Whether a part of the piece is so far inside that all of it is shown. */
    boolean inside(int x, int v, int size) {
        for (int j = v / CELL; j <= Math.min(CELLS, (v + size - 1) / CELL + 1); j++) {
            for (int i = x / CELL; i <= Math.min(CELLS, (x + size - 1) / CELL + 1); i++) if (corners[(j * CORNERS + i) * 2 + 1] > 0) return false;
        }
        return true;
    }

    /** How much of a place is shown: all or nothing, except right on the edge. */
    float there(float x, float v) {
        float part = at(x, v, 1);
        return part <= 0 ? 1 : Math.clamp(Math.min((at(x, v, 0) - 0.9F) * 10, (0.3F - part) / 0.016F), 0, 1);
    }

    private float at(float x, float v, int which) {
        int across = (int) (x / CELL), down = (int) (v / CELL), i = (down * CORNERS + across) * 2 + which, below = i + CORNERS * 2;
        float px = x / CELL - across, py = v / CELL - down, up = corners[i] + (corners[i + 2] - corners[i]) * px, low = corners[below] + (corners[below + 2] - corners[below]) * px;
        return up + (low - up) * py;
    }
}
