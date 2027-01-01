package com.studiobing.ophone;

import java.util.List;

/** A small menu of glass that grows out of the button it belongs to. Anywhere else closes it. */
final class Choices {
    record Choice(Canvas.Mark mark, String text, boolean red, Runnable action) {
        Choice(Canvas.Mark mark, String text, Runnable action) {
            this(mark, text, false, action);
        }
    }

    private static final float ROW = 11, SIDE = 1.6F, TEXT = 0.42F, BUTTON = 9.4F, GAP = 1;
    private List<Choice> all = List.of();
    private float x, y;
    private boolean right, up, open;
    private final Bloom bloom = new Bloom();

    /** @param x the button's middle. On the right half of the glass, the menu ends there, on the left it starts there. */
    void open(float x, float y, boolean up, Choice... all) {
        // Back to the same button, it turns around on its way out.
        if (x != this.x || y != this.y || up != this.up) bloom.hide();
        this.all = List.of(all);
        this.x = x;
        this.y = y;
        this.up = up;
        right = x > Canvas.MIDDLE;
        open = true;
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
        if (!bloom.go(open)) return;
        float wide = 34, high = all.size() * ROW + 2 * SIDE;
        for (Choice one : all) wide = Math.max(wide, c.width(one.text) * TEXT + 18);
        float left = Within.of(right ? x + 5 - wide : x - 5, Canvas.X + 3, Canvas.RIGHT - 3 - wide), top = up ? y - high : y;
        Bloom.Plate from = Bloom.Plate.disc(Within.of(x, left + BUTTON / 2, left + wide - BUTTON / 2), up ? y + GAP + BUTTON / 2 : y - GAP - BUTTON / 2, BUTTON), to = new Bloom.Plate(left, top, wide, high, 6);
        bloom.draw(c, from, to, Canvas.sheet(), true, this::close, on -> rows(on, to));
    }

    private void rows(Canvas c, Bloom.Plate on) {
        float left = on.x(), at = on.y() + SIDE, wide = on.wide();
        for (Choice one : all) {
            boolean lit = c.lit(c.spot(left, at, wide, ROW, () -> {
                close();
                one.action.run();
            }));
            if (lit) c.box(left + SIDE, at + 0.4F, wide - 2 * SIDE, ROW - 0.8F, 4.4F, Canvas.GRAY);
            int color = one.red ? Canvas.RED : Canvas.INK;
            c.mark(one.mark, left + 4.4F, at + ROW / 2 - 2.6F, 5.2F, color);
            c.text(one.text, left + 13, at + ROW / 2 - 3.5F * TEXT, TEXT, color);
            at += ROW;
        }
    }

    /** Whether it's still on its way out, too. */
    boolean shows() {
        return open || bloom.shows();
    }
}
