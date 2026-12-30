package com.studiobing.ophone;

import com.studiobing.ophone.web.Telephone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Two phones and more, with browsers that are made up and as late as real ones. */
class CallsTest {
    static final class World {
        final Map<String, Side> sides = new HashMap<>();
        private final Deque<Runnable> late = new ArrayDeque<>();

        private void later(Runnable what) {
            // Twice through the queue, there and back.
            late.add(() -> late.add(what));
        }

        private void tick() {
            for (int i = late.size(); i > 0; i--) late.poll().run();
            sides.values().forEach(side -> {
                if (side.outside) side.calls.outside();
                else side.calls.tick();
            });
        }

        void ticks(int count) {
            for (int i = 0; i < count; i++) tick();
        }
    }

    static final class Side implements Voice, Calls.Line {
        private final World world;
        final String name;
        final Calls calls;
        private final List<String> missed = new ArrayList<>(), texts = new ArrayList<>();
        private final List<byte[]> sent = new ArrayList<>();
        private Calls.Way way = Calls.Way.WHISPER;
        /** Whether what it sends gets lost, and whether nobody can get through directly. */
        private boolean gone, walls, near = true, outside, mute, strangers, hushes;
        /** Everybody in the group, whichever group it is, or nobody. */
        List<String> group = List.of();
        private String trouble;
        private int rings;
        private final List<Made> wires = new ArrayList<>();
        /** The newest one. */
        private Made wire;

        Side(World world, String name) {
            this.world = world;
            this.name = name;
            calls = new Calls(this, this);
            world.sides.put(name, this);
        }

        /** With the calls of a whole phone. */
        Side(World world, String name, Calls calls) throws Exception {
            this.world = world;
            this.name = name;
            this.calls = calls;
            TestWorld.putAny(Calls.class, calls, "line", this);
            world.sides.put(name, this);
        }

        @Override
        public boolean muted() {
            return near;
        }

        @Override
        public void muted(boolean muted) {
            near = muted;
        }

        @Override
        public String trouble() {
            return trouble;
        }

        @Override
        public List<String> members(String name) {
            return Groups.is(name) ? group.stream().filter(one -> !one.equals(this.name)).toList() : null;
        }

        @Override
        public Calls.Way way(String player) {
            return world.sides.containsKey(player) ? way : null;
        }

        @Override
        public void send(Calls.Way by, String player, byte[] signal) {
            sent.add(signal);
            Side to = world.sides.get(player);
            if (by != Calls.Way.WHISPER) {
                if (!gone) world.later(() -> to.calls.hear(by, name, signal, 0));
                return;
            }
            for (String text : Calls.texts(signal)) {
                texts.add(text);
                assertTrue(("msg " + "a".repeat(16) + " " + text).length() <= 256, text.length() + " letters");
                world.later(() -> {
                    assertTrue(calls.signal(true, player, text));
                    if (!gone) assertTrue(to.calls.signal(false, name, text));
                });
            }
        }

        @Override
        public boolean hides(String player) {
            return strangers;
        }

        @Override
        public boolean hushes(String player) {
            return hushes;
        }

        @Override
        public Calls.Wire open(Calls.Ear ear) {
            assertTrue(wires.stream().allMatch(one -> one.closed), "one browser is enough");
            return made(ear);
        }

        private Made made(Calls.Ear ear) {
            wires.add(wire = new Made(this, ear));
            return wire;
        }

        /** The players it's talking with, in the order they got there. */
        private String there() {
            return String.join(" ", calls.there().stream().filter(Calls.Other::talks).map(one -> one.name).toList());
        }

        /** Whether everything that isn't needed anymore has been closed. */
        private boolean shut() {
            return wires.stream().allMatch(one -> one.closed);
        }

        @Override
        public void missed(String player) {
            missed.add(player);
        }

        @Override
        public void ring(boolean incoming) {
            rings++;
        }

        @Override
        public void over() {
        }
    }

    /** What a browser does, without one. Two of them are connected once each has got exactly what the other one has made. */
    static final class Made implements Calls.Wire {
        private final Side side;
        final Calls.Ear ear;
        private final byte[] pack = new byte[118];
        private static int count;
        private byte[] theirs;
        private boolean listens, muted, watched, wanted, closed, detoured, hidden;

        private Made(Side side, Calls.Ear ear) {
            this.side = side;
            this.ear = ear;
            Arrays.fill(pack, (byte) side.name.charAt(0));
            pack[0] = (byte) ++count;
        }

