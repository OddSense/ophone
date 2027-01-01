package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sheet over the map: its heights, the places, where somebody looked lately, the guides, and the blue dot with its beam. */
class MapSheetTest {
    private static MapsPage page(Phone phone) {
        return (MapsPage) phone.page();
    }

    private static MapSheet sheet(Phone phone) {
        return page(phone).sheet;
    }

    /** Somebody who has used it for a while. */
    private static String lived(Shots shots) throws Exception {
        String world = Atlas.name(MinecraftClient.getInstance().world);
        Places places = shots.phone.places;
        places.add(new Places.Place("Sheep Farm", world, -26, 14));
        places.add(new Places.Place("Old Harbor", world, 34, 30));
        places.add(new Places.Place("Iron Mine", world, -14, -31));
        places.guides.home(new Places.Place("House", world, 18, -10));
        for (Places.Place one : List.of(new Places.Place("Mushroom Hill", world, 62, -44), new Places.Place("Iron Mine", world, -14, -31), new Places.Place("Dropped Pin", world, 41, 7), new Places.Place("Old Harbor", world, 34, 30), new Places.Place("Sheep Farm", world, -26, 14))) places.guides.seen(one);
        return world;
    }

    /** A click on something that's on the sheet, in the sheet's own measure from its top and its left side. */
    private static void on(Shots shots, double x, double y) throws Exception {
        MapSheet s = sheet(shots.phone);
        shots.finger.pause(500);
        shots.finger.click(s.showX((float) (s.left + x)), s.showY((float) (s.top + y)));
        shots.finger.pause(600);
    }

