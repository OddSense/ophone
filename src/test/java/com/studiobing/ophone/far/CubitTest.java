package com.studiobing.ophone.far;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** Phones that post, like and report over made-up relays on this computer. */
public class CubitTest {
    public static final TestAccount BOSS = new TestAccount("Boss");

    /** Somebody's phone, with what it has been told. */
    public static final class Someone implements Cubit.Ear, AutoCloseable {
        public final TestAccount account;
        public final Cubit cubit;
        public final Map<String, Bit> bits = new ConcurrentHashMap<>();
        public final Map<UUID, String> names = new ConcurrentHashMap<>(), bios = new ConcurrentHashMap<>();
        final Map<String, String> posted = new ConcurrentHashMap<>();
        final List<Bit> all = new CopyOnWriteArrayList<>();
        public final Path folder;
        final ExecutorService game = Executors.newSingleThreadExecutor();

        /** Files as they're on a disk. */
        public static Far.Shelf shelf(Path folder) {
            Gson gson = new Gson();
            return new Far.Shelf() {
                @Override
                public <T> T read(String name, Class<T> type) {
                    try {
                        return Files.exists(folder.resolve(name)) ? gson.fromJson(Files.readString(folder.resolve(name)), type) : null;
                    } catch (java.io.IOException e) {
                        throw new IllegalStateException(e);
                    }
                }

                @Override
                public void write(String name, Object what) {
                    try {
                        Files.createDirectories(folder);
                        Files.writeString(folder.resolve(name), gson.toJson(what));
                    } catch (java.io.IOException e) {
                        throw new IllegalStateException(e);
                    }
                }
            };
        }

        public Someone(TestAccount account, Path folder, TestRelay... relays) {
            this.account = account;
            this.folder = folder;
            Far.Shelf shelf = shelf(folder);
            shelf.write("ways", Far.Ways.of(List.of(relays).stream().map(TestRelay::address).toList(), List.of(relays).stream().map(TestRelay::place).toList()));
            cubit = new Cubit(account, shelf, shelf, folder.resolve("files"), this, game, BOSS.id());
            cubit.on(true);
        }

        public Someone(String name, TestRelay... relays) throws Exception {
            this(new TestAccount(name), Files.createTempDirectory("ophone-cubit"), relays);
        }

        @Override
        public void member(Pass pass, String name) {
            names.put(pass.player(), name);
            bios.put(pass.player(), pass.bio());
        }

        @Override
        public void bits(List<Bit> now) {
            for (Bit bit : now) {
                all.add(bit);
                bits.put(bit.key() + Bit.place(bit.kind(), bit.id(), bit.about()), bit);
            }
        }

        @Override
        public void posted(String ticket, String id) {
            posted.put(ticket, id == null ? "" : id);
        }

        public long count(Bit.Kind kind, String about) {
            return bits.values().stream().filter(bit -> bit.kind() == kind && bit.about().equals(about) && bit.on()).count();
        }

        public Bit post(String id) {
            return bits.values().stream().filter(bit -> bit.kind() == Bit.Kind.POST && bit.id().equals(id) && bit.on()).findFirst().orElse(null);
        }

        String post(String text, byte[] small, byte[] large) throws Exception {
            return post(text, Files.write(Files.createTempFile("ophone", ".jpg"), small), Files.write(Files.createTempFile("ophone", ".jpg"), large), 900, 1200, 0, new byte[]{1, 2, 3}, List.of());
        }

        /** @param seconds of a video, or 0 for a photo */
        public String post(String text, Path small, Path large, int wide, int high, int seconds, byte[] look, List<Bit.Tag> tags) throws Exception {
            String ticket = Letter.newId();
            until("connected", cubit::connected);
            cubit.post(new Cubit.Draft(ticket, small, large, seconds > 0 ? Letter.Parcel.Sort.VIDEO : Letter.Parcel.Sort.PHOTO, wide / 3, high / 3, wide, high, seconds, look, text, tags));
            until("posted " + text, () -> posted.containsKey(ticket));
            return posted.get(ticket);
        }

