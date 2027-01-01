package com.studiobing.ophone;

import org.joml.Vector2f;

/**
 * The part of the glass that an app has, which is nearly always all of it. On the outer screen of one that opens there's a strip on the right for the camera
 * and the clock, and on its inner one two apps can be next to each other. An app never knows: it's on glass that's as wide as that and starts where glass does.
 *
 * @param x     how far to the right it starts
 * @param round how round its corners on the right are, and {@code near} those on the left
 */
record Pane(float x, int width, float round, float near) {
    /** How wide the strip on the right of the outer screen is. */
    static final int RAIL = 18;

    static Pane whole() {
        return new Pane(0, Canvas.WIDTH, Canvas.ROUND, Canvas.NEAR);
    }

    /** Without the strip. */
    static Pane outer() {
        return new Pane(0, Canvas.WIDTH - RAIL, 0, Canvas.NEAR);
    }

    /** In the middle of a wide one. */
    static Pane middle() {
        int width = 104;
        return new Pane((Canvas.WIDTH - width) / 2F, width, 0, 0);
    }

    /** One of two. */
    static Pane half(boolean right) {
        int half = Canvas.WIDTH / 2;
        return right ? new Pane(half, half, Canvas.ROUND, 0) : new Pane(0, half, 0, Canvas.NEAR);
    }

    /** Somewhere in the middle of it. */
    Vector2f center() {
        return new Vector2f(Canvas.X + x + width / 2F, Canvas.Y + Canvas.HEIGHT / 2F);
    }

    boolean isWhole() {
        return x == 0 && width == Canvas.WIDTH;
    }

    boolean has(Vector2f at) {
        return at.x >= Canvas.X + x && at.x < Canvas.X + x + width;
    }

    void in(Runnable what) {
        if (isWhole()) what.run();
        else Canvas.narrow(width, round, near, what);
    }

    /** Draws a page where it belongs. */
    int draw(Canvas c, Page page) {
        if (isWhole()) {
            page.show(c);
            return c.ground;
        }
        Paint.Shift was = c.paint.shift();
        int[] ground = {0};
        in(() -> {
            Canvas on = new Canvas(c.paint, c.mouse == null ? null : new Vector2f(c.mouse).sub(x, 0));
            c.paint.shift(new Paint.Shift(was.x() + x * was.size(), was.y(), was.size()));
            page.show(on);
            c.paint.shift(was);
            for (Canvas.Spot spot : on.spots) c.spots.add(spot.moved(x));
            ground[0] = on.ground;
        });
        return ground[0];
    }
}
