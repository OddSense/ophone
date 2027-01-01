package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The rules of the games in messages, without anything to look at. */
class GameRulesTest {
    // ---------------------------------------------------------------- chess

    /** A position in the usual notation. */
    private static Chess position(String text) {
        Chess game = new Chess();
        String[] parts = text.split(" ");
        game.board = new int[64];
        String[] rows = parts[0].split("/");
        for (int row = 0; row < 8; row++) {
            int x = 0;
            for (char one : rows[row].toCharArray()) {
                if (Character.isDigit(one)) x += one - '0';
                else game.board[(7 - row) * 8 + x++] = ("PNBRQK".indexOf(Character.toUpperCase(one)) + 1) * (Character.isUpperCase(one) ? 1 : -1);
            }
        }
        game.white = parts[1].equals("w");
        game.castling = (parts[2].contains("K") ? 1 : 0) | (parts[2].contains("Q") ? 2 : 0) | (parts[2].contains("k") ? 4 : 0) | (parts[2].contains("q") ? 8 : 0);
        game.passed = parts[3].equals("-") ? -1 : square(parts[3]);
        return game;
    }

    private static int square(String name) {
        return name.charAt(0) - 'a' + (name.charAt(1) - '1') * 8;
    }

    private static long count(Chess game, int depth) {
        List<Chess.Move> all = game.legal();
        if (depth == 1) return all.size();
        long sum = 0;
        for (Chess.Move move : all) {
            Chess next = game.copy();
            next.play(move);
            sum += count(next, depth - 1);
        }
        return sum;
    }

    /** Moves like "e2e4 e7e5", one turn after the other, each one through a message. */
    static Chess play(String moves) {
        Chess game = new Chess();
        for (String one : moves.split(" ")) {
            if (game.done) game = (Chess) game.next();
            Chess.Move move = new Chess.Move(square(one.substring(0, 2)), square(one.substring(2, 4)), one.length() > 4 ? " nbrq".indexOf(one.charAt(4)) + 1 : 0);
            assertTrue(game.legal().contains(move), one);
            game.play(move);
            Game read = Game.read(Match.Kind.CHESS, game.turn, game.write());
            assertNotNull(read, one);
            assertEquals(game.write(), read.write());
            assertArrayEquals(game.board, ((Chess) read).board);
            assertEquals(game.over, read.over);
            assertTrue(read.done);
        }
        return game;
    }

    @Test
    void everyChessMoveIsCounted() {
        assertEquals(197_281, count(new Chess(), 4));
        // These are known for having everything in them: castling, pawns taken in passing, promotions and checks from behind something.
        assertEquals(97_862, count(position("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq -"), 3));
        assertEquals(43_238, count(position("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - -"), 4));
        assertEquals(9_467, count(position("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq -"), 3));
        assertEquals(62_379, count(position("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ -"), 3));
        assertEquals(89_890, count(position("r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - -"), 3));
    }

