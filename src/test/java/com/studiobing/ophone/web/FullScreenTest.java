package com.studiobing.ophone.web;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.InetSocketAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.shows;
import static com.studiobing.ophone.web.ChromeTest.tab;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A video can fill the screen however often its app was left, and whatever else was opened. Chrome only lets the site in front do that. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class FullScreenTest {
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><body style="margin:0"><video id=v autoplay muted playsinline style="width:100vw;height:100vh;background:#000"></video>
        <script>const c=document.createElement('canvas');c.width=640;c.height=360;const p=c.getContext('2d');let n=0;window.why='never asked';
        setInterval(()=>{p.fillStyle=Math.floor(n++/10)%2?'#ff2020':'#2020ff';p.fillRect(0,0,640,360)},50);
        v.srcObject=c.captureStream(20);v.play();v.onclick=()=>{v.requestFullscreen().then(()=>why='granted',e=>why='refused, '+e)}</script>""";

    private static void full(Web web, String when) throws Exception {
        Thread.sleep(400);
        js(tab(web), "why='never asked'");
        web.touch(Web.Touch.DOWN, 200, 300);
        web.touch(Web.Touch.UP, 200, 300);
        until("an answer " + when, 5, () -> !js(tab(web), "why").getAsString().equals("never asked"));
        assertEquals("granted", js(tab(web), "why").getAsString(), when);
        until("sideways " + when, 5, web::sideways);
        web.back(() -> {
        });
        until("upright " + when, 5, () -> !web.sideways());
        System.out.println("LIVE full screen " + when);
    }

    @Test
    void everyTime() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = PAGE.getBytes();
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        String address = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        ChromeTest.Remembers memory = new ChromeTest.Remembers();
        Web web = new Web(ChromeTest.folder("full"), memory, TelephoneTest.MADE_UP);
        try {
            web.awake(true);
            web.open(Site.GOOGLE);
            until("a site", 40, () -> web.url().startsWith("http"));
            web.go(address);
            until("the video's page", 20, () -> web.url().equals(address) && js(tab(web), "!!window.v&&v.videoWidth>0").getAsBoolean());
            full(web, "at first");

            web.awake(false);
            Thread.sleep(600);
            web.awake(true);
            full(web, "after the phone was away");

            web.leave();
            Thread.sleep(600);
            web.open(Site.GOOGLE);
            until("it's back", 10, () -> tab(web) != null);
            full(web, "after the home screen");

            web.open(Site.PLUTO);
            until("another app", 20, () -> shows(web, Site.PLUTO));
            Thread.sleep(1500);
            web.open(Site.GOOGLE);
            until("it's back", 10, () -> shows(web, Site.GOOGLE));
            full(web, "after another app");

            // Discord does that by itself once it's linked.
            memory.linked(Site.DISCORD, true);
            web.background(Site.DISCORD);
            Thread.sleep(2500);
            full(web, "with another app in the background");

            // And Siri when she looks something up.
            CountDownLatch said = new CountDownLatch(1);
            new Oracle(web, address + "?q=").ask("anything", answer -> said.countDown());
            assertTrue(said.await(20, TimeUnit.SECONDS));
            full(web, "after a question for Siri");
        } finally {
            web.close();
            server.stop(0);
        }
    }
}
