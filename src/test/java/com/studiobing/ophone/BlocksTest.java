package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Block Blast: its rules, and a few turns with a finger. */
class BlocksTest {
    @Test
    void rules() throws Exception {
        Path file = Files.createTempDirectory("ophone-blocks").resolve("blocks.json");
        Blocks game = Blocks.read(file, new Random(1));
        game.hand[0] = shape(5, 1);
        game.hand[1] = shape(5, 2);
        game.hand[2] = shape(1, 3);
        assertEquals(new Blocks.Result(List.of(), List.of(), 4, 0, false), game.place(0, 0, 7));
        assertFalse(game.fits(game.hand[1], 3, 7), "there's something");
        assertFalse(game.fits(game.hand[1], 5, 7), "over the edge");
        assertEquals(List.of(7), game.look(game.hand[1], 4, 7).rows());
        assertEquals(4, game.score, "only looked");
        // The whole row, and nothing's left.
        assertEquals(new Blocks.Result(List.of(7), List.of(), 4 + 10 + 300, 1, true), game.place(1, 4, 7));
        assertTrue(Arrays.stream(game.board).allMatch(cell -> cell == 0));
        // A row and a column at once.
        Arrays.fill(game.board, 0);
        for (int i = 0; i < 7; i++) game.board[7 * 8 + i] = game.board[i * 8 + 7] = 4;
        game.hand[2] = shape(0, 5);
        Blocks.Result both = game.place(2, 7, 7);
        assertEquals(2, both.lines());
        assertEquals(1 + 4 * 10 * 2 + 300, both.points());
        assertTrue(Arrays.stream(game.hand).allMatch(java.util.Objects::nonNull), "three new ones");
        // It ends when nothing fits.
        Arrays.fill(game.board, 1);
        for (int i = 0; i < 8; i++) game.board[i * 9] = 0;
        game.hand[0] = shape(0, 1);
        game.hand[1] = shape(5, 1);
        game.hand[2] = null;
        game.board[1] = 0;
        game.place(0, 0, 0);
        assertTrue(game.over);
        Kept.write(file, game);
        assertTrue(Blocks.read(file, new Random(1)).over, "and stays so");
        // Something broken starts again, but the best one isn't gone.
        game.best = 4321;
        game.board = new int[3];
        Kept.write(file, game);
        Blocks fresh = Blocks.read(file, new Random(1));
        assertEquals(4321, fresh.best);
        assertEquals(64, fresh.board.length);
    }

    /** Whoever plays without much thought gets somewhere, and it never takes long to find new shapes. */
    @Test
    void fair() {
        long longest = 0;
        int turns = 0;
        for (int seed = 0; seed < 30; seed++) {
            Random random = new Random(seed);
            Blocks game = Blocks.read(Path.of("nothing-" + seed + ".json"), random);
            for (int turn = 0; turn < 600 && !game.over; turn++) {
                int which = -1, bestX = 0, bestY = 0, most = Integer.MIN_VALUE;
                for (int i = 0; i < 3; i++) for (int at = 0; at < 64 && game.hand[i] != null; at++) if (game.fits(game.hand[i], at % 8, at / 8)) {
                    int worth = game.look(game.hand[i], at % 8, at / 8).lines() * 100 + beside(game, i, at % 8, at / 8);
                    if (worth > most) {
                        most = worth;
                        which = i;
                        bestX = at % 8;
                        bestY = at / 8;
                    }
                }
                long start = System.nanoTime();
                game.place(which, bestX, bestY);
                longest = Math.max(longest, System.nanoTime() - start);
                turns++;
            }
        }
        System.out.printf("LIVE blocks: %d turns a game, longest %.1f ms%n", turns / 30, longest / 1e6);
        assertTrue(turns / 30 > 40, "turns: " + turns / 30);
        assertTrue(longest < 120e6);
    }

    /** How much of a shape's edge would touch something. */
    private static int beside(Blocks game, int which, int x, int y) {
        int count = 0;
        boolean[][] cells = game.hand[which].cells();
        for (int j = 0; j < cells.length; j++) for (int i = 0; i < cells[j].length; i++) if (cells[j][i]) for (int[] way : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int a = x + i + way[0], b = y + j + way[1];
            if (a < 0 || b < 0 || a >= 8 || b >= 8 || game.board[b * 8 + a] != 0) count++;
        }
        return count;
    }

    private static Blocks.Shape shape(int number, int color) {
        return new Blocks.Shape(number, color);
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void plays() throws Exception {
        Shots shots = new Shots("blocks");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        phone.home.install(App.BLOCKS);
        finger.pause(3000);
        phone.open(App.BLOCKS);
        finger.pause(500);
        shots.take("start");
        finger.click(Canvas.MIDDLE, 100);
        finger.pause(700);
        shots.take("new");
        Blocks game = ((BlocksPage) phone.page()).game();
        Random random = new Random(5);
        for (int i = 0; i < 64; i++) game.board[i] = i / 8 > 2 && (i % 8 < 5 || i / 8 > 5) && i % 8 != 6 ? 1 + random.nextInt(7) : 0;
        game.hand[0] = shape(4, 6);
        game.hand[1] = shape(9, 3);
        game.hand[2] = shape(16, 5);
        Vector2f to = BlocksPage.target(game.hand[0], 6, 5);
        finger.pull(BlocksPage.handX(0), BlocksPage.handY(), to.x + 2, to.y - 2);
        shots.take("holding");
        finger.release(to.x + 2, to.y - 2);
        assertEquals(0, game.board[7 * 8], "cleared");
        finger.pause(150);
        shots.take("cleared");
        assertNull(game.hand[0]);
        // Not onto something that's there.
        to = BlocksPage.target(game.hand[1], 0, 3);
        finger.drag(BlocksPage.handX(1), BlocksPage.handY(), to.x, to.y, 0);
        assertNotNull(game.hand[1]);
        finger.click(Canvas.RIGHT - 9, 23);
        shots.take("menu");
        finger.click(Canvas.MIDDLE, 60);
        // No room for anything.
        for (int i = 0; i < 64; i++) game.board[i] = (i + i / 8) % 2 == 0 ? 1 + random.nextInt(7) : 0;
        game.hand[0] = shape(0, 2);
        to = BlocksPage.target(game.hand[0], 1, 0);
        finger.drag(BlocksPage.handX(0), BlocksPage.handY(), to.x, to.y, 0);
        assertTrue(game.over);
        finger.pause(1500);
        shots.take("over");
        finger.click(Canvas.MIDDLE, 103);
        assertFalse(game.over);
        finger.line();
        shots.close();
    }
}
