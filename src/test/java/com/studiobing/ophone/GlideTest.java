package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Along the very bottom to the app that was used before, and back. */
class GlideTest {
    private static final float LINE = Canvas.BOTTOM - 2;

    private static void swipe(Finger finger, float right, int rest) throws Exception {
        float from = Canvas.MIDDLE - right / 2;
        finger.press(from, LINE);
        finger.move(from, LINE, from + right, LINE, 6);
        if (rest > 0) finger.pause(rest);
        finger.release(from + right, LINE);
    }

    @Test
    void along() throws Exception {
        Shots shots = new Shots("glide");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        for (App app : List.of(App.CALCULATOR, App.NOTES, App.SETTINGS, App.MAPS)) {
            phone.open(app);
            finger.pause(500);
        }

        // It follows the finger, with the one before next to it.
        finger.press(Canvas.MIDDLE - 20, LINE);
        finger.move(Canvas.MIDDLE - 20, LINE, Canvas.MIDDLE + 18, LINE, 8);
        finger.pause(200);
        assertTrue(phone.glide.held());
        assertTrue(phone.card.isWhole(), "it's not on its way home");
        shots.take("on the way");
        shots.large("on the way");
        finger.release(Canvas.MIDDLE + 18, LINE);
        assertEquals(App.SETTINGS, finger.app(), "more than a third is far enough");
        finger.pause(60);
        shots.take("comes to rest");
        finger.pause(700);
        assertFalse(phone.glide.shows());
        shots.take("the one before");

        // Right after that it goes further back, and not to and fro.
        swipe(finger, 26, 0);
        assertEquals(App.NOTES, finger.app());
        // Without waiting until it has come to rest.
        swipe(finger, 26, 0);
        assertEquals(App.CALCULATOR, finger.app());
        finger.pause(600);
        swipe(finger, 26, 0);
        assertEquals(App.CALCULATOR, finger.app(), "that's the oldest one");
        finger.pause(600);
        assertFalse(phone.glide.shows());
        swipe(finger, -26, 0);
        assertEquals(App.NOTES, finger.app(), "and back the other way");
        finger.pause(600);

        // Only a little doesn't change anything.
        swipe(finger, 14, 250);
        assertEquals(App.NOTES, finger.app());
        finger.pause(600);
        assertFalse(phone.glide.shows());

        // Whoever uses the app has that one as the last one from then on.
        finger.click(Canvas.MIDDLE, 90);
        finger.pause(300);
        phone.open(App.NOTES);
        finger.pause(300);
        assertEquals(App.NOTES, phone.recents().getFirst());
        App before = phone.recents().get(1);
        swipe(finger, -26, 0);
        assertEquals(App.NOTES, finger.app(), "there's nothing newer");
        finger.pause(600);
        swipe(finger, 26, 0);
        assertEquals(before, finger.app());
        finger.pause(600);

        // Up still goes home, also when the finger went to the side first.
        finger.press(Canvas.MIDDLE - 10, LINE);
        finger.move(Canvas.MIDDLE - 10, LINE, Canvas.MIDDLE, LINE, 4);
        assertTrue(phone.glide.held());
        finger.move(Canvas.MIDDLE, LINE, Canvas.MIDDLE + 4, 90, 8);
        assertFalse(phone.glide.held());
        shots.take("up after all");
        // Without resting there, which would open the app switcher.
        finger.move(Canvas.MIDDLE + 4, 90, Canvas.MIDDLE + 4, 60, 4);
        finger.release(Canvas.MIDDLE + 4, 60);
        finger.pause(700);
        assertNull(finger.app());

        // From the home screen it comes back in.
        swipe(finger, 34, 0);
        assertEquals(before, finger.app());
        finger.pause(60);
        shots.take("from home");
        finger.pause(700);

        // One that was closed for good is left out.
        App gone = phone.recents().get(1), next = phone.recents().get(2);
        finger.click(Canvas.MIDDLE, 60);
        phone.end(gone);
        finger.pause(300);
        App open = finger.app();
        swipe(finger, 26, 0);
        assertNotEquals(gone, finger.app());
        assertTrue(finger.app() == next || open != before);
        finger.pause(600);
        shots.close();
    }
}
