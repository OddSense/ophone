package com.studiobing.ophone;

import net.minecraft.client.gui.Click;
import net.minecraft.client.input.MouseInput;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Both mouse buttons at once take a picture of the screen. */
class SnapsTest {
    private Phone phone;
    private Finger finger;

    private int all() {
        return phone.photos.pictures().size();
    }

    /** @param apart how long after the first button the second one comes, in milliseconds */
    private void both(double x, double y, boolean leftFirst, int apart) throws Exception {
        int[] buttons = leftFirst ? new int[]{GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_MOUSE_BUTTON_RIGHT} : new int[]{GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_MOUSE_BUTTON_LEFT};
        finger.button(x, y, buttons[0], true);
        long from = System.currentTimeMillis();
        while (System.currentTimeMillis() - from < apart) Thread.sleep(1);
        finger.button(x, y, buttons[1], true);
        finger.button(x, y, buttons[0], false);
        finger.button(x, y, buttons[1], false);
        finger.pause(60);
    }

    @Test
    void takes() throws Exception {
        Shots shots = new Shots("snaps");
        phone = shots.phone;
        finger = shots.finger;
        phone.open(App.CONTACTS);
        phone.photos.refresh();
        finger.pause(700);
        phone.open(App.NOTES);
        finger.pause(700);
        int before = all();
        both(40, 90, true, 20);
        shots.take("flash");
        finger.pause(250);
        shots.take("lands");
        finger.until("saved", 6, () -> all() == before + 1);
        assertEquals(App.NOTES, finger.app(), "nothing else happens");
        shots.take("waits");
        shots.large("screenshot");
        Path newest = phone.photos.pictures().getFirst();
        BufferedImage image = javax.imageio.ImageIO.read(newest.toFile());
        assertEquals(Snaps.WIDE, image.getWidth());
        assertEquals(Snaps.HIGH, image.getHeight());
        assertEquals(255, image.getRGB(3, 3) >>> 24);
        java.nio.file.Files.copy(newest, Path.of(System.getProperty("pictures", System.getProperty("java.io.tmpdir")), "snaps-saved.png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        assertTrue(phone.photos.facts.of(newest).screen);

        // A press opens it.
        finger.click(Canvas.X + 10, Canvas.BOTTOM - 20);
        finger.pause(700);
        assertEquals(App.PHOTOS, finger.app());
        shots.take("opened");

        // The other button first, and nothing goes back.
        phone.home();
        phone.open(App.NOTES);
        finger.pause(600);
        both(40, 90, false, 40);
        finger.until("another one", 6, () -> all() == before + 2);
        assertEquals(App.NOTES, finger.app());
        finger.pause(500);
        // To the left it goes away.
        assertTrue(phone.snaps.has(Canvas.X + 10, Canvas.BOTTOM - 20));
        finger.drag(Canvas.X + 14, Canvas.BOTTOM - 20, Canvas.X + 2, Canvas.BOTTOM - 20, 0);
        assertFalse(phone.snaps.has(Canvas.X + 10, Canvas.BOTTOM - 20));
        finger.pause(300);
        assertEquals(App.NOTES, finger.app());

        // On the home screen and on the lock screen, where it's just as easy to press something by accident.
        phone.home();
        finger.pause(600);
        both(Canvas.X + 12, 40, true, 60);
        finger.until("home", 6, () -> all() == before + 3);
        assertNull(phone.page());
        finger.lock();
        finger.pause(400);
        both(Canvas.X + 13, 142, true, 60);
        finger.until("locked", 6, () -> all() == before + 4);
        assertTrue(phone.locked() && !phone.look().flashlight);
        finger.pause(500);
        shots.take("locked");

        // The right one alone still goes back, also when it stays down.
        finger.close();
        phone.home();
        phone.open(App.NOTES);
        finger.pause(500);
        finger.button(40, 90, GLFW.GLFW_MOUSE_BUTTON_RIGHT, true);
        assertEquals(App.NOTES, finger.app());
        finger.pause(200);
        finger.screens();
        assertNull(phone.page());
        finger.button(40, 90, GLFW.GLFW_MOUSE_BUTTON_RIGHT, false);

        // Long after the left one it's a press of its own.
        phone.open(App.NOTES);
        finger.pause(500);
        both(40, 90, true, 400);
        finger.pause(300);
        assertEquals(before + 4, all());

        // And not at all when it's off.
        phone.open(App.SETTINGS);
        finger.pause(400);
        phone.look().snaps = false;
        both(40, 60, true, 10);
        finger.pause(300);
        assertEquals(before + 4, all());
        phone.look().snaps = true;
        shots.close();
    }

    /** Where the phone is at the side, and how large. */
    @Test
    void places() throws Exception {
        Shots shots = new Shots("hand");
        phone = shots.phone;
        finger = shots.finger;
        Look look = phone.look();
        for (boolean dark : new boolean[]{true, false}) {
            look.dark = dark;
            phone.open(App.SETTINGS);
            finger.pause(400);
            finger.drag(40, 120, 40, 60, 0);
            shots.take("settings");
            phone.home();
            phone.open(App.SETTINGS, "hand");
            finger.pause(500);
            shots.take("usual");
            if (dark) shots.large("usual");
            float wide = Rows.WIDE, top = Canvas.LIST + 3;
            // Up and to the other side.
            finger.pull(Rows.LEFT + wide * 0.2, top + 24, Rows.LEFT + wide * 0.75, top + 14);
            shots.take("moves");
            finger.release(Rows.LEFT + wide * 0.75, top + 14);
            assertTrue(look.sideX > 0.8 && look.sideY < -0.1, look.sideX + " " + look.sideY);
            // Smaller.
            finger.drag(Rows.LEFT + 11.4F + (wide - 25) / 2, sizeAt(top, wide), Rows.LEFT + 11.4F + (wide - 25) * 0.2F, sizeAt(top, wide), 0);
            finger.pause(200);
            assertTrue(look.sideSize < 0.8, "size " + look.sideSize);
            shots.take("smaller");
            if (dark) shots.large("moved");
            look.mended();
            finger.click(40, sizeAt(top, wide) + Rows.ROW + 5);
            assertTrue(look.sideX == 0 && look.sideY == 0 && look.sideSize == 1, look.sideX + " " + look.sideY + " " + look.sideSize);
            finger.pause(200);
            shots.take("reset");
            phone.open(App.SETTINGS, "capture");
            finger.pause(500);
            shots.take("screen capture");
        }
        shots.close();
    }

    private static float sizeAt(float top, float wide) {
        // Below the picture of the window there's one line of small words, and then the row.
        return top + wide * Finger.HEIGHT / Finger.WIDTH + 5 + 6.4F + Rows.ROW / 2F;
    }

    /** Never outside of the window, wherever it's put. */
    @Test
    void fits() {
        Look look = new Look();
        assertEquals(Pose.hand(1920, 1080, -1), Pose.hand(1920, 1080, -1, look, false));
        assertEquals(Pose.handWide(1920, 1080, 1), Pose.hand(1920, 1080, 1, look, true));
        java.util.Random random = new java.util.Random(5);
        for (int i = 0; i < 4000; i++) {
            look.sideX = random.nextFloat() * 6 - 3;
            look.sideY = random.nextFloat() * 4 - 2;
            look.sideSize = Look.SMALLEST + random.nextFloat() * (Look.LARGEST - Look.SMALLEST);
            int width = 640 + random.nextInt(3000), height = 400 + random.nextInt(1800), side = random.nextBoolean() ? 1 : -1;
            boolean flat = random.nextInt(4) == 0;
            Pose pose = Pose.hand(width, height, side, look, flat);
            assertTrue(pose.x() > 0 && pose.x() < width && pose.y() > 0 && pose.y() < height);
            var middle = pose.show(pose.turn(), Pose.WIDTH / 2F, Pose.HEIGHT / 2F, 0);
            assertEquals(pose.x(), middle.x, 0.5);
            if (flat || height < pose.scale() * Pose.HEIGHT * 1.1 || width < pose.scale() * Pose.WIDTH * 1.2) continue;
            for (int corner = 0; corner < 4; corner++) {
                var at = pose.show(pose.turn(), corner % 2 * Pose.WIDTH, corner / 2 * Pose.HEIGHT, 0);
                float room = pose.scale() * 8;
                assertTrue(at.x > -room && at.x < width + room && at.y > -room && at.y < height + room, width + "x" + height + " " + pose + " " + at);
            }
        }
        for (int i = 0; i <= 20; i++) {
            HandView.size(look, i / 20F);
            assertEquals(i / 20F, HandView.part(look), 0.03);
        }
    }
}
