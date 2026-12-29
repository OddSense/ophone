package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Whether it hears its name, and only that. The second part needs -Plive with the speech file and some talking (wav, 16,000 a second) in its folder "speech". */
class ListenerTest {
    @Test
    void name() {
        assertEquals("what time is it?", Listener.after("Hey Siri, what time is it?"));
        assertEquals("open the map", Listener.after("Hey, Siri. Open the map.").toLowerCase());
        assertEquals("", Listener.after("Hey Siri."));
        assertEquals("turn on the flashlight", Listener.after("Siri turn on the flashlight"));
        assertEquals("what time is it?", Listener.after("K. Siri, what time is it?"));
        assertEquals("text Kai", Listener.after("okay hey Siri, text Kai"));
        for (String other : List.of("Are you serious?", "I live in Syria", "the city is far away", "a series of caves", "Hey guys", "Hey Sarah, look", "I asked Siri yesterday", "")) assertNull(Listener.after(other), other);
    }

    /** Nothing's understood here: the words are given to it. */
    @Test
    void waits() {
        List<String> asked = new ArrayList<>();
        AtomicInteger looks = new AtomicInteger(), called = new AtomicInteger();
        String[] says = {""};
        Listener[] listener = {null};
        listener[0] = new Listener(new Listener.Owner() {
            @Override
            public void understand(Listener.Look look) {
                looks.incrementAndGet();
                assertTrue(look.sound().length <= 16 * Ears.RATE);
                listener[0].heard(look, says[0]);
            }

            @Override
            public void called() {
                called.incrementAndGet();
            }

            @Override
            public void follows(String words) {
            }

            @Override
            public void asked(String question) {
                asked.add(question);
            }
        });
        Random luck = new Random(3);
        feed(listener[0], 0, 200, luck);
        assertEquals(0, looks.get(), "silence is nothing to understand");
        // Somebody talks for half a minute without a break: two looks, and no more.
        says[0] = "so basically we were over there and";
        feed(listener[0], 0.2F, 1500, luck);
        assertEquals(2, looks.get());
        feed(listener[0], 0, 60, luck);
        says[0] = "Hey Siri";
        feed(listener[0], 0.2F, 40, luck);
        feed(listener[0], 0, 30, luck);
        assertEquals(1, called.get());
        assertEquals(0, asked.size(), "there's nothing to answer yet");
        says[0] = "Hey Siri, what time is it?";
        feed(listener[0], 0.2F, 60, luck);
        feed(listener[0], 0, 60, luck);
        assertEquals(List.of("what time is it?"), asked);
        // It's only for one question.
        says[0] = "what time is it in there";
        feed(listener[0], 0.2F, 60, luck);
        feed(listener[0], 0, 60, luck);
        assertEquals(1, asked.size());
        // With the button there's no name, and saying nothing ends it.
        listener[0].ask();
        feed(listener[0], 0.2F, 60, luck);
        feed(listener[0], 0, 60, luck);
        assertEquals("what time is it in there", asked.getLast());
        listener[0].ask();
        feed(listener[0], 0, 320, luck);
        assertEquals("", asked.getLast());
        assertEquals(3, asked.size());
    }

    private static void feed(Listener to, float loud, int frames, Random luck) {
        for (int i = 0; i < frames; i++) {
            float[] frame = new float[Listener.FRAME];
            for (int j = 0; j < frame.length; j++) frame[j] = (float) (loud * Math.sin(j * 0.12) + luck.nextGaussian() * 0.0006);
            to.add(frame);
        }
    }

    @Test
    void hears() throws Exception {
        Path live = System.getProperty("live") == null ? null : Path.of(System.getProperty("live"));
        if (live == null || !Files.isDirectory(live.resolve("speech")) || !Ears.there(live.resolve("voice"))) return;
        Ears.open(live.resolve("voice"), List.of());
        List<Path> files;
        try (var all = Files.list(live.resolve("speech"))) {
            files = all.filter(f -> f.toString().endsWith(".wav")).sorted().toList();
        }
        int named = 0, right = 0, wrong = 0, looks = 0, others = 0;
        long took = 0, longest = 0;
        for (Path file : files) {
            byte[] raw = Files.readAllBytes(file);
            int start = 0;
            for (int i = 12; i + 8 < raw.length; ) {
                int size = raw[i + 4] & 255 | (raw[i + 5] & 255) << 8 | (raw[i + 6] & 255) << 16 | raw[i + 7] << 24;
                if (new String(raw, i, 4).equals("data")) {
                    start = i + 8;
                    break;
                }
                i += 8 + size;
            }
            float[] sound = new float[(raw.length - start) / 2 + 3 * Ears.RATE];
            Random luck = new Random(5);
            for (int i = 0; i < sound.length; i++) sound[i] = (float) luck.nextGaussian() * 0.002F;
            for (int i = 0; i < (raw.length - start) / 2; i++) sound[i + Ears.RATE / 2] += (short) (raw[start + i * 2] & 255 | raw[start + i * 2 + 1] << 8) / 32768F * 0.5F;
            List<String> asked = new ArrayList<>(), heard = new ArrayList<>();
            boolean[] called = {false};
            int[] n = {0};
            long[] time = {0, 0};
            Listener[] listener = {null};
            listener[0] = new Listener(new Listener.Owner() {
                @Override
                public void understand(Listener.Look look) {
                    long from = System.nanoTime();
                    String text = Ears.hear(look.sound());
                    long ms = (System.nanoTime() - from) / 1_000_000;
                    time[0] += ms;
                    time[1] = Math.max(time[1], ms);
                    n[0]++;
                    heard.add(text);
                    listener[0].heard(look, text);
                }

                @Override
                public void called() {
                    called[0] = true;
                }

                @Override
                public void follows(String words) {
                }

                @Override
                public void asked(String question) {
                    asked.add(question);
                }
            });
            for (int i = 0; i + Listener.FRAME <= sound.length; i += Listener.FRAME) listener[0].add(Arrays.copyOfRange(sound, i, i + Listener.FRAME));
            boolean name = file.getFileName().toString().startsWith("a");
            looks += n[0];
            took += time[0];
            longest = Math.max(longest, time[1]);
            if (name) named++;
            else others++;
            if (name && called[0]) right++;
            if (!name && called[0]) wrong++;
            if (name || called[0]) System.out.println("LIVE " + file.getFileName() + " " + (called[0] ? "called" : "MISSED") + " asked " + asked + (called[0] && asked.size() == 1 ? "" : " heard " + heard));
        }
        System.out.println("LIVE name heard " + right + " of " + named + ", wrongly " + wrong + " of " + others + ", " + looks + " looks, " + took / Math.max(1, looks) + " ms each, longest " + longest);
    }
}
