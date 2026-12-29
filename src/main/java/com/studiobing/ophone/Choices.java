package com.studiobing.ophone;

import java.util.List;

/** A small menu of glass that grows out of the button it belongs to. Anywhere else closes it. */
final class Choices {
    record Choice(Canvas.Mark mark, String text, boolean red, Runnable action) {
        Choice(Canvas.Mark mark, String text, Runnable action) {
            this(mark, text, false, action);
        }
    }

    private static final float ROW = 11, SIDE = 1.6F, TEXT = 0.42F;
    private List<Choice> all = List.of();
    private float x, y;
    private boolean right, up, open;
    private final Pull pull = new Pull();

    /** @param x the button's middle. On the right half of the glass, the menu ends there, on the left it starts there. */
    void open(float x, float y, boolean up, Choice... all) {
        this.all = List.of(all);
        this.x = x;
        this.y = y;
        this.up = up;
        right = x > Canvas.MIDDLE;
        open = true;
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

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 20);
        if (pull.part < 0.02F) return;
        c.cover();
        if (open) c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, this::close);
        float wide = 34, high = all.size() * ROW + 2 * SIDE;
        for (Choice one : all) wide = Math.max(wide, c.width(one.text) * TEXT + 18);
        float left = Math.clamp(right ? x + 5 - wide : x - 5, Canvas.X + 3, Canvas.RIGHT - 3 - wide), top = up ? y - high : y, size = 0.6F + 0.4F * pull.part, middle = right ? left + wide - 5 : left + 5, edge = up ? y : top;
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + middle * (1 - size), was.y() + edge * (1 - size), size));
        c.box(left - 0.6F, top - 0.2F, wide + 1.2F, high + 1.4F, 6.4F, Math.round(0x1E * pull.part) << 24);
        c.glass(left, top, wide, high, 6, Canvas.sheet());
        float at = top + SIDE;
        for (Choice one : all) {
            boolean lit = open && c.lit(c.spot(left, at, wide, ROW, () -> {
                close();
                one.action.run();
            }));
            if (lit) c.box(left + SIDE, at + 0.4F, wide - 2 * SIDE, ROW - 0.8F, 4.4F, Canvas.GRAY);
            int color = one.red ? Canvas.RED : Canvas.INK;
            c.mark(one.mark, left + 4.4F, at + ROW / 2 - 2.6F, 5.2F, color);
            c.text(one.text, left + 13, at + ROW / 2 - 3.5F * TEXT, TEXT, color);
            at += ROW;
        }
        c.paint.shift(was);
    }

    /** Whether it's still on its way out, too. */
    boolean shows() {
        return open || pull.part > 0.02F;
    }
}