    @Test
    void chessEndsTheWaysItCan() {
        Chess mate = play("f2f3 e7e5 g2g4 d8h4");
        assertEquals(Chess.End.MATE, mate.end);
        assertEquals(1, mate.over);
        assertEquals(1, mate.player());
        assertEquals(square("e1"), mate.check());
        // Castling on both sides, a pawn in passing, and one that turns into a knight.
        Chess castled = play("g1f3 g8f6 g2g3 b8c6 f1g2 d7d5 e1g1 c8g4 a2a3 d8d6 a3a4 e8c8");
        assertEquals(Chess.ROOK, castled.board[square("f1")]);
        assertEquals(-Chess.ROOK, castled.board[square("d8")]);
        assertEquals(-Chess.KING, castled.board[square("c8")]);
        Chess passing = play("e2e4 a7a6 e4e5 d7d5 e5d6");
        assertEquals(0, passing.board[square("d5")]);
        assertEquals(List.of(Chess.PAWN), passing.taken(false));
        Chess promoted = play("a2a4 b7b5 a4b5 a7a6 b5a6 c8b7 a6b7 b8c6 b7a8n");
        assertEquals(Chess.KNIGHT, promoted.board[square("a8")]);
        assertEquals(List.of(Chess.ROOK, Chess.BISHOP, Chess.PAWN, Chess.PAWN), promoted.taken(false));
        Chess stale = play("e2e3 a7a5 d1h5 a8a6 h5a5 h7h5 h2h4 a6h6 a5c7 f7f6 c7d7 e8f7 d7b7 d8d3 b7b8 d3h7 b8c8 f7g6 c8e6");
        assertEquals(Chess.End.STALEMATE, stale.end);
        assertEquals(2, stale.over);
        Chess again = play("g1f3 g8f6 f3g1 f6g8 g1f3 g8f6 f3g1 f6g8");
        assertEquals(Chess.End.REPETITION, again.end);
        assertEquals(2, again.over);
        // A game that's over doesn't go on.
        assertNull(Game.read(Match.Kind.CHESS, 5, mate.write() + "08"));

        for (String little : new String[]{"8/8/4k3/8/8/3K4/8/7r w - -", "8/8/4k3/8/3p4/3KN3/8/8 b - -"}) assertNull(position(little).end);
        Chess bare = position("8/8/4k3/8/3p4/3K4/8/8 w - -");
        bare.play(new Chess.Move(square("d3"), square("d4"), 0));
        assertEquals(Chess.End.MATERIAL, bare.end);
        Chess bishops = position("8/8/4kb2/8/3p4/3KB3/8/8 w - -");
        bishops.play(new Chess.Move(square("e3"), square("d4"), 0));
        assertEquals(Chess.End.MATERIAL, bishops.end, "both on dark squares");
        Chess slow = position("8/8/4k3/8/8/3K4/8/7r w - -");
        slow.quiet = 99;
        slow.play(new Chess.Move(square("d3"), square("d4"), 0));
        assertEquals(Chess.End.FIFTY, slow.end);
    }

    @Test
    void somebodyCanGiveUp() {
        Chess game = (Chess) play("e2e4 e7e5").next();
        game.giveUp();
        assertEquals(3, game.turn);
        Match match = new Match(Match.Kind.CHESS, "0".repeat(32), 3, game.write(), -1);
        Game read = Game.read(match);
        assertNotNull(read);
        assertTrue(read.gave);
        match.over = 1;
        assertNull(Game.read(match), "nobody wins that way");
        match.over = 0;
        assertNull(Game.read(match));
    }

    // ---------------------------------------------------------------- sea battle

    @Test
    void seaBattleGoesOnUntilSomebodyMisses() {
        Random random = new Random(7);
        for (int round = 0; round < 40; round++) {
            Game game = new Sea();
            ((Sea) game).place(Sea.Fleet.random(random));
            while (true) {
                assertTrue(game.done);
                Game read = Game.read(new Match(Match.Kind.SEA, "0".repeat(32), game.turn, game.write(), game.over));
                assertNotNull(read);
                assertEquals(game.write(), read.write());
                assertTrue(game.write().length() < 460);
                if (game.over != 0) break;
                // The next one goes on with what came in the message.
                Sea next = (Sea) read.next();
                if (next.fleets[next.player()] == null) {
                    assertFalse(next.shoots());
                    next.place(Sea.Fleet.random(random));
                }
                while (!next.done) {
                    int cell = random.nextInt(Sea.CELLS);
                    if (!next.can(cell)) continue;
                    int result = next.shoot(cell);
                    assertEquals(result == Sea.MISS, next.done && next.over == 0);
                    Sea begun = (Sea) Game.read(Match.Kind.SEA, next.turn, next.write());
                    assertNotNull(begun);
                    assertEquals(next.done, begun.done);
                    assertEquals(next.before, begun.before);
                }
                // Played again shot by shot, it ends the same.
                assertArrayEquals(next.shot[1 - next.player()], next.until(99).shot[1 - next.player()]);
                int known = 0;
                for (int one : next.until(0).shot[1 - next.player()]) if (one != Sea.NOTHING) known++;
                int now = 0;
                for (int one : next.shot[1 - next.player()]) if (one != Sea.NOTHING) now++;
                assertEquals(now - known, next.count() - next.before);
                game = next;
            }
            assertEquals(1, game.over);
            assertEquals(0, ((Sea) game).left(1 - game.player()));
        }
    }

