package com.studiobing.ophone;

import java.util.List;

/** A small menu of glass that grows out of what was pressed or held. Anywhere else closes it. */
final class Popup {
    record Choice(Canvas.Mark mark, String key, boolean red, Runnable action) {
        Choice(Canvas.Mark mark, String key, Runnable action) {
            this(mark, key, false, action);
        }
    }

    private static final float ROW = 10.5F, SIDE = 1.5F, TEXT = 0.42F, BUTTON = 9.4F, GAP = 1.3F;
    private List<Choice> all = List.of();
    private float x, y;
    private boolean right, up, open;
    private final Bloom bloom = new Bloom();

    static float high(int choices) {
        return choices * ROW + 2 * SIDE;
    }

    /** @param x where one side of it is, the right one on the right half of the glass
     *  @param up whether that's its bottom */
    void open(float x, float y, boolean up, List<Choice> all) {
        // Back to the same place, it turns around on its way out.
        if (x != this.x || y != this.y || up != this.up) bloom.hide();
        this.all = List.copyOf(all);
        this.x = x;
        this.y = y;
        this.up = up;
        right = x > Canvas.MIDDLE;
        open = !all.isEmpty();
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
        if (!bloom.go(open)) return;
        float wide = 32, high = high(all.size());
        for (Choice one : all) wide = Math.max(wide, c.width(Canvas.say(one.key)) * TEXT + 17);
        float left = Within.of(right ? x - wide : x, Canvas.X + 3, Canvas.RIGHT - 3 - wide), top = Within.of(up ? y - high : y, Canvas.TOP, Canvas.END - high);
        // It only knows its corner, and the button is right behind that.
        Bloom.Plate from = new Bloom.Plate(right ? left + wide - BUTTON : left, up ? top + high + GAP : top - GAP - BUTTON, BUTTON, BUTTON, BUTTON / 2), to = new Bloom.Plate(left, top, wide, high, 6);
        bloom.draw(c, from, to, Canvas.sheet(), true, cover ? this::close : null, on -> rows(on, to));
    }

    private void rows(Canvas c, Bloom.Plate on) {
        float left = on.x(), at = on.y() + SIDE, wide = on.wide();
        for (Choice one : all) {
            boolean lit = c.lit(c.spot(left, at, wide, ROW, () -> {
                close();
                one.action.run();
            }));
            if (lit) c.box(left + SIDE, at + 0.3F, wide - 2 * SIDE, ROW - 0.6F, 4.4F, Canvas.GRAY);
            int color = one.red ? Canvas.RED : Canvas.INK;
            c.mark(one.mark, left + 4.2F, at + ROW / 2 - 2.6F, 5.2F, color);
            c.text(Canvas.say(one.key), left + 12.4F, at + ROW / 2 - 3.5F * TEXT, TEXT, color);
            at += ROW;
        }
    }

    /** Whether there's still something of it to be seen. */
    boolean shows() {
        return open || bloom.shows();
    }
}
