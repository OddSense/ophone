package com.studiobing.ophone;

import java.util.ArrayList;
import java.util.List;

/**
 * Balls on a pool table. Both phones play every shot on their own and have to come to exactly the same, so this only ever uses plain arithmetic and roots,
 * which are the same on every computer, in steps of a fixed length and in a fixed order. Lengths are inches on a table of 50 by 100, with its head at the
 * bottom, and speeds inches a second. The balls are larger than real ones, as everybody has to see them on a small phone, and so are the pockets. Changing
 * any number in here means that a phone with the older one sees something else, so a game between the two can't go on.
 */
final class Table {
    static final double WIDE = 50, LONG = 100, BALL = 1.55;
    static final int BALLS = 16, CUE = 0, BLACK = 8;
    /** Steps a second. */
    static final int STEPS = 1000;
    /** How fast the cue ball is at most, and how hard the longest shot can be to wait for. */
    static final double FASTEST = 230;
    private static final int MOST = 30 * STEPS;
    private static final double STEP = 1.0 / STEPS, SLIDE = 78, ROLL = 15, TURN = 12, BOUNCE = 0.95, CUSHION = 0.78, GRIP = 0.17;
    /** What positions are rounded to between two shots, so they fit into a message and are the same after it. */
    static final double FINE = 1000;

    /** The middle of each pocket, and how far from there a ball falls in. */
    static final double[][] POCKETS = {{-1.1, -1.1, 3.2}, {WIDE + 1.1, -1.1, 3.2}, {-2.3, LONG / 2, 2.65}, {WIDE + 2.3, LONG / 2, 2.65}, {-1.1, LONG + 1.1, 3.2}, {WIDE + 1.1, LONG + 1.1, 3.2}};
    /** How far the cushions are from a corner and from the middle of the long sides. */
    private static final double CORNER = 4.4, MIDDLE = 3.3;
    /** Where the cushions are, with the slanted ends that lead into the pockets. */
    static final double[][] CUSHIONS = cushions();

    final double[] x = new double[BALLS], y = new double[BALLS], vx = new double[BALLS], vy = new double[BALLS];
    /** How fast the cloth side of a ball goes around. It rolls if that's as fast as the ball, and slides if it isn't. */
    private final double[] sx = new double[BALLS], sy = new double[BALLS], side = new double[BALLS];
    final boolean[] down = new boolean[BALLS];
    /** What the cue ball hit first, or -1, and what fell into a pocket since the shot, in that order. */
    int first = -1;
    final List<Integer> fallen = new ArrayList<>();
    /** Which pocket each ball is in. */
    final int[] pocket = new int[BALLS];
    int steps;
    /** How loud the last step was: the hardest hit between two balls, and whether one fell. */
    double knock;

    private static double[][] cushions() {
        double corner = CORNER, middle = MIDDLE, slantX = 1.85, slantY = 2.36, inX = 1.9, inY = 0.5;
        List<double[]> all = new ArrayList<>();
        for (int right = 0; right < 2; right++) {
            double at = right * WIDE, out = right == 0 ? -1 : 1;
            for (int half = 0; half < 2; half++) {
                // From the corner to the pocket in the middle.
                double from = half == 0 ? corner : LONG - corner, to = half == 0 ? LONG / 2 - middle : LONG / 2 + middle, up = half == 0 ? -1 : 1;
                all.add(new double[]{at, from, at, to});
                all.add(new double[]{at, from, at + out * slantX, from + up * slantY});
                all.add(new double[]{at, to, at + out * inX, to - up * inY});
            }
        }
        for (int bottom = 0; bottom < 2; bottom++) {
            double at = bottom * LONG, out = bottom == 0 ? -1 : 1;
            all.add(new double[]{corner, at, WIDE - corner, at});
            all.add(new double[]{corner, at, corner - slantY, at + out * slantX});
            all.add(new double[]{WIDE - corner, at, WIDE - corner + slantY, at + out * slantX});
        }
        return all.toArray(double[][]::new);
    }

    Table copy() {
        Table copy = new Table();
        for (int i = 0; i < BALLS; i++) {
            copy.x[i] = x[i];
            copy.y[i] = y[i];
            copy.down[i] = down[i];
            copy.pocket[i] = pocket[i];
        }
        return copy;
    }

    /** All balls as they are before the first shot. */
    void rack() {
        // The black one is in the middle, and there's one of each kind in the corners at the back.
        int[] order = {1, 9, 2, 10, BLACK, 3, 11, 4, 12, 13, 5, 14, 6, 15, 7};
        double gap = BALL + 0.004, row = gap * Math.sqrt(3);
        int at = 0;
        for (int line = 0; line < 5; line++) {
            for (int i = 0; i <= line; i++) {
                int ball = order[at++];
                x[ball] = round(WIDE / 2 + (2 * i - line) * gap);
                y[ball] = round(LONG / 4 - line * row);
                down[ball] = false;
            }
        }
        x[CUE] = WIDE / 2;
        y[CUE] = LONG * 3 / 4;
        down[CUE] = false;
    }

