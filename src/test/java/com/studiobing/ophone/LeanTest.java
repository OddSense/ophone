package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Apps below the cursor, which grow and lean toward it, and the names below them. */
class LeanTest {
    /** The same with few pictures a second as with many, and it ends where it began. */
    @Test
    void springs() {
        float[] sizes = new float[2];
        for (int i = 0; i < 2; i++) {
            Lean lean = new Lean();
            int pictures = i == 0 ? 20 : 240;
            lean.tick(1F / pictures);
            Paint.Shift at = null;
            for (int j = 0; j < pictures / 4; j++) at = lean.of("app", 50, 80, true, new Vector2f(54, 80), Paint.Shift.NONE);
            sizes[i] = at.size();
            assertTrue(at.size() > 1.1F && at.size() < 1.2F, "grows: " + at.size());
            // Its middle went toward the cursor, and not up or down.
            assertTrue(at.x() + 50 * at.size() > 50.5F && Math.abs(at.y() + 80 * at.size() - 80) < 0.001F);
            for (int j = 0; j < pictures * 2; j++) at = lean.of("app", 50, 80, true, null, Paint.Shift.NONE);
            assertSame(Paint.Shift.NONE, at);
        }
        assertEquals(sizes[0], sizes[1], 0.01F);
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void home() throws Exception {
        Shots shots = new Shots("lean");
        Phone phone = shots.phone;
        PictureTest.set(phone, Phone.class, "where", Phone.Where.CLOSE);
        PictureTest.set(phone, Phone.class, "locked", false);
        for (String one : new String[]{"lift", "out", "close"}) PictureTest.set(phone, Phone.class, one, 1F);
        Home.Place app = phone.home.place(App.MAPS);
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        Vector2f on = pose.show(pose.turn(), app.x() + app.wide() * 0.9F, app.y() + app.high() * 0.2F, 0), from = pose.show(pose.turn(), app.x() - 8, app.y() - 7, 0), to = pose.show(pose.turn(), app.x() + app.wide() + 8, app.y() + app.high() + 9, 0);
        shots.finger.pause(300);
        int wide = (int) (to.x - from.x), high = (int) (to.y - from.y);
        BufferedImage strip = new BufferedImage(wide * 8, high, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 8; i++) {
            boolean there = i > 0 && i < 6;
            BufferedImage all = Studio.draw(Finger.WIDTH / Finger.SCALE, Finger.HEIGHT / Finger.SCALE, Finger.SCALE, 0xFF7FA6C9, context -> phone.draw(context, there ? on.x : -1, there ? on.y : -1));
            strip.createGraphics().drawImage(all.getSubimage((int) from.x, (int) from.y, wide, high), i * wide, 0, null);
            Thread.sleep(i == 4 ? 400 : 20);
        }
        Studio.save(strip, new File(System.getProperty("pictures"), "lean-strip.png"));
        shots.large("names");
        shots.close();
    }
}
