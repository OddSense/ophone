package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.Random;

/**
 * Two fleets that can't see each other. Whoever begins only places theirs, the other one places theirs too and shoots first. A hit lets go on, and a miss is
 * the end of the turn. So the text is only both fleets and all shots in a row, and who shot what comes from that.
 */
final class Sea extends Game {
    static final int SIZE = 10, CELLS = SIZE * SIZE;
    static final int[] LONG = {5, 4, 3, 3, 2};
    /** What's known about a square. */
    static final int NOTHING = 0, MISS = 1, HIT = 2, SUNK = 3;
    private static final char BETWEEN = '/';

    /** Where the ships of one player are: their first squares, and whether they go down from there or to the right. */
    static final class Fleet {
        final int[] at = new int[LONG.length];
        final boolean[] down = new boolean[LONG.length];

        static Fleet random(Random random) {
            Fleet fleet = new Fleet();
            do {
                for (int i = 0; i < LONG.length; i++) {
                    fleet.at[i] = random.nextInt(CELLS);
                    fleet.down[i] = random.nextBoolean();
                }
            } while (!fleet.fits());
            return fleet;
        }

        Fleet copy() {
            Fleet copy = new Fleet();
            System.arraycopy(at, 0, copy.at, 0, at.length);
            System.arraycopy(down, 0, copy.down, 0, down.length);
            return copy;
        }

        int cell(int ship, int part) {
            return at[ship] + part * (down[ship] ? SIZE : 1);
        }

        /** The ship on a square, or -1. */
        int on(int cell) {
            for (int i = 0; i < LONG.length; i++) for (int part = 0; part < LONG[i]; part++) if (cell(i, part) == cell) return i;
            return -1;
        }

        boolean inside(int ship) {
            return (down[ship] ? at[ship] / SIZE : at[ship] % SIZE) + LONG[ship] <= SIZE;
        }

        /** Whether all of them are in the water, and none on another one. */
        boolean fits() {
            boolean[] taken = new boolean[CELLS];
            for (int i = 0; i < LONG.length; i++) {
                if (!inside(i)) return false;
                for (int part = 0; part < LONG[i]; part++) {
                    int cell = cell(i, part);
                    if (taken[cell]) return false;
                    taken[cell] = true;
                }
            }
            return true;
        }

        private void write(StringBuilder to) {
            for (int i = 0; i < LONG.length; i++) put(to, at[i] + (down[i] ? CELLS : 0), 2);
        }

        private static @Nullable Fleet read(String from, int at) {
            Fleet fleet = new Fleet();
            for (int i = 0; i < LONG.length; i++) {
                int one = get(from, at + 2 * i, 2);
                if (one < 0 || one >= 2 * CELLS) return null;
                fleet.at[i] = one % CELLS;
                fleet.down[i] = one >= CELLS;
            }
            return fleet.fits() ? fleet : null;
        }

        private static final int LETTERS = 2 * LONG.length;
    }

    /** Null until they're placed. */
    final @Nullable Fleet[] fleets = new Fleet[2];
    /** What was shot at in the water of each player. */
    final int[][] shot = new int[2][CELLS];
    /** All shots in a row, and how many of them were made before this turn. */
    private final StringBuilder shots = new StringBuilder();
    int before;

    Sea() {
        turn = 1;
    }

    int count() {
        return shots.length() / 2;
    }

    int shot(int i) {
        return get(shots.toString(), 2 * i, 2);
    }

    /** The fleet of whoever has this turn is where it should be. For the first one, that's all. */
    void place(Fleet fleet) {
        if (done || fleets[player()] != null || !fleet.fits()) throw new IllegalStateException();
        fleets[player()] = fleet.copy();
        if (turn == 1) done = true;
    }

    /** Whether there's something to shoot at now. */
    boolean shoots() {
        return !done && turn > 1 && fleets[player()] != null;
    }

    boolean can(int cell) {
        return shoots() && cell >= 0 && cell < CELLS && shot[1 - player()][cell] == NOTHING;
    }