        @Override
        public void close() {
            cubit.close();
            game.shutdown();
        }
    }

    static void until(String what, BooleanSupplier done) throws InterruptedException {
        long end = System.nanoTime() + 20_000_000_000L;
        while (!done.getAsBoolean()) {
            if (System.nanoTime() > end) throw new AssertionError("Never happened: " + what);
            Thread.sleep(15);
        }
    }

    private static byte[] some(int size) {
        byte[] some = new byte[size];
        Curve.RANDOM.nextBytes(some);
        return some;
    }

    @Test
    void everybodySeesIt() throws Exception {
        byte[] small = some(20_000), large = some(300_000);
        try (TestRelay one = new TestRelay(); TestRelay two = new TestRelay(); Someone alex = new Someone("Alex", one, two); Someone milo = new Someone("Milo", one, two)) {
            until("both", () -> alex.cubit.connected() && milo.cubit.connected());
            alex.cubit.bio("Builds things");
            String id = alex.post("My new base", small, large);
            assertEquals(64, id.length());
            until("it's there at once", () -> milo.post(id) != null && "Alex".equals(milo.names.get(alex.account.id())));
            Bit post = milo.post(id);
            assertEquals("My new base", post.text());
            assertEquals(alex.account.id(), post.player());
            assertEquals("Builds things", milo.bios.get(alex.account.id()));

            // The files are closed where they are, and open here.
            for (Letter.Parcel parcel : List.of(post.shot().small(), post.shot().large())) {
                Path to = milo.folder.resolve("came");
                boolean[] there = {false};
                milo.cubit.fetch(parcel, to, fine -> there[0] = fine);
                until("the picture", () -> there[0]);
                assertArrayEquals(parcel == post.shot().small() ? small : large, Files.readAllBytes(to));
            }
            assertTrue(one.blobs.values().stream().noneMatch(blob -> java.util.Arrays.equals(blob, small) || java.util.Arrays.equals(blob, large)));
            assertFalse(one.events.toString().contains("My new base"));

            // Likes, a comment and a follow.
            alex.cubit.about(List.of(id));
            milo.cubit.say(Bit.Kind.LIKE, id, alex.account.id(), true, "");
            milo.cubit.comment(id, alex.account.id(), "So good!");
            milo.cubit.say(Bit.Kind.FOLLOW, alex.account.id().toString(), alex.account.id(), true, "");
            until("all of them", () -> alex.count(Bit.Kind.LIKE, id) == 1 && alex.count(Bit.Kind.COMMENT, id) == 1 && alex.count(Bit.Kind.FOLLOW, alex.account.id().toString()) == 1);
            Bit comment = alex.bits.values().stream().filter(bit -> bit.kind() == Bit.Kind.COMMENT).findFirst().orElseThrow();
            assertEquals("So good!", comment.text());
            assertEquals(milo.account.id(), comment.player());

            // Back and forth within one second, and the last one counts.
            for (int i = 0; i < 5; i++) milo.cubit.say(Bit.Kind.LIKE, id, alex.account.id(), i % 2 == 1, "");
            until("no like anymore", () -> alex.all.stream().filter(bit -> bit.kind() == Bit.Kind.LIKE).count() >= 4 && alex.count(Bit.Kind.LIKE, id) == 0);
            assertEquals(1, one.events.stream().filter(event -> Bit.kind(Event.read(event)) == Bit.Kind.LIKE).count());

            // Somebody who comes later finds it in every way.
            try (Someone nora = new Someone("Nora", two)) {
                until("connected", nora.cubit::connected);
                boolean[] done = new boolean[5];
                nora.cubit.older(System.currentTimeMillis() + 5000, next -> done[0] = nora.post(id) != null);
                until("the newest ones", () -> done[0]);
                nora.cubit.of(List.of(alex.account.id()), System.currentTimeMillis() + 5000, next -> done[1] = nora.post(id) != null);
                nora.cubit.one(id, () -> done[2] = true);
                nora.cubit.find("al", () -> done[3] = "Alex".equals(nora.names.get(alex.account.id())));
                until("asked for", () -> done[1] && done[2] && done[3]);
                assertNull(nora.names.get(BOSS.id()));
                nora.cubit.follows(alex.account.id(), () -> done[4] = nora.count(Bit.Kind.FOLLOW, alex.account.id().toString()) == 1);
                until("followers", () -> done[4]);
            }

            // Gone for everybody, with its files.
            alex.cubit.remove(alex.post(id));
            until("gone", () -> milo.post(id) == null && one.blobs.isEmpty() && two.blobs.isEmpty());
        }
    }

