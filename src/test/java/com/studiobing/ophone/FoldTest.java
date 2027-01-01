package com.studiobing.ophone;

import net.minecraft.client.gui.Click;
import net.minecraft.client.input.MouseInput;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/** Opens and closes the one that can, with the finger and with its key. */
class FoldTest {
    private static final float[] PARTS = {0.001F, 0.12F, 0.3F, 0.45F, 0.55F, 0.7F, 0.88F, 0.999F};

    private static Shots shots(String name) throws Exception {
        Shots s = new Shots(name);
        s.phone.become(Handset.DUO);
        s.finger.pause(200);
        return s;
    }

    /** What it looks like all the way, in front of the face and at the side. */
    @Test
    void way() throws Exception {
        Shots s = shots("fold");
        s.phone.open(App.WEATHER);
        s.finger.pause(900);
        for (Phone.Where where : new Phone.Where[]{Phone.Where.CLOSE, Phone.Where.HAND}) {
            s.finger.set("where", where);
            s.finger.pause(900);
            BufferedImage[] all = new BufferedImage[PARTS.length + 2];
            all[0] = s.finger.draw(null);
            for (int i = 0; i < PARTS.length; i++) {
                s.phone.hinge.grab();
                s.phone.hinge.drag((s.phone.look().opened ? 1 - PARTS[i] : -PARTS[i]) * 200);
                all[i + 1] = s.finger.draw(null);
                assertEquals(PARTS[i], s.phone.open(), 0.001F);
                s.phone.hinge.let(false, -1);
                s.finger.until("it's open", 5, () -> !s.phone.hinge.moves());
                assertEquals(1, s.phone.open());
                assertTrue(s.phone.look().opened);
                assertEquals(220, Canvas.WIDTH);
            }
            s.finger.pause(300);
            all[all.length - 1] = s.finger.draw(null);
            sheet(all, "fold-" + where.name().toLowerCase() + ".png");
            // Nobody sees where the pictures of it begin and end.
            assertTrue(off(all[0], all[1]) < 6, "it jumps when it starts to open: " + off(all[0], all[1]));
            assertTrue(off(all[all.length - 2], all[all.length - 1]) < 6, "it jumps once it's open: " + off(all[all.length - 2], all[all.length - 1]));
            s.phone.fold();
            s.finger.until("it's closed", 5, () -> !s.phone.hinge.moves());
            assertFalse(s.phone.look().opened);
            assertEquals(108, Canvas.WIDTH);
            assertEquals(App.WEATHER, s.finger.app());
        }
        s.close();
    }

    /** How different they are on average, from 0 to 255, for a phone that's a part of the picture. */
    static double off(BufferedImage a, BufferedImage b) {
        long sum = 0;
        int count = 0;
        for (int y = 0; y < a.getHeight(); y += 3) for (int x = 0; x < a.getWidth(); x += 3) {
            int one = a.getRGB(x, y), two = b.getRGB(x, y), far = 0;
            for (int shift = 0; shift < 24; shift += 8) far = Math.max(far, Math.abs((one >> shift & 255) - (two >> shift & 255)));
            sum += far;
            count++;
        }
        return (double) sum / count;
    }

    private static void sheet(BufferedImage[] all, String name) throws Exception {
        String to = System.getProperty("pictures");
        if (to == null) return;
        int wide = 735, high = all[0].getHeight() * wide / all[0].getWidth(), across = 2;
        BufferedImage sheet = new BufferedImage(across * (wide + 6), (all.length + across - 1) / across * (high + 6), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int i = 0; i < all.length; i++) g.drawImage(all[i].getScaledInstance(wide, high, java.awt.Image.SCALE_AREA_AVERAGING), i % across * (wide + 6), i / across * (high + 6), null);
        g.dispose();
        Studio.save(sheet, new File(to, name));
    }

    /** With the mouse: a press on its edge, and taking the edge along. */
    @Test
    void finger() throws Exception {
        Shots s = shots("foldfinger");
        s.phone.open(App.NOTES);
        s.finger.pause(700);
        // Next to its key, on the right.
        s.finger.click(Pose.right() + 3, 130);
        s.finger.until("a press opens it", 5, () -> s.phone.look().opened && !s.phone.hinge.moves());
        assertEquals(App.NOTES, s.finger.app());
        s.finger.click(Pose.LEFT - 3, 60);
        s.finger.until("and closes it", 5, () -> !s.phone.look().opened && !s.phone.hinge.moves());
        // Only a little, and it goes back.
        pull(s, -30);
        s.finger.until("it stays closed", 5, () -> !s.phone.hinge.moves());
        assertFalse(s.phone.look().opened);
        pull(s, -130);
        s.finger.until("the finger opens it", 5, () -> !s.phone.hinge.moves());
        assertTrue(s.phone.look().opened);
        // Its key still locks it.
        Handset.Key lock = null;
        for (Handset.Key key : Handset.DUO.keys(true)) if (key.press() == Handset.Press.LOCK) lock = key;
        s.finger.click(Pose.right() + 3, lock.from() + 5);
        assertEquals(Phone.Where.AWAY, s.finger.where());
        assertFalse(s.phone.hinge.moves());
        s.close();
    }

    /** Takes its edge that far to the right, in the phone's pixels. The phone moves with it, so the finger is measured in the window. */
    private static void pull(Shots s, float by) throws Exception {
        s.finger.pause(300);
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        Vector2f from = pose.show(pose.turn(), Pose.right() + 3, 130, 0);
        MouseInput left = new MouseInput(GLFW.GLFW_MOUSE_BUTTON_LEFT, 0);
        float last = 0;
        s.finger.screen.mouseClicked(new Click(from.x / Finger.SCALE, from.y / Finger.SCALE, left), false);
        for (int i = 1; i <= 8; i++) {
            s.finger.pause(20);
            last = from.x + by * pose.scale() * i / 8;
            s.finger.screen.mouseDragged(new Click(last / Finger.SCALE, from.y / Finger.SCALE, left), 0, 0);
        }
        s.finger.pause(150);
        assertTrue(s.phone.open() > 0 && s.phone.open() < 1);
        s.finger.screen.mouseReleased(new Click(last / Finger.SCALE, from.y / Finger.SCALE, left));
    }

    /** Others don't open, and one that's away has no reason to take its time. */
    @Test
    void only() throws Exception {
        Shots s = shots("foldonly");
        s.phone.fold();
        assertTrue(s.phone.hinge.moves());
        s.finger.pause(100);
        s.phone.fold();
        s.finger.until("it turns around on the way", 5, () -> !s.phone.hinge.moves());
        assertFalse(s.phone.look().opened);
        s.finger.set("where", Phone.Where.AWAY);
        s.finger.pause(600);
        s.phone.fold();
        assertTrue(s.phone.look().opened);
        assertFalse(s.phone.hinge.moves());
        s.finger.close();
        assertEquals(220, Canvas.WIDTH);
        s.phone.become(Handset.PRO_17);
        s.finger.pause(100);
        s.phone.fold();
        assertFalse(s.phone.look().opened);
        assertFalse(s.phone.hinge.moves());
        assertFalse(s.phone.hinge.grabs(new Vector2f(Canvas.RIGHT + 1, 60)));
        assertEquals(72, Canvas.WIDTH);
        s.close();
    }
}
