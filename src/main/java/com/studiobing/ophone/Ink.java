package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * One line that was drawn without lifting the pen. It's never changed after that, so boards from before a step back can share it, and what's worked out
 * from it only has to be worked out once. In files it's a short word and not a list of numbers, as a drawing has thousands of places.
 */
final class Ink {
    /** How many places one can have, and how fine they are: this many for each of a board's own pixels. */
    static final int MOST = 1500, FINE = 50;
    /** A smooth line has a place at least this often. */
    private static final float OFTEN = 0.7F;
    /** Turns that are sharper than this are corners and stay that way. */
    private static final float CORNER = 0.25F;

    /** 0 for black on white paper and white on black paper. */
    int color;
    float wide;
    /** Something can be seen through it. */
    boolean marker;
    private String way = "";

    private transient float @Nullable [] at, smooth;
    private transient float left, top, right, bottom;

    private Ink() {
    }

    Ink(int color, float wide, boolean marker, float[] places) {
        this.color = color;
        this.wide = wide;
        this.marker = marker;
        way = pack(places);
    }

    // ---------------------------------------------------------------- as a word

    /** Only how far it is from one place to the next is in it. */
    static String pack(float[] places) {
        var bytes = new ByteArrayOutputStream(places.length * 2);
        int[] last = new int[2];
        for (int i = 0; i + 1 < places.length && i < 2 * MOST; i += 2) for (int k = 0; k < 2; k++) {
            int now = Math.round(places[i + k] * FINE), by = now - last[k];
            last[k] = now;
            int rest = by << 1 ^ by >> 31;
            while ((rest & ~127) != 0) {
                bytes.write(rest & 127 | 128);
                rest >>>= 7;
            }
            bytes.write(rest);
        }
        return Base64.getEncoder().withoutPadding().encodeToString(bytes.toByteArray());
    }

    /** What can't be read is left out. */
    static float[] unpack(@Nullable String way) {
        byte[] bytes;
        try {
            bytes = way == null || way.length() > 16 * MOST ? new byte[0] : Base64.getDecoder().decode(way);
        } catch (IllegalArgumentException e) {
            return new float[0];
        }
        float[] places = new float[Math.min(2 * MOST, bytes.length)];
        int count = 0, from = 0;
        int[] last = new int[2];
        while (from < bytes.length && count < places.length) {
            int rest = 0, shift = 0;
            boolean ends = false;
            while (from < bytes.length && shift < 32 && !ends) {
                byte one = bytes[from++];
                rest |= (one & 127) << shift;
                shift += 7;
                ends = one >= 0;
            }
            if (!ends) break;
            int k = count & 1;
            last[k] += rest >>> 1 ^ -(rest & 1);
            float place = (float) last[k] / FINE;
            if (Math.abs(place) > Boards.FAR) break;
            places[count++] = place;
        }
        return java.util.Arrays.copyOf(places, count & ~1);
    }

    /** Whether it's something that can be drawn. */
    boolean fine() {
        return Float.isFinite(wide) && wide > 0 && wide < 200 && places().length >= 2;
    }

    // ---------------------------------------------------------------- its shape

    float[] places() {
        if (at == null) at = unpack(way);
        return at;
    }

    /** The same way without corners from one place to the next. */
    float[] smooth() {
        if (smooth == null) {
            smooth = soften(places());
            left = top = Float.MAX_VALUE;
            right = bottom = -Float.MAX_VALUE;
            for (int i = 0; i + 1 < smooth.length; i += 2) {
                left = Math.min(left, smooth[i] - wide / 2);
                right = Math.max(right, smooth[i] + wide / 2);
                top = Math.min(top, smooth[i + 1] - wide / 2);
                bottom = Math.max(bottom, smooth[i + 1] + wide / 2);
            }
        }
        return smooth;
    }

    float left() {
        smooth();
        return left;
    }

    float top() {
        smooth();
        return top;
    }

    float right() {
        smooth();
        return right;
    }

    float bottom() {
        smooth();
        return bottom;
    }

    Ink colored(int color) {
        return new Ink(color, wide, marker, places());
    }

    /** Somewhere else, and otherwise the same. */
    Ink moved(float right, float down) {
        float[] places = places().clone();
        for (int i = 0; i + 1 < places.length; i += 2) {
            places[i] += right;
            places[i + 1] += down;
        }
        return new Ink(color, wide, marker, places);
    }