    /** Nobody can do something in the name of somebody else, or put something in the place of what others have made. */
    @Test
    void onlyRealOnes() throws Exception {
        try (TestRelay relay = new TestRelay(); Someone milo = new Someone("Milo", relay)) {
            TestAccount alex = new TestAccount("Alex");
            byte[] secret = Curve.secret(), other = Curve.secret();
            String key = HexFormat.of().formatHex(Curve.open(secret)), theirs = HexFormat.of().formatHex(Curve.open(other));
            long now = System.currentTimeMillis();
            Pass right = Pass.make(key, alex.id(), "Alex", "", now, alex.proof());
            assertTrue(right.real(milo.account, now));
            // The same words from another key, somebody else's number, a longer bio, and one that Mojang never signed.
            assertFalse(new Pass(right.player(), right.name(), right.time(), theirs, right.bio(), right.until(), right.open(), right.proof(), right.signature()).real(milo.account, now));
            assertFalse(new Pass(BOSS.id(), right.name(), right.time(), key, right.bio(), right.until(), right.open(), right.proof(), right.signature()).real(milo.account, now));
            TestAccount fake = new TestAccount(BOSS.id(), "Boss");
            Account.Proof proof = fake.proof();
            byte[] nothing = proof.signature().clone();
            nothing[5] ^= 1;
            assertFalse(Pass.make(key, BOSS.id(), "Boss", "", now, new Account.Proof(proof.until(), proof.open(), nothing, proof.secret())).real(milo.account, now));

            // On the relay: copied to another key, it says nothing about that one.
            Event pass = Event.of(secret, now / 1000, Bit.KIND, right.tags(), Bit.closed(right.json()));
            assertNotNull(Pass.open(pass, milo.account, now));
            assertNull(Pass.open(Event.of(other, now / 1000, Bit.KIND, right.tags(), pass.content()), milo.account, now));

            until("connected", milo.cubit::connected);
            Bit.Shot shot = shot();
            Event good = Bit.event(secret, Bit.Kind.POST, "a1", "", alex.id(), now, now / 1000, true, "real", shot);
            Bit read = Bit.read(good, alex.id());
            assertNotNull(read);
            // A comment of somebody else can't get its place, nor can a like that says it's from another day be newer than now.
            assertNull(Bit.read(Event.of(other, now / 1000, Bit.KIND, good.tags(), good.content()), alex.id()));
            assertNull(Bit.read(good, milo.account.id()));
            assertTrue(Bit.read(Bit.event(secret, Bit.Kind.LIKE, "", read.id(), alex.id(), now + 900_000_000L, now / 1000, true, "", null), alex.id()).time() <= now + 1000);
            assertNull(Bit.read(Bit.event(secret, Bit.Kind.COMMENT, "a", read.id(), alex.id(), now, now / 1000, true, "x".repeat(Bit.WORDS + 1), null), alex.id()));
            assertNull(Bit.read(Bit.event(secret, Bit.Kind.LIKE, "", "not a post", alex.id(), now, now / 1000, true, "", null), alex.id()));

            // From a key without a pass, nothing arrives. Neither do rules from anybody but the one who decides.
            relay.bring(Bit.event(other, Bit.Kind.POST, "b1", "", BOSS.id(), now, now / 1000, true, "nobody", shot).json());
            relay.bring(pass.json());
            relay.bring(good.json());
            relay.bring(Bit.event(secret, Bit.Kind.RULE, "", read.id(), null, now, now / 1000, true, Bit.REMOVED, null).json());
            JsonObject broken = Bit.event(secret, Bit.Kind.POST, "c1", "", alex.id(), now, now / 1000, true, "broken", shot).json();
            broken.addProperty("sig", "0".repeat(128));
            relay.bring(broken);
            until("the real one", () -> milo.post(read.id()) != null);
            Thread.sleep(1500);
            assertEquals(1, milo.bits.size(), milo.bits.toString());
        }
    }

