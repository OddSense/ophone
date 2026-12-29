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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What's written to everyone only goes to phones. */
class EveryoneTest {
    private static final class Server implements Everyone.Post {
        final List<String> whispers = new ArrayList<>(), relayed = new ArrayList<>();
        List<String> online = new ArrayList<>(List.of("Kai", "Noor", "Steve"));
        boolean relays;

        @Override
        public boolean relays() {
            return relays;
        }

        @Override
        public void relay(String text) {
            relayed.add(text);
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

    private static Chats.Line line(String text) {
        return new Chats.Line(true, "OddSense_", text, 0);
    }

    @Test
    void onlyToPhones() {
        Server server = new Server();
        Everyone everyone = new Everyone(server);
        Chats.Line line = line("hi");
        everyone.send(line);
        assertTrue(line.lost, "nobody has one");
        assertEquals(List.of(), server.whispers, "and nobody without one gets anything");
        everyone.knows("Kai", true);
        everyone.knows("Zuri", true);
        assertEquals(List.of("Kai"), everyone.phones(), "Zuri isn't here");
        everyone.send(line = line("hi"));
        assertFalse(line.lost);
        assertEquals(List.of("Kai [oPhone] Everyone: hi"), server.whispers);
        assertEquals("hi", Everyone.read("[oPhone] Everyone: hi"));
        assertNull(Everyone.read("hi"));
        assertNull(Everyone.read("[oPhone] Call ended"));
        everyone.knows("Kai", false);
        assertEquals(List.of(), everyone.phones());
    }

    /** Servers throw out who sends more than about ten quick messages, and then about one a second is fine. */
    @Test
    void slowly() {
        Server server = new Server();
        server.online = new ArrayList<>();
        Everyone everyone = new Everyone(server);
        for (int i = 0; i < 12; i++) {
            server.online.add("P" + i);
            everyone.knows("P" + i, true);
        }
        Chats.Line first = line("one"), second = line("two");
        everyone.send(first);
        everyone.send(second);
        assertEquals(5, server.whispers.size());
        assertEquals(7, first.left);
        server.online.remove("P11");
        int spam = 5 * 20, most = 0;
        for (int tick = 0; tick < 700; tick++) {
            int before = server.whispers.size();
            everyone.tick();
            // The game counts 20 for each, one less every tick, and 200 is too much.
            spam = Math.max(0, spam - 1) + (server.whispers.size() - before) * 20;
            most = Math.max(most, spam);
        }
        assertEquals(22, server.whispers.size(), "one has left in the meantime");
        assertEquals(0, first.left);
        assertEquals(0, second.left);
        assertTrue(most <= 120, "at " + most + " of 200");
        assertTrue(server.whispers.get(5).endsWith("one") && server.whispers.getLast().endsWith("two"));
    }

    @Test
    void aServerThatHasIt() {
        Server server = new Server();
        server.relays = true;
        Everyone everyone = new Everyone(server);
        everyone.knows("Steve", true);
        everyone.told(List.of("OddSense_", "Noor"));
        assertEquals(List.of("Noor"), everyone.phones(), "the server knows better");
        everyone.send(line("hi"));
        assertEquals(List.of("hi"), server.relayed);
        assertEquals(List.of(), server.whispers);
        everyone.told(List.of("OddSense_"));
        Chats.Line line = line("hi");
        everyone.send(line);
        assertTrue(line.lost);
    }

    @Test
    void remembers() throws Exception {
        Path world = Files.createTempDirectory("ophone-everyone");
        Server server = new Server();
        Everyone everyone = new Everyone(server);
        everyone.enter(world);
        everyone.knows("Noor", true);
        everyone.enter(null);
        assertEquals(List.of(), everyone.phones());
        everyone.enter(world);
        assertEquals(List.of("Noor"), everyone.phones());
        // The longest name and text still fit in one command.
        assertEquals(256, ("msg " + "x".repeat(16) + " [oPhone] Everyone: ").length() + Everyone.LONGEST);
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
        assertEquals("red and more", Relay.clean(" red\nand \u00a7more\u0007 ").replaceAll(" +", " "));
        var buffer = Unpooled.buffer();
        Relay.Said.CODEC.encode(buffer, new Relay.Said("Kai", "hi"));
        assertEquals(new Relay.Said("Kai", "hi"), Relay.Said.CODEC.decode(buffer));
        Relay.Phones.CODEC.encode(buffer, new Relay.Phones(List.of("Kai", "Noor")));
        assertEquals(new Relay.Phones(List.of("Kai", "Noor")), Relay.Phones.CODEC.decode(buffer));
        Relay.Say.CODEC.encode(buffer, new Relay.Say("x".repeat(Relay.LONGEST)));
        assertEquals(Relay.LONGEST, Relay.Say.CODEC.decode(buffer).text().length());
    }
}
