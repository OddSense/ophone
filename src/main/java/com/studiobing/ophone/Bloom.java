package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * How every small menu opens and closes. Its glass starts as large as the button it belongs to, grows out of it a little too far like a drop on a spring,
 * and only then shows what's written on it. Back into the button it's faster and doesn't swing.
 * <p>
 * It has a clock of its own, as most menus are nothing but a yes or no that a page remembers. Where the spring is after some time is worked out at once and
 * not in steps, so it moves the same with 30 pictures a second and with 240. Opened again halfway back, it turns around right there.
 */
final class Bloom {
    /** A piece of glass: a button, or the menu that comes out of it. */
    record Plate(float x, float y, float wide, float high, float round) {
        /** A round button around its middle. */
        static Plate disc(float middleX, float middleY, float size) {
            return new Plate(middleX - size / 2, middleY - size / 2, size, size, size / 2);
        }

        Plate to(Plate other, float part) {
            float width = Math.max(0.1F, wide + (other.wide - wide) * part), height = Math.max(0.1F, high + (other.high - high) * part);
            return new Plate(x + (other.x - x) * part, y + (other.y - y) * part, width, height, Math.min(Math.max(0, round + (other.round - round) * part), Math.min(width, height) / 2));
        }
    }

    /** In billionths of a second. Tests have another one. */
    static LongSupplier clock = System::nanoTime;
    /** How stiff the springs are, and how much the one that opens is slowed down. With 1 it wouldn't swing at all. */
    private static final float IN = 19, SLOWS = 0.74F, OUT = 30;
    /** From here on it's close enough to be pressed. Nobody notices the rest. */
    private static final float THERE = 0.96F;

    private boolean open;
    /** How far it has grown, a little more than 1 when it swings, and how fast it grows each second. */
    private float at, pace;
    private long last;
    /** All of it as it was when it was open, as it goes away like that, whatever one of its choices has changed. */
    private @Nullable Consumer<Canvas> shown;

    /**
     * Once for every picture, also while there's nothing to see.
     *
     * @return whether there's anything of it to draw
     */
    boolean go(boolean open) {
        long now = clock.getAsLong();
        float seconds = (now - last) / 1e9F;
        last = now;
        // Nobody has looked for a while, so whatever it was in the middle of is over.
        if (seconds > 0.25F && !(open && this.open)) at = pace = 0;
        boolean starts = open && !this.open && at == 0;
        this.open = open;
        // The first picture is always the button itself, however long the one before it took.
        if (!starts) move(Math.min(seconds, 0.1F));
        return shows();
    }

    private void move(float seconds) {
        float goal = open ? 1 : 0, far = at - goal;
        if (open) {
            float slows = IN * SLOWS, swings = IN * (float) Math.sqrt(1 - SLOWS * SLOWS), left = (float) Math.exp(-slows * seconds), sin = (float) Math.sin(swings * seconds), cos = (float) Math.cos(swings * seconds);
            at = goal + left * (far * cos + (pace + slows * far) / swings * sin);
            pace = left * (pace * cos - (slows * pace + IN * IN * far) / swings * sin);
        } else {
            float left = (float) Math.exp(-OUT * seconds), push = pace + OUT * far;
            at = goal + left * (far + push * seconds);
            pace = left * (pace - OUT * push * seconds);
        }
        if (open ? Math.abs(at - 1) < 0.002F && Math.abs(pace) < 0.05F : at < 0.012F) {
            at = goal;
            pace = 0;
        }
        if (!shows()) shown = null;
    }

    /** Whether there's still something of it, also on its way back. */
    boolean shows() {
        return open || at > 0;
    }

    /** All of it is gone right now. */
    void hide() {
        open = false;
        at = pace = 0;
        shown = null;
    }

    /** How large it is, which is a little more than 1 while it swings. */
    float size() {
        return at;
    }

    boolean ready() {
        return open && at > THERE;
    }

    /** How much there is of something that only shows between these two. */
    float part(float from, float to) {
        return Math.clamp((at - from) / (to - from), 0, 1);
    }

    /**
     * A menu on its way out of its button or back into it.
     *
     * @param shade whether it has a soft shadow, which it needs on a page
     * @param away  what a press next to it does, or null if whatever draws it takes care of that
     * @param what  what's on it, drawn as if it was there already
     */
    void draw(Canvas c, Plate from, Plate to, int color, boolean shade, @Nullable Runnable away, Consumer<Canvas> what) {
        show(c, on -> grow(on, from, to, color, shade, away, what));
    }

    /** On its way out for a page that doesn't know anymore what it was about. */
    void leave(Canvas c) {
        if (shown != null) shown.accept(c);
    }

    private void show(Canvas c, Consumer<Canvas> all) {
        if (!shows()) return;
        if (open || shown == null) shown = all;
        shown.accept(c);
    }

    private void grow(Canvas c, Plate from, Plate to, int color, boolean shade, @Nullable Runnable away, Consumer<Canvas> what) {
        Plate now = at == 1 ? to : from.to(to, at);
        around(c, open ? to : now, away);
        float seen = part(0, 0.2F), written = part(0.35F, 0.85F), size = now.wide / to.wide;
        c.faint(seen, () -> {
            if (shade) for (float soft = 0.5F; soft < 3; soft += 0.6F) c.box(now.x - soft, now.y - soft + 0.6F, now.wide + 2 * soft, now.high + 2 * soft, now.round + soft, Math.round(0x09 * part(0.2F, 1)) << 24);
            c.glass(now.x, now.y, now.wide, now.high, now.round, color);
        });
        // What's behind the glass doesn't have anything of a menu that's made of glass.
        if (Canvas.bare || written == 0) return;
        if (at == 1 && open) {
            what.accept(c);
            return;
        }
        // The line next to the button is the first one to be seen.
        boolean up = from.y + from.high / 2 > to.y + to.high / 2;
        float line = up ? to.y + to.high : to.y, goes = up ? now.y + now.high : now.y;
        c.into(now, to.x, line, now.x, goes, size, () -> c.faint(written, () -> c.asleep(!ready(), () -> what.accept(c))));
    }

    /**
     * A question in the middle of the glass doesn't belong to a button, so it comes from the front, and everything around it gets dark.
     *
     * @param dark up to 255
     */
    void alert(Canvas c, Plate to, int color, int dark, @Nullable Runnable away, Consumer<Canvas> what) {
        show(c, on -> come(on, to, color, dark, away, what));
    }

    private void come(Canvas c, Plate to, int color, int dark, @Nullable Runnable away, Consumer<Canvas> what) {
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(dark * part(0, 1)) << 24);
        around(c, to, away == null ? () -> {
        } : away);
        float size = 1.14F - 0.14F * at;
        c.larger(to.x + to.wide / 2, to.y + to.high / 2, size, () -> c.faint(part(0, 0.7F), () -> c.asleep(!ready(), () -> {
            c.glass(to.x, to.y, to.wide, to.high, to.round, color);
            what.accept(c);
        })));
    }

    /** What's next to it can only close it, and what's under it can't be pressed through it, not even while it's going away. */
    private void around(Canvas c, Plate on, @Nullable Runnable away) {
        if (open && away != null) {
            c.cover();
            c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, away);
        }
        c.spot(on.x, on.y, on.wide, on.high, () -> {
        });
    }
}