    static Bit.Shot shot() {
        Letter.Parcel parcel = new Letter.Parcel(Letter.Parcel.Sort.PHOTO, List.of("http://127.0.0.1:1/" + "0".repeat(64)), new byte[32], new byte[12], "0".repeat(64), 1000, 300, 400, 0, new byte[0]);
        return new Bit.Shot(parcel, parcel, List.of());
    }

    /** Who's in a photo goes along with it. Phones that don't know that don't mind, and what's wrong in there is left out. */
    @Test
    void tags() throws Exception {
        TestAccount alex = new TestAccount("Alex");
        byte[] secret = new byte[32];
        secret[31] = 7;
        long now = System.currentTimeMillis();
        Bit.Shot plain = shot();
        Bit.Tag milo = new Bit.Tag(TestAccount.number("Milo"), "Milo", 0.1234567F, 1), bedrock = new Bit.Tag(TestAccount.number("Zuri"), ".Zuri", 0, 0.5F), somewhere = new Bit.Tag(TestAccount.number("Kai"), "Kai", -1, -1);
        Event event = Bit.event(secret, Bit.Kind.POST, "a1", "", alex.id(), now, now / 1000, true, "All of us", new Bit.Shot(plain.small(), plain.large(), List.of(milo, bedrock, somewhere)));
        Bit read = Bit.read(event, alex.id());
        assertEquals(List.of(milo.at(0.123F, 1), bedrock, somewhere), read.shot().tags());
        assertTrue(read.shot().tags().getFirst().placed() && !read.shot().tags().getLast().placed());
        assertFalse(event.json().toString().contains("Milo") || event.json().toString().contains(milo.player().toString()), "not for everybody to read");
        assertFalse(Bit.opened(Bit.event(secret, Bit.Kind.POST, "a2", "", alex.id(), now, now / 1000, true, "", plain)).has("tags"), "nothing new without anybody");
        assertEquals(List.of(), Bit.read(Bit.event(secret, Bit.Kind.POST, "a2", "", alex.id(), now, now / 1000, true, "", plain), alex.id()).shot().tags());

        // As many as there can be, with the longest words, still fit.
        List<Bit.Tag> many = new ArrayList<>();
        for (int i = 0; i < 30; i++) many.add(new Bit.Tag(UUID.randomUUID(), "Name_with_16_is" + i % 10, i / 30F, 0.777F));
        many.add(5, many.getFirst());
        many.add(3, new Bit.Tag(UUID.randomUUID(), "no name", 0.5F, 0.5F));
        many.add(3, new Bit.Tag(UUID.randomUUID(), "\u00a7cRed", 0.5F, 0.5F));
        many.add(3, new Bit.Tag(UUID.randomUUID(), "Outside", 1.5F, 0.5F));
        many.add(3, new Bit.Tag(UUID.randomUUID(), "Nowhere", Float.NaN, 0.5F));
        Bit large = Bit.read(Bit.event(secret, Bit.Kind.POST, "a3", "", alex.id(), now, now / 1000, true, "\u00e4".repeat(Bit.CAPTION), new Bit.Shot(plain.small(), plain.large(), many)), alex.id());
        assertEquals(Bit.Tag.MOST, large.shot().tags().size());
        assertTrue(large.shot().tags().stream().allMatch(Bit.Tag::fine));
        assertEquals(Bit.Tag.MOST, large.shot().tags().stream().map(Bit.Tag::player).distinct().count());
        JsonObject json = Bit.opened(event);
        json.addProperty("tags", "nobody");
        assertEquals(List.of(), Bit.read(Event.of(secret, now / 1000, Bit.KIND, List.of(List.of("d", event.tag("d")), List.of("t", event.tag("t")), List.of("p", event.tag("p"))), Bit.closed(json)), alex.id()).shot().tags());
    }

