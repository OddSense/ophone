package com.studiobing.ophone;

/** Pictures of a sound: thin round lines next to each other, higher where it's louder. */
final class MemoWave {
    private static final float WIDE = 0.62F, STEP = 1.12F, LEAST = 0.7F;
    /** How far a second goes in the large picture that moves by. */
    static final float SECOND = Levels.RATE / 2F * STEP;
    /** How many places of a long part are looked at, so an hour costs no more than a minute. */
    private static final int LOOKS = 10;

    /** How loud it is at some second. */
    interface Loud {
        float at(double seconds);
    }

    private MemoWave() {
    }

    /** The loudest between two places. */
    private static float most(Loud loud, double from, double to) {
        int looks = Math.clamp((int) Math.ceil((to - from) * Levels.RATE), 1, LOOKS);
        float most = 0;
        for (int i = 0; i < looks; i++) most = Math.max(most, loud.at(from + (to - from) * (i + 0.5) / looks));
        return most;
    }

    /** All of it at once, in another color up to where it is now. */
    static void whole(Canvas c, Loud loud, double length, double now, float x, float y, float wide, float high, int before, int after) {
        int count = (int) ((wide - WIDE) / STEP) + 1;
        float step = (wide - WIDE) / (count - 1), line = x + wide * (float) (length <= 0 ? 0 : now / length);
        for (int i = 0; i < count; i++) {
            float at = x + i * step, up = Math.max(LEAST, high * most(loud, length * i / count, length * (i + 1) / count)), part = Math.clamp((line - at) / WIDE, 0, 1);
            c.box(at, y + (high - up) / 2, WIDE, up, WIDE / 2, part <= 0 ? after : part >= 1 ? before : Canvas.mix(after, before, part));
        }
    }

    /**
     * A few seconds of it, with now in the middle.
     *
     * @param from what's before that is only shown faintly, and what's after to as well
     */
    static void near(Canvas c, Loud loud, double length, double now, float y, float high, double from, double to, int color, int faint) {
        double each = STEP / SECOND;
        long first = (long) Math.floor((now - Canvas.WIDTH / 2.0 / SECOND) / each) - 1, last = (long) Math.ceil((now + Canvas.WIDTH / 2.0 / SECOND) / each) + 1;
        for (long i = Math.max(0, first); i <= last; i++) {
            double at = i * each;
            if (at >= length) break;
            float x = Canvas.MIDDLE + (float) ((at - now) * SECOND), up = Math.max(LEAST, high * most(loud, at, at + each));
            c.box(x, y + (high - up) / 2, WIDE, up, WIDE / 2, at < from || at >= to ? faint : color);
        }
    }

    /** The last moments of something that's still going on, small. */
    static void last(Canvas c, Levels levels, float x, float y, float size, int color) {
        float wide = size * 0.13F, step = (size - wide) / 4;
        for (int i = 0; i < 5; i++) {
            float high = Math.max(wide, size * levels.at(levels.count() - 5 + i));
            c.box(x + i * step, y + (size - high) / 2, wide, high, wide / 2, color);
        }
    }

    /** The line where it is now. */
    static void line(Canvas c, float x, float y, float high, int color) {
        c.box(x - 0.2F, y, 0.4F, high, 0.2F, color);
        c.disc(x, y, 0.9F, color);
        c.disc(x, y + high, 0.9F, color);
    }

    /** The seconds below it. */
    static void ruler(Canvas c, double now, float y, int color) {
        int first = Math.max(0, (int) Math.floor((now - Canvas.WIDTH / 2.0 / SECOND) * 4) - 1), last = (int) Math.ceil((now + Canvas.WIDTH / 2.0 / SECOND) * 4) + 1;
        for (int i = first; i <= last; i++) {
            float x = Canvas.MIDDLE + (float) ((i / 4.0 - now) * SECOND);
            boolean whole = i % 4 == 0;
            c.rect(x - 0.12F, y, 0.24F, whole ? 2 : 1.1F, color);
            if (whole) c.centered(CallsPage.length(i / 4), x, y + 3.2F, 0.28F, color);
        }
    }

    // ---------------------------------------------------------------- what comes with it

    /** With hundredths, each digit in a place of its own, so nothing jumps while it runs. */
    static void clock(Canvas c, double seconds, float middle, float y, float size, int color) {
        long all = (long) (seconds * 100 + 0.001);
        String text = String.format("%02d:%02d.%02d", all / 6000, all / 100 % 60, all % 100);
        float digit = c.boldWidth("0") * size, other = c.boldWidth(".") * size + 0.12F * digit, wide = 0;
        for (int i = 0; i < text.length(); i++) wide += Character.isDigit(text.charAt(i)) ? digit : other;
        float x = middle - wide / 2;
        for (int i = 0; i < text.length(); i++) {
            float room = Character.isDigit(text.charAt(i)) ? digit : other;
            c.boldCentered(text.substring(i, i + 1), x + room / 2, y, size, color);
            x += room;
        }
    }

    /** A circle with an arrow and how many seconds it jumps. */
    static void jump(Canvas c, boolean forward, float middleX, float middleY, float size, int color, Runnable action) {
        boolean lit = c.lit(c.spot(middleX - 5, middleY - 5, 10, 10, action));
        int ink = lit ? Canvas.mix(color, Canvas.SOFT, 0.5F) : color;
        float radius = size * 0.4F, y = middleY + size * 0.05F, line = size * 0.075F, head = size * 0.155F, way = forward ? 1 : -1;
        if (forward) c.arc(middleX, y, radius, line, 0.12F, 1, ink, ink);
        else c.arc(middleX, y, radius, line, 0, 0.88F, ink, ink);
        // The tip is where the gap starts.
        float up = y - radius, back = middleX - way * head * 0.35F, tip = middleX + way * head * 1.15F;
        c.shape(forward ? new float[]{back, tip, back} : new float[]{back, back, tip}, forward ? new float[]{up - head, up, up + head} : new float[]{up - head, up + head, up}, ink);
        c.boldCentered("15", middleX, y - size * 0.135F, size * 0.042F, ink);
    }
}
