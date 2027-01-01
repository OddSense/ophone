package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pool with solids, stripes and the black ball, called by nobody. Its text is where the balls were before the turn and every shot of it, so the other phone
 * can play exactly what happened. Whoever pockets one of their own goes on. A foul gives the other player the cue ball to put anywhere.
 */
final class Pool extends Game {
    /** What the player of this turn may do with the cue ball first. */
    static final int LIES = 0, ANYWHERE = 1, BREAK = 2;
    /** What somebody has to pocket. */
    static final int OPEN = 0, SOLIDS = 1, STRIPES = 2, BLACK = 3;
    /** How finely somebody can aim, and hit, in whole numbers, so that nothing is lost in a message. */
    static final int AROUND = 1 << 24, HARDEST = 1000, SPIN = 30;
    static final double HEAD = Table.LONG * 3 / 4;
    private static final char GONE = '.', PLACED = '@';
    private static final int MOST = 40;
    private static final double EDGE = 4;

    /** Why a turn was over, for the words below the table. */
    enum Foul { NOTHING_HIT, WRONG_BALL, POCKETED }

    /**
     * @param angle from the right over the bottom, in parts of {@link #AROUND}
     * @param right where the cue hits the ball, from -{@link #SPIN} to {@link #SPIN}
     * @param placed whether the cue ball was put somewhere before it
     */
    record Shot(int angle, int power, int right, int high, boolean placed, double x, double y) {
    }

    /** As it was before the turn, and as it is now. */
    Table before = new Table(), table = new Table();
    int hand = BREAK;
    /** What the one who began has to pocket: nothing yet, solids, or stripes. */
    int first;
    private int firstBefore, handBefore = BREAK;
    final List<Shot> shots = new ArrayList<>();
    /** What was wrong with the last shot, if anything was. */
    @Nullable Foul foul;

    Pool() {
        turn = 1;
        before.rack();
        table.rack();
    }

    // ---------------------------------------------------------------- the rules

    static boolean solid(int ball) {
        return ball > 0 && ball < Table.BLACK;
    }

    static boolean stripe(int ball) {
        return ball > Table.BLACK;
    }

    /** What a player has to pocket now. */
    int goal(int player) {
        int goal = first == OPEN ? OPEN : player == 0 ? first : 3 - first;
        return goal != OPEN && left(goal) == 0 ? BLACK : goal;
    }

    int kind(int player) {
        return first == OPEN ? OPEN : player == 0 ? first : 3 - first;
    }

    /** How many of those are still on the table. */
    int left(int kind) {
        int left = 0;
        for (int i = 1; i < Table.BALLS; i++) if (!table.down[i] && (kind == SOLIDS ? solid(i) : stripe(i)) && i != Table.BLACK) left++;
        return left;
    }

    /** Whether the cue ball can be put there. */
    boolean places(double x, double y) {
        double edge = Table.BALL;
        return hand != LIES && x >= edge && x <= Table.WIDE - edge && y >= (hand == BREAK ? HEAD : edge) && y <= Table.LONG - edge && table.free(Table.CUE, x, y, 0.01);
    }

    private boolean allows(Shot shot) {
        return !done && shots.size() < MOST && shot.power > 0 && shot.power <= HARDEST && shot.angle >= 0 && shot.angle < AROUND && Math.abs(shot.right) <= SPIN && Math.abs(shot.high) <= SPIN
            && shot.placed == (hand != LIES) && (!shot.placed || places(shot.x, shot.y));
    }

    /** The table right after the cue has hit the ball, for playing it as slowly as it really is. */
    Table begin(Shot shot) {
        Table now = table.copy();
        if (shot.placed) {
            now.x[Table.CUE] = shot.x;
            now.y[Table.CUE] = shot.y;
            now.down[Table.CUE] = false;
        }
        double angle = shot.angle * (2 * Math.PI / AROUND);
        now.hit(StrictMath.cos(angle), StrictMath.sin(angle), (double) shot.power / HARDEST, (double) shot.right / SPIN, (double) shot.high / SPIN);
        return now;
    }

    /** All of a shot, and what comes of it. Returns whether it was allowed. */
    boolean play(Shot shot) {
        if (!allows(shot)) return false;
        Table now = begin(shot);
        boolean open = hand == BREAK;
        int goal = goal(player());
        now.finish();
        shots.add(shot);
        table = now;
        hand = LIES;
        boolean cue = now.down[Table.CUE], black = now.down[Table.BLACK];
        foul = cue ? Foul.POCKETED : now.first < 0 ? Foul.NOTHING_HIT : open || right(now.first, goal) ? null : Foul.WRONG_BALL;
        if (black && open) {
            // The first shot can't end the game.
            spot();
            black = false;
        }
        if (black) {
            done = true;
            over = goal == BLACK && foul == null ? 1 : -1;
            return true;
        }
        int own = 0;
        for (int ball : now.fallen) {
            if (ball == Table.CUE || ball == Table.BLACK) continue;
            int kind = solid(ball) ? SOLIDS : STRIPES;
            if (!open && goal == OPEN && foul == null && first == OPEN) first = player() == 0 ? kind : 3 - kind;
            if (open || kind == kind(player())) own++;
        }
        if (foul != null || own == 0) done = true;
        if (foul != null) hand = ANYWHERE;
        return true;
    }

