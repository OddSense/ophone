package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Chess with all of its rules. Squares go from 0 for a1 to 63 for h8, and white pieces are above zero. Its text is every move so far, two letters for each,
 * as that's the only way to know about castling and about a position that comes up for the third time.
 */
final class Chess extends Game {
    static final int PAWN = 1, KNIGHT = 2, BISHOP = 3, ROOK = 4, QUEEN = 5, KING = 6;
    /** How a game can be over, in the order of their texts. */
    enum End { MATE, STALEMATE, REPETITION, FIFTY, MATERIAL }

    private static final int[][] KNIGHTS = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}},
        STRAIGHT = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}}, SLANTED = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}},
        ALL = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    private static final int[] PROMOTIONS = {QUEEN, ROOK, BISHOP, KNIGHT};

    /** @param into what a pawn turns into at the end of the board, or 0 */
    record Move(int from, int to, int into) {
    }

    int[] board = {
        ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK, PAWN, PAWN, PAWN, PAWN, PAWN, PAWN, PAWN, PAWN,
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        -PAWN, -PAWN, -PAWN, -PAWN, -PAWN, -PAWN, -PAWN, -PAWN, -ROOK, -KNIGHT, -BISHOP, -QUEEN, -KING, -BISHOP, -KNIGHT, -ROOK};
    boolean white = true;
    /** Who can still castle: 1 and 2 for white on the king's and the queen's side, 4 and 8 for black. */
    int castling = 15;
    /** The square a pawn has just jumped over, or -1. */
    int passed = -1;
    /** Since the last time a pawn moved or something was taken, which the rule of 50 moves counts. */
    int quiet;
    final List<Move> moves = new ArrayList<>();
    private final List<String> seen = new ArrayList<>();
    @Nullable End end;

    Chess() {
        turn = 1;
        seen.add(position());
    }

    // ---------------------------------------------------------------- its text

    @Override
    String write() {
        StringBuilder text = new StringBuilder();
        Chess again = new Chess();
        for (Move move : moves) {
            put(text, move.from, 1);
            put(text, move.to, 1);
            // Only after a move that has to say so, which is why this is enough to read it.
            if (again.promotes(move.from, move.to)) put(text, move.into, 1);
            again.make(move);
        }
        return gave ? text.append(GIVEN_UP).toString() : text.toString();
    }

    static @Nullable Chess read(int turn, String state) {
        boolean gave = !state.isEmpty() && state.charAt(state.length() - 1) == GIVEN_UP;
        int end = state.length() - (gave ? 1 : 0);
        Chess game = new Chess();
        for (int at = 0; at < end; ) {
            int from = get(state, at, 1), to = get(state, at + 1, 1), into = 0;
            at += 2;
            if (from < 0 || to < 0 || game.end != null) return null;
            if (game.promotes(from, to)) into = get(state, at++, 1);
            Move move = new Move(from, to, into);
            if (at > end || !game.legal().contains(move)) return null;
            game.play(move);
        }
        game.turn = Math.max(1, game.moves.size());
        if (!gave) {
            // Before its first move, it's the first turn that has only begun.
            game.done = !game.moves.isEmpty();
            return game;
        }
        if (game.end != null) return null;
        game.turn = game.moves.size() + 1;
        game.done = false;
        game.giveUp();
        return game;
    }

    @Override
    Game next() {
        Chess next = copy();
        next.turn = turn + 1;
        next.done = false;
        next.over = 0;
        return next;
    }

    Chess copy() {
        Chess copy = new Chess();
        copy.board = board.clone();
        copy.white = white;
        copy.castling = castling;
        copy.passed = passed;
        copy.quiet = quiet;
        copy.moves.addAll(moves);
        copy.seen.clear();
        copy.seen.addAll(seen);
        copy.end = end;
        copy.turn = turn;
        copy.done = done;
        copy.over = over;
        copy.gave = gave;
        return copy;
    }

    // ---------------------------------------------------------------- moves

    /** The turn of this game, and whether anything is over after it. */
    void play(Move move) {
        make(move);
        moves.add(move);
        seen.add(position());
        done = true;
        end = ending();
        over = end == null ? 0 : end == End.MATE ? 1 : 2;
    }

    /** As it was before the last move. */
    Chess back() {
        Chess back = new Chess();
        for (int i = 0; i + 1 < moves.size(); i++) back.play(moves.get(i));
        return back;
    }

    boolean promotes(int from, int to) {
        return Math.abs(board[from]) == PAWN && to / 8 == (board[from] > 0 ? 7 : 0);
    }

    /** What this move takes, which for a pawn in passing isn't where it goes. */
    int taken(Move move) {
        return Math.abs(board[move.from]) == PAWN && move.to == passed && move.from % 8 != move.to % 8 ? white ? -PAWN : PAWN : board[move.to];
    }

    /** Without asking whether it's allowed, or counting it. */
    private void make(Move move) {
        int piece = board[move.from], kind = Math.abs(piece);
        quiet = kind == PAWN || board[move.to] != 0 ? 0 : quiet + 1;
        if (kind == PAWN && move.to == passed && move.from % 8 != move.to % 8) board[move.to + (white ? -8 : 8)] = 0;
        passed = kind == PAWN && Math.abs(move.to - move.from) == 16 ? (move.from + move.to) / 2 : -1;
        board[move.to] = move.into != 0 ? white ? move.into : -move.into : piece;
        board[move.from] = 0;
        if (kind == KING && Math.abs(move.to - move.from) == 2) {
            boolean kings = move.to > move.from;
            int rook = kings ? move.to + 1 : move.to - 2;
            board[kings ? move.to - 1 : move.to + 1] = board[rook];
            board[rook] = 0;
        }
        castling &= ~(rights(move.from) | rights(move.to));
        white = !white;
    }

    /** Which ways to castle are gone once something moves from or to a square. */
    private static int rights(int square) {
        return switch (square) {
            case 0 -> 2;
            case 4 -> 3;
            case 7 -> 1;
            case 56 -> 8;
            case 60 -> 12;
            case 63 -> 4;
            default -> 0;
        };
    }

    /** Every move that's allowed now. */
    List<Move> legal() {
        List<Move> all = new ArrayList<>();
        for (int from = 0; from < 64; from++) {
            if (board[from] == 0 || board[from] > 0 != white) continue;
            switch (Math.abs(board[from])) {
                case PAWN -> pawn(all, from);
                case KNIGHT -> walk(all, from, KNIGHTS, false);
                case BISHOP -> walk(all, from, SLANTED, true);
                case ROOK -> walk(all, from, STRAIGHT, true);
                case QUEEN -> walk(all, from, ALL, true);
                default -> {
                    walk(all, from, ALL, false);
                    castle(all, from);
                }
            }
        }
        all.removeIf(move -> !safe(move));
        return all;
    }

    private void walk(List<Move> all, int from, int[][] ways, boolean far) {
        for (int[] way : ways) {
            int x = from % 8 + way[0], y = from / 8 + way[1];
            while (x >= 0 && x < 8 && y >= 0 && y < 8) {
                int there = board[y * 8 + x];
                if (there == 0 || there > 0 != white) all.add(new Move(from, y * 8 + x, 0));
                if (there != 0 || !far) break;
                x += way[0];
                y += way[1];
            }
        }
    }

    private void pawn(List<Move> all, int from) {
        int up = white ? 8 : -8, x = from % 8;
        if (board[from + up] == 0) {
            forward(all, from, from + up);
            if (from / 8 == (white ? 1 : 6) && board[from + 2 * up] == 0) all.add(new Move(from, from + 2 * up, 0));
        }
        for (int side = -1; side <= 1; side += 2) {
            if (x + side < 0 || x + side > 7) continue;
            int to = from + up + side, there = board[to];
            if (there != 0 ? there > 0 != white : to == passed) forward(all, from, to);
        }
    }

    private void forward(List<Move> all, int from, int to) {
        if (promotes(from, to)) for (int into : PROMOTIONS) all.add(new Move(from, to, into));
        else all.add(new Move(from, to, 0));
    }

    private void castle(List<Move> all, int from) {
        int rights = white ? castling & 3 : castling >> 2;
        if (rights == 0 || attacked(from, !white)) return;
        if ((rights & 1) != 0 && board[from + 1] == 0 && board[from + 2] == 0 && !attacked(from + 1, !white)) all.add(new Move(from, from + 2, 0));
        if ((rights & 2) != 0 && board[from - 1] == 0 && board[from - 2] == 0 && board[from - 3] == 0 && !attacked(from - 1, !white)) all.add(new Move(from, from - 2, 0));
    }

    /** Whether the own king isn't in check after it. */
    private boolean safe(Move move) {
        int[] was = board.clone();
        int rights = castling, over = passed, still = quiet;
        make(move);
        boolean safe = !attacked(king(!white), white);
        board = was;
        castling = rights;
        passed = over;
        quiet = still;
        white = !white;
        return safe;
    }

    private int king(boolean white) {
        int king = white ? KING : -KING;
        for (int i = 0; i < 64; i++) if (board[i] == king) return i;
        throw new IllegalStateException("No king");
    }

    private boolean attacked(int square, boolean byWhite) {
        int sign = byWhite ? 1 : -1, x = square % 8, y = square / 8, below = y - sign;
        if (below >= 0 && below < 8 && (x > 0 && board[below * 8 + x - 1] == PAWN * sign || x < 7 && board[below * 8 + x + 1] == PAWN * sign)) return true;
        for (int[] way : KNIGHTS) {
            int atX = x + way[0], atY = y + way[1];
            if (atX >= 0 && atX < 8 && atY >= 0 && atY < 8 && board[atY * 8 + atX] == KNIGHT * sign) return true;
        }
        for (int[] way : ALL) {
            int far = 1, atX = x + way[0], atY = y + way[1];
            while (atX >= 0 && atX < 8 && atY >= 0 && atY < 8) {
                int there = board[atY * 8 + atX] * sign;
                if (there != 0) {
                    if (there == QUEEN || there == (way[0] == 0 || way[1] == 0 ? ROOK : BISHOP) || there == KING && far == 1) return true;
                    break;
                }
                atX += way[0];
                atY += way[1];
                far++;
            }
        }
        return false;
    }

    /** Where the king in check is, or -1. */
    int check() {
        int king = king(white);
        return attacked(king, !white) ? king : -1;
    }

    // ---------------------------------------------------------------- the end

    private @Nullable End ending() {
        if (legal().isEmpty()) return check() >= 0 ? End.MATE : End.STALEMATE;
        if (!enough()) return End.MATERIAL;
        String now = seen.getLast();
        int times = 0;
        for (String one : seen) if (one.equals(now)) times++;
        return times >= 3 ? End.REPETITION : quiet >= 100 ? End.FIFTY : null;
    }

    /** What has to be the same for a position to be one again. A pawn that could be taken in passing only counts if it really could be. */
    private String position() {
        StringBuilder text = new StringBuilder(67);
        for (int piece : board) text.append((char) ('g' + piece));
        boolean can = false;
        if (passed >= 0) for (Move move : legal()) can |= move.to == passed && Math.abs(board[move.from]) == PAWN;
        return text.append(white ? 'w' : 'b').append((char) ('a' + castling)).append(can ? (char) ('0' + passed) : '-').toString();
    }

    /** Whether anybody could still win. */
    private boolean enough() {
        int knights = 0, light = 0, dark = 0;
        for (int i = 0; i < 64; i++) {
            switch (Math.abs(board[i])) {
                case 0, KING -> {
                }
                case KNIGHT -> knights++;
                case BISHOP -> {
                    if ((i % 8 + i / 8) % 2 == 0) dark++;
                    else light++;
                }
                default -> {
                    return true;
                }
            }
        }
        // One knight alone, or bishops that are all on squares of one color.
        return knights > 1 || knights == 1 && light + dark > 0 || light > 0 && dark > 0;
    }

    /** What was taken from white or from black, the best pieces first. What pawns have turned into isn't counted as missing. */
    List<Integer> taken(boolean white) {
        List<Integer> all = new ArrayList<>();
        Chess again = new Chess();
        for (Move move : moves) {
            int piece = again.taken(move);
            if (piece != 0 && piece > 0 == white) all.add(Math.abs(piece));
            again.make(move);
        }
        all.sort((a, b) -> b - a);
        return all;
    }
}
