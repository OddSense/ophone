package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Several lock screens next to each other, and changing one of them. */
class LockEditTest {
    /** Time goes by while it's looked at. */
    static void look(Finger finger, int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        finger.until("time goes by", 30, () -> {
            finger.screens();
            return System.nanoTime() > end;
        });
    }

    @Test
    void gallery() throws Exception {
        Shots shots = new Shots("lockedit");
        shots.wide = 400;
        shots.across = 5;
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Look look = phone.look();
        look.widgets = new ArrayList<>(List.of(LockWidget.EVENT, LockWidget.FORECAST));
        finger.lock();
        look(finger, 300);
        shots.take("lock");

        // Held for a moment, it's one of several.
        finger.press(Canvas.MIDDLE, 90);
        look(finger, 700);
        finger.release(Canvas.MIDDLE, 90);
        look(finger, 700);
        assertTrue(phone.front.editing());
        assertEquals(1, phone.front.posters.all().size());
        shots.take("held");
        shots.large("held");

        // Customize, then something is changed, and that's taken back.
        finger.click(Canvas.MIDDLE, Canvas.Y + 145);
        look(finger, 180);
        shots.take("on its way");
        look(finger, 600);
        shots.take("customize");
        shots.large("customize");
        finger.click(Canvas.X + 8, Canvas.Y + 136);
        look(finger, 300);
        assertTrue(look.noLeft);
        finger.click(Canvas.MIDDLE, 30);
        look(finger, 600);
        shots.take("clock");
        finger.click(Canvas.X + 14.3F + 17, ClockSheet.TOP + 18.7F);
        look(finger, 200);
        assertEquals(Figures.Cut.ROUND, look.dial.cut);
        finger.click(Canvas.MIDDLE, 70);
        look(finger, 500);
        finger.click(Canvas.MIDDLE, Canvas.Y + 14.5);
        look(finger, 600);
        shots.take("line");
        finger.click(Canvas.MIDDLE, SHEET + 12 + 11.5 + 5);
        look(finger, 200);
        assertEquals(LockLine.WEATHER, look.line);
        finger.click(Canvas.MIDDLE, 70);
        look(finger, 500);
        finger.click(Canvas.RIGHT - 19.5, Canvas.Y + 124);
        look(finger, 400);
        assertTrue(look.deep);
        shots.take("changed");
        finger.click(Canvas.X + 13, Canvas.Y + 6);
        look(finger, 700);
        assertFalse(look.noLeft);
        assertFalse(look.deep);
        assertEquals(Figures.Cut.REGULAR, look.dial.cut);
        assertEquals(LockLine.DATE, look.line);
        shots.take("cancel");

        // Another one.
        finger.click(Canvas.MIDDLE + 25, Canvas.Y + 145);
        look(finger, 700);
        shots.take("new");
        finger.wheel(Canvas.MIDDLE, 120, -2);
        look(finger, 200);
        shots.take("new further down");
        finger.wheel(Canvas.MIDDLE, 120, 5);
        look(finger, 200);
        finger.click(Canvas.X + 12, 60);
        look(finger, 900);
        assertEquals(2, phone.front.posters.all().size());
        assertEquals(1, look.poster);
        assertNotNull(phone.settings.wallpaper());
        assertTrue(look.widgets.isEmpty());
        shots.take("a new one");
        finger.click(Canvas.MIDDLE, 51);
        look(finger, 600);
        finger.click(Canvas.X + 12, 104);
        finger.click(Canvas.X + 28, 104);
        look(finger, 300);
        assertEquals(2, look.widgets.size());
        shots.take("widgets");
        // One of them goes again, with what's on it.
        finger.click(Canvas.MIDDLE + 6, 50);
        look(finger, 300);
        assertEquals(1, look.widgets.size());
        finger.click(Canvas.MIDDLE, 75);
        look(finger, 500);
        finger.click(Canvas.RIGHT - 10.6, Canvas.Y + 124);
        look(finger, 400);
        shots.take("more");
        finger.click(Canvas.MIDDLE, 75);
        look(finger, 300);
        finger.click(Canvas.RIGHT - 13, Canvas.Y + 6);
        look(finger, 700);
        shots.take("two of them");

        // To the first one and back, with the finger.
        finger.drag(Canvas.MIDDLE - 15, 80, Canvas.MIDDLE + 20, 80, 0);
        look(finger, 90);
        shots.take("pushed");
        look(finger, 700);
        shots.take("the first one");
        finger.click(Canvas.MIDDLE, Canvas.Y + 23.5 + 143 * 0.7);
        look(finger, 200);
        assertTrue(phone.front.posters.all().get(0).focus);
        shots.take("with focus");
        assertEquals(1, look.poster, "only looked at");
        finger.click(Canvas.MIDDLE, 80);
        look(finger, 800);
        assertFalse(phone.front.editing());
        assertEquals(0, look.poster);
        assertTrue(phone.settings.quiet());
        assertEquals(List.of(LockWidget.EVENT, LockWidget.FORECAST), look.widgets);
        shots.take("in use");

        // Focus brings its own, and takes it away.
        phone.front.posters.use(1);
        assertFalse(phone.settings.quiet());
        phone.settings.quiet(true);
        phone.front.posters.tick();
        assertEquals(0, look.poster);
        phone.settings.quiet(false);
        phone.front.posters.tick();
        assertEquals(1, look.poster);

        // Pushed up, one can be deleted.
        finger.press(Canvas.MIDDLE, 90);
        look(finger, 700);
        finger.release(Canvas.MIDDLE, 90);
        look(finger, 600);
        finger.drag(Canvas.MIDDLE, 100, Canvas.MIDDLE, 65, 0);
        look(finger, 500);
        shots.take("pushed up");
        finger.click(Canvas.MIDDLE, Canvas.Y + 120);
        look(finger, 500);
        shots.take("sure");
        finger.click(Canvas.MIDDLE + 13, 83);
        look(finger, 700);
        shots.take("deleted");
        assertEquals(1, phone.front.posters.all().size());
        assertEquals(0, look.poster);
        finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        look(finger, 600);
        assertFalse(phone.front.editing());

        // What's in the file can be anything.
        look.posters = new ArrayList<>(java.util.Arrays.asList(null, new Poster()));
        look.posters.get(1).line = null;
        look.posters.get(1).widgets = null;
        look.posters.get(1).left = Control.VOLUME;
        look.poster = 7;
        look.line = null;
        look.mended();
        assertEquals(1, look.posters.size());
        assertEquals(0, look.poster);
        assertEquals(LockLine.DATE, look.line);
        assertEquals(LockLine.DATE, look.posters.getFirst().line);
        assertNull(look.posters.getFirst().left);
        shots.close();
    }

