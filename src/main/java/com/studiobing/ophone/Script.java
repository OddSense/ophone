package com.studiobing.ophone;

/** Text on one line of which parts are smaller and higher, or lower, like powers. */
final class Script {
    /** Around such parts, and a place where something's still missing. */
    static final char RAISE = '\u0001', LOWER = '\u0002', END = '\u0003', EMPTY = '\u0004';
    private static final float SMALL = 0.62F, UP = 2.2F, DOWN = 5;

    private Script() {
    }

    static float width(Canvas c, String text) {
        return run(c, text, 0, 0, 1, 0, false);
    }

    static void draw(Canvas c, String text, float x, float y, float size, int color) {
        run(c, text, x, y, size, color, true);
    }

    static void right(Canvas c, String text, float right, float y, float size, int color) {
        draw(c, text, right - width(c, text) * size, y, size, color);
    }

    static void centered(Canvas c, String text, float middle, float y, float size, int color) {
        draw(c, text, middle - width(c, text) * size / 2, y, size, color);
    }

    /** Draws it, or only finds out where it would end. */
    private static float run(Canvas c, String text, float x, float y, float size, int color, boolean draws) {
        int from = 0, length = text.length();
        // How far down it is, and how small, in the parts that are in each other.
        float[] tops = new float[16], sizes = new float[16];
        int deep = 0;
        tops[0] = y;
        sizes[0] = size;
        for (int i = 0; i <= length; i++) {
            char one = i < length ? text.charAt(i) : END;
            if (one > EMPTY) continue;
            float now = sizes[deep];
            if (i > from) {
                String piece = text.substring(from, i);
                if (draws) c.text(piece, x, tops[deep], now, color);
                x += c.width(piece) * now;
            }
            from = i + 1;
            if (one == EMPTY) {
                float wide = 4.6F * now, high = 6 * now, line = Math.max(0.3F, 0.55F * now), top = tops[deep] + now * 0.6F;
                if (draws) {
                    c.rect(x + 0.6F * now, top, wide, line, color);
                    c.rect(x + 0.6F * now, top + high - line, wide, line, color);
                    c.rect(x + 0.6F * now, top, line, high, color);
                    c.rect(x + 0.6F * now + wide - line, top, line, high, color);
                }
                x += wide + 1.6F * now;
            } else if (one == END) deep = Math.max(0, deep - 1);
            else if (deep < sizes.length - 1) {
                float small = Math.max(now * SMALL, size * 0.45F);
                tops[deep + 1] = one == RAISE ? tops[deep] - UP * now + 0.6F * now : tops[deep] + DOWN * now - 0.6F * now;
                sizes[deep + 1] = small;
                deep++;
                x += 0.35F * now;
            }
        }
        return x;
    }

    /** As much of its end as there's room for. */
    static String end(Canvas c, String text, float room) {
        if (width(c, text) <= room) return text;
        for (int i = 1; i < text.length(); i++) {
            // Not in the middle of something small.
            int deep = 0;
            for (int j = 0; j < i; j++) deep += text.charAt(j) == RAISE || text.charAt(j) == LOWER ? 1 : text.charAt(j) == END ? -1 : 0;
            if (deep > 0) continue;
            String shorter = "…" + text.substring(i);
            if (width(c, shorter) <= room) return shorter;
        }
        return "…";
    }

    /** As much of its start as there's room for. */
    static String start(Canvas c, String text, float room) {
        if (width(c, text) <= room) return text;
        for (int i = text.length() - 1; i > 0; i--) {
            int deep = 0;
            for (int j = 0; j < i; j++) deep += text.charAt(j) == RAISE || text.charAt(j) == LOWER ? 1 : text.charAt(j) == END ? -1 : 0;
            if (deep > 0) continue;
            String shorter = text.substring(0, i) + "...";
            if (width(c, shorter) <= room) return shorter;
        }
        return "...";
    }

    /** For the clipboard. */
    static String plain(String text) {
        return text.replace(String.valueOf(RAISE), "^").replaceAll("[\u0002\u0003\u0004]", "");
    }
}