        private Made other() {
            for (Side one : side.world.sides.values()) for (Made wire : one.wires) if (wire != this && theirs != null && Arrays.equals(wire.pack, theirs)) return wire;
            return null;
        }

        private void meet() {
            side.world.later(() -> {
                Made other = other();
                if (closed || other == null || other.closed || other.other() != this || (side.walls || other.side.walls || hidden || other.hidden) && !(detoured && other.detoured)) return;
                ear.state(Telephone.State.CONNECTED);
                other.ear.state(Telephone.State.CONNECTED);
            });
        }

        @Override
        public Calls.Wire beside(Calls.Ear ear) {
            assertFalse(closed);
            return side.made(ear);
        }

        @Override
        public void hide() {
            hidden = true;
        }

        @Override
        public void offer() {
            side.world.later(() -> ear.ready(pack));
        }

        @Override
        public void answer(byte[] theirs) {
            this.theirs = theirs;
            side.world.later(() -> ear.ready(pack));
        }

        @Override
        public void accept(byte[] theirs) {
            this.theirs = theirs;
            meet();
        }

        @Override
        public void listen() {
            listens = true;
            side.world.later(() -> ear.microphone(!side.mute));
        }

        @Override
        public void mute(boolean muted) {
            this.muted = muted;
        }

        @Override
        public void tell(String text) {
            Made other = other();
            if (other != null) side.world.later(() -> other.ear.said(text));
        }

        @Override
        public void watch(boolean on) {
            watched = on;
        }

        @Override
        public void wants(boolean on) {
            wanted = on;
        }

