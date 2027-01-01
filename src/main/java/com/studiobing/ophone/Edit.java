package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.util.Objects;

/**
 * What somebody has changed about a photo: its colors, and which part of it is left. The photo from before is kept, so all of it can be changed again
 * or taken back later.
 */
final class Edit {
    Grade grade = new Grade();
    /** How often it's turned to the right by a quarter, whether left and right are swapped after that, and how far it leans, in degrees. */
    int turns;
    boolean mirrored;
    float lean;
    /** Which part of that is left, from 0 to 1. */
    float left, top, right = 1, bottom = 1;
    /** Only for a portrait: how soft it is and in which light, or null for how it was taken. */
    Portrait.@Nullable Style portrait;

    Edit copy() {
        Edit copy = new Edit();
        copy.grade = grade.copy();
        copy.turns = turns;
        copy.mirrored = mirrored;
        copy.lean = lean;
        copy.left = left;
        copy.top = top;
        copy.right = right;
        copy.bottom = bottom;
        copy.portrait = portrait;
        return copy;
    }

    boolean same(Edit other) {
        return grade.same(other.grade) && turns == other.turns && mirrored == other.mirrored && lean == other.lean && left == other.left && top == other.top && right == other.right && bottom == other.bottom && Objects.equals(portrait, other.portrait);
    }

    boolean plain() {
        return same(new Edit());
    }

    Edit mended() {
        grade = grade == null ? new Grade() : grade.mended();
        turns = Math.floorMod(turns, 4);
        if (portrait != null && !portrait.fine()) portrait = null;
        lean = Float.isFinite(lean) ? Math.clamp(lean, -45, 45) : 0;
        if (!(left >= 0 && right <= 1 && top >= 0 && bottom <= 1 && right - left > 0.01F && bottom - top > 0.01F)) {
            left = top = 0;
            right = bottom = 1;
        }
        return this;
    }

    /** How wide it is for its height once it's turned, before anything's cut off. */
    float shape(float before) {
        return turns % 2 == 0 ? before : 1 / before;
    }

    /** How much larger it has to be when it leans, so there are no empty corners. */
    static float grown(float shape, float lean) {
        double angle = Math.toRadians(Math.abs(lean)), wide = Math.max(shape, 1 / shape);
        return (float) (Math.cos(angle) + wide * Math.sin(angle));
    }

    /**
     * Where in the original a place of the finished picture comes from.
     *
     * @param x from 0 to 1 in what's left of it
     * @param to gets where that is in the original, from 0 to 1
     */
    void from(float x, float y, float shape, float[] to) {
        float across = left + (right - left) * x - 0.5F, down = top + (bottom - top) * y - 0.5F, turned = shape(shape);
        if (lean != 0) {
            float grow = grown(turned, lean), wide = across * turned / grow, high = down / grow;
            double angle = Math.toRadians(-lean);
            float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
            across = (wide * cos - high * sin) / turned;
            down = wide * sin + high * cos;
        }
        if (mirrored) across = -across;
        float u = across, v = down;
        for (int i = 0; i < turns; i++) {
            float was = u;
            u = v;
            v = -was;
        }
        to[0] = u + 0.5F;
        to[1] = v + 0.5F;
    }

    /** The other way around: where a place of the original is in the finished picture. It isn't in there anymore if that's less than 0 or more than 1. */
    void to(float x, float y, float shape, float[] to) {
        float across = x - 0.5F, down = y - 0.5F, turned = shape(shape);
        for (int i = 0; i < turns; i++) {
            float was = across;
            across = -down;
            down = was;
        }
        if (mirrored) across = -across;
        if (lean != 0) {
            float grow = grown(turned, lean), wide = across * turned, high = down;
            double angle = Math.toRadians(-lean);
            float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
            across = (wide * cos + high * sin) * grow / turned;
            down = (high * cos - wide * sin) * grow;
        }
        to[0] = (across + 0.5F - left) / (right - left);
        to[1] = (down + 0.5F - top) / (bottom - top);
    }

    /** The finished picture. The one from before stays as it is. */
    NativeImage make(NativeImage from) {
        int wide = from.getWidth(), high = from.getHeight();
        float shape = (float) wide / high;
        boolean aside = turns % 2 != 0;
        float grow = lean == 0 ? 1 : grown(shape(shape), lean);
        int width = Math.max(1, Math.round((aside ? high : wide) * (right - left) / grow)), height = Math.max(1, Math.round((aside ? wide : high) * (bottom - top) / grow));
        NativeImage to = new NativeImage(width, height, false);
        long source = from.imageId(), at = to.imageId();
        float[] place = new float[2];
        // Only what leans falls between the pixels.
        boolean soft = lean != 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++, at += 4) {
                from((x + 0.5F) / width, (y + 0.5F) / height, shape, place);
                float u = place[0] * wide, v = place[1] * high;
                int color;
                if (soft) color = between(source, wide, high, u - 0.5F, v - 0.5F);
                else color = MemoryUtil.memGetInt(source + ((long) Within.of((int) v, 0, high - 1) * wide + Within.of((int) u, 0, wide - 1)) * 4);
                MemoryUtil.memPutInt(at, color | 0xFF000000);
            }
        }
        grade.apply(to.imageId(), width, height);
        return to;
    }

    private static int between(long source, int wide, int high, float u, float v) {
        int x = (int) Math.floor(u), y = (int) Math.floor(v), right = Math.round((u - x) * 256), down = Math.round((v - y) * 256);
        int x1 = Within.of(x, 0, wide - 1), x2 = Within.of(x + 1, 0, wide - 1), y1 = Within.of(y, 0, high - 1), y2 = Within.of(y + 1, 0, high - 1);
        int a = MemoryUtil.memGetInt(source + ((long) y1 * wide + x1) * 4), b = MemoryUtil.memGetInt(source + ((long) y1 * wide + x2) * 4);
        int c = MemoryUtil.memGetInt(source + ((long) y2 * wide + x1) * 4), d = MemoryUtil.memGetInt(source + ((long) y2 * wide + x2) * 4), color = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            int above = (a >> shift & 255) * (256 - right) + (b >> shift & 255) * right, below = (c >> shift & 255) * (256 - right) + (d >> shift & 255) * right;
            color |= (above * (256 - down) + below * down >> 16) << shift;
        }
        return color;
    }
}