    /** Everything has its place on every phone, also on the ones that are wider or open. */
    @Test
    void models() throws Exception {
        Shots shots = new Shots("lockmodels");
        shots.wide = 400;
        shots.across = 6;
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Look look = phone.look();
        look.widgets = new ArrayList<>(List.of(LockWidget.EVENT, LockWidget.FORECAST));
        for (Handset what : new Handset[]{Handset.ORIGINAL, Handset.SIX_S, Handset.TEN, Handset.AIR, Handset.DUO, Handset.DUO}) {
            boolean opened = what == Handset.DUO && look.handset == Handset.DUO;
            look.handset = what;
            if (opened) phone.fold();
            finger.lock();
            look(finger, 1200);
            String name = what.title + (opened ? " open" : "");
            finger.press(Canvas.MIDDLE, 95);
            look(finger, 700);
            finger.release(Canvas.MIDDLE, 95);
            look(finger, 700);
            assertTrue(phone.front.editing(), name);
            shots.take(name);
            finger.click(Canvas.MIDDLE, Canvas.Y + 145);
            look(finger, 700);
            shots.take(name + " edit");
            finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
            look(finger, 600);
            finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
            look(finger, 600);
            assertFalse(phone.front.editing(), name);
        }
        shots.close();
    }

    private static final float SHEET = 86;
}