    // ---------------------------------------------------------------- pool

    private static Pool.Shot shot(Pool game, Random random) {
        boolean placed = game.hand != Pool.LIES;
        double x = 0, y = 0;
        if (placed) do {
            x = Table.round(random.nextDouble() * Table.WIDE);
            y = Table.round(random.nextDouble() * Table.LONG);
        } while (!game.places(x, y));
        // Mostly at a ball, so there's something to see.
        int ball = 1 + random.nextInt(15);
        double fromX = placed ? x : game.table.x[0], fromY = placed ? y : game.table.y[0];
        double angle = Math.atan2(game.table.y[ball] - fromY, game.table.x[ball] - fromX) + random.nextGaussian() * 0.02;
        int turn = (int) Math.floorMod(Math.round(angle / (2 * Math.PI) * Pool.AROUND), (long) Pool.AROUND);
        return new Pool.Shot(turn, 200 + random.nextInt(801), random.nextInt(61) - 30, random.nextInt(61) - 30, placed, x, y);
    }

    @Test
    void poolIsTheSameOnEveryPhone() {
        Random random = new Random(11);
        int turns = 0, shots = 0, most = 0, longest = 0, fouls = 0, wins = 0, games = 24;
        long began = System.nanoTime();
        for (int round = 0; round < games; round++) {
            Pool game = new Pool();
            while (true) {
                while (!game.done) {
                    Pool.Shot shot = shot(game, random);
                    Table slow = game.begin(shot);
                    assertTrue(game.play(shot));
                    while (slow.moves()) slow.step();
                    longest = Math.max(longest, slow.steps);
                    slow.settle();
                    shots++;
                    for (int i = 0; i < Table.BALLS; i++) {
                        if (game.table.down[i]) continue;
                        // A black one may be back on its spot.
                        if (!slow.down[i]) assertEquals(slow.x[i], game.table.x[i]);
                        assertTrue(Table.inside(game.table.x[i], game.table.y[i]), i + " at " + game.table.x[i] + " " + game.table.y[i]);
                        assertTrue(game.table.free(i, game.table.x[i], game.table.y[i], -0.02), i + " is in another one");
                    }
                }
                turns++;
                if (game.foul != null) fouls++;
                most = Math.max(most, game.write().length());
                Pool read = (Pool) Game.read(new Match(Match.Kind.POOL, "0".repeat(32), game.turn, game.write(), game.over));
                assertNotNull(read, game.write());
                assertEquals(game.write(), read.write());
                assertArrayEquals(game.table.x, read.table.x);
                assertArrayEquals(game.table.y, read.table.y);
                assertArrayEquals(game.table.down, read.table.down);
                assertEquals(game.first, read.first);
                assertEquals(game.hand, read.hand);
                if (game.over != 0) break;
                game = (Pool) read.next();
            }
            if (game.over == 1) wins++;
        }
        System.out.println("pool: " + games + " games, " + turns + " turns, " + shots + " shots, " + fouls + " fouls, " + wins + " won, longest text " + most + ", longest shot " + longest / 1000F + " s, all in " + (System.nanoTime() - began) / 1_000_000 + " ms");
        assertTrue(most < 700);
    }

    /** A table with only these balls: number, x, y. */
    private static Pool table(int turn, int first, double... balls) {
        Pool game = new Pool();
        game.turn = turn;
        game.hand = Pool.LIES;
        game.first = first;
        java.util.Arrays.fill(game.table.down, true);
        for (int i = 0; i < balls.length; i += 3) {
            game.table.down[(int) balls[i]] = false;
            game.table.x[(int) balls[i]] = balls[i + 1];
            game.table.y[(int) balls[i]] = balls[i + 2];
        }
        return game;
    }

    /** Straight up. */
    private static Pool.Shot up(int power, int right, int high) {
        return new Pool.Shot(Pool.AROUND / 4 * 3, power, right, high, false, 0, 0);
    }

