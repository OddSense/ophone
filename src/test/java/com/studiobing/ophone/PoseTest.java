package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PoseTest {
    private static final float[][] WINDOWS = {{3840, 2160}, {3420, 2146}, {2560, 1440}, {1920, 1080}, {1708, 960}, {1280, 720}, {854, 480}, {3440, 1440}, {1080, 1920}};

    /** A click has to land on what's under the mouse, however the phone is turned. */
    @Test
    void clicksLandWhereTheyShould() {
        Random random = new Random(1);
        for (float[] window : WINDOWS) {
            for (int i = 0; i < 2000; i++) {
                int side = random.nextBoolean() ? 1 : -1;
                Pose pose = Pose.away(window[0], window[1], side).to(Pose.hand(window[0], window[1], side), random.nextFloat()).to(i % 2 == 0 ? Pose.close(window[0], window[1]) : Pose.wide(window[0], window[1]), i % 3 == 0 ? 1 : random.nextFloat());
                float x = random.nextFloat() * Pose.WIDTH, y = random.nextFloat() * Pose.HEIGHT;
                Vector2f shown = pose.show(pose.turn(), x, y, 0), back = pose.under(shown.x, shown.y);
                assertEquals(x, back.x, 0.02);
                assertEquals(y, back.y, 0.02);
            }
        }
    }

    @Test
    void fitsIntoEveryWindow() {
        for (float[] window : WINDOWS) {
            for (int side : new int[]{-1, 1}) {
                for (Pose pose : new Pose[]{Pose.hand(window[0], window[1], side), Pose.handWide(window[0], window[1], side), Pose.close(window[0], window[1]), Pose.wide(window[0], window[1])}) {
                    for (int corner = 0; corner < 4; corner++) {
                        Vector2f at = pose.show(pose.turn(), (corner & 1) * Pose.WIDTH, (corner >> 1) * Pose.HEIGHT, 0);
                        assertTrue(at.x >= 0 && at.x <= window[0] && at.y >= 0 && at.y <= window[1], pose + " in " + window[0] + "x" + window[1] + " at " + at);
                    }
                }
                Pose away = Pose.away(window[0], window[1], side);
                for (int corner = 0; corner < 4; corner++) assertTrue(away.show(away.turn(), (corner & 1) * Pose.WIDTH, (corner >> 1) * Pose.HEIGHT, 0).y >= window[1], "still sticks out: " + away);
            }
        }
    }

    /** On the usual screens a site's pixels are the window's, so text stays sharp. */
    @Test
    void sharpUpClose() {
        for (float[] window : new float[][]{{3840, 2160}, {1920, 1080}, {3420, 2146}}) {
            Pose pose = Pose.close(window[0], window[1]);
            Vector2f start = pose.show(pose.turn(), Pose.GLASS_X, Pose.GLASS_Y + Pose.STATUS, 0), end = pose.show(pose.turn(), Pose.GLASS_X + Pose.GLASS_WIDTH, Pose.GLASS_Y + Pose.GLASS_HEIGHT - Pose.HOME, 0);
            assertEquals(Math.round(start.x), start.x, 0.01);
            assertEquals(Math.round(start.y), start.y, 0.01);
            float width = end.x - start.x;
            assertTrue(Math.abs(width - 828) < 0.1 || Math.abs(width - 414) < 0.1, "site is " + width + " wide");
            assertEquals(width / 828 * 1610, end.y - start.y, 0.1);
        }
    }
}
