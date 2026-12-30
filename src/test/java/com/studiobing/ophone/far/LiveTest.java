package com.studiobing.ophone.far;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/** Going live over made-up relays on this computer. What's in the pieces doesn't matter here. */
class LiveTest {
    /** Somebody's phone, with what it has heard about lives. */
    private static final class Side implements Cubit.Ear, AutoCloseable {
        final TestAccount account;
        final Path folder;
        final Cubit cubit;
        final List<Bit> lives = new CopyOnWriteArrayList<>();
        final List<Air> airs = new CopyOnWriteArrayList<>();
        final List<byte[]> pieces = new CopyOnWriteArrayList<>();
        final ExecutorService game = Executors.newSingleThreadExecutor();

        Side(TestAccount account, Path folder, TestRelay... relays) {
            this.account = account;
            this.folder = folder;
            Far.Shelf shelf = CubitTest.Someone.shelf(folder);
            shelf.write("ways", Far.Ways.of(Arrays.stream(relays).map(TestRelay::address).toList(), Arrays.stream(relays).map(TestRelay::place).toList()));
            cubit = new Cubit(account, shelf, shelf, folder.resolve("files"), this, game, CubitTest.BOSS.id());
            cubit.on(true);
        }

        Side(String name, TestRelay... relays) throws Exception {
            this(new TestAccount(name), Files.createTempDirectory("ophone-live"), relays);
        }

        @Override
        public void member(Pass pass, String name) {
        }

        @Override
        public void bits(List<Bit> bits) {
            for (Bit bit : bits) if (bit.kind() == Bit.Kind.LIVE) lives.add(bit);
        }

        @Override
        public void posted(String ticket, String id) {
        }

        @Override
        public void airs(List<Air> now) {
            airs.addAll(now);
        }

        Bit live(UUID who) {
            return lives.stream().filter(one -> one.player().equals(who)).reduce((a, b) -> b).orElse(null);
        }

        Air.State state() {
            return airs.stream().filter(one -> one.what() == Air.What.STATE).reduce((a, b) -> b).map(Air::state).orElse(null);
        }

        long count(Air.What what) {
            return airs.stream().filter(one -> one.what() == what).count();
        }

        @Override
        public void close() {
            cubit.close();
            game.shutdown();
        }
    }

    private static byte[] some(int size) {
        byte[] some = new byte[size];
        Curve.RANDOM.nextBytes(some);
        return some;
    }

    private static boolean has(Side side, byte[] piece) {
        return side.pieces.stream().anyMatch(one -> Arrays.equals(one, piece));
    }

