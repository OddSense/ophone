package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/** The jukebox on every width of glass: its keys are where they look like, nothing is outside, and its wood goes on next to the page. */
class JukeboxTest {
    private Shots s;

    private void tab(int which) throws Exception {
        Pane pane = s.phone.pane(s.phone.page());
        float wide = Math.min(pane.width() - 8, Canvas.TABS);
        s.finger.click(Canvas.X + pane.x() + pane.width() / 2F - wide / 2 + wide * (which + 0.5F) / 5, Canvas.BOTTOM - 10);
        s.finger.pause(250);
    }

    private void listen(int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        s.finger.until("time passes", 60, () -> {
            s.phone.music.tick(true, false, 0.5F);
            return System.nanoTime() > end;
        });
    }

    @Test
    void everywhere() throws Exception {
        s = new Shots("jukebox");
        s.across = 5;
        Music music = s.phone.music;
        music.speaker = new MusicTest.Quiet();
        for (Handset what : new Handset[]{Handset.PRO_16, Handset.SIX_S, Handset.ORIGINAL, Handset.DUO, Handset.DUO}) {
            boolean opened = s.phone.look().handset == Handset.DUO;
            s.phone.become(what);
            s.phone.look().opened = opened;
            s.finger.pause(600);
            music.play(music.albums().get(7).songs(), 4);
            s.phone.open(App.JUKEBOX);
            listen(900);
            String name = what + (opened ? " open" : "");
            Pane pane = s.phone.pane(s.phone.page());
            float middle = Canvas.X + pane.x() + pane.width() / 2F;
            tab(0);
            listen(300);
            s.take(name + " discs");
            tab(1);
            s.take("songs");
            s.finger.click(Canvas.X + pane.x() + 25, 135);
            listen(900);
            s.take("front");
            // Its middle is the middle of the page, also where that's wide.
            s.finger.click(middle + 20, 123);
            assertFalse(music.playing(), name + ": it was the last song of the disc");
            s.finger.click(middle, 123);
            assertTrue(music.playing(), name);
            assertEquals("H1", music.code(music.song()), name);
            s.finger.click(middle + 21, 147);
            listen(600);
            s.take("next");
            s.finger.click(middle, 65);
            assertEquals("H3", music.code(music.song()), name);
            s.finger.click(middle + 21, 147);
            s.finger.drag(middle, 60, middle, 150, 0);
            listen(600);
            tab(0);
            // The board of the first two, below what was played last.
            s.finger.wheel(middle, 80, 3);
            s.finger.click(Canvas.X + pane.x() + 20, 105);
            listen(500);
            s.take("disc");
            s.phone.home();
            s.finger.pause(500);
        }
        s.save();
        s.close();
    }

    /** On the outer screen of the one that opens, a strip for the clock is next to it. */
    @Test
    void strip() throws Exception {
        s = new Shots("jukebox-strip");
        s.phone.music.speaker = new MusicTest.Quiet();
        s.phone.become(Handset.DUO);
        s.finger.pause(300);
        s.phone.open(App.JUKEBOX);
        s.finger.pause(700);
        seamless("discs");
        s.finger.wheel(40, 80, -4);
        listen(200);
        seamless("scrolled");
        s.phone.music.play(s.phone.music.albums().get(7).songs(), 4);
        tab(1);
        listen(500);
        seamless("songs");
        s.finger.click(Canvas.X + 25, 135);
        listen(900);
        seamless("front");
        s.close();
    }

    /** The wood and the boards on it go on there without a line. */
    private void seamless(String name) throws Exception {
        BufferedImage image = s.finger.draw("strip-" + name);
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        float edge = Canvas.RIGHT - Pane.RAIL;
        for (float y = Canvas.TOP + 12; y < Canvas.BOTTOM - 2; y += 0.5F) {
            // The light around the window is wider than the page.
            if (name.equals("discs") && y < 70) continue;
            Vector2f in = pose.show(pose.turn(), edge - 0.8F, y, 0), out = pose.show(pose.turn(), edge + 0.8F, y, 0);
            for (float x = in.x; x <= out.x; x++) {
                int a = image.getRGB(Math.round(in.x), Math.round(in.y)), b = image.getRGB(Math.round(x), Math.round(in.y));
                for (int shift = 0; shift < 24; shift += 8) assertEquals(a >> shift & 255, b >> shift & 255, 12, name + " has a line next to it at " + y);
            }
        }
    }

    /** What's under the keys at the bottom never shows below them, also on glass without round corners. */
    @Test
    void bottom() throws Exception {
        s = new Shots("jukebox-bottom");
        s.phone.music.speaker = new MusicTest.Quiet();
        s.phone.become(Handset.SIX_S);
        s.finger.pause(300);
        s.phone.open(App.JUKEBOX);
        s.finger.pause(700);
        tab(1);
        BufferedImage image = s.finger.draw("bottom");
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        for (float x = Canvas.X + 2; x < Canvas.RIGHT - 2; x += 0.5F) {
            Vector2f at = pose.show(pose.turn(), x, Canvas.BOTTOM, 0);
            for (int y = Math.round(at.y) - 6; y < Math.round(at.y) + 1; y++) {
                int color = image.getRGB(Math.round(at.x), y);
                assertTrue((color >> 16 & 255) < 0x40, "something light at the very bottom: " + Integer.toHexString(color));
            }
        }
        s.close();
    }
}
