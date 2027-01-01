package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/** What the board of a game looks like, and what a finger does on it. Around it, everything is the same for all games, see {@link MatchView}. */
abstract class Board {
    /** A part of the glass. */
    record Area(float x, float y, float wide, float high) {
        boolean has(Vector2f at) {
            return at.x >= x && at.x < x + wide && at.y >= y && at.y < y + high;
        }
    }

    final MatchView view;

    Board(MatchView view) {
        this.view = view;
    }

    /** Shows how the game stands now, without playing anything. */
    abstract void show();

    /** Plays the last turn again. Returns whether there's anything to see in it. */
    abstract boolean replay(Game last);

    abstract boolean replays();

    /** Right to the end of that. */
    abstract void skip();

    /** @param side where there's room for everything that isn't the board, or null if that has to be below it or next to it */
    abstract void draw(Canvas c, float seconds, Area room, @Nullable Area side);

    /** Something small about one of the two at the end of their place at the top. Returns how wide it is. */
    float badge(Canvas c, int player, float right, float middle) {
        return 0;
    }

    /** More than only whose turn it is, or null. */
    @Nullable String status() {
        return null;
    }

    /** Why it's over. */
    abstract String why();

    boolean touches(Vector2f at) {
        return false;
    }

    void down(Vector2f at) {
    }

    void drag(Vector2f at) {
    }

    void up(Vector2f at) {
    }

    void wheel(Vector2f at, double down) {
    }

    /** Whether it went back a step on its own. */
    boolean back() {
        return false;
    }

    /** A shape without dents, whichever way around its corners are. x and y after each other. */
    static void shape(Canvas c, int color, float... at) {
        int count = at.length / 2;
        float[] xs = new float[count], ys = new float[count];
        float area = 0;
        for (int i = 0; i < count; i++) {
            int next = (i + 1) % count;
            area += at[2 * i] * at[2 * next + 1] - at[2 * next] * at[2 * i + 1];
        }
        if (Math.abs(area) < 0.002F) return;
        for (int i = 0; i < count; i++) {
            int from = area > 0 ? i : count - 1 - i;
            xs[i] = at[2 * from];
            ys[i] = at[2 * from + 1];
        }
        c.shape(xs, ys, color);
    }

    static float ease(float part) {
        float at = Within.of(part, 0, 1);
        return at * at * (3 - 2 * at);
    }
}
