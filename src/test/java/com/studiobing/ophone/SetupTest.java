package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** A new phone: who gets to set it up, and that every page of it can be used with a mouse, on every shape of glass. */
class SetupTest {
    private static Setup.Step found(String... files) throws Exception {
        Path folder = Files.createTempDirectory("ophone-setup");
        for (String one : files) {
            Path file = folder.resolve(one.split("=")[0]);
            if (one.startsWith("ophone/=")) {
                Files.createDirectories(folder.resolve("ophone"));
                continue;
            }
            Files.createDirectories(file.getParent());
            Files.writeString(file, one.substring(one.indexOf('=') + 1));
        }
        Settings settings = new Settings(folder.resolve("ophone.json"));
        Setup.Step at = settings.setup();
        // Something else is saved, and the next time it's still the same answer.
        settings.volume(0.3F);
        settings.keep();
        assertEquals(at, new Settings(folder.resolve("ophone.json")).setup(), String.join(", ", files));
        return at;
    }

    /** Only for somebody who has never had a phone, and only until it's done. */
    @Test
    void who() throws Exception {
        assertEquals(Setup.Step.HELLO, found(), "a new one");
        assertEquals(Setup.Step.HELLO, found("ophone/="), "an empty folder");
        assertEquals(Setup.Step.HELLO, found("fabric/other.json={}"), "somebody else's settings");
        assertNull(found("ophone.json={\"volume\": 4}"), "from an older version");
        assertNull(found("doomphone.json={\"volume\": 4}"), "from before it had this name");
        assertNull(found("ophone/contacts.json={}"), "one whose settings were never changed");
        assertNull(found("ophone.json=not a file of settings"), "a broken one");
        assertEquals(Setup.Step.SIRI, found("ophone.json={\"setup\": \"SIRI\"}", "ophone/contacts.json={}"), "half done");
        assertNull(found("ophone.json={\"setup\": null}"), "done");
        assertNull(found("ophone.json={\"setup\": \"SOMETHING_NEW\"}"), "from a version with more pages");
    }

    /** Two pages are gone, and whoever was on one of them goes on with the next one. */
    @Test
    void gone() throws Exception {
        Path file = Files.createTempDirectory("ophone-gone").resolve("ophone.json");
        for (Object[] one : new Object[][]{{"CONTACT", Setup.Step.MESSAGES}, {"ACTION", Setup.Step.TOUR}, {"SIRI", Setup.Step.SIRI}}) {
            Files.writeString(file, "{\"volume\": 4, \"setup\": \"" + one[0] + "\"}");
            Settings settings = new Settings(file);
            assertEquals(one[1], settings.setup());
            assertEquals(Act.SILENT, settings.look().act);
        }
    }

    /** "hello" and "welcome" as glass, on what bends well, on what's dark, and on what's almost white. */
    @Test
    void glass() throws Exception {
        begin("glass");
        for (String wall : new String[]{"silver", "bluesteps"}) {
            phone.settings.wallpaper(Wallpaper.of(wall));
            phone.setup.view.start();
            finger.pause(3900);
            shots.take(wall);
            shots.large(wall);
        }
        phone.settings.wallpaper(Wallpaper.of("reef"));
        phone.setup.view.start();
        finger.pause(2100);
        shots.take("writes");
        shots.large("writes");
        finger.pause(4200);
        shots.take("the next word");
        phone.setup.go(Setup.Step.WELCOME);
        phone.setup.view.start();
        finger.pause(4200);
        shots.take("welcome");
        shots.large("welcome");
        for (Handset one : new Handset[]{Handset.FIVE_S, Handset.DUO}) {
            phone.look().handset = one;
            finger.pause(300);
            shots.take(one.name());
        }
        shots.close();
    }

    private Shots shots;
    private Phone phone;
    private Finger finger;

    private void begin(String name) throws Exception {
        shots = new Shots(name);
        phone = shots.phone;
        finger = shots.finger;
        assertFalse(phone.setup.on(), "only in the game");
        phone.setup.introduce();
        assertTrue(phone.setup.on());
        phone.setup.view.rest();
    }

    /** Where something on a page is on the glass, as that isn't always all of it. */
    private Vector2f on(float x, float y) {
        if (phone.look().front() == Handset.Front.NOTHING) return new Vector2f(Canvas.MIDDLE + (x - Canvas.MIDDLE) * 0.92F, Canvas.Y + Canvas.HEIGHT * 0.04F + (y - Canvas.Y) * 0.92F);
        return phone.look().front() == Handset.Front.HOLE ? new Vector2f(x - Pane.RAIL / 2F, y) : new Vector2f(x, y);
    }

