package com.studiobing.ophone;

import com.studiobing.ophone.MessagesTest.Scene;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiTest {
    /** The smiley in an empty message, next to the button for voice messages. */
    private static final double FACE = Canvas.RIGHT - 17;

    /** Every one becomes one letter and back, also in the middle of words. */
    @Test
    void every() {
        assertTrue(Emoji.all().size() > 3400);
        for (Emoji.One one : Emoji.all()) {
            String shown = Emoji.show("a" + one.text() + "b" + one.text());
            assertEquals("a" + one.letter() + "b" + one.letter(), shown, one.name());
            assertEquals("a" + one.text() + "b" + one.text(), Emoji.real(shown));
            assertEquals(2, Emoji.alone(one.text() + " " + one.text()));
        }
    }

    @Test
    void words() {
        String plain = "just words, 12 # * © “quoted” – and more…";
        assertSame(plain, Emoji.show(plain));
        assertEquals("price \u2122 \u2764", Emoji.show("price \u2122 \u2764"), "signs stay signs");
        assertTrue(Emoji.is(Emoji.show("\u2764\uFE0F").charAt(0)));
        assertEquals("\u2B50\uFE0E", Emoji.show("\u2B50\uFE0E"), "somebody wants the sign");
        // Two people with different skins have no picture of their own, so they're the ones without.
        assertEquals(1, Emoji.alone("\uD83D\uDC69\uD83C\uDFFB\u200D\u2764\uFE0F\u200D\uD83D\uDC68\uD83C\uDFFF"));
        assertEquals(0, Emoji.alone("ok \uD83D\uDC4D"));
        assertEquals(0, Emoji.alone(""));
        String many = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67".repeat(5);
        for (int most = 0; most <= many.length(); most++) assertEquals(0, Emoji.cut(many, most).length() % 8, "never through one");
        assertEquals("grinning face", Emoji.of("\uD83D\uDE00").name());
        assertTrue(Emoji.find("heart red").getFirst().text().startsWith("\u2764"));
        assertTrue(Emoji.find("pizza").stream().anyMatch(one -> one.name().equals("pizza")));
        assertTrue(Emoji.find("zzzz").isEmpty());
        Emoji.One wave = Emoji.of("\uD83D\uDC4B");
        assertEquals(5, Emoji.skins(wave).length);
        assertNull(Emoji.skins(Emoji.of("\uD83D\uDE00")));
    }

    /** The caret goes over one at once, and the limit counts what it's really made of. */
    @Test
    void field() {
        Field field = new Field(20);
        field.emoji = true;
        // How the system hands over a family, one piece after the other.
        for (String piece : new String[]{"\uD83D\uDC68", "\u200D", "\uD83D\uDC69", "\u200D", "\uD83D\uDC67"}) field.type(piece);
        assertEquals(1, field.text.length());
        assertEquals("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", field.real());
        field.type("ab");
        field.put(1);
        field.erase();
        assertEquals("ab", field.real());
        field.type("\uD83D\uDE00".repeat(30));
        assertTrue(field.real().length() <= 20 && field.real().endsWith("ab"));
        assertEquals(11, field.text.length());
    }

    @Test
    void menu() throws Exception {
        try (Scene scene = new Scene("emoji")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            phone.look().invited = true;
            // Somewhere else, as there's no server here for private messages.
            com.studiobing.ophone.far.Side side = scene.friend("Zola");
            scene.on();
            scene.until("messages get there", () -> chats.line("Zola") == Calls.Way.FAR);
            Chats.Talk zola = chats.talk("Zola");
            long now = System.currentTimeMillis();
            for (String text : new String[]{"look what I found \uD83D\uDC8E\uD83D\uDC8E", "\uD83D\uDE31", "no way \uD83D\uDE02 where was that?", "\uD83D\uDDFA\uFE0F\u27A1\uFE0F\u26CF\uFE0F"}) {
                Chats.Line line = new Chats.Line(text.length() < 8 && text.length() > 3 || text.startsWith("no"), "Zola", text, now - 60_000);
                line.way = Chats.Way.FAR;
                line.sure = true;
                zola.lines.add(line);
            }
            phone.talk("Zola");
            finger.pause(700);
            scene.shots.take("conversation");
            finger.click(FACE, Canvas.END - 7);
            finger.pause(900);
            scene.shots.take("opens");
            scene.shots.large("emoji");
            // The one at the top left is the newest or the first usual one.
            double left = Canvas.X + 6, top = Canvas.BOTTOM - EmojiPanel.HIGH + 18.6;
            finger.type("so good ");
            finger.click(left, top);
            finger.click(left + 8.7, top + 8);
            finger.pause(200);
            Field field = scene.page().typing() ? field(scene) : null;
            assertNotNull(field, "still writing");
            assertEquals("so good ".length() + 2, field.text.length());
            assertEquals(2, phone.look().emoji.size());
            scene.shots.take("two chosen");

            // On to the side, by the finger, the wheel and the bar.
            finger.drag(Canvas.RIGHT - 8, top + 10, Canvas.X + 8, top + 10, 0);
            finger.pause(900);
            scene.shots.take("smileys");
            finger.click(Canvas.X + 10.8 + 3.5 * (Canvas.WIDTH - 13.2) / 10, Canvas.BOTTOM - 8.6);
            finger.pause(900);
            scene.shots.take("animals or food");
            finger.click(Canvas.X + 10.8 + 8.5 * (Canvas.WIDTH - 13.2) / 10, Canvas.BOTTOM - 8.6);
            finger.pause(900);
            scene.shots.take("flags");

            // Looking for one.
            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - EmojiPanel.HIGH + 6);
            finger.type("wave");
            finger.pause(600);
            scene.shots.take("search");
            assertEquals("so good ".length() + 2, field.text.length(), "not in the message");
            // Held for its skins.
            top += 8;
            finger.press(left, top);
            finger.pause(700);
            scene.shots.take("skins");
            finger.release(left, top);
            finger.pause(200);
            finger.click(Canvas.X + 2 + 9 * 3.5, top - 11);
            finger.pause(300);
            assertEquals("so good ".length() + 3, field.text.length());
            assertEquals("waving hand", Emoji.all().stream().filter(one -> Emoji.skins(one) != null && List.of(Emoji.skins(one)).contains(Emoji.of(field.text.charAt(field.text.length() - 1)))).findFirst().orElseThrow().name());
            assertEquals(1, phone.look().skins.size());
            scene.shots.take("with a skin");
            finger.rightClick();
            finger.pause(200);
            String said = field.real();
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(300);
            assertEquals(said, zola.lines.getLast().text);
            scene.until("the same comes out there", () -> side.letters.stream().anyMatch(one -> said.equals(one.text())));
            assertFalse(said.chars().anyMatch(one -> one >= 0xE000 && one <= 0xF8FF), "the others get the real ones");
            finger.click(left, top);
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(400);
            scene.shots.take("sent");
            finger.rightClick();
            finger.pause(500);
            scene.shots.take("closed");
            phone.look().dark = !phone.look().dark;
            finger.click(FACE, Canvas.END - 7);
            finger.pause(900);
            scene.shots.take("light");
            scene.shots.large("emoji-light");
            finger.rightClick();
            finger.rightClick();
            finger.pause(500);
            scene.shots.take("list");
        }
    }

    private static Field field(Scene scene) throws Exception {
        var field = MessagesPage.class.getDeclaredField("talk");
        field.setAccessible(true);
        return ((TalkView) field.get(scene.page())).draft.field;
    }
}
