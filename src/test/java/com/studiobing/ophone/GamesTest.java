package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Two players with a game in their messages. The phone here is one of them, and everything from the other one comes through the text of a message. */
class GamesTest {
    /** The player's phone with a conversation with somebody who plays too. */
    private static final class Player2 implements AutoCloseable {
        /** Somebody who plays on another server, as turns never go through the chat of this one. */
        static final String FRIEND = "Milo";
        final MessagesTest.Scene scene;
        final Chats.Talk talk;
        final Finger finger;
        final Phone phone;

        Player2(String name) throws Exception {
            scene = new MessagesTest.Scene(name);
            scene.on();
            scene.friend(FRIEND);
            phone = scene.phone;
            finger = scene.finger;
            talk = scene.chats.talk(FRIEND);
            phone.talk(FRIEND);
            finger.pause(500);
        }

        MatchView view() throws Exception {
            return (MatchView) value(scene.page(), "match");
        }

        Board board() throws Exception {
            return (Board) value(view(), "board");
        }

        void open(Match.Kind kind, Match match) throws Exception {
            scene.page().play(talk, kind, match == null ? null : Chats.turn(talk, match.id));
            finger.pause(600);
        }

        /** A turn of the other one, as it would come in. */
        Match comes(Match match) {
            Match read = Match.read(com.google.gson.JsonParser.parseString(match.json().toString()).getAsJsonObject());
            assertNotNull(read);
            assertTrue(MatchCard.fine(read), match.state);
            Chats.Line line = new Chats.Line(false, FRIEND, match.kind.title(), System.currentTimeMillis());
            line.match = read;
            scene.chats.add(talk, line);
            return read;
        }

        /** A turn of the player that was sent earlier. */
        Match went(Match match) {
            Chats.Line line = new Chats.Line(true, "Test", match.kind.title(), System.currentTimeMillis());
            line.match = match;
            scene.chats.add(talk, line);
            return match;
        }

        /** What has really gone out, the way it would arrive. */
        Match sent() {
            Chats.Line line = talk.lines.getLast();
            assertTrue(line.mine);
            assertNotNull(line.match);
            Match read = Match.read(com.google.gson.JsonParser.parseString(line.match.json().toString()).getAsJsonObject());
            assertNotNull(read);
            assertTrue(MatchCard.fine(read));
            return read;
        }

