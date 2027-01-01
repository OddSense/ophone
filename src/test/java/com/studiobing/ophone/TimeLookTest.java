package com.studiobing.ophone;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Font and color of the time on the lock screen, which change while the finger still moves. */
class TimeLookTest {
    private static final float TOP = ClockSheet.TOP, LEFT = Canvas.X;

    @Test
    void choices() throws Exception {
        Shots shots = new Shots("timelook");
        shots.wide = 400;
        shots.across = 5;
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Look look = phone.look();
        look.widgets = new ArrayList<>(List.of(LockWidget.EVENT, LockWidget.FORECAST));
        phone.settings.wallpaper(Wallpaper.of("aurora"));
        finger.lock();
        LockEditTest.look(finger, 300);
        phone.front.edit();
        LockEditTest.look(finger, 600);
        finger.click(Canvas.MIDDLE, 30);
        LockEditTest.look(finger, 700);

        // The round one, and everything as it is on the picture that all of this was measured on.
        finger.click(LEFT + 14.3F + 17, TOP + 18.7F);
        assertEquals(Figures.Cut.ROUND, look.dial.cut);
        float from = LEFT + 9.3F, room = Canvas.WIDTH - 18.6F;
        finger.drag(from + room * look.dial.thick, TOP + 29.9F, from + room * 0.82F, TOP + 29.9F, 0);
        assertEquals(0.82F, look.dial.thick, 0.03F);
        LockEditTest.look(finger, 400);
        shots.take("round");
        shots.large("round");

        finger.drag(LEFT + 60, TOP + 18.7F, LEFT + 20, TOP + 18.7F, 0);
        LockEditTest.look(finger, 500);
        shots.take("more fonts");
        finger.drag(LEFT + 60, TOP + 44.9F, LEFT + 10, TOP + 44.9F, 0);
        LockEditTest.look(finger, 500);
        shots.take("more colors");
        finger.drag(LEFT + 10, TOP + 18.7F, LEFT + 70, TOP + 18.7F, 0);
        finger.drag(LEFT + 10, TOP + 44.9F, LEFT + 70, TOP + 44.9F, 0);
        LockEditTest.look(finger, 700);

        // Each look once, in another color, as glass and solid.
        int i = 0;
        for (Figures.Cut cut : Figures.Cut.values()) {
            look.dial.cut = cut;
            finger.click(LEFT + 10.5F + (i % 6 + 1) * 10.2F, TOP + 44.9F);
            assertNotNull(look.dial.color);
            finger.click(Canvas.MIDDLE + (i % 2 == 0 ? 11 : -11), TOP + 66.5F);
            assertEquals(i % 2 == 0, look.dial.solid);
            finger.click(from + room * (i % 3 + 1) / 3.2F, TOP + 55.7F);
            finger.click(from + room * (i % 4 + 0.5F) / 4, TOP + 29.9F);
            assertEquals((i % 4 + 0.5F) / 4, look.dial.thick, 0.02F);
            LockEditTest.look(finger, 350);
            shots.take(cut.name());
            i++;
        }

        // Only the plain one gets higher, by its corner.
        finger.click(LEFT + 10.5F, TOP + 44.9F);
        assertNull(look.dial.color);
        finger.click(Canvas.MIDDLE - 11, TOP + 66.5F);
        look.dial.glass = 0.61F;
        look.dial.cut = Figures.Cut.REGULAR;
        look.dial.thick = 0.7F;
        LockEditTest.look(finger, 300);
        finger.drag(Canvas.RIGHT - 5, Canvas.Y + 38, Canvas.RIGHT - 5, Canvas.Y + 38 + 16, 0);
        assertEquals(2, look.dial.high, 0.15F);
        LockEditTest.look(finger, 400);
        shots.take("higher");
        shots.large("higher");

        // The widgets go down to the buttons, and out of the way of the sheet.
        finger.click(LEFT + Canvas.WIDTH - 6.8F, TOP + 6.6F);
        assertTrue(look.dial.low);
        LockEditTest.look(finger, 600);
        shots.take("widgets below");
        finger.click(Canvas.MIDDLE, 75);
        LockEditTest.look(finger, 700);
        shots.take("all of it");
        finger.click(Canvas.MIDDLE, 30);
        LockEditTest.look(finger, 600);

        finger.click(LEFT + 8, TOP + 6.6F);
        LockEditTest.look(finger, 400);
        shots.take("numbers");
        finger.click(LEFT + 20, TOP + 10 + 8.6F * 1.5F);
        assertEquals(Figures.Script.ARABIC, look.dial.script);
        LockEditTest.look(finger, 400);
        shots.take("arabic");
        look.dial.script = Figures.Script.DEVANAGARI;
        look.dial.cut = Figures.Cut.ROUND;
        LockEditTest.look(finger, 300);
        shots.take("devanagari");
        look.dial.script = Figures.Script.LATIN;

        // Any color, from the last one of the row.
        finger.scroll(Canvas.MIDDLE, TOP + 44.9F, -20);
        LockEditTest.look(finger, 300);
        finger.click(LEFT + Canvas.WIDTH - 10.5F, TOP + 44.9F);
        LockEditTest.look(finger, 400);
        finger.click(Canvas.MIDDLE + 2, TOP + 12.4F + 5.2F * 6.5F);
        assertEquals(0xFF, look.dial.color >>> 24);
        for (int one : ClockSheet.ALL) assertNotEquals(one, look.dial.color);
        LockEditTest.look(finger, 300);
        shots.take("any color");
        shots.large("any color");
        finger.key(GLFW.GLFW_KEY_ESCAPE);
        LockEditTest.look(finger, 400);
        shots.take("that one");
        finger.key(GLFW.GLFW_KEY_ESCAPE);
        LockEditTest.look(finger, 500);
        finger.click(Canvas.RIGHT - 13, Canvas.Y + 6);
        LockEditTest.look(finger, 700);
        assertFalse(phone.front.editing());
        shots.take("in use");
        finger.key(GLFW.GLFW_KEY_ENTER);
        phone.open(App.SETTINGS);
        phone.page().start("wallpaper");
        LockEditTest.look(finger, 700);
        shots.take("settings");
        shots.close();
    }

