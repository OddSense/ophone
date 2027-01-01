package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The search in Maps, which finds places by their name and puts a pin on coordinates. */
class MapSearchTest {
    @Test
    void numbers() throws Exception {
        Studio.open();
        Object[][] all = {
            {"120 -340", 120, null, -340}, {"120, -340", 120, null, -340}, {" 120,-340 ", 120, null, -340}, {"x120 z-340", 120, null, -340}, {"X: 120 Z: -340", 120, null, -340}, {"X=120, Z=-340", 120, null, -340},
            {"120 64 -340", 120, 64, -340}, {"120, 64, -340", 120, 64, -340}, {"X 120, Y 64, Z -340", 120, 64, -340}, {"XYZ: 120.7 / 64.00000 / -340.2", 120, 64, -341}, {"-0.5 0.5", -1, null, 0}, {"\u2212120 +340", -120, null, 340},
            {"30000000 -30000000", 30_000_000, null, -30_000_000}, {"0 0", 0, null, 0},
        };
        for (Object[] one : all) assertEquals(new Places.Place("Dropped Pin", Pin.OVERWORLD, (int) one[1], (int) one[3], (Integer) one[2]), Places.typed((String) one[0], Pin.OVERWORLD), (String) one[0]);
        // One that was copied from a message keeps its name and its world.
        assertEquals(new Places.Place("Noor's Farm", Pin.NETHER, 1, 3, 2), Places.typed("Noor's Farm: X 1, Y 2, Z 3 in the Nether", Pin.OVERWORLD));
        for (String half : List.of("120", "-120 ", "x: 120", "120,")) assertTrue(Places.typing(half), half);
        for (String none : List.of("", "house", "1 2 3", "z", "99999999")) assertFalse(Places.typing(none), none);
        for (String not : List.of("", "120", "120 ", "-", "house", "Base 2", "x 120 y 64", "1 2 3 4", "120 -", "30000001 0", "0 99999999", "1 9000 1", "12a 5", "999999999999 1")) assertNull(Places.typed(not, Pin.OVERWORLD), not);
    }

    @Test
    void search() throws Exception {
        Shots shots = new Shots("map-search");
        try {
            Phone phone = shots.phone;
            Finger finger = shots.finger;
            String world = Atlas.name(MinecraftClient.getInstance().world);
            phone.places.add(new Places.Place("Harbor", world, -30, 12));
            phone.places.add(new Places.Place("Mountain House", world, 40, 5));
            phone.open(App.MAPS);
            finger.pause(900);
            shots.take("map");
            shots.large("map");
            // Everything that's typed is for the search right away.
            search(shots);
            finger.pause(600);
            assertTrue(phone.page().typing());
            shots.take("open");
            finger.type("hou");
            finger.pause(200);
            shots.take("by name");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(700);
            assertFalse(phone.page().typing());
            assertEquals("House", picked(phone).name());
            shots.take("found");
            phone.back();
            finger.pause(400);

            search(shots);
            finger.pause(500);
            finger.type("-24");
            finger.pause(200);
            shots.take("half");
            finger.type(" -18");
            finger.pause(200);
            shots.take("coordinates");
            shots.large("coordinates");
            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - MapSheet.FULL + MapSheet.LIST + 6);
            finger.pause(800);
            assertEquals(new Places.Place("Dropped Pin", world, -24, -18), picked(phone));
            assertFalse(phone.page().typing());
            shots.take("pin");
            shots.large("pin");
            shots.save();
            // It can be kept like any other one, and is found by its numbers then.
            MapSheet sheet = ((MapsPage) phone.page()).sheet;
            finger.click(sheet.showX(Canvas.X + 13), sheet.showY(sheet.top + 18));
            finger.pause(400);
            finger.type("Dig Site");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(300);
            shots.take("saved");
            phone.back();
            finger.pause(400);
            search(shots);
            finger.pause(500);
            finger.type("-24, -18");
            finger.pause(200);
            shots.take("known");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(600);
            assertEquals("Dig Site", picked(phone).name());
            phone.back();

            // Far away from everything, with how high it is, and in light.
            phone.look().dark = !phone.look().dark;
            finger.pause(400);
            search(shots);
            finger.pause(500);
            finger.type("X: -1204500 Y: 71 Z: 2990034");
            finger.pause(200);
            shots.take("far");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(700);
            assertEquals(71, picked(phone).y());
            shots.take("far pin");
            phone.back();
            finger.pause(400);
            search(shots);
            finger.pause(500);
            finger.type("nowhere");
            finger.pause(200);
            shots.take("nothing");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(200);
            assertTrue(phone.page().typing(), "nothing to go to");
            phone.back();
            finger.pause(400);
            assertEquals(App.MAPS, finger.app());
            assertFalse(phone.page().typing());
            assertNull(picked(phone));
        } finally {
            shots.close();
        }
    }

    /** Presses the search, wherever the sheet has it. */
    private static void search(Shots shots) throws Exception {
        shots.finger.click(Canvas.X + 28, Canvas.BOTTOM - ((MapsPage) shots.phone.page()).sheet.high() + 6.5);
    }

    private static Places.Place picked(Phone phone) throws Exception {
        var field = MapsPage.class.getDeclaredField("picked");
        field.setAccessible(true);
        return (Places.Place) field.get(phone.page());
    }
}
