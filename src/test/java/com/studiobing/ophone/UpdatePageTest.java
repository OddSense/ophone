package com.studiobing.ophone;

import com.studiobing.ophone.update.Github;
import com.studiobing.ophone.update.Updater;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** A newer version as the player sees it, from a made-up GitHub. The game is never really closed or started here. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class UpdatePageTest {
    private static final String NEEDS = "{\"minecraft\":\"~1.21.11\"}";

    @Test
    void update() throws Exception {
        try (Github github = new Github("0.13.0")) {
            Shots shots = new Shots("update");
            Phone phone = shots.phone;
            Finger finger = shots.finger;
            AtomicInteger ready = new AtomicInteger(), stopped = new AtomicInteger();
            boolean[] works = {false};
            phone.update.ready = old -> {
                assertEquals(github.jar, old);
                ready.incrementAndGet();
                return works[0];
            };
            phone.update.stop = stopped::incrementAndGet;
            // Without a newer one, nothing says anything.
            phone.update.tick();
            assertEquals(0, phone.unread(App.SETTINGS));
            shots.take("before");

            byte[] file = Github.jar("0.14.0", NEEDS, 240_000);
            github.release("0.14.0", file, "Photos in Cubit show who is in them\nPhotos show the name of the server");
            Updater updater = github.updater("0.13.0");
            phone.update.start(updater);
            finger.until("found", 20, () -> {
                phone.update.tick();
                return phone.unread(App.SETTINGS) == 1;
            });
            phone.update.tick();
            finger.pause(400);
            assertEquals(1, phone.notices.count(App.SETTINGS));
            shots.take("a banner and a red number");
            shots.large("banner");
            assertEquals(0, github.loaded.get(), "only when the player wants it");
            phone.notices.hide();
            finger.pause(600);
            finger.icon(App.SETTINGS);
            finger.pause(600);
            shots.take("settings");
            shots.large("settings");

            // One press installs it.
            github.slow = 45;
            finger.click(39, Canvas.LARGE + 3 + 17 + 5 + 6);
            finger.until("on its way", 20, () -> updater.part() > 0.4F);
            assertEquals(0, phone.unread(App.SETTINGS));
            shots.take("installing");
            shots.large("installing");
            finger.until("installed", 30, () -> updater.state() == Updater.State.READY);
            phone.update.tick();
            finger.pause(500);
            assertTrue(Files.exists(github.mods.resolve("ophone-0.14.0.jar")));
            assertEquals(0, phone.notices.count(App.SETTINGS), "they're looking at it");
            shots.take("a new button");
            shots.large("ready");
            float button = button(3);
            finger.click(39, button);
            finger.pause(500);
            shots.take("a warning");
            shots.large("warning");
            assertEquals(0, ready.get() + stopped.get());
            // Not now.
            finger.click(39 - 13, 78 + 9);
            finger.pause(500);
            assertEquals(0, ready.get() + stopped.get());
            shots.take("not now");
            finger.click(39, button);
            finger.pause(500);
            finger.click(39 + 13, 78 + 9);
            finger.pause(500);
            assertEquals(1, ready.get());
            assertEquals(0, stopped.get(), "it couldn't be opened again, so it stays open");
            shots.take("only closing works here");
            finger.click(39, button);
            finger.pause(500);
            shots.take("the other question");
            finger.click(39 + 13, 78 + 9);
            finger.pause(500);
            assertEquals(1, stopped.get());
            assertEquals(1, ready.get());

            phone.back();
            finger.pause(500);
            shots.take("still to do");
            shots.close();
        }
    }

    /** The other way: a press on the message at the top of the glass, and a restart that works. */
    @Test
    void banner() throws Exception {
        try (Github github = new Github("0.13.0")) {
            Shots shots = new Shots("update-banner");
            Phone phone = shots.phone;
            Finger finger = shots.finger;
            AtomicInteger ready = new AtomicInteger(), stopped = new AtomicInteger();
            phone.update.ready = old -> ready.incrementAndGet() > 0;
            phone.update.stop = stopped::incrementAndGet;
            phone.look().dark = true;
            phone.look().automatic = false;
            github.release("0.14.0", Github.jar("0.14.0", NEEDS, 100), "");
            Updater updater = github.updater("0.13.0");
            phone.update.start(updater);
            finger.until("found", 20, () -> {
                phone.update.tick();
                return updater.state() == Updater.State.THERE;
            });
            phone.update.tick();
            finger.pause(400);
            Notices.Notice banner = phone.notices.banner();
            assertNotNull(banner);
            assertEquals("oPhone 0.14.0 is available", banner.text());
            phone.notices.open(banner);
            finger.until("installed", 20, () -> {
                phone.update.tick();
                return updater.state() == Updater.State.READY;
            });
            finger.pause(600);
            shots.take("dark");
            shots.large("dark");
            finger.click(39, button(0));
            finger.pause(500);
            finger.click(39 + 13, 78 + 9);
            finger.pause(300);
            assertEquals(1, ready.get());
            assertEquals(1, stopped.get());

            // When there's nothing newer.
            github.release("0.13.0", new byte[0], "");
            phone.update.start(github.updater("0.13.0"));
            finger.icon(App.SETTINGS);
            finger.pause(400);
            phone.page().slide(60);
            finger.pause(400);
            shots.take("in the list");
            phone.open(App.SETTINGS, "update");
            finger.pause(900);
            shots.take("up to date");
            github.code = 500;
            phone.update.start(github.updater("0.13.0"));
            phone.home();
            finger.pause(300);
            phone.open(App.SETTINGS, "update");
            finger.pause(900);
            shots.take("no answer");

            // One that can't be installed here.
            github.code = 200;
            github.release("0.15.0", Github.jar("0.15.0", "{\"minecraft\":\"~26.3\"}", 100), "");
            Updater other = github.updater("0.13.0");
            phone.update.start(other);
            phone.home();
            finger.pause(300);
            phone.open(App.SETTINGS, "update");
            finger.until("found", 20, () -> other.state() == Updater.State.THERE);
            finger.pause(300);
            shots.take("found on the page");
            phone.update.install();
            finger.until("it doesn't fit", 20, () -> other.state() == Updater.State.FAILED);
            finger.pause(300);
            shots.take("not for this game");
            shots.close();
        }
    }

    /** Where the button on the page is, below so many lines about what's new. */
    private static float button(int lines) {
        return Canvas.LIST + 3 + 19 + (lines == 0 ? 0 : lines * 4.3F + 3) + 6;
    }
}