    /** On something bright, on a phone with a button below the glass, and on one that's open. */
    @Test
    void places() throws Exception {
        Shots shots = new Shots("timeplaces");
        shots.wide = 480;
        shots.across = 4;
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Look look = phone.look();
        look.widgets = new ArrayList<>(List.of(LockWidget.EVENT, LockWidget.FORECAST));
        for (String wall : new String[]{"pearl", "goldenforest"}) {
            phone.settings.wallpaper(Wallpaper.of(wall));
            for (boolean solid : new boolean[]{false, true}) {
                look.dial = new Dial();
                look.dial.solid = solid;
                sheet(phone, finger);
                shots.take(wall + (solid ? " solid" : " glass"));
                phone.front.rest();
            }
        }
        for (Handset what : new Handset[]{Handset.SIX_S, Handset.AIR, Handset.DUO, Handset.DUO}) {
            boolean opened = what == Handset.DUO && look.handset == Handset.DUO;
            look.handset = what;
            if (opened) phone.fold();
            look.dial = new Dial();
            look.dial.high = 1.6F;
            phone.settings.wallpaper(Wallpaper.of("bluesteps"));
            sheet(phone, finger);
            shots.take(what.title + (opened ? " open" : ""));
            if (opened) shots.large("open");
            phone.front.rest();
        }
        shots.close();
    }

    private static void sheet(Phone phone, Finger finger) throws Exception {
        finger.lock();
        LockEditTest.look(finger, 900);
        phone.front.edit();
        LockEditTest.look(finger, 500);
        finger.click(Canvas.MIDDLE, 30);
        LockEditTest.look(finger, 700);
    }

    /** What was chosen before there was all of this is still what it was. */
    @Test
    void before() {
        Look old = new Gson().fromJson("{\"font\":1,\"color\":-1,\"posters\":[{\"font\":5,\"color\":-22616,\"widgets\":[]},{}]}", Look.class).mended();
        assertEquals(Figures.Cut.REGULAR, old.dial.cut);
        assertEquals(0.25F, old.dial.thick, 0.001F);
        assertNull(old.dial.color);
        assertEquals(Figures.Cut.SLAB, old.posters.getFirst().dial.cut);
        assertEquals(-22616, old.posters.getFirst().dial.color);
        assertEquals(new Dial(), old.posters.get(1).dial);
        // And it's the same again when it comes back from the file.
        Look again = new Gson().fromJson(new Gson().toJson(old), Look.class).mended();
        assertEquals(old.dial, again.dial);
        assertEquals(old.posters, again.posters);
        // Anything can be in there.
        Dial broken = new Gson().fromJson("{\"cut\":\"TALL\",\"script\":\"ARABIC\",\"thick\":9,\"high\":-3,\"glass\":-1,\"color\":255}", Dial.class).mended();
        assertEquals(Figures.Cut.REGULAR, broken.cut);
        assertEquals(1, broken.thick);
        assertEquals(1, broken.high);
        assertEquals(0xFF0000FF, broken.color);
    }
}
