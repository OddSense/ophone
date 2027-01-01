package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Action button: what it does when it's held, and where that's chosen. */
class ActTest {
    private static float[] key() {
        Handset.Key key = Handset.PRO_16.action();
        return new float[]{Pose.LEFT - 1, key.from() + key.length() / 2};
    }

    /** Time goes by with the finger on it. */
    private static void held(Finger finger, int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        finger.until("the key is held", 30, () -> {
            finger.screens();
            return System.nanoTime() > end;
        });
    }

    private static void hold(Finger finger, int long_) throws Exception {
        float[] at = key();
        finger.press(at[0], at[1]);
        held(finger, long_);
        finger.release(at[0], at[1]);
        finger.pause(150);
    }

    /** Only the newest ones have it, and the others keep their switch. */
    @Test
    void which() {
        List<Handset> with = new ArrayList<>();
        for (Handset what : Handset.LIST) if (what.action() != null) with.add(what);
        assertEquals(List.of(Handset.PRO_16, Handset.SEVENTEEN, Handset.PRO_17, Handset.AIR).size(), with.size());
        assertTrue(with.containsAll(List.of(Handset.PRO_16, Handset.SEVENTEEN, Handset.PRO_17, Handset.AIR)));
        for (Handset what : Handset.LIST) {
            boolean mute = false;
            for (Handset.Key key : what.keys(false)) mute |= key.press() == Handset.Press.MUTE;
            assertFalse(mute && what.action() != null, what + " has both");
        }
    }

    @Test
    void holds() throws Exception {
        Shots shots = new Shots("act");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Look look = phone.look();
        look.handset = Handset.PRO_16;
        finger.pause(300);
        assertEquals(Act.SILENT, look.act, "that's what it does on a new one");

        // Only a click changes nothing.
        boolean quiet = phone.settings.muted();
        hold(finger, 90);
        assertEquals(quiet, phone.settings.muted());
        shots.take("only a click");
        finger.pause(2600);

        float[] at = key();
        finger.press(at[0], at[1]);
        held(finger, 200);
        assertEquals(quiet, phone.settings.muted(), "not yet");
        finger.draw("while it's held");
        held(finger, 400);
        assertNotEquals(quiet, phone.settings.muted());
        shots.take("done");
        // And only once, however long it's held.
        held(finger, 1200);
        assertNotEquals(quiet, phone.settings.muted());
        finger.release(at[0], at[1]);
        finger.pause(300);
        assertNotEquals(quiet, phone.settings.muted());
        phone.mute();

        look.act = Act.FLASHLIGHT;
        hold(finger, 600);
        assertTrue(look.flashlight);
        hold(finger, 600);
        assertFalse(look.flashlight);
        phone.island.shut();

        look.act = Act.FOCUS;
        hold(finger, 600);
        assertTrue(phone.settings.quiet());
        hold(finger, 600);
        assertFalse(phone.settings.quiet());

        look.act = Act.CAMERA;
        look.actCamera = "video";
        hold(finger, 600);
        assertEquals(App.CAMERA, finger.app());
        phone.home();
        finger.pause(500);

        look.act = Act.APP;
        look.actApp = App.CALCULATOR;
        hold(finger, 600);
        assertEquals(App.CALCULATOR, finger.app());

        // It also works from inside of an app.
        look.act = Act.CONTROL;
        look.actControl = Control.DARK_MODE;
        boolean dark = Canvas.isDark();
        hold(finger, 600);
        finger.pause(300);
        assertNotEquals(dark, Canvas.isDark());
        hold(finger, 600);

        look.act = Act.PIN;
        int pins = phone.places.all().size();
        hold(finger, 600);
        assertEquals(pins + 1, phone.places.all().size());
        shots.take("a pin");

        look.act = Act.MEMO;
        hold(finger, 600);
        assertEquals(App.MEMOS, finger.app());
        phone.home();
        finger.pause(500);

        look.act = Act.NONE;
        hold(finger, 600);
        assertNull(finger.app());

        // What can't be read from the file is what it was at first.
        look.act = null;
        look.actCamera = "nothing like that";
        look.actControl = Control.VOLUME;
        look.actApp = null;
        look.mended();
        assertEquals(Act.SILENT, look.act);
        assertEquals("photo", look.actCamera);
        assertTrue(look.actControl.key());
        assertNotNull(look.actApp);
        shots.close();
    }

