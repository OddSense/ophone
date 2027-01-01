package com.studiobing.ophone.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.tab;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The real sites, without an account and without sound. One class for each, so they run next to each other. */
abstract class LiveTest {
    private static final String PLAYING = "[...document.querySelectorAll('video')].filter(v=>{const b=v.getBoundingClientRect();return !v.paused&&v.readyState>2&&b.top>-200&&b.top<300})";
    private Web web;
    private Site site;

    private void say(String what) {
        System.out.println("LIVE " + site.id + ": " + what);
    }

    private String now() {
        return js(tab(web), PLAYING + ".map(v=>v.currentSrc||v.src).join()").getAsString();
    }

    boolean playing() {
        return tab(web) != null && !now().isEmpty();
    }

    private void save(String name) throws Exception {
        String folder = System.getProperty("pictures");
        if (folder == null) return;
        until("a picture", 5, () -> web.frames.take(site, (pixels, width, height) -> {
            var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < width * height; i++) image.setRGB(i % width, i / width, (pixels.get(i * 4) & 255) << 16 | (pixels.get(i * 4 + 1) & 255) << 8 | pixels.get(i * 4 + 2) & 255);
            try {
                javax.imageio.ImageIO.write(image, "png", new File(folder, "site-" + site.id + "-" + name + ".png"));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }));
    }

    void use(Site which) throws Exception {
        site = which;
        Path folder = ChromeTest.folder(site.id);
        var memory = new ChromeTest.Remembers();
        web = new Web(folder, memory, List.of("--mute-audio"));
        try {
            long start = System.nanoTime();
            web.volume(0.36F);
            web.open(site);
            until("the site opens", 40, () -> tab(web) != null);
            until("a video plays", 40, this::playing);
            say("first video after " + (System.nanoTime() - start) / 1_000_000 + " ms");
            Thread.sleep(1500);
            save("first");
            assertFalse(memory.linked(site));

            long before = web.frames.count();
            Thread.sleep(3000);
            say((web.frames.count() - before) / 3.0 + " pictures a second");
            assertTrue(web.frames.count() - before > 45, "the picture stutters");
            assertEquals("0.36 false", js(tab(web), PLAYING + ".map(v=>v.volume.toFixed(2)+' '+v.muted)[0]").getAsString(), "volume");

            swipe(web);
            save("later");

            web.awake(false);
            until("the video stops", 5, () -> !playing());
            Thread.sleep(300);
            before = web.frames.count();
            Thread.sleep(700);
            assertEquals(before, web.frames.count(), "still sends pictures");
            web.awake(true);
            until("the video goes on", 8, this::playing);
            until("pictures again", 5, () -> web.frames.count() > 0);

            more(web);

            web.leave();
            until("it's closed", 5, () -> tab(web) == null);
            web.open(site);
            until("it's back", 5, () -> tab(web) != null);
            until("the video is too", 8, this::playing);

            web.unlink(site);
            until("signed out", 15, () -> tab(web) == null);
            assertEquals(Web.State.FINE, web.state());
        } finally {
            web.close();
            assertEquals(0, ProcessHandle.allProcesses().filter(p -> p.info().commandLine().orElse("").contains(folder.toString())).count(), "Chrome is still running");
        }
    }

    void swipe(Web web) throws Exception {
        int swiped = 0;
        for (int i = 0; i < 4; i++) if (next(web)) swiped++;
        say(swiped + " of 4 swipes");
        assertTrue(swiped >= 3, "swiping doesn't work");
    }

    boolean next(Web web) throws Exception {
        String last = now();
        web.wheel(Web.WIDTH * 0.5, Web.HEIGHT * 0.62, 1);
        try {
            until("the next video", 8, () -> web.walled(site) || playing() && !now().equals(last));
            Thread.sleep(700);
            return true;
        } catch (AssertionError e) {
            say("a swipe didn't take");
            return false;
        }
    }

    void playsAgain(Web web) throws Exception {
        web.open(site);
        assertFalse(web.walled(site));
        until("it's back", 20, () -> tab(web) != null);
        until("a video plays again", 20, this::playing);
    }

    void more(Web web) throws Exception {
    }

    void picture(String name) throws Exception {
        save(name);
    }
}

@EnabledIfSystemProperty(named = "live", matches = ".+")
class YouTubeTest extends LiveTest {
    @Test
    void works() throws Exception {
        use(Site.YOUTUBE);
    }

