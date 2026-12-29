package com.studiobing.ophone.web;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Questions, first to made-up pages that are put together like Google's, and then a few to the real one. */
class OracleTest {
    private static final String RESULTS = """
        <div id=search><div id=rso><div class=one><a href="https://www.example.com/tea"><h3>How to make tea</h3><cite>https://www.example.com</cite></a><div><span>Pour hot water over the leaves and wait for three to five minutes before drinking it.</span></div></div>
        <div class=two><a href="https://other.example.org/"><h3>Tea</h3></a><div>Something else about tea that nobody asked for at all, really.</div></div></div></div>""";
    /** Is written while somebody looks, with buttons, sources, and more than anybody wants to hear. */
    private static final String AI = "<!doctype html><title>q</title><div id=top><div class=x><div class=y><strong>AI Overview</strong></div><div id=said><div>Generating</div></div></div></div>" + RESULTS + """
        <script>const all=['Mount Example is 8,848.86 meters (29,031.7 feet) tall. ','It was measured again in 2020 by two countries together. ','People have climbed it since 1953.'];let n=0;
        const p=document.createElement('p');setTimeout(()=>{said.replaceChildren(p);const t=setInterval(()=>{p.append(all[n++]);if(n==3){clearInterval(t);said.insertAdjacentHTML('beforeend','<button>Listen</button><ul><li>Where it is: between two countries, in the middle of the mountains</li></ul><button>Show more</button><div>AI responses may include mistakes. Learn more</div>')}},500)},900)</script>""";
    private static final String SNIPPET = "<!doctype html><title>q</title><div><h2>Featured snippet from the web</h2><div data-attrid='wa:/description'><span class=hgKElc>There are 206 bones in the body of an adult.</span></div></div>" + RESULTS;

    @Test
    void shortEnoughToListenTo() {
        String[] said = {"One sentence that is short.", "word ".repeat(80).strip(), "This is the first sentence of many that are here. ".repeat(12).strip()};
        assertEquals(said[0], Oracle.shorten(said[0]));
        assertEquals(60, Oracle.shorten(said[1]).split(" ").length);
        assertTrue(Oracle.shorten(said[1]).endsWith("word..."));
        assertTrue(Oracle.shorten(said[2]).endsWith("here.") && Oracle.shorten(said[2]).split(" ").length == 60, Oracle.shorten(said[2]));
        String first = "This paragraph alone has more than enough words in it to be the whole answer, as there are twenty of them.";
        assertEquals(first, Oracle.shorten(first + "\nAnd another one that nobody needs."));
        assertEquals("Here is what to do next: First, turn it off.", Oracle.shorten("Here is what to do next:\nFirst, turn it off."));
    }

    @Test
    void theBestThereIs() {
        assertEquals(new Oracle.Answer(Oracle.Kind.NOTHING, "", ""), Oracle.best(JsonParser.parseString("{\"loaded\":true}").getAsJsonObject()));
        assertEquals(new Oracle.Answer(Oracle.Kind.RESULT, "a b", "x.org"), Oracle.best(JsonParser.parseString("{\"result\":\"a b\",\"source\":\"x.org\",\"ai\":\"\"}").getAsJsonObject()));
        assertEquals(Oracle.Kind.AI, Oracle.best(JsonParser.parseString("{\"result\":\"a b\",\"source\":\"x.org\",\"snippet\":\"c\",\"ai\":\"d\"}").getAsJsonObject()).kind());
    }

    private static Oracle.Answer ask(Oracle oracle, String question) throws Exception {
        var answer = new CompletableFuture<Oracle.Answer>();
        long start = System.nanoTime();
        oracle.ask(question, answer::complete);
        assertTrue(System.nanoTime() - start < 50_000_000, "the game would have to wait");
        Oracle.Answer got = answer.get(16, TimeUnit.SECONDS);
        System.out.println("LIVE " + (System.nanoTime() - start) / 1_000_000 + " ms for " + got);
        return got;
    }

    @Test
    @EnabledIfSystemProperty(named = "live", matches = ".+")
    void readsThePage() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", exchange -> {
            String asked = exchange.getRequestURI().toString();
            if (asked.contains("robot")) {
                exchange.getResponseHeaders().add("Location", "/sorry/index?continue=there");
                exchange.sendResponseHeaders(302, -1);
                exchange.close();
                return;
            }
            if (asked.contains("slow")) {
                Chrome.pause(20000);
            }
            byte[] page = (asked.contains("mountain") ? AI : asked.contains("bones") ? SNIPPET : asked.contains("tea") ? "<!doctype html><title>q</title>" + RESULTS : "<!doctype html>Checking").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        Web web = new Web(ChromeTest.folder("oracle"), new ChromeTest.Remembers(), List.of("--mute-audio"));
        Oracle oracle = new Oracle(web, "http://127.0.0.1:" + server.getAddress().getPort() + "/search?q=");
        try {
            assertEquals(new Oracle.Answer(Oracle.Kind.AI, "Mount Example is 8,848.86 meters (29,031.7 feet) tall. It was measured again in 2020 by two countries together. People have climbed it since 1953.", ""), ask(oracle, "mountain & more?"));
            assertEquals(new Oracle.Answer(Oracle.Kind.SNIPPET, "There are 206 bones in the body of an adult.", ""), ask(oracle, "bones"));
            assertEquals(new Oracle.Answer(Oracle.Kind.RESULT, "Pour hot water over the leaves and wait for three to five minutes before drinking it.", "example.com"), ask(oracle, "tea"));
            assertEquals(Oracle.Kind.ROBOT_CHECK, ask(oracle, "robot").kind());
            assertEquals(Oracle.Kind.NOTHING, ask(oracle, "slow").kind());
            assertEquals(Oracle.Kind.NOTHING, ask(oracle, "  ").kind());
            Thread.sleep(500);
            int left = web.browser().get(5, TimeUnit.SECONDS).ask(null, "Target.getTargets", new com.google.gson.JsonObject(), 5).getAsJsonArray("targetInfos").asList().stream()
                .filter(one -> one.getAsJsonObject().get("url").getAsString().contains("127.0.0.1")).toList().size();
            assertEquals(0, left, "still open");
            assertFalse(web.sideways());
        } finally {
            web.close();
            server.stop(0);
        }
    }

    /** Three questions and not one more, and none after the first check for robots. */
    @Test
    @EnabledIfSystemProperty(named = "live", matches = ".+")
    void asksGoogle() throws Exception {
        Web web = new Web(ChromeTest.folder("google"), new ChromeTest.Remembers(), List.of("--mute-audio"));
        try {
            for (String question : new String[]{"how tall is mount everest", "why is the sky blue", "how long do you boil an egg"}) {
                Oracle.Answer answer = ask(new Oracle(web), question);
                if (answer.kind() == Oracle.Kind.ROBOT_CHECK) break;
                assertFalse(answer.kind() == Oracle.Kind.NOTHING || answer.text().isEmpty(), question);
                Thread.sleep(4000);
            }
        } finally {
            web.close();
        }
    }
}
