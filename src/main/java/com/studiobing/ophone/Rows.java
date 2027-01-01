package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/**
 * Rows on round cards, one card after the other from the top down, which is what most of an iPhone's own apps are made of. A card is told how many rows
 * it gets, and then come the rows.
 */
final class Rows {
    static final float ROW = 11.6F, SIDE = 3.4F, LEFT = Canvas.X + SIDE, ROUND = 5.6F;
    static float WIDE, RIGHT;

    static {
        Canvas.fit(() -> {
            WIDE = Canvas.WIDTH - 2 * SIDE;
            RIGHT = LEFT + WIDE;
        });
    }

    private static final float TEXT = 0.42F, VALUE = 0.4F, PICTURE = 7.6F;
    final Canvas c;
    /** Where the next thing goes. */
    float y;
    private float top, high;

    Rows(Canvas c, float y) {
        this.c = c;
        this.y = y;
    }

    Rows gap(float more) {
        y += more;
        return this;
    }

    /** A few gray words above a card. */
    Rows head(String text) {
        c.bold(text, LEFT + 3.4F, y + 1, 0.38F, Canvas.SOFT);
        y += 6.4F;
        return this;
    }

    /** What a card is about, below it. */
    Rows foot(String text) {
        for (var line : c.wrap(text, 0.33F, WIDE - 7)) {
            c.text(line, LEFT + 3.4F, y + 1.6F, 0.33F, Canvas.SOFT);
            y += 3.7F;
        }
        y += 1.6F;
        return this;
    }

    Rows card(int rows) {
        return tall(rows * ROW);
    }

    /** One that's this high, for something of its own. */
    Rows tall(float high) {
        top = y;
        this.high = high;
        c.box(LEFT, top, WIDE, high, ROUND, Canvas.CARD);
        return this;
    }

    /** More room below the card before the next one. */
    Rows end() {
        y = top + high + 5;
        return this;
    }

    /** The line below a row, if there's another one. */
    private void done(float from) {
        y += ROW;
        if (y < top + high - 0.1F) c.rect(from, y - 0.12F, RIGHT - from, 0.24F, Canvas.LINE);
    }

    /** Lit under the mouse, and never over the card's round corners. */
    private boolean press(Runnable action) {
        boolean lit = c.lit(c.spot(LEFT, y, WIDE, ROW, action));
        if (lit) c.part(LEFT, top, WIDE, high, ROUND, LEFT, y, RIGHT, y + ROW, Canvas.GRAY);
        return lit;
    }

    private static float middle(float y, float size) {
        return y + (ROW - 7 * size) / 2 + 0.1F;
    }

    /** The colored square with a symbol at the start of a row. Returns where its words start. */
    private float lead(Canvas.@Nullable Mark mark, int color) {
        if (mark == null) return LEFT + 3.6F;
        float line = y + (ROW - PICTURE) / 2;
        c.box(LEFT + 2.6F, line, PICTURE, PICTURE, PICTURE * 0.26F, color);
        c.mark(mark, LEFT + 2.6F + PICTURE * 0.18F, line + PICTURE * 0.18F, PICTURE * 0.64F, Canvas.WHITE);
        return LEFT + 2.6F + PICTURE + 2.6F;
    }

    private void words(String text, float x, float room, int color) {
        // A little smaller before anything's cut off.
        float size = Within.of(room / Math.max(1, c.width(text)), TEXT * 0.82F, TEXT);
        c.text(c.fit(text, size, room), x, middle(y, size), size, color);
    }

    /** Opens something. */
    Rows more(Canvas.@Nullable Mark mark, int color, String text, String value, Runnable action) {
        press(action);
        float x = lead(mark, color), wide = value.isEmpty() ? 0 : Math.min(c.width(value) * VALUE, 32);
        words(text, x, RIGHT - x - wide - 8, Canvas.INK);
        arrow(value, wide);
        done(x);
        return this;
    }

    /** Opens something that's waiting for the player. */
    Rows waits(String text, int count, Runnable action) {
        press(action);
        words(text, LEFT + 3.6F, WIDE - 21, Canvas.INK);
        c.badge(count, RIGHT - 7, y + (ROW - 14.8F * 0.4F) / 2, 0.4F);
        arrow("", 0);
        done(LEFT + 3.6F);
        return this;
    }

    private void arrow(String value, float wide) {
        if (!value.isEmpty()) c.right(c.fit(value, VALUE, wide + 0.5F), RIGHT - 6.2F, middle(y, VALUE), VALUE, Canvas.SOFT);
        c.mark(Canvas.Mark.NEXT, RIGHT - 5.8F, y + (ROW - 4) / 2, 4, Canvas.FAINT);
    }