    @Test
    void ballsRollLikeBalls() {
        // Straight at one: the cue ball stays, follows it, or comes back, depending on where it was hit.
        double[] ends = new double[3];
        for (int i = 0; i < 3; i++) {
            Pool game = table(3, 0, 0, 25, 70, 1, 25, 60, 8, 5, 5);
            assertTrue(game.play(up(300, 0, (i - 1) * Pool.SPIN)));
            ends[i] = game.table.y[0];
            System.out.println("cue ball after hitting it at " + (i - 1) + ": " + ends[i] + ", the other one " + game.table.y[1]);
        }
        assertTrue(ends[0] > 64 && ends[2] < 58 && ends[0] > ends[1] && ends[1] > ends[2], "back, stop, follow");
        // Spin to the side only does something at a cushion.
        Pool right = table(3, 0, 0, 25, 70, 8, 5, 5), left = table(3, 0, 0, 25, 70, 8, 5, 5);
        right.play(up(450, Pool.SPIN, 0));
        left.play(up(450, -Pool.SPIN, 0));
        System.out.println("spin: right " + right.table.x[0] + ", left " + left.table.x[0]);
        assertTrue(right.table.x[0] > 27 && left.table.x[0] < 23);
        assertEquals(50, right.table.x[0] + left.table.x[0], 0.01);
        // The hardest one goes up and down the table a few times.
        Pool hard = table(3, 0, 0, 25, 70, 8, 5, 5);
        Table slow = hard.begin(up(1000, 0, 0));
        double far = 0;
        while (slow.moves()) {
            double was = slow.y[0];
            slow.step();
            far += Math.abs(slow.y[0] - was);
        }
        System.out.println("hardest: " + far / 100 + " tables in " + slow.steps / 1000F + " s");
        assertTrue(far > 250);
    }

    @Test
    void poolKnowsWhatsAllowed() {
        // Into the corner at the top on the left: one of the own.
        Pool.Shot corner = new Pool.Shot(Pool.AROUND / 8 * 5, 300, 0, -10, false, 0, 0);
        Pool own = table(3, Pool.SOLIDS, 0, 30, 30, 1, 10, 10, 9, 40, 80, 8, 25, 90);
        assertTrue(own.play(corner));
        assertTrue(own.table.down[1]);
        assertFalse(own.done);
        assertEquals(Pool.BLACK, own.goal(0));
        // The same one for somebody with stripes is a foul, and gives the other one the cue ball.
        Pool theirs = table(4, Pool.SOLIDS, 0, 30, 30, 1, 10, 10, 9, 40, 80, 8, 25, 90);
        theirs.play(corner);
        assertEquals(Pool.Foul.WRONG_BALL, theirs.foul);
        assertTrue(theirs.done);
        Pool after = (Pool) theirs.next();
        assertEquals(Pool.ANYWHERE, after.hand);
        assertFalse(after.play(corner), "it has to be placed first");
        assertFalse(after.play(new Pool.Shot(0, 300, 0, 0, true, 40, 80)), "not on another one");
        assertTrue(after.play(new Pool.Shot(0, 300, 0, 0, true, 20, 80)));
        // The first one that's pocketed decides who has what.
        Pool open = table(4, Pool.OPEN, 0, 30, 30, 1, 10, 10, 9, 40, 80, 8, 25, 90);
        open.play(corner);
        assertEquals(Pool.STRIPES, open.first, "solids for the second player");
        assertEquals(Pool.BLACK, open.goal(1));
        // The black one wins at the end, loses before that, and with the cue ball behind it too.
        Pool won = table(3, Pool.SOLIDS, 0, 30, 30, 8, 10, 10, 9, 40, 80);
        won.play(corner);
        assertEquals(1, won.over);
        Pool early = table(3, Pool.STRIPES, 0, 30, 30, 8, 10, 10, 9, 40, 80);
        early.play(corner);
        assertEquals(-1, early.over);
        Pool both = table(3, Pool.SOLIDS, 0, 15, 15, 8, 10, 10, 9, 40, 80);
        both.play(new Pool.Shot(Pool.AROUND / 8 * 5, 900, 0, Pool.SPIN, false, 0, 0));
        assertEquals(Pool.Foul.POCKETED, both.foul);
        assertEquals(-1, both.over);
        Pool nothing = table(3, Pool.SOLIDS, 0, 25, 50, 8, 10, 10, 1, 5, 40, 9, 40, 80);
        nothing.play(up(200, 0, 0));
        assertEquals(Pool.Foul.NOTHING_HIT, nothing.foul);
        // The table's first shot has to come from behind the line.
        Pool first = new Pool();
        assertFalse(first.play(new Pool.Shot(Pool.AROUND / 4 * 3, 900, 0, 0, true, 25, 60)));
        assertTrue(first.play(new Pool.Shot(Pool.AROUND / 4 * 3, 900, 0, 0, true, 24, 80)));
    }