    static double round(double value) {
        return Math.round(value * FINE) / FINE;
    }

    /**
     * @param dirX which way it goes, one long together with {@code dirY}
     * @param power from 0 to 1
     * @param right where the cue hits the ball, from -1 to 1
     * @param high the same, 1 for the top
     */
    void hit(double dirX, double dirY, double power, double right, double high) {
        double speed = FASTEST * power;
        vx[CUE] = dirX * speed;
        vy[CUE] = dirY * speed;
        sx[CUE] = vx[CUE] * high * 1.25;
        sy[CUE] = vy[CUE] * high * 1.25;
        side[CUE] = -right * speed * 0.9;
        first = -1;
        fallen.clear();
        steps = 0;
    }

    private boolean rests(int i) {
        return down[i] || vx[i] == 0 && vy[i] == 0 && sx[i] == 0 && sy[i] == 0;
    }

    boolean moves() {
        for (int i = 0; i < BALLS; i++) if (!rests(i)) return true;
        return false;
    }

    /** All of it until nothing moves, and then everything where a message says it is. */
    void finish() {
        while (moves()) step();
        settle();
    }

    void settle() {
        for (int i = 0; i < BALLS; i++) {
            x[i] = down[i] ? 0 : round(x[i]);
            y[i] = down[i] ? 0 : round(y[i]);
        }
    }

    void step() {
        knock = 0;
        if (++steps > MOST) {
            for (int i = 0; i < BALLS; i++) vx[i] = vy[i] = sx[i] = sy[i] = side[i] = 0;
            return;
        }
        for (int i = 0; i < BALLS; i++) if (!rests(i)) roll(i);
        for (int a = 0; a < BALLS; a++) {
            if (down[a]) continue;
            for (int b = a + 1; b < BALLS; b++) if (!down[b] && !(rests(a) && rests(b))) meet(a, b);
        }
        for (int i = 0; i < BALLS; i++) {
            if (rests(i)) continue;
            for (double[] one : CUSHIONS) bounce(i, one);
            fall(i);
        }
    }

    private void roll(int i) {
        x[i] += vx[i] * STEP;
        y[i] += vy[i] * STEP;
        double slipX = vx[i] - sx[i], slipY = vy[i] - sy[i], slip = Math.sqrt(slipX * slipX + slipY * slipY), most = SLIDE * STEP;
        if (slip > 3.5 * most) {
            vx[i] -= slipX / slip * most;
            vy[i] -= slipY / slip * most;
            sx[i] += slipX / slip * most * 2.5;
            sy[i] += slipY / slip * most * 2.5;
        } else {
            double atX = (5 * vx[i] + 2 * sx[i]) / 7, atY = (5 * vy[i] + 2 * sy[i]) / 7, speed = Math.sqrt(atX * atX + atY * atY), less = ROLL * STEP;
            double part = speed <= less ? 0 : (speed - less) / speed;
            vx[i] = sx[i] = atX * part;
            vy[i] = sy[i] = atY * part;
            if (part == 0) side[i] = 0;
        }
        side[i] = side[i] > 0 ? Math.max(0, side[i] - TURN * STEP) : Math.min(0, side[i] + TURN * STEP);
    }

    private void meet(int a, int b) {
        double atX = x[b] - x[a], atY = y[b] - y[a], far = atX * atX + atY * atY;
        if (far >= 4 * BALL * BALL || far == 0) return;
        double speedX = vx[b] - vx[a], speedY = vy[b] - vy[a], closer = atX * speedX + atY * speedY;
        double back = 0;
        if (closer < 0) {
            // Back to the moment they touched, as that decides which way they go.
            double speed = speedX * speedX + speedY * speedY, root = closer * closer - speed * (far - 4 * BALL * BALL);
            back = Math.min(STEP, (closer + Math.sqrt(root)) / speed);
            back = Math.max(0, back);
            x[a] -= vx[a] * back;
            y[a] -= vy[a] * back;
            x[b] -= vx[b] * back;
            y[b] -= vy[b] * back;
            atX = x[b] - x[a];
            atY = y[b] - y[a];
        }
        double length = Math.sqrt(atX * atX + atY * atY);
        atX /= length;
        atY /= length;
        double along = (vx[a] - vx[b]) * atX + (vy[a] - vy[b]) * atY;
        if (along > 0) {
            double push = along * (1 + BOUNCE) / 2;
            vx[a] -= push * atX;
            vy[a] -= push * atY;
            vx[b] += push * atX;
            vy[b] += push * atY;
            knock = Math.max(knock, along);
            if (a == CUE && first < 0) first = b;
            x[a] += vx[a] * back;
            y[a] += vy[a] * back;
            x[b] += vx[b] * back;
            y[b] += vy[b] * back;
            atX = x[b] - x[a];
            atY = y[b] - y[a];
            length = Math.sqrt(atX * atX + atY * atY);
            atX /= length;
            atY /= length;
        }
        double over = (2 * BALL - length) / 2;
        if (over > 0) {
            x[a] -= atX * over;
            y[a] -= atY * over;
            x[b] += atX * over;
            y[b] += atY * over;
        }
    }