    @Test
    void fromOneToEverybody() throws Exception {
        try (TestRelay one = new TestRelay(); TestRelay two = new TestRelay(); Side alex = new Side("Alex", one, two); Side milo = new Side("Milo", one, two); Side nora = new Side("Nora", two)) {
            CubitTest.until("all three", () -> alex.cubit.connected() && milo.cubit.connected() && nora.cubit.connected());
            // Everybody's key is known once they've done something.
            alex.cubit.go("one", "Building a castle");
            CubitTest.until("they know", () -> milo.live(alex.account.id()) != null && nora.live(alex.account.id()) != null && alex.live(alex.account.id()) != null);
            Bit live = milo.live(alex.account.id());
            assertTrue(live.on());
            assertEquals("Building a castle", live.text());
            assertEquals(alex.cubit.live("one"), live.id());
            assertFalse(one.events.toString().contains("castle"));

            milo.cubit.tune(live, milo.pieces::add);
            CubitTest.until("somebody's there", () -> alex.count(Air.What.HERE) == 1);
            List<byte[]> all = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                byte[] piece = some(120_000 + i);
                all.add(piece);
                alex.cubit.cast(i, 4000, piece);
                CubitTest.until("piece " + i, () -> has(milo, piece));
            }
            for (int i = 0; i < 4; i++) assertArrayEquals(all.get(i), milo.pieces.get(i), "in their order");
            assertTrue(alex.cubit.casts());
            // They're closed where they are, at every place in turn.
            assertEquals(2, one.blobs.size());
            assertEquals(2, two.blobs.size());
            for (TestRelay relay : List.of(one, two)) assertTrue(relay.blobs.values().stream().noneMatch(blob -> all.stream().anyMatch(piece -> Arrays.equals(piece, blob))));

            // Whoever comes later begins with the newest one, and doesn't wait for it.
            long came = System.nanoTime();
            nora.cubit.tune(nora.live(alex.account.id()), nora.pieces::add);
            CubitTest.until("the newest piece", () -> !nora.pieces.isEmpty());
            assertTrue(System.nanoTime() - came < 2_000_000_000L);
            assertArrayEquals(all.get(3), nora.pieces.getFirst());

            // Hearts and words get to everybody, and nothing of that is kept anywhere.
            milo.cubit.air(Air.What.HERE, live.id(), "", 7);
            nora.cubit.air(Air.What.SAY, live.id(), "That tower!", 0);
            CubitTest.until("both", () -> alex.airs.stream().anyMatch(air -> air.hearts() == 7 && air.player().equals(milo.account.id())) && milo.airs.stream().anyMatch(air -> air.text().equals("That tower!") && air.player().equals(nora.account.id())));
            assertTrue(nora.airs.stream().noneMatch(air -> air.text().equals("That tower!")), "one's own don't come back");
            assertTrue(one.events.stream().noneMatch(event -> event.get("kind").getAsInt() == Air.KIND));
            assertFalse(two.passed.isEmpty());
            assertFalse(two.passed.toString().contains("tower"));

            // Nobody else can say anything about it.
            milo.cubit.go("two", "Mine");
            CubitTest.until("two of them", () -> nora.live(milo.account.id()) != null);
            alex.cubit.set(5, 123, true, List.of(milo.account.id()));
            CubitTest.until("how it is", () -> nora.state() != null && nora.state().paused());
            assertEquals(123, nora.state().hearts());
            assertEquals(5, nora.state().watching());
            assertEquals(List.of(milo.account.id()), nora.state().away());
            milo.cubit.over();

            // After a break it goes on at once, whichever number is next.
            alex.cubit.set(5, 123, false, List.of());
            byte[] after = some(90_000);
            came = System.nanoTime();
            alex.cubit.cast(9, 4000, after);
            CubitTest.until("after the break", () -> has(nora, after));
            assertTrue(System.nanoTime() - came < 2_000_000_000L, "nobody waits for what was never there");

            nora.cubit.leave();
            CubitTest.until("one less", () -> alex.count(Air.What.LEFT) == 1);
            alex.cubit.over();
            CubitTest.until("it's over", () -> !nora.live(alex.account.id()).on() && !alex.live(alex.account.id()).on());
        }
    }

    /** One place that refuses everything doesn't stop it, and a crash leaves nothing behind. */
    @Test
    void whatCanGoWrong() throws Exception {
        try (TestRelay fine = new TestRelay(); TestRelay broken = new TestRelay(); Side milo = new Side("Milo", fine, broken)) {
            broken.full = true;
            TestAccount who = new TestAccount("Alex");
            Path folder = Files.createTempDirectory("ophone-live");
            Side alex = new Side(who, folder, fine, broken);
            CubitTest.until("both", () -> alex.cubit.connected() && milo.cubit.connected());
            alex.cubit.go("one", "");
            CubitTest.until("known", () -> milo.live(who.id()) != null);
            milo.cubit.tune(milo.live(who.id()), milo.pieces::add);
            for (int i = 0; i < 4; i++) {
                byte[] piece = some(50_000);
                alex.cubit.cast(i, 4000, piece);
                CubitTest.until("piece " + i, () -> has(milo, piece));
            }
            assertEquals(4, fine.blobs.size());
            assertTrue(broken.blobs.isEmpty());
            // It remembers them the next time that it writes something, and then the game is gone.
            CubitTest.until("remembered", () -> {
                try (var all = Files.list(folder)) {
                    return all.filter(Files::isRegularFile).anyMatch(file -> {
                        try {
                            return Files.readString(file).split(fine.place(), -1).length >= 5 && !file.endsWith("ways");
                        } catch (java.io.IOException e) {
                            return false;
                        }
                    });
                } catch (java.io.IOException e) {
                    return false;
                }
            });
            Path copy = Files.createTempDirectory("ophone-live");
            try (var all = Files.list(folder)) {
                for (Path file : all.filter(Files::isRegularFile).toList()) Files.copy(file, copy.resolve(file.getFileName()));
            }
            assertTrue(milo.live(who.id()).on());
            try (Side again = new Side(who, copy, fine, broken)) {
                CubitTest.until("connected", again.cubit::connected);
                CubitTest.until("tidied up", () -> fine.blobs.isEmpty() && !milo.live(who.id()).on());
            } finally {
                alex.close();
            }
        }
    }
}
