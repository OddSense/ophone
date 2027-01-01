package com.studiobing.ophone;

import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.far.Side;
import com.studiobing.ophone.far.TestAccount;
import com.studiobing.ophone.far.TestRelay;
import net.minecraft.client.texture.NativeImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What messages can be besides words: effects, changes, polls, stickers, and the ones that are sent later. The other phone is made up, and so are all relays. */
class RichTest {
    private static final double SEND = Canvas.RIGHT - 8.5, ROW = Canvas.END - 7;

    /** A conversation that's open, with something in it from both. */
    private static Chats.Talk begin(MessagesTest.Scene scene, Side milo) throws Exception {
        scene.on();
        scene.phone.look().effects = true;
        scene.phone.open(App.MESSAGES);
        scene.page().show("Milo");
        Chats.Talk talk = scene.chats.talk("Milo");
        milo.far.text(scene.account.id(), "the bridge is done", null);
        scene.until("the first one", () -> talk.lines.size() == 1);
        scene.chats.send(talk, "nice, it looks great from up here", null);
        scene.until("the second one", () -> talk.lines.size() == 2 && talk.lines.getLast().state == Far.State.ARRIVED);
        return talk;
    }

    private static Letter last(Side side, Letter.Kind kind) {
        return side.letters.stream().filter(one -> one.kind() == kind).reduce((one, other) -> other).orElse(null);
    }

