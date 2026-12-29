package com.studiobing.ophone;

import org.lwjgl.system.MemoryUtil;

import java.util.Locale;

/**
 * What a photo or a video looks like after somebody has changed its colors. All of it comes down to three curves, one for each color, and to how much
 * of the color stays, so it's quick enough to be worked out for every picture of a video, on whatever thread unpacks it.
 */
final class Grade {
    /** Everything there's a slider for, from -1 to 1. */
    enum Knob {
        EXPOSURE(Canvas.Mark.SUN), HIGHLIGHTS(Canvas.Mark.CIRCLE), SHADOWS(Canvas.Mark.MOON), CONTRAST(Canvas.Mark.DARK_MODE), BRIGHTNESS(Canvas.Mark.EYE), SATURATION(Canvas.Mark.PALETTE),
        WARMTH(Canvas.Mark.THERMOMETER), TINT(Canvas.Mark.DROP), VIGNETTE(Canvas.Mark.STOP);

        final Canvas.Mark mark;

        Knob(Canvas.Mark mark) {
            this.mark = mark;
        }

        String title() {
            return Canvas.say("knob." + name().toLowerCase(Locale.ROOT));
        }
    }

    /** A ready-made look: contrast, brightness, saturation, warmth, tint, and how much darker colors turn gray. */
    enum Filter {
        ORIGINAL(0, 0, 0, 0, 0, 0), VIVID(0.22F, 0.03F, 0.38F, 0, 0, 0), WARM(0.1F, 0.03F, 0.18F, 0.4F, 0.03F, 0), COOL(0.12F, 0.02F, 0.1F, -0.4F, 0, 0), DRAMATIC(0.5F, -0.1F, -0.25F, 0.02F, 0, 0),
        GOLDEN(0.34F, -0.05F, -0.05F, 0.55F, 0.08F, 0.05F), FADED(-0.24F, 0.08F, -0.3F, 0.08F, 0, 0.16F), MONO(0.1F, 0.02F, -1, 0, 0, 0), SILVER(-0.12F, 0.1F, -1, 0, 0, 0.06F), NOIR(0.72F, -0.06F, -1, 0, 0, 0);

        private final float contrast, brightness, saturation, warmth, tint, lift;

        Filter(float contrast, float brightness, float saturation, float warmth, float tint, float lift) {
            this.contrast = contrast;
            this.brightness = brightness;
            this.saturation = saturation;
            this.warmth = warmth;
            this.tint = tint;
            this.lift = lift;
        }

        String title() {
            return Canvas.say("filter." + name().toLowerCase(Locale.ROOT));
        }
    }

    Filter filter = Filter.ORIGINAL;
    float[] knobs = new float[Knob.values().length];

    float get(Knob knob) {
        return knobs[knob.ordinal()];
    }

    void set(Knob knob, float value) {
        knobs[knob.ordinal()] = Math.abs(value) < 0.005F ? 0 : Math.clamp(value, -1, 1);
    }

    boolean plain() {
        if (filter != Filter.ORIGINAL) return false;
        for (float knob : knobs) if (knob != 0) return false;
        return true;
    }

    Grade copy() {
        Grade copy = new Grade();
        copy.filter = filter;
        copy.knobs = knobs.clone();
        return copy;
    }

    boolean same(Grade other) {
        return filter == other.filter && java.util.Arrays.equals(knobs, other.knobs);
    }

    /** The file can be from another version or changed by hand. */
    Grade mended() {
        if (filter == null) filter = Filter.ORIGINAL;
        knobs = java.util.Arrays.copyOf(knobs == null ? new float[0] : knobs, Knob.values().length);
        for (int i = 0; i < knobs.length; i++) knobs[i] = Float.isFinite(knobs[i]) ? Math.clamp(knobs[i], -1, 1) : 0;
        return this;
    }

    // ---------------------------------------------------------------- working it out