    @Test
    void heights() throws Exception {
        Shots shots = new Shots("map-heights");
        try {
            Phone phone = shots.phone;
            Finger finger = shots.finger;
            lived(shots);
            phone.open(App.MAPS);
            finger.pause(1200);
            MapSheet s = sheet(phone);
            shots.take("middle");
            shots.large("middle");
            assertEquals(MapSheet.MIDDLE, s.high(), 0.5);

            // All the way up, from anywhere on it, with a flick.
            finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 20, Canvas.MIDDLE, Canvas.BOTTOM - 62, 0);
            finger.pause(900);
            assertEquals(MapSheet.FULL, s.high(), 0.5);
            shots.take("full");
            shots.large("full");
            // A longer list goes on from there, and comes back before the sheet goes down.
            for (int i = 0; i < 9; i++) phone.places.guides.create("Trip " + (i + 1));
            page(phone).list(MapList.Kind.GUIDES, null);
            finger.pause(600);
            finger.drag(Canvas.MIDDLE, 110, Canvas.MIDDLE, 60, 200);
            finger.pause(400);
            assertEquals(50 - 2.5, s.panel().scroll.at, 8);
            shots.take("scrolled");
            finger.drag(Canvas.MIDDLE, 60, Canvas.MIDDLE, 90, 300);
            finger.pause(700);
            assertEquals(MapSheet.FULL, s.high(), 0.5);
            phone.back();
            finger.pause(400);
            finger.drag(Canvas.MIDDLE, 30, Canvas.MIDDLE, 72, 0);
            finger.pause(900);
            assertEquals(MapSheet.MIDDLE, s.high(), 0.5);
            finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 60, Canvas.MIDDLE, Canvas.BOTTOM - 18, 0);
            finger.pause(900);
            assertEquals(MapSheet.LOW, s.high(), 0.5);
            shots.take("low");
            shots.large("low");
            // Moved slowly it stays where it's closest to.
            finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 8, Canvas.MIDDLE, Canvas.BOTTOM - 28, 250);
            finger.pause(700);
            assertEquals(MapSheet.LOW, s.high(), 0.5);
            finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 8, Canvas.MIDDLE, Canvas.BOTTOM - 54, 250);
            finger.pause(700);
            assertEquals(MapSheet.MIDDLE, s.high(), 0.5);
            // On its way it's under the finger.
            finger.pull(Canvas.MIDDLE, Canvas.BOTTOM - 62, Canvas.MIDDLE, Canvas.BOTTOM - 100);
            assertEquals(MapSheet.MIDDLE + 38, s.high(), 6);
            shots.take("between");
            finger.move(Canvas.MIDDLE, Canvas.BOTTOM - 100, Canvas.MIDDLE, Canvas.BOTTOM - 62, 8);
            finger.pause(200);
            finger.release(Canvas.MIDDLE, Canvas.BOTTOM - 62);
            finger.pause(700);
            assertEquals(MapSheet.MIDDLE, s.high(), 0.5);

            // The wheel does the same.
            finger.wheel(Canvas.MIDDLE, Canvas.BOTTOM - 30, -1);
            finger.pause(1100);
            assertEquals(MapSheet.FULL, s.high(), 0.5);
            finger.wheel(Canvas.MIDDLE, Canvas.BOTTOM - 30, 1);
            finger.pause(1100);
            assertEquals(MapSheet.MIDDLE, s.high(), 0.5);
            finger.wheel(Canvas.MIDDLE, Canvas.BOTTOM - 30, 1);
            finger.pause(1100);
            assertEquals(MapSheet.LOW, s.high(), 0.5);

            // The places go to the side without the sheet moving.
            finger.wheel(Canvas.MIDDLE, Canvas.BOTTOM - 6, -1);
            finger.pause(1100);
            finger.drag(Canvas.RIGHT - 14, s.showY(s.top + 29), Canvas.X + 20, s.showY(s.top + 29), 0);
            finger.pause(600);
            assertEquals(MapSheet.MIDDLE, s.high(), 0.5);
            shots.take("places moved");
            finger.drag(Canvas.RIGHT - 14, s.showY(s.top + 60), Canvas.X + 20, s.showY(s.top + 60), 0);
            finger.pause(900);
            shots.take("recents moved");

            // And the map can still be used beside it: moved, zoomed, and followed again.
            var x = MapsPage.class.getDeclaredField("x");
            var follows = MapsPage.class.getDeclaredField("follows");
            var zoom = MapsPage.class.getDeclaredField("zoom");
            for (var one : List.of(x, follows, zoom)) one.setAccessible(true);
            double was = x.getDouble(page(phone));
            finger.drag(Canvas.MIDDLE + 10, 60, Canvas.MIDDLE - 15, 50, 0);
            finger.pause(300);
            assertFalse(follows.getBoolean(page(phone)));
            assertEquals(was + 22, x.getDouble(page(phone)), 4);
            shots.take("map moved");
            shots.large("moved");
            finger.click(Canvas.RIGHT - 8, Canvas.BOTTOM - MapSheet.MIDDLE - 7);
            finger.pause(900);
            assertTrue(follows.getBoolean(page(phone)));
            assertEquals(was, x.getDouble(page(phone)), 0.1);
            finger.wheel(Canvas.MIDDLE, 50, 2);
            assertEquals(1.5625, zoom.getFloat(page(phone)), 0.01);
            finger.wheel(Canvas.MIDDLE, 50, -2);
            finger.pause(300);

            // How the map looks.
            finger.click(Canvas.RIGHT - 8, Canvas.BOTTOM - MapSheet.MIDDLE - 15.5);
            finger.pause(900);
            shots.take("modes");
            shots.large("modes");
            on(shots, 60, 22);
            assertEquals(MapModes.Light.NIGHT, phone.look().mapLight);
            on(shots, 40, 42);
            assertFalse(phone.look().mapNames);
            shots.take("by night, no names");
            on(shots, 20, 42);
            on(shots, 36, 22);
            assertEquals(MapModes.Light.DAY, phone.look().mapLight);
            assertTrue(phone.look().mapNames);
            finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 48, Canvas.MIDDLE, Canvas.BOTTOM - 15, 0);
            finger.pause(900);
            assertFalse(s.deep());

            // The weather's own app.
            finger.click(Canvas.X + 9, Canvas.Y + 15);
            finger.pause(700);
            assertEquals(App.WEATHER, finger.app());
        } finally {
            shots.close();
        }
    }

    /** The lower buttons of a place's card, which are below its picture if there is one. */
    private static double bar(Phone phone) {
        return page(phone).around.pictured() ? 59.8 : 39.4;
    }

    @Test
    void lists() throws Exception {
        Shots shots = new Shots("map-lists");
        try {
            Phone phone = shots.phone;
            Finger finger = shots.finger;
            Guides guides = phone.places.guides;
            String world = Atlas.name(MinecraftClient.getInstance().world);
            phone.open(App.MAPS);
            finger.pause(900);
            shots.take("new");
            assertNull(guides.home());
            assertTrue(guides.recents().isEmpty());

            // Home is whatever's chosen in the search.
            on(shots, 26, 28);
            shots.take("home");
            finger.type("hou");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(700);
            assertNotNull(guides.home());
            assertEquals(18, guides.home().x());
            assertFalse(sheet(phone).deep());
            on(shots, 10, 28);
            finger.type("-20 30");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(700);
            assertEquals(-20, guides.work().x());
            shots.take("both");

            // A tap on the map picks a place, and that alone isn't worth remembering.
            finger.click(Canvas.MIDDLE + 14, 46);
            finger.pause(900);
            shots.take("tapped");
            shots.large("place");
            Places.Place tapped = page(phone).picked();
            assertNotNull(tapped);
            assertTrue(guides.recents().isEmpty());
            // A star, and a name for it.
            on(shots, 2.86 + 13.5, bar(phone));
            assertTrue(guides.favorites().has(tapped));
            on(shots, 12, 18);
            finger.type("Lookout");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(700);
            assertEquals("Lookout", page(phone).picked().name());
            assertEquals("Lookout", guides.favorites().places.getFirst().name());
            shots.take("saved");
            // Into a guide that's made for it.
            on(shots, 2.86 + 4.5, bar(phone));
            shots.take("which guide");
            on(shots, 36, MapSheet.FULL - 9.3);
            shots.take("its name");
            finger.type("Views");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(700);
            assertEquals(2, guides.all().size());
            on(shots, 30, MapSheet.LIST + 18 + 8);
            Guides.Guide views = guides.all().getLast();
            assertEquals("Views", views.name);
            assertTrue(views.has(tapped));
            shots.take("in it");
            phone.back();
            finger.pause(600);
            // The way there, which is also when it's remembered.
            on(shots, 60, bar(phone));
            assertEquals("Lookout", phone.places.target().name());
            assertEquals("Lookout", guides.recents().getFirst().name());
            finger.pause(600);
            shots.take("going");
            shots.large("going");
            on(shots, 60, 8);
            assertNull(phone.places.target());
            finger.pause(600);

            // Through the search it is as well.
            phone.places.add(new Places.Place("Old Harbor", world, 34, 30));
            page(phone).search(null);
            finger.pause(600);
            finger.type("harb");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(700);
            assertEquals("Old Harbor", guides.recents().getFirst().name());
            assertEquals(2, guides.recents().size());
            phone.back();
            finger.pause(600);
            finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 60, Canvas.MIDDLE, Canvas.BOTTOM - 110, 0);
            finger.pause(900);
            shots.take("home again");
            shots.large("used");
            MapSheet s = sheet(phone);
            // Its three dots.
            on(shots, 72 - 2.86 - 5.4, 54.3 + 6.1);
            shots.take("options");
            phone.back();
            finger.pause(400);
            on(shots, 14, 50.3);
            shots.take("recents");
            on(shots, 72 - 7.2, 7.2);
            assertFalse(s.deep());
            on(shots, 14, 17.2);
            shots.take("places");
            shots.large("places");
            on(shots, 72 - 7.2, 7.2);
            finger.drag(Canvas.MIDDLE, 120, Canvas.MIDDLE, 70, 200);
            page(phone).list(MapList.Kind.GUIDES, null);
            finger.pause(600);
            shots.take("guides");
            shots.large("guides");
            on(shots, 30, MapSheet.LIST + 18 + 8);
            shots.take("one guide");
            // Everything's still there the next time.
            phone.places.enter(null);
            phone.places.enter(shots.folder.resolve("world"));
            assertEquals("Views", phone.places.guides.all().getLast().name);
            assertEquals(1, phone.places.guides.favorites().places.size());
            assertEquals(2, phone.places.guides.recents().size());
            assertEquals(18, phone.places.guides.home().x());
        } finally {
            shots.close();
        }
    }

    /** The search writes down what's said. The microphone is one that never hears anything, and the words come from here. */
    @Test
    void said() throws Exception {
        Shots shots = new Shots("map-said");
        try {
            Phone phone = shots.phone;
            Finger finger = shots.finger;
            boolean[] open = {false};
            phone.siri.sound = to -> {
                open[0] = true;
                return () -> open[0] = false;
            };
            PictureTest.set(phone.siri, Siri.class, "ready", true);
            phone.look().siri = false;
            phone.open(App.MAPS);
            finger.pause(900);
            MapSheet s = sheet(phone);
            // Somebody who was never asked about the microphone is asked first.
            on(shots, 72 - 2.86 - 1.34 - 8 - 4.5, 6.8);
            assertEquals(Siri.State.WELCOME, phone.siri.state());
            assertFalse(open[0]);
            phone.siri.stop();
            phone.look().meetsSiri = true;
            finger.pause(600);
            on(shots, 72 - 2.86 - 1.34 - 8 - 4.5, 6.8);
            assertTrue(open[0]);
            assertTrue(phone.hears());
            shots.take("listens");
            phone.siri.follows("hou");
            finger.pause(200);
            shots.take("follows");
            phone.siri.asked("House.");
            finger.pause(400);
            shots.take("done");
            assertFalse(open[0], "nobody listens anymore");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(600);
            assertEquals("House", page(phone).picked().name());
            phone.back();
            finger.pause(600);

            // Closing the search ends it, and without a microphone it says so.
            page(phone).dictate();
            finger.pause(400);
            assertTrue(open[0]);
            phone.back();
            finger.pause(300);
            assertFalse(open[0]);
            phone.siri.sound = null;
            page(phone).dictate();
            finger.pause(600);
            shots.take("no microphone");
            assertFalse(phone.siri.writes());
            assertEquals(MapSheet.FULL, s.high(), 0.5);
        } finally {
            shots.close();
        }
    }

    /** The beam is where the player looks, and the disc is as large and as blue as it should be. */
    @Test
    void marker() throws Exception {
        Shots shots = new Shots("map-marker");
        try {
            for (boolean dark : new boolean[]{true, false}) for (float yaw : new float[]{0, 90, 180, -90, 45}) {
                Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
                float middle = Canvas.Y + 78;
                BufferedImage image = Studio.draw(Finger.WIDTH / Finger.SCALE, Finger.HEIGHT / Finger.SCALE, Finger.SCALE, 0xFF3C485B, context ->
                    Canvas.always(dark, () -> {
                        Paint paint = new Paint(context, pose);
                        MapsPage.player(new Canvas(paint, null), Canvas.MIDDLE, middle, yaw);
                        paint.finish();
                    }));
                Vector2f at = pose.show(pose.turn(), Canvas.MIDDLE, middle, 0), edge = pose.show(pose.turn(), Canvas.MIDDLE + 1.45F, middle, 0);
                if (System.getProperty("pictures") != null) Studio.save(image.getSubimage((int) at.x - 100, (int) at.y - 100, 200, 200), new java.io.File(System.getProperty("pictures"), "map-marker-" + (dark ? "dark" : "light") + (int) yaw + ".png"));
                double right = 0, down = 0, all = 0;
                for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                    int p = image.getRGB(x, y), blue = (p & 255) - (p >> 16 & 255);
                    blue -= 0x5B - 0x3C;
                    if (blue < 24) continue;
                    right += (x + 0.5 - at.x) * blue;
                    down += (y + 0.5 - at.y) * blue;
                    all += blue;
                }
                assertEquals(Math.PI * Math.pow(edge.x - at.x, 2), count(image, dark ? 0x3F8FF7 : 0x0A7BFF), 40 + 0.1 * Math.PI * Math.pow(edge.x - at.x, 2));
                double turn = Math.toDegrees(Math.atan2(-right / all, down / all));
                assertEquals(0, Math.IEEEremainder(turn - yaw, 360), 3, "yaw " + yaw);
            }
        } finally {
            shots.close();
        }
    }

    private static int count(BufferedImage image, int color) {
        int all = 0;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) if ((image.getRGB(x, y) & 0xFFFFFF) == color) all++;
        return all;
    }

    @Test
    void models() throws Exception {
        models(Handset.PRO_16, Handset.FIVE_S, Handset.ORIGINAL, Handset.TEN);
    }

    @Test
    void duo() throws Exception {
        models(Handset.DUO);
    }

    private static void models(Handset... all) throws Exception {
        for (Handset one : all) for (boolean open : one == Handset.DUO ? new boolean[]{false, true} : new boolean[]{false}) {
            Shots shots = new Shots("map-" + one.name().toLowerCase(java.util.Locale.ROOT) + (open ? "-open" : ""));
            try {
                Phone phone = shots.phone;
                Finger finger = shots.finger;
                if (open) shots.wide = 760;
                phone.become(one);
                if (open) phone.fold();
                finger.pause(1200);
                lived(shots);
                for (boolean dark : new boolean[]{true, false}) {
                    phone.look().dark = dark;
                    phone.open(App.MAPS);
                    finger.pause(1200);
                    shots.take(dark ? "dark" : "light");
                    if (!dark || one != Handset.PRO_16) shots.large(dark ? "dark" : "light");
                    MapSheet s = sheet(phone);
                    finger.drag(s.showX(s.left + 30), s.showY(s.top + 40), s.showX(s.left + 30), s.showY(s.top + 2), 0);
                    finger.pause(900);
                    assertEquals(s.panel().stops()[2], s.high(), 0.5);
                    shots.take("up");
                    finger.drag(s.showX(s.left + 30), s.top + 10, s.showX(s.left + 30), s.top + 40, 0);
                    finger.pause(900);
                    page(phone).look(new Places.Place("Old Harbor", MapsPage.world(), 34, 30));
                    finger.pause(900);
                    shots.take("place");
                    phone.back();
                    finger.pause(700);
                    page(phone).search(null);
                    finger.pause(700);
                    shots.take("search");
                    phone.back();
                    finger.pause(700);
                }
            } finally {
                shots.close();
            }
        }
    }
}