    /** An ordinary video, as big as the phone gets. */
    private void wide(Web web) throws Exception {
        Tab tab = tab(web);
        web.go("https://m.youtube.com/watch?v=aqz-KE-bpKQ");
        long[] told = {0};
        until("the video's page", 25, () -> {
            if (!web.feed() && web.url().contains("watch") && js(tab, "[...document.querySelectorAll('video')].some(v=>v.videoWidth>v.videoHeight&&v.currentTime>0.5)").getAsBoolean()) return true;
            if (System.nanoTime() - told[0] < 3_000_000_000L) return false;
            told[0] = System.nanoTime();
            try {
                System.out.println("LIVE youtube: waits at " + web.url() + " " + js(tab, "JSON.stringify([document.readyState,document.title,[...document.querySelectorAll('video')].map(v=>[v.videoWidth,v.videoHeight,v.paused,v.readyState,v.currentTime]),!!document.querySelector('.ad-showing'),document.body.innerText.slice(0,200)])"));
            } catch (AssertionError e) {
                System.out.println("LIVE youtube: waits, and the page changes");
            }
            return false;
        });
        Thread.sleep(1000);
        picture("watch");
        // The first tap only turns the sound on, as nobody tapped on this video to get here. After that, a tap brings the buttons.
        String button = "(b=>{if(!b||getComputedStyle(b).visibility!=='visible')return '';const r=b.getBoundingClientRect();return r.width?(r.left+r.width/2)+' '+(r.top+r.height/2):''})(document.querySelector('button.fullscreen-icon,button[aria-label*=\"ull screen\" i],button[aria-label*=\"ullscreen\" i]'))";
        for (int i = 0; i < 8 && !web.sideways(); i++) {
            String at = js(tab, button).getAsString();
            System.out.println("LIVE youtube: full screen button at '" + at + "'");
            // Not in the middle, where Pause is.
            double x = at.isEmpty() ? 100 : Double.parseDouble(at.split(" ")[0]), y = at.isEmpty() ? 95 : Double.parseDouble(at.split(" ")[1]);
            web.touch(Web.Touch.DOWN, x, y);
            web.touch(Web.Touch.UP, x, y);
            Thread.sleep(at.isEmpty() ? 600 : 1500);
        }
        assertTrue(web.sideways(), "never turned");
        double place = js(tab, "document.querySelector('#movie_player video').currentTime").getAsDouble();
        assertTrue(web.film());
        // On a large window: a sharper page, a sharper version of the video, and all of its pictures, or as sharp as a busy computer can do that.
        web.fine(3180);
        until("the sharp version", 15, () -> js(tab, "document.querySelector('#movie_player video').videoHeight").getAsInt() >= 1080);
        // While it changes to the other version, it says it's at the beginning, for a few seconds on a busy computer. So it has to play again first.
        Thread.sleep(1500);
        until("the sharp version plays", 15, () -> js(tab, "(v=>!v.paused&&v.readyState>2&&v.currentTime>.1)(document.querySelector('#movie_player video'))").getAsBoolean());
        assertFalse(js(tab, "document.querySelector('#movie_player video').paused").getAsBoolean(), "it's paused");
        double now = js(tab, "document.querySelector('#movie_player video').currentTime").getAsDouble();
        System.out.println("LIVE youtube: turned at " + place + ", now at " + now);
        assertTrue(now >= place, "it started over: " + now + " after " + place);
        double pace = 0;
        for (int i = 0; i < 6 && pace < 40; i++) {
            Thread.sleep(1000);
            long before = web.frames.count(), since = System.nanoTime();
            Thread.sleep(2000);
            pace = (web.frames.count() - before) / ((System.nanoTime() - since) / 1e9);
            System.out.printf("LIVE youtube: %.1f pictures a second, %s wide%n", pace, js(tab, "innerWidth*devicePixelRatio").getAsString());
        }
        assertTrue(pace > 40, "only " + pace + " pictures a second");
        picture("wide");
        web.back(() -> {
        });
        until("upright", 6, () -> !web.sideways());
        web.back(() -> {
        });
        until("the videos from before", 20, () -> web.url().contains("shorts"));
        until("they play again", 15, this::playing);
    }

