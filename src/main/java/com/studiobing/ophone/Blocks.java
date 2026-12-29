package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * The rules of Block Blast: three shapes at a time go anywhere on an eight by eight board, and full rows and columns are gone and give points. It ends
 * when none of the shapes that are left fits. Where the shapes come from is fair: there's always a way to place all three as long as one can be found.
 */
final class Blocks {
    static final int SIZE = 8, COLORS = 7, HAND = 3;
    /** Rows of a shape, from the top. The number in front is how often it comes. */
    private static final String[] SHAPES = {
        "2:#", "3:##", "3:#,#", "4:###", "4:#,#,#", "3:####", "3:#,#,#,#", "2:#####", "2:#,#,#,#,#",
        "5:##,##", "3:###,###", "3:##,##,##", "2:###,###,###",
        "3:#.,##", "3:.#,##", "3:##,#.", "3:##,.#",
        "3:#.,#.,##", "3:.#,.#,##", "3:##,#.,#.", "3:##,.#,.#", "3:#..,###", "3:..#,###", "3:###,#..", "3:###,..#",
        "2:#..,#..,###", "2:..#,..#,###", "2:###,#..,#..", "2:###,..#,..#",
        "2:.#.,###", "2:###,.#.", "2:#.,##,#.", "2:.#,##,.#", "2:##.,.##", "2:.##,##.", "2:#.,##,.#", "2:.#,##,#."};

    /** What's on the board, and what's still in the hand. 0 is nothing, and then come the colors. */
    int[] board = new int[SIZE * SIZE];
    @Nullable Shape[] hand = new Shape[HAND];
    int score, best, combo, games;
    /** How many turns it has been since something was cleared. */
    int calm;
    boolean over;

    static final class Shape {
        int number, color;

        transient boolean[][] cells;

        Shape(int number, int color) {
            this.number = number;
            this.color = color;
        }

        boolean[][] cells() {
            if (cells != null) return cells;
            String[] rows = SHAPES[number].substring(SHAPES[number].indexOf(':') + 1).split(",");
            cells = new boolean[rows.length][rows[0].length()];
            for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) cells[y][x] = rows[y].charAt(x) == '#';
            return cells;
        }

        int wide() {
            return cells()[0].length;
        }

        int high() {
            return cells().length;
        }
    }

    /** What placing something did. */
    record Result(List<Integer> rows, List<Integer> columns, int points, int combo, boolean empty) {
        int lines() {
            return rows.size() + columns.size();
        }
    }

    private transient Random random = new Random();

    static Blocks read(Path file, Random random) {
        Blocks read = Kept.read(file, Blocks.class);
        if (read == null || !read.fine()) {
            int best = read == null ? 0 : Math.max(0, read.best);
            read = new Blocks();
            read.best = best;
            read.random = random;
            read.start();
        }
        read.random = random;
        return read;
    }

    private boolean fine() {
        if (board == null || board.length != SIZE * SIZE || hand == null || hand.length != HAND) return false;
        for (int cell : board) if (cell < 0 || cell > COLORS) return false;
        for (Shape shape : hand) if (shape != null && (shape.number < 0 || shape.number >= SHAPES.length || shape.color < 1 || shape.color > COLORS)) return false;
        return over || Arrays.stream(hand).anyMatch(java.util.Objects::nonNull);
    }

    void start() {
        Arrays.fill(board, 0);
        score = combo = calm = 0;
        over = false;
        games++;
        deal();
    }

    boolean fits(Shape shape, int x, int y) {
        return fits(board, shape.cells(), x, y);
    }

    private static boolean fits(int[] board, boolean[][] cells, int x, int y) {
        if (x < 0 || y < 0 || y + cells.length > SIZE || x + cells[0].length > SIZE) return false;
        for (int j = 0; j < cells.length; j++) for (int i = 0; i < cells[j].length; i++) if (cells[j][i] && board[(y + j) * SIZE + x + i] != 0) return false;
        return true;
    }

    boolean fits(Shape shape) {
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) if (fits(shape, x, y)) return true;
        return false;
    }

    /** What would be full with that shape there. */
    Result look(Shape shape, int x, int y) {
        int[] after = board.clone();
        return put(after, shape, x, y);
    }

    private Result put(int[] board, Shape shape, int x, int y) {
        boolean[][] cells = shape.cells();
        int count = 0;
        for (int j = 0; j < cells.length; j++) for (int i = 0; i < cells[j].length; i++) if (cells[j][i]) {
            board[(y + j) * SIZE + x + i] = shape.color;
            count++;
        }
        List<Integer> rows = new ArrayList<>(), columns = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) {
            boolean row = true, column = true;
            for (int j = 0; j < SIZE; j++) {
                row &= board[i * SIZE + j] != 0;
                column &= board[j * SIZE + i] != 0;
            }
            if (row) rows.add(i);
            if (column) columns.add(i);
        }
        for (int row : rows) for (int i = 0; i < SIZE; i++) board[row * SIZE + i] = 0;
        for (int column : columns) for (int i = 0; i < SIZE; i++) board[i * SIZE + column] = 0;
        int lines = rows.size() + columns.size(), next = lines > 0 ? combo + 1 : combo;
        boolean empty = lines > 0 && Arrays.stream(board).allMatch(cell -> cell == 0);
        // Several at once are worth more than one after the other, and so is going on with it.
        int points = count + lines * lines * 10 * Math.max(1, next) + (empty ? 300 : 0);
        return new Result(rows, columns, points, next, empty);
    }

    /** @param at which one of the hand */
    Result place(int at, int x, int y) {
        Shape shape = hand[at];
        Result result = put(board, shape, x, y);
        hand[at] = null;
        score += result.points;
        if (result.lines() > 0) {
            combo = result.combo;
            calm = 0;
        } else if (++calm >= HAND) combo = 0;
        best = Math.max(best, score);
        if (Arrays.stream(hand).allMatch(java.util.Objects::isNull)) deal();
        over = Arrays.stream(hand).noneMatch(one -> one != null && fits(one));
        return result;
    }

    private void deal() {
        for (int tries = 0; tries < 60; tries++) {
            for (int i = 0; i < HAND; i++) hand[i] = any();
            if (all(board, List.of(hand[0], hand[1], hand[2]))) return;
        }
        // Then at least one that fits somewhere.
        for (int tries = 0; tries < 200 && !fits(hand[0]); tries++) hand[0] = any();
    }

    private Shape any() {
        int all = 0;
        for (String shape : SHAPES) all += often(shape);
        int at = random.nextInt(all), number = 0;
        while ((at -= often(SHAPES[number])) >= 0) number++;
        return new Shape(number, 1 + random.nextInt(COLORS));
    }

    private static int often(String shape) {
        return shape.charAt(0) - '0';
    }

    /** Whether all of them can be placed in some order. Only looks at a few places for each, which finds a way nearly always when there is one. */
    private boolean all(int[] board, List<Shape> left) {
        if (left.isEmpty()) return true;
        for (Shape shape : left) {
            List<Shape> rest = new ArrayList<>(left);
            rest.remove(shape);
            int looked = 0;
            for (int at = 0; at < SIZE * SIZE && looked < 6; at++) {
                if (!fits(board, shape.cells(), at % SIZE, at / SIZE)) continue;
                looked++;
                int[] after = board.clone();
                put(after, shape, at % SIZE, at / SIZE);
                if (all(after, rest)) return true;
            }
        }
        return false;
    }
}
