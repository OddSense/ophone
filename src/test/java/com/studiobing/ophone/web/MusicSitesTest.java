package com.studiobing.ophone.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.List;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.tab;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The real music sites as a guest and without sound: press play, close the app, and use the buttons outside of it. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class MusicSitesTest {
    private static void say(Web web, String what) {
        Web.Song song = web.song();
        System.out.println("LIVE " + what + ": " + (song == null ? "nothing" : song.title() + " / " + song.artist() + " / " + Math.round(song.position()) + " of " + Math.round(song.length()) + (song.playing() ? " plays" : " paused")
            + (song.skips() ? " skips" : "") + (song.rewinds() ? " rewinds" : "") + " cover " + song.cover()));
    }

    private static void picture(Web web, Site site, String name) throws Exception {
        java.awt.image.BufferedImage[] last = {null};
        for (int i = 0; i < 100 && last[0] == null; i++) {
            Thread.sleep(30);
            web.frames.take(site, (pixels, width, height) -> {
                last[0] = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
                for (int j = 0; j < width * height; j++) last[0].setRGB(j % width, j / width, (pixels.get(j * 4) & 255) << 16 | (pixels.get(j * 4 + 1) & 255) << 8 | pixels.get(j * 4 + 2) & 255);
            });
        }
        String folder = System.getProperty("pictures");
        if (folder != null && last[0] != null) javax.imageio.ImageIO.write(last[0], "png", new java.io.File(folder, "music-" + site.id + "-" + name + ".png"));
    }

    private static final String PLAYERS = "[...document.querySelectorAll('video,audio')].map(m=>m.tagName+(m.paused?' paused ':' plays ')+m.readyState+' '+Math.round(m.currentTime)+'/'+Math.round(m.duration)+(m.loop?' loop':'')+(m.muted?' muted':'')).join()+' hidden '+document.hidden";

    private static boolean tap(Web web, String find) throws Exception {
        var at = js(tab(web), "(()=>{const e=" + find + ";if(!e)return '';e.scrollIntoView({block:'center'});const b=e.getBoundingClientRect();return b.width?(b.x+b.width/2)+' '+(b.y+b.height/2):''})()");
        if (at == null || at.getAsString().isEmpty()) return false;
        String[] parts = at.getAsString().split(" ");
        double x = Double.parseDouble(parts[0]), y = Double.parseDouble(parts[1]);
        web.touch(Web.Touch.DOWN, x, y);
        Thread.sleep(60);
        web.touch(Web.Touch.UP, x, y);
        return true;
    }

    private static void use(Site site, String start, String play, boolean skips) throws Exception {
        var memory = new ChromeTest.Remembers();
        Web web = new Web(ChromeTest.folder(site.id), memory, List.of("--mute-audio"));
        try {
            web.volume(0.3F);
            web.open(site);
            until("the site opens", 40, () -> tab(web) != null);
            Tab tab = tab(web);
            if (start != null) tab.go(start);
            until("it has loaded", 30, () -> js(tab, "document.readyState+location.protocol").getAsString().startsWith("completehttps") && (start == null || tab.url.equals(start)));
            Thread.sleep(4000);
            picture(web, site, "home");
            System.out.println("LIVE " + site.id + " " + tab.url + " \"" + tab.title + "\" linked " + memory.linked(site) + ", " + js(tab, "[...document.querySelectorAll('button,a,[role=button]')].filter(e=>e.getClientRects().length).slice(0,40).map(e=>(e.getAttribute('aria-label')||e.textContent.trim()).slice(0,24)).join(' | ')").getAsString());
            assertFalse(memory.linked(site));
            System.out.println("LIVE pressed " + tap(web, play));
            for (int i = 0; i < 40 && !web.sings(); i++) Thread.sleep(250);
            Thread.sleep(2500);
            picture(web, site, "plays");
            say(web, "after pressing play");
            System.out.println("LIVE " + js(tab, PLAYERS).getAsString() + " " + tab.url);
            assertTrue(web.sings(), "it plays");
            assertFalse(web.loud(), "a song isn't a video");
            assertFalse(web.song().title().isBlank() || web.song().artist().isBlank(), "what it is");
            assertTrue(web.song().cover().startsWith("https://"), "and what it looks like");
            double before = web.song().position();
            web.leave();
            Thread.sleep(4000);
            say(web, "with the app closed");
            System.out.println("LIVE " + js(tab, PLAYERS).getAsString());
            if (!web.sings()) {
                // YouTube only lets members listen like that on a phone. Then it's gone from the lock screen, and waits in its app.
                assertEquals(Site.YTMUSIC, site);
                assertNull(web.song());
                web.open(site);
                Thread.sleep(2500);
                assertNull(web.song());
                tab.sing(Web.Sing.PLAY);
                for (int i = 0; i < 40 && !web.sings(); i++) Thread.sleep(250);
                Thread.sleep(1500);
                say(web, "opened again");
                assertTrue(web.sings());
            } else assertTrue(web.song().position() > before + 2, "and really moves on");
            web.sing(Web.Sing.PAUSE);
            Thread.sleep(1500);
            say(web, "paused from outside");
            assertFalse(web.sings());
            assertTrue(js(tab, PLAYERS).getAsString().contains("paused"));
            web.sing(Web.Sing.PLAY);
            Thread.sleep(2500);
            say(web, "and on again");
            assertTrue(web.sings());
            assertEquals(skips, web.song().skips(), "whether there's a next one");
            if (!skips) return;
            String title = web.song().title();
            web.sing(Web.Sing.SKIP);
            for (int i = 0; i < 40 && web.song().title().equals(title); i++) Thread.sleep(250);
            Thread.sleep(1500);
            say(web, "the next one");
        } finally {
            web.close();
        }
    }

    @Test
    void spotify() throws Exception {
        use(Site.SPOTIFY, "https://open.spotify.com/album/4LH4d3cOWNNsVw41Gqt2kv", "document.querySelector('[data-testid=\"play-button\"],[data-testid=\"action-bar-row\"] button[aria-label^=\"Play\"],button[aria-label^=\"Play\"]')", false);
    }

    @Test
    void appleMusic() throws Exception {
        use(Site.APPLEMUSIC, "https://music.apple.com/us/album/abbey-road-remastered/1441164426", "[...document.querySelectorAll('[data-testid=\"click-action\"]')].find(e=>/^(play|preview)$/i.test(e.innerText.trim()))", true);
    }

    @Test
    void youTubeMusic() throws Exception {
        use(Site.YTMUSIC, null, "[...document.querySelectorAll('button,a,[role=button]')].find(e=>e.getClientRects().length&&/^play (all$|.)/i.test(e.getAttribute('aria-label')||e.textContent.trim()))", true);
    }
}
