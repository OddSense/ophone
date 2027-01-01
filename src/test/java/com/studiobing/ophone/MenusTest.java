package com.studiobing.ophone;

import org.joml.Vector2f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How menus open and close, picture by picture, with a clock that only goes on when it's told to. */
class MenusTest {
    private static final long FRAME = 1_000_000_000L / 60;
    private long now = 1_000_000_000_000L;

    @BeforeEach
    void stop() {
        Bloom.clock = () -> now;
    }

    @AfterEach
    void goOn() {
        Bloom.clock = System::nanoTime;
    }

    /** How large one is after each of so many steps. */
    private float[] sizes(Bloom bloom, boolean open, int steps, long each) {
        float[] sizes = new float[steps];
        for (int i = 0; i < steps; i++) {
            now += each;
            bloom.go(open);
            sizes[i] = bloom.size();
        }
        return sizes;
    }

    private Bloom started() {
        Bloom bloom = new Bloom();
        now += 5 * FRAME;
        assertFalse(bloom.go(false));
        // However long that took, the first picture is the button.
        now += 400_000_000L;
        assertTrue(bloom.go(true));
        assertEquals(0, bloom.size());
        assertFalse(bloom.ready());
        return bloom;
    }

    @Test
    void spring() {
        Bloom slow = started();
        // 20 pictures a second and 240 of them are at the same place at the same time.
        float[] few = sizes(slow, true, 8, 50_000_000L);
        Bloom fast = started();
        float[] many = sizes(fast, true, 96, 50_000_000L / 12);
        for (int i = 0; i < few.length; i++) assertEquals(few[i], many[i * 12 + 11], 0.003F, "after " + (i + 1) * 50 + " ms");
        float most = 0;
        for (float one : many) most = Math.max(most, one);
        assertTrue(most > 1.01F && most < 1.06F, "it swings to " + most);
        assertEquals(1, slow.size(), 0.01F);
        assertTrue(slow.ready());

        // Away again in about 0.2 seconds, and never pressable on the way.
        float[] back = sizes(fast, false, 16, FRAME);
        for (int i = 1; i < back.length; i++) assertTrue(back[i] < back[i - 1] || back[i] == 0);
        assertEquals(0, back[14]);
        assertFalse(fast.shows());

        // Turned around in the middle, it goes on from there.
        slow.go(true);
        sizes(slow, false, 4, FRAME);
        float half = slow.size();
        assertTrue(half > 0.15F && half < 0.9F, "it's at " + half);
        float next = sizes(slow, true, 1, FRAME)[0];
        assertEquals(half, next, 0.25F);
        assertFalse(slow.ready());
        sizes(slow, true, 30, FRAME);
        assertEquals(1, slow.size());

        // A page that was away for a while doesn't show what was open then.
        now += 2_000_000_000L;
        assertFalse(slow.go(false));
    }

    private interface Act {
        void run() throws Exception;
    }

