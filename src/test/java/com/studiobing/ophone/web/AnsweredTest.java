package com.studiobing.ophone.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.tab;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A made-up site that asks who's there, and only believes the answer from the browser that gave it. The phone used to be another one, so it was asked over and over. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class AnsweredTest {
    private static final List<String> ABOUT = List.of("user-agent", "sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform", "sec-ch-ua-platform-version", "sec-ch-ua-arch", "sec-ch-ua-bitness",
        "sec-ch-ua-model", "sec-ch-ua-wow64", "sec-ch-ua-form-factors", "sec-ch-ua-full-version-list", "accept-language");
    /** As wide as Uber Eats is for computers, with what it has at the top there. */
    private static final String WIDE = """
        <!doctype html><meta name=viewport content="width=device-width"><title>Food</title>
        <style>*{box-sizing:border-box}body{margin:0;font:16px sans-serif}header{position:absolute;top:0;left:0;width:100%}.bar{min-width:1024px;height:64px;display:flex;align-items:center;padding:0 40px;background:#06c167}
        .bar>*{flex:none;height:36px;margin-right:20px;border:0;border-radius:18px;background:#fff;display:block;line-height:36px;text-align:center}main{min-width:1024px;padding:90px 40px}
        .row{display:flex}.row>*{flex:none;height:56px;border:1px solid;margin:0 8px 8px 0}</style>
        <header><div class=bar><button style="width:20px" aria-label=Menu>=</button><a href="/" style="width:90px"><svg aria-label="Uber Eats"></svg></a><button style="width:168px">Delivery</button><button style="width:190px">Address</button>
        <input style="width:199px" placeholder="Search"><button id=cart style="width:40px" onclick="document.title='cart'">0</button><a href="/in" style="width:60px">Log in</a><a href="/up" style="width:80px">Sign up</a></div></header>
        <script>setTimeout(() => {document.getElementById('cart').style.width = '110px'}, 900)</script>
        <main><form><div class=row><input placeholder="Enter delivery address" style="width:500px"><button type=button style="width:168px">Deliver now</button><button type=button id=go style="width:132px">Search here</button></div></form><p>Stores</p></main>""";
    private final Map<String, Map<String, String>> seen = new ConcurrentHashMap<>();
    private Path folder;
    private ChromeTest.Remembers memory;
    private Web web;
    private HttpServer server;

    @BeforeEach
    void start() throws Exception {
        folder = ChromeTest.folder("answered");
        memory = new ChromeTest.Remembers();
        // The real one is never asked, and can't come in between.
        web = new Web(folder, memory, List.of("--mute-audio", "--host-resolver-rules=MAP *.ubereats.com ~NOTFOUND"));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath(), cookies = String.valueOf(exchange.getRequestHeaders().getFirst("Cookie"));
            Map<String, String> who = who(exchange);
            String pass = "pass=" + Integer.toHexString(who.toString().hashCode());
            seen.put(path, who);
            // Whoever opens this has answered.
            if (path.equals("/window")) exchange.getResponseHeaders().add("Set-Cookie", pass + "; Max-Age=99999; Path=/");
            boolean known = cookies.contains(pass) || path.equals("/window");
            byte[] page = (path.startsWith("/wide") ? WIDE : "<!doctype html><title>" + (known ? "Welcome" : "Just a moment...") + "</title>").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.getResponseHeaders().add("Accept-CH", String.join(", ", ABOUT.subList(1, ABOUT.size() - 1)));
            exchange.getResponseHeaders().add("Critical-CH", String.join(", ", ABOUT.subList(1, ABOUT.size() - 1)));
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        web.close();
        server.stop(0);
    }

    /** The window can't be seen in this test and says so, which the real one doesn't. */
    private static Map<String, String> who(HttpExchange exchange) {
        Map<String, String> who = new TreeMap<>();
        for (String name : ABOUT) who.put(name, String.valueOf(exchange.getRequestHeaders().getFirst(name)).replace("HeadlessChrome", "Chrome"));
        return who;
    }

    private String page(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    /** Opens the window, answers there, and says it's done. */
    private void answer(boolean lasting) throws Exception {
        Process window = new ProcessBuilder(Download.find(folder).toString(), "--headless=new", "--user-data-dir=" + folder.resolve("profile"), "--use-mock-keychain", "--no-first-run", "--mute-audio", page("/window"))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        set("verifying", true);
        set("lasting", lasting);
        web.watch(window, Site.UBEREATS);
        until("it's answered", 20, () -> seen.containsKey("/window"));
        Thread.sleep(1500);
        web.doneSigningIn(Site.UBEREATS);
        until("the window's closed", 15, () -> web.state() == Web.State.FINE);
        assertFalse(web.verifying());
        assertFalse(memory.linked(Site.UBEREATS), "that wasn't an account");
    }

    private void set(String name, boolean to) throws Exception {
        var field = Web.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(web, to);
    }

    /** What the made-up site says to the phone. */
    private String visit(String path) throws Exception {
        web.open(Site.UBEREATS);
        until("the site", 40, () -> tab(web) != null && tab(web).url.startsWith("http"));
        Thread.sleep(500);
        web.go(page(path));
        until("the made-up one", 20, () -> tab(web) != null && tab(web).url.equals(page(path)) && !js(tab(web), "document.title").getAsString().isEmpty());
        return js(tab(web), "document.title").getAsString();
    }

    @Test
    void counts() throws Exception {
        answer(true);
        assertTrue(memory.answered(Site.UBEREATS));
        assertEquals("Welcome", visit("/phone"));
        assertEquals(seen.get("/window"), seen.get("/phone"));
        assertTrue(tab(web).computer);
        Thread.sleep(1500);
        assertFalse(web.checks(Site.UBEREATS));

        // The way it was before.
        memory.answered(Site.UBEREATS, false);
        web.open(Site.GOOGLE);
        until("another site", 20, () -> tab(web) != null && tab(web).site == Site.GOOGLE);
        assertEquals("Just a moment...", visit("/before"));
        assertFalse(tab(web).computer);
        until("it asks", 10, () -> web.checks(Site.UBEREATS) && tab(web).shut);
    }

    /** A question about one thing, like a puzzle before a message is sent. */
    @Test
    void once() throws Exception {
        answer(false);
        assertFalse(memory.answered(Site.UBEREATS));
    }

    /** That page is for computers, and it still has to fit on the phone. */
    @Test
    void fits() throws Exception {
        memory.answered(Site.UBEREATS, true);
        assertEquals("Food", visit("/wide"));
        until("the cart grows", 10, () -> js(tab(web), "document.getElementById('cart').style.width").getAsString().equals("110px"));
        Thread.sleep(1500);
        assertTrue(js(tab(web), "document.documentElement.scrollWidth <= innerWidth").getAsBoolean());
        assertEquals(662, js(tab(web), "innerWidth").getAsInt());
        for (String id : List.of("cart", "go")) {
            assertTrue(js(tab(web), "(e => e.right <= innerWidth && e.width > 20)(document.getElementById('" + id + "').getBoundingClientRect())").getAsBoolean(), id);
        }
        // A press lands on what's under the finger.
        String at = js(tab(web), "(e => (e.left + e.width / 2) / innerWidth + ' ' + (e.top + e.height / 2) / innerHeight)(document.getElementById('cart').getBoundingClientRect())").getAsString();
        double x = Double.parseDouble(at.split(" ")[0]) * Web.WIDTH, y = Double.parseDouble(at.split(" ")[1]) * Web.HEIGHT;
        web.touch(Web.Touch.DOWN, x, y);
        web.touch(Web.Touch.UP, x, y);
        until("the cart", 5, () -> js(tab(web), "document.title").getAsString().equals("cart"));
        Thread.sleep(600);
        until("a picture", 10, () -> web.frames.take(Site.UBEREATS, (pixels, width, height) -> {
            BufferedImage to = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < width * height; i++) to.setRGB(i % width, i / width, (pixels.get(i * 4) & 255) << 16 | (pixels.get(i * 4 + 1) & 255) << 8 | pixels.get(i * 4 + 2) & 255);
            try {
                ImageIO.write(to, "png", Path.of(System.getProperty("pictures"), "answered-fits.png").toFile());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }));
        // To everyone else it's a phone, and that page stays the way it is.
        web.unlink(Site.UBEREATS);
        web.open(Site.GOOGLE);
        until("another site", 20, () -> tab(web) != null && tab(web).site == Site.GOOGLE);
        visit("/wide-phone");
        assertEquals(Web.WIDTH, js(tab(web), "screen.width").getAsInt());
    }

    /** Nobody should go back and forth if a site doesn't believe it anyway. */
    @Test
    void stuck() throws Exception {
        memory.answered(Site.UBEREATS, true);
        assertEquals("Just a moment...", visit("/phone"));
        until("it asks", 10, () -> web.checks(Site.UBEREATS) && tab(web).asks);
        // Signed out, it's a phone again.
        web.unlink(Site.UBEREATS);
        assertFalse(memory.answered(Site.UBEREATS));
    }
}
