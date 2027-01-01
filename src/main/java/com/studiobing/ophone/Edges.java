package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/** A shape without dents that others are cut off at, in the direction of a clock's hands. Whatever's drawn on all of the glass ends at its round corners. */
final class Edges {
    private static final int STEPS = 7;
    private final float[] at;

    private Edges(float[] at) {
        this.at = at;
    }

    /** All of the glass but for this much at its edge. */
    static Edges glass(float in, boolean round) {
        float left = Canvas.X + in, top = Canvas.Y + in, right = Canvas.RIGHT - in, bottom = Canvas.BOTTOM - in;
        if (!round) return new Edges(new float[]{left, top, right, top, right, bottom, left, bottom});
        float[] at = new float[8 * STEPS];
        // The real corners begin to bend earlier than a circle does.
        float near = Math.max(0.1F, Canvas.NEAR * 1.13F - in), far = Math.max(0.1F, Canvas.ROUND * 1.13F - in);
        for (int i = 0; i < 4 * STEPS; i++) {
            int corner = i / STEPS;
            boolean toRight = corner == 1 || corner == 2, low = corner > 1;
            double turn = Math.PI / 2 * (corner + (double) (i % STEPS) / (STEPS - 1));
            float r = toRight ? far : near, x = toRight ? right - r : left + r, y = low ? bottom - r : top + r;
            at[2 * i] = x - (float) Math.cos(turn) * r;
            at[2 * i + 1] = y - (float) Math.sin(turn) * r;
        }
        return new Edges(at);
    }

    /** All of its width, from here down to there. */
    static Edges between(float top, float bottom) {
        return new Edges(new float[]{Canvas.X, top, Canvas.RIGHT, top, Canvas.RIGHT, bottom, Canvas.X, bottom});
    }

    /** How far inside of one of its edges a place is. */
    private float inside(int edge, float x, float y) {
        int next = (edge + 2) % at.length;
        float dx = at[next] - at[edge], dy = at[next + 1] - at[edge + 1];
        return dx * (y - at[edge + 1]) - dy * (x - at[edge]);
    }

    boolean has(float x, float y) {
        for (int i = 0; i < at.length; i += 2) if (inside(i, x, y) < 0) return false;
        return true;
    }

    /** As much of a line as is in there: where it starts and where it ends, or null for nothing. */
    float @Nullable [] line(float[] line) {
        float from = 0, to = 1;
        for (int i = 0; i < at.length; i += 2) {
            float a = inside(i, line[0], line[1]), b = inside(i, line[2], line[3]);
            if (a < 0 && b < 0) return null;
            if (a < 0) from = Math.max(from, a / (a - b));
            else if (b < 0) to = Math.min(to, a / (a - b));
        }
        if (from >= to) return null;
        float dx = line[2] - line[0], dy = line[3] - line[1];
        return new float[]{line[0] + dx * from, line[1] + dy * from, line[0] + dx * to, line[1] + dy * to};
    }

    /** As much of a shape as is in there, x and y of each corner after each other. */
    float[] shape(float[] shape) {
        for (int i = 0; i < at.length && shape.length > 0; i += 2) shape = half(shape, i);
        return shape;
    }

    private float[] half(float[] shape, int edge) {
        float[] to = new float[shape.length * 2 + 4];
        int count = 0;
        for (int i = 0; i < shape.length; i += 2) {
            int next = (i + 2) % shape.length;
            float a = inside(edge, shape[i], shape[i + 1]), b = inside(edge, shape[next], shape[next + 1]);
            if (a >= 0) {
                to[count++] = shape[i];
                to[count++] = shape[i + 1];
            }
            if (a < 0 != b < 0) {
                float part = a / (a - b);
                to[count++] = shape[i] + (shape[next] - shape[i]) * part;
                to[count++] = shape[i + 1] + (shape[next + 1] - shape[i + 1]) * part;
            }
        }
        return java.util.Arrays.copyOf(to, count);
    }

    /** Draws as much of it as is in there, whichever way around it goes. */
    void fill(Canvas c, float[] shape, int color) {
        float[] cut = shape(shape);
        int n = cut.length / 2;
        if (n < 3) return;
        float turn = 0;
        for (int i = 0; i < n; i++) {
            int next = (i + 1) % n;
            turn += cut[2 * i] * cut[2 * next + 1] - cut[2 * next] * cut[2 * i + 1];
        }
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) {
            int from = turn > 0 ? i : n - 1 - i;
            xs[i] = cut[2 * from];
            ys[i] = cut[2 * from + 1];
        }
        c.shape(xs, ys, color);
    }
}