    private void click(float x, float y) throws Exception {
        Vector2f at = on(x, y);
        finger.click(at.x, at.y);
        finger.pause(350);
    }

    /** The blue button, and the one below it. */
    private void yes() throws Exception {
        click(Canvas.MIDDLE, Canvas.BOTTOM - 23);
    }

    private void no() throws Exception {
        click(Canvas.MIDDLE, Canvas.BOTTOM - 10);
    }

    private void at(Setup.Step what) {
        assertEquals(what, phone.setup.step());
    }

    private void open() throws Exception {
        finger.drag(Canvas.MIDDLE, 130, Canvas.MIDDLE, 60, 0);
        finger.pause(700);
    }

    /** Everything from the first to the last page, the way somebody does it who answers every question. */
    @Test
    void through() throws Exception {
        begin("setup");
        Look look = phone.look();
        finger.pause(1400);
        shots.take("hello writes");
        finger.pause(1900);
        shots.take("hello");
        shots.large("hello");
        // Nothing else can be reached, and nothing is told.
        phone.notices.post(App.MESSAGES, "Noor", "Noor", "can I borrow your trident", () -> {
        });
        assertNull(phone.notices.banner());
        phone.open(App.PHOTOS);
        phone.siri();
        finger.key(GLFW.GLFW_KEY_A);
        finger.drag(Canvas.RIGHT - 8, Canvas.Y + 2, Canvas.RIGHT - 8, 90, 0);
        finger.click(Canvas.MIDDLE, 80);
        finger.pause(400);
        at(Setup.Step.HELLO);
        assertNull(phone.page());
        assertFalse(phone.siri.on());
        assertEquals(Shade.Over.NONE, phone.shade.over);
        finger.pull(Canvas.MIDDLE, 130, Canvas.MIDDLE, 90);
        shots.take("on its way up");
        finger.release(Canvas.MIDDLE, 90);
        finger.pause(700);

        at(Setup.Step.LOOK);
        shots.take("light or dark");
        click(Canvas.X + 15, 90);
        assertTrue(!look.dark && !look.automatic);
        shots.take("light");
        shots.large("light");
        click(Canvas.RIGHT - 15, 90);
        assertTrue(look.automatic);
        // It was dark before, and nobody wants anything else after all.
        no();
        at(Setup.Step.MODEL);
        assertTrue(look.dark && !look.automatic);
        finger.rightClick();
        finger.pause(400);
        at(Setup.Step.LOOK);
        click(Canvas.X + 15, 90);
        yes();
        at(Setup.Step.MODEL);
        assertFalse(look.dark);

        finger.pause(600);
        shots.take("model");
        shots.large("model");
        Finish was = look.finish();
        float colors = Canvas.BOTTOM - 4.5F - 2 * 12F - 1.4F - 30 + 6, models = colors + 14.5F;
        finger.drag(Canvas.MIDDLE + 20, colors, Canvas.MIDDLE - 20, colors, 0);
        finger.pause(900);
        finger.click(Canvas.MIDDLE + 12, colors);
        assertNotEquals(was, look.finish());
        finger.click(Canvas.MIDDLE - 12, models);
        finger.pause(300);
        assertNotEquals(Handset.PRO_16, look.handset);
        shots.take("another model");
        phone.become(Handset.PRO_16);
        look.shade = Finish.COSMIC_ORANGE;
        finger.pause(300);
        yes();

        at(Setup.Step.WALLPAPER);
        finger.pause(500);
        shots.take("wallpaper");
        finger.click(Canvas.MIDDLE, 66);
        String chosen = phone.settings.wallpaper();
        assertEquals(Wallpaper.of("flow"), chosen);
        finger.drag(Canvas.MIDDLE, 110, Canvas.MIDDLE, 50, 0);
        finger.scroll(Canvas.MIDDLE, 80, -3);
        finger.pause(300);
        shots.take("more wallpapers");
        assertEquals(chosen, phone.settings.wallpaper());
        yes();

        at(Setup.Step.MESSAGES);
        finger.pause(300);
        shots.take("messages");
        // No test ever talks to a public server.
        look.wifi = look.cellular = false;
        Canvas.Spot list = phone.spots.stream().filter(spot -> spot.width() == Canvas.WIDTH - 15 && spot.height() > 12.5F).findFirst().orElseThrow();
        finger.click(list.x() + list.width() - 8, list.y() + list.height() / 2);
        yes();
        assertTrue(look.invited && look.anywhere && look.toldListed && !look.listed);
        look.wifi = look.cellular = true;

        at(Setup.Step.SIRI);
        finger.pause(300);
        shots.take("Siri");
        shots.large("siri");
        yes();
        assertTrue(look.meetsSiri && look.siri);
        if (phone.setup.step() == Setup.Step.VOICE) {
            finger.pause(300);
            shots.take("voice");
            no();
            assertTrue(look.meetsKore && !look.kore);
        }

        assertEquals(Act.SILENT, look.act);

        // It's put away in the middle, and goes on there.
        at(Setup.Step.TOUR);
        phone.settings.keep();
        assertEquals(Setup.Step.TOUR, new Settings(shots.folder.resolve("ophone.json")).setup());
        finger.pause(300);
        shots.take("tour");
        shots.large("tour");
        yes();
        lessons();
        finger.pause(3200);
        shots.take("welcome");
        shots.large("welcome");
        finger.pull(Canvas.MIDDLE, Canvas.BOTTOM - 2, Canvas.MIDDLE, 90);
        shots.take("opens");
        finger.release(Canvas.MIDDLE, 90);
        finger.pause(900);

        assertNull(phone.setup.step());
        assertFalse(phone.setup.on());
        assertFalse(phone.locked());
        assertNull(phone.page());
        shots.take("done");
        assertNull(new Settings(shots.folder.resolve("ophone.json")).setup());
        // Nobody is asked any of it again.
        phone.siri.introduces = true;
        phone.open(App.MESSAGES);
        finger.pause(900);
        shots.take("Messages");
        assertFalse(phone.siri.on());
        assertFalse(phone.profiles.asks());
        finger.line();
        finger.pause(900);
        assertFalse(phone.siri.on());

        // Once more, from the settings, without anything being different after it.
        phone.open(App.SETTINGS);
        for (int i = 0; i < 2; i++) {
            finger.pause(600);
            for (int down = 0; down < 12; down++) finger.scroll(Canvas.MIDDLE, 90, -3);
            finger.pause(300);
            if (i == 1) shots.take("Set Up Again");
            Canvas.Spot row = phone.spots.stream().filter(spot -> spot.height() > 11 && spot.width() > 60 && spot.width() < Canvas.WIDTH).max(Comparator.comparing(Canvas.Spot::y)).orElseThrow();
            finger.click(row.x() + 20, row.y() + 6);
        }
        assertTrue(phone.setup.on());
        finger.pause(600);
        open();
        at(Setup.Step.LOOK);
        finger.rightClick();
        finger.pause(600);
        at(Setup.Step.HELLO);
        finger.rightClick();
        finger.pause(300);
        assertFalse(phone.setup.on(), "somebody has changed their mind");
        phone.setup.again();
        finger.pause(600);
        open();
        Set<Setup.Step> seen = EnumSet.noneOf(Setup.Step.class);
        for (int i = 0; i < 20 && phone.setup.step() != Setup.Step.WELCOME; i++) {
            Setup.Step now = phone.setup.step();
            seen.add(now);
            if (now == Setup.Step.MESSAGES || now == Setup.Step.SIRI) yes();
            else no();
        }
        assertEquals(EnumSet.of(Setup.Step.LOOK, Setup.Step.MODEL, Setup.Step.WALLPAPER, Setup.Step.MESSAGES, Setup.Step.SIRI, Setup.Step.TOUR), seen);
        finger.pause(900);
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 15);
        finger.pause(900);
        assertFalse(phone.setup.on());
        assertTrue(!look.dark && look.handset == Handset.PRO_16 && look.finish() == Finish.COSMIC_ORANGE && chosen.equals(phone.settings.wallpaper()));
        assertTrue(look.anywhere && !look.listed && look.siri);
        shots.close();
    }

    /** The four ways to move around, each done like on the phone itself. */
    private void lessons() throws Exception {
        float line = Canvas.BOTTOM - 2;
        at(Setup.Step.GO_HOME);
        finger.pause(1300);
        shots.take("go home");
        shots.large("gohome");
        // Somewhere else it doesn't do anything.
        finger.drag(Canvas.MIDDLE, 60, Canvas.MIDDLE, 20, 0);
        finger.drag(Canvas.MIDDLE, line, Canvas.MIDDLE, line - 3, 0);
        at(Setup.Step.GO_HOME);
        finger.pull(Canvas.MIDDLE, line, Canvas.MIDDLE, 90);
        shots.take("on its way home");
        finger.release(Canvas.MIDDLE, 90);
        finger.pause(500);
        assertEquals(Setup.Step.GO_HOME, phone.setup.step(), "after resting it's the other one");
        finger.drag(Canvas.MIDDLE, line, Canvas.MIDDLE, 90, 0);
        finger.pause(750);
        shots.take("home");
        finger.until("the next one", 5, () -> phone.setup.step() == Setup.Step.SWITCH);
        finger.pause(700);
        finger.drag(Canvas.MIDDLE, line, Canvas.MIDDLE, 90, 0);
        finger.pause(300);
        at(Setup.Step.SWITCH);
        finger.pause(1500);
        shots.take("switch apps");
        finger.pull(Canvas.MIDDLE, line, Canvas.MIDDLE, 90);
        finger.pause(400);
        shots.take("rests");
        finger.release(Canvas.MIDDLE, 90);
        finger.pause(750);
        shots.take("open apps");
        finger.until("the next one", 5, () -> phone.setup.step() == Setup.Step.CONTROLS);
        finger.pause(1700);
        shots.take("controls");
        // That's the other one.
        finger.drag(Canvas.X + 15, Canvas.Y + 3, Canvas.X + 15, 110, 0);
        finger.pause(300);
        finger.pull(Canvas.RIGHT - 10, Canvas.Y + 3, Canvas.RIGHT - 10, 90);
        shots.take("come down");
        finger.release(Canvas.RIGHT - 10, 90);
        finger.pause(750);
        shots.take("there they are");
        finger.until("the next one", 5, () -> phone.setup.step() == Setup.Step.NOTICES);
        finger.pause(1700);
        shots.take("notifications");
        finger.drag(Canvas.MIDDLE - 5, Canvas.Y + 3, Canvas.MIDDLE - 5, 110, 0);
        finger.pause(750);
        shots.take("there they are too");
        finger.until("the end", 5, () -> phone.setup.step() == Setup.Step.WELCOME);
    }

    /** What it's like on other shapes of glass, light and dark. */
    @Test
    void shapes() throws Exception {
        begin("shapes");
        Look look = phone.look();
        shots.wide = 420;
        for (Object[] one : new Object[][]{{Handset.FOUR, false, false}, {Handset.TEN, false, true}, {Handset.DUO, false, false}, {Handset.DUO, true, true}, {Handset.DUO, true, false}}) {
            boolean open = (boolean) one[1], dark = (boolean) one[2];
            phone.become((Handset) one[0]);
            look.opened = open;
            phone.dark(dark);
            look.toldListed = false;
            String name = look.handset.title.substring(7) + (open ? " open" : "") + (dark ? " dark" : "");
            shots.across = open ? 3 : 4;
            shots.wide = open ? 600 : 420;
            phone.setup.go(Setup.Step.HELLO);
            finger.pause(900);
            phone.setup.view.rest();
            finger.pause(3300);
            shots.take(name);
            if (look.front() == Handset.Front.BUTTON) {
                phone.press();
                finger.pause(700);
            } else open();
            at(Setup.Step.LOOK);
            shots.take(name);
            yes();
            at(Setup.Step.MODEL);
            finger.pause(300);
            shots.take(name);
            yes();
            at(Setup.Step.WALLPAPER);
            finger.pause(400);
            shots.take(name);
            yes();
            at(Setup.Step.MESSAGES);
            shots.take(name);
            no();
            assertTrue(look.invited && !look.anywhere && !look.toldListed);
            at(Setup.Step.SIRI);
            shots.take(name);
            no();
            assertTrue(look.meetsSiri && !look.siri);
            at(Setup.Step.TOUR);
            shots.take(name);
            yes();
            at(Setup.Step.GO_HOME);
            finger.pause(1500);
            shots.take(name);
            if (look.front() == Handset.Front.BUTTON) {
                phone.press();
                finger.until("home", 5, () -> phone.setup.step() == Setup.Step.SWITCH);
                finger.pause(1400);
                shots.take(name);
                phone.press();
                finger.pause(100);
                phone.press();
                finger.pause(800);
                shots.take(name);
                finger.until("the open apps", 5, () -> phone.setup.step() == Setup.Step.CONTROLS);
            } else {
                // Skips them, each with its own button.
                for (int i = 0; i < 2; i++) {
                    Canvas.Spot skip = phone.spots.stream().filter(spot -> Math.abs(spot.width() - 24) < 0.1F).findFirst().orElseThrow();
                    finger.click(skip.x() + 12, skip.y() + 4);
                    finger.pause(700);
                }
            }
            at(Setup.Step.CONTROLS);
            finger.pause(1100);
            shots.take(name);
            finger.drag(Canvas.RIGHT - 10, Canvas.Y + 3, Canvas.RIGHT - 10, 110, 0);
            finger.pause(900);
            shots.take(name);
            finger.until("the controls", 5, () -> phone.setup.step() == Setup.Step.NOTICES);
            finger.pause(700);
            phone.setup.go(Setup.Step.WELCOME);
            finger.pause(3600);
            shots.take(name);
            shots.save();
        }
        shots.close();
    }
}
