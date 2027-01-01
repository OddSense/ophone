package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * How a portrait was taken: which distances are sharp, where whoever it's of is in it, and how soft and in which light everything was. The picture from before
 * that and how far away everything was are kept next to it, so the last two can be changed later, or left out.
 *
 * @param near   from how many blocks on it's sharp
 * @param far    up to how many
 * @param person whether it's of somebody, as only they can be in another light
 * @param left   where they are in the picture before it's edited, from 0 to 1
 */
record Portrait(float near, float far, boolean person, float left, float top, float right, float bottom, Style style) {
    enum Light {
        NATURAL, STUDIO, CONTOUR, STAGE, STAGE_MONO, HIGH_KEY;

        String title() {
            return Canvas.say("light." + name().toLowerCase(Locale.ROOT));
        }

        /** Whether nothing's left of what's behind them. */
        boolean alone() {
            return this == STAGE || this == STAGE_MONO || this == HIGH_KEY;
        }
    }

    /**
     * What somebody can choose.
     *
     * @param on whether it's a portrait at all, or just a photo
     * @param f  how far open the lens is, as cameras count that: less is softer
     */
    record Style(boolean on, float f, Light light) {
        static final Style USUAL = new Style(true, 2.8F, Light.NATURAL);

        Style on(boolean on) {
            return new Style(on, f, light);
        }

        Style f(float f) {
            return new Style(on, f, light);
        }

        Style light(Light light) {
            return new Style(on, f, light);
        }

        boolean fine() {
            return light != null && f >= STOPS[0] && f <= STOPS[STOPS.length - 1];
        }
    }

    /** Every step the slider has. */
    static final float[] STOPS = {1.4F, 1.6F, 1.8F, 2, 2.2F, 2.5F, 2.8F, 3.2F, 3.5F, 4, 4.5F, 5, 5.6F, 6.3F, 7.1F, 8, 9, 10, 11, 13, 14, 16};
    /** How far something can be spread out at most, for the height of the picture, and how much that is with a lens as wide open as 1. */
    static final float MOST = 0.055F;
    private static final float OPEN = 0.07F;

    /** Which step is closest to one. */
    static int stop(float f) {
        int best = 0;
        for (int i = 1; i < STOPS.length; i++) if (Math.abs(STOPS[i] - f) < Math.abs(STOPS[best] - f)) best = i;
        return best;
    }

    /** As it's written on a lens. */
    static String label(float f) {
        return "ƒ" + (f == Math.round(f) ? String.valueOf(Math.round(f)) : String.format(Locale.ROOT, "%.1f", f));
    }

    /** One over how far away the sharp part ends, and where it starts. Lenses count that way. */
    float least() {
        return 1 / far;
    }

    float most() {
        return 1 / near;
    }

    /** By how much of the picture's height a dot is spread for every step that one over its distance is away from what's sharp. */
    float strong(float f) {
        float middle = (near + far) / 2;
        // A real one hardly does anything for somebody who's farther away. Here it's a little more than that, as phones do it too.
        return OPEN / f * (float) Math.sqrt(3 / Math.max(0.5F, middle)) * middle;
    }

    Portrait with(Style style) {
        return new Portrait(near, far, person, left, top, right, bottom, style);
    }

    /** The light can only be used on somebody. */
    Light light(@Nullable Style style) {
        return !person || style == null ? Light.NATURAL : style.light;
    }

    /** Somebody could have changed the file. */
    boolean fine() {
        return near > 0 && far >= near && Float.isFinite(far) && Float.isFinite(left + top + right + bottom) && style != null && style.fine();
    }
}
