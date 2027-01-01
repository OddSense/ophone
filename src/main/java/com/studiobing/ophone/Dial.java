package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/** What the time on a lock screen looks like, as it's chosen under Font &amp; Color. Each lock screen has its own. */
final class Dial {
    /** How much higher it can get at most. */
    static final float HIGHEST = 2.7F;
    Figures.Cut cut = Figures.Cut.REGULAR;
    Figures.Script script = Figures.Script.LATIN;
    /** From the thinnest to the thickest one of its font, 0 to 1. */
    float thick = 0.68F;
    /** How many times as high as usual. Only the plain font can do that, and the others forget about it until it's back. */
    float high = 1;
    /** Null for one that goes with the wallpaper. */
    @Nullable Integer color;
    /** One color all through instead of glass. Both have a slider of their own: how much of the color is in the glass, and how light the color is. */
    boolean solid;
    float glass = 0.61F, light = 1;
    /** Whether the widgets are above the two buttons, and not right below the time. */
    boolean low;

    Dial copy() {
        Dial other = new Dial();
        other.cut = cut;
        other.script = script;
        other.thick = thick;
        other.high = high;
        other.color = color;
        other.solid = solid;
        other.glass = glass;
        other.light = light;
        other.low = low;
        return other;
    }

    /** How it was kept before: one of six fonts with one weight each, and white for glass that goes with the wallpaper. Those were brighter than they are now. */
    static Dial before(int font, @Nullable Integer color) {
        Dial dial = new Dial();
        dial.cut = switch (font) {
            case 2 -> Figures.Cut.ROUND;
            case 3 -> Figures.Cut.SERIF;
            case 4 -> Figures.Cut.TALL;
            case 5 -> Figures.Cut.SLAB;
            default -> Figures.Cut.REGULAR;
        };
        dial.thick = dial.cut.at(switch (font) {
            case 1 -> 300;
            case 2 -> 800;
            case 4 -> 500;
            default -> 600;
        });
        dial.color = color == null || color == Canvas.WHITE ? null : color;
        dial.glass = 0.86F;
        return dial;
    }

    /** The file can be from another version or changed by hand. */
    Dial mended() {
        if (cut == null) cut = Figures.Cut.REGULAR;
        if (script == null) script = Figures.Script.LATIN;
        if (!script.has(cut)) cut = Figures.Cut.REGULAR;
        thick = part(thick, 0.68F);
        glass = part(glass, 0.61F);
        light = part(light, 1);
        high = Float.isFinite(high) ? Math.clamp(high, 1, HIGHEST) : 1;
        if (color != null) color |= 0xFF000000;
        return this;
    }

    private static float part(float now, float usual) {
        return Float.isFinite(now) ? Math.clamp(now, 0, 1) : usual;
    }

    // ---------------------------------------------------------------- what comes out of that

    boolean stretches() {
        return cut == Figures.Cut.REGULAR && script == Figures.Script.LATIN;
    }

    /** How many times as high as usual it is right now. */
    float tall() {
        return stretches() ? high : 1;
    }

    /** What the date is written in, and the widgets a little lighter. @param own what goes with the wallpaper */
    int ink(int own, boolean widgets) {
        return color == null ? Canvas.mix(own, Canvas.WHITE, widgets ? 0.78F : 0.5F) : solid ? plain(color) : color;
    }

    /** The color of the time itself, and for glass how much of it is in there. @param own what goes with the wallpaper */
    int shown(int own) {
        int now = color == null ? own : color;
        if (solid) return plain(color == null ? Canvas.mix(now, Canvas.WHITE, 0.5F) : now);
        return Math.round(255 * (0.08F + 0.78F * (float) Math.pow(glass, 1.6))) << 24 | now & 0xFFFFFF;
    }

    private int plain(int color) {
        return Canvas.mix(Canvas.mix(Canvas.BLACK, color, 0.42F), color, light);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Dial o && cut == o.cut && script == o.script && thick == o.thick && high == o.high && Objects.equals(color, o.color) && solid == o.solid && glass == o.glass && light == o.light
            && low == o.low;
    }

    @Override
    public int hashCode() {
        return Objects.hash(cut, script, thick, high, color, solid, glass, light, low);
    }
}
