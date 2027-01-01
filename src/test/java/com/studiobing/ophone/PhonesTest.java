package com.studiobing.ophone;

import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Who has a phone, and what goes to them in private messages. */
class PhonesTest {
    private static final class Server implements Phones.Post {
        final List<String> whispers = new ArrayList<>();
        List<String> online = new ArrayList<>(List.of("Kai", "Noor", "Steve"));
        boolean relays;

        @Override
        public boolean relays() {
            return relays;
        }

        @Override
        public void whisper(String to, String text) {
            whispers.add(to + " " + text);
        }

        @Override
        public Collection<String> online() {
            return online;
        }
    }

    @Test
    void whoHasOne() {
        Server server = new Server();
        Phones phones = new Phones(server);
        assertEquals(List.of(), phones.here(), "nobody that it knows of");
        phones.knows("Kai", true);
        phones.knows("Zuri", true);
        assertEquals(List.of("Kai"), phones.here(), "Zuri isn't here");
        phones.knows("Kai", false);
        assertEquals(List.of(), phones.here());
        server.relays = true;
        phones.knows("Steve", true);
        phones.told(List.of("OddSense_", "Noor"));
        assertEquals(List.of("Noor"), phones.here(), "the server knows better");
    }

    /** What older phones write to all the others at once. */
    @Test
    void before() {
        assertTrue(Phones.before("[oPhone] Everyone: hi"));
        assertFalse(Phones.before("hi"));
        assertFalse(Phones.before("[oPhone] Call ended"));
    }

    /** Servers throw out who sends more than about ten quick messages, and then about one a second is fine. */
    @Test
    void slowly() {
        Server server = new Server();
        server.online = new ArrayList<>();
        Phones phones = new Phones(server);
        for (int i = 0; i < 12; i++) server.online.add("P" + i);
        for (String text : List.of("one", "two")) for (String name : server.online) phones.whisper(name, List.of(text), false);
        assertEquals(5, server.whispers.size());
        server.online.remove("P11");
        int spam = 5 * 20, most = 0;
        for (int tick = 0; tick < 700; tick++) {
            int before = server.whispers.size();
            phones.tick();
            // The game counts 20 for each, one less every tick, and 200 is too much.
            spam = Math.max(0, spam - 1) + (server.whispers.size() - before) * 20;
            most = Math.max(most, spam);
        }
        assertEquals(22, server.whispers.size(), "one has left in the meantime");
        assertTrue(most <= 120, "at " + most + " of 200");
        assertTrue(server.whispers.get(5).endsWith("one") && server.whispers.getLast().endsWith("two"));
    }

    /** What can't wait goes first, but never before what the same player still has to get. */
    @Test
    void inOrder() {
        Server server = new Server();
        Phones phones = new Phones(server);
        phones.whisper("Noor", List.of("1", "2", "3", "4", "5", "6"), false);
        phones.whisper("Kai", List.of("offer", "ok"), false);
        phones.whisper("Kai", List.of("pay", "go"), true);
        for (int i = 0; i < 400; i++) phones.tick();
        assertEquals(10, server.whispers.size());
        assertEquals(List.of("Kai offer", "Kai ok", "Kai pay", "Kai go"), server.whispers.stream().filter(one -> one.startsWith("Kai")).toList());
        assertEquals("Noor 6", server.whispers.getLast());
    }

    @Test
    void remembers() throws Exception {
        Path world = Files.createTempDirectory("ophone-phones");
        Server server = new Server();
        Phones phones = new Phones(server);
        phones.enter(world);
        phones.knows("Noor", true);
        phones.enter(null);
        assertEquals(List.of(), phones.here());
        phones.enter(world);
        assertEquals(List.of("Noor"), phones.here());
    }

    @Test
    void relay() {
        Relay.Limit limit = new Relay.Limit();
        int fine = 0;
        for (int i = 0; i < 30; i++) if (limit.allows(100)) fine++;
        assertEquals(8, fine);
        assertFalse(limit.allows(110));
        assertTrue(limit.allows(130));
        // Calls get as much as a voice and pictures need, and the rest is left out.
        Relay.Flow flow = new Relay.Flow();
        int sent = 0;
        for (int tick = 0; tick < 200; tick++) for (int i = 0; i < 20; i++) if (flow.allows(tick, 1200)) sent += 1200;
        assertTrue(sent > 200 * 6000 && sent < 200 * 6000 + 110_000, sent + " bytes in ten seconds");
        assertFalse(flow.allows(200, 200_000));
        assertTrue(flow.allows(260, 1200));
        var buffer = Unpooled.buffer();
        Relay.Said.CODEC.encode(buffer, new Relay.Said("Kai", "hi"));
        assertEquals(new Relay.Said("Kai", "hi"), Relay.Said.CODEC.decode(buffer));
        Relay.Phones.CODEC.encode(buffer, new Relay.Phones(List.of("Kai", "Noor")));
        assertEquals(new Relay.Phones(List.of("Kai", "Noor")), Relay.Phones.CODEC.decode(buffer));
        Relay.Say.CODEC.encode(buffer, new Relay.Say("x".repeat(Relay.LONGEST)));
        assertEquals(Relay.LONGEST, Relay.Say.CODEC.decode(buffer).text().length());
    }
}