        @Override
        public void detour(String player) {
            detoured = true;
            meet();
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private final World world = new World();
    private final Side kai = new Side(world, "Kai"), noor = new Side(world, "Noor"), efe = new Side(world, "Efe");

    private void ringing() {
        kai.calls.call("Noor");
        world.ticks(20);
        assertEquals(Calls.State.CALLING, kai.calls.state());
        assertEquals(Calls.State.RINGING, noor.calls.state());
        assertEquals("Kai", noor.calls.name());
        assertTrue(noor.rings > 0 && kai.rings > 0);
        assertFalse(kai.wire.listens || noor.wire.listens, "no microphone before somebody picks up");
        assertFalse(noor.calls.listens() || kai.calls.listens());
    }

    private void talking() {
        ringing();
        noor.calls.accept();
        assertEquals(Calls.State.CONNECTING, noor.calls.state());
        world.ticks(20);
        for (Side side : List.of(kai, noor)) {
            assertEquals(Calls.State.TALKING, side.calls.state());
            assertTrue(side.wire.listens && side.calls.listens());
        }
    }

    private void over() {
        world.ticks(50);
        for (Side side : List.of(kai, noor)) {
            assertEquals(Calls.State.NONE, side.calls.state());
            assertTrue(side.wire.closed, "its microphone is closed");
        }
    }

    @Test
    void talksAndHangsUp() {
        for (Calls.Way way : Calls.Way.values()) {
            kai.way = way;
            talking();
            world.ticks(65);
            assertTrue(kai.calls.seconds() >= 3 && kai.calls.seconds() <= 4);
            noor.calls.hangUp();
            world.ticks(10);
            assertEquals("call_ended", kai.calls.reason());
            over();
            for (Side side : List.of(kai, noor)) {
                assertTrue(side.calls.past().getFirst().seconds() >= 3 && !side.calls.past().getFirst().missed());
                assertTrue(side.missed.isEmpty());
            }
            assertTrue(kai.calls.past().getFirst().mine() && !noor.calls.past().getFirst().mine());
        }
    }

    /** What's said on the way, where others could read it. */
    @Test
    void nothingToRead() {
        talking();
        kai.calls.hangUp();
        over();
        System.out.println("CALLS " + kai.texts.size() + " whispers from who called and " + noor.texts.size() + " from who was called: " + kai.texts);
        assertTrue(kai.texts.size() + noor.texts.size() <= 5, "a server could take more than that for spam");
        assertTrue(kai.texts.getFirst().startsWith("[oPhone] Calling ("), "whoever has no phone can still understand it");
        for (Side side : List.of(kai, noor)) for (byte[] signal : side.sent) assertFalse(new String(signal, StandardCharsets.ISO_8859_1).contains("KKKK") || new String(signal, StandardCharsets.ISO_8859_1).contains("NNNN"), "how to reach somebody is closed");
    }

    /** Somebody in between changes what's said. */
    @Test
    void changedOnTheWay() {
        kai.way = Calls.Way.HERE;
        ringing();
        noor.gone = true;
        noor.calls.accept();
        world.ticks(5);
        byte[] yes = noor.sent.getLast().clone();
        yes[60] ^= 1;
        kai.calls.hear(Calls.Way.HERE, "Noor", yes, 0);
        assertEquals(Calls.State.CALLING, kai.calls.state());
        kai.calls.hear(Calls.Way.HERE, "Efe", noor.sent.getLast(), 0);
        assertEquals(Calls.State.CALLING, kai.calls.state(), "only from whoever was called");
        kai.calls.hear(Calls.Way.HERE, "Noor", noor.sent.getLast(), 0);
        assertEquals(Calls.State.CONNECTING, kai.calls.state());
    }

    @Test
    void saysNo() {
        ringing();
        noor.calls.hangUp();
        world.ticks(10);
        assertEquals("declined", kai.calls.reason());
        over();
        assertEquals(0, noor.calls.missed(), "whoever said no didn't miss it");
    }

    @Test
    void nobodyAnswers() {
        kai.calls.call("Noor");
        world.ticks(700);
        assertEquals(Calls.State.NONE, kai.calls.state());
        assertFalse(kai.calls.past().getFirst().missed());
        assertEquals(Calls.State.NONE, noor.calls.state());
        assertEquals(List.of("Kai"), noor.missed);
        assertEquals(1, noor.calls.missed());
        assertFalse(noor.wire.listens);
    }

    @Test
    void busyOnes() {
        talking();
        efe.calls.call("Noor");
        world.ticks(20);
        assertEquals("declined", efe.calls.reason());
        assertEquals(Calls.State.TALKING, noor.calls.state());
        assertEquals("Kai", noor.calls.name());
        assertEquals(List.of("Efe"), noor.missed);
    }

    /** Then nobody has to pick up. */
    @Test
    void bothAtOnce() {
        for (int i = 0; i < 4; i++) {
            kai.calls.call("Noor");
            noor.calls.call("Kai");
            world.ticks(25);
            assertEquals(Calls.State.TALKING, kai.calls.state());
            assertEquals(Calls.State.TALKING, noor.calls.state());
            kai.calls.hangUp();
            over();
        }
        assertTrue(kai.missed.isEmpty() && noor.missed.isEmpty());
    }

    @Test
    void theOtherOneIsGone() {
        talking();
        kai.wire.ear.state(Telephone.State.SHAKY);
        assertTrue(kai.calls.shaky());
        assertEquals(Calls.State.TALKING, kai.calls.state());
        kai.wire.ear.state(Telephone.State.CONNECTED);
        assertFalse(kai.calls.shaky());
        kai.wire.ear.state(Telephone.State.LOST);
        assertEquals("call_failed", kai.calls.reason());
        world.ticks(10);
        assertEquals("call_ended", noor.calls.reason(), "and the other one hears about it, if that's possible");
    }

    @Test
    void whereNoWayLeads() {
        kai.walls = true;
        ringing();
        noor.calls.accept();
        world.ticks(50);
        assertEquals(Calls.State.CONNECTING, kai.calls.state());
        world.ticks(30);
        assertEquals(Calls.State.TALKING, kai.calls.state(), "over the server");
        assertEquals(Calls.State.TALKING, noor.calls.state());
        kai.calls.hangUp();
        over();
        // The phone that's called tells the caller how to reach it, and never hears back.
        ringing();
        noor.gone = true;
        noor.calls.accept();
        world.ticks(100);
        noor.gone = false;
        world.ticks(430);
        assertEquals("no_connection", noor.calls.past().isEmpty() ? "" : noor.calls.reason());
        world.ticks(100);
        assertEquals(Calls.State.NONE, kai.calls.state());
    }

    /** Whoever isn't a contact doesn't get an address, if the server can bring the call. */
    @Test
    void strangers() {
        noor.strangers = true;
        ringing();
        assertFalse(noor.wire.hidden, "there's no server to do that");
        noor.calls.accept();
        world.ticks(20);
        kai.calls.hangUp();
        over();
        kai.way = Calls.Way.HERE;
        kai.strangers = true;
        ringing();
        assertTrue(noor.wire.hidden && kai.wire.hidden);
        noor.calls.accept();
        world.ticks(15);
        assertEquals(Calls.State.TALKING, kai.calls.state(), "and nobody has to wait for that");
        assertTrue(kai.wire.detoured && noor.wire.detoured);
    }

    /** Somebody unknown, on a phone that doesn't want to hear of them. */
    @Test
    void hushed() {
        noor.hushes = true;
        kai.calls.call("Noor");
        world.ticks(100);
        assertEquals(Calls.State.CALLING, kai.calls.state(), "it just goes on ringing for Kai");
        assertEquals(Calls.State.NONE, noor.calls.state());
        assertEquals(0, noor.rings);
        assertTrue(noor.missed.isEmpty() && noor.sent.isEmpty() && noor.calls.missed() == 0, "nothing tells anybody");
        assertEquals(1, noor.calls.past().size());
        assertTrue(noor.calls.past().getFirst().missed(), "but it's in the list of calls");
        kai.calls.hangUp();
        world.ticks(100);
        assertEquals(1, noor.calls.past().size());
        assertFalse(noor.calls.called("Kai"));
        noor.hushes = false;
        kai.calls.call("Noor");
        world.ticks(20);
        assertEquals(Calls.State.RINGING, noor.calls.state());
        noor.calls.accept();
        world.ticks(20);
        kai.calls.hangUp();
        world.ticks(60);
        assertTrue(noor.calls.called("Kai"), "they've talked");
    }

    @Test
    void withoutABrowser() {
        kai.trouble = "needs_download";
        kai.calls.call("Noor");
        assertEquals("needs_download", kai.calls.reason());
        assertTrue(kai.sent.isEmpty());
        world.ticks(60);
        noor.calls.call("Kai");
        world.ticks(20);
        assertEquals(Calls.State.RINGING, kai.calls.state());
        kai.calls.accept();
        world.ticks(10);
        assertEquals("needs_download", kai.calls.reason());
        assertEquals("declined", noor.calls.reason());
        world.ticks(60);
        noor.calls.call("Kai");
        world.ticks(20);
        kai.trouble = null;
        kai.calls.accept();
        world.ticks(20);
        assertEquals(Calls.State.TALKING, kai.calls.state(), "it was there by then");
    }

    @Test
    void nowhere() {
        noor.calls.call("Nobody");
        assertEquals("not_here", noor.calls.reason());
        kai.trouble = "no_connection";
        kai.calls.call("Noor");
        assertEquals("no_connection", kai.calls.reason());
        world.ticks(60);
        noor.calls.call("Kai");
        world.ticks(20);
        assertEquals(Calls.State.NONE, kai.calls.state(), "it's in airplane mode");
        noor.calls.lost(noor.sent.getLast());
        world.tick();
        assertEquals("not_here", noor.calls.reason());
    }

    /** Each of them decides what the other one sees. */
    @Test
    void cameras() {
        kai.calls.call("Noor");
        kai.calls.film();
        world.ticks(20);
        assertEquals(Calls.Shows.FRONT, noor.calls.seen());
        noor.calls.accept();
        world.ticks(20);
        assertEquals(Calls.Shows.NOTHING, noor.calls.seen(), "turned off while it rang");
        assertEquals(Calls.Shows.FRONT, kai.calls.seen());
        kai.calls.film();
        noor.calls.flip();
        world.ticks(10);
        assertEquals(Calls.Shows.FRONT, noor.calls.seen());
        assertEquals(Calls.Shows.BACK, kai.calls.seen());
        noor.calls.flip();
        world.ticks(10);
        assertEquals(Calls.Shows.FRONT, kai.calls.seen());
        kai.wire.ear.said("{\"camera\":\"EVERYTHING\"}");
        kai.wire.ear.said("nonsense");
        assertEquals(Calls.Shows.FRONT, kai.calls.seen());
        noor.calls.film();
        noor.calls.hangUp();
        world.ticks(60);
        talking();
        assertEquals(Calls.Shows.FRONT, kai.calls.seen(), "on again in the next call");
    }

    /** Pictures are only sent while somebody who's far away looks at them. */
    @Test
    void picturesForWhoeverLooks() {
        talking();
        assertFalse(noor.calls.films());
        kai.calls.other("Noor").look();
        world.ticks(6);
        assertTrue(noor.calls.films() && kai.wire.watched && noor.wire.wanted && !kai.wire.wanted);
        assertFalse(kai.calls.films(), "only the one who's looked at");
        noor.calls.film();
        assertFalse(noor.calls.films());
        noor.calls.film();
        assertTrue(noor.calls.films());
    }

    @Test
    void onlyItsOwnSignals() {
        for (String text : new String[]{"[oPhone] hi", "Calling (abcdefgh)", "[oPhone] Calling", "[oPhone] Calling ()", "[oPhone] Calling (a b)", "hello"}) assertFalse(kai.calls.signal(false, "Noor", text), text);
        assertEquals(Calls.State.NONE, kai.calls.state());
        for (String text : new String[]{"[oPhone] Call ended", "[oPhone] Call declined", "[oPhone] Camera off", "[oPhone] Call (AQIDBAUGBwgJ)", "[oPhone] Call 1/2 (AQIDBAUGBwgJ)", "[oPhone] Call 3/2 (AQIDBAUGBwgJ)", "[oPhone] Call (-_-_-_-_-)"})
            assertTrue(kai.calls.signal(false, "Noor", text), "hidden even when it's for nothing: " + text);
        assertEquals(Calls.State.NONE, kai.calls.state());
        assertTrue(kai.missed.isEmpty());
        assertTrue(kai.calls.signal(false, "Noor", "[oPhone] Calling (abcd2345)"));
        assertEquals(List.of("Noor"), kai.missed, "a phone that's too old to talk to");
        assertEquals(Calls.State.NONE, kai.calls.state());
    }

    /** Letters are kept for phones that are off, and come in any order. */
    @Test
    void afterwards() {
        kai.way = Calls.Way.FAR;
        noor.gone = kai.gone = true;
        kai.calls.call("Noor");
        kai.calls.hangUp();
        byte[] ring = kai.sent.getFirst(), end = kai.sent.getLast();
        assertTrue(Calls.rings(ring) && Calls.kept(ring) && Calls.kept(end) && !Calls.rings(end));
        noor.calls.hear(Calls.Way.FAR, "Kai", end, 60_000);
        noor.calls.hear(Calls.Way.FAR, "Kai", ring, 61_000);
        assertEquals(Calls.State.NONE, noor.calls.state());
        assertEquals(List.of("Kai"), noor.missed);
        noor.calls.hear(Calls.Way.FAR, "Efe", ring, 60 * 60_000);
        assertEquals(Calls.State.NONE, noor.calls.state());
        assertEquals(List.of("Kai", "Efe"), noor.missed);
    }

    @Test
    void quietForEverybodyNear() {
        noor.near = false;
        talking();
        assertTrue(noor.near, "the voice chat is muted, so nobody hears it twice");
        noor.calls.mute();
        assertTrue(noor.calls.muted() && noor.wire.muted);
        noor.calls.mute();
        assertFalse(noor.wire.muted);
        kai.calls.hangUp();
        over();
        assertFalse(noor.near, "like it was before");
        assertTrue(kai.near, "and that one stays muted");
    }

    @Test
    void withoutAMicrophone() {
        kai.mute = true;
        ringing();
        noor.calls.accept();
        world.ticks(20);
        assertEquals(Calls.State.TALKING, kai.calls.state(), "they can still listen");
        assertTrue(kai.calls.silent() && !kai.calls.listens());
        assertFalse(noor.calls.silent());
    }

    /** To another server and on with the call, but nobody hears anything from a menu. */
    @Test
    void toAnotherServer(@TempDir Path folder) {
        talking();
        kai.outside = true;
        kai.calls.enter(null);
        world.ticks(100);
        assertEquals(Calls.State.TALKING, kai.calls.state());
        assertTrue(kai.wire.muted, "nothing shows there that it's on");
        assertFalse(kai.calls.muted());
        kai.outside = false;
        kai.calls.enter(folder.resolve("other"));
        world.ticks(5);
        assertEquals(Calls.State.TALKING, kai.calls.state());
        assertFalse(kai.wire.muted);
        kai.outside = true;
        kai.calls.enter(null);
        world.ticks(850);
        assertFalse(kai.calls.busy(), "nobody comes back");
        assertEquals(Calls.State.NONE, noor.calls.state());
        kai.outside = false;
        world.ticks(60);
        ringing();
        noor.calls.enter(null);
        world.ticks(10);
        assertEquals("declined", kai.calls.reason(), "it only rings where it can be picked up");
    }

    @Test
    void remembers(@TempDir Path folder) {
        kai.calls.enter(folder);
        talking();
        kai.calls.hangUp();
        Calls again = new Calls(Voice.NONE, kai);
        again.enter(folder);
        assertEquals(kai.calls.past(), again.past());
        assertNotNull(again.past().getFirst());
        again.enter(null);
        assertTrue(again.past().isEmpty());
        assertNull(again.wire());
    }

    // ---------------------------------------------------------------- with a whole group

    private static final String GROUP = "+0123456789abcdef0123456789abcdef";
    private final Side mia = new Side(world, "Mia");
    private final List<Side> all = List.of(kai, noor, efe, mia);

    /** All four of them are in one. */
    private void group() {
        for (Side side : all) side.group = List.of("Kai", "Noor", "Efe", "Mia");
    }

    /** Whether these talk with each other, everybody with everybody, and nobody else does. */
    private void together(Side... these) {
        List<String> names = java.util.stream.Stream.of(these).map(one -> one.name).sorted().toList();
        for (Side side : all) {
            List<String> with = side.there().isEmpty() ? List.of() : java.util.stream.Stream.of(side.there().split(" ")).sorted().toList();
            assertEquals(names.contains(side.name) ? names.stream().filter(one -> !one.equals(side.name)).toList() : List.of(), with, side.name);
            for (Calls.Other one : side.calls.there()) {
                Made wire = (Made) one.wire(), other = wire.other();
                assertTrue(other != null && other.side.name.equals(one.name) && other.other() == wire && !other.closed, "both ends of the same line");
                assertTrue(wire.listens);
            }
        }
    }

    private void nobody() {
        world.ticks(60);
        for (Side side : all) {
            assertEquals(Calls.State.NONE, side.calls.state(), side.name);
            assertTrue(side.shut(), side.name + " has closed everything");
        }
    }

    @Test
    void everybodyPicksUp() {
        group();
        for (Calls.Way way : Calls.Way.values()) {
            for (Side side : all) side.way = way;
            kai.calls.call(GROUP);
            world.ticks(20);
            for (Side side : List.of(noor, efe, mia)) {
                assertEquals(Calls.State.RINGING, side.calls.state());
                assertEquals(GROUP, side.calls.name());
                assertFalse(side.wire.listens);
            }
            noor.calls.accept();
            world.ticks(20);
            together(kai, noor);
            assertEquals(Calls.State.RINGING, efe.calls.state());
            efe.calls.accept();
            world.ticks(20);
            together(kai, noor, efe);
            mia.calls.accept();
            world.ticks(20);
            together(kai, noor, efe, mia);
            assertFalse(mia.calls.running(GROUP), "that's for whoever isn't in it");
            // Whoever has started it can leave, and the others go on.
            kai.calls.hangUp();
            world.ticks(20);
            together(noor, efe, mia);
            assertTrue(kai.calls.running(GROUP) && kai.shut());
            noor.calls.hangUp();
            world.ticks(20);
            together(efe, mia);
            efe.calls.hangUp();
            nobody();
            for (Side side : all) {
                assertFalse(side.calls.running(GROUP), side.name + " " + way);
                assertTrue(side.missed.isEmpty());
                assertEquals(GROUP, side.calls.past().getFirst().name());
                assertTrue(side.calls.past().getFirst().seconds() >= 0);
            }
        }
        for (Side side : all) assertEquals(3, side.calls.past().size(), "one line for every call");
    }

    /** They ring each other then, and only one of the two rings counts. */
    @Test
    void severalPickUpAtOnce() {
        group();
        for (int i = 0; i < 6; i++) {
            mia.calls.call(GROUP);
            world.ticks(20);
            kai.calls.accept();
            if (i % 3 == 1) world.tick();
            noor.calls.accept();
            if (i % 3 == 2) world.ticks(2);
            efe.calls.accept();
            world.ticks(30);
            together(kai, noor, efe, mia);
            for (Side side : all) side.calls.hangUp();
            nobody();
        }
    }

    @Test
    void severalCallAtOnce() {
        group();
        for (int i = 0; i < 6; i++) {
            kai.calls.call(GROUP);
            if (i % 2 == 1) world.tick();
            noor.calls.call(GROUP);
            world.ticks(20);
            together(kai, noor);
            assertEquals(Calls.State.RINGING, efe.calls.state());
            efe.calls.accept();
            mia.calls.hangUp();
            world.ticks(30);
            together(kai, noor, efe);
            assertFalse(mia.calls.busy(), "nobody rings again for the same call");
            for (Side side : all) side.calls.hangUp();
            nobody();
            for (Side side : all) assertTrue(side.missed.isEmpty(), side.name);
        }
    }

    @Test
    void nobodyInTheGroupAnswers() {
        group();
        kai.calls.call(GROUP);
        world.ticks(620);
        assertEquals("no_answer", kai.calls.reason());
        world.ticks(60);
        nobody();
        for (Side side : List.of(noor, efe, mia)) assertEquals(List.of(GROUP), side.missed);
        assertFalse(noor.calls.running(GROUP));
        // Everybody says no.
        kai.calls.call(GROUP);
        world.ticks(20);
        for (Side side : List.of(noor, efe)) side.calls.hangUp();
        world.ticks(5);
        assertEquals(Calls.State.CALLING, kai.calls.state());
        mia.calls.hangUp();
        world.ticks(5);
        assertEquals("declined", kai.calls.reason());
        nobody();
        assertEquals(1, mia.calls.missed());
    }

    /** One of them is late, however often they're rung. */
    @Test
    void joinsLater() {
        group();
        for (Side side : all) side.way = Calls.Way.HERE;
        kai.calls.call(GROUP);
        world.ticks(20);
        noor.calls.accept();
        mia.calls.hangUp();
        world.ticks(20);
        efe.calls.accept();
        world.ticks(20);
        together(kai, noor, efe);
        assertFalse(mia.calls.busy());
        assertTrue(mia.calls.running(GROUP));
        mia.calls.call(GROUP);
        assertTrue(mia.calls.joins());
        world.ticks(20);
        together(kai, noor, efe, mia);
        assertEquals(0, mia.missed.size());
        // It knows who's still there, also after that.
        mia.calls.hangUp();
        world.ticks(10);
        kai.calls.hangUp();
        noor.calls.hangUp();
        nobody();
        assertFalse(mia.calls.running(GROUP), "the last one has gone");
        // Nobody has told this one that it's over, so it only finds out when it wants to join.
        kai.calls.call(GROUP);
        world.ticks(20);
        mia.calls.hangUp();
        noor.calls.accept();
        world.ticks(20);
        kai.gone = noor.gone = true;
        kai.calls.hangUp();
        noor.calls.hangUp();
        world.ticks(900);
        kai.gone = noor.gone = false;
        assertTrue(mia.calls.running(GROUP));
        mia.calls.call(GROUP);
        world.ticks(30);
        assertFalse(mia.calls.joins());
        for (Side side : List.of(kai, noor, efe)) assertEquals(Calls.State.RINGING, side.calls.state(), side.name + " is called again");
        kai.calls.accept();
        world.ticks(30);
        together(mia, kai);
    }

    @Test
    void oneOfThemIsGone() {
        group();
        kai.calls.call(GROUP);
        world.ticks(20);
        for (Side side : List.of(noor, efe, mia)) side.calls.accept();
        world.ticks(30);
        together(kai, noor, efe, mia);
        // Its game has crashed.
        for (Side side : List.of(noor, efe, mia)) ((Made) side.calls.other("Kai").wire()).ear.state(Telephone.State.SHAKY);
        assertTrue(noor.calls.other("Kai").shaky() && !noor.calls.other("Efe").shaky());
        for (Side side : List.of(noor, efe, mia)) ((Made) side.calls.other("Kai").wire()).ear.state(Telephone.State.LOST);
        world.ticks(20);
        together(noor, efe, mia);
        // And back again.
        kai.calls.call(GROUP);
        world.ticks(200);
        if (kai.calls.state() == Calls.State.CALLING) world.ticks(200);
        together(kai, noor, efe, mia);
    }

    /** Two of them can't get to each other, and the rest is fine. */
    @Test
    void wallsBetweenSomeOfThem() {
        group();
        noor.walls = efe.walls = true;
        kai.calls.call(GROUP);
        world.ticks(20);
        for (Side side : List.of(noor, efe, mia)) side.calls.accept();
        world.ticks(90);
        together(kai, noor, efe, mia);
    }

    @Test
    void onlyWhoeverIsInTheGroup() {
        group();
        mia.group = List.of("Kai", "Noor");
        mia.calls.call(GROUP);
        world.ticks(20);
        mia.group = List.of();
        for (Side side : List.of(kai, noor)) side.calls.hangUp();
        world.ticks(80);
        kai.calls.call(GROUP);
        world.ticks(20);
        assertEquals(Calls.State.NONE, mia.calls.state(), "it isn't in that group");
        assertTrue(mia.missed.isEmpty());
        kai.calls.hangUp();
        nobody();
        // Somebody who has been removed rings the others.
        for (Side side : List.of(kai, noor, efe)) side.group = List.of("Kai", "Noor", "Efe");
        mia.group = List.of("Kai", "Noor", "Efe");
        mia.calls.call(GROUP);
        world.ticks(20);
        for (Side side : List.of(kai, noor, efe)) assertFalse(side.calls.busy());
    }

    @Test
    void busyWithSomethingElse() {
        group();
        talking();
        efe.calls.call(GROUP);
        world.ticks(20);
        assertEquals("Noor", kai.calls.name());
        assertEquals(List.of(GROUP), kai.missed);
        mia.calls.accept();
        world.ticks(20);
        assertEquals(List.of(GROUP), kai.missed, "only once");
        assertEquals("Mia", efe.there());
        // They can still come over.
        assertTrue(kai.calls.running(GROUP));
        kai.calls.hangUp();
        world.ticks(60);
        kai.calls.call(GROUP);
        world.ticks(30);
        assertEquals("Efe Mia", kai.there());
        // Nobody else can call them now.
        noor.calls.call("Efe");
        world.ticks(20);
        assertEquals("declined", noor.calls.reason());
        assertEquals("Mia Kai", efe.there());
    }

    @Test
    void whatEverybodyShows() {
        group();
        kai.calls.call(GROUP);
        world.ticks(20);
        for (Side side : List.of(noor, efe)) side.calls.accept();
        world.ticks(30);
        kai.calls.film();
        noor.calls.mute();
        noor.calls.other("Efe").look();
        world.ticks(10);
        for (Side side : List.of(noor, efe)) assertEquals(Calls.Shows.NOTHING, side.calls.other("Kai").seen());
        assertEquals(Calls.Shows.FRONT, efe.calls.other("Noor").seen());
        assertTrue(kai.calls.other("Noor").muted() && !kai.calls.other("Efe").muted());
        assertTrue(efe.calls.films() && !kai.calls.films() && !noor.calls.films());
        assertTrue(((Made) efe.calls.other("Noor").wire()).wanted && !((Made) efe.calls.other("Kai").wire()).wanted, "only for whoever looks");
        // Whoever comes later hears about all of that too.
        mia.calls.accept();
        world.ticks(30);
        together(kai, noor, efe, mia);
        assertEquals(Calls.Shows.NOTHING, mia.calls.other("Kai").seen());
        assertTrue(mia.calls.other("Noor").muted());
        // Without somebody who has just been blocked.
        mia.calls.without("Kai");
        world.ticks(10);
        assertEquals("Noor Efe", mia.there());
        assertFalse(kai.calls.with("Mia"));
    }

    @Test
    void withoutABrowserInAGroup() {
        group();
        mia.trouble = "needs_download";
        kai.calls.call(GROUP);
        world.ticks(20);
        assertEquals(Calls.State.RINGING, mia.calls.state());
        noor.calls.accept();
        world.ticks(20);
        mia.calls.accept();
        world.ticks(20);
        assertEquals("needs_download", mia.calls.reason());
        together(kai, noor);
        efe.calls.accept();
        world.ticks(20);
        together(kai, noor, efe);
        // Somebody nobody can get to.
        for (Side side : all) side.calls.hangUp();
        nobody();
        kai.group = List.of("Kai", "Nobody");
        kai.calls.call(GROUP);
        assertEquals("not_here", kai.calls.reason());
    }

    /** Letters for phones that were off: every one of them has rung there. */
    @Test
    void groupCallsAfterwards() {
        group();
        for (Side side : all) side.way = Calls.Way.FAR;
        mia.group = List.of();
        kai.calls.call(GROUP);
        world.ticks(20);
        noor.calls.accept();
        world.ticks(20);
        kai.calls.hangUp();
        noor.calls.hangUp();
        nobody();
        mia.group = kai.group;
        for (Side side : List.of(kai, noor)) for (byte[] signal : side.sent) if (Calls.kept(signal)) mia.calls.hear(Calls.Way.FAR, side.name, signal, 600_000);
        assertEquals(Calls.State.NONE, mia.calls.state());
        assertEquals(List.of(GROUP), mia.missed);
        assertFalse(mia.calls.running(GROUP));
        assertEquals(1, mia.calls.past().size());
    }

    /** Whispers go through a server that doesn't like too many of them. */
    @Test
    void howMuchAGroupSays() {
        group();
        kai.calls.call(GROUP);
        world.ticks(20);
        for (Side side : List.of(noor, efe, mia)) {
            side.calls.accept();
            world.ticks(20);
        }
        together(kai, noor, efe, mia);
        for (Side side : all) {
            System.out.println("CALLS " + side.name + " whispers " + side.texts.size() + " times in a group of four");
            assertTrue(side.texts.size() <= 9);
        }
    }
}