    private void bounce(int i, double[] one) {
        double alongX = one[2] - one[0], alongY = one[3] - one[1];
        double part = ((x[i] - one[0]) * alongX + (y[i] - one[1]) * alongY) / (alongX * alongX + alongY * alongY);
        part = Math.max(0, Math.min(1, part));
        double atX = x[i] - one[0] - part * alongX, atY = y[i] - one[1] - part * alongY, far = Math.sqrt(atX * atX + atY * atY);
        if (far >= BALL || far == 0) return;
        atX /= far;
        atY /= far;
        x[i] += atX * (BALL - far);
        y[i] += atY * (BALL - far);
        double into = vx[i] * atX + vy[i] * atY;
        if (into >= 0) return;
        double by = -vx[i] * atY + vy[i] * atX, slip = by - side[i];
        double grip = Math.min(GRIP * (1 + CUSHION) * -into, Math.abs(slip) * 2 / 7), change = slip > 0 ? -grip : grip;
        by += change;
        side[i] -= 2.5 * change;
        double out = -into * CUSHION, turns = -sx[i] * atY + sy[i] * atX;
        vx[i] = atX * out - atY * by;
        vy[i] = atY * out + atX * by;
        // The cushion takes most of how it rolled towards it.
        sx[i] = atX * out * 0.5 - atY * turns;
        sy[i] = atY * out * 0.5 + atX * turns;
    }

    private void fall(int i) {
        for (int one = 0; one < POCKETS.length; one++) {
            double[] at = POCKETS[one];
            double atX = x[i] - at[0], atY = y[i] - at[1];
            if (atX * atX + atY * atY > at[2] * at[2]) continue;
            drop(i, one);
            return;
        }
        // Nothing gets past the cushions, but if it ever did, the nearest pocket would have it.
        if (x[i] > -2.5 && x[i] < WIDE + 2.5 && y[i] > -2.5 && y[i] < LONG + 2.5) return;
        int near = 0;
        for (int one = 1; one < POCKETS.length; one++) if (far(i, one) < far(i, near)) near = one;
        drop(i, near);
    }

    private double far(int i, int one) {
        double atX = x[i] - POCKETS[one][0], atY = y[i] - POCKETS[one][1];
        return atX * atX + atY * atY;
    }

    private void drop(int i, int one) {
        down[i] = true;
        pocket[i] = one;
        vx[i] = vy[i] = sx[i] = sy[i] = side[i] = 0;
        fallen.add(i);
    }

    /** Whether a ball could lie there, as far as the table goes. */
    static boolean inside(double x, double y) {
        if (x < -2.5 || x > WIDE + 2.5 || y < -2.5 || y > LONG + 2.5) return false;
        for (double[] at : POCKETS) if ((x - at[0]) * (x - at[0]) + (y - at[1]) * (y - at[1]) < (at[2] - 0.01) * (at[2] - 0.01)) return false;
        for (double[] one : CUSHIONS) {
            double alongX = one[2] - one[0], alongY = one[3] - one[1], part = ((x - one[0]) * alongX + (y - one[1]) * alongY) / (alongX * alongX + alongY * alongY);
            part = Math.max(0, Math.min(1, part));
            double atX = x - one[0] - part * alongX, atY = y - one[1] - part * alongY;
            if (atX * atX + atY * atY < (BALL - 0.02) * (BALL - 0.02)) return false;
        }
        // Between two slanted ends, but not behind a cushion.
        boolean corner = (x < CORNER || x > WIDE - CORNER) && (y < CORNER || y > LONG - CORNER), middle = Math.abs(y - LONG / 2) < MIDDLE;
        return corner || (middle || x > 0 && x < WIDE) && y > 0 && y < LONG;
    }

    /** Whether nothing else is where that ball would be. */
    boolean free(int ball, double atX, double atY, double room) {
        return free(ball, atX, atY, room, BALLS);
    }

    /** The same for only the first few balls. */
    boolean free(int ball, double atX, double atY, double room, int count) {
        for (int i = 0; i < count; i++) if (i != ball && !down[i] && (x[i] - atX) * (x[i] - atX) + (y[i] - atY) * (y[i] - atY) < (2 * BALL + room) * (2 * BALL + room)) return false;
        return true;
    }
}