    private static boolean right(int ball, int goal) {
        return switch (goal) {
            case SOLIDS -> solid(ball);
            case STRIPES -> stripe(ball);
            case BLACK -> ball == Table.BLACK;
            default -> ball != Table.BLACK;
        };
    }

    /** Puts the black ball back to where it was, or as close behind that as there's room. */
    private void spot() {
        double y = Table.LONG / 4;
        while (!table.free(Table.BLACK, Table.WIDE / 2, y, 0.01) && y > 2) y -= 0.25;
        while (!table.free(Table.BLACK, Table.WIDE / 2, y, 0.01) && y < Table.LONG - 2) y += 0.25;
        table.x[Table.BLACK] = Table.WIDE / 2;
        table.y[Table.BLACK] = y;
        table.down[Table.BLACK] = false;
    }

    @Override
    Game next() {
        Pool next = new Pool();
        next.turn = turn + 1;
        next.hand = next.handBefore = hand;
        next.first = next.firstBefore = first;
        next.before = table.copy();
        if (hand != LIES) next.before.down[Table.CUE] = true;
        next.table = next.before.copy();
        return next;
    }

    /** The same turn with only that many of its shots. */
    Pool until(int count) {
        Pool game = start();
        for (int i = 0; i < count; i++) game.play(shots.get(i));
        return game;
    }

    private Pool start() {
        Pool game = new Pool();
        game.turn = turn;
        game.hand = game.handBefore = handBefore;
        game.first = game.firstBefore = firstBefore;
        game.before = before.copy();
        game.table = before.copy();
        return game;
    }

    // ---------------------------------------------------------------- its text

    @Override
    String write() {
        StringBuilder text = new StringBuilder();
        put(text, firstBefore, 1);
        put(text, handBefore, 1);
        for (int i = 0; i < Table.BALLS; i++) {
            if (before.down[i] || i == Table.CUE && handBefore != LIES) text.append(GONE);
            else place(text, before.x[i], before.y[i]);
        }
        for (Shot shot : shots) {
            if (shot.placed) place(text.append(PLACED), shot.x, shot.y);
            put(text, shot.angle, 4);
            put(text, shot.power, 2);
            put(text, shot.right + SPIN, 1);
            put(text, shot.high + SPIN, 1);
        }
        return gave ? text.append(GIVEN_UP).toString() : text.toString();
    }

    private static void place(StringBuilder to, double x, double y) {
        put(to, (int) Math.round((x + EDGE) * Table.FINE), 3);
        put(to, (int) Math.round((y + EDGE) * Table.FINE), 3);
    }

    /** Where something is, which comes to the same number it was written from. */
    private static double coordinate(String from, int at) {
        int number = get(from, at, 3);
        return number < 0 ? Double.NaN : (number - Math.round(EDGE * Table.FINE)) / Table.FINE;
    }

    static @Nullable Pool read(int turn, String state) {
        boolean gave = !state.isEmpty() && state.charAt(state.length() - 1) == GIVEN_UP;
        int end = state.length() - (gave ? 1 : 0), at = 2, first = get(state, 0, 1), hand = get(state, 1, 1);
        if (first < 0 || first > STRIPES || hand < 0 || hand > BREAK || turn == 1 != (hand == BREAK) || turn == 1 && first != OPEN) return null;
        Pool game = new Pool();
        Table table = new Table();
        for (int i = 0; i < Table.BALLS; i++) {
            if (state.charAt(at) == GONE) {
                table.down[i] = true;
                at++;
                continue;
            }
            table.x[i] = coordinate(state, at);
            table.y[i] = coordinate(state, at + 3);
            at += 6;
            if (Double.isNaN(table.x[i]) || Double.isNaN(table.y[i]) || !Table.inside(table.x[i], table.y[i])) return null;
            // Rounded ones may be a little into each other.
            if (!table.free(i, table.x[i], table.y[i], -0.03, i)) return null;
        }
        if (table.down[Table.CUE] != (hand != LIES) || table.down[Table.BLACK]) return null;
        if (turn == 1) for (int i = 1; i < Table.BALLS; i++) if (table.down[i] || table.x[i] != game.before.x[i] || table.y[i] != game.before.y[i]) return null;
        game.turn = turn;
        game.hand = game.handBefore = hand;
        game.first = game.firstBefore = first;
        if (turn > 1) {
            game.before = table;
            game.table = table.copy();
        }
        while (at < end) {
            boolean placed = state.charAt(at) == PLACED;
            double x = 0, y = 0;
            if (placed) {
                x = coordinate(state, at + 1);
                y = coordinate(state, at + 4);
                at += 7;
            }
            int angle = get(state, at, 4), power = get(state, at + 4, 2), right = get(state, at + 6, 1), high = get(state, at + 7, 1);
            at += 8;
            if (at > end || angle < 0 || power < 0 || right < 0 || high < 0 || !game.play(new Shot(angle, power, right - SPIN, high - SPIN, placed, x, y))) return null;
        }
        if (gave) {
            if (game.done) return null;
            game.giveUp();
        }
        return game;
    }
}
