package com.studiobing.ophone.web;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The finger and the keys, on a made-up site with one of everything. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class ChromeTest {
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><style>body{margin:0;height:100vh;overflow:hidden;font:20px sans-serif}
        #feed{height:805px;overflow-y:scroll;scroll-snap-type:y mandatory}#feed>div{height:805px;scroll-snap-align:start;scroll-snap-stop:always}
        #list{position:fixed;top:400px;left:0;width:414px;height:300px;overflow-y:auto;background:#fff}#list>p{height:60px;margin:0}
        #text{position:fixed;top:20px;left:20px;width:300px;height:40px}#pop{position:fixed;top:80px;left:20px;width:120px;height:40px}#ask{position:fixed;top:140px;left:20px;width:120px;height:40px}</style>
        <div id=feed></div><input id=text><a id=pop target=_blank href="/other">other</a><button id=ask onclick="window.sure=confirm('sure?')">ask</button>
        <script>for(let i=0;i<9;i++){const d=document.createElement('div');d.style.background='hsl('+i*40+' 80% 50%)';d.append(document.createElement('video'));feed.append(d)}
        text.addEventListener('keydown',e=>{if(e.key=='Enter')window.entered=text.value})
        window.comments=()=>{const l=document.createElement('div');l.id='list';for(let i=0;i<40;i++){const p=document.createElement('p');p.textContent='comment '+i;l.append(p)}document.body.append(l)}
        document.cookie='me=1;max-age=9999';localStorage.me=1</script>""";
    private static HttpServer server;
    private static Web web;
    private static Path profile;

    static final class Remembers implements Web.Memory {
        final Set<Site> linked = EnumSet.noneOf(Site.class), answered = EnumSet.noneOf(Site.class);

        @Override
        public boolean answered(Site site) {
            return answered.contains(site);
        }

        @Override
        public void answered(Site site, boolean is) {
            if (is) answered.add(site);
            else answered.remove(site);
        }

        @Override
        public boolean linked(Site site) {
            return linked.contains(site);
        }

        @Override
        public void linked(Site site, boolean is) {
            if (is) linked.add(site);
            else linked.remove(site);
        }
    }

    /** With the Chrome from one folder and everything it saves in another. */
    static Path folder(String name) throws Exception {
        Path folder = Files.createTempDirectory("ophone-" + name);
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        return folder;
    }

    static void until(String what, int seconds, BooleanSupplier done) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (!done.getAsBoolean()) {
            if (System.nanoTime() > end) throw new AssertionError("Never happened: " + what);
            Thread.sleep(20);
        }
    }

    static Tab tab(Web web) {
        try {
            var field = Web.class.getDeclaredField("open");
            field.setAccessible(true);
            return (Tab) field.get(web);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** The one that's open is asked for once, as it can change at any moment. */
    static boolean shows(Web web, Site site) {
        Tab tab = tab(web);
        return tab != null && tab.site == site;
    }

    static JsonElement js(Tab tab, String code) {
        try {
            JsonObject answer = tab.send("Runtime.evaluate", "expression", code, "returnByValue", true).get(10, TimeUnit.SECONDS);
            return answer.getAsJsonObject("result").get("value");
        } catch (Exception e) {
            throw new AssertionError(code, e);
        }
    }

    /** Nothing can be asked in the middle of a page change. */
    private static String where(Tab tab) {
        try {
            return js(tab, "location.pathname").getAsString();
        } catch (AssertionError e) {
            return "";
        }
    }

    private static String site() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @BeforeAll
    static void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = (exchange.getRequestURI().getPath().equals("/other") ? "<title>other</title><p>other" : PAGE).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        profile = folder("finger");
        web = new Web(profile, new Remembers(), List.of("--mute-audio"));
        assertTrue(web.ready());
        web.open(Site.YOUTUBE);
        until("the site opens", 40, () -> tab(web) != null);
        tab(web).send("Page.navigate", "url", site() + "/shorts/1");
        until("the page is there", 15, () -> js(tab(web), "document.readyState+location.host").getAsString().startsWith("complete127"));
        until("it's painted, before that a browser ignores every tap", 15, () -> js(tab(web), "performance.getEntriesByType('paint').length").getAsInt() > 0);
        Thread.sleep(100);
    }

    @AfterAll
    static void stop() {
        long before = System.nanoTime();
        web.close();
        System.out.println("closing took " + (System.nanoTime() - before) / 1_000_000 + " ms");
        server.stop(0);
        assertEquals(0, ProcessHandle.allProcesses().filter(p -> p.info().commandLine().orElse("").contains(profile.toString())).count(), "Chrome is still running");
    }

    private static void tap(double x, double y) {
        web.touch(Web.Touch.DOWN, x, y);
        web.touch(Web.Touch.UP, x, y);
    }

    @Test
    void everythingAFingerDoes() throws Exception {
        Tab tab = tab(web);
        // Writing.
        assertFalse(web.typing());
        tap(100, 40);
        until("the game knows about the text field", 5, web::typing);
        web.type("hello");
        web.type(" wörld 😀");
        web.key(Web.Key.BACKSPACE, 0);
        web.type("!");
        web.key(Web.Key.ENTER, 0);
        until("enter", 5, () -> js(tab, "window.entered||''").getAsString().equals("hello wörld !"));
        web.edit("selectAll");
        until("it's selected", 5, () -> js(tab, "text.selectionEnd-text.selectionStart").getAsInt() == 13);
        CompletableFuture<String> copied = new CompletableFuture<>();
        web.selected(copied::complete);
        assertEquals("hello wörld !", copied.get(5, TimeUnit.SECONDS));
        web.key(Web.Key.BACKSPACE, 0);
        until("everything's deleted", 5, () -> js(tab, "text.value").getAsString().isEmpty());

        // Swiping.
        tap(300, 300);
        js(tab, "document.activeElement.blur()");
        until("the game knows writing is over", 5, () -> !web.typing());
        until("the game knows it's one video after the other", 5, web::feed);
        for (int video = 1; video <= 3; video++) {
            int at = video;
            web.wheel(200, 500, 1);
            until("video " + at, 5, () -> js(tab, "Math.round(feed.scrollTop/805*100)").getAsInt() == at * 100);
            Thread.sleep(400);
        }
        web.wheel(200, 500, -1);
        until("back to video 2", 5, () -> js(tab, "Math.round(feed.scrollTop/805*100)").getAsInt() == 200);
        Thread.sleep(400);
        // A trackpad: lots of little pushes in under half a second are one swipe.
        for (int i = 0; i < 25; i++) {
            web.wheel(200, 500, 0.12);
            Thread.sleep(10);
        }
        Thread.sleep(900);
        assertEquals(300, js(tab, "Math.round(feed.scrollTop/805*100)").getAsInt(), "one swipe on a trackpad");

        // The same place on an ordinary page only scrolls, however far the wheel turns.
        js(tab, "history.pushState(0,'','/watch');feed.style.scrollSnapType='none'");
        until("the game knows it's an ordinary page", 5, () -> !web.feed());
        web.wheel(200, 500, 1);
        Thread.sleep(700);
        assertEquals(300 * 805 / 100 + 110, js(tab, "Math.round(feed.scrollTop)").getAsInt(), "one notch on an ordinary page");
        js(tab, "history.back();feed.style.scrollSnapType='y mandatory';feed.scrollTop=805*3");
        until("videos again", 5, web::feed);

        // Comments.
        js(tab, "comments()");
        web.wheel(200, 500, 1);
        web.wheel(200, 500, 1);
        until("the comments move", 5, () -> js(tab, "list.scrollTop").getAsInt() >= 200);
        assertEquals(300, js(tab, "Math.round(feed.scrollTop/805*100)").getAsInt(), "the video stays");
        js(tab, "list.remove()");

        // Questions nobody can see.
        tap(60, 160);
        until("the question is answered", 5, () -> js(tab, "String(window.sure)").getAsString().equals("true"));

        // Sites that want to go to an app store.
        js(tab, "window.still=1;location.href='https://apps.apple.com/us/app/tiktok/id835599320'");
        Thread.sleep(700);
        assertEquals("1/shorts/1", js(tab, "window.still+location.pathname").getAsString(), "it went to the store");
        js(tab, "window.open('https://play.google.com/store/apps/details?id=com.zhiliaoapp.musically')");
        Thread.sleep(700);
        assertEquals("1/shorts/1", js(tab, "window.still+location.pathname").getAsString(), "it went to the store in a new tab");

        // Links that want a new tab, and the way back.
        tap(60, 100);
        until("the link opens here", 8, () -> where(tab).equals("/other"));
        web.back(() -> {
        });
        until("back", 8, () -> where(tab).equals("/shorts/1"));

        // Signing out.
        assertEquals("me=1 1", js(tab, "document.cookie+' '+localStorage.me").getAsString());
        tab.send("Storage.clearDataForOrigin", "origin", site(), "storageTypes", "all").get(5, TimeUnit.SECONDS);
        assertEquals(" undefined", js(tab, "document.cookie+' '+localStorage.me").getAsString(), "nothing is left after signing out");
    }

    /** Closing the window to sign in relies on the note Chrome leaves about who's using the folder. */
    @Test
    void knowsWhoUsesTheFolder() throws Exception {
        assertTrue(Lock.used(profile.resolve("profile")));
        long id = Lock.owner(profile.resolve("profile"));
        assertTrue(ProcessHandle.of(id).orElseThrow().info().commandLine().orElse("").contains(profile.toString()), "program " + id);
    }

    /** A crash of the game can't tell Chrome anything. */
    @Test
    void closesWithTheGame() throws Exception {
        Path folder = folder("crash");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process game = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), Crash.class.getName(), folder.toString()).redirectErrorStream(true).start();
        assertNotNull(game.inputReader().lines().filter(line -> line.equals("open")).findFirst().orElse(null));
        BooleanSupplier running = () -> ProcessHandle.allProcesses().anyMatch(p -> p.info().commandLine().orElse("").contains(folder.toString()) && p.pid() != game.pid());
        assertTrue(running.getAsBoolean());
        game.destroyForcibly().waitFor();
        until("Chrome goes too", 10, () -> !running.getAsBoolean());
    }

    static final class Crash {
        public static void main(String[] args) throws Exception {
            new Chrome(Download.find(Path.of(args[0])), Path.of(args[0], "profile"), List.of("--mute-audio"));
            System.out.println("open");
            Thread.sleep(60_000);
        }
    }
}
