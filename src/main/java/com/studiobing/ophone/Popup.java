package com.studiobing.ophone;

import java.util.List;

/** A small menu of glass next to what was pressed or held. Anywhere else closes it. */
final class Popup {
    record Choice(Canvas.Mark mark, String key, boolean red, Runnable action) {
        Choice(Canvas.Mark mark, String key, Runnable action) {
            this(mark, key, false, action);
        }
    }

    private static final float ROW = 10.5F, SIDE = 1.5F, TEXT = 0.42F;
    private List<Choice> all = List.of();
    private float x, y;
    private boolean right, up, open;
    private final Pull pull = new Pull();

    static float high(int choices) {
        return choices * ROW + 2 * SIDE;
    }

    /** @param x where one side of it is, the right one on the right half of the glass
     *  @param up whether that's its bottom */
    void open(float x, float y, boolean up, List<Choice> all) {
        this.all = List.copyOf(all);
        this.x = x;
        this.y = y;
        this.up = up;
        right = x > Canvas.MIDDLE;
        open = !all.isEmpty();
        pull.part = 0;
    }

    boolean close() {
        boolean was = open;
        open = false;
        return was;
    }

    boolean isOpen() {
        return open;
    }

    /** @param cover whether nothing else can be pressed, or only what was drawn since the last cover */
    void draw(Canvas c, float seconds, boolean cover) {
        pull.go(open, seconds * 20);
        if (pull.part < 0.02F) return;
        if (cover) c.cover();
        if (open && cover) c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, this::close);
        float wide = 32, high = high(all.size());
        for (Choice one : all) wide = Math.max(wide, c.width(Canvas.say(one.key)) * TEXT + 17);
        float left = Math.clamp(right ? x - wide : x, Canvas.X + 3, Canvas.RIGHT - 3 - wide), top = Math.clamp(up ? y - high : y, Canvas.TOP, Canvas.END - high);
        // It grows out of its corner.
        float size = 0.6F + 0.4F * pull.part, cornerX = right ? left + wide : left, cornerY = up ? top + high : top;
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + cornerX * (1 - size) * was.size(), was.y() + cornerY * (1 - size) * was.size(), size * was.size()));
        for (float soft = 0.5F; soft < 3; soft += 0.6F) c.box(left - soft, top - soft + 0.6F, wide + 2 * soft, high + 2 * soft, 6 + soft, Math.round(0x09 * pull.part) << 24);
        c.glass(left, top, wide, high, 6, Canvas.sheet());
        float at = top + SIDE;
        for (Choice one : all) {
            boolean lit = open && c.lit(c.spot(left, at, wide, ROW, () -> {
                close();
                one.action.run();
            }));
            if (lit) c.box(left + SIDE, at + 0.3F, wide - 2 * SIDE, ROW - 0.6F, 4.4F, Canvas.GRAY);
            int color = one.red ? Canvas.RED : Canvas.INK;
            c.mark(one.mark, left + 4.2F, at + ROW / 2 - 2.6F, 5.2F, color);
            c.text(Canvas.say(one.key), left + 12.4F, at + ROW / 2 - 3.5F * TEXT, TEXT, color);
            at += ROW;
        }
        c.paint.shift(was);
    }

    /** Whether there's still something of it to be seen. */
    boolean shows() {
        return open || pull.part > 0.02F;
    }
}