    /** What came of it: a miss, a hit, or a ship that's gone with it. */
    int shoot(int cell) {
        if (!can(cell)) throw new IllegalStateException();
        put(shots, cell, 2);
        int other = 1 - player(), ship = fleets[other].on(cell);
        if (ship < 0) {
            done = true;
            return shot[other][cell] = MISS;
        }
        shot[other][cell] = HIT;
        for (int part = 0; part < LONG[ship]; part++) if (shot[other][fleets[other].cell(ship, part)] == NOTHING) return HIT;
        for (int part = 0; part < LONG[ship]; part++) shot[other][fleets[other].cell(ship, part)] = SUNK;
        if (left(other) == 0) {
            done = true;
            over = 1;
        }
        return SUNK;
    }

    boolean sunk(int player, int ship) {
        return fleets[player] != null && shot[player][fleets[player].at[ship]] == SUNK;
    }

    /** How many ships somebody still has. */
    int left(int player) {
        int left = 0;
        for (int i = 0; i < LONG.length; i++) if (!sunk(player, i)) left++;
        return left;
    }

    @Override
    String write() {
        StringBuilder text = new StringBuilder();
        for (Fleet fleet : fleets) {
            if (fleet != null) fleet.write(text);
            text.append(BETWEEN);
        }
        text.append(shots);
        return gave ? text.append(GIVEN_UP).toString() : text.toString();
    }

    static @Nullable Sea read(int turn, String state) {
        boolean gave = !state.isEmpty() && state.charAt(state.length() - 1) == GIVEN_UP;
        int end = state.length() - (gave ? 1 : 0), at = 0;
        Sea game = new Sea();
        Fleet[] fleets = new Fleet[2];
        for (int i = 0; i < 2; i++) {
            if (state.charAt(at) != BETWEEN) {
                fleets[i] = Fleet.read(state, at);
                if (fleets[i] == null) return null;
                at += Fleet.LETTERS;
            }
            if (state.charAt(at++) != BETWEEN) return null;
        }
        if (at > end || (end - at) % 2 != 0 || fleets[0] == null && fleets[1] != null) return null;
        if (fleets[0] != null) game.place(fleets[0]);
        // As many turns as there are in it. What's left over after the last one that's whole is one that has only begun.
        while (game.turn < turn) {
            if (!game.done || game.over != 0) return null;
            game = (Sea) game.next();
            if (game.turn == 2 && fleets[1] != null) game.place(fleets[1]);
            while (at < end && !game.done) {
                int cell = get(state, at, 2);
                if (!game.can(cell)) return null;
                game.shoot(cell);
                at += 2;
            }
        }
        if (at != end || turn == 1 && fleets[1] != null) return null;
        if (gave) {
            if (game.done) return null;
            game.giveUp();
        }
        return game;
    }

    @Override
    Game next() {
        Sea next = new Sea();
        next.turn = turn + 1;
        for (int i = 0; i < 2; i++) {
            next.fleets[i] = fleets[i];
            System.arraycopy(shot[i], 0, next.shot[i], 0, CELLS);
        }
        next.shots.append(shots);
        next.before = count();
        return next;
    }

    /** What was known before this turn, and then only that many of its shots. */
    Sea until(int shots) {
        Sea sea = new Sea();
        sea.turn = turn;
        sea.before = before;
        System.arraycopy(fleets, 0, sea.fleets, 0, 2);
        int player = player();
        // The turns before this one had the same squares, only the ones of this turn are taken away.
        for (int i = 0; i < 2; i++) for (int cell = 0; cell < CELLS; cell++) sea.shot[i][cell] = shot[i][cell];
        if (fleets[1 - player] == null) return sea;
        for (int i = before; i < count(); i++) sea.shot[1 - player][shot(i)] = NOTHING;
        for (int ship = 0; ship < LONG.length; ship++) {
            boolean whole = true;
            for (int part = 0; part < LONG[ship]; part++) whole &= sea.shot[1 - player][fleets[1 - player].cell(ship, part)] != NOTHING;
            if (!whole) for (int part = 0; part < LONG[ship]; part++) {
                int cell = fleets[1 - player].cell(ship, part);
                if (sea.shot[1 - player][cell] == SUNK) sea.shot[1 - player][cell] = HIT;
            }
        }
        sea.shots.append(this.shots, 0, 2 * before);
        for (int i = before; i < Math.min(before + shots, count()); i++) sea.shoot(shot(i));
        return sea;
    }
}
