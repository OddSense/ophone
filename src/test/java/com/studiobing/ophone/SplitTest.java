package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/** Two apps next to each other on the wide screen, and what happens to an app when its part of the glass gets another width. */
class SplitTest {
    private static Shots shots(String name) throws Exception {
        Shots s = new Shots(name);
        s.wide = 840;
        s.across = 2;
        s.phone.become(Handset.DUO);
        s.phone.look().opened = true;
        s.finger.pause(300);
        return s;
    }

    private static final float HALF = 55;

    /** From its three dots, with the row that says it. */
    private static void menu(Shots s, float x, int row) throws Exception {
        s.finger.click(x, Canvas.Y + 4);
        s.finger.pause(250);
        assertTrue(s.phone.split.asks());
        s.finger.click(x - 10, Canvas.Y + Pose.STATUS + 1.5F + (row + 0.5F) * 10.5F);
        s.finger.pause(250);
        assertFalse(s.phone.split.asks());
    }

    private static void choose(Shots s, App app) throws Exception {
        int at = s.phone.split.choices().indexOf(app);
        assertTrue(at >= 0, app + " can't be chosen");
        float left = Canvas.MIDDLE, step = 100 / 4F;
        // The last ones are further down.
        for (int i = 0; i < 3 && at / 4 > 3; i++) s.finger.wheel(Canvas.MIDDLE + HALF, 100, -20);
        var scroll = Split.class.getDeclaredField("scroll");
        scroll.setAccessible(true);
        s.finger.click(left + 5 + (at % 4 + 0.5F) * step, Canvas.TOP + 20 + at / 4 * 25 + 6 - ((Page.Scroll) scroll.get(s.phone.split)).at);
        s.finger.pause(400);
    }

    @Test
    void two() throws Exception {
        Shots s = shots("split");
        Phone phone = s.phone;
        phone.open(App.NOTES);
        s.finger.pause(700);
        s.take("one");
        s.finger.click(Canvas.MIDDLE, Canvas.Y + 4);
        s.finger.pause(300);
        s.take("its menu");
        s.finger.click(20, 100);
        assertFalse(phone.split.asks());
        assertFalse(phone.split.on());
        menu(s, Canvas.MIDDLE, 0);
        assertTrue(phone.split.on());
        assertFalse(phone.split.choices().contains(App.NOTES));
        assertFalse(phone.split.choices().contains(App.CAMERA));
        s.take("the list");
        choose(s, App.WEATHER);
        s.take("both");
        assertEquals(App.WEATHER, s.finger.app());
        assertEquals(App.NOTES, phone.split.other().app);
        // The one that's touched is the one that counts.
        s.finger.click(30, 60);
        assertEquals(App.NOTES, s.finger.app());
        assertEquals(App.WEATHER, phone.split.other().app);
        // The wheel is for whatever is under it, without touching it.
        s.finger.wheel(Canvas.MIDDLE + HALF, 100, -3);
        assertTrue(phone.split.other().scroll.at > 5, "the weather hasn't moved");
        assertEquals(App.NOTES, s.finger.app());
        // A new note is written on the left while the weather stays on the right.
        menu(s, Canvas.X + HALF, 1);
        s.take("swapped");
        assertEquals(App.NOTES, s.finger.app());
        assertEquals(110, phone.split.pane(phone.page()).x());
        // Something from outside, like a message, takes the place of the app that's used.
        phone.open(App.MESSAGES);
        s.finger.pause(300);
        assertEquals(App.WEATHER, phone.split.other().app);
        s.take("messages");
        phone.open(App.WEATHER);
        s.finger.pause(300);
        assertEquals(App.MESSAGES, phone.split.other().app);
        // The line in the middle, first not far enough.
        s.finger.drag(Canvas.MIDDLE, 80, Canvas.MIDDLE + 20, 80, 0);
        assertTrue(phone.split.on());
        s.finger.drag(Canvas.MIDDLE, 80, Canvas.MIDDLE + 60, 80, 0);
        assertFalse(phone.split.on());
        assertEquals(App.WEATHER, s.finger.app());
        s.finger.pause(200);
        s.take("one again");
        s.close();
    }