    /** The comments open, and the wheel moves them and not the video. */
    @Override
    void more(Web web) throws Exception {
        Tab tab = tab(web);
        String many = "[...document.querySelectorAll('button[aria-label*=\"comment\" i]')].filter(b=>{const r=b.getBoundingClientRect();return r.width>0&&r.top>0&&r.top<805})";
        for (int i = 0; i < 6; i++) {
            String label = js(tab, many + ".map(b=>b.getAttribute('aria-label'))[0]||''").getAsString();
            System.out.println("LIVE youtube: comments button says '" + label + "'");
            if (label.matches(".*\\d{2}.*|.*[KM].*|.*thousand.*")) break;
            web.flick(true);
            Thread.sleep(2500);
        }
        String[] at = js(tab, "(r=>(r.left+r.width/2)+' '+(r.top+r.height/2))(" + many + "[0].getBoundingClientRect())").getAsString().split(" ");
        double x = Double.parseDouble(at[0]), y = Double.parseDouble(at[1]);
        web.touch(Web.Touch.DOWN, x, y);
        web.touch(Web.Touch.UP, x, y);
        until("the comments are a list", 12, () -> {
            var answer = tab.helper("list(207,600)").join();
            return answer.getAsJsonObject("result").get("value").getAsBoolean();
        });
        Thread.sleep(1500);
        picture("comments");
        String scrolled = "(()=>{let e=document.elementFromPoint(207,600);while(e&&!(e.scrollHeight>e.clientHeight+4&&/auto|scroll/.test(getComputedStyle(e).overflowY)))e=e.parentElement;return e?Math.round(e.scrollTop):-1})()";
        int before = js(tab, scrolled).getAsInt();
        web.wheel(207, 600, 1);
        web.wheel(207, 600, 1);
        until("the comments move", 5, () -> js(tab, scrolled).getAsInt() > before + 50);
        System.out.println("LIVE youtube: comments moved from " + before + " to " + js(tab, scrolled).getAsInt());
        web.back(() -> {
        });
        Thread.sleep(1500);
        wide(web);
    }
}

@EnabledIfSystemProperty(named = "live", matches = ".+")
class TikTokTest extends LiveTest {
    @Test
    void works() throws Exception {
        use(Site.TIKTOK);
    }

    /** Guests get to see a few, and then nothing happens anymore. */
    @Override
    void swipe(Web web) throws Exception {
        int swipes = 0;
        while (!web.walled(Site.TIKTOK) && swipes < 8) {
            next(web);
            swipes++;
        }
        System.out.println("LIVE tiktok: wants an account after " + swipes + " swipes");
        assertTrue(web.walled(Site.TIKTOK), "never asked for an account");
        until("the video stops", 5, () -> tab(web) == null);
        playsAgain(web);
        Thread.sleep(1200);
    }
}

@EnabledIfSystemProperty(named = "live", matches = ".+")
class InstagramTest extends LiveTest {
    @Test
    void works() throws Exception {
        use(Site.INSTAGRAM);
    }
}

