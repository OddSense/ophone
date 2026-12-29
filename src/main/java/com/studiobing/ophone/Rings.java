package com.studiobing.ophone;

/**
 * The three rings, the same everywhere: large in the app, small on the days of a week, and in one color on the lock screen. A ring that's closed goes on
 * over its own start, and a little shadow in front of its end shows that.
 */
final class Rings {
    /** How much of the space between the middle and the edge one ring takes, and the room to the next one. */
    private static final float WIDE = 0.235F, GAP = 0.022F;

    private Rings() {
    }

    /** @param radius to the outer edge of the outermost ring */
    static void draw(Canvas c, float x, float y, float radius, float[] parts) {
        draw(c, x, y, radius, parts, 1, 0);
    }

    /**
     * @param grown how far they are on their way in, from 0 to 1
     * @param turn  how far all of them are turned, for the one time they spin
     */
    static void draw(Canvas c, float x, float y, float radius, float[] parts, float grown, float turn) {
        float wide = radius * WIDE, step = wide + radius * GAP;
        Fitness.Ring[] all = Fitness.Ring.values();
        for (int i = 0; i < all.length; i++) {
            float middle = radius - wide / 2 - i * step;
            c.arc(x, y, middle, wide, 0, 1, Canvas.mix(all[i].from, Canvas.BLACK, 0.8F), Canvas.mix(all[i].from, Canvas.BLACK, 0.8F));
            // One after the other.
            float own = Math.clamp(grown * 1.5F - i * 0.25F, 0, 1);
            ring(c, x, y, middle, wide, parts[i] * own, turn, all[i].from, all[i].to);
        }
        if (radius < 13) return;
        for (int i = 0; i < all.length; i++) sign(c, i, x, y - radius + wide / 2 + i * step, wide * 0.52F, turn == 0 ? 1 : 0);
    }

    private static void ring(Canvas c, float x, float y, float radius, float wide, float part, float turn, int from, int to) {
        if (part <= 0.001F) return;
        float first = Math.max(0, part - 1), end = part + turn;
        // It only gets to its brightest once it's all the way around.
        if (part < 1) to = Canvas.mix(from, to, part);
        int start = Canvas.mix(from, to, first / part);
        c.arc(x, y, radius, wide, first + turn, end, start, to);
        if (part <= 1) disc(c, x, y, radius, wide, turn, from);
        // The end comes close to where it started, or goes over it.
        float ahead = (float) (wide * 1.05F / (2 * Math.PI * radius));
        if (part > 1 - 2 * ahead) c.arc(x, y, radius, wide, end, end + ahead, 0x8C000000, 0);
        disc(c, x, y, radius, wide, end, to);
    }

    private static void disc(Canvas c, float x, float y, float radius, float wide, float turn, int color) {
        double angle = Math.PI * 2 * turn;
        c.disc(x + (float) Math.sin(angle) * radius, y - (float) Math.cos(angle) * radius, wide / 2, color);
    }

    /** An arrow at the start of each: ahead, faster, and up. */
    private static void sign(Canvas c, int ring, float x, float y, float size, float strong) {
        int color = Math.round(0xE6 * strong) << 24;
        if (color == 0) return;
        float thin = size * 0.2F, half = size * 0.42F;
        switch (ring) {
            case 0 -> {
                c.line(x - half, y, x + half, y, thin, color);
                c.line(x + half * 0.15F, y - half * 0.8F, x + half, y, thin, color);
                c.line(x + half * 0.15F, y + half * 0.8F, x + half, y, thin, color);
            }
            case 1 -> {
                for (int i = 0; i < 2; i++) {
                    float at = x - half * 0.75F + i * half * 0.95F;
                    c.line(at, y - half * 0.8F, at + half * 0.75F, y, thin, color);
                    c.line(at, y + half * 0.8F, at + half * 0.75F, y, thin, color);
                }
            }
            default -> {
                c.line(x, y + half, x, y - half, thin, color);
                c.line(x - half * 0.8F, y - half * 0.15F, x, y - half, thin, color);
                c.line(x + half * 0.8F, y - half * 0.15F, x, y - half, thin, color);
            }
        }
    }

    /** All of them in one color, for the lock screen. */
    static void plain(Canvas c, float x, float y, float radius, float[] parts, int color) {
        float wide = radius * WIDE, step = wide + radius * 0.05F;
        int faint = color & 0xFFFFFF | 0x40000000;
        for (int i = 0; i < parts.length; i++) {
            float middle = radius - wide / 2 - i * step, part = Math.clamp(parts[i], 0, 1);
            c.arc(x, y, middle, wide, part, 1, faint, faint);
            if (part <= 0) continue;
            c.arc(x, y, middle, wide, 0, part, color, color);
            if (part >= 1) continue;
            disc(c, x, y, middle, wide, 0, color);
            disc(c, x, y, middle, wide, part, color);
        }
    }
}
