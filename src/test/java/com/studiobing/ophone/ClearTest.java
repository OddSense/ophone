package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Glass everywhere: letters and buttons that show what's behind them, and the controls that come down as a whole. */
class ClearTest {
    @Test
    void pages() throws Exception {
        for (boolean dark : new boolean[]{true, false}) {
            Shots shots = new Shots(dark ? "clear-dark" : "clear-light");
            Phone phone = shots.phone;
            phone.dark(dark);
            shots.news();
            shots.finger.pause(700);
            shots.take("home");
            shots.finger.lock();
            shots.take("lock");
            phone.unlock();
            shots.finger.pause(400);
            for (App app : new App[]{App.CONTACTS, App.PHOTOS, App.JUKEBOX, App.NOTES, App.CALLS, App.STORE, App.MAPS, App.MESSAGES, App.CLOCK, App.CALENDAR}) {
                phone.open(app);
                shots.finger.pause(700);
                shots.take(app.id);
            }
            phone.contact("Me");
            shots.finger.pause(700);
            shots.take("contact");
            shots.close();
        }
    }

    @Test
    void controls() throws Exception {
        Shots shots = new Shots("pulled");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        phone.look().controls = Look.usual();
        for (int i = 0; i < 2; i++) {
            if (i == 1) phone.open(App.MAPS);
            finger.pause(600);
            for (float to : new float[]{40, 85, 130}) {
                finger.pull(Canvas.RIGHT - 8, 8, Canvas.RIGHT - 9, to);
                assertTrue(phone.shade.pull.held);
                // Right under the finger, and never above the phone.
                assertEquals((to - Canvas.Y) / Canvas.HEIGHT, phone.shade.pull.part, 0.01);
                shots.take("down to " + (int) to);
                finger.release(Canvas.RIGHT - 9, to);
                finger.pause(500);
                if (phone.shade.over != Shade.Over.NONE) {
                    shots.take("open");
                    phone.back();
                    finger.pause(600);
                }
                assertFalse(phone.shade.pull.part > 0);
            }
        }
        shots.large("whole");
        shots.close();
    }
}
