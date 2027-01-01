package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Connect 4. Discs fall down one of seven columns, and whoever has four next to each other first wins. Its text is the column of every disc so far, as where
 * each of them ended up and whose it is comes from that.
 */
final class Four extends Game {
    static final int COLUMNS = 7, ROWS = 6, CELLS = COLUMNS * ROWS, LONG = 4;
    private static final int[][] WAYS = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};

    /** Whose disc is in each place, from the lowest row up: 0 for nobody's, 1 for the one who began, and 2 for the other one. */
    final int[] board = new int[CELLS];
    /** The column of every disc, in the order they fell. */
    final List<Integer> moves = new ArrayList<>();
    /** The places that have won, or null. That can be more than four, as one disc can end two rows. */
    int @Nullable [] row;

    Four() {
        turn = 1;
    }

    // ---------------------------------------------------------------- its text

    @Override
    String write() {
        StringBuilder text = new StringBuilder();
        for (int column : moves) put(text, column, 1);
        return gave ? text.append(GIVEN_UP).toString() : text.toString();
    }

    static @Nullable Four read(int turn, String state) {
        boolean gave = !state.isEmpty() && state.charAt(state.length() - 1) == GIVEN_UP;
        int end = state.length() - (gave ? 1 : 0);
        Four game = new Four();
        for (int at = 0; at < end; at++) {
            int column = get(state, at, 1);
            if (game.done) {
                if (game.over != 0) return null;
                game = (Four) game.next();
            }
            if (!game.can(column)) return null;
            game.play(column);
        }
        // Before the first disc, it's the first turn that has only begun.
        if (!gave) return game;
        if (game.done) {
            if (game.over != 0) return null;
            game = (Four) game.next();
        }
        game.giveUp();
        return game;
    }

    @Override
    Game next() {
        Four next = new Four();
        System.arraycopy(board, 0, next.board, 0, CELLS);
        next.moves.addAll(moves);
        next.turn = turn + 1;
        return next;
    }

    /** As it was before the last disc. */
    Four back() {
        Four back = new Four();
        for (int i = 0; i + 1 < moves.size(); i++) {
            if (back.done) back = (Four) back.next();
            back.play(moves.get(i));
        }
        return back;
    }

    // ---------------------------------------------------------------- discs

    /** How many discs are in a column. */
    int high(int column) {
        int high = 0;
        while (high < ROWS && board[high * COLUMNS + column] != 0) high++;
        return high;
    }

    /** Whether there's still room in a column, which could be any number. */
    boolean can(int column) {
        return !done && column >= 0 && column < COLUMNS && high(column) < ROWS;
    }

    /** The turn of this game, and whether anything is over after it. */
    void play(int column) {
        if (!can(column)) throw new IllegalStateException();
        int at = high(column) * COLUMNS + column;
        board[at] = player() + 1;
        moves.add(column);
        done = true;
        row = row(at);
        over = row != null ? 1 : moves.size() == CELLS ? 2 : 0;
    }

    /** Where the last disc is, or -1. */
    int last() {
        return moves.isEmpty() ? -1 : (high(moves.getLast()) - 1) * COLUMNS + moves.getLast();
    }

    /** Every place in a row of at least four with this one. */
    private int @Nullable [] row(int at) {
        TreeSet<Integer> all = new TreeSet<>();
        for (int[] way : WAYS) {
            List<Integer> one = new ArrayList<>(List.of(at));
            for (int side = -1; side <= 1; side += 2) {
                int x = at % COLUMNS + side * way[0], y = at / COLUMNS + side * way[1];
                while (x >= 0 && x < COLUMNS && y >= 0 && y < ROWS && board[y * COLUMNS + x] == board[at]) {
                    one.add(y * COLUMNS + x);
                    x += side * way[0];
                    y += side * way[1];
                }
            }
            if (one.size() >= LONG) all.addAll(one);
        }
        return all.isEmpty() ? null : all.stream().mapToInt(Integer::intValue).toArray();
    }
}