    /** From holding the button to send to every effect on the glass. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void effects() throws Exception {
        try (MessagesTest.Scene scene = new MessagesTest.Scene("effects"); Side milo = scene.friend("Milo")) {
            Chats.Talk talk = begin(scene, milo);
            Finger finger = scene.finger;
            finger.type("we found a mansion");
            finger.press(SEND, ROW);
            finger.pause(700);
            finger.release(SEND, ROW);
            scene.shots.take("held");
            // Loud is the second one from above.
            double first = Canvas.END - 16 - 44 + 5.5;
            finger.click(Canvas.RIGHT - 16, first + 11);
            finger.pause(600);
            scene.shots.take("loud");
            finger.click(Canvas.MIDDLE + 11, Canvas.TOP + 12);
            finger.pause(1500);
            scene.shots.take("screen");
            finger.press(Canvas.MIDDLE + 10, 90);
            finger.move(Canvas.MIDDLE + 10, 90, Canvas.MIDDLE - 14, 90, 4);
            finger.release(Canvas.MIDDLE - 14, 90);
            finger.pause(1700);
            scene.shots.take("the next one");
            finger.click(Canvas.RIGHT - 9, Canvas.END - 19);
            scene.until("it's there", () -> milo.texts().contains("we found a mansion"));
            assertTrue(last(milo, Letter.Kind.TEXT).more().contains("spotlight"), last(milo, Letter.Kind.TEXT).more());
            assertEquals(Effect.SPOTLIGHT, talk.lines.getLast().effect);
            finger.pause(200);
            assertTrue(talk.lines.getLast().played);
            finger.pause(3600);

            for (Effect effect : Effect.values()) {
                int had = talk.lines.size();
                milo.far.text(scene.account.id(), effect == Effect.INK ? "the vault code is 4 7 1 2" : "guess what i just found", null, null, "{\"effect\":\"" + effect.id() + "\"}");
                scene.until("one more", () -> talk.lines.size() == had + 1);
                finger.pause(effect == Effect.SLAM ? 90 : effect.screen() ? effect == Effect.CONFETTI ? 1800 : 1500 : 800);
                assertEquals(effect, talk.lines.getLast().effect);
                scene.shots.take(effect.id());
                if (effect == Effect.INK) {
                    assertEquals("Sent with Invisible Ink", Chats.words(talk.lines.getLast()));
                    talk.lines.getLast().clear = net.minecraft.util.Util.getMeasuringTimeMs() - 150;
                    scene.shots.take("ink on its way");
                    finger.pause(400);
                    scene.shots.take("wiped away");
                } else finger.pause(Math.max(0, effect.length - 1400));
            }
            // Some words do it on their own, and nobody has to see it if they don't want to.
            scene.phone.look().effects = false;
            milo.far.text(scene.account.id(), "Happy birthday!", null);
            scene.until("the words", () -> talk.lines.getLast().text.startsWith("Happy"));
            assertEquals(Effect.BALLOONS, talk.lines.getLast().effect);
            finger.pause(600);
            scene.shots.take("no effects");
        }
    }

    /** Changing one, taking one back, and the same from the other side, also when it comes in first. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void changes() throws Exception {
        try (MessagesTest.Scene scene = new MessagesTest.Scene("changes"); Side milo = scene.friend("Milo")) {
            Chats.Talk talk = begin(scene, milo);
            Finger finger = scene.finger;
            Chats.Line mine = talk.lines.getLast();
            finger.pause(400);
            double[] at = where(scene, mine);
            finger.press(at[0], at[1]);
            finger.pause(800);
            finger.release(at[0], at[1]);
            scene.shots.take("held");
            // Reply, Undo Send and then Edit, right below it.
            finger.click(Canvas.RIGHT - 20, at[1] + at[2] / 2 + 2.5 + 1.5 + 10.5 * 2.5);
            finger.type(" ok");
            finger.pause(300);
            scene.shots.take("changing");
            finger.key(GLFW.GLFW_KEY_ENTER);
            assertEquals("nice, it looks great from up here ok", mine.text);
            assertEquals(List.of("nice, it looks great from up here"), mine.before);
            scene.until("they know", () -> last(milo, Letter.Kind.EDIT) != null);
            assertEquals(mine.id, last(milo, Letter.Kind.EDIT).about());
            mine.past = true;
            scene.chats.touch(talk);
            finger.pause(400);
            scene.shots.take("edited");

            Letter wrong = milo.far.text(scene.account.id(), "meet me at teh tower", null);
            scene.until("theirs", () -> talk.lines.size() == 3);
            Chats.Line theirs = talk.lines.getLast();
            milo.far.change(scene.account.id(), Letter.Kind.EDIT, wrong.id(), "meet me at the tower", null);
            scene.until("it's changed", () -> theirs.before != null);
            assertEquals("meet me at the tower", theirs.text);
            // Nobody can change what somebody else has said.
            milo.far.change(scene.account.id(), Letter.Kind.UNSENT, mine.id, "", null);
            milo.far.change(scene.account.id(), Letter.Kind.UNSENT, wrong.id(), "", null);
            scene.until("it's gone", () -> theirs.unsent);
            assertFalse(mine.unsent);
            assertEquals("Milo unsent a message", theirs.text);

            assertTrue(scene.chats.takesBack(talk, mine));
            scene.chats.takeBack(talk, mine);
            scene.until("they know", () -> last(milo, Letter.Kind.UNSENT) != null);
            finger.pause(300);
            scene.shots.take("unsent");
            assertFalse(scene.chats.edits(talk, mine));

            // What's about a message that isn't here yet waits for it.
            String id = Letter.newId();
            long now = System.currentTimeMillis();
            var me = scene.account.id();
            scene.chats.change(talk, new Letter(Letter.newId(), now, milo.id(), me, Letter.Kind.EDIT, "after", null, id, List.of(), null, null, null), "Milo");
            scene.chats.got(talk, new Letter(id, now - 500, milo.id(), me, Letter.Kind.TEXT, "before", null, null, List.of(), null, null, null), "Milo");
            assertEquals("after", talk.lines.getLast().text);
        }
    }

    private static Object view(MessagesTest.Scene scene) throws Exception {
        var talk = MessagesPage.class.getDeclaredField("talk");
        talk.setAccessible(true);
        return talk.get(scene.page());
    }

    /** The middle of a bubble, and how high it is. */
    private static double[] where(MessagesTest.Scene scene, Chats.Line line) throws Exception {
        TalkView view = (TalkView) view(scene);
        var bubbles = TalkView.class.getDeclaredField("bubbles");
        bubbles.setAccessible(true);
        Bubbles.Piece piece = ((Bubbles) bubbles.get(view)).piece(line);
        var top = TalkView.class.getDeclaredMethod("top");
        top.setAccessible(true);
        return new double[]{piece.x + piece.wide / 2, (float) top.invoke(view) + piece.y + piece.high / 2, piece.high, piece.wide};
    }

    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void polls() throws Exception {
        try (MessagesTest.Scene scene = new MessagesTest.Scene("polls"); Side milo = scene.friend("Milo")) {
            Chats.Talk talk = begin(scene, milo);
            Finger finger = scene.finger;
            finger.click(Canvas.X + 8, ROW);
            finger.pause(300);
            scene.shots.take("more");
            finger.click(Canvas.X + 20, Canvas.END - 1.5 - 11 - 2 - 1.5 - 10.5 * 1.5);
            finger.pause(500);
            finger.type("where do we build");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.type("by the lake");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.type("on the big mountain behind the village");
            scene.shots.take("new poll");
            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 6);
            finger.pause(500);
            Chats.Line line = talk.lines.getLast();
            assertNotNull(line.poll);
            scene.until("it's there", () -> milo.texts().stream().anyMatch(one -> one.startsWith("Poll: where do we build 1. by the lake 2.")));
            assertNotNull(Extra.read(last(milo, Letter.Kind.TEXT).more()).poll());
            scene.shots.take("nobody yet");
            scene.chats.vote(talk, line, line.poll.choices.get(1));
            scene.until("they know", () -> last(milo, Letter.Kind.VOTE) != null);
            assertEquals("1", last(milo, Letter.Kind.VOTE).text());
            milo.far.change(scene.account.id(), Letter.Kind.VOTE, line.id, "0,1", null);
            scene.until("two of them", () -> line.poll.voters() == 2);
            milo.far.change(scene.account.id(), Letter.Kind.VOTE, line.id, "abcdef01", "{\"id\":\"abcdef01\",\"text\":\"in the sky\"}");
            scene.until("one more", () -> line.poll.choices.size() == 3);
            assertEquals(List.of("Milo"), line.poll.who(line.poll.choices.getLast()));
            finger.pause(300);
            scene.shots.take("votes");
            milo.far.text(scene.account.id(), "Poll: x", null, null, new Gson(new Poll("Which armor", List.of("Netherite", "Diamond", "None at all"))).text());
            scene.until("theirs", () -> talk.lines.getLast().poll != line.poll);
            finger.pause(300);
            scene.shots.take("from them");
        }
    }

    /** What the other phone would send for it. */
    private record Gson(Poll poll) {
        String text() {
            com.google.gson.JsonObject json = new com.google.gson.JsonObject();
            json.add("poll", poll.json());
            return json.toString();
        }
    }

    /** A made-up sticker: a round slime with nothing around it. */
    static NativeImage slime(int color) {
        NativeImage image = new NativeImage(200, 180, true);
        for (int y = 0; y < 180; y++) for (int x = 0; x < 200; x++) {
            double across = (x - 100) / 90.0, down = (y - 95) / 80.0;
            if (Math.pow(Math.abs(across), 4) + Math.pow(Math.abs(down), 4) > 1) continue;
            boolean edge = Math.pow(Math.abs(across), 4) + Math.pow(Math.abs(down), 4) > 0.72, eye = y > 60 && y < 95 && (x > 50 && x < 78 || x > 122 && x < 150), mouth = y > 115 && y < 128 && x > 80 && x < 124;
            image.setColorArgb(x, y, edge ? 0xFFFFFFFF : eye || mouth ? 0xFF22331F : color);
        }
        return image;
    }

    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void stickers() throws Exception {
        try (MessagesTest.Scene scene = new MessagesTest.Scene("stuck"); Side milo = scene.friend("Milo")) {
            Chats.Talk talk = begin(scene, milo);
            Finger finger = scene.finger;
            Phone phone = scene.phone;
            finger.click(Canvas.X + 8, ROW);
            finger.click(Canvas.X + 20, Canvas.END - 1.5 - 11 - 2 - 1.5 - 10.5 * 4.5);
            finger.pause(500);
            scene.shots.take("none yet");
            phone.stickers.add(slime(0xFF7BD36B), null);
            phone.stickers.add(slime(0xFF6BA8F0), null);
            phone.stickers.add(slime(0xFFF0A13C), null);
            Path[] all = phone.stickers.all().toArray(Path[]::new);
            assertEquals(3, all.length);
            finger.until("they're there", 10, () -> Files.exists(all[0]) && phone.stickers.shown(all[0]) != null);
            finger.pause(300);
            scene.shots.take("all of them");
            // The first one goes into the message.
            finger.click(Canvas.X + 11, Canvas.BOTTOM - 92 + 14 + 8);
            finger.pause(400);
            finger.type("look");
            scene.shots.take("in the message");
            finger.key(GLFW.GLFW_KEY_ENTER);
            scene.until("it's there", () -> milo.texts().contains("look") && last(milo, Letter.Kind.PARCEL) != null);
            assertTrue(last(milo, Letter.Kind.PARCEL).more().contains("sticker"));
            Chats.Line sent = talk.lines.get(2);
            assertTrue(sent.shot.sticker && sent.shot.file.endsWith(".png"));
            finger.pause(300);
            scene.shots.take("sent");

            // Another one is held and put on a bubble.
            finger.click(Canvas.X + 8, ROW);
            finger.click(Canvas.X + 20, Canvas.END - 1.5 - 11 - 2 - 1.5 - 10.5 * 4.5);
            finger.pause(500);
            double fromX = Canvas.X + 11 + (Canvas.WIDTH - 5) / 4.0, fromY = Canvas.BOTTOM - 92 + 14 + 8;
            finger.press(fromX, fromY);
            finger.pause(600);
            scene.shots.take("comes off");
            double[] at = where(scene, talk.lines.get(1));
            double toX = at[0] + at[3] / 2 - 7, toY = at[1] + at[2] / 2 - 2;
            finger.move(fromX, fromY, toX, toY, 8);
            scene.shots.take("on its way");
            finger.release(toX, toY);
            scene.until("on the bubble", () -> talk.lines.getLast().on != null && talk.lines.getLast().shot.file != null);
            assertEquals(talk.lines.get(1).id, talk.lines.getLast().about);
            scene.until("they have both", () -> milo.letters.stream().filter(one -> one.kind() == Letter.Kind.PARCEL).count() == 2);
            Extra extra = Extra.read(last(milo, Letter.Kind.PARCEL).more());
            assertTrue(extra.sticker() && extra.on() != null && extra.on().x() > 5);

            // And one from there, onto the other bubble.
            Path file = scene.shots.folder.resolve("theirs.png");
            try (NativeImage image = slime(0xFFE56BD0)) {
                image.writeTo(file);
            }
            milo.far.parcel(scene.account.id(), file, Letter.Parcel.Sort.PHOTO, 200, 180, 0, new byte[0], talk.lines.getFirst().id, "{\"sticker\":[12,-3,15,8]}");
            scene.until("theirs", () -> talk.lines.getLast().from.equals("Milo") && talk.lines.getLast().shot != null && talk.lines.getLast().shot.file != null);
            finger.pause(600);
            scene.shots.take("stuck");
            assertTrue(talk.lines.getLast().shot.sticker && talk.lines.getLast().shot.file.endsWith(".png"));
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void later() throws Exception {
        try (MessagesTest.Scene scene = new MessagesTest.Scene("later"); Side milo = scene.friend("Milo")) {
            Chats.Talk talk = begin(scene, milo);
            Finger finger = scene.finger;
            finger.click(Canvas.X + 8, ROW);
            finger.click(Canvas.X + 20, Canvas.END - 1.5 - 11 - 2 - 1.5 - 10.5 * 2.5);
            finger.pause(600);
            scene.shots.take("when");
            finger.click(Canvas.RIGHT - 8.5, Canvas.BOTTOM - 64 + 7.5);
            finger.pause(400);
            finger.type("dont forget the raid tonight");
            scene.shots.take("written");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(400);
            assertEquals(1, talk.later.size());
            assertEquals(2, talk.lines.size(), "nothing's sent yet");
            assertTrue(talk.later.getFirst().due > System.currentTimeMillis());
            scene.shots.take("waits");
            double[] at = where(scene, talk.later.getFirst().line);
            finger.click(at[0], at[1]);
            finger.pause(300);
            scene.shots.take("pressed");
            // Edit Time, and back out of it with the cross.
            finger.click(Canvas.RIGHT - 20, at[1] - 5 - 1.5 - 10.5 * 1.5);
            finger.pause(500);
            scene.shots.take("another time");
            var sheet = TalkView.class.getDeclaredField("later");
            sheet.setAccessible(true);
            assertTrue(((LaterSheet) sheet.get(view(scene))).isOpen());
            finger.click(Canvas.X + 8.5, Canvas.BOTTOM - 64 + 7.5);
            finger.pause(300);
            talk.later.getFirst().due = System.currentTimeMillis() - 1;
            scene.until("it's sent", () -> milo.texts().contains("dont forget the raid tonight"));
            assertTrue(talk.later.isEmpty());
            finger.pause(300);
            scene.shots.take("sent");
        }
    }

    /** A game of chess from the + menu and back: a turn each, one that isn't finished, and the end of it. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void games() throws Exception {
        try (MessagesTest.Scene scene = new MessagesTest.Scene("games"); Side milo = scene.friend("Milo")) {
            Chats.Talk talk = begin(scene, milo);
            Finger finger = scene.finger;
            finger.click(Canvas.X + 8, ROW);
            finger.pause(300);
            finger.click(Canvas.X + 20, Canvas.END - 1.5 - 11 - 2 - 1.5 - 10.5 * 0.5);
            finger.pause(400);
            scene.shots.take("which one");
            finger.click(Canvas.X + 20, Canvas.END - 1.5 - 11 - 2 - 1.5 - 10.5 * 1.5);
            finger.pause(600);
            MatchView view = (MatchView) GamesTest.value(scene.page(), "match");
            assertEquals(Match.Kind.CHESS, GamesTest.value(view, "kind"));
            move(finger, view, 4, 1, 4, 3);
            scene.shots.take("first move");
            Board board = (Board) GamesTest.value(view, "board");
            finger.click(Canvas.MIDDLE + 7, GamesTest.number(board, "y") + 8 * GamesTest.number(board, "cell") + 13.5);
            scene.until("it's there", () -> last(milo, Letter.Kind.TEXT) != null && Extra.read(last(milo, Letter.Kind.TEXT).more()).match() != null);
            Match first = Extra.read(last(milo, Letter.Kind.TEXT).more()).match();
            assertEquals(1, first.turn);
            scene.until("back in the conversation", () -> {
                try {
                    return GamesTest.value(scene.page(), "match") == null;
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
            finger.pause(600);
            scene.shots.take("waiting");

            Chess theirs = (Chess) Game.read(first).next();
            theirs.play(new Chess.Move(52, 36, 0));
            answer(scene, milo, first.next(theirs.write(), 0));
            scene.until("their turn", () -> talk.lines.getLast().match != null && talk.lines.getLast().match.turn == 2);
            finger.pause(600);
            scene.shots.take("your turn");
            Chats.Line line = talk.lines.getLast();
            // What's begun stays on this phone.
            line.match.begun = "secret";
            assertFalse(Extra.text(line).contains("secret"));
            line.match.begun = null;

            answer(scene, milo, new Match(Match.Kind.CHESS, "b".repeat(32), 2, "nonsense", 0));
            scene.until("only its words", () -> talk.lines.size() == 5);
            assertEquals(null, talk.lines.getLast().match);
            Chess mate = GameRulesTest.play("f2f3 e7e5 g2g4 d8h4");
            answer(scene, milo, new Match(Match.Kind.CHESS, "c".repeat(32), mate.turn, mate.write(), mate.over));
            scene.until("lost", () -> talk.lines.getLast().match != null && talk.lines.getLast().match.over == 1);
            finger.pause(600);
            scene.shots.take("another one is over");
        }
    }

    private static void answer(MessagesTest.Scene scene, Side milo, Match match) {
        com.google.gson.JsonObject json = new com.google.gson.JsonObject();
        json.add("match", match.json());
        milo.far.text(scene.account.id(), Canvas.say("game.turn", match.kind.title(), match.turn), null, null, json.toString());
    }

    private static void move(Finger finger, MatchView view, int fromFile, int fromRank, int file, int rank) throws Exception {
        Board board = (Board) GamesTest.value(view, "board");
        float x = GamesTest.number(board, "x"), y = GamesTest.number(board, "y"), cell = GamesTest.number(board, "cell");
        finger.press(x + (fromFile + 0.5F) * cell, y + (7.5F - fromRank) * cell);
        finger.move(x + (fromFile + 0.5F) * cell, y + (7.5F - fromRank) * cell, x + (file + 0.5F) * cell, y + (7.5F - rank) * cell, 6);
        finger.release(x + (file + 0.5F) * cell, y + (7.5F - rank) * cell);
        finger.pause(400);
    }

    /** On the same server it goes as an ordinary private message, and everything else beside it. */
    @Test
    void here() throws Exception {
        try (Pair pair = new Pair("here"); TestRelay relay = new TestRelay()) {
            for (Pair.One one : List.of(pair.me, pair.kai)) {
                Kept.write(one.phone.settings.folder().resolve("messages/ways.json"), Far.Ways.of(List.of(relay.address()), List.of(relay.place())));
                one.phone.chats.connect(new TestAccount(one.name));
            }
            Chats.Line line = new Chats.Line(true, "", "the gate is open", System.currentTimeMillis());
            line.way = Chats.Way.PHONE;
            line.effect = Effect.SLAM;
            pair.me.phone.chats.add(pair.me.talk(), line);
            call(pair.me.phone.chats, "beside", "Kai", line);
            pair.pause(300);
            pair.kai.phone.chats.said(new Chats.Said(false, pair.me.name, "the gate is open"));
            Chats.Line there = pair.kai.last();
            assertEquals(Effect.SLAM, there.effect);
            var letter = Chats.class.getDeclaredMethod("letter", Letter.Kind.class, String.class, String.class, String.class);
            letter.setAccessible(true);
            pair.me.phone.chats.groups.aside("Kai", (Letter) letter.invoke(null, Letter.Kind.EDIT, Chats.ref(line), "the gate is closed", null));
            pair.until("changed", () -> there.before != null);
            assertEquals("the gate is closed", there.text);
            // It's still the same one for both, although it says something else.
            pair.me.phone.chats.groups.aside("Kai", (Letter) letter.invoke(null, Letter.Kind.UNSENT, Chats.ref(line), "", null));
            pair.until("gone", () -> there.unsent);
        }
    }

    static void call(Object on, String name, Object first, Object second) throws Exception {
        for (var method : on.getClass().getDeclaredMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (!method.getName().equals(name) || types.length != 2 || !types[0].isInstance(first) || !types[1].isInstance(second)) continue;
            method.setAccessible(true);
            method.invoke(on, first, second);
            return;
        }
        throw new AssertionError("no " + name);
    }
}