    private static float turned(Phone phone) throws Exception {
        var page = SettingsPage.class.getDeclaredField("action");
        page.setAccessible(true);
        var how = ActView.class.getDeclaredField("turned");
        how.setAccessible(true);
        return how.getFloat(page.get(phone.page()));
    }

    @Test
    void page() throws Exception {
        Shots shots = new Shots("actpage");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Look look = phone.look();
        look.handset = Handset.PRO_16;
        phone.open(App.SETTINGS, "action");
        held(finger, 380);
        shots.take("comes in");
        held(finger, 1300);
        assertEquals(0, turned(phone));
        shots.take("silent");
        shots.large("silent");
        // Whenever nobody touches it, it turns, and it comes back for whoever does.
        held(finger, 3000);
        shots.take("on the way");
        held(finger, 4500);
        assertEquals(1, turned(phone));
        shots.take("left alone");
        shots.large("left alone");
        finger.wheel(Canvas.MIDDLE, 100, -1);
        held(finger, 160);
        shots.take("switching");
        held(finger, 1100);
        assertEquals(0, turned(phone));
        assertEquals(Act.FOCUS, look.act);
        shots.take("focus");
        for (Act act : Act.values()) {
            if (act == Act.SILENT || act == Act.FOCUS) continue;
            finger.wheel(Canvas.MIDDLE, 100, -1);
            held(finger, 800);
            assertEquals(act, look.act);
            shots.take(act.name().toLowerCase());
            if (act == Act.FLASHLIGHT || act == Act.APP) shots.large(act.name().toLowerCase());
        }
        // There's nothing after the last one.
        finger.wheel(Canvas.MIDDLE, 100, -1);
        held(finger, 300);
        assertEquals(Act.NONE, look.act);

        // With the finger, and on the way between two of them.
        finger.press(Canvas.MIDDLE, 67);
        finger.move(Canvas.MIDDLE, 67, Canvas.MIDDLE + 16, 67, 6);
        held(finger, 120);
        shots.take("between two");
        finger.move(Canvas.MIDDLE + 16, 67, Canvas.MIDDLE + 31, 67, 6);
        held(finger, 150);
        finger.release(Canvas.MIDDLE + 31, 67);
        held(finger, 700);
        assertEquals(Act.APP, look.act);

        // The picture next to the button goes there with a click.
        finger.click(Canvas.MIDDLE + 25, 67);
        held(finger, 700);
        assertEquals(Act.NONE, look.act);
        finger.click(Canvas.MIDDLE - 25, 67);
        held(finger, 700);
        assertEquals(Act.APP, look.act);

        // One of its choices.
        finger.click(Canvas.MIDDLE, 122.5);
        held(finger, 700);
        shots.take("which app");
        finger.click(Canvas.MIDDLE, 40);
        held(finger, 600);
        look.act = Act.CAMERA;
        again(phone, finger);
        finger.click(Canvas.MIDDLE, 122.5);
        held(finger, 700);
        shots.take("which camera");
        finger.click(Canvas.MIDDLE, 92);
        held(finger, 700);
        assertNotEquals("photo", look.actCamera);
        shots.take("chosen");
        look.act = Act.CONTROL;
        again(phone, finger);
        finger.click(Canvas.MIDDLE, 122.5);
        held(finger, 700);
        shots.take("which control");
        shots.close();
    }

    private static void again(Phone phone, Finger finger) throws Exception {
        phone.home();
        finger.pause(500);
        phone.open(App.SETTINGS, "action");
        held(finger, 1700);
    }

    /** It's the side of the phone it's on, in its own color. */
    @Test
    void models() throws Exception {
        Shots shots = new Shots("actmodels");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Look look = phone.look();
        for (Handset what : List.of(Handset.PRO_16, Handset.SEVENTEEN, Handset.PRO_17, Handset.AIR)) {
            for (Finish finish : new Finish[]{what.sold[0], what.sold[what.sold.length - 1]}) {
                look.handset = what;
                look.shade = finish;
                again(phone, finger);
                shots.take(what.title + " " + finish.title);
                held(finger, 5800);
                shots.take(what.title + " " + finish.title + " turned");
            }
        }
        // Nobody finds it on one that doesn't have the button, not even with a direct way there.
        for (Handset what : Handset.LIST) {
            if (what.action() != null) continue;
            look.handset = what;
            again(phone, finger);
            var part = SettingsPage.class.getDeclaredMethod("part");
            part.setAccessible(true);
            assertNotEquals("ACTION", part.invoke(phone.page()).toString(), what.title);
        }
        shots.close();
    }
}