    /** What was posted when it was still called Ender has to be found, so nothing on the relays may ever change with a new name. */
    @Test
    void staysTheSameOnTheRelays() {
        assertEquals("ophone-ender-post", Bit.tag(Bit.Kind.POST));
        assertEquals("ophone-ender-air", Air.TAG);
        assertEquals("oPhone Ender 1", Pass.FOR);
        // As the first version of it has made them.
        assertEquals("dc3a54e6eb6590fb6932c61cb840d622f6869141a403cf8dfe7b9277b4a0f76b", Bit.id(Bit.Kind.POST, "0".repeat(64), "abc"));
        assertEquals("350e17c1a1ccd22fcc37867d687649e53ee85a4420c1e0bad388a8d61a149a08", Bit.address(UUID.fromString("00000000-0000-4000-8000-000000000001")));
    }

    @Test
    void theOneWhoDecides() throws Exception {
        try (TestRelay relay = new TestRelay(); Someone alex = new Someone("Alex", relay); Someone milo = new Someone("Milo", relay); Someone boss = new Someone(BOSS, Files.createTempDirectory("ophone-cubit"), relay)) {
            assertTrue(boss.cubit.decides() && !milo.cubit.decides());
            String id = alex.post("Hm", some(2000), some(5000));
            until("seen", () -> milo.post(id) != null && boss.post(id) != null);
            milo.cubit.say(Bit.Kind.REPORT, id, null, true, "spam");
            until("a report", () -> boss.count(Bit.Kind.REPORT, id) == 1);
            boss.cubit.say(Bit.Kind.RULE, id, null, true, Bit.REMOVED);
            until("the rule", () -> milo.count(Bit.Kind.RULE, id) == 1 && alex.count(Bit.Kind.RULE, id) == 1);
            boss.cubit.say(Bit.Kind.RULE, alex.account.id().toString(), null, true, Bit.BANNED);
            until("banned", () -> milo.count(Bit.Kind.RULE, alex.account.id().toString()) == 1);
            // Also for somebody who only comes now.
            try (Someone nora = new Someone("Nora", relay)) {
                until("rules", () -> nora.count(Bit.Kind.RULE, id) == 1 && nora.count(Bit.Kind.RULE, alex.account.id().toString()) == 1);
            }
        }
    }

