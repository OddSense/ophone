package com.studiobing.ophone;

import net.minecraft.client.sound.TickableSoundInstance;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ringtones and alerts, with a speaker that only writes down what it's told to play. */
class TonesTest {
    private static final Path SHELF = Tones.shelf, DRAWER = Tones.drawer;

    private static final class Quiet implements Music.Speaker {
        final List<TickableSoundInstance> on = new ArrayList<>();
        int played;

        @Override
        public InputStream open(Identifier file) {
            return InputStream.nullInputStream();
        }

        @Override
        public void play(TickableSoundInstance song) {
            played++;
            on.add(song);
        }

        @Override
        public void stop(TickableSoundInstance song) {
            on.remove(song);
        }

        @Override
        public boolean plays(TickableSoundInstance song) {
            return on.contains(song);
        }
    }

    private final Quiet speaker = new Quiet();

    private Tones tones(Settings settings) {
        return new Tones(settings, () -> speaker);
    }

    private static Settings settings() throws Exception {
        return new Settings(Files.createTempDirectory("ophone-tones").resolve("ophone.json"));
    }

    @AfterEach
    void back() {
        Tones.look(SHELF, DRAWER);
    }

    private static void ticks(Tones tones, int count) throws InterruptedException {
        for (int i = 0; i < count; i++) {
            tones.tick();
            Thread.sleep(50);
        }
    }

    private static double[] loud(short[] all) {
        double most = 0, sum = 0;
        for (short one : all) {
            most = Math.max(most, Math.abs(one) / 32768.0);
            sum += one / 32768.0 * one / 32768.0;
        }
        return new double[]{most, Math.sqrt(sum / all.length)};
    }

    /** Where Apple's are there, it's them, and they can really be read. */
    @Test
    void apples() throws Exception {
        if (!Files.isDirectory(SHELF)) return;
        List<Tones.Choice> rings = Tones.rings(), alerts = Tones.alerts();
        System.out.println("LIVE " + rings.size() + " ringtones: " + rings.stream().map(one -> one.name() + (one.classic() ? "*" : "")).toList());
        System.out.println("LIVE " + alerts.size() + " alerts: " + alerts.stream().map(one -> one.name() + (one.classic() ? "*" : "")).toList());
        assertEquals("Reflection", rings.getFirst().name());
        assertEquals("Rebound", alerts.getFirst().name());
        assertEquals(rings.size(), rings.stream().map(Tones.Choice::name).distinct().count());
        assertTrue(rings.size() > 40 && alerts.size() > 20);
        assertFalse(rings.getFirst().classic());
        for (String name : List.of("Opening", "Marimba", "Radar", "Harp", "Chimes", "Playtime")) assertEquals(name, Tones.pick(rings, name).name());
        for (int i = 0; i < Chimes.COUNT; i++) assertNotNull(Chimes.of(i).file(), Chimes.of(i).name());
        Tones tones = tones(settings());
        Set<String> before = temporary();
        for (Tones.Choice one : List.of(rings.getFirst(), alerts.getFirst(), Tones.pick(rings, "Marimba"), Tones.pick(alerts, "Tri-Tone"))) {
            long start = System.nanoTime();
            short[] sound = tones.load(one).join();
            double[] loud = loud(sound);
            System.out.println("LIVE " + one.name() + " " + sound.length / 2 / (double) Reel.RATE + " s, loudest " + loud[0] + ", read in " + (System.nanoTime() - start) / 1_000_000 + " ms");
            assertTrue(sound.length > Reel.RATE / 2 && loud[0] > 0.1, one.name());
        }
        // Another test can be reading one right now, but that's gone in a moment too.
        Set<String> left = temporary();
        left.removeAll(before);
        for (int i = 0; i < 100 && !left.isEmpty(); i++) {
            Thread.sleep(100);
            left.retainAll(temporary());
        }
        assertEquals(Set.of(), left, "no copy stays anywhere");
    }