    /** All the ways it ends. */
    @Test
    void ends() throws Exception {
        Shots s = shots("splitends");
        Phone phone = s.phone;
        s.finger.set("where", Phone.Where.CLOSE);
        phone.open(App.CALENDAR);
        s.finger.pause(500);
        menu(s, Canvas.MIDDLE, 0);
        choose(s, App.CLOCK);
        assertTrue(phone.split.on());
        s.take("before");
        s.finger.line();
        s.finger.pause(500);
        assertNull(phone.page());
        assertFalse(phone.split.on());
        phone.open(App.CALENDAR);
        s.finger.pause(500);
        menu(s, Canvas.MIDDLE, 0);
        choose(s, App.CALCULATOR);
        // Closed, there's only room for one.
        phone.fold();
        s.finger.until("it's closed", 5, () -> !phone.hinge.moves());
        s.finger.pause(100);
        assertFalse(phone.split.on());
        assertEquals(App.CALCULATOR, s.finger.app());
        assertEquals(108, Canvas.WIDTH);
        phone.fold();
        s.finger.until("it's open", 5, () -> !phone.hinge.moves());
        menu(s, Canvas.MIDDLE, 0);
        choose(s, App.CALENDAR);
        // The camera needs all of it.
        phone.open(App.CAMERA);
        s.finger.pause(300);
        assertFalse(phone.split.on());
        assertEquals(App.CAMERA, s.finger.app());
        s.close();
    }

    /** Pictures and videos of the screen have its shape. */
    @Test
    void shots() throws Exception {
        Shots s = shots("wideshots");
        Phone phone = s.phone;
        phone.photos.refresh();
        phone.open(App.WEATHER);
        s.finger.pause(700);
        int before = phone.photos.all().size();
        phone.snaps.take();
        s.finger.pause(700);
        s.take("a picture of it");
        s.finger.until("saved", 8, () -> phone.photos.all().size() == before + 1);
        BufferedImage image = javax.imageio.ImageIO.read(phone.photos.all().getFirst().toFile());
        assertEquals(2640, image.getWidth());
        assertEquals(1872, image.getHeight());
        assertTrue(phone.snaps.has(Canvas.X + 40, Canvas.BOTTOM - 20));
        phone.films.record(true);
        assertTrue(phone.films.records());
        s.finger.pause(1200);
        // It can't have another shape from here on.
        phone.fold();
        s.finger.until("it's closed", 5, () -> !phone.hinge.moves());
        assertFalse(phone.films.records());
        s.finger.until("the video", 20, () -> phone.photos.all().size() == before + 2);
        // A screenshot from the same second counts as just as new.
        try (Reel reel = Reel.open(phone.photos.all().stream().filter(Photos::video).findFirst().orElseThrow())) {
            assertEquals(1312, reel.width);
            assertEquals(928, reel.height);
        }
        phone.films.record(true);
        s.finger.pause(700);
        phone.films.record(false);
        s.finger.until("another video", 20, () -> phone.photos.all().size() == before + 3);
        try (Reel reel = Reel.open(phone.photos.all().stream().filter(Photos::video).findFirst().orElseThrow())) {
            assertEquals(864, reel.width);
            assertEquals(1248, reel.height);
        }
        s.close();
    }

    /** Nobody may see that an app was open before its part of the glass got another width. */
    @Test
    void widths() throws Exception {
        Shots s = shots("widths");
        Phone phone = s.phone;
        var pages = Phone.class.getDeclaredField("pages");
        pages.setAccessible(true);
        String to = System.getProperty("pictures");
        StringBuilder wrong = new StringBuilder();
        for (App app : App.values()) {
            // Those that change all the time, and those that aren't drawn here.
            if (app.site != null || app == App.CAMERA || app == App.DEBUGGER || app == App.CLOCK || app == App.WEATHER || app == App.BLOCKS || app == App.CUBIT || app == App.COMPASS) continue;
            phone.become(Handset.PRO_16);
            s.finger.pause(60);
            phone.open(app);
            s.finger.pause(500);
            phone.become(Handset.DUO);
            phone.look().opened = true;
            s.finger.pause(400);
            BufferedImage changed = s.finger.draw(null);
            phone.home();
            s.finger.pause(400);
            ((java.util.Map<?, ?>) pages.get(phone)).clear();
            phone.open(app);
            s.finger.pause(700);
            BufferedImage fresh = s.finger.draw(null);
            double off = FoldTest.off(changed, fresh);
            if (off < 0.35) {
                phone.home();
                s.finger.pause(300);
                continue;
            }
            wrong.append(app).append(' ').append(off).append('\n');
            if (to != null) {
                Studio.save(changed, new java.io.File(to, "width-" + app.id + "-changed.png"));
                Studio.save(fresh, new java.io.File(to, "width-" + app.id + "-fresh.png"));
            }
        }
        s.close();
        assertEquals("", wrong.toString());
    }
}
