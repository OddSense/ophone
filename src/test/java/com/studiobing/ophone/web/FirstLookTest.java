package com.studiobing.ophone.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.shows;
import static com.studiobing.ophone.web.ChromeTest.tab;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** What a guest gets to see first in every app from the App Store, and whether the phone finds out when somebody who was signed in isn't anymore. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class FirstLookTest {
    private static final List<List<Site>> GROUPS = List.of(
        List.of(Site.GEMINI, Site.NETFLIX, Site.CHESS, Site.AMAZON, Site.GMAIL, Site.VOICE, Site.SPOTIFY),
        List.of(Site.SNAPCHAT, Site.PRIME, Site.NYTGAMES, Site.DOORDASH, Site.HULU, Site.YTMUSIC),
        List.of(Site.CAPCUT, Site.DISNEY, Site.ROBLOX, Site.DUOLINGO, Site.MAX),
        List.of(Site.PEACOCK, Site.APPLETV, Site.LIBBY, Site.TWITCH, Site.UBER),
        List.of(Site.TUBI, Site.PLUTO, Site.PARAMOUNT, Site.CRUNCHYROLL, Site.UBEREATS));

    private static void save(Web web, Site site, String name) throws Exception {
        String folder = System.getProperty("pictures");
        BufferedImage[] last = {null};
        until("a picture of " + site, 15, () -> web.frames.take(site, (pixels, width, height) -> {
            last[0] = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < width * height; i++) last[0].setRGB(i % width, i / width, (pixels.get(i * 4) & 255) << 16 | (pixels.get(i * 4 + 1) & 255) << 8 | pixels.get(i * 4 + 2) & 255);
        }));
        if (folder != null) javax.imageio.ImageIO.write(last[0], "png", new File(folder, "first-" + site.id + "-" + name + ".png"));
    }

    /** @param was whether the phone thinks that somebody's signed in */
    private static void look(boolean was, boolean dark, String name) throws Exception {
        List<String> all = new CopyOnWriteArrayList<>(), wrong = new CopyOnWriteArrayList<>();
        List<Thread> threads = new ArrayList<>();
        String only = System.getProperty("only");
        for (List<Site> group : GROUPS) {
            Thread thread = new Thread(() -> {
                Web web = null;
                try {
                    var memory = new ChromeTest.Remembers();
                    web = new Web(ChromeTest.folder("first"), memory, List.of("--mute-audio"));
                    Web in = web;
                    in.dark(dark);
                    for (Site site : group) {
                        if (only != null && !("," + only + ",").contains("," + site.id + ",")) continue;
                        try {
                            if (was) memory.linked.add(site);
                            in.open(site);
                            until(site + " opens", 40, () -> shows(in, site));
                            Thread.sleep(was ? 9000 : 8000);
                            until(site + " opens again", 20, () -> shows(in, site));
                            Tab tab = tab(in);
                            // These two show where the computer is.
                            if (!was && site != Site.AMAZON && site != Site.UBER) save(in, site, name);
                            all.add(site.id + ": " + (tab.computer ? "computer " : "phone ") + (in.sideways() ? "wide " : "") + (in.checks(site) ? "ASKS " : "") + (was ? "still linked " + memory.linked(site) : "") + " \"" + tab.title + "\" " + tab.url.replaceFirst("\\?.*", "?")
                                + " page " + js(tab, "document.documentElement.scrollWidth+' of '+innerWidth"));
                            if (!was && memory.linked(site)) wrong.add(site.id + " takes a guest for a member");
                        } catch (Exception | AssertionError e) {
                            wrong.add(site.id + " " + e);
                        }
                        in.end(site);
                    }
                } catch (Exception e) {
                    wrong.add(group + " " + e);
                } finally {
                    if (web != null) web.close();
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) thread.join();
        all.stream().sorted().forEach(line -> System.out.println("LIVE " + line));
        assertEquals(List.of(), List.copyOf(wrong));
    }

    @Test
    void guests() throws Exception {
        look(false, true, "dark");
    }

    @Test
    void guestsInLight() throws Exception {
        look(false, false, "light");
    }

    @Test
    void signedOut() throws Exception {
        look(true, true, "");
    }
}
