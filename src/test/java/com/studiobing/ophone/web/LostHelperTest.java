package com.studiobing.ophone.web;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.until;

/** Discord never looks like on a computer, whatever happens to its page. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class LostHelperTest {
    private Tab chat;

    private String seen() {
        try {
            return chat.send("Runtime.evaluate", "expression", "full()+' '+document.documentElement.dataset.phone+' '+innerWidth", "returnByValue", true).get(3, java.util.concurrent.TimeUnit.SECONDS).toString().replaceAll(".*\"value\":\"([^\"]*)\".*", "$1");
        } catch (Throwable e) {
            return e.toString().replaceAll("\\s+", " ");
        }
    }

    /** Without waiting for an answer. */
    private void run(String code) {
        chat.send("Runtime.evaluate", "expression", code);
    }

    /** Either the lists or a chat, as wide as the phone, and never both. */
    private void phone(String what) throws Exception {
        Thread.sleep(600);
        until(what + ": " + seen(), 12, () -> seen().matches("(414,0,0,0|0,414,414,0) .*"));
    }

    @Test
    void staysAPhone() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = PhoneSiteTest.CHAT.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        String here = "http://127.0.0.1:" + server.getAddress().getPort(), other = "http://localhost:" + server.getAddress().getPort();
        Path folder = ChromeTest.folder("lost");
        Web web = new Web(folder, new Web.Memory() {
            @Override
            public boolean linked(Site site) {
                return site == Site.DISCORD;
            }

            @Override
            public void linked(Site site, boolean linked) {
            }
        }, List.of("--mute-audio"));
        try {
            web.background(Site.DISCORD);
            until("running", 40, () -> web.running(Site.DISCORD));
            var tabs = Web.class.getDeclaredField("tabs");
            tabs.setAccessible(true);
            chat = (Tab) ((java.util.Map<?, ?>) tabs.get(web)).get(Site.DISCORD);
            chat.go(here + "/channels/1/7");
            Thread.sleep(1500);
            web.open(Site.DISCORD);
            phone("opened");
            chat.go(other + "/channels/2/8");
            phone("another address");
            run("history.back()");
            phone("back again");
            run("history.forward()");
            phone("and forward");
            run("location.reload()");
            phone("loaded again");
            chat.send("Page.setWebLifecycleState", "state", "frozen");
            Thread.sleep(1500);
            chat.send("Page.setWebLifecycleState", "state", "active");
            phone("and not anymore");
            chat.go(here + "/channels/1/7");
            phone("fresh");
            run("document.querySelectorAll('[data-list-id]').forEach(e=>{if(e.dataset.listId.startsWith('private'))e.dataset.listId='dms-1'});const s=side.cloneNode(true);delete s.dataset.phone;side.replaceWith(s)");
            phone("other names for the lists");
            run("document.querySelectorAll('[data-list-id]').forEach(e=>e.dataset.listId='x')");
            phone("no names at all");
            chat.go(here + "/channels/1/7");
            Thread.sleep(500);
            chat.send("Page.crash");
            Thread.sleep(1500);
            chat.send("Page.reload");
            phone("loaded after the crash");
            web.leave();
            Thread.sleep(300);
            web.open(Site.DISCORD);
            phone("opened after that");
        } finally {
            web.close();
            server.stop(0);
        }
    }
}
