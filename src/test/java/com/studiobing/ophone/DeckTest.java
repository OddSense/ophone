package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The list of open apps: each one with the last thing it has shown, pushed along, flicked away, and opened again. */
class DeckTest {
    private static void list(Finger finger) throws Exception {
        finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 2, Canvas.MIDDLE, 118, 250);
        finger.pause(450);
    }

    /** How different two pictures are where the phone is, from 0 to 255. */
    private static double differs(BufferedImage a, BufferedImage b) {
        double sum = 0;
        int count = 0;
        for (int x = a.getWidth() * 2 / 5; x < a.getWidth() * 3 / 5; x += 6) for (int y = a.getHeight() / 5; y < a.getHeight() * 4 / 5; y += 6, count++) {
            int p = a.getRGB(x, y), q = b.getRGB(x, y);
            for (int shift = 0; shift < 24; shift += 8) sum += Math.abs((p >> shift & 255) - (q >> shift & 255)) / 3.0;
        }
        return sum / count;
    }

    @Test
    void cards() throws Exception {
        Shots shots = new Shots("deck");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        phone.dark(true);
        for (App app : List.of(App.CALCULATOR, App.PHOTOS, App.MAPS, App.SETTINGS)) {
            phone.open(app);
            finger.pause(600);
            phone.photos.refresh();
            finger.pause(300);
        }
        for (App app : List.of(App.CALCULATOR, App.PHOTOS, App.MAPS)) assertNotNull(phone.stills.of(app), "what " + app + " has shown last");
        list(finger);
        assertEquals(List.of(App.SETTINGS, App.MAPS, App.PHOTOS, App.CALCULATOR), phone.recents());
        shots.take("the last one in front");

        // Along: it follows, and comes to rest with one in the middle.
        finger.press(Canvas.MIDDLE, 90);
        finger.move(Canvas.MIDDLE, 90, Canvas.MIDDLE + 22, 90, 8);
        shots.take("on the way");
        finger.pause(250);
        finger.release(Canvas.MIDDLE + 22, 90);
        finger.pause(500);
        shots.take("let go");
        assertEquals(4, phone.recents().size());
        finger.drag(Canvas.MIDDLE - 10, 90, Canvas.MIDDLE + 20, 90, 0);
        finger.pause(600);
        shots.take("a flick further");

        // Only a little up: it comes back.
        finger.press(Canvas.MIDDLE, 90);
        finger.move(Canvas.MIDDLE, 90, Canvas.MIDDLE, 72, 8);
        shots.take("a little up");
        finger.pause(200);
        finger.release(Canvas.MIDDLE, 72);
        finger.pause(500);
        assertEquals(4, phone.recents().size(), "that's not far enough");

        // And away: it goes on by itself, while the next one comes.
        int middle = Math.round((float) LibraryTest.get(phone.shade.deck, "aim"));
        assertTrue(middle > 0, "the flick went on to an older one");
        App front = phone.recents().get(middle);
        finger.press(Canvas.MIDDLE, 90);
        finger.move(Canvas.MIDDLE, 90, Canvas.MIDDLE, 55, 5);
        finger.release(Canvas.MIDDLE, 55);
        finger.draw("flies");
        assertEquals(3, phone.recents().size());
        assertTrue(!phone.recents().contains(front));
        shots.take("away it goes");
        finger.pause(600);
        shots.take("and the next one's there");
        assertNull(phone.stills.of(front));

        // An older one opens out of its card, with nothing that jumps.
        finger.click(Canvas.MIDDLE, 90);
        // Right away, as on a busy computer a single picture takes longer than all of it.
        float size = phone.card.size;
        assertEquals(Shade.Over.NONE, phone.shade.over, "the card opens");
        App opened = finger.app();
        BufferedImage first = finger.draw(null);
        finger.pause(16);
        assertTrue(size < 0.95F, "out of the card, " + size);
        shots.take("opens " + opened);
        finger.pause(700);
        assertTrue(phone.card.isWhole());
        shots.take("open");
        assertTrue(differs(first, finger.draw(null)) > 2);

        // All of them away, the open one too: then there's only the home screen.
        list(finger);
        assertEquals(opened, phone.recents().getFirst());
        for (int i = 3; i > 0; i--) {
            assertEquals(i, phone.recents().size());
            finger.drag(Canvas.MIDDLE, 100, Canvas.MIDDLE, 40, 0);
            if (i == 3) shots.take("the open one");
            finger.pause(550);
        }
        assertEquals(List.of(), phone.recents());
        assertEquals(Shade.Over.NONE, phone.shade.over, "home by itself");
        assertNull(finger.app());
        shots.take("home");
        finger.drag(Canvas.MIDDLE, Canvas.BOTTOM - 2, Canvas.MIDDLE, 118, 250);
        finger.pause(400);
        assertEquals(Shade.Over.APPS, phone.shade.over);
        shots.take("none are open");
        finger.click(Canvas.MIDDLE, 40);
        shots.take("on the way home");
        finger.pause(400);
        assertEquals(Shade.Over.NONE, phone.shade.over);
        shots.close();
    }
}
