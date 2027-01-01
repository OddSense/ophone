package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** A changed game can say anything to a phone. Whatever it is, nobody's game stops working because of it. */
@EnabledIfSystemProperty(named = "behind", matches = ".+")
class GarbageTest {
    private static final String[] WORDS = {"ask", "share", "where", "stop", "at", "help", "got", "coming", "safe", "died", "over", "yes", "no", "end", "place", "ok", "wait", "pay", "unpay", "offer", "go", "back", "seen", "done",
        "free", "?", "off", "default", "own", "on", "low", "server", "private", "gone", "quit", "AirDrop", "Calling", "Call", "Call ended", "search", "here", "photos", "accepted", "Voice", "Camera", "voicemail"},
        PIECES = {"0", "1", "-1", "20", "127", "65536", "99999999", "-99999999", "99999999999999999999", "NaN", "Infinity", "1e999", "0.5", "-0", "minecraft:overworld", "minecraft:chest", "minecraft:air", "minecraft:", ":", "a:b:c",
            "minecraft:diamond*64", "minecraft:diamond*999999999", "64 minecraft:dirt", "p:.*.*.*", "{}", "{\"id\":\"minecraft:stone\",\"count\":-5}", "[]", "[", "\"", "\\", "%s", "%d%n", "§k§l", "\u202E", "\uD83D", "😀", "null", "1111", "aaaa",
            "abcdef", "0000000000000000", "()", "(abc)", "(0123456789abcdef0123456789abcdef)", "1/2", "2/2", "9/4", "=====", "////", ",,,,", ";;;", "|", "||||", "x".repeat(180), "", " ", "\n", "\t"};

    private static String made(Random dice, List<String> topics, List<String> ids) {
        StringBuilder text = new StringBuilder(Lines.START);
        text.append(dice.nextInt(8) == 0 ? WORDS[dice.nextInt(WORDS.length)] : topics.get(dice.nextInt(topics.size())));
        if (dice.nextInt(12) == 0) text.append(" ").append("abcd:").append(dice.nextInt(30)).append("/").append(dice.nextInt(30));
        text.append(" ").append(WORDS[dice.nextInt(WORDS.length)]);
        if (dice.nextInt(3) > 0) text.append(" ").append(ids.get(dice.nextInt(ids.size())));
        for (int i = dice.nextInt(9); i > 0; i--) text.append(" ").append(PIECES[dice.nextInt(PIECES.length)]);
        return text.toString();
    }

    /** Things that phones do say, with something in them changed. */
    private static String bent(Random dice, List<String> said) {
        String[] parts = said.get(dice.nextInt(said.size())).split(" ", -1);
        for (int i = 1 + dice.nextInt(2); i > 0; i--) if (parts.length > 2) parts[2 + dice.nextInt(parts.length - 2)] = dice.nextInt(3) == 0 ? WORDS[dice.nextInt(WORDS.length)] : PIECES[dice.nextInt(PIECES.length)];
        return String.join(" ", parts);
    }

    @Test
    void anything() throws Exception {
        Couple c = new Couple("garbage");
        Phone phone = c.me.phone;
        phone.sos.choose(phone.contacts.of(c.kai.uuid));
        var ears = Lines.class.getDeclaredField("ears");
        ears.setAccessible(true);
        List<String> topics = new ArrayList<>();
        for (Object one : ((java.util.Map<?, ?>) ears.get(phone.lines)).keySet()) topics.add((String) one);
        assertTrue(topics.size() >= 4, topics.toString());
        // What a real phone says, from both of them.
        c.kai.turn(() -> {
            c.kai.phone.sos.choose(c.kai.phone.contacts.of(c.me.uuid));
            c.kai.phone.sos.call();
            c.kai.phone.lines.tell(c.me.name, Trades.TOPIC, "ask abcdef");
        });
        c.arrives();
        assertFalse(c.kai.said.isEmpty());
        Trades.Deal deal = phone.trades.deals.stream().filter(one -> one.id.equals("abcdef")).findFirst().orElseThrow();
        c.me.turn(() -> phone.trades.accept(deal));
        c.arrives();
        List<String> said = new ArrayList<>(c.kai.said);
        for (String one : List.of("place abcdef 1 3 70 3", "offer abcdef 1 64 minecraft:diamond", "ok abcdef 1 1 1", "pay abcdef 1", "go abcdef 111 111", "seen abcdef", "done abcdef")) said.add(Lines.START + Trades.TOPIC + " " + one);
        for (String one : List.of("share", "where", "at 1 2 3 minecraft:overworld", "on example.org")) said.add(Lines.START + FindMy.TOPIC + " " + one);
        List<String> ids = List.of("abcdef", "0000", "ffff", "aaaaaa");
        Random dice = new Random(26);
        for (int i = 0; i < 30_000; i++) {
            String text = i % 2 == 0 ? made(dice, topics, ids) : bent(dice, said);
            boolean draws = i % 1500 == 0;
            try {
                c.me.turn(() -> {
                    if (!phone.lines.signal(false, "Kai", text) && !phone.calls.signal(false, "Kai", text)) phone.airdrop.signal(false, "Kai", text, new byte[0]);
                    if (draws) {
                        phone.trades.tick(net.minecraft.client.MinecraftClient.getInstance());
                        phone.findmy.tick(net.minecraft.client.MinecraftClient.getInstance());
                        phone.sos.tick(net.minecraft.client.MinecraftClient.getInstance());
                        c.shots.finger.screens();
                    }
                });
            } catch (Throwable wrong) {
                throw new AssertionError("this one: " + text, wrong);
            }
        }
        for (App app : List.of(App.FINDMY, App.WALLET, App.CALLS, App.MESSAGES)) c.me.turn(() -> {
            phone.open(app);
            c.shots.finger.screens();
        });
    }
}
