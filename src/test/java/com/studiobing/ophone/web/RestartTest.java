package com.studiobing.ophone.web;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A Chrome that starts itself again and ends the one that was started, as it does on Windows when the game runs as an administrator. Here a small script does the same.
 */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class RestartTest {
    private Path folder, profile, restarts;
    private ChromeTest.Remembers memory;
    private Web web;
    private HttpServer server;

    @BeforeEach
    void start() throws Exception {
        folder = ChromeTest.folder("restart");
        profile = folder.resolve("profile");
        Files.createDirectories(profile);
        restarts = folder.resolve("restarts");
        Files.writeString(restarts, "#!/bin/sh\n(sleep 0.7; exec \"" + Download.find(folder) + "\" \"$@\" --mute-audio) </dev/null >/dev/null 2>&1 &\nexit 0\n");
        assertTrue(restarts.toFile().setExecutable(true));
        memory = new ChromeTest.Remembers();
        web = new Web(folder, memory, List.of("--mute-audio"));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = "<title>x</title><script>if(location.pathname=='/in')document.cookie='account=Noor;max-age=99999;path=/'</script>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() throws Exception {
        web.close();
        server.stop(0);
        until("nothing is left", 8, () -> ProcessHandle.allProcesses().noneMatch(p -> p.info().commandLine().orElse("").contains(profile.toString())));
    }

    private String page(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    /** The window to sign in with, only that nobody can see it here. */
    private Process window(String url) throws IOException {
        return new ProcessBuilder(restarts.toString(), "--headless=new", "--user-data-dir=" + profile, "--use-mock-keychain", "--no-first-run", url).start();
    }

    @Test
    void hidden() throws Exception {
        Chrome chrome = new Chrome(restarts, profile, List.of("--use-mock-keychain"), true);
        assertTrue(chrome.running());
        assertTrue(chrome.ask(null, "Browser.getVersion", new JsonObject(), 5).has("product"));
        long id = Lock.owner(profile);
        assertTrue(id > 0);

        // Another one in the same folder says why it can't, and soon.
        long before = System.nanoTime();
        assertTrue(assertThrows(IOException.class, () -> new Chrome(restarts, profile, List.of(), true)).getMessage().contains("folder"));
        assertTrue(System.nanoTime() - before < 6_000_000_000L);
        assertTrue(chrome.running(), "and leaves the first one alone");

        chrome.close();
        assertFalse(chrome.running());
        assertFalse(ProcessHandle.of(id).map(ProcessHandle::isAlive).orElse(false));
        assertFalse(Lock.used(profile));
    }

    @Test
    void signsIn() throws Exception {
        Process starter = window(page("/in"));
        web.watch(starter, Site.DISCORD);
        until("the first one ended", 5, () -> !starter.isAlive());
        // It used to count as done right here, with the window still open.
        for (int i = 0; i < 25; i++) {
            Thread.sleep(200);
            assertEquals(Web.State.SIGNING_IN, web.state());
        }
        assertTrue(Lock.used(profile));
        assertFalse(memory.linked(Site.DISCORD));

        web.doneSigningIn(Site.DISCORD);
        until("it's done", 12, () -> web.state() == Web.State.FINE);
        assertTrue(memory.linked(Site.DISCORD));
        assertFalse(Lock.used(profile), "the window is closed");

        // And the account is still there.
        web.open(Site.GOOGLE);
        until("the phone's own browser", 30, () -> web.running(Site.GOOGLE));
        var tabs = Web.class.getDeclaredField("tabs");
        tabs.setAccessible(true);
        Tab tab = (Tab) ((java.util.Map<?, ?>) tabs.get(web)).get(Site.GOOGLE);
        until("its first page", 20, () -> tab.url.contains("google"));
        tab.go(page("/"));
        until("the account", 15, () -> {
            try {
                return js(tab, "document.cookie").getAsString().contains("account=Noor");
            } catch (AssertionError | RuntimeException e) {
                return false;
            }
        });
    }

    @Test
    void closedByHand() throws Exception {
        web.watch(window(page("/in")), Site.DISCORD);
        until("it's open", 10, () -> Lock.used(profile));
        Thread.sleep(1500);
        assertEquals(Web.State.SIGNING_IN, web.state());
        ProcessHandle.of(Lock.owner(profile)).orElseThrow().destroy();
        until("it's done", 8, () -> web.state() == Web.State.FINE);
        assertTrue(memory.linked(Site.DISCORD));
    }

    @Test
    void neverOpens() throws Exception {
        web.watch(new ProcessBuilder("/usr/bin/true").start(), Site.DISCORD);
        until("it gives up", Chrome.RESTART + 5, () -> web.state() == Web.State.FAILED);
        assertFalse(memory.linked(Site.DISCORD));
    }
}
