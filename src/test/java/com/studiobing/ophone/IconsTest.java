package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

/** Every app's icon in all four looks, large, with what the phone draws on them itself: the day on the calendar and the hands of the clock. */
class IconsTest {
    private static final int ACROSS = 6, SCALE = 18;
    private static final float SIZE = 10.4F, STEP = 11.6F;

    @Test
    void all() throws Exception {
        Shots shots = new Shots("icons");
        try {
            App[] apps = App.values();
            int high = (int) Math.ceil(Math.ceilDiv(apps.length, ACROSS) * STEP + 2);
            for (Look.Icons how : Look.Icons.values()) {
                Canvas.look = shots.phone.look();
                BufferedImage picture = Studio.draw(Canvas.WIDTH, high, SCALE, 0xFF7484A8, context -> {
                    Canvas c = new Canvas(new Paint(context, new Pose((Pose.WIDTH / 2F - Canvas.X) * SCALE, (Pose.HEIGHT / 2F - Canvas.Y) * SCALE, SCALE, 0, 0, 0)), null);
                    // The corners of the glass would cut them.
                    c.window(Canvas.Y, Canvas.BOTTOM, 0);
                    for (int i = 0; i < apps.length; i++) c.dressed(apps[i], how, 0xFFFF9F0A, Canvas.X + 1.8F + i % ACROSS * STEP, Canvas.Y + 1.6F + i / ACROSS * STEP, SIZE);
                    c.paint.finish();
                });
                String to = System.getProperty("pictures");
                if (to != null) Studio.save(picture, new java.io.File(to, "icons-" + how.name().toLowerCase(java.util.Locale.ROOT) + ".png"));
            }
        } finally {
            shots.close();
        }
    }
}