    /** The same for an app, with its icon. */
    Rows app(App app, String value, Runnable action) {
        press(action);
        c.icon(app, LEFT + 2.6F, y + (ROW - PICTURE) / 2, PICTURE);
        float x = LEFT + 2.6F + PICTURE + 2.6F, wide = value.isEmpty() ? 0 : Math.min(c.width(value) * VALUE, 32);
        words(app.title(), x, RIGHT - x - wide - 8, Canvas.INK);
        arrow(value, wide);
        done(x);
        return this;
    }

    Rows app(App app, boolean on, Runnable action) {
        c.spot(LEFT, y, WIDE, ROW, action);
        c.icon(app, LEFT + 2.6F, y + (ROW - PICTURE) / 2, PICTURE);
        float x = LEFT + 2.6F + PICTURE + 2.6F;
        words(app.title(), x, RIGHT - x - 15.5F, Canvas.INK);
        c.toggle(RIGHT - 14.4F, y + (ROW - 8) / 2, on);
        done(x);
        return this;
    }

    Rows toggle(Canvas.@Nullable Mark mark, int color, String text, boolean on, Runnable action) {
        c.spot(LEFT, y, WIDE, ROW, action);
        float x = lead(mark, color);
        words(text, x, RIGHT - x - 15.5F, Canvas.INK);
        c.toggle(RIGHT - 14.4F, y + (ROW - 8) / 2, on);
        done(x);
        return this;
    }

    /** One of several, of which one is chosen. */
    Rows check(String text, boolean on, Runnable action) {
        press(action);
        words(text, LEFT + 3.6F, WIDE - 13, Canvas.INK);
        if (on) c.mark(Canvas.Mark.CHECK, RIGHT - 8, y + (ROW - 5) / 2, 5, Canvas.BLUE);
        done(LEFT + 3.6F);
        return this;
    }

    /** The same for an app, or for all of the phone. */
    Rows check(@Nullable App app, String text, boolean on, Runnable action) {
        press(action);
        float x = LEFT + 2.6F + PICTURE + 2.6F;
        if (app != null) c.icon(app, LEFT + 2.6F, y + (ROW - PICTURE) / 2, PICTURE);
        else lead(Canvas.Mark.PHONE, 0xFF8E8E93);
        words(text, x, RIGHT - x - 10, Canvas.INK);
        if (on) c.mark(Canvas.Mark.CHECK, RIGHT - 8, y + (ROW - 5) / 2, 5, Canvas.BLUE);
        done(x);
        return this;
    }

    /** The same for an iPhone, with a small one in front of it. */
    Rows check(Handset what, Finish finish, boolean on, Runnable action) {
        press(action);
        float x = LEFT + 2.6F + PICTURE + 2.6F;
        Bezel.small(c, what, finish, LEFT + 2.6F + PICTURE / 2, y + ROW / 2, 8.8F);
        words(what.title, x, RIGHT - x - 10, Canvas.INK);
        if (on) c.mark(Canvas.Mark.CHECK, RIGHT - 8, y + (ROW - 5) / 2, 5, Canvas.BLUE);
        done(x);
        return this;
    }

    /** Room for one that can't be seen. */
    Rows skip() {
        y += ROW;
        return this;
    }

    /** Only to be read. */
    Rows fact(String text, String value) {
        float wide = Math.min(c.width(value) * VALUE, 38);
        words(text, LEFT + 3.6F, WIDE - wide - 9, Canvas.INK);
        c.right(c.fit(value, VALUE, 38.5F), RIGHT - 3.6F, middle(y, VALUE), VALUE, Canvas.SOFT);
        done(LEFT + 3.6F);
        return this;
    }

    /** Words in a color that do something. */
    Rows act(String text, int color, Runnable action) {
        press(action);
        words(text, LEFT + 3.6F, WIDE - 7, color);
        done(LEFT + 3.6F);
        return this;
    }

    /** A line with a knob, and a small and a large symbol at its ends. */
    Rows slide(Slider slider, float part, Canvas.Mark less, Canvas.Mark more, int color) {
        c.mark(less, LEFT + 3, y + (ROW - 4) / 2, 4, Canvas.SOFT);
        c.mark(more, RIGHT - 8, y + (ROW - 5.4F) / 2, 5.4F, Canvas.SOFT);
        slider.draw(c, LEFT + 11.4F, y + ROW / 2, WIDE - 25, part, color);
        done(LEFT + 3);
        return this;
    }
}