    /** A curve through all places that goes on in the same direction at each. It doesn't leave the way, however far apart they are. */
    static float[] soften(float[] at) {
        int count = at.length / 2;
        if (count < 3) return at;
        // Which way the line goes at each place, coming and leaving.
        float[] in = new float[2 * count], out = new float[2 * count];
        for (int i = 0; i < count; i++) {
            float ax = i == 0 ? 0 : at[2 * i] - at[2 * i - 2], ay = i == 0 ? 0 : at[2 * i + 1] - at[2 * i - 1];
            float bx = i == count - 1 ? 0 : at[2 * i + 2] - at[2 * i], by = i == count - 1 ? 0 : at[2 * i + 3] - at[2 * i + 1];
            float a = (float) Math.hypot(ax, ay), b = (float) Math.hypot(bx, by);
            if (a > 0) {
                ax /= a;
                ay /= a;
            }
            if (b > 0) {
                bx /= b;
                by /= b;
            }
            if (a == 0 || b == 0 || ax * bx + ay * by < CORNER) {
                in[2 * i] = ax;
                in[2 * i + 1] = ay;
                out[2 * i] = bx;
                out[2 * i + 1] = by;
                continue;
            }
            // The one that's closer counts more.
            float x = ax * b + bx * a, y = ay * b + by * a, long_ = (float) Math.hypot(x, y);
            in[2 * i] = out[2 * i] = x / long_;
            in[2 * i + 1] = out[2 * i + 1] = y / long_;
        }
        float[] all = new float[Math.max(64, at.length * 2)];
        int size = 0;
        for (int i = 0; i + 1 < count; i++) {
            float x1 = at[2 * i], y1 = at[2 * i + 1], x2 = at[2 * i + 2], y2 = at[2 * i + 3], far = (float) Math.hypot(x2 - x1, y2 - y1);
            float bend = far == 0 ? 0 : Math.abs(out[2 * i] * in[2 * i + 3] - out[2 * i + 1] * in[2 * i + 2]) + Math.abs(out[2 * i] * (y2 - y1) - out[2 * i + 1] * (x2 - x1)) / far;
            int steps = bend < 0.01F ? 1 : Within.of((long) Math.ceil(far / OFTEN), 1, 24);
            if (size + 2 * steps + 2 > all.length) all = java.util.Arrays.copyOf(all, Math.max(all.length * 2, size + 2 * steps + 2));
            for (int k = 0; k < steps; k++) {
                float t = (float) k / steps, t2 = t * t, t3 = t2 * t, h1 = 2 * t3 - 3 * t2 + 1, h2 = t3 - 2 * t2 + t, h3 = 3 * t2 - 2 * t3, h4 = t3 - t2;
                all[size++] = h1 * x1 + h2 * far * out[2 * i] + h3 * x2 + h4 * far * in[2 * i + 2];
                all[size++] = h1 * y1 + h2 * far * out[2 * i + 1] + h3 * y2 + h4 * far * in[2 * i + 3];
            }
        }
        if (size + 2 > all.length) all = java.util.Arrays.copyOf(all, size + 2);
        all[size++] = at[2 * count - 2];
        all[size++] = at[2 * count - 1];
        return java.util.Arrays.copyOf(all, size);
    }

    /** Leaves out every place that's hardly off the line between others. */
    static float[] thin(float[] at, float off) {
        int count = at.length / 2;
        if (count < 3) return at;
        boolean[] stays = new boolean[count];
        stays[0] = stays[count - 1] = true;
        List<int[]> open = new ArrayList<>(List.of(new int[]{0, count - 1}));
        while (!open.isEmpty()) {
            int[] part = open.removeLast();
            float most = off;
            int which = -1;
            for (int i = part[0] + 1; i < part[1]; i++) {
                float far = far(at[2 * i], at[2 * i + 1], at[2 * part[0]], at[2 * part[0] + 1], at[2 * part[1]], at[2 * part[1] + 1]);
                if (far <= most) continue;
                most = far;
                which = i;
            }
            if (which < 0) continue;
            stays[which] = true;
            open.add(new int[]{part[0], which});
            open.add(new int[]{which, part[1]});
        }
        float[] thin = new float[at.length];
        int size = 0;
        for (int i = 0; i < count; i++) if (stays[i]) {
            thin[size++] = at[2 * i];
            thin[size++] = at[2 * i + 1];
        }
        return java.util.Arrays.copyOf(thin, size);
    }

    /** How far a place is from the line between two others. */
    static float far(float x, float y, float x1, float y1, float x2, float y2) {
        float dx = x2 - x1, dy = y2 - y1, long2 = dx * dx + dy * dy, part = long2 == 0 ? 0 : Within.of(((x - x1) * dx + (y - y1) * dy) / long2, 0, 1);
        return (float) Math.hypot(x - x1 - dx * part, y - y1 - dy * part);
    }

    /** Whether it goes through a circle around there. */
    boolean touches(float x, float y, float radius) {
        float[] at = smooth();
        float near = radius + wide / 2;
        if (x < left - radius || x > right + radius || y < top - radius || y > bottom + radius) return false;
        if (at.length == 2) return Math.hypot(x - at[0], y - at[1]) <= near;
        for (int i = 0; i + 3 < at.length; i += 2) if (far(x, y, at[i], at[i + 1], at[i + 2], at[i + 3]) <= near) return true;
        return false;
    }

    /** What's left of it once an eraser was there: itself, nothing, or the parts next to it. */
    List<Ink> without(float x, float y, float radius) {
        if (!touches(x, y, radius)) return List.of(this);
        float[] at = smooth();
        List<Ink> rest = new ArrayList<>();
        List<Float> part = new ArrayList<>();
        // Only the middle of the line counts, or thick ones would be gone before the eraser is there.
        float near = radius + wide * 0.2F, step = Math.max(0.15F, near / 3);
        for (int i = 0; i + 1 < at.length; i += 2) {
            boolean last = i + 3 >= at.length;
            float x2 = last ? at[i] : at[i + 2], y2 = last ? at[i + 1] : at[i + 3];
            int steps = last ? 1 : Within.of((long) Math.ceil(Math.hypot(x2 - at[i], y2 - at[i + 1]) / step), 1, 4000);
            for (int k = 0; k < steps; k++) {
                float px = at[i] + (x2 - at[i]) * k / steps, py = at[i + 1] + (y2 - at[i + 1]) * k / steps;
                if (Math.hypot(px - x, py - y) > near) {
                    part.add(px);
                    part.add(py);
                } else {
                    end(part, rest);
                }
            }
        }
        end(part, rest);
        return rest;
    }

    private void end(List<Float> part, List<Ink> rest) {
        if (part.size() >= 4) {
            float[] places = new float[part.size()];
            for (int i = 0; i < places.length; i++) places[i] = part.get(i);
            rest.add(new Ink(color, wide, marker, thin(places, 0.03F)));
        }
        part.clear();
    }
}
