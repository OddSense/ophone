package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/**
 * The rules of a game in messages, with nothing about how it looks. It's always in the middle of one turn: the first one is made by whoever began, the
 * second one by the other player and so on. What comes from another phone could be anything, so a game is only ever made by playing everything in its text
 * again, and a text that breaks a rule isn't a game.
 */
abstract class Game {
    /** At the end of the text of a game that somebody gave up. Nothing else ends with it. */
    static final char GIVEN_UP = '!';
    /** What numbers are written with, as short as it gets in a message. */
    private static final String LETTERS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ-_";

    /** Which turn this is, from 1 on. */
    int turn;
    /** Whether that one is over, so it can be sent. */
    boolean done;
    /** For whoever made the turn: 1 if they've won, -1 if they've lost, 2 if nobody has, and 0 as long as it goes on. */
    int over;
    /** Whether it's over because somebody gave up. */
    boolean gave;

    /** All of the game as a text. */
    abstract String write();

    /** The next turn, once this one is done and the game isn't over. */
    abstract Game next();

    /** Who makes this turn: 0 is the one who began. */
    final int player() {
        return 1 - turn % 2;
    }

    final void giveUp() {
        if (done) return;
        gave = done = true;
        over = -1;
    }

    static Game first(Match.Kind kind) {
        return switch (kind) {
            case CHESS -> new Chess();
            case SEA -> new Sea();
            case POOL -> new Pool();
            case FOUR -> new Four();
        };
    }

    /** What's in a message, or null if that isn't a game, or not a whole turn. */
    static @Nullable Game read(Match match) {
        Game game = read(match.kind, match.turn, match.state);
        return game != null && game.done && game.over == match.over ? game : null;
    }

    /** The same for a turn that may have only begun. */
    static @Nullable Game read(Match.Kind kind, int turn, String state) {
        if (turn < 1 || state.length() > Match.LONGEST) return null;
        try {
            Game game = switch (kind) {
                case CHESS -> Chess.read(turn, state);
                case SEA -> Sea.read(turn, state);
                case POOL -> Pool.read(turn, state);
                case FOUR -> Four.read(turn, state);
            };
            return game != null && game.turn == turn ? game : null;
        } catch (IndexOutOfBoundsException e) {
            // It ends in the middle of something.
            return null;
        }
    }

    // ---------------------------------------------------------------- numbers as letters

    static void put(StringBuilder to, int number, int letters) {
        for (int i = letters - 1; i >= 0; i--) to.append(LETTERS.charAt(number >> 6 * i & 63));
    }

    /** -1 if that's no number. */
    static int get(String from, int at, int letters) {
        int number = 0;
        for (int i = 0; i < letters; i++) {
            int one = LETTERS.indexOf(from.charAt(at + i));
            if (one < 0) return -1;
            number = number << 6 | one;
        }
        return number;
    }
}
