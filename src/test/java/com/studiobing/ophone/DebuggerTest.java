package com.studiobing.ophone;

import com.google.gson.JsonObject;
import com.studiobing.ophone.MessagesTest.Scene;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.far.Side;
import com.studiobing.ophone.far.TestAccount;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reports from a phone, and on the phone of whoever gets them, both over a relay that's made up. */
class DebuggerTest {
    /** Written with the mouse and the keys, and sent to somebody else. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void sends() throws Exception {
        try (Scene scene = new Scene("debugger"); Side boss = new Side(new TestAccount("Boss"), scene.relay)) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            scene.on();
            phone.reports.boss = boss.id();
            phone.open(App.DEBUGGER);
            finger.pause(600);
            scene.shots.take("empty");
            finger.click(Canvas.MIDDLE, Canvas.END - 9);
            finger.pause(600);
            assertTrue(finger.phone.page().typing());
            scene.shots.take("form");
            finger.type("Map turns black");
            finger.key(GLFW.GLFW_KEY_ENTER);
            String words = "When I zoom out in the Nether, the whole map gets black until I close the app. It also happens on servers.";
            finger.type(words);
            finger.pause(100);
            // Which app it is.
            float row = Tray.LIST + 7 + 4.6F + 7.4F + 5 * 4.6F + 5 + 5;
            finger.click(Canvas.MIDDLE, row);
            finger.pause(200);
            scene.shots.take("apps");
            choose(finger, phone, App.MAPS);
            finger.pause(200);
            scene.shots.take("filled in");
            scene.shots.large("debugger-form");
            finger.click(Canvas.RIGHT - 9, Tray.LINE);
            finger.pause(400);
            scene.until("it's there", () -> boss.letters.size() == 1);
            Letter letter = boss.letters.getFirst();
            assertEquals(Letter.Kind.REPORT, letter.kind());
            JsonObject json = com.google.gson.JsonParser.parseString(letter.text()).getAsJsonObject();
            assertEquals("Map turns black", json.get("title").getAsString());
            assertEquals(words, json.get("words").getAsString());
            assertEquals("maps", json.get("app").getAsString());
            String facts = json.get("facts").getAsString();
            assertTrue(facts.startsWith("oPhone "), facts);
            assertFalse(facts.contains(System.getProperty("user.home")), "nothing about whose computer it is");
            Reports.Report mine = phone.reports.mine().getFirst();
            assertTrue(mine.state == Far.State.SENT || mine.state == Far.State.ARRIVED, String.valueOf(mine.state));
            assertEquals(0, phone.reports.unread());
            assertFalse(phone.reports.decides());
            boss.far.arrived(scene.account.id(), List.of(letter.id()));
            scene.until("it says so", () -> mine.state == Far.State.ARRIVED);
            finger.pause(2000);
            scene.shots.take("sent");
            scene.shots.large("debugger-list");
            finger.click(Canvas.MIDDLE, Canvas.LARGE + 9);
            finger.pause(500);
            scene.shots.take("one of them");
            // Nothing's in the way of the conversation with the same player, and none has started.
            assertTrue(phone.chats.all().stream().noneMatch(talk -> boss.id().equals(talk.uuid)));
        }
    }

    /** The list is by name, below the line for all of the phone. */
    private static void choose(Finger finger, Phone phone, App app) throws Exception {
        List<App> all = java.util.Arrays.stream(App.values()).filter(phone::has).sorted(java.util.Comparator.comparing(App::title, String.CASE_INSENSITIVE_ORDER)).toList();
        phone.page().slide(-9999);
        float at = Tray.LIST + (all.indexOf(app) + 1.5F) * Rows.ROW, by = Math.max(0, at - 90);
        phone.page().slide(by);
        finger.pause(60);
        finger.click(Canvas.MIDDLE, at - by);
    }

