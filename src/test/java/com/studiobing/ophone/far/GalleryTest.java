package com.studiobing.ophone.far;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Pictures that players choose for themselves, over made-up relays on this computer. */
public class GalleryTest {
    /** Somebody who shows a picture and looks at others. */
    public static final class Someone implements Gallery.Ear, AutoCloseable {
        public final TestAccount account;
        public final Gallery gallery;
        public final Map<UUID, String> files = new ConcurrentHashMap<>();
        final Path folder;
        final AtomicInteger made = new AtomicInteger();
        private final ExecutorService game = Executors.newSingleThreadExecutor();

        public Someone(TestAccount account, Path folder, TestRelay... relays) {
            this.account = account;
            this.folder = folder;
            Far.Shelf shelf = CubitTest.Someone.shelf(folder);
            shelf.write("ways", Far.Ways.of(Stream.of(relays).map(TestRelay::address).toList(), List.of()));
            gallery = new Gallery(account, shelf, shelf, folder.resolve("players"), this, game);
            gallery.on(true);
        }

        public Someone(String name, TestRelay... relays) throws Exception {
            this(new TestAccount(name), Files.createTempDirectory("ophone-gallery"), relays);
        }

        @Override
        public void picture(UUID player, long time, String file) {
            files.put(player, file == null ? "" : file);
        }

        public void shows(String name, byte[] picture) {
            gallery.mine(name, () -> {
                made.incrementAndGet();
                return picture;
            });
        }

        byte[] sees(Someone other) throws Exception {
            String file = files.get(other.account.id());
            return file == null || file.isEmpty() ? null : Files.readAllBytes(folder.resolve("players").resolve(file));
        }

        @Override
        public void close() {
            gallery.close();
            game.shutdown();
        }
    }

    static void until(String what, BooleanSupplier done) throws Exception {
        long end = System.nanoTime() + 15_000_000_000L;
        while (!done.getAsBoolean()) {
            assertTrue(System.nanoTime() < end, "never: " + what);
            Thread.sleep(15);
        }
    }