    /** One of the three curves, for every value a color can have. */
    private int[] curve(float gain) {
        int[] curve = new int[256];
        float exposure = (float) Math.pow(2, get(Knob.EXPOSURE) * 1.4F), contrast = get(Knob.CONTRAST) * 0.6F + filter.contrast, bright = get(Knob.BRIGHTNESS) * 0.6F + filter.brightness * 2;
        float high = get(Knob.HIGHLIGHTS) * 0.32F, low = get(Knob.SHADOWS) * 0.32F, power = (float) Math.pow(2, -bright);
        for (int i = 0; i < 256; i++) {
            float x = i / 255F * exposure * gain;
            // What gets too bright bends instead of breaking off.
            if (exposure * gain > 1 && x > 0.8F) x = 0.8F + 0.2F * (float) Math.tanh((x - 0.8F) / 0.2F * 0.9F);
            x = (float) Math.pow(Math.clamp(x, 0, 1), power);
            x += high * x * x * (1.3F - x) * 1.6F + low * (1 - x) * (1 - x) * x * 3;
            if (contrast > 0) {
                float curved = x < 0.5F ? 2 * x * x : 1 - 2 * (1 - x) * (1 - x);
                x += (curved - x) * Math.min(contrast * 1.5F, 1.6F);
            } else x = 0.5F + (x - 0.5F) * (1 + contrast);
            x = filter.lift + x * (1 - filter.lift);
            curve[i] = Math.clamp(Math.round(x * 255), 0, 255);
        }
        return curve;
    }

    /**
     * Changes a picture right where it is.
     *
     * @param pixels where it is in memory: red, green, blue, and nothing that matters
     */
    void apply(long pixels, int width, int height) {
        if (plain()) return;
        float warmth = get(Knob.WARMTH) * 0.6F + filter.warmth, tint = get(Knob.TINT) * 0.5F + filter.tint;
        int[] reds = curve(1 + warmth * 0.22F + tint * 0.07F), greens = curve(1 - tint * 0.16F), blues = curve(1 - warmth * 0.26F + tint * 0.07F);
        int keep = Math.round(256 * Math.max(0, 1 + (get(Knob.SATURATION) + filter.saturation) * (get(Knob.SATURATION) + filter.saturation > 0 ? 0.9F : 1)));
        float edge = get(Knob.VIGNETTE);
        float[] across = null;
        if (edge != 0) {
            across = new float[width];
            for (int x = 0; x < width; x++) across[x] = (float) Math.pow((x + 0.5F) / width * 2 - 1, 2);
        }
        for (int y = 0; y < height; y++) {
            long at = pixels + (long) y * width * 4;
            float down = edge == 0 ? 0 : (float) Math.pow((y + 0.5F) / height * 2 - 1, 2);
            for (int x = 0; x < width; x++, at += 4) {
                int color = MemoryUtil.memGetInt(at), red = reds[color & 255], green = greens[color >> 8 & 255], blue = blues[color >> 16 & 255];
                if (keep != 256) {
                    int gray = red * 77 + green * 150 + blue * 29 >> 8;
                    red = clamp(gray + ((red - gray) * keep >> 8));
                    green = clamp(gray + ((green - gray) * keep >> 8));
                    blue = clamp(gray + ((blue - gray) * keep >> 8));
                }
                if (across != null) {
                    float far = (across[x] + down) * 0.5F;
                    int part = Math.round(256 * (1 - edge * far * far * 1.2F));
                    red = clamp(red * part >> 8);
                    green = clamp(green * part >> 8);
                    blue = clamp(blue * part >> 8);
                }
                MemoryUtil.memPutInt(at, 0xFF000000 | blue << 16 | green << 8 | red);
            }
        }
    }

    private static int clamp(int color) {
        return color < 0 ? 0 : Math.min(color, 255);
    }

    /** What the magic wand would do: uses all of the light there is, and adds a little color. */
    static Grade better(long pixels, int width, int height) {
        int[] counts = new int[256];
        int all = 0;
        for (int i = 0; i < width * height; i += 7) {
            int color = MemoryUtil.memGetInt(pixels + i * 4L);
            counts[(color & 255) * 77 + (color >> 8 & 255) * 150 + (color >> 16 & 255) * 29 >> 8]++;
            all++;
        }
        int middle = 0, high = 255;
        for (int sum = 0; middle < 255 && sum < all / 2; middle++) sum += counts[middle];
        for (int sum = 0; high > 0 && sum < all / 60; high--) sum += counts[high];
        Grade better = new Grade();
        better.set(Knob.EXPOSURE, (float) Math.clamp(Math.log(250.0 / Math.max(60, high)) / Math.log(2) * 0.6, 0, 0.5));
        better.set(Knob.BRIGHTNESS, Math.clamp((112 - middle) / 160F, -0.25F, 0.4F));
        better.set(Knob.CONTRAST, 0.16F);
        better.set(Knob.SATURATION, 0.14F);
        return better;
    }
}
