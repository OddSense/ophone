package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** All the iPhones there are: what they're like from every side, and that what's on their glass fits all of them. */
class HandsetsTest {
    /** Every one from the front, from behind, and at an angle, each in another of its colors. */
    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void models() throws Exception {
        Shots shots = new Shots("handsets");
        try {
            Turntable table = new Turntable();
            int wide = 520, high = 760, name = 40;
            float[][] views = {{-24, 8, 0}, {180, 0, 0}, {154, 12, 0}, {216, -14, 0}};
            for (Handset what : Handset.LIST) {
                BufferedImage all = new BufferedImage(views.length * wide, high + name, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = all.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setColor(new Color(0xE9E9EF));
                g.fillRect(0, 0, all.getWidth(), all.getHeight());
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
                g.setColor(Color.BLACK);
                shots.phone.look().handset = what;
                shots.finger.pause(300);
                for (int i = 0; i < views.length; i++) {
                    float[] view = views[i];
                    Finish finish = what.sold[i % what.sold.length];
                    shots.phone.look().shade = finish;
                    shots.phone.mirror.layer(0);
                    shots.finger.pause(150);
                    table.draw(2 * wide, 2 * high, view[0], view[1], view[2], 0.78F, new Wear(what, finish, false), 0, false, i == 0 ? shots.phone.mirror : null);
                    g.drawImage(Studio.read(table.picture()).getScaledInstance(wide, high, java.awt.Image.SCALE_AREA_AVERAGING), i * wide, name, null);
                    g.drawString((i == 0 ? what.title + "   " : "") + finish.title, i * wide + 14, 29);
                }
                g.dispose();
                Studio.save(all, new File(System.getProperty("pictures"), "handset-" + what.name().toLowerCase() + ".png"));
            }
            table.close();
        } finally {
            shots.close();
        }
    }

    /** The phone on the model page is never cut off while it's turning. */
    @Test
    void turns() throws Exception {
        Shots shots = new Shots("turns");
        try {
            Turntable table = new Turntable();
            for (Handset what : Handset.LIST) for (int open = 0; open <= (what.folds() ? 2 : 0); open++) {
                float unfolded = open / 2F, wide = (open == 0 ? what.size.wide() : 220) - 12, high = 58;
                Wear wear = new Wear(what, what.sold[0], open > 0);
                for (int turn = 0; turn < 360; turn += 10) {
                    table.draw(Math.round(wide * 4), Math.round(high * 4), turn, SettingsPage.TILT, 0, SettingsPage.size(Model.of(what), unfolded, wide, high), wear, unfolded, false, null);
                    BufferedImage image = Studio.read(table.picture());
                    int right = image.getWidth() - 1, bottom = image.getHeight() - 1;
                    boolean cut = false, there = false;
                    for (int x = 0; x <= right; x++) {
                        cut |= image.getRGB(x, 0) >>> 24 != 0 || image.getRGB(x, bottom) >>> 24 != 0;
                        there |= image.getRGB(x, bottom / 2) >>> 24 != 0;
                    }
                    for (int y = 0; y <= bottom; y++) cut |= image.getRGB(0, y) >>> 24 != 0 || image.getRGB(right, y) >>> 24 != 0;
                    assertTrue(there, what + " isn't there at " + turn);
                    assertTrue(!cut, what + " is cut off at " + turn + ", open " + unfolded);
                }
            }
            table.close();
        } finally {
            shots.close();
        }
    }

    /** Every color is there for every model, and a new model keeps the color. */
    @Test
    void colors() throws Exception {
        Shots shots = new Shots("colors");
        try {
            Phone phone = shots.phone;
            phone.look().handset = Handset.SEVENTEEN;
            phone.look().shade = Finish.ROYAL_BLUE;
            phone.open(App.SETTINGS, "body");
            shots.finger.pause(900);
            shots.take("the page");
            phone.page().slide(70);
            shots.finger.pause(300);
            shots.take("the colors");
            phone.page().slide(110);
            shots.finger.pause(300);
            shots.take("the models");
            for (Object[] one : new Object[][]{{Handset.FOUR, Finish.WHITE}, {Handset.FOUR, Finish.HOT_PINK}, {Handset.FIVE_S, Finish.MINT}, {Handset.ORIGINAL, Finish.SUNFLOWER}, {Handset.PRO_17, Finish.VIOLET}, {Handset.DUO, Finish.EMERALD}}) {
                phone.look().shade = (Finish) one[1];
                phone.become((Handset) one[0]);
                assertEquals(one[1], phone.look().finish());
                phone.open(App.SETTINGS, "body");
                shots.finger.pause(700);
                shots.take(((Handset) one[0]).title + " " + ((Finish) one[1]).title);
            }
        } finally {
            shots.close();
        }
    }

    /** What the player sees, with the home screen, the lock screen and an app. */
    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void fronts() throws Exception {
        Shots shots = new Shots("fronts");
        try {
            for (Handset what : Handset.LIST) {
                shots.phone.look().handset = what;
                shots.phone.look().shade = what.sold[what.sold.length > 1 ? 1 : 0];
                shots.finger.pause(300);
                shots.large("fronts-" + what.name().toLowerCase());
            }
        } finally {
            shots.close();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void narrow() throws Exception {
        rooms(Handset.PRO_16, false);
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void small() throws Exception {
        rooms(Handset.FIVE_S, false);
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void first() throws Exception {
        rooms(Handset.ORIGINAL, false);
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void closed() throws Exception {
        rooms(Handset.DUO, false);
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void open() throws Exception {
        rooms(Handset.DUO, true);
    }

    /** Everything there is, on one of them. */
    private static void rooms(Handset what, boolean open) throws Exception {
        Shots shots = new Shots("rooms-" + what.name().toLowerCase() + (open ? "-open" : ""));
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        if (open) {
            shots.wide = 840;
            shots.across = 3;
        }
        try {
            phone.look().handset = what;
            phone.look().shade = what.sold[0];
            phone.look().opened = open;
            finger.pause(300);
            shots.news();
            Layout layout = phone.home.layout();
            shots.take("home");
            var page = Home.class.getDeclaredField("page");
            page.setAccessible(true);
            page.setInt(phone.home, layout.pages.size() + Home.SHOWN - 1 - (layout.pages.size() + Home.SHOWN - 1) % Home.SHOWN);
            finger.pause(600);
            shots.take("library");
            page.setInt(phone.home, 0);
            layout.fold(layout.with(App.NOTES), layout.with(App.CLOCK), "Tools");
            finger.pause(700);
            Home.Place at = phone.home.place(App.NOTES);
            shots.take("a folder");
            finger.click(at.x(), at.y());
            finger.pause(500);
            shots.take("open");
            phone.home.shut();
            var editing = Home.class.getDeclaredField("editing");
            editing.setAccessible(true);
            editing.setBoolean(phone.home, true);
            finger.pause(400);
            shots.take("shaking");
            phone.home.done();
            phone.home.customize();
            finger.pause(500);
            shots.take("looks");
            phone.home.done();
            finger.lock();
            shots.take("lock");
            finger.set("locked", false);
            phone.lift = 1;
            finger.pause(300);
            phone.shade.open(Shade.Over.CONTROLS);
            finger.pause(600);
            shots.take("controls");
            phone.shade.over = Shade.Over.NONE;
            finger.pause(600);
            for (App app : App.values()) {
                if (app.site != null) continue;
                if (app.extra()) phone.home.install(app);
            }
            finger.pause(2200);
            for (App app : App.values()) {
                if (app.site != null || app == App.DEBUGGER) continue;
                phone.open(app);
                finger.pause(700);
                shots.take(app.title());
                if (app != App.SETTINGS) continue;
                phone.open(App.SETTINGS, "body");
                finger.pause(400);
                shots.take("model");
                phone.page().slide(75);
                finger.pause(200);
                shots.take("models");
            }
            phone.shade.open(Shade.Over.APPS);
            finger.pause(700);
            shots.take("apps");
        } finally {
            shots.close();
        }
    }
}
