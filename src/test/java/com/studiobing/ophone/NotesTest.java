package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Writing notes, and the calculator, both by hand. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class NotesTest {
    private Phone phone;
    private Finger finger;

    private static String text(Notes.Note note) {
        StringBuilder all = new StringBuilder();
        for (Notes.Line line : note.lines) all.append(all.isEmpty() ? "" : "|").append(line.kind).append(' ').append(line.text);
        return all.toString();
    }

    private void open(Path folder) throws Exception {
        Settings settings = new Settings(folder.resolve("ophone.json"));
        phone = new Phone(settings, new Web(folder, settings, List.of()), new Photos(folder.resolve("photos")), Voice.NONE);
        finger = new Finger(phone, "notes");
    }

    @Test
    void notes() throws Exception {
        Studio.open();
        new Stage(null, false);
        Path folder = Files.createTempDirectory("ophone-notes");
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        open(folder);
        finger.icon(App.NOTES);
        assertEquals(App.NOTES, finger.app());
        finger.pause(300);
        finger.draw("empty");
        float write = Canvas.RIGHT - 9, bar = Canvas.END - 8;

        // A title, a list to check off, and back to text.
        finger.click(write, bar);
        assertTrue(phone.page().typing());
        finger.type("Nether trip");
        finger.key(GLFW.GLFW_KEY_ENTER);
        finger.type("[] gold boots");
        finger.key(GLFW.GLFW_KEY_ENTER);
        finger.type("fire resistance");
        finger.key(GLFW.GLFW_KEY_ENTER);
        finger.key(GLFW.GLFW_KEY_ENTER);
        finger.type("- meet at 8");
        assertEquals(Phone.Where.CLOSE, finger.where(), "the letter of the phone's key is only a letter");
        Notes.Note note = phone.notes.shown().getFirst();
        assertEquals("TITLE Nether trip|OPEN gold boots|OPEN fire resistance|BULLET meet at 8", text(note));
        finger.key(GLFW.GLFW_KEY_BACKSPACE);
        finger.type("9");
        assertEquals("BULLET meet at 9", text(note).substring(text(note).lastIndexOf('|') + 1));
        finger.screen.keyPressed(new net.minecraft.client.input.KeyInput(GLFW.GLFW_KEY_Z, 0, net.minecraft.util.Util.getOperatingSystem() == net.minecraft.util.Util.OperatingSystem.OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL));
        assertTrue(text(note).endsWith("BULLET meet at "), "one step back: " + text(note));
        finger.type("9");
        finger.draw("note");
        // Its first circle: below the date and the title.
        boolean checked = false;
        for (float y = Canvas.TOP + 20; y < 60 && !checked; y += 2) {
            finger.click(Canvas.X + 6.5F, y);
            checked = note.lines.get(1).kind == Notes.Kind.DONE;
        }
        assertTrue(checked, "the circle can be clicked");
        finger.click(Canvas.X + 8, bar);
        finger.pause(200);
        finger.draw("format");
        finger.rightClick();
        finger.click(Canvas.X + 8, Canvas.TOP + 5);
        assertFalse(phone.page().typing());

        // One with nothing in it was never there.
        finger.click(write, bar);
        finger.rightClick();
        assertEquals(1, phone.notes.shown().size());
        for (String one : new String[]{"Base ideas", "Trades"}) {
            finger.click(write, bar);
            finger.type(one);
            finger.rightClick();
        }
        assertEquals(List.of("Trades", "Base ideas", "Nether trip"), phone.notes.shown().stream().map(Notes.Note::title).toList());
        phone.notes.shown().get(1).changed -= 24 * 3600_000L;
        phone.notes.shown().get(2).changed -= 5 * 24 * 3600_000L;
        finger.pause(300);
        finger.draw("list");

        // Pushed to the side: away on the left, pinned on the right.
        float first = Canvas.LARGE + 5 + 3 + 7.5F + 7;
        finger.drag(60, first, 40, first, 0);
        finger.draw("swiped");
        finger.click(Canvas.RIGHT - 10, first);
        assertEquals(2, phone.notes.shown().size());
        assertEquals("Trades", phone.notes.deleted().getFirst().title());
        finger.drag(20, first, 45, first, 0);
        finger.click(Canvas.X + 10, first);
        assertTrue(phone.notes.shown().getFirst().pinned);
        phone.notes.recover(phone.notes.deleted().getFirst());

        // Looking for something.
        finger.click(30, bar);
        finger.type("gold");
        finger.draw("search");
        finger.click(30, Canvas.LARGE + 5 + 7);
        finger.line();
        assertNull(finger.app());

        // Everything's still there after a restart.
        String all = phone.notes.shown().stream().map(NotesTest::text).toList().toString();
        phone.notes.save();
        phone.web.close();
        open(folder);
        assertEquals(all, phone.notes.shown().stream().map(NotesTest::text).toList().toString());
        LocalDate today = LocalDate.of(2026, 12, 28);
        for (Object[] one : new Object[][]{{0, "Today"}, {1, "Yesterday"}, {2, "Previous 7 Days"}, {20, "Previous 30 Days"}, {60, "October"}, {400, "2025"}}) {
            assertEquals(one[1], NotesPage.group(today.minusDays((int) one[0]).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), today));
        }

        // The calculator, by its keys and by the keyboard.
        finger.icon(App.CALCULATOR);
        assertEquals(App.CALCULATOR, finger.app());
        finger.pause(300);
        finger.draw("calculator");
        float left = Canvas.MIDDLE - 1.5F * 17.1F, up = Canvas.BOTTOM - 17 - 4 * 16;
        for (int[] key : new int[][]{{2, 1}, {1, 4}, {3, 2}, {0, 1}, {3, 4}}) finger.click(left + key[0] * 17.1F, up + key[1] * 16);
        var sums = CalculatorPage.class.getDeclaredField("sums");
        sums.setAccessible(true);
        assertEquals("90−7 83", ((Sums) sums.get(phone.page())).of() + " " + ((Sums) sums.get(phone.page())).shown());
        for (char one : "1234567*89".toCharArray()) finger.screen.charTyped(new net.minecraft.client.input.CharInput(one, 0));
        finger.draw("calculator-typing");
        finger.key(GLFW.GLFW_KEY_ENTER);
        assertEquals("109,876,463", ((Sums) sums.get(phone.page())).shown());
        finger.draw("calculator-result");
        finger.click(Canvas.X + 7, Canvas.TOP + 5);
        finger.pause(500);
        finger.draw("calculator-history");
        finger.drag(Canvas.MIDDLE, 66, Canvas.MIDDLE, 110, 0);
        finger.pause(500);
        finger.click(Canvas.X + 7, Canvas.TOP + 5);
        finger.pause(500);
        finger.click(Canvas.MIDDLE, 62 + 13 + 1 + 8 + 15.5F + 7);
        finger.pause(400);
        assertEquals("83", ((Sums) sums.get(phone.page())).shown(), "an earlier one");
        Stage.leave();
        phone.web.close();
    }
}
