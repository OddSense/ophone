package com.studiobing.ophone.web;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.*;

/** Roblox only plays in one tab at a time, and looks for others the way this page does. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class OneGameTest {
    /** Like Roblox's own: a button that opens the game in a new tab, in every way there is for that. */
    private static final String PAGE = """
        <!doctype html><title>page</title><body style="margin:0;font-size:30px">
        <button id=a style="position:absolute;left:0;top:0;width:200px;height:80px" onclick="window.open('/play?a','_blank','noopener')">a</button>
        <button id=b style="position:absolute;left:0;top:100px;width:200px;height:80px" onclick="window.open('/play?b')">b</button>
        <a id=c style="position:absolute;left:0;top:200px;width:200px;height:80px;background:#ccc" href="/play?c" target=_blank rel="noopener">c</a>
        <a id=d style="position:absolute;left:0;top:300px;width:200px;height:80px;background:#ccc" href="/play?d" target=_blank rel=opener>d</a>
        <button id=e style="position:absolute;left:0;top:400px;width:200px;height:80px" onclick="const w=window.open('','_blank');if(w)w.location='/play?e';else location.href='/play?e'">e</button>
        <button id=f style="position:absolute;left:0;top:500px;width:200px;height:80px" onclick="setTimeout(()=>{const w=window.open('/play?f','_blank');if(!w)location.href='/play?f'},300)">f</button>
        """;
    private static final String GAME = """
        <!doctype html><title>game</title><body><p id=status>starting</p><script>
        setTimeout(()=>navigator.locks.request('roblox-webclient-active',{ifAvailable:true},lock=>{status.textContent=lock?'plays':'another tab';document.getElementById('status').textContent=lock?'plays':'another tab';return lock?new Promise(()=>{}):undefined}),700)
        </script>""";

    @Test
    void onlyOne() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        List<String> asked = new ArrayList<>();
        server.createContext("/", exchange -> {
            String to = exchange.getRequestURI().toString();
            if (to.startsWith("/play")) synchronized (asked) {
                asked.add(to);
            }
            byte[] page = (to.startsWith("/play") ? GAME : PAGE).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        String here = "http://localhost:" + server.getAddress().getPort() + "/";
        Web web = new Web(ChromeTest.folder("onegame"), new Web.Memory() {
            @Override
            public boolean linked(Site site) {
                return true;
            }

            @Override
            public void linked(Site site, boolean linked) {
            }
        }, List.of("--mute-audio"));
        try {
            web.background(Site.LIBBY);
            until("running", 40, () -> web.running(Site.LIBBY));
            var tabs = Web.class.getDeclaredField("tabs");
            tabs.setAccessible(true);
            var chrome = Web.class.getDeclaredField("chrome");
            chrome.setAccessible(true);
            Tab tab = (Tab) ((java.util.Map<?, ?>) tabs.get(web)).get(Site.LIBBY);
            web.open(Site.LIBBY);
            List<String> wrong = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                String which = String.valueOf((char) ('a' + i % 6));
                synchronized (asked) {
                    asked.clear();
                }
                tab.go(here);
                until("the page", 15, () -> tab.url.equals(here));
                Thread.sleep(400);
                web.touch(Web.Touch.DOWN, 100, 40 + i % 6 * 100);
                web.touch(Web.Touch.UP, 100, 40 + i % 6 * 100);
                until("it plays " + which, 15, () -> tab.url.contains("/play"));
                Thread.sleep(1700);
                String says = tab.send("Runtime.evaluate", "expression", "document.getElementById('status').textContent", "returnByValue", true).get(3, TimeUnit.SECONDS).getAsJsonObject("result").get("value").getAsString();
                JsonObject all = ((Chrome) chrome.get(web)).ask(null, "Target.getTargets", new JsonObject(), 5);
                int pages = 0;
                for (JsonElement one : all.getAsJsonArray("targetInfos")) if (one.getAsJsonObject().get("url").getAsString().contains("/play")) pages++;
                synchronized (asked) {
                    System.out.println("LIVE " + which + ": " + says + ", games open " + pages + ", asked for " + asked);
                }
                if (!says.equals("plays") || pages != 1) wrong.add(which + " " + says + " " + pages);
            }
            assertEquals(List.of(), wrong);

            // When a game is over, Roblox closes its tab, or leaves it empty if it can't.
            web.open(Site.ROBLOX);
            until("Roblox", 40, () -> web.running(Site.ROBLOX));
            Tab roblox = (Tab) ((java.util.Map<?, ?>) tabs.get(web)).get(Site.ROBLOX);
            Thread.sleep(500);
            roblox.go(here);
            until("the page there", 20, () -> roblox.url.equals(here));
            Thread.sleep(600);
            roblox.send("Runtime.evaluate", "expression", "window.open('/play?r','_blank','noopener')", "userGesture", true);
            until("it plays there", 15, () -> roblox.url.contains("/play"));
            Thread.sleep(900);
            roblox.send("Runtime.evaluate", "expression", "window.close();window.location.replace('about:blank')", "userGesture", true);
            until("back at the page, not " + roblox.url, 10, () -> roblox.url.equals(here));
        } finally {
            web.close();
            server.stop(0);
        }
    }
}