    /** With a photo, from somebody who isn't a contact, on the phone that gets them. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void gets() throws Exception {
        try (Scene scene = new Scene("debugger-boss"); Side ava = new Side(new TestAccount("Ava"), scene.relay)) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            scene.on();
            phone.reports.boss = scene.account.id();
            assertTrue(phone.reports.decides());
            JsonObject json = new JsonObject();
            json.addProperty("title", "Camera \u00a7khangs");
            json.addProperty("words", "Every time I film something longer than a minute, the phone stops for a few seconds.");
            json.addProperty("app", "camera");
            json.addProperty("facts", "oPhone 0.22.0\nMinecraft 1.21.11\nWindows 11");
            Path photo = MessagesTest.photo(scene.shots.folder, "hangs.jpg", 1200, 900);
            byte[] look = Files.readAllBytes(MessagesTest.photo(scene.shots.folder, "look.jpg", 120, 90));
            Letter sent = ava.far.report(scene.account.id(), json.toString());
            ava.far.report(scene.account.id(), sent.id(), photo, Letter.Parcel.Sort.PHOTO, 1200, 900, 0, look);
            scene.until("it's here with its photo", () -> phone.reports.others().size() == 1 && phone.reports.others().getFirst().shots.size() == 1);
            Reports.Report one = phone.reports.others().getFirst();
            assertEquals("Camera hangs", one.title, "without colors");
            assertEquals("Ava", one.name);
            assertEquals(App.CAMERA, one.app());
            assertEquals("oPhone 0.22.0\nMinecraft 1.21.11\nWindows 11", one.facts);
            assertTrue(one.shots.getFirst().hidden, "nobody has asked for it yet");
            assertNull(one.shots.getFirst().file);
            assertEquals(1, phone.unread(App.DEBUGGER));
            assertEquals(1, phone.notices.count(App.DEBUGGER));
            scene.until("the other phone knows", () -> ava.states.get(sent.id()) == Far.State.ARRIVED);
            assertEquals(List.of(), phone.chats.all().stream().filter(talk -> ava.id().equals(talk.uuid)).toList(), "it's no message");
            phone.open(App.DEBUGGER);
            finger.pause(600);
            scene.shots.take("received");
            scene.shots.large("debugger-received");
            finger.click(Canvas.MIDDLE, Canvas.LARGE + 11 + 9);
            finger.pause(600);
            assertEquals(0, phone.unread(App.DEBUGGER));
            assertEquals(0, phone.notices.count(App.DEBUGGER));
            scene.shots.take("photo hidden");
            finger.click(Canvas.MIDDLE, 80);
            scene.until("the photo is here", () -> one.shots.getFirst().file != null);
            finger.pause(500);
            scene.shots.take("photo");
            scene.shots.large("debugger-report");
            phone.page().slide(300);
            finger.pause(200);
            scene.shots.take("the rest");
            finger.click(Canvas.MIDDLE, Canvas.END - 8 - 11.6F - 1);
            finger.pause(200);
            assertTrue(one.fixed, "marked");
            Reports again = new Reports(phone, phone.settings.folder().resolve("reports.json"));
            assertEquals(1, again.others().size());
            assertTrue(again.others().getFirst().fixed);
            assertTrue(Reports.text(one).startsWith("Camera hangs\nFrom Ava\nCamera, "));

            // What isn't right is thrown away.
            ava.far.report(scene.account.id(), "nonsense");
            ava.far.report(scene.account.id(), "{\"title\":\" \"}");
            Letter last = ava.far.report(scene.account.id(), "{\"title\":\"Last\"}");
            scene.until("the last one is here", () -> phone.reports.get(last.id()) != null);
            assertEquals(2, phone.reports.others().size());
            phone.reports.delete(one);
            assertEquals(1, phone.reports.others().size());
        }
    }

    /** Somebody else's phone never keeps any. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void others() throws Exception {
        try (Scene scene = new Scene("debugger-other"); Side ava = scene.friend("Ava")) {
            scene.on();
            assertFalse(scene.phone.reports.decides());
            ava.far.report(scene.account.id(), "{\"title\":\"Hello\"}");
            Letter text = ava.far.text(scene.account.id(), "after it", null);
            scene.until("the message is here", () -> ava.states.get(text.id()) == Far.State.ARRIVED);
            assertEquals(List.of(), scene.phone.reports.others());
        }
    }

    @Test
    void quiet() {
        String home = System.getProperty("user.home");
        assertEquals("can't read ~/x.json", Reports.quiet("can't read " + home + "/x.json"));
    }
}