    private static BufferedImage shot(Shots s, float x, float y, float wide, float high, int height) throws Exception {
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        BufferedImage all = Studio.draw(Finger.WIDTH / Finger.SCALE, Finger.HEIGHT / Finger.SCALE, Finger.SCALE, 0xFF7FA6C9, context -> s.phone.draw(context, -1, -1));
        Vector2f from = pose.show(pose.turn(), x, y, 0), to = pose.show(pose.turn(), x + wide, y + high, 0);
        int left = Math.max(0, (int) from.x), top = Math.max(0, (int) from.y), w = Math.min(all.getWidth(), (int) to.x) - left, h = Math.min(all.getHeight(), (int) to.y) - top;
        BufferedImage small = new BufferedImage(Math.round((float) height * w / h), height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.drawImage(all.getSubimage(left, top, w, h).getScaledInstance(small.getWidth(), height, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        g.dispose();
        return small;
    }

    /** One menu on its way in, and below that on its way out. The numbers are the pictures since then, 60 a second. */
    private void film(Shots s, String name, float x, float y, float wide, float high, Act open, Act close) throws Exception {
        int height = 300;
        int[] in = {0, 1, 2, 3, 4, 5, 6, 8, 10, 13, 16, 30}, out = {0, 1, 2, 3, 4, 5, 6, 7, 8, 10, 12, 16};
        List<List<BufferedImage>> rows = new ArrayList<>();
        for (int which = 0; which < 2; which++) {
            (which == 0 ? open : close).run();
            List<BufferedImage> row = new ArrayList<>();
            int at = 0;
            for (int frame : which == 0 ? in : out) {
                for (; at < frame; at++) {
                    now += FRAME;
                    s.finger.pause(1);
                }
                row.add(shot(s, x, y, wide, high, height));
            }
            rows.add(row);
        }
        int each = rows.getFirst().getFirst().getWidth() + 8;
        BufferedImage strip = new BufferedImage(each * in.length, 2 * (height + 22) + 4, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = strip.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        g.setColor(Color.WHITE);
        for (int row = 0; row < 2; row++) for (int i = 0; i < in.length; i++) {
            g.drawString((row == 0 ? "in " : "out ") + Math.round((row == 0 ? in : out)[i] * 1000 / 60F) + " ms", i * each + 4, row * (height + 24) + 15);
            g.drawImage(rows.get(row).get(i), i * each, row * (height + 24) + 20, null);
        }
        g.dispose();
        Studio.save(strip, new File(System.getProperty("pictures"), "menus-" + name + ".png"));
    }

    private void wait(Shots s) throws Exception {
        for (int i = 0; i < 40; i++) {
            now += FRAME;
            s.finger.pause(1);
        }
    }

    private static Object over(Shots s) throws Exception {
        var f = Home.class.getDeclaredField("over");
        f.setAccessible(true);
        return f.get(s.phone.home);
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void home() throws Exception {
        Shots s = new Shots("menus");
        PictureTest.set(s.phone.home, Home.class, "editing", true);
        float edit = Canvas.X + 10, line = Canvas.Y + 7;
        Act open = () -> s.finger.click(edit, line), away = () -> s.finger.click(Canvas.RIGHT - 10, 120);
        film(s, "home", Canvas.X - 2, Canvas.Y - 2, 60, 62, open, away);
        assertEquals("NONE", over(s).toString());

        // Where a choice will be, there's nothing to press until it's there.
        wait(s);
        open.run();
        now += 4 * FRAME;
        s.finger.click(Canvas.X + 20, Canvas.Y + 31);
        assertEquals("MENU", over(s).toString());
        wait(s);
        s.finger.click(Canvas.X + 20, Canvas.Y + 31);
        assertEquals("LOOK", over(s).toString());
        // And not anymore while it goes back either.
        now += FRAME;
        s.finger.click(Canvas.X + 20, Canvas.Y + 19);
        assertFalse(over(s).toString().equals("WIDGETS"), "pressed on its way out");
        wait(s);

        PictureTest.set(s.phone.home, Home.class, "over", Home.Over.NONE);
        s.finger.pause(500);
        Layout.Item item = s.phone.home.layout().with(App.NOTES);
        film(s, "remove", Canvas.X, 50, Canvas.WIDTH, 62, () -> {
            PictureTest.set(s.phone.home, Home.class, "removing", item);
            PictureTest.set(s.phone.home, Home.class, "over", Home.Over.REMOVE);
            s.finger.pause(1);
        }, () -> s.phone.home.back());
        s.close();
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void apps() throws Exception {
        Shots s = new Shots("menus-apps");
        s.phone.look().dark = false;
        s.phone.open(App.CALENDAR);
        s.finger.pause(700);
        film(s, "calendar", Canvas.RIGHT - 62, Canvas.Y, 64, 66, () -> s.finger.click(Canvas.RIGHT - 27.3F, Pieces.LINE), () -> s.finger.click(Canvas.X + 8, 130));
        s.phone.open(App.CALCULATOR);
        s.finger.pause(700);
        film(s, "calculator", Canvas.X - 2, Canvas.BOTTOM - 70, 62, 72, () -> PictureTest.set(s.phone.page(), CalculatorPage.class, "menu", true), () -> s.phone.page().back());
        s.phone.open(App.REMINDERS);
        s.finger.pause(700);
        film(s, "popup", Canvas.RIGHT - 62, Canvas.Y, 64, 66, () -> s.finger.click(Canvas.RIGHT - 8, Pieces.LINE), () -> s.phone.page().back());
        s.phone.open(App.FREEFORM);
        s.finger.pause(700);
        s.finger.click(Canvas.RIGHT - 9.5F, Canvas.END - 8);
        s.finger.pause(500);
        film(s, "shapes", Canvas.X, Canvas.BOTTOM - 66, Canvas.WIDTH, 68, () -> s.finger.click(Canvas.MIDDLE, Canvas.END - 8), () -> s.finger.click(Canvas.MIDDLE, Canvas.END - 8));
        s.close();
    }

    /** The one that opens, and one with a button under its glass. */
    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void models() throws Exception {
        Shots s = new Shots("menus-models");
        for (Handset one : new Handset[]{Handset.DUO, Handset.SIX_S}) {
            s.phone.home();
            s.phone.become(one);
            s.phone.look().opened = one == Handset.DUO;
            s.finger.pause(500);
            PictureTest.set(s.phone.home, Home.class, "editing", true);
            String name = one.name().toLowerCase();
            film(s, name + "-home", Canvas.X - 3, Canvas.Y - 3, 72, 64, () -> s.finger.click(Canvas.X + (Home.SHOWN == 2 ? 16 : 10), Canvas.Y + 6), () -> s.phone.home.back());
            s.phone.home.done();
            s.phone.open(App.NOTES);
            s.finger.pause(700);
            s.finger.click(Canvas.RIGHT - 9, Canvas.END - 8);
            s.finger.type("torches");
            s.finger.pause(400);
            film(s, name + "-notes", Canvas.X, Canvas.BOTTOM - 62, Math.min(Canvas.WIDTH, 100), 64, () -> PictureTest.set(s.phone.page(), NotesPage.class, "format", true), () -> PictureTest.set(s.phone.page(), NotesPage.class, "format", false));
        }
        s.close();
    }
}
