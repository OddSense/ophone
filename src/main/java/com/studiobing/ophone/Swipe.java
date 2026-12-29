package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A list whose rows can be pushed to the side to delete them. The finger is this list's own wherever there's no button, as it isn't clear at first
 * whether it's going to press a row, push it, or move the whole list.
 */
final class Swipe {
    private static final float REVEAL = 17;

    private record Row(Object what, float y, float high, @Nullable Runnable open, @Nullable Runnable delete) {
    }

    private final Page.Scroll scroll;
    private final List<Row> rows = new ArrayList<>();
    private float from, to;
    private @Nullable Object pushed;
    private float slid;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean down, across, along;

    Swipe(Page.Scroll scroll) {
        this.scroll = scroll;
    }

    /** Before its rows are drawn, each time. */
    void begin(float from, float to) {
        rows.clear();
        this.from = from;
        this.to = to;
    }

    void rest() {
        pushed = null;
        slid = 0;
        down = false;
    }

    /** Shows the button to delete it. */
    void show(Object what) {
        pushed = what;
        slid = -REVEAL;
    }

    /**
     * Draws a row that's as wide as the glass, as far to the side as it's been pushed.
     *
     * @param open   what pressing it does, or null
     * @param delete or null if it has to stay
     */
    void row(Canvas c, Object what, float y, float high, @Nullable Runnable open, @Nullable Runnable delete, Runnable draw) {
        rows.add(new Row(what, y, high, open, delete));
        if (y > to || y + high < from) return;
        float by = what.equals(pushed) ? slid : 0;
        if (open != null && by == 0 && pushed == null && !(down && (across || along)) && c.mouse != null && c.mouse.y >= Math.max(y, from) && c.mouse.y < Math.min(y + high, to) && c.mouse.x >= Canvas.X && c.mouse.x < Canvas.RIGHT)
            c.rect(Canvas.X, y, Canvas.WIDTH, high, Canvas.isDark() ? 0x14FFFFFF : 0x0D000000);
        if (by == 0) {
            draw.run();
            return;
        }
        int before = c.spots.size();
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + by * was.size(), was.y(), was.size()));
        c.aside(by);
        draw.run();
        c.aside(0);
        c.paint.shift(was);
        // A button that's somewhere else now can't be pressed where it was.
        while (c.spots.size() > before) c.spots.removeLast();
        float wide = -by - 3.5F, tall = Math.min(high - 4, 13);
        if (wide < 2) return;
        c.box(Canvas.RIGHT - 2.5F - wide, y + (high - tall) / 2, wide, tall, Math.min(tall / 2, 6), Canvas.RED);
        if (wide > 8) c.mark(Canvas.Mark.TRASH, Canvas.RIGHT - 2.5F - wide / 2 - 3, y + high / 2 - 3, 6, Canvas.WHITE);
    }

    // ---------------------------------------------------------------- the finger

    boolean touches(Vector2f at) {
        return at.y >= from && at.y < to;
    }

    private @Nullable Row at(Vector2f at) {
        for (Row row : rows) if (at.y >= row.y && at.y < row.y + row.high) return row;
        return null;
    }

    void down(Vector2f at) {
        down = true;
        across = along = false;
        start.set(at);
        last.set(at);
    }

    void drag(Vector2f at) {
        if (!down) return;
        if (!across && !along && at.distance(start) > 2.5F) {
            Row row = at(start);
            if (row != null && row.delete != null && Math.abs(at.x - start.x) > Math.abs(at.y - start.y)) {
                across = true;
                if (!row.what.equals(pushed)) slid = 0;
                pushed = row.what;
            } else along = true;
        }
        if (across) slid = Math.clamp(slid + at.x - last.x, -Canvas.WIDTH, 0);
        else if (along) scroll.by(last.y - at.y);
        last.set(at);
    }

    void up(Vector2f at) {
        if (!down) return;
        down = false;
        Row row = at(start);
        if (across) {
            // All the way is the same as pressing it.
            if (slid < -Canvas.WIDTH * 0.55F && row != null) delete(row);
            else if (slid > -REVEAL / 2) rest();
            else slid = -REVEAL;
            return;
        }
        if (along) return;
        if (pushed != null) {
            if (row != null && row.what.equals(pushed) && at.x > Canvas.RIGHT + slid) delete(row);
            else rest();
        } else if (row != null && row.open != null) row.open.run();
    }

    private void delete(Row row) {
        rest();
        if (row.delete != null) row.delete.run();
    }
}
