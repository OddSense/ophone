package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the phone is around its apps: the lock screen, the controls, the island, the battery, and what it all looks like. */
class BasicsTest {
    private static float x(int column) {
        return Controls.LEFT + column * Controls.STEP + Controls.UNIT / 2;
    }

    private static float y(int row) {
        return Controls.TOP + row * Controls.STEP + Controls.UNIT / 2;
    }

    @Test
    void looks() throws Exception {
        Shots shots = new Shots("looks");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Look look = phone.look();
        shots.take("home");
        Home.Place notes = phone.home.place(App.NOTES);
        shots.take("home hover", new Vector2f(notes.x() + 6, notes.y() + 6));
        for (Look.Icons icons : new Look.Icons[]{Look.Icons.DARK, Look.Icons.CLEAR, Look.Icons.TINTED}) {
            look.icons = icons;
            shots.take("icons " + icons);
        }
        look.icons = Look.Icons.DEFAULT;
        look.large = true;
        shots.take("large icons");
        look.large = false;
        phone.home.customize();
        finger.pause(500);
        shots.take("customize");
        look.icons = Look.Icons.TINTED;
        shots.take("customize tinted");
        look.icons = Look.Icons.DEFAULT;
        phone.home.rest();
        finger.pause(300);

        shots.news();
        finger.lock();
        shots.take("lock");
        phone.look().widgets = new java.util.ArrayList<>(java.util.List.of(LockWidget.RINGS, LockWidget.STEPS, LockWidget.CALENDAR, LockWidget.COMPASS));
        look.dial = Dial.before(2, 0xFFFFD8A8);
        phone.front.edit();
        finger.pause(300);
        shots.take("lock edit");
        finger.click(Canvas.MIDDLE, 35);
        finger.pause(500);
        shots.take("lock font");
        finger.click(Canvas.MIDDLE, 51);
        finger.pause(500);
        shots.take("lock widgets");
        finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        finger.pause(500);
        finger.click(Canvas.X + 13.5F, LockScreen.KEYS + 6);
        finger.pause(500);
        shots.take("lock buttons");
        phone.front.rest();
        finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
        assertFalse(phone.locked());

        finger.drag(68, 8, 66, 90, 0);
        assertEquals(Shade.Over.CONTROLS, phone.shade.over);
        finger.pause(500);
        shots.take("controls");
        finger.click(Canvas.X + 9.4F, Canvas.Y + 6.7F);
        assertTrue(phone.shade.controls.editing());
        shots.take("controls edit");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 10);
        finger.pause(500);
        shots.take("controls add");
        shots.close();
    }

    @Test
    void settings() throws Exception {
        Shots shots = new Shots("settings");
        Phone phone = shots.phone;
        for (boolean dark : new boolean[]{true, false}) {
            phone.look().dark = dark;
            phone.open(App.SETTINGS);
            shots.finger.pause(500);
            shots.take("settings");
            for (String part : new String[]{"CONNECTIONS", "BATTERY", "DISPLAY", "HOME", "WALLPAPER", "GALLERY", "PHOTOS", "TRY", "BODY", "NOTICES", "SOUNDS", "MESSAGES", "PRIVACY", "ACCOUNTS", "ABOUT"}) {
                var type = Class.forName("com.studiobing.ophone.SettingsPage$Part");
                @SuppressWarnings({"unchecked", "rawtypes"}) Object which = Enum.valueOf((Class) type, part);
                var jump = SettingsPage.class.getDeclaredMethod("jump", type);
                jump.setAccessible(true);
                jump.invoke(phone.page(), which);
                if (!dark && part.compareTo("H") > 0) continue;
                shots.take(part.toLowerCase());
            }
            phone.home();
            shots.finger.pause(300);
        }
        for (App app : new App[]{App.MESSAGES, App.CALLS, App.NOTES, App.JUKEBOX, App.STORE, App.PHOTOS, App.MAPS, App.CALCULATOR}) {
            phone.open(app);
            shots.finger.pause(400);
            shots.take(app.id + " light");
            phone.home();
            shots.finger.pause(300);
        }
        shots.close();
    }

    @Test
    void battery() throws Exception {
        Shots shots = new Shots("battery");
        Phone phone = shots.phone;
        Look look = phone.look();
        Battery battery = phone.battery;
        long minute = 60_000, now = System.currentTimeMillis();
        look.charge = 50;
        look.charged = now;
        for (int i = 1; i <= 60 * 5; i++) battery.tick(true, false, now + i * 1000);
        assertEquals(45, look.charge, 0.05, "one percent a minute while it's out");
        now += 5 * minute;
        for (int i = 1; i <= 60 * 5; i++) battery.tick(false, false, now + i * 1000);
        assertEquals(55, look.charge, 0.05, "and one for every half minute it's away");
        now += 5 * minute;
        battery.tick(true, false, now + 10 * minute);
        assertEquals(75, look.charge, 0.05, "also while the game was closed");
        now += 10 * minute;
        // What Settings says is what really happens: that long until it's empty, and that long until it's full.
        look.charge = 7.5F;
        float lasts = battery.lasts();
        assertEquals("8 min of use left", SettingsPage.length("battery_lasts", lasts));
        int seconds = 0;
        while (!battery.dead()) battery.tick(true, false, now + ++seconds * 1000L);
        assertEquals(lasts * 60, seconds, 2);
        now += seconds * 1000L;
        look.charge = 90;
        float fills = battery.fills();
        for (seconds = 0; look.charge < 100; ) battery.tick(false, false, now + ++seconds * 1000L);
        assertEquals(fills * 60, seconds, 2);
        now += seconds * 1000L;
        assertEquals("1h 40m of use left", SettingsPage.length("battery_lasts", battery.lasts()));
        assertEquals("Under 1 min of use left", SettingsPage.length("battery_lasts", 0.3F));
        look.charge = 0.01F;
        battery.tick(true, false, now + 2000);
        assertTrue(battery.dead());
        shots.take("empty");
        shots.finger.click(Canvas.MIDDLE, 80);
        assertNull(shots.finger.app());
        now += 2000;
        for (int i = 1; i <= 61; i++) battery.tick(false, false, now + i * 1000);
        assertFalse(battery.dead(), "a minute is enough to start again");
        shots.close();
    }

    @Test
    void pulling() throws Exception {
        Shots shots = new Shots("pulling");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        shots.news();
        phone.open(App.NOTES);
        finger.pause(500);
        // The lock screen comes down on the left, and goes back up to what was there.
        finger.pull(12, 8, 14, 60);
        assertTrue(phone.locked());
        assertFalse(phone.shut(), "there's nothing to unlock");
        assertEquals(1 - (60F - Canvas.Y) / Canvas.HEIGHT, phone.lift, 0.01, "its edge is under the finger");
        shots.take("pulled halfway");
        finger.pause(250);
        finger.release(14, 30);
        finger.drag(12, 8, 14, 120, 0);
        assertTrue(phone.locked());
        finger.pause(500);
        shots.take("pulled down");
        finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 2, Canvas.MIDDLE, 60, 0);
        assertFalse(phone.locked());
        assertEquals(App.NOTES, finger.app());
        // One of what's new goes to the side.
        finger.drag(12, 8, 14, 120, 0);
        finger.pause(400);
        int before = phone.notices.all().size();
        float line = phone.front.listTo() - 12;
        finger.pull(60, line - 20, 48, line - 20);
        shots.take("pushed");
        finger.release(48, line - 20);
        assertEquals(before, phone.notices.all().size(), "not far enough");
        finger.drag(65, line - 20, 20, line - 20, 0);
        assertEquals(before - 1, phone.notices.all().size());
        // Holding it makes it editable.
        finger.pull(Canvas.MIDDLE, 80, Canvas.MIDDLE, 80);
        finger.pause(900);
        finger.release(Canvas.MIDDLE, 80);
        assertTrue(phone.front.editing());
        finger.pause(600);
        finger.click(Canvas.MIDDLE, 80);
        assertFalse(phone.front.editing());
        finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
        phone.home();

        // Sliders without steps, and controls that move.
        finger.drag(68, 8, 66, 90, 0);
        finger.pause(500);
        phone.settings.volume(0.5F);
        java.util.List<Look.Tile> tiles = phone.look().controls;
        int at = tiles.stream().map(tile -> tile.what).toList().indexOf(Control.VOLUME);
        int[] place = Controls.places(tiles).get(at);
        finger.drag(x(place[0]), y(place[1]) + 10, x(place[0]), y(place[1]) + 6.5, 0);
        assertEquals(0.5 + 3.5 / (2 * Controls.STEP - Controls.GAP), phone.settings.volume(), 0.01);
        assertEquals(Shade.Over.CONTROLS, phone.shade.over);
        at = tiles.stream().map(tile -> tile.what).toList().indexOf(Control.FLASHLIGHT);
        place = Controls.places(tiles).get(at);
        finger.click(x(place[0]), y(place[1]));
        assertTrue(phone.look().flashlight);
        shots.take("flashlight");
        finger.click(Canvas.X + 9.4F, Canvas.Y + 6.7F);
        assertTrue(phone.shade.controls.editing());
        finger.drag(x(place[0]), y(place[1]), x(0) + 6, y(0) + 6, 200);
        assertTrue(tiles.stream().map(tile -> tile.what).toList().indexOf(Control.FLASHLIGHT) <= 1, "it's one of the first now: " + tiles.stream().map(tile -> tile.what).toList());
        shots.take("moved");
        int count = tiles.size();
        place = Controls.places(tiles).getLast();
        finger.click(Controls.LEFT + place[0] * Controls.STEP + 1, Controls.TOP + place[1] * Controls.STEP + 1);
        assertEquals(count - 1, tiles.size());
        shots.close();
    }

    @Test
    void island() throws Exception {
        Shots shots = new Shots("island");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        shots.take("nothing");
        phone.flashlight(true);
        finger.pause(500);
        shots.take("light, open");
        phone.island.shut();
        finger.pause(500);
        shots.take("light");
        phone.films.record(true);
        finger.pause(400);
        shots.take("two");
        finger.pull(Canvas.MIDDLE, 9, Canvas.MIDDLE, 9);
        finger.pause(600);
        assertTrue(phone.island.isOpen());
        finger.release(Canvas.MIDDLE, 9);
        assertTrue(phone.island.isOpen());
        shots.take("open");
        finger.click(Canvas.MIDDLE, 120);
        assertFalse(phone.island.isOpen());
        phone.films.record(false);
        phone.flashlight(false);
        phone.mute();
        finger.pause(300);
        shots.take("silent");
        shots.close();
    }

    @Test
    void store() throws Exception {
        Shots shots = new Shots("store");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        phone.open(App.STORE);
        finger.pause(400);
        shots.take("today");
        finger.drag(Canvas.MIDDLE, 130, Canvas.MIDDLE, 40, 0);
        shots.take("today further");
        finger.click(Canvas.X + 28, StorePage.BAR + 6);
        shots.take("games");
        finger.click(Canvas.X + 45, StorePage.BAR + 6);
        shots.take("apps");
        finger.click(Canvas.RIGHT - 9, StorePage.BAR + 6);
        shots.take("search");
        finger.click(Canvas.MIDDLE, Canvas.LARGE + 5);
        finger.type("block");
        shots.take("found");
        finger.click(Canvas.MIDDLE, Canvas.LARGE + 12 + 1 + StorePage.ROW / 2);
        assertTrue(phone.page() instanceof StorePage);
        shots.take("one");
        phone.dark(false);
        phone.back();
        phone.back();
        finger.click(Canvas.X + 45, StorePage.BAR + 6);
        shots.take("light");
        // Whatever's got from it is there after a moment.
        for (App app : App.values()) if (app.extra()) phone.home.install(app);
        finger.pause(3500);
        for (App app : App.values()) assertTrue(phone.has(app), app.id);
        phone.dark(true);
        phone.home();
        finger.pause(500);
        for (int i = 0; i < 3; i++) {
            shots.take("home " + i);
            finger.drag(60, 90, 20, 92, 0);
            finger.pause(500);
        }
        shots.take("library");
        shots.close();
    }
}
