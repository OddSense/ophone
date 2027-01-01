package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/**
 * Which part of a video is slow, as a row of ticks: close together where it's as fast as it was, and far apart where it's slow. Both ends of that part can be
 * moved. It's as long as what was filmed and not as the finished video, so it doesn't change under the finger.
 */
final class SlowStrip {
    static final float HIGH = 4.4F;
    private static final float NEAR = 0.56F, FAR = 1.75F, REACH = 3.2F;
    /** Shorter than this, in milliseconds, nobody would notice. */
    private static final int LEAST = 300;

    /** Which end the finger has, -1 for the start and 1 for the other, and what it has made of it. */
    private int side;
    private @Nullable Slow now;

    /** @param left where the row starts */
    boolean grab(Slow slow, float x, float left, float wide) {
        float from = left + wide * slow.from() / slow.length(), to = left + wide * slow.to() / slow.length();
        side = Math.min(Math.abs(x - from), Math.abs(x - to)) > REACH ? 0 : Math.abs(x - from) < Math.abs(x - to) || x < from ? -1 : 1;
        now = slow;
        return side != 0;
    }

    void drag(float x, float left, float wide) {
        if (now == null) return;
        int at = Within.of(Math.round((x - left) / wide * now.length()), 0, now.length()), least = Math.min(LEAST, now.length());
        now = side < 0 ? now.part(Math.min(at, Math.max(0, now.to() - least)), now.to()) : now.part(now.from(), Math.max(at, Math.min(now.length(), now.from() + least)));
    }

    /** What it should be from now on. */
    @Nullable Slow let() {
        Slow to = now;
        side = 0;
        now = null;
        return to;
    }

    @Nullable Slow held() {
        return now;
    }

    void draw(Canvas c, Slow known, float left, float y, float wide) {
        Slow slow = now == null ? known : now;
        float x = left;
        while (x <= left + wide + 0.01F) {
            // How much slower it is right there says how far away the next one is.
            double at = (x - left) / wide * slow.length(), step = Math.max(1, slow.length() / 400.0), much = (slow.out(at + step) - slow.out(at - step)) / (2 * step);
            float part = slow.much() <= 1 ? 0 : (float) Within.of((much - 1) / (slow.much() - 1), 0, 1);
            c.rect(x - 0.1F, y - 1.3F, 0.2F, 2.6F, Canvas.mix(Canvas.SOFT, Canvas.INK, part));
            x += NEAR + (FAR - NEAR) * part;
        }
        for (int i = -1; i < 2; i += 2) {
            float end = left + wide * (i < 0 ? slow.from() : slow.to()) / slow.length();
            boolean on = side == i && now != null, near = c.mouse != null && Math.abs(c.mouse.y - y) < HIGH && Math.abs(c.mouse.x - end) < REACH;
            c.box(end - 0.55F, y - HIGH / 2, 1.1F, HIGH, 0.55F, on || near ? Canvas.YELLOW : Canvas.INK);
        }
    }
}
