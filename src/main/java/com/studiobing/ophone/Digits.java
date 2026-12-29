package com.studiobing.ophone;

import net.minecraft.text.OrderedText;

import java.util.EnumMap;
import java.util.Map;

/** Numbers that keep changing, like the stopwatch's. Every digit gets as much room as the widest one, so nothing next to it ever moves. */
final class Digits {
    /** What's in one font: how each letter is written, how wide it is, and how wide a digit is. */
    private static final class Set {
        final OrderedText[] texts = new OrderedText[128];
        final float[] widths = new float[128];
        float digit;
    }

    private static final Map<Letters, Set> SETS = new EnumMap<>(Letters.class);

    private Digits() {
    }

    private static Set set(Letters letters) {
        return SETS.computeIfAbsent(letters, one -> {
            Set set = new Set();
            for (char at = ' '; at < 127; at++) {
                set.texts[at] = letters.of(String.valueOf(at));
                set.widths[at] = Letters.width(set.texts[at]);
                if (Character.isDigit(at)) set.digit = Math.max(set.digit, set.widths[at]);
            }
            return set;
        });
    }

    static float width(Letters letters, String text) {
        Set set = set(letters);
        float wide = 0;
        for (int i = 0; i < text.length(); i++) wide += Character.isDigit(text.charAt(i)) ? set.digit : set.widths[text.charAt(i)];
        return wide;
    }

    static void draw(Canvas c, Letters letters, String text, float x, float y, float size, int color) {
        Set set = set(letters);
        for (int i = 0; i < text.length(); i++) {
            char at = text.charAt(i);
            float wide = Character.isDigit(at) ? set.digit : set.widths[at];
            // Between two numbers, a colon looks too low.
            if (at != ' ') c.text(set.texts[at], x + (wide - set.widths[at]) / 2 * size, at == ':' ? y - 0.75F * size : y, size, color);
            x += wide * size;
        }
    }

    static void centered(Canvas c, Letters letters, String text, float middle, float y, float size, int color) {
        draw(c, letters, text, middle - width(letters, text) * size / 2, y, size, color);
    }

    static void right(Canvas c, Letters letters, String text, float right, float y, float size, int color) {
        draw(c, letters, text, right - width(letters, text) * size, y, size, color);
    }
}
