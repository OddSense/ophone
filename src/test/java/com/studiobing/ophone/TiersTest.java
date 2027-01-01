package com.studiobing.ophone;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** The lists of the best players, all made up and on this computer. The real ones are never asked by a test. */
class TiersTest {
    static final String KAI = """
        {"uuid":"x","name":"Kai","region":"EU","points":120,"overall":9,"rankings":{"vanilla":{"tier":3,"pos":1,"retired":false},"sword":{"tier":2,"pos":0,"retired":false},"uhc":{"tier":2,"pos":1,"retired":true}},"badges":[]}""";

    /** What one of them says about an account, and how long it takes for that. */
    record Says(int code, String body, int late) {
    }

    /** All three lists. */
    static final class Lists implements AutoCloseable {
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final Map<String, Says> says = new ConcurrentHashMap<>();
        final List<String> asked = Collections.synchronizedList(new ArrayList<>());
        private final List<Tiers.Site> real = Tiers.sites;

        Lists() throws Exception {
            server.setExecutor(Executors.newCachedThreadPool(work -> {
                Thread thread = new Thread(work, "made-up tiers");
                thread.setDaemon(true);
                return thread;
            }));
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                asked.add(path);
                Says one = says.getOrDefault(path.split("/")[1], new Says(404, "{\"error\":\"not found\"}", 0));
                try {
                    Thread.sleep(one.late);
                } catch (InterruptedException e) {
                    return;
                }
                byte[] body = one.body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(one.code, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            String at = "http://127.0.0.1:" + server.getAddress().getPort();
            Tiers.sites = List.of(new Tiers.Site("MCTiers", at + "/one/", true), new Tiers.Site("SubTiers", at + "/two/", true), new Tiers.Site("PvPTiers", at + "/three/", false));
        }

        @Override
        public void close() {
            Tiers.sites = real;
            server.stop(0);
        }
    }

    private Lists lists;

    @BeforeEach
    void open() throws Exception {
        lists = new Lists();
    }

    @AfterEach
    void close() {
        lists.close();
    }

    private static Tiers.Found ask(Tiers tiers, UUID player) throws Exception {
        CompletableFuture<Tiers.Found> answer = new CompletableFuture<>();
        tiers.ask(player, answer::complete);
        return answer.get(20, TimeUnit.SECONDS);
    }

    @Test
    void theFirstWithTheAccount() throws Exception {
        assertEquals(3, lists.real.size());
        for (Tiers.Site site : lists.real) assertTrue(site.at().startsWith("https://") && site.at().endsWith("/"), site.at());
        Tiers tiers = new Tiers();
        UUID player = UUID.randomUUID();
        // The other two answer earlier, but don't know the player.
        lists.says.put("three", new Says(200, KAI, 300));
        Tiers.Found found = ask(tiers, player);
        assertEquals("PvPTiers", found.site());
        assertEquals(List.of("Sword HT2", "UHC RLT2", "Vanilla LT3"), found.ranks().stream().map(one -> one.mode() + " " + one.title()).toList(), "the best one first");
        assertEquals(java.util.Set.of("/one/" + player, "/two/" + player, "/three/" + player.toString().replace("-", "")), new java.util.HashSet<>(lists.asked), "every list by its own way to write an account");
        assertSame(found, ask(tiers, player));
        assertEquals(3, lists.asked.size(), "it isn't asked again right away");
        // Two know the player, and the quicker one counts.
        lists.says.put("one", new Says(200, KAI, 900));
        assertEquals("PvPTiers", ask(tiers, UUID.randomUUID()).site());
        lists.says.put("two", new Says(200, KAI, 0));
        assertEquals("SubTiers", ask(tiers, UUID.randomUUID()).site());
    }

    @Test
    void nobody() throws Exception {
        assertSame(Tiers.NOWHERE, ask(new Tiers(), UUID.randomUUID()));
        // An account without a tier is like none, and so is something that isn't an answer.
        lists.says.put("one", new Says(200, "{\"name\":\"Kai\",\"rankings\":{}}", 0));
        lists.says.put("two", new Says(200, "<html>Be right back</html>", 0));
        lists.says.put("three", new Says(200, "{\"rankings\":{\"sword\":{\"tier\":\"best\"},\"axe\":[1],\"pot\":null}}", 0));
        assertSame(Tiers.NOWHERE, ask(new Tiers(), UUID.randomUUID()));
        lists.says.put("three", new Says(500, "", 0));
        lists.says.put("two", new Says(429, "", 0));
        assertSame(Tiers.NOWHERE, ask(new Tiers(), UUID.randomUUID()), "one of them has said no");
        lists.says.put("one", new Says(503, "", 0));
        assertNull(ask(new Tiers(), UUID.randomUUID()), "none of them could say anything");
        lists.server.stop(0);
        Tiers tiers = new Tiers();
        UUID player = UUID.randomUUID();
        assertNull(ask(tiers, player), "no connection");
        assertFalse(Tiers.real(UUID.nameUUIDFromBytes("Kai".getBytes())));
        assertFalse(Tiers.real(null));
        assertTrue(Tiers.real(player));
    }

    /** Whoever's quicker, exactly one answer comes, and never the wrong one. */
    @Test
    void races() throws Exception {
        lists.says.put("two", new Says(200, KAI, 0));
        for (int i = 0; i < 150; i++) {
            List<Tiers.Found> all = Collections.synchronizedList(new ArrayList<>());
            CompletableFuture<Void> first = new CompletableFuture<>();
            new Tiers().ask(UUID.randomUUID(), found -> {
                all.add(found);
                first.complete(null);
            });
            first.get(10, TimeUnit.SECONDS);
            assertEquals("SubTiers", all.getFirst().site());
            if (i % 50 == 0) Thread.sleep(100);
            assertEquals(1, all.size());
        }
    }
}
