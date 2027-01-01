package com.studiobing.ophone.web;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.shows;
import static com.studiobing.ophone.web.ChromeTest.tab;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Keys that are held, a page that's larger than the glass, both looks, and films that have a page for themselves. All on a made-up site. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class GameSiteTest {
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><style>body{margin:0;height:4000px;background:#fff}@media(prefers-color-scheme:dark){body{background:#000}}input{position:fixed;left:0;top:0;width:200px;height:40px}</style>
        <input id=text><script>window.all=[];window.first=matchMedia('(prefers-color-scheme:dark)').matches;
        for(const n of ['keydown','keyup'])addEventListener(n,e=>{if(e.target!==text)all.push(n.slice(3)+' '+e.code+' '+e.key+(e.repeat?' again':'')+(e.shiftKey?' shift':''))});
        for(const n of ['mousedown','mouseup','mousemove','touchstart','touchend'])addEventListener(n,e=>{const p=e.changedTouches?e.changedTouches[0]:e;window.at=n+' '+Math.round(p.clientX)+' '+Math.round(p.clientY);if(/start|end/.test(n))window[n]=e.timeStamp});
        window.film=()=>{document.body.style.height='100vh';document.body.style.overflow='hidden';const c=document.createElement('canvas'),v=document.createElement('video');c.width=640;c.height=360;const p=c.getContext('2d');setInterval(()=>{p.fillStyle='hsl('+performance.now()/9%360+' 80% 50%)';p.fillRect(0,0,640,360)},50);
        v.muted=true;v.style='position:fixed;left:0;top:0;width:100vw;height:100vh';v.srcObject=c.captureStream(20);document.body.append(v);v.play()}</script>""";

    private static String all(Tab tab) {
        return js(tab, "all.splice(0).join(', ')").getAsString();
    }

    private static Tab open(Web web, Site site, String address) throws Exception {
        web.open(site);
        until(site + " opens", 40, () -> shows(web, site));
        Tab tab = tab(web);
        tab.go(address);
        until("the made-up page", 20, () -> tab.url.equals(address) && js(tab, "document.readyState+!!window.all").getAsString().equals("completetrue"));
        Thread.sleep(500);
        return tab;
    }

    @Test
    void plays() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = PAGE.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        String here = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        Web web = new Web(ChromeTest.folder("game"), new ChromeTest.Remembers(), List.of("--mute-audio"));
        try {
            Tab game = open(web, Site.GEOMETRY, here);
            assertFalse(web.sideways(), "only the game itself is wide");
            assertTrue(web.plays());
            web.press(GLFW.GLFW_KEY_W, true, 0);
            web.press(GLFW.GLFW_KEY_W, true, 0);
            web.press(GLFW.GLFW_KEY_SPACE, true, 0);
            web.press(GLFW.GLFW_KEY_SPACE, false, 0);
            web.press(GLFW.GLFW_KEY_W, false, 0);
            web.press(GLFW.GLFW_KEY_W, false, 0);
            until("the keys", 5, () -> js(game, "all.length").getAsInt() == 5);
            assertEquals("down KeyW w, down KeyW w again, down Space  , up Space  , up KeyW w", all(game));
            web.press(GLFW.GLFW_KEY_LEFT_SHIFT, true, Web.SHIFT);
            web.press(GLFW.GLFW_KEY_UP, true, Web.SHIFT);
            until("two more", 5, () -> js(game, "all.length").getAsInt() == 2);
            assertEquals("down ShiftLeft Shift shift, down ArrowUp ArrowUp shift", all(game));
            web.awake(false);
            until("nothing is held once it's put away", 5, () -> js(game, "all.length").getAsInt() == 2);
            assertEquals("up ArrowUp ArrowUp, up ShiftLeft Shift", String.join(", ", java.util.Arrays.stream(all(game).split(", ")).sorted().toList()));
            web.awake(true);
            Thread.sleep(400);

            // As long as the finger is down.
            web.touch(Web.Touch.DOWN, 100, 300);
            Thread.sleep(700);
            web.touch(Web.Touch.UP, 100, 300);
            until("it's up", 5, () -> js(game, "window.touchend||0").getAsDouble() > 0);
            double held = js(game, "touchend-touchstart").getAsDouble();
            assertTrue(held > 600 && held < 900, "held for " + held);

            // Letters are for whoever writes.
            web.touch(Web.Touch.DOWN, 50, 20);
            web.touch(Web.Touch.UP, 50, 20);
            until("writing", 5, () -> web.typing() && !web.plays());

            // Both looks, at once and for the next page.
            assertTrue(js(game, "first").getAsBoolean(), "dark at first");
            web.dark(false);
            until("light", 5, () -> !js(game, "matchMedia('(prefers-color-scheme:dark)').matches").getAsBoolean());

            // One and a half times as much of the page, and the same number of pixels.
            Tab editor = open(web, Site.CAPCUT, here);
            assertFalse(js(editor, "first").getAsBoolean(), "light from the start");
            assertEquals(Math.round(Web.LONG * 1.6) + " " + Math.round(Web.WIDTH * 1.6), js(editor, "innerWidth+' '+innerHeight").getAsString());
            assertEquals(Math.round(Web.LONG * 1.6), js(editor, "document.documentElement.clientWidth").getAsInt(), "no room for scroll bars");
            assertTrue(web.sideways());
            int[] size = new int[2];
            until("pictures", 5, () -> web.frames.take(Site.CAPCUT, (pixels, width, height) -> {
                size[0] = width;
                size[1] = height;
            }));
            System.out.println("LIVE the editor's pictures are " + size[0] + "x" + size[1]);
            assertTrue(Math.abs(size[0] - Web.LONG * 2) <= 2 && Math.abs(size[1] - Web.WIDTH * 2) <= 2);
            web.touch(Web.Touch.DOWN, 500, 200);
            until("where the finger is", 5, () -> js(editor, "window.at||''").getAsString().equals("mousedown 800 320"));
            web.touch(Web.Touch.UP, 500, 200);
            web.hover(100, 100);
            until("where the mouse is", 5, () -> js(editor, "window.at||''").getAsString().equals("mousemove 160 160"));

            // A film without a button to make it large.
            Tab films = open(web, Site.TUBI, here);
            assertFalse(web.sideways());
            js(films, "film()");
            until("the phone lies down", 6, () -> web.sideways() && js(films, "innerWidth").getAsInt() == Web.LONG);
            Thread.sleep(1200);
            assertTrue(web.sideways(), "and stays like that");
            js(films, "document.querySelector('video').remove()");
            until("upright again", 6, () -> !web.sideways() && js(films, "innerWidth").getAsInt() == Web.WIDTH);
        } finally {
            web.close();
            server.stop(0);
        }
    }
}
