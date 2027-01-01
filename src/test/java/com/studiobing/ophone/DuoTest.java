package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** What was wrong on the iPhone that opens once, although it was right on all the others. */
class DuoTest {
    private static int color(BufferedImage image, double x, double y) {
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        Vector2f at = pose.show(pose.turn(), (float) x, (float) y, 0);
        return image.getRGB(Math.round(at.x), Math.round(at.y)) & 0xFFFFFF;
    }

    /** The library has more photos in a row on a wide screen, so there are more to be drawn. */
    @Test
    void library() throws Exception {
        Shots s = new Shots("duo-library");
        Path folder = s.phone.photos.all().isEmpty() ? s.folder.resolve("photos") : s.phone.photos.all().getFirst().getParent();
        BufferedImage red = new BufferedImage(60, 80, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 60; x++) for (int y = 0; y < 80; y++) red.setRGB(x, y, 0xE02020);
        for (int i = 10; i < 58; i++) javax.imageio.ImageIO.write(red, "png", folder.resolve("2026-12-28_12.00." + i + ".png").toFile());
        s.phone.photos.refresh();
        s.phone.become(Handset.DUO);
        s.phone.look().opened = true;
        s.finger.pause(300);
        s.phone.open(App.PHOTOS);
        s.finger.until("the photos are there", 10, () -> s.phone.photos.all().size() >= 48);
        s.finger.pause(1500);
        BufferedImage image = s.finger.draw("library");
        // Everything between the buttons at the top and those at the bottom is full of them.
        for (float x = Canvas.X + 6; x < Canvas.RIGHT - 40; x += 23) assertEquals(0xE0, color(image, x, 75) >> 16, 6, "a photo at " + x);
        s.close();
    }

    /** A field that's made on one glass and used on another one. */
    @Test
    void field() throws Exception {
        Studio.open();
        Draft draft = new Draft(1000, false);
        var rows = Draft.class.getDeclaredMethod("rows");
        rows.setAccessible(true);
        String text = "so many words ".repeat(30).strip();
        draft.field.set(text, true);
        for (int width : new int[]{72, 108, 220, 90, 110, 72}) {
            Canvas.narrow(width, 0, 0, () -> {
                try {
                    float room = Canvas.WIDTH - 6 - 8, most = 0;
                    for (Object row : (List<?>) rows.invoke(draft)) {
                        int[] part = (int[]) row;
                        most = Math.max(most, Letters.REGULAR.width(text.substring(part[0], part[1]).strip()) * 0.46F);
                    }
                    assertTrue(most < room && most > room * 0.5F, "the lines are " + most + " wide on " + Canvas.WIDTH);
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    /** The colors of a page go on next to it, without a line between them. */
    @Test
    void strip() throws Exception {
        Shots s = new Shots("duo-strip");
        s.phone.become(Handset.DUO);
        s.finger.pause(300);
        for (boolean dark : new boolean[]{false, true}) {
            s.phone.look().dark = dark;
            s.phone.open(App.CONTACTS);
            s.finger.pause(700);
            seamless(s.finger.draw("list-" + dark));
            // The first row is the player's own card.
            s.finger.click(30, Canvas.LARGE + 6);
            s.finger.pause(700);
            BufferedImage card = s.finger.draw("card-" + dark);
            seamless(card);
            assertNotEquals(color(card, Canvas.X + 5, 14), color(card, Canvas.X + 5, 150), "it's a card with a color");
            s.phone.home();
            s.finger.pause(500);
        }
        s.close();
    }

    private static void seamless(BufferedImage image) {
        float edge = Canvas.RIGHT - Pane.RAIL;
        for (float y = 70; y < 150; y += 7) {
            int before = color(image, edge - 1.2F, y);
            for (float x = edge - 1; x < edge + 1.2F; x += 0.1F) {
                int now = color(image, x, y);
                for (int shift = 0; shift < 24; shift += 8) assertEquals(before >> shift & 255, now >> shift & 255, 3, "a line at " + x + ", " + y);
            }
        }
    }

    /** Nothing that comes up for a moment is on the camera or the clock. */
    @Test
    void cards() throws Exception {
        Studio.open();
        for (Handset what : Handset.values()) {
            Canvas.size(what.size.glass(), what.size.round(), what.size.near());
            float right = Shade.CARD_X + Shade.CARD_WIDE;
            assertTrue(right <= Canvas.RIGHT - 2, what + "");
            if (what.front == Handset.Front.HOLE) assertTrue(right < Canvas.RIGHT - Pane.RAIL, "next to the strip");
        }
        Canvas.size(Handset.PRO_16.size.glass(), Handset.PRO_16.size.round(), Handset.PRO_16.size.near());
    }
}
