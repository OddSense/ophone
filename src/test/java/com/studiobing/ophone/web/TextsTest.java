package com.studiobing.ophone.web;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A text from a real phone, on a made-up page, while Google Voice is closed. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class TextsTest {
    private static final String PAGE = "<!doctype html><title>Google Voice - Messages (2)</title><body>texts";

    @Test
    void arriveWhileClosed() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = PAGE.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        // Never changes its mind, whatever the real site says.
        var memory = new Web.Memory() {
            @Override
            public boolean linked(Site site) {
                return site == Site.VOICE;
            }

            @Override
            public void linked(Site site, boolean linked) {
            }
        };
        Web web = new Web(ChromeTest.folder("texts"), memory, List.of("--mute-audio"));
        List<String> notes = new CopyOnWriteArrayList<>();
        List<Runnable> opens = new CopyOnWriteArrayList<>();
        web.listener = new Web.Listener() {
            @Override
            public void note(Site site, String title, String text, Runnable open) {
                notes.add(site + " " + title + ": " + text);
                opens.add(open);
            }

            @Override
            public void wish(Site site, String website, Web.Wish wish, java.util.function.Consumer<Boolean> answer) {
                answer.accept(false);
            }

            @Override
            public void picture(Site site, Web.Wants what) {
            }
        };
        try {
            web.background(Site.VOICE);
            until("it runs in the background", 40, () -> web.running(Site.VOICE));
            assertEquals(0, web.frames.count(), "nobody's looking");
            var tabs = Web.class.getDeclaredField("tabs");
            tabs.setAccessible(true);
            Tab tab = (Tab) ((java.util.Map<?, ?>) tabs.get(web)).get(Site.VOICE);
            tab.go("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            until("how many are new", 15, () -> web.unread(Site.VOICE) == 2);

            js(tab, "void new Notification('Kai', {body: 'on my way'}).addEventListener('click', () => window.opened = true)");
            until("a notification from the page", 5, () -> notes.size() == 1);
            js(tab, "void ServiceWorkerRegistration.prototype.showNotification.call(null, 'Noor', {body: 'call me'})");
            until("one from its worker", 5, () -> notes.size() == 2);
            assertEquals(List.of("VOICE Kai: on my way", "VOICE Noor: call me"), List.copyOf(notes));
            opens.getFirst().run();
            until("the site knows that it was pressed", 5, () -> js(tab, "!!window.opened").getAsBoolean());
            assertTrue(Site.VOICE.tells() && Site.DISCORD.tells() && !Site.GMAIL.tells());
            assertEquals(Site.YOUTUBE, Site.VOICE.account());
        } finally {
            web.close();
            server.stop(0);
        }
    }
}