/** The whole internet, and the page to sign in to Discord. Nothing's a video, so it only looks at what's there. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class OtherSitesTest {
    private static void save(Web web, Site site, String name) throws Exception {
        String folder = System.getProperty("pictures");
        if (folder == null) return;
        until("a picture", 5, () -> web.frames.take(site, (pixels, width, height) -> {
            var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < width * height; i++) image.setRGB(i % width, i / width, (pixels.get(i * 4) & 255) << 16 | (pixels.get(i * 4 + 1) & 255) << 8 | pixels.get(i * 4 + 2) & 255);
            try {
                javax.imageio.ImageIO.write(image, "png", new File(folder, "site-" + site.id + "-" + name + ".png"));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }));
    }

    @Test
    void work() throws Exception {
        Path folder = ChromeTest.folder("others");
        Web web = new Web(folder, new ChromeTest.Remembers(), List.of("--mute-audio"));
        try {
            web.open(Site.GOOGLE);
            until("Google", 40, () -> tab(web) != null && web.url().contains("google.com") && js(tab(web), "document.readyState").getAsString().equals("complete"));
            Tab tab = tab(web);
            Thread.sleep(1500);
            assertEquals(Web.WIDTH + " " + (Web.HEIGHT - Web.BAR), js(tab, "innerWidth+' '+innerHeight").getAsString());
            save(web, Site.GOOGLE, "first");
            web.go("example.com");
            until("a website by its address", 20, () -> web.url().startsWith("https://example.com") && js(tab, "document.title").getAsString().equals("Example Domain"));
            if (System.getProperty("only") == null) web.go("minecraft copper golem");
            else web.go("https://www.google.com/");
            until("looking something up", 20, () -> web.url().contains("google.com") && js(tab, "document.readyState").getAsString().equals("complete"));
            Thread.sleep(1500);
            System.out.println("LIVE google: looked something up and got '" + js(tab, "document.title").getAsString() + "'");
            save(web, Site.GOOGLE, "search");
            int before = js(tab, "Math.round(scrollY)").getAsInt();
            web.wheel(200, 400, 2);
            Thread.sleep(700);
            System.out.println("LIVE google: scrolled from " + before + " to " + js(tab, "Math.round(scrollY)").getAsInt());
            web.back(() -> {
            });
            until("one page back", 15, () -> web.url().startsWith("https://example.com"));
            web.go("en.m.wikipedia.org/wiki/Minecraft");
            until("a long page", 25, () -> web.url().contains("wikipedia.org") && js(tab, "document.readyState").getAsString().equals("complete"));
            Thread.sleep(1500);
            web.wheel(200, 400, 3);
            save(web, Site.GOOGLE, "wiki");
            until("the page scrolls", 5, () -> js(tab, "scrollY").getAsDouble() > 100);
            save(web, Site.GOOGLE, "wiki");

            web.open(Site.DISCORD);
            until("Discord's sign-in", 40, () -> tab(web) != null && tab(web) != tab && js(tab(web), "!!document.querySelector('input[name=email]')").getAsBoolean());
            Thread.sleep(1500);
            save(web, Site.DISCORD, "login");
            assertFalse(web.typing() && !js(tab(web), "!!document.activeElement").getAsBoolean());
            long memory = ProcessHandle.allProcesses().filter(p -> p.info().commandLine().orElse("").contains(folder.toString())).mapToLong(p -> {
                try (var out = new ProcessBuilder("ps", "-o", "rss=", "-p", String.valueOf(p.pid())).start().inputReader()) {
                    return Long.parseLong(out.readLine().strip());
                } catch (Exception e) {
                    return 0;
                }
            }).sum() / 1024;
            System.out.println("LIVE Chrome uses " + memory + " MB with Google and Discord open");
        } finally {
            web.close();
        }
        assertEquals(0, ProcessHandle.allProcesses().filter(p -> p.info().commandLine().orElse("").contains(folder.toString())).count(), "Chrome is still running");
    }
}

/** The two that talk back, up to where an account is needed. */
class AssistantsTest {
    /** Nothing can be asked in the middle of a page change. */
    private static boolean done(Tab tab) {
        try {
            return js(tab, "document.readyState").getAsString().equals("complete");
        } catch (AssertionError e) {
            return false;
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "live", matches = ".+")
    void open() throws Exception {
        Path folder = ChromeTest.folder("assistants");
        ChromeTest.Remembers remembers = new ChromeTest.Remembers();
        // The page itself has to say that nobody is signed in.
        remembers.linked.add(Site.CHATGPT);
        Web web = new Web(folder, remembers, List.of("--mute-audio"));
        try {
            Tab last = null;
            for (Site site : List.of(Site.CHATGPT, Site.CLAUDE)) {
                Tab before = last;
                web.open(site);
                until(site.title, 40, () -> tab(web) != null && tab(web) != before && done(tab(web)));
                last = tab(web);
                Thread.sleep(6000);
                assertFalse(remembers.linked(site), site.title + " says somebody is signed in");
                System.out.println("LIVE " + site.id + ": " + js(last, """
                    JSON.stringify({url: location.href, title: document.title, size: innerWidth + ' ' + innerHeight, wide: document.documentElement.scrollWidth,
                    text: document.body.innerText.slice(0, 500), fields: [...document.querySelectorAll('input,textarea,[contenteditable=true]')].map(e => e.tagName + ' ' + (e.id || e.name || e.type) + ' ' + Math.round(e.getBoundingClientRect().width))})""").getAsString());
                String folderOf = System.getProperty("pictures");
                if (folderOf != null) web.frames.take(site, (pixels, width, height) -> {
                    var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
                    for (int i = 0; i < width * height; i++) image.setRGB(i % width, i / width, (pixels.get(i * 4) & 255) << 16 | (pixels.get(i * 4 + 1) & 255) << 8 | pixels.get(i * 4 + 2) & 255);
                    try {
                        javax.imageio.ImageIO.write(image, "png", new File(folderOf, "site-" + site.id + "-first.png"));
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
            }
        } finally {
            web.close();
        }
    }
}
