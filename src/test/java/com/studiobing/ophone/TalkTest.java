package com.studiobing.ophone;

import com.google.gson.JsonObject;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.TestAccount;
import com.studiobing.ophone.far.TestRelay;
import com.studiobing.ophone.web.Unheard;
import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whole calls from one phone to another one, with everything in between except the internet. Nobody hears them, and no microphone is ever opened. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class TalkTest {
    /** One of the two, and how it gets to the other one. */
    private static final class Side implements Handoff.Wire, Talking.Carrier {
        final Phone phone;
        final String name;
        final TestAccount account;
        final Queue<Runnable> way = new ConcurrentLinkedQueue<>();
        final AtomicInteger carried = new AtomicInteger();
        Side other;
        /** Everybody else in this test, by their names. */
        final java.util.Map<String, Side> others = new java.util.HashMap<>();
        boolean here = true, carries;
        long last;

        Side(Phone phone, String name) throws Exception {
            this.phone = phone;
            this.name = name;
            account = new TestAccount(name);
            PictureTest.set(phone, Phone.class, "web", Unheard.web(phone.settings.folder(), phone.settings));
            phone.chats.hands(this);
            phone.carrier = this;
            phone.look().calls = true;
        }

        void on(TestRelay relay) throws Exception {
            on(relay, true);
        }

        /** @param known whether the other one is a contact, or both are only in the list of all players */
        void on(TestRelay relay, boolean known) throws Exception {
            here = false;
            Path ways = phone.settings.folder().resolve("messages/ways.json");
            Kept.write(ways, Far.Ways.of(List.of(relay.address()), List.of(relay.place())));
            String said = Files.readString(ways);
            assertTrue(said.contains(relay.address()) && !said.contains("wss:") && !said.contains("https:"), "only the made-up relay");
            phone.chats.connect(account);
            if (known) phone.contacts.add(other.account.id(), other.name);
            phone.look().anywhere = phone.look().invited = phone.look().toldListed = true;
            phone.look().listed = !known;
            phone.chats.meet();
        }

        @Override
        public boolean reaches(String player) {
            return here;
        }

        @Override
        public void send(String player, byte[] what) {
            way.add(() -> others.get(player).phone.chats.handoff.hear(name, what));
        }

        @Override
        public void carry(String player, byte[] what) {
            if (!carries) return;
            assertTrue(what.length <= Relay.Talk.LARGEST);
            carried.incrementAndGet();
            way.add(() -> others.get(player).phone.calls.detoured(name, what));
        }

        void step() {
            for (int i = way.size(); i > 0; i--) way.poll().run();
            long now = System.nanoTime();
            if (now - last < 50_000_000L) return;
            last = now;
            phone.calls.tick();
        }

        double heard() throws Exception {
            JsonObject facts = Unheard.facts(phone.calls.wire());
            return facts.has("heard") ? facts.get("heard").getAsDouble() : 0;
        }
    }

    private Shots shots;
    private Side me, kai;
    private final List<Side> sides = new java.util.ArrayList<>();

    private void start(String name) throws Exception {
        shots = new Shots(name);
        Path folder = shots.folder.resolve("second"), photos = folder.resolve("photos");
        Files.createDirectories(photos);
        // Kai also stands in the world of the test.
        String other = name.equals("talk-far") || name.equals("talk-strange") || name.equals("talk-group") ? "Zola" : "Kai";
        me = new Side(shots.phone, "Alex");
        kai = new Side(new Phone(new Settings(folder.resolve("ophone.json")), me.phone.web, new Photos(photos), Voice.NONE), other);
        me.other = kai;
        kai.other = me;
        sides.addAll(List.of(me, kai));
        know();
    }

    private void know() {
        for (Side one : sides) for (Side other : sides) if (one != other) one.others.put(other.name, other);
    }

    private void until(String what, BooleanSupplier done) throws Exception {
        shots.finger.until(what, 30, () -> {
            sides.forEach(Side::step);
            // The other phone is in somebody's hand too.
            try {
                for (Side side : sides) if (side != me) Studio.show(200, 200, 1, context -> side.phone.cameras.call(true));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            return done.getAsBoolean();
        });
    }

    private void pause(int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        until("time passes", () -> System.nanoTime() > end);
    }

    private void close() throws Exception {
        for (Side side : sides) {
            side.phone.calls.stop();
            side.phone.chats.far.close();
            if (side != me) side.phone.web.close();
        }
        shots.close();
        // They say goodbye first.
        for (int i = 0; i < 100 && browsers() > 0; i++) Thread.sleep(100);
        assertEquals(0, browsers(), "a browser is still there");
    }

    private long browsers() {
        return ProcessHandle.allProcesses().filter(p -> p.info().commandLine().orElse("").contains(shots.folder.toString())).count();
    }

    private void hears() throws Exception {
        double mine = me.heard(), theirs = kai.heard();
        pause(2500);
        assertTrue(me.heard() > mine + 0.0001 && kai.heard() > theirs + 0.0001, "both hear each other");
    }

    /** To somebody on the same server, which has the mod, but out of sight. */
    @Test
    void here() throws Exception {
        start("talk");
        me.phone.look().calls = false;
        me.phone.contacts.add(UUID.nameUUIDFromBytes("Kai".getBytes()), "Kai");
        kai.phone.contacts.add(UUID.nameUUIDFromBytes("Alex".getBytes()), "Alex");
        me.phone.call("Kai");
        pause(900);
        assertFalse(me.phone.calls.busy(), "it says first what a call means");
        shots.take("the first time");
        shots.large("first");
        me.phone.look().dark = !me.phone.look().dark;
        pause(100);
        shots.take("the first time, light");
        me.phone.look().dark = !me.phone.look().dark;
        shots.finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 23);
        assertTrue(me.phone.calls.busy());
        assertTrue(me.phone.look().calls);
        until("it rings", () -> kai.phone.calls.state() == Calls.State.RINGING);
        pause(400);
        shots.take("calling");
        long start = System.nanoTime();
        kai.phone.answer();
        until("they get to each other", () -> me.phone.calls.state() == Calls.State.CONNECTING);
        shots.take("connecting");
        until("they talk", () -> me.phone.calls.state() == Calls.State.TALKING && kai.phone.calls.state() == Calls.State.TALKING);
        System.out.println("TALK connected after " + (System.nanoTime() - start) / 1_000_000 + " ms");
        until("a picture from the other phone", () -> ((Talking) me.phone.calls.wire()).film.view() != null);
        pause(1500);
        shots.take("somebody out of sight");
        shots.large("far");
        hears();
        System.out.println("TALK " + Unheard.facts(me.phone.calls.wire()));
        kai.phone.calls.flip();
        pause(900);
        shots.take("their other camera");
        kai.phone.calls.film();
        pause(300);
        shots.take("their camera's off");
        me.phone.home();
        pause(700);
        shots.take("in the island");
        me.phone.island.show();
        pause(700);
        shots.take("the island, open");
        me.phone.calls.wire();
        me.phone.open(App.CALLS);
        pause(400);
        me.phone.calls.hangUp();
        until("both are done", () -> !kai.phone.calls.busy() && me.phone.calls.state() == Calls.State.NONE);
        assertEquals("call_ended", kai.phone.calls.reason());
        close();
    }

    /** Three of them in a group: whoever is called picks up at the same moment, and everybody hears everybody. */
    @Test
    void several() throws Exception {
        start("talk-group");
        Path folder = shots.folder.resolve("third"), photos = folder.resolve("photos");
        Files.createDirectories(photos);
        Side mia = new Side(new Phone(new Settings(folder.resolve("ophone.json")), me.phone.web, new Photos(photos), Voice.NONE), "Mia");
        sides.add(mia);
        know();
        String id = com.studiobing.ophone.far.Letter.newId(), group = Groups.MARK + id;
        for (Side side : sides) {
            Chats.Talk talk = new Chats.Talk(group);
            talk.group = new Group();
            talk.group.id = id;
            talk.group.known = true;
            talk.group.title = "Castle Crew";
            talk.group.members = sides.stream().filter(one -> one != side).map(one -> new com.studiobing.ophone.far.Letter.Member(null, one.name)).toList();
            side.phone.chats.put(talk);
            for (Side other : sides) if (other != side) side.phone.contacts.add(UUID.nameUUIDFromBytes(other.name.getBytes()), other.name);
        }
        // What things are called comes from the newest phone, and this one is the one in the pictures.
        PictureTest.set(null, Groups.class, "all", me.phone.chats.groups);
        kai.phone.call(group);
        until("both ring", () -> me.phone.calls.state() == Calls.State.RINGING && mia.phone.calls.state() == Calls.State.RINGING);
        assertEquals(group, me.phone.calls.name());
        pause(400);
        shots.take("the group calls");
        long start = System.nanoTime();
        me.phone.answer();
        mia.phone.answer();
        until("everybody talks with everybody", () -> sides.stream().allMatch(one -> one.phone.calls.there().stream().filter(Calls.Other::talks).count() == 2));
        System.out.println("TALK three of them after " + (System.nanoTime() - start) / 1_000_000 + " ms");
        until("pictures from both", () -> me.phone.calls.there().stream().allMatch(one -> ((Talking) one.wire()).film.view() != null));
        until("they can be seen talking", () -> me.phone.calls.there().stream().allMatch(Calls.Other::speaking));
        pause(1200);
        shots.take("all of them");
        shots.large("three");
        for (Side side : sides) for (Calls.Other one : side.phone.calls.there()) {
            JsonObject facts = Unheard.facts(one.wire());
            System.out.println("TALK " + side.name + " and " + one.name + ": " + facts);
            assertTrue(facts.get("heard").getAsDouble() > 0.0001);
        }
        kai.phone.calls.mute();
        until("that can be seen", () -> me.phone.calls.other("Zola").muted());
        kai.phone.calls.hangUp();
        until("the others go on", () -> !kai.phone.calls.busy() && me.phone.calls.there().size() == 1 && mia.phone.calls.there().size() == 1);
        assertEquals(Calls.State.TALKING, me.phone.calls.state());
        pause(300);
        shots.take("two of them are left");
        kai.phone.open(App.MESSAGES);
        assertTrue(kai.phone.calls.running(group));
        kai.phone.call(group);
        until("and back again", () -> sides.stream().allMatch(one -> one.phone.calls.there().stream().filter(Calls.Other::talks).count() == 2));
        for (Side side : List.of(kai, mia)) side.phone.calls.hangUp();
        until("the last one is done too", () -> !me.phone.calls.busy());
        close();
    }

    /** To a stranger, who never learns where this computer is. */
    @Test
    void overTheServer() throws Exception {
        start("talk-server");
        me.carries = kai.carries = true;
        kai.phone.call("Alex");
        until("it rings", () -> me.phone.calls.state() == Calls.State.RINGING);
        pause(400);
        shots.take("somebody calls");
        me.phone.answer();
        until("they talk", () -> me.phone.calls.state() == Calls.State.TALKING && kai.phone.calls.state() == Calls.State.TALKING);
        hears();
        until("a picture from the other phone", () -> ((Talking) me.phone.calls.wire()).film.view() != null);
        pause(1500);
        JsonObject facts = Unheard.facts(me.phone.calls.wire());
        System.out.println("TALK over the server: " + facts + ", " + me.carried + " and " + kai.carried + " pieces");
        assertTrue(me.carried.get() > 100 && kai.carried.get() > 100);
        assertTrue(facts.get("pictures").getAsInt() > 10);
        kai.phone.calls.hangUp();
        until("both are done", () -> !me.phone.calls.busy());
        close();
    }

    /** Two who only know each other from the list of all players. */
    @Test
    void unknown() throws Exception {
        try (TestRelay relay = new TestRelay()) {
            start("talk-strange");
            me.on(relay, false);
            kai.on(relay, false);
            until("both are connected", () -> me.phone.chats.far.connected() && kai.phone.chats.far.connected());
            until("they see each other", () -> me.phone.roster.all().size() == 1 && kai.phone.roster.all().size() == 1);
            assertEquals("Zola", me.phone.roster.all().getFirst().name);

            // Without unknown callers it stays quiet, and Zola can't tell.
            me.phone.look().unknownCalls = false;
            kai.phone.look().callsUnknown = true;
            kai.phone.chats.talk(kai.phone.roster.all().getFirst());
            kai.phone.call(kai.phone.roster.all().getFirst().name, false);
            until("it's in the list of calls", () -> me.phone.calls.past().size() == 1);
            pause(1500);
            assertEquals(Calls.State.NONE, me.phone.calls.state());
            assertEquals(Calls.State.CALLING, kai.phone.calls.state());
            assertTrue(me.phone.notices.all().isEmpty());
            kai.phone.calls.hangUp();
            until("that's over", () -> !kai.phone.calls.busy());
            pause(2500);
            assertEquals(1, me.phone.calls.past().size());

            // With them, like at first.
            me.phone.look().unknownCalls = true;
            kai.phone.call(kai.phone.roster.all().getFirst().name, false);
            until("it rings", () -> me.phone.calls.state() == Calls.State.RINGING);
            pause(400);
            shots.take("somebody unknown calls");
            me.phone.answer();
            pause(900);
            assertEquals(Calls.State.RINGING, me.phone.calls.state(), "it says first what that means");
            shots.take("before talking to them");
            shots.finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 23);
            assertTrue(me.phone.look().callsUnknown);
            until("they talk", () -> me.phone.calls.state() == Calls.State.TALKING && kai.phone.calls.state() == Calls.State.TALKING);
            hears();
            me.phone.calls.hangUp();
            until("both are done", () -> !kai.phone.calls.busy() && !me.phone.calls.busy());
            assertTrue(me.phone.contacts.all().isEmpty() && kai.phone.contacts.all().isEmpty(), "nobody's added by themselves");
            me.phone.look().unknownCalls = false;
            assertFalse(me.phone.chats.unknown("Zola"), "they've talked, so Zola still gets through");
            close();
        }
    }

    /** From another server, over the relays that bring messages. The one in here is made up. */
    @Test
    void fromAnywhere() throws Exception {
        try (TestRelay relay = new TestRelay()) {
            start("talk-far");
            me.on(relay);
            kai.on(relay);
            until("both are connected", () -> me.phone.chats.far.connected() && kai.phone.chats.far.connected());
            pause(1500);
            assertEquals(Calls.Way.FAR, me.phone.chats.line("Zola"));
            long start = System.nanoTime();
            me.phone.call("Zola");
            until("it rings", () -> kai.phone.calls.state() == Calls.State.RINGING);
            System.out.println("TALK rings after " + (System.nanoTime() - start) / 1_000_000 + " ms");
            pause(500);
            start = System.nanoTime();
            kai.phone.answer();
            until("they talk", () -> me.phone.calls.state() == Calls.State.TALKING && kai.phone.calls.state() == Calls.State.TALKING);
            System.out.println("TALK connected after " + (System.nanoTime() - start) / 1_000_000 + " ms, " + relay.events.size() + " letters");
            hears();
            kai.phone.calls.hangUp();
            until("both are done", () -> !me.phone.calls.busy());
            // Somebody without a phone, as far as anybody knows.
            me.phone.contacts.add(new TestAccount("Zeno").id(), "Zeno");
            pause(1500);
            me.phone.call("Zeno");
            until("there's nobody", () -> me.phone.calls.state() == Calls.State.OVER);
            assertEquals("not_here", me.phone.calls.reason());
            assertTrue(kai.phone.chats.all().stream().allMatch(talk -> talk.lines.isEmpty()), "a call is no message");
            close();
        }
    }
}