        boolean closed() {
            try {
                return view() == null;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        boolean replays() {
            try {
                return board().replays();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        boolean turn() {
            try {
                return view().turn();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public void close() throws Exception {
            scene.close();
        }
    }

    static Object value(Object of, String name) throws Exception {
        for (Class<?> type = of.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!field.getName().equals(name)) continue;
                field.setAccessible(true);
                return field.get(of);
            }
        }
        throw new NoSuchFieldException(name);
    }

    static float number(Object of, String name) throws Exception {
        return ((Number) value(of, name)).floatValue();
    }

    // ---------------------------------------------------------------- how turns get there

    /** With somebody on the same server, which doesn't have oPhone: everything is hidden from the chat, and nothing of it is ever an ordinary message. */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "behind", matches = ".+")
    void hidden() throws Exception {
        try (MessagesTest.Scene scene = new MessagesTest.Scene("turns")) {
            Chats chats = scene.chats;
            Chats.Talk kai = chats.talk("Kai");
            Match first = new Match(Match.Kind.FOUR, "e".repeat(32), 1, "3", 0), second = new Match(Match.Kind.FOUR, first.id, 2, "34", 0), third = new Match(Match.Kind.FOUR, first.id, 3, "343", 0);
            assertTrue(MatchCard.fine(first) && MatchCard.fine(second) && MatchCard.fine(third));
            // Somebody without a phone can't play, and the chat isn't the way out.
            chats.play(kai, first);
            assertTrue(kai.lines.getLast().failed(), "no phone, no game");
            assertTrue(scene.server.whispers.isEmpty());

            chats.phones.knows("Kai", true);
            chats.again(kai, kai.lines.getLast());
            Chats.Line mine = kai.lines.getLast();
            assertEquals(1, kai.lines.size());
            assertEquals(com.studiobing.ophone.far.Far.State.SENDING, mine.state);
            scene.until("all of it is out", () -> !scene.server.whispers.isEmpty());
            for (int i = 0; i < 200; i++) chats.phones.tick();
            Slips read = new Slips("Group", 24);
            byte[] all = null;
            for (String one : scene.server.whispers) {
                assertTrue(one.startsWith("Kai: [oPhone] "), one);
                all = read.add("Test", one.substring(5));
            }
            assertNotNull(all, "the whole turn");
            String id = mine.id;
            scene.server.whispers.clear();

            // The same turn comes in here as if it was from Kai. It's in the conversation once, and he's told that it's there.
            chats.groups.hear("Kai", Groups.pack(new com.studiobing.ophone.far.Letter(com.studiobing.ophone.far.Letter.newId(), 0, new java.util.UUID(0, 0), new java.util.UUID(0, 0), com.studiobing.ophone.far.Letter.Kind.TEXT, "Connect 4: turn 2", null, null, java.util.List.of(), null, null,
                "{\"match\":" + second.json() + "}")));
            assertEquals(2, kai.lines.size());
            Chats.Line theirs = kai.lines.getLast();
            assertFalse(theirs.mine);
            assertNotNull(theirs.match);
            for (int i = 0; i < 200; i++) chats.phones.tick();
            assertEquals(1, scene.server.whispers.size());
            chats.groups.hear("Kai", Groups.pack(new com.studiobing.ophone.far.Letter(com.studiobing.ophone.far.Letter.newId(), 0, new java.util.UUID(0, 0), new java.util.UUID(0, 0), com.studiobing.ophone.far.Letter.Kind.TEXT, "hi", null, null, java.util.List.of(), null, null, null)));
            assertEquals(2, kai.lines.size(), "words still only come as /msg");

            // His phone says that the first one is there.
            String said = scene.server.whispers.getLast().substring(5);
            byte[] answer = new Slips("Group", 24).add("Test", said);
            assertNotNull(answer);
            chats.groups.hear("Kai", Groups.pack(new com.studiobing.ophone.far.Letter(id, 0, new java.util.UUID(0, 0), new java.util.UUID(0, 0), com.studiobing.ophone.far.Letter.Kind.MORE, "", null, id, java.util.List.of(), null, null, "{\"there\":1}")));
            assertEquals(com.studiobing.ophone.far.Far.State.ARRIVED, mine.state);

            // Older phones send it as a message with the rest beside it. That isn't for the chat either.
            chats.expect("Kai", Chats.ref(new Chats.Line(false, "Kai", "Connect 4: turn 2", 0)), null, "{\"match\":" + second.json() + "}");
            assertTrue(chats.heard(net.minecraft.text.Text.literal("Kai whispers to you: Connect 4: turn 2")), "kept out of the chat");
            assertNotNull(kai.lines.getLast().match);
            assertFalse(chats.heard(net.minecraft.text.Text.literal("Kai whispers to you: hello")), "everything else stays in it");

            // Nobody answers.
            chats.play(kai, third);
            Chats.Line last = kai.lines.getLast();
            assertEquals(com.studiobing.ophone.far.Far.State.SENDING, last.state);
            last.time -= 60_000;
            for (int i = 0; i < 25; i++) chats.tick(net.minecraft.client.MinecraftClient.getInstance());
            assertTrue(last.failed(), "not delivered");
        }
    }

    // ---------------------------------------------------------------- chess

    private static Vector2f square(Player2 table, String name) throws Exception {
        Board board = table.board();
        int file = name.charAt(0) - 'a', rank = name.charAt(1) - '1';
        boolean white = table.view().me == 0;
        float cell = number(board, "cell");
        return new Vector2f(number(board, "x") + ((white ? file : 7 - file) + 0.5F) * cell, number(board, "y") + ((white ? 7 - rank : rank) + 0.5F) * cell);
    }

    private static void drag(Player2 table, String from, String to) throws Exception {
        Vector2f a = square(table, from), b = square(table, to);
        table.finger.press(a.x, a.y);
        table.finger.move(a.x, a.y, b.x, b.y, 6);
        table.finger.release(b.x, b.y);
        table.finger.pause(350);
    }

    private static void click(Player2 table, String at) throws Exception {
        Vector2f one = square(table, at);
        table.finger.click(one.x, one.y);
        table.finger.pause(350);
    }

    private static Match chess(String id, String moves) {
        Chess game = GameRulesTest.play(moves);
        return new Match(Match.Kind.CHESS, id.repeat(32), game.turn, game.write(), game.over);
    }

    private static void send(Player2 table) throws Exception {
        // Next to the one to take it back.
        Board board = table.board();
        float below = number(board, "y") + 8 * number(board, "cell") + 6.5F + 1.5F + 5.5F;
        table.finger.click(Canvas.MIDDLE + 7, below);
        table.finger.pause(200);
    }

    @Test
    void chessGoesBackAndForth() throws Exception {
        try (Player2 table = new Player2("chess")) {
            table.open(Match.Kind.CHESS, null);
            Shots shots = table.scene.shots;
            assertEquals(0, table.view().me);
            shots.take("new game");
            click(table, "g1");
            shots.take("picked");
            click(table, "f3");
            assertTrue(table.view().game.done);
            shots.take("moved");
            // Taken back, and another one instead.
            float below = number(table.board(), "y") + 8 * number(table.board(), "cell") + 6.5F + 1.5F + 5.5F;
            table.finger.click(Canvas.MIDDLE - 18, below);
            table.finger.pause(350);
            assertFalse(table.view().game.done);
            Vector2f from = square(table, "e2"), to = square(table, "e4");
            table.finger.press(from.x, from.y);
            table.finger.move(from.x, from.y, to.x, to.y, 6);
            shots.take("in the hand");
            table.finger.release(to.x, to.y);
            table.finger.pause(400);
            assertEquals(Chess.PAWN, ((Chess) table.view().game).board[28]);
            int lines = table.talk.lines.size();
            send(table);
            assertEquals(lines + 1, table.talk.lines.size());
            shots.take("sent");
            table.scene.until("it goes back", table::closed);
            table.finger.pause(500);
            Match mine = table.sent();
            assertEquals(1, mine.turn);
            shots.take("conversation");
            // Opened again it's only for looking.
            table.open(Match.Kind.CHESS, mine);
            drag(table, "d2", "d4");
            assertSame(table.view().game, table.view().last);
            // The other one answers while it's open.
            Chess theirs = (Chess) Game.read(mine).next();
            theirs.play(new Chess.Move(51, 35, 0));
            Match answer = table.comes(mine.next(theirs.write(), theirs.over));
            table.scene.until("it shows that", table::replays);
            table.scene.until("and lets go on", table::turn);
            assertEquals("", Chats.turn(table.talk, mine.id).match.begun, "seen once");
            drag(table, "e4", "d5");
            shots.take("took one");
            send(table);
            table.scene.until("it goes back", table::closed);
            assertEquals(3, table.sent().turn);
            assertEquals(answer.id, table.sent().id);

            Match check = table.comes(chess("a", "e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7"));
            table.open(Match.Kind.CHESS, check);
            table.scene.until("over", () -> !table.replays());
            table.finger.pause(900);
            assertEquals(1, table.view().me);
            shots.take("lost");
            Match long1 = table.comes(chess("b", "e2e4 d7d5 e4d5 d8d5 b1c3 d5a5 d2d4 c7c6 g1f3 g8f6 f1c4 c8f5 c1d2 e7e6 c3d5 a5d8 d5f6 d8f6 d1e2 f8b4 a2a3 b4d2 e1d2 b7b5 c4a2 b8d7 h1e1 e8g8 d2c1 a7a5 c1b1 a5a4 g2g4 f5g6 h2h4 h7h6 g4g5 h6g5 h4g5 f6f5 f3h4 f5g5 h4g6 g5g6 e2f3 d7f6 e1g1 g6h6 g1g3 f6d5 g3g1 b5b4 a3b4 d5b4 a2c4 a4a3 g1g3"));
            table.phone.dark(false);
            table.open(Match.Kind.CHESS, long1);
            table.scene.until("turn", table::turn);
            drag(table, "a3", "a2");
            shots.take("light, black");
            shots.large("chess-light");
            click(table, "c6");
            table.finger.pause(300);
        }
    }

    @Test
    void chessKnowsEveryEnd() throws Exception {
        try (Player2 table = new Player2("chess-ends")) {
            Shots shots = table.scene.shots;
            Match promotes = table.comes(chess("c", "a2a4 b7b5 a4b5 a7a6 b5a6 c8b7 a6b7 b8c6"));
            table.open(Match.Kind.CHESS, promotes);
            shots.take("their move again");
            table.scene.until("turn", table::turn);
            click(table, "b7");
            click(table, "a8");
            table.finger.pause(200);
            shots.take("what to turn into");
            // The last one of the four is a knight.
            float size = 8 * number(table.board(), "cell"), one = Math.max(size / 8 * 1.3F, 12), left = number(table.board(), "x") + (size - 4 * one - 4) / 2;
            table.finger.click(left + 2 + 3.5F * one, number(table.board(), "y") + size / 2);
            table.finger.pause(400);
            assertEquals(Chess.KNIGHT, ((Chess) table.view().game).board[56]);
            shots.take("a knight");
            send(table);
            table.scene.until("it goes back", table::closed);

            // One before mate.
            Match mates = table.comes(chess("d", "e2e4 e7e5 f1c4 b8c6 d1h5 g8f6"));
            table.open(Match.Kind.CHESS, mates);
            table.finger.click(Canvas.MIDDLE, 80);
            table.scene.until("skipped", table::turn);
            drag(table, "h5", "f7");
            send(table);
            table.finger.pause(900);
            assertEquals(1, table.sent().over);
            assertFalse(table.closed());
            shots.take("won");
            shots.large("won-large");
            // Right into a new one.
            table.finger.click(Canvas.MIDDLE, Canvas.END - 1 - 35 + 26);
            table.finger.pause(700);
            assertNull(table.view().line);
            assertEquals(1, table.view().game.turn);
            table.phone.back();
            table.finger.pause(500);

            Match check = table.comes(chess("f", "e2e4 d7d5 f1b5"));
            table.open(Match.Kind.CHESS, check);
            table.scene.until("turn", table::turn);
            shots.take("check");
            table.finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6F);
            table.finger.pause(400);
            shots.take("menu");
            table.finger.click(Canvas.RIGHT - 20, Canvas.TOP + 11.5F + 1.5F + 10.5F * 1.5F);
            table.finger.pause(500);
            shots.take("sure?");
            table.finger.click(Canvas.MIDDLE + 12, 78 + 11);
            table.finger.pause(900);
            assertEquals(-1, table.sent().over);
            shots.take("gave up");
            table.phone.back();
            table.finger.pause(400);
            Match draw = table.comes(chess("0", "g1f3 g8f6 f3g1 f6g8 g1f3 g8f6 f3g1 f6g8"));
            table.open(Match.Kind.CHESS, draw);
            table.scene.until("over", () -> !table.replays());
            table.finger.pause(700);
            shots.take("draw");
        }
    }

    // ---------------------------------------------------------------- sea battle

    private static void shoot(Player2 table, int cell) throws Exception {
        float size = number(table.board(), "size") / 10;
        table.finger.click(number(table.board(), "x") + (cell % 10 + 0.5F) * size, number(table.board(), "y") + (cell / 10 + 0.5F) * size);
    }

    private static boolean ready(Player2 table) {
        try {
            return table.turn() && ((Integer) value(table.board(), "cell")) < 0;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void seaBattleGoesBackAndForth() throws Exception {
        try (Player2 table = new Player2("sea")) {
            Shots shots = table.scene.shots;
            table.open(Match.Kind.SEA, null);
            shots.take("placing");
            Board board = table.board();
            float below = number(board, "y") + number(board, "size") + 4 + 3 + 5;
            table.finger.click(Canvas.MIDDLE - 15, below);
            table.finger.pause(300);
            // Everything to known places first.
            Sea.Fleet fleet = (Sea.Fleet) value(board, "placing");
            int[] at = {11, 31, 51, 71, 91};
            for (int i = 0; i < 5; i++) {
                fleet.at[i] = at[i];
                fleet.down[i] = false;
            }
            table.finger.pause(300);
            float cell = number(board, "size") / 10, x = number(board, "x"), y = number(board, "y");
            // The smallest one is turned around with a click, and doesn't fit below the edge, so it goes up.
            table.finger.click(x + 1.5F * cell, y + 9.5F * cell);
            table.finger.pause(300);
            fleet = (Sea.Fleet) value(board, "placing");
            assertTrue(fleet.down[4]);
            assertTrue(fleet.fits());
            table.finger.press(x + 2.5F * cell, y + 1.5F * cell);
            table.finger.move(x + 2.5F * cell, y + 1.5F * cell, x + 5.5F * cell, y + 0.5F * cell, 6);
            shots.take("a ship in the hand");
            table.finger.release(x + 5.5F * cell, y + 0.5F * cell);
            table.finger.pause(300);
            fleet = (Sea.Fleet) value(board, "placing");
            assertEquals(4, fleet.at[0]);
            table.finger.click(Canvas.MIDDLE + 15, below);
            table.finger.pause(300);
            shots.take("sent");
            table.scene.until("it goes back", table::closed);
            Match mine = table.sent();
            assertEquals(1, mine.turn);

            // The other one hits one of them twice, then misses.
            Sea theirs = (Sea) Game.read(mine).next();
            Sea.Fleet noors = new Sea.Fleet();
            int[] places = {0, 20, 40, 60, 80};
            System.arraycopy(places, 0, noors.at, 0, 5);
            theirs.place(noors);
            theirs.shoot(4);
            theirs.shoot(5);
            theirs.shoot(99);
            Match answer = table.comes(mine.next(theirs.write(), 0));
            table.open(Match.Kind.SEA, answer);
            assertTrue(table.replays());
            table.finger.pause(900);
            shots.take("what they did");
            table.scene.until("turn", table::turn);
            assertFalse(((Sea) table.view().game).can(-1));
            shots.take("turn");
            // The ship with two squares, then into the water.
            shoot(table, 80);
            table.finger.pause(300);
            shots.take("a shot falls");
            table.scene.until("down", () -> ready(table));
            assertEquals(Sea.HIT, ((Sea) table.view().game).shot[1][80]);
            assertEquals(table.view().game.write(), Chats.turn(table.talk, mine.id).match.begun);
            // Closed in the middle of it, and opened again.
            table.phone.back();
            table.finger.pause(500);
            table.open(Match.Kind.SEA, answer);
            assertFalse(table.replays());
            assertEquals(Sea.HIT, ((Sea) table.view().game).shot[1][80]);
            shoot(table, 81);
            table.finger.pause(520);
            shots.take("sunk");
            table.scene.until("down", () -> ready(table));
            shoot(table, 55);
            table.scene.until("it goes back", table::closed);
            table.finger.pause(400);
            shots.take("conversation");
            Match third = table.sent();
            assertEquals(3, third.turn);
            assertEquals(0, third.over);

            // Nearly at the end.
            table.phone.dark(false);
            Sea now = (Sea) Game.read(third).next();
            now.shoot(50);
            now = (Sea) Game.read(Match.Kind.SEA, 4, now.write()).next();
            for (int i = 0; i < 4; i++) for (int part = 0; part < Sea.LONG[i] - (i == 3 ? 1 : 0); part++) now.shoot(places[i] + part);
            now.shoot(97);
            table.went(new Match(Match.Kind.SEA, third.id, 5, now.write(), 0));
            now = (Sea) now.next();
            now.shoot(96);
            Match last = table.comes(new Match(Match.Kind.SEA, third.id, 6, now.write(), 0));
            table.open(Match.Kind.SEA, last);
            table.scene.until("turn", table::turn);
            shots.take("light");
            shots.large("sea-light");
            shoot(table, 62);
            table.scene.until("won", () -> table.talk.lines.getLast().mine && table.talk.lines.getLast().match.turn == 7);
            table.finger.pause(900);
            assertEquals(1, table.sent().over);
            assertFalse(table.closed());
            shots.take("won");
        }
    }

    // ---------------------------------------------------------------- pool

    private static void pull(Player2 table, float part) throws Exception {
        Board.Area slider = (Board.Area) value(table.board(), "slider");
        float x = slider.x() + slider.wide() / 2, y = slider.y() + 6;
        table.finger.press(x, y);
        table.finger.move(x, y, x, y + slider.high() * 0.72F * part, 8);
    }

    private static void let(Player2 table, float part) throws Exception {
        Board.Area slider = (Board.Area) value(table.board(), "slider");
        table.finger.release(slider.x() + slider.wide() / 2, slider.y() + 6 + slider.high() * 0.72F * part);
    }

    private static Match pool(String id, int turn, int first, int hand, String shot, double... balls) {
        StringBuilder text = new StringBuilder();
        Game.put(text, first, 1);
        Game.put(text, hand, 1);
        double[][] at = new double[16][];
        for (int i = 0; i < balls.length; i += 3) at[(int) balls[i]] = new double[]{balls[i + 1], balls[i + 2]};
        for (double[] one : at) {
            if (one == null) {
                text.append('.');
                continue;
            }
            Game.put(text, (int) Math.round((one[0] + 4) * 1000), 3);
            Game.put(text, (int) Math.round((one[1] + 4) * 1000), 3);
        }
        Pool game = (Pool) Game.read(Match.Kind.POOL, turn, text + shot);
        assertNotNull(game, text + shot);
        assertTrue(game.done);
        return new Match(Match.Kind.POOL, id.repeat(32), turn, game.write(), game.over);
    }

    /** One shot as text. */
    private static String shot(double angle, int power) {
        StringBuilder text = new StringBuilder();
        Game.put(text, (int) Math.floorMod(Math.round(angle / 360 * Pool.AROUND), (long) Pool.AROUND), 4);
        Game.put(text, power, 2);
        Game.put(text, 30, 1);
        Game.put(text, 30, 1);
        return text.toString();
    }

    @Test
    void poolGoesBackAndForth() throws Exception {
        try (Player2 table = new Player2("pool")) {
            Shots shots = table.scene.shots;
            table.open(Match.Kind.POOL, null);
            shots.take("new game");
            shots.large("rack");
            pull(table, 0.9F);
            shots.take("pulled back");
            let(table, 0.9F);
            table.finger.pause(500);
            shots.take("break");
            Pool first = (Pool) table.view().game;
            assertEquals(1, first.shots.size());
            // Closed in the middle of it, it has still happened.
            table.phone.back();
            table.finger.pause(500);
            table.open(Match.Kind.POOL, null);
            assertEquals(first.write(), table.view().game.write());
            while (!table.closed() && table.talk.lines.stream().noneMatch(line -> line.match != null)) {
                if (table.turn()) {
                    // Softly to the side until the turn is over.
                    pull(table, 0.2F);
                    let(table, 0.2F);
                }
                table.finger.pause(300);
            }
            table.scene.until("it goes back", table::closed);
            table.finger.pause(400);
            Match mine = table.sent();
            assertEquals(1, mine.turn);
            shots.take("conversation");
            shots.large("cards");

            // They hit nothing, so the ball can go anywhere.
            Match foul = table.comes(pool("a", 2, Pool.OPEN, Pool.LIES, shot(0, 200), 0, 25, 70, 1, 12, 20, 2, 40, 30, 3, 30, 12, 8, 25, 25, 9, 8, 50, 10, 42, 60, 11, 20, 88));
            table.open(Match.Kind.POOL, foul);
            assertTrue(table.replays());
            shots.take("their shot");
            table.scene.until("turn", table::turn);
            shots.take("ball in hand");
            Board board = table.board();
            Object lay = value(board, "lay");
            float size = number(lay, "size"), x = number(lay, "x") + 4.2F * size, y = number(lay, "y") + 4.2F * size;
            Table shown = (Table) value(board, "shown");
            Vector2f ball = new Vector2f(x + (float) shown.x[0] * size, y + (float) shown.y[0] * size);
            table.finger.press(ball.x, ball.y);
            table.finger.move(ball.x, ball.y, x + 20 * size, y + 30 * size, 8);
            table.finger.release(x + 20 * size, y + 30 * size);
            table.finger.pause(200);
            shown = (Table) value(board, "shown");
            assertEquals(20, shown.x[0], 0.5);
            assertEquals(30, shown.y[0], 0.5);
            shots.take("placed");
            // Somewhere else to aim, with a little spin.
            table.finger.click(x + 12 * size, y + 20 * size);
            Board.Area spin = (Board.Area) value(board, "ball");
            table.finger.click(spin.x() + spin.wide() / 2, spin.y() + spin.high() / 2);
            table.finger.pause(300);
            float middleX = number(lay, "x") + 29.2F * size, middleY = number(lay, "y") + 54.2F * size;
            table.finger.click(middleX + 3, middleY + 7);
            table.finger.pause(200);
            shots.take("spin");
            table.finger.click(middleX, number(lay, "y") + 6);
            table.finger.pause(300);
            assertTrue((Integer) value(board, "high") < -5);
            pull(table, 0.55F);
            shots.take("aimed");
            shots.large("aimed-large");
            let(table, 0.55F);
            table.finger.pause(250);
            shots.take("rolls");
            Pool after = (Pool) table.view().game;
            assertEquals(1, after.shots.size());
            table.scene.until("rests", () -> table.closed() || table.turn());
            System.out.println("first: " + after.first + ", foul " + after.foul + ", down " + after.table.down[1]);
        }
    }

    @Test
    void poolEnds() throws Exception {
        try (Player2 table = new Player2("pool-ends")) {
            Shots shots = table.scene.shots;
            table.phone.dark(true);
            // The black one is right in front of a pocket, and they have missed.
            Match chance = table.comes(pool("b", 4, Pool.SOLIDS, Pool.LIES, shot(45, 60), 0, 20, 20, 8, 6, 6, 9, 24, 24, 12, 30, 70));
            table.open(Match.Kind.POOL, chance);
            table.scene.until("turn", table::turn);
            table.finger.pause(300);
            shots.take("the black one");
            pull(table, 0.3F);
            let(table, 0.3F);
            table.scene.until("sent", () -> table.talk.lines.getLast().mine);
            table.finger.pause(900);
            assertEquals(1, table.sent().over);
            shots.take("won");
            table.phone.back();
            table.finger.pause(400);
            table.phone.dark(false);
            Match lost = table.comes(pool("c", 6, Pool.STRIPES, Pool.LIES, shot(225, 300), 0, 20, 20, 8, 6, 6, 9, 40, 20, 12, 30, 70));
            table.open(Match.Kind.POOL, lost);
            table.scene.until("over", () -> !table.replays());
            table.finger.pause(900);
            shots.take("lost");
            table.phone.back();
            table.finger.pause(500);
            shots.take("conversation");
        }
    }

    // ---------------------------------------------------------------- connect 4

    /** Above a column, where the next disc waits. */
    private static Vector2f above(Player2 table, int column) throws Exception {
        float one = number(table.board(), "one");
        return new Vector2f(number(table.board(), "x") + column * one, number(table.board(), "y") - 0.28F * one);
    }

    private static boolean falls(Player2 table) {
        try {
            return value(table.board(), "fall") != null;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void drop(Player2 table, int column) throws Exception {
        Vector2f at = above(table, column);
        table.finger.click(at.x, at.y + 3 * number(table.board(), "one"));
        table.scene.until("it lands", () -> !falls(table));
    }

    /** The button next to the one to take it back. */
    private static void sendFour(Player2 table, boolean back) throws Exception {
        float y = number(table.board(), "y") + 7.34F * number(table.board(), "one") + 3 + 5.5F;
        table.finger.click(back ? Canvas.MIDDLE - 18 : Canvas.MIDDLE + 7, y);
        table.finger.pause(back ? 450 : 200);
    }

    private static Match four(String id, String columns) {
        Match match = GameRulesTest.four(GameRulesTest.drop(columns));
        return new Match(match.kind, id.repeat(32), match.turn, match.state, match.over);
    }

    @Test
    void connectFourGoesBackAndForth() throws Exception {
        try (Player2 table = new Player2("four")) {
            Shots shots = table.scene.shots;
            table.phone.dark(false);
            // From the menu, like a player would.
            table.finger.click(Canvas.X + 8, Canvas.END - 7);
            table.finger.pause(300);
            table.finger.click(Canvas.X + 20, Canvas.END - 1.5 - 11 - 2 - 1.5 - 10.5 * 0.5);
            table.finger.pause(400);
            shots.take("which one");
            shots.large("four-menu");
            table.finger.click(Canvas.X + 20, Canvas.END - 1.5 - 11 - 2 - 1.5 - 10.5 * 0.5);
            table.finger.pause(600);
            assertInstanceOf(FourBoard.class, table.board());
            shots.take("new game");
            shots.large("four-new");
            // Dragged somewhere else, and let go outside of it: nothing happens.
            Vector2f from = above(table, 4), to = above(table, 6);
            table.finger.press(from.x, from.y);
            table.finger.move(from.x, from.y, to.x, to.y, 6);
            table.finger.pause(250);
            shots.take("in the hand");
            table.finger.release(to.x, Canvas.END - 3);
            table.finger.pause(300);
            assertFalse(table.view().game.done);
            // Let go above a column, and it falls.
            to = above(table, 3);
            table.finger.press(from.x, from.y);
            table.finger.move(from.x, from.y, to.x, to.y, 6);
            table.finger.release(to.x, to.y);
            assertTrue(table.view().game.done);
            table.finger.pause(330);
            shots.take("falls");
            table.scene.until("it lands", () -> !falls(table));
            shots.take("landed");
            assertEquals(1, ((Four) table.view().game).board[2]);
            sendFour(table, true);
            assertFalse(table.view().game.done, "taken back");
            assertNull(table.view().last);
            drop(table, 4);
            assertEquals(1, ((Four) table.view().game).board[3]);
            int lines = table.talk.lines.size();
            sendFour(table, false);
            assertEquals(lines + 1, table.talk.lines.size());
            table.scene.until("it goes back", table::closed);
            table.finger.pause(500);
            Match mine = table.sent();
            assertEquals(1, mine.turn);
            shots.take("conversation");
            // The other one answers while it's open.
            table.open(Match.Kind.FOUR, mine);
            drop(table, 2);
            assertSame(table.view().game, table.view().last, "not my turn");
            Four theirs = (Four) Game.read(mine).next();
            theirs.play(3);
            table.comes(mine.next(theirs.write(), theirs.over));
            table.scene.until("it shows that", table::replays);
            table.finger.pause(WAITING);
            shots.take("their disc falls");
            table.scene.until("and lets go on", table::turn);
            drop(table, 3);
            sendFour(table, false);
            table.scene.until("it goes back", table::closed);
            assertEquals(3, table.sent().turn);

            // A column with no room, and the one that wins.
            Match wins = table.comes(four("a", "44444333526256"));
            table.open(Match.Kind.FOUR, wins);
            table.scene.until("turn", table::turn);
            shots.take("could win");
            shots.large("four-light");
            table.phone.back();
            table.finger.pause(500);
            Match filled = table.comes(four("b", "444444"));
            table.phone.dark(true);
            table.open(Match.Kind.FOUR, filled);
            table.scene.until("turn", table::turn);
            table.finger.pause(300);
            Vector2f over = above(table, 4);
            table.finger.click(over.x, over.y);
            assertFalse(table.view().game.done);
            shots.take("full column");
            table.phone.back();
            table.finger.pause(500);
            Match chance = table.comes(four("c", "5116352522373454"));
            table.open(Match.Kind.FOUR, chance);
            table.finger.click(Canvas.MIDDLE, 80);
            table.scene.until("skipped", table::turn);
            shots.take("dark");
            shots.large("four-dark");
            for (int column = 1; column <= 7; column++) {
                Four may = (Four) Game.read(chance).next();
                if (may.can(column - 1)) may.play(column - 1);
                if (may.over == 1) {
                    drop(table, column);
                    break;
                }
            }
            sendFour(table, false);
            table.finger.pause(900);
            assertEquals(1, table.sent().over);
            shots.take("won");
            shots.large("four-won");
            table.phone.back();
            table.finger.pause(500);
            shots.take("won, conversation");
            table.phone.dark(false);
            Match lost = table.comes(four("e", "7172717"));
            table.open(Match.Kind.FOUR, lost);
            table.scene.until("over", () -> !table.replays());
            table.finger.pause(900);
            shots.take("lost");
            shots.large("four-lost");
            table.phone.back();
            table.finger.pause(500);
            Match draw = table.comes(four("f", GameRulesTest.FULL));
            table.open(Match.Kind.FOUR, draw);
            table.scene.until("over", () -> !table.replays());
            table.finger.pause(900);
            shots.take("draw");
            table.phone.back();
            table.finger.pause(500);
            shots.take("conversation with all");

            Match still = table.comes(four("9", "5116352522373454"));
            for (Handset one : new Handset[]{Handset.FIVE_S, Handset.ORIGINAL, Handset.DUO, null}) {
                if (one != null) table.phone.look().handset = one;
                else table.phone.look().opened = true;
                table.phone.dark(one == Handset.ORIGINAL || one == null);
                table.finger.pause(900);
                table.open(Match.Kind.FOUR, still);
                table.scene.until("turn", table::turn);
                table.finger.pause(300);
                String name = one == null ? "open" : one.name().toLowerCase(java.util.Locale.ROOT);
                shots.take(name);
                // It isn't sent, so it's still their turn on the next phone.
                drop(table, 7);
                shots.take(name + " moved");
                if (one == null) shots.large("four-duo");
                table.phone.back();
                table.finger.pause(450);
            }
        }
    }

    /** Until their disc is about halfway down. */
    private static final int WAITING = 950;

    // ---------------------------------------------------------------- every phone

    @Test
    void gamesFitOnEveryPhone() throws Exception {
        try (Player2 table = new Player2("game-phones")) {
            Shots shots = table.scene.shots;
            Match chess = table.comes(chess("a", "e2e4 d7d5 e4d5 d8d5 b1c3 d5a5"));
            Sea sea = new Sea();
            sea.place(Sea.Fleet.random(new Random(2)));
            Sea second = (Sea) sea.next();
            second.place(Sea.Fleet.random(new Random(3)));
            while (!second.done) second.shoot(17 + second.count() * 11);
            Match ships = table.comes(new Match(Match.Kind.SEA, "b".repeat(32), 2, second.write(), 0));
            Match balls = table.comes(pool("c", 2, Pool.OPEN, Pool.LIES, shot(0, 200), 0, 25, 70, 1, 12, 20, 2, 40, 30, 3, 30, 12, 8, 25, 25, 9, 8, 50, 10, 42, 60, 11, 20, 88));
            for (Handset one : new Handset[]{Handset.PRO_16, Handset.FIVE_S, Handset.ORIGINAL, Handset.DUO, null}) {
                if (one != null) table.phone.look().handset = one;
                else table.phone.look().opened = true;
                table.phone.dark(one == Handset.ORIGINAL || one == Handset.DUO);
                table.finger.pause(900);
                String name = one == null ? "open" : one.name().toLowerCase(java.util.Locale.ROOT);
                for (Match match : new Match[]{chess, ships, balls}) {
                    table.open(match.kind, match);
                    table.scene.until("turn", table::turn);
                    table.finger.pause(300);
                    shots.take(name + " " + match.kind.id());
                    if (one == null || one == Handset.PRO_16) shots.large((one == null ? "duo-" : "light-") + match.kind.id());
                    table.phone.back();
                    table.finger.pause(450);
                }
                if (one == Handset.FIVE_S) {
                    table.open(Match.Kind.SEA, null);
                    shots.take(name + " placing");
                    table.phone.back();
                    table.finger.pause(450);
                }
                shots.take(name + " talk");
            }
        }
    }

    /** How they look in a conversation, in both colors, from both players and when they're over. */
    @Test
    void gamesAreSmallInMessages() throws Exception {
        try (Player2 table = new Player2("game-cards")) {
            Sea sea = new Sea();
            sea.place(Sea.Fleet.random(new Random(2)));
            Sea second = (Sea) sea.next();
            second.place(Sea.Fleet.random(new Random(3)));
            for (int i = 0; i < 5; i++) second.shoot(second.fleets[0].cell(0, i));
            second.shoot(second.fleets[0].cell(1, 1));
            for (int cell = 99; !second.done; cell--) if (second.fleets[0].on(cell) < 0) second.shoot(cell);
            Match[] all = {chess("a", "e2e4 d7d5 e4d5 d8d5 b1c3 d5a5"), new Match(Match.Kind.SEA, "b".repeat(32), 2, second.write(), 0),
                pool("c", 2, Pool.OPEN, Pool.LIES, shot(0, 200), 0, 25, 70, 1, 12, 20, 2, 40, 30, 3, 30, 12, 8, 25, 25, 9, 8, 50, 10, 42, 60, 11, 20, 88),
                chess("1", "e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7"), pool("2", 6, Pool.STRIPES, Pool.LIES, shot(225, 300), 0, 20, 20, 8, 6, 6, 9, 40, 20, 12, 30, 70), chess("3", "g1f3 g8f6 f3g1 f6g8 g1f3 g8f6 f3g1 f6g8")};
            for (Match match : all) assertTrue(MatchCard.fine(match));
            if (System.getProperty("pictures") == null) return;
            BufferedImage both = new BufferedImage(1960, 800, BufferedImage.TYPE_INT_RGB);
            for (int dark = 0; dark < 2; dark++) {
                table.phone.dark(dark == 1);
                table.finger.pause(300);
                BufferedImage one = Studio.draw(980, 200, 2, dark == 1 ? 0xFF000000 : 0xFFFFFFFF, context -> {
                    for (int i = 0; i < all.length; i++) {
                        // Each one where it's on the glass, as nothing is drawn next to that.
                        Canvas c = new Canvas(new Paint(context, new Pose((Pose.WIDTH / 2F - Canvas.X - 9 + i * 54) * 6, (Pose.HEIGHT / 2F - Canvas.Y - 28) * 6, 6, 0, 0, 0)), null);
                        Chats.Line line = new Chats.Line(i % 2 == 1, i % 2 == 1 ? "Test" : "Noor", "", 0);
                        line.match = all[i];
                        MatchCard.draw(c, table.phone, table.talk, line, Canvas.X + 11, Canvas.Y + 30);
                        c.paint.finish();
                    }
                });
                both.createGraphics().drawImage(one, 0, dark * 400, null);
            }
            Studio.save(both, new File(System.getProperty("pictures"), "game-cards.png"));
            table.phone.dark(false);
            for (int i = 0; i < 3; i++) {
                Match match = table.comes(all[i]);
                table.open(match.kind, match);
                table.scene.until("turn", table::turn);
                if (i == 2) pull(table, 0.7F);
                table.finger.pause(200);
                table.scene.shots.take("light " + match.kind.id());
                table.scene.shots.large("light-" + match.kind.id());
                if (i == 2) let(table, 0.7F);
                table.phone.back();
                table.finger.pause(450);
            }
        }
    }
}
