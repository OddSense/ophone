package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The flashlight that comes out of the island. */
class TorchTest {
    /** Where its picture is. */
    private static final float TOP = Canvas.Y + 2.6F, LAMP = TOP + 48;

    @Test
    void comes() throws Exception {
        Shots shots = new Shots("torch");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Look look = phone.look();
        finger.lock();
        finger.pause(300);
        finger.click(Canvas.X + 13, 142);
        assertTrue(look.flashlight && phone.island.isOpen());
        finger.pause(600);
        shots.take("from the lock screen");
        shots.large("usual");

        // Stronger and wider, only as far as it goes.
        finger.pull(Canvas.MIDDLE, TOP + 30, Canvas.MIDDLE + 30, TOP + 6);
        finger.pause(300);
        shots.take("all of it");
        assertEquals(1, look.lightPower, 0.001);
        assertEquals(1, look.lightWidth, 0.001);
        finger.release(Canvas.MIDDLE + 30, TOP + 6);
        assertTrue(phone.island.isOpen() && look.flashlight, "that wasn't a press");
        finger.drag(Canvas.MIDDLE, TOP + 10, Canvas.MIDDLE, TOP + 60, 0);
        finger.pause(300);
        assertEquals(0, look.lightPower, 0.001);
        shots.take("weak and wide");
        finger.drag(Canvas.MIDDLE + 20, TOP + 30, Canvas.MIDDLE - 20, TOP + 24, 0);
        finger.pause(300);
        assertEquals(0, look.lightWidth, 0.001);
        assertEquals(6 / 17F, look.lightPower, 0.08);
        shots.take("narrow");
        // The four that there are pictures of.
        for (float[] one : new float[][]{{0.82F, 0.995F}, {1, 0.243F}, {0.34F, 0}, {0, 1}}) {
            look.lightPower = one[0];
            look.lightWidth = one[1];
            finger.pause(400);
            shots.large("like " + Math.round(one[0] * 100) + " " + Math.round(one[1] * 100));
        }
        look.lightPower = 0.75F;
        look.lightWidth = 0.6F;

        // Off and on again. Taking all the pictures could have lasted longer than it stays.
        phone.flashlight(false);
        phone.flashlight(true);
        finger.pause(500);
        finger.click(Canvas.MIDDLE, LAMP);
        assertFalse(look.flashlight);
        finger.pause(300);
        assertTrue(phone.island.isOpen());
        shots.take("off");
        phone.flashlight(true);
        phone.flashlight(false);
        finger.pause(100);
        phone.flashlight(true);
        finger.pause(400);
        finger.click(Canvas.MIDDLE, LAMP);
        shots.large("off");
        phone.flashlight(true);
        finger.pause(400);
        finger.click(Canvas.MIDDLE, LAMP);
        finger.pause(200);
        finger.click(Canvas.MIDDLE, LAMP);
        assertTrue(look.flashlight && phone.island.isOpen());
        finger.pause(300);
        shots.take("on again");

        // Left alone, it goes back in, and a press on what's left brings it back.
        finger.drag(Canvas.MIDDLE, 130, Canvas.MIDDLE, 130.2, 0);
        finger.until("it goes back in", 7, () -> !phone.island.isOpen());
        // Enough pictures for it to come to rest, however long each of them takes.
        for (int i = 0; i < 14; i++) finger.pause(40);
        assertTrue(look.flashlight);
        shots.take("small");
        finger.click(Canvas.MIDDLE, Canvas.Y + 6);
        assertTrue(look.flashlight && phone.island.isOpen());
        finger.pause(500);

        // Next to it everything can still be used.
        finger.click(Canvas.X + 13, 142);
        assertFalse(look.flashlight || phone.island.isOpen(), "off with one press");
        finger.pause(600);
        shots.take("gone");

        // Turned off in there, it leaves by itself.
        finger.click(Canvas.X + 13, 142);
        finger.pause(500);
        finger.click(Canvas.MIDDLE, LAMP);
        finger.until("gone too", 3, () -> !phone.island.isOpen());
        assertFalse(look.flashlight);

        // On the home screen and over the controls.
        finger.close();
        phone.home();
        phone.flashlight(true);
        finger.pause(600);
        look.dark = false;
        shots.take("on the home screen");
        shots.large("home");
        phone.shade.open(Shade.Over.CONTROLS);
        finger.pause(500);
        shots.take("over the controls");
        phone.shade.over = Shade.Over.NONE;

        // The camera has its own use for it.
        phone.flashlight(false);
        phone.island.shut();
        phone.lamp(true);
        finger.pause(300);
        assertTrue(look.flashlight);
        assertFalse(phone.island.isOpen());
        phone.lamp(false);
        assertFalse(look.flashlight);

        // Kept, but never something that can't be.
        look.lightWidth = Float.NaN;
        look.lightPower = 7;
        look.mended();
        assertEquals(0.6F, look.lightWidth);
        assertEquals(1, look.lightPower);
        shots.close();

        try (NativeImage image = new NativeImage(131, 186, false)) {
            long start = System.nanoTime();
            for (int i = 0; i < 60; i++) Torch.light(image, i / 60F, 2.4F + i * 0.69F, 1);
            System.out.printf("LIVE one picture of its light: %.2f ms%n", (System.nanoTime() - start) / 1e6 / 60);
        }
    }
}