    private static Set<String> temporary() throws Exception {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.matches("ophone\\d+\\.wav")).collect(Collectors.toSet());
        }
    }

    /** Without them it's the mod's own, which are never silent and never too loud. */
    @Test
    void others() throws Exception {
        Tones.look(Path.of("/nowhere"), Path.of("/nowhere"));
        List<Tones.Choice> rings = Tones.rings(), alerts = Tones.alerts();
        assertEquals(List.of("skylight", "chimes", "harp", "playtime", "arcade"), rings.stream().map(Tones.Choice::name).toList());
        assertEquals(List.of("bounce", "glimmer", "tap", "strum"), alerts.stream().map(Tones.Choice::name).toList());
        String texts = new String(TonesTest.class.getResourceAsStream("/assets/ophone/lang/en_us.json").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        for (List<Tones.Choice> some : List.of(rings, alerts)) for (Tones.Choice one : some) assertTrue(texts.contains("\"ophone.tone." + one.name() + "\""), one.name());
        Tones tones = tones(settings());
        List<Tones.Choice> all = new ArrayList<>(rings);
        all.addAll(alerts);
        for (int i = 0; i < Chimes.COUNT; i++) {
            assertNull(Chimes.of(i).file());
            all.add(Chimes.of(i));
        }
        for (Tones.Choice one : all) {
            long start = System.nanoTime();
            short[] sound = tones.load(one).join();
            double[] loud = loud(sound);
            System.out.println("LIVE " + one.name() + " " + sound.length / 2 / (double) Reel.RATE + " s, loudest " + loud[0] + ", all of it " + loud[1] + ", made in " + (System.nanoTime() - start) / 1_000_000 + " ms");
            assertTrue(loud[0] > 0.35 && loud[0] <= 0.41, one.name());
            assertTrue(loud[1] > 0.01, one.name());
        }
        String folder = System.getProperty("pictures");
        if (folder != null) for (Tones.Choice one : all) Files.write(Path.of(folder, "tone-" + one.name() + ".pcm"), bytes(tones.load(one).join()));
        for (short[] one : List.of(Mallets.ringback(), Mallets.sent(), Mallets.received())) assertTrue(loud(one)[0] > 0.1 && loud(one)[0] < 0.6);
        assertEquals("harp", Tones.pick(rings, "Harp").name());
        assertEquals("skylight", Tones.pick(rings, "Marimba").name(), "one that only a Mac has");
        assertEquals("skylight", Tones.pick(rings, null).name());
    }

    private static byte[] bytes(short[] sound) {
        var to = java.nio.ByteBuffer.allocate(sound.length * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        to.asShortBuffer().put(sound);
        return to.array();
    }

    @Test
    void ringsUntilSomebodyPicksUp() throws Exception {
        Tones.look(Path.of("/nowhere"), Path.of("/nowhere"));
        Settings settings = settings();
        Tones tones = tones(settings);
        tones.load(tones.ringtone()).join();
        tones.ring(tones.ringtone(), Tones.CALL, false);
        ticks(tones, 6);
        assertEquals(1, speaker.on.size());
        tones.ring(tones.ringtone(), Tones.CALL, false);
        ticks(tones, 3);
        assertEquals(1, speaker.played, "it goes on and doesn't start again");
        assertTrue(speaker.on.getFirst().getVolume() > 0.3F);
        settings.muted(true);
        assertEquals(0, speaker.on.getFirst().getVolume(), "the key on the side makes it silent");
        settings.muted(false);
        tones.quiet();
        assertFalse(tones.sounds());
        ticks(tones, 6);
        assertTrue(speaker.on.isEmpty(), "it's over when somebody picks up");

        // Nobody asks for it anymore, like after a lost connection.
        tones.ring(tones.ringtone(), 200, false);
        ticks(tones, 12);
        assertTrue(speaker.on.isEmpty());

        // An alarm is heard even then.
        settings.muted(true);
        tones.ring(Chimes.of(0), Tones.SOON, true);
        tones.load(Chimes.of(0)).join();
        tones.tick();
        assertTrue(speaker.on.getFirst().getVolume() > 0.3F);
    }

    @Test
    void onceForEverythingElse() throws Exception {
        Tones.look(Path.of("/nowhere"), Path.of("/nowhere"));
        Tones tones = tones(settings());
        tones.load(tones.alertTone()).join();
        tones.alert();
        tones.sent();
        tones.received();
        ticks(tones, 8);
        assertEquals(3, speaker.played);
        ticks(tones, 30);
        assertTrue(speaker.on.isEmpty(), "each only once");
        // Looking for one in the list: the next one takes over, and it's over with the page.
        tones.show(Tones.rings().get(1));
        ticks(tones, 4);
        tones.keep();
        tones.show(Tones.rings().get(2));
        for (int i = 0; i < 10; i++) {
            tones.keep();
            ticks(tones, 1);
        }
        assertEquals(1, speaker.on.size());
        ticks(tones, 14);
        assertTrue(speaker.on.isEmpty());
    }

    /** What the tone hands to the game starts over without a hole. */
    @Test
    void around() throws Exception {
        Tones.look(Path.of("/nowhere"), Path.of("/nowhere"));
        Tones tones = tones(settings());
        short[] sound = tones.load(Chimes.of(1)).join();
        tones.ring(Chimes.of(1), 5000, true);
        tones.tick();
        var stream = ((Tone) speaker.on.getFirst()).stream();
        int got = 0;
        while (got < sound.length + 5000) {
            var some = stream.read(16384).asShortBuffer();
            assertTrue(some.remaining() > 0);
            while (some.hasRemaining()) assertEquals(sound[got++ % sound.length], some.get());
        }
    }

    /** Whoever had chosen one before still has it. */
    @Test
    void remembers() throws Exception {
        Path file = Files.createTempDirectory("ophone-tones").resolve("ophone.json");
        Files.writeString(file, "{\"look\":{\"ringtone\":2}}");
        assertEquals("Harp", new Settings(file).look().ring);
        Files.writeString(file, "{\"look\":{\"ringtone\":0}}");
        assertNull(new Settings(file).look().ring);
    }
}