    // ---------------------------------------------------------------- what could come from anywhere

    // ---------------------------------------------------------------- connect 4

    /** Columns from 1 to 7, one turn after the other, each one through a message. */
    static Four drop(String columns) {
        Four game = new Four();
        for (char one : columns.toCharArray()) {
            if (game.done) game = (Four) game.next();
            assertTrue(game.can(one - '1'), columns + " " + one);
            game.play(one - '1');
            Game read = Game.read(four(game));
            assertNotNull(read, columns + " " + one);
            assertEquals(game.write(), read.write());
            assertArrayEquals(game.board, ((Four) read).board);
            assertArrayEquals(game.row, ((Four) read).row);
        }
        return game;
    }

    static Match four(Four game) {
        return new Match(Match.Kind.FOUR, "d".repeat(32), game.turn, game.write(), game.over);
    }

    /** All 42 places full, without four of anybody next to each other. */
    static final String FULL = "773536213355643211576164565614277172224443";

    @Test
    void fourInARowIsFoundInEveryDirection() {
        assertEquals(0, drop("112233").over);
        Four across = drop("1122334");
        assertEquals(1, across.over);
        assertEquals(0, across.player());
        assertArrayEquals(new int[]{0, 1, 2, 3}, across.row);
        assertArrayEquals(new int[]{3, 4, 5, 6}, drop("7766554").row);
        // The second player can win as well.
        Four up = drop("21312131");
        assertEquals(1, up.over);
        assertEquals(1, up.player());
        assertArrayEquals(new int[]{0, 7, 14, 21}, up.row);
        assertArrayEquals(new int[]{0, 8, 16, 24}, drop("223434433134").row);
        assertArrayEquals(new int[]{6, 12, 18, 24}, drop("546446577445").row);
        // One in the middle that ends a row of seven.
        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5, 6}, drop("1122335566774").row);
        // Around the edge is no row: two at the right, and two at the left one higher.
        assertEquals(0, drop("6172142").over);
        Four full = drop(FULL);
        assertEquals(2, full.over);
        assertNull(full.row);
        assertEquals(42, full.turn);
    }

    @Test
    void fourKnowsWhatsNoGame() {
        Four column = drop("111111");
        Four next = (Four) column.next();
        assertFalse(next.can(0));
        assertFalse(next.can(-1));
        assertFalse(next.can(7));
        assertTrue(next.can(1));
        assertThrows(IllegalStateException.class, () -> next.play(0));
        next.play(1);
        assertThrows(IllegalStateException.class, () -> next.play(2), "only one each turn");
        assertArrayEquals(column.board, next.back().board);
        assertEquals(1, next.last());
        // The start of the first turn is a game, but nothing that can be sent.
        assertNotNull(Game.read(Match.Kind.FOUR, 1, ""));
        assertNull(Game.read(new Match(Match.Kind.FOUR, "d".repeat(32), 1, "", 0)));
        Four gone = (Four) column.next();
        gone.giveUp();
        assertEquals(-1, gone.over);
        assertTrue(Game.read(four(gone)).gave);
        assertNull(gone.row);
        for (Match match : new Match[]{four(column), four(drop("1122334")), four(drop(FULL)), four(gone), four(drop("4"))}) {
            assertNotNull(Game.read(match));
            assertTrue(MatchCard.fine(match));
            String text = match.state;
            for (String bad : new String[]{"", "!", "!!", "7", "0000000", "@", " ", "\0", "zz", "é".repeat(40), "0".repeat(3600), text + "!", text + "0", text + "1", "!" + text, text + text, text.substring(1), text.substring(0, text.length() - 1)})
                assertFalse(MatchCard.fine(new Match(match.kind, match.id, match.turn, bad, match.over)), text + " " + bad);
            for (int off = -1; off < 3; off++) if (off != 0) assertFalse(MatchCard.fine(new Match(match.kind, match.id, match.turn + off, text, match.over)));
            for (int over = -1; over < 3; over++) if (over != match.over) assertFalse(MatchCard.fine(new Match(match.kind, match.id, match.turn, text, over)));
            for (Match.Kind kind : Match.Kind.values()) if (kind != Match.Kind.FOUR) assertFalse(MatchCard.fine(new Match(kind, match.id, match.turn, text, match.over)));
        }
        // Nobody goes on after the end.
        assertNull(Game.read(Match.Kind.FOUR, 8, "00112234"));
        assertNull(Game.read(Match.Kind.FOUR, 8, "0011223!"));
    }

    @Test
    void nonsenseIsNoGame() {
        Random random = new Random(3);
        List<Match> real = new ArrayList<>();
        Chess chess = play("e2e4 e7e5 g1f3 b8c6");
        real.add(new Match(Match.Kind.CHESS, "a".repeat(32), chess.turn, chess.write(), 0));
        Sea sea = new Sea();
        sea.place(Sea.Fleet.random(random));
        real.add(new Match(Match.Kind.SEA, "b".repeat(32), 1, sea.write(), 0));
        Sea second = (Sea) sea.next();
        second.place(Sea.Fleet.random(random));
        while (!second.done) second.shoot(random.nextInt(50) * 2 + (second.count() > 0 ? 1 : 0));
        real.add(new Match(Match.Kind.SEA, "b".repeat(32), 2, second.write(), 0));
        Pool pool = new Pool();
        while (!pool.done) pool.play(shot(pool, random));
        real.add(new Match(Match.Kind.POOL, "c".repeat(32), 1, pool.write(), 0));
        Pool after = (Pool) pool.next();
        while (!after.done) after.play(shot(after, random));
        real.add(new Match(Match.Kind.POOL, "c".repeat(32), 2, after.write(), after.over));
        int still = 0;
        for (Match match : real) {
            assertNotNull(Game.read(match));
            assertTrue(MatchCard.fine(match));
            for (String bad : new String[]{"", "!", "/", "//", "///", "@", ".", "\0\0", "zz", "é".repeat(40), "0".repeat(3600), "-".repeat(200), match.state + "!", match.state + "0", match.state.substring(1), match.state.substring(0, match.state.length() - 1), "!" + match.state, match.state + match.state})
                assertFalse(MatchCard.fine(new Match(match.kind, match.id, match.turn, bad, match.over)), match.kind + " " + bad);
            // Only pool can't know how many turns there were before, but it knows the first one.
            for (int more = 1; more < 3; more++) if (match.kind != Match.Kind.POOL || match.turn == 1) assertFalse(MatchCard.fine(new Match(match.kind, match.id, match.turn + more, match.state, match.over)));
            assertFalse(MatchCard.fine(new Match(match.kind, match.id, match.turn, match.state, match.over == 2 ? 1 : 2)));
            // One letter that's different is hardly ever a game, and it never ends in an error.
            for (int i = 0; i < 400; i++) {
                StringBuilder text = new StringBuilder(match.state);
                text.setCharAt(random.nextInt(text.length()), (char) (32 + random.nextInt(95)));
                for (Match.Kind kind : Match.Kind.values()) if (MatchCard.fine(new Match(kind, match.id, match.turn, text.toString(), match.over))) still++;
            }
        }
        System.out.println(still + " of " + 400 * 3 * real.size() + " with one other letter are still games");
    }
}