    /** What relays and places have forgotten comes back with the phone it's from. */
    @Test
    void comesBack() throws Exception {
        Path folder = Files.createTempDirectory("ophone-cubit");
        TestAccount account = new TestAccount("Alex");
        try (TestRelay relay = new TestRelay(); TestRelay late = new TestRelay()) {
            String id;
            try (Someone alex = new Someone(account, folder, relay)) {
                id = alex.post("Still here", some(3000), some(9000));
                alex.cubit.say(Bit.Kind.LIKE, id, account.id(), true, "");
                until("liked", () -> alex.count(Bit.Kind.LIKE, id) == 1);
            }
            assertEquals(3, relay.events.size());
            relay.events.clear();
            Map<String, byte[]> blobs = new HashMap<>(relay.blobs);
            relay.blobs.clear();
            try (Someone alex = new Someone(account, folder, relay, late)) {
                // It knows its own ones before it's connected.
                until("known", () -> alex.post(id) != null);
                until("told again", () -> relay.events.size() == 3 && late.events.size() == 3);
                var mend = Cubit.class.getDeclaredMethod("mend");
                mend.setAccessible(true);
                var run = Cubit.class.getDeclaredMethod("run", Runnable.class);
                run.setAccessible(true);
                run.invoke(alex.cubit, (Runnable) () -> {
                    try {
                        mend.invoke(alex.cubit);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                });
                until("its files", () -> relay.blobs.keySet().equals(blobs.keySet()));
            }
            // Without any relay there's nothing to post to, and it says so.
            relay.refuses = late.refuses = true;
            try (Someone milo = new Someone("Milo", relay)) {
                assertEquals("", milo.post("Nobody wants it", some(2000), some(2000)));
                until("gone again", () -> milo.bits.values().stream().noneMatch(bit -> bit.on() && bit.player().equals(milo.account.id())));
            }
            relay.refuses = false;
            relay.full = late.full = true;
            try (Someone milo = new Someone("Milo", relay)) {
                assertEquals("", milo.post("No room", some(2000), some(2000)));
            }
        }
    }

    /** Somebody without a real account can look, but not post. */
    @Test
    void onlyLooks() throws Exception {
        try (TestRelay relay = new TestRelay(); Someone alex = new Someone("Alex", relay)) {
            TestAccount offline = new TestAccount("Nobody");
            offline.real = false;
            try (Someone guest = new Someone(offline, Files.createTempDirectory("ophone-cubit"), relay)) {
                String id = alex.post("Hello", some(2000), some(2000));
                until("sees it", () -> guest.post(id) != null);
                assertEquals("", guest.post("I'm real", some(2000), some(2000)));
                assertFalse(guest.cubit.able());
                guest.cubit.say(Bit.Kind.LIKE, id, alex.account.id(), true, "");
                Thread.sleep(600);
                assertEquals(0, guest.count(Bit.Kind.LIKE, id));
            }
        }
    }

    /** How long it takes when a lot has happened. */
    @Test
    void many() throws Exception {
        try (TestRelay relay = new TestRelay()) {
            long now = System.currentTimeMillis();
            List<String> posts = new ArrayList<>();
            for (int i = 0; i < 25; i++) {
                TestAccount account = new TestAccount("P" + i);
                byte[] secret = Curve.secret();
                String key = HexFormat.of().formatHex(Curve.open(secret));
                Pass pass = Pass.make(key, account.id(), account.name(), "", now, account.proof());
                relay.bring(Event.of(secret, now / 1000, Bit.KIND, pass.tags(), Bit.closed(pass.json())).json());
                for (int j = 0; j < 4; j++) {
                    Event event = Bit.event(secret, Bit.Kind.POST, i + "-" + j, "", account.id(), now - i * 1000, now / 1000 - i, true, "Number " + i, shot());
                    relay.bring(event.json());
                    posts.add(event.tag("d"));
                }
                for (int j = 0; j < 8; j++) relay.bring(Bit.event(secret, Bit.Kind.LIKE, "", posts.get(j % posts.size()), account.id(), now, now / 1000, true, "", null).json());
            }
            try (Someone milo = new Someone("Milo", relay)) {
                until("connected", milo.cubit::connected);
                long from = System.nanoTime();
                long[] next = {-1};
                milo.cubit.older(now + 5000, more -> next[0] = more);
                until("60 posts", () -> milo.bits.values().stream().filter(bit -> bit.kind() == Bit.Kind.POST).count() >= 60);
                long there = System.nanoTime();
                until("where it goes on", () -> next[0] > 0);
                long from2 = next[0];
                next[0] = -1;
                milo.cubit.older(from2, more -> next[0] = more);
                until("that's all of them", () -> next[0] == 0 && milo.bits.values().stream().filter(bit -> bit.kind() == Bit.Kind.POST).count() == 100);
                milo.cubit.about(posts);
                until("likes", () -> milo.bits.values().stream().filter(bit -> bit.kind() == Bit.Kind.LIKE).count() >= 180);
                System.out.printf("LIVE Cubit: 60 posts of 25 players after %d ms, 180 likes after %d ms%n", (there - from) / 1_000_000, (System.nanoTime() - there) / 1_000_000);
            }
        }
    }
}