    /** As often as somebody who doesn't want to wait for a minute. */
    static void sees(Someone who, Someone other, byte[] picture) throws Exception {
        until("the picture", () -> {
            who.gallery.on(false);
            who.gallery.on(true);
            who.gallery.want(other.account.id());
            try {
                Thread.sleep(700);
                return java.util.Arrays.equals(picture, who.sees(other));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static byte[] noise(int length, int seed) {
        byte[] all = new byte[length];
        new Random(seed).nextBytes(all);
        return all;
    }

    private static long kept(TestRelay relay, UUID player) {
        return relay.events.stream().map(Event::read).filter(event -> Likeness.address(Likeness.PROFILE, player).equals(event.tag("d"))).count();
    }

    @Test
    void others() throws Exception {
        try (TestRelay one = new TestRelay(); TestRelay two = new TestRelay(); Someone noor = new Someone("Noor", one, two); Someone efe = new Someone("Efe", one, two)) {
            UUID who = noor.account.id();
            byte[] first = noise(Likeness.MOST, 1), second = noise(9000, 2);
            efe.gallery.want(who);
            Thread.sleep(900);
            assertTrue(efe.files.isEmpty(), "there's none yet");
            noor.shows("a.png", first);
            until("both have it", () -> kept(one, who) == 1 && kept(two, who) == 1);
            for (var event : one.events) assertFalse(event.toString().contains("Noor") || event.toString().contains(who.toString()), "nobody else can tell whose it is");
            sees(efe, noor, first);
            // The same one doesn't go out again.
            noor.shows("a.png", first);
            Thread.sleep(300);
            assertEquals(1, noor.made.get());
            // Another one takes its place everywhere, and the old file is gone.
            noor.shows("b.png", second);
            sees(efe, noor, second);
            assertEquals(1, kept(one, who));
            try (Stream<Path> files = Files.list(efe.folder.resolve("players"))) {
                assertEquals(1, files.count());
            }
            // And back to the skin.
            noor.shows(null, null);
            sees(efe, noor, null);
            assertEquals("", efe.files.get(who));
            try (Stream<Path> files = Files.list(efe.folder.resolve("players"))) {
                assertEquals(0, files.count());
            }
        }
    }

    /** Only the phone that belongs to the account can say what it looks like, and only the newest word counts. */
    @Test
    void tricks() throws Exception {
        TestAccount noor = new TestAccount("Noor"), mallory = new TestAccount("Mallory");
        long now = System.currentTimeMillis();
        byte[] picture = noise(500, 3), key = Curve.secret();
        Likeness real = Likeness.make(Likeness.PROFILE, noor.id(), "Noor", picture, now, noor.proof());
        assertArrayEquals(picture, Likeness.open(Likeness.PROFILE, real.event(key, now), noor.id(), noor, now).picture());
        // With somebody else's account, with another picture, another time, or for another player.
        assertNull(Likeness.open(Likeness.PROFILE, Likeness.make(Likeness.PROFILE, noor.id(), "Noor", picture, now, mallory.proof()).event(key, now), noor.id(), noor, now));
        for (Likeness wrong : List.of(new Likeness(Likeness.PROFILE, noor.id(), "Noor", now, noise(500, 4), real.until(), real.open(), real.proof(), real.signature()),
            new Likeness(Likeness.PROFILE, noor.id(), "Noor", now + 5000, picture, real.until(), real.open(), real.proof(), real.signature()),
            new Likeness(Likeness.PROFILE, mallory.id(), "Mallory", now, picture, real.until(), real.open(), real.proof(), real.signature())))
            assertNull(Likeness.open(Likeness.PROFILE, wrong.event(key, now), wrong.player(), noor, now));
        // Too large, too old, and not even one.
        assertNull(Likeness.open(Likeness.PROFILE, Likeness.make(Likeness.PROFILE, noor.id(), "Noor", noise(Likeness.MOST + 1, 5), now, noor.proof()).event(key, now), noor.id(), noor, now));
        assertNull(Likeness.open(Likeness.PROFILE, real.event(key, now), noor.id(), noor, now + Likeness.LASTS + 1));
        assertNull(Likeness.open(Likeness.PROFILE, Event.of(key, now / 1000, Claim.KIND, List.of(List.of("d", Likeness.address(Likeness.PROFILE, noor.id()))), "bm90IG9uZSwgYnV0IGxvbmcgZW5vdWdoIHRvIGxvb2sgbGlrZSBvbmU="), noor.id(), noor, now));

        try (TestRelay relay = new TestRelay(); Someone efe = new Someone("Efe", relay)) {
            // An old one that somebody has kept, with another key, next to the newest.
            byte[] old = noise(400, 6);
            Likeness before = Likeness.make(Likeness.PROFILE, noor.id(), "Noor", old, now - 60_000, noor.proof());
            relay.bring(real.event(key, now).json());
            relay.bring(before.event(Curve.secret(), now + 1000).json());
            efe.gallery.want(noor.id());
            until("there's one", () -> efe.files.containsKey(noor.id()));
            Thread.sleep(300);
            assertEquals(noor.id() + "-" + now + ".jpg", efe.files.get(noor.id()));
        }
    }

    /** What's remembered after the game was closed, and a relay that has lost it gets it again. */
    @Test
    void again() throws Exception {
        try (TestRelay relay = new TestRelay()) {
            Path folder = Files.createTempDirectory("ophone-gallery"), other = Files.createTempDirectory("ophone-gallery");
            TestAccount noor = new TestAccount("Noor"), efe = new TestAccount("Efe");
            byte[] picture = noise(700, 7);
            try (Someone one = new Someone(noor, folder, relay); Someone two = new Someone(efe, other, relay)) {
                one.shows("a.png", picture);
                until("it's there", () -> kept(relay, noor.id()) == 1);
                sees(two, one, picture);
            }
            relay.events.clear();
            try (Someone one = new Someone(noor, folder, relay); Someone two = new Someone(efe, other, relay)) {
                until("still known", () -> two.files.containsKey(noor.id()));
                assertArrayEquals(picture, two.sees(one));
                until("it's there again", () -> kept(relay, noor.id()) == 1);
                one.shows("a.png", picture);
                Thread.sleep(200);
                assertEquals(0, one.made.get(), "nothing new to say");
            }
            // Another account on the same computer has its own.
            try (Someone one = new Someone(efe, folder, relay)) {
                one.shows("a.png", picture);
                until("both are there", () -> kept(relay, efe.id()) == 1);
                assertEquals(1, one.made.get());
            }
        }
    }

    /** Nobody is connected who doesn't need it. */
    @Test
    void quiet() throws Exception {
        try (TestRelay relay = new TestRelay(); Someone efe = new Someone("Efe", relay)) {
            efe.shows(null, null);
            Thread.sleep(500);
            assertEquals(0, relay.guests.size());
            efe.gallery.want(UUID.randomUUID());
            until("connected", () -> relay.guests.size() == 1);
            efe.gallery.on(false);
            until("not anymore", () -> relay.guests.isEmpty());
            efe.gallery.want(UUID.randomUUID());
            Thread.sleep(500);
            assertEquals(0, relay.guests.size());
            assertEquals(0, relay.events.size());
        }
    }
}
