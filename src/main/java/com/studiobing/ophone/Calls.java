package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.studiobing.ophone.far.Secret;
import com.studiobing.ophone.web.Telephone;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Calls between players who have the phone, wherever they are. The phones find each other with a few short signals, which go the best way there is right now,
 * see {@link Way}. From then on they talk to each other directly, and nobody in between can hear it.
 * <p>
 * The first signal only says who's calling. Where this phone can be reached is told once somebody has picked up, and closed, so only the other phone reads it.
 * <p>
 * A call with a group is the same with each of the others, and there's nothing in the middle of it either. Whoever calls rings everybody in the group. Whoever
 * picks up says yes to all who have rung there, as they're in it already, and rings the rest. A ring from somebody else in the same call needs no picking up.
 */
final class Calls {
    enum State { NONE, CALLING, RINGING, CONNECTING, TALKING, OVER }

    /** What somebody shows of themselves: their face, what's in front of them, or nothing. */
    enum Shows { FRONT, BACK, NOTHING }

    /** How signals get to somebody. */
    enum Way {
        /** Through the server, which has the mod too. */
        HERE,
        /** As the server's private messages, which the phone keeps out of the chat. */
        WHISPER,
        /** The way that messages take to somebody who's somewhere else. */
        FAR
    }

    /** @param seconds how long they talked, or -1 if they never did */
    record Past(String name, long time, boolean mine, int seconds) {
        boolean missed() {
            return !mine && seconds < 0;
        }
    }

    /** Whatever the phone does for its calls. */
    interface Line {
        /** Why there can't be any calls right now, as a key, or null. */
        @Nullable String trouble();

        /** Everybody else in a group, or null if that's the name of a player. */
        @Nullable List<String> members(String name);

        /** Null if there's no way to them. */
        @Nullable Way way(String player);

        void send(Way way, String player, byte[] signal);

        /** Whether it's nobody the player knows, who doesn't have to learn where this computer is as long as the server can bring the call. */
        boolean hides(String player);

        /** Whether nothing should ring because of them, as they're unknown. */
        boolean hushes(String player);

        /** Something to talk through. */
        Wire open(Ear ear);

        /** @param name of a player or a group */
        void missed(String name);

        /** Somebody was called and hasn't picked up, or can't be reached. */
        default void unanswered(String player) {
        }

        /** Once for every ring. */
        void ring(boolean incoming);

        void over();
    }

    /** What this player and one of the others talk through. */
    interface Wire {
        /** The same for somebody else in this call. They share the microphone and what's filmed. */
        Wire beside(Ear ear);

        /** From then on it only goes over the server. */
        void hide();

        void offer();

        void answer(byte[] theirs);

        void accept(byte[] theirs);

        void listen();

        void mute(boolean muted);

        void tell(String text);

        /** Whether anybody looks at the other one's pictures. */
        void watch(boolean on);

        /** Whether the other one looks at the pictures from here. */
        void wants(boolean on);

        /** Tries to get there over the server too. */
        void detour(String player);

        void close();
    }

    /** What comes out of it, on the game's own thread. */
    interface Ear {
        void ready(byte[] pack);

        void state(Telephone.State state);

        void microphone(boolean there);

        void said(String text);

        /** Whether they're talking right now, which only comes when there are several of them. */
        void speaks(boolean on);
    }

    /** Who's in a call of a group that this phone isn't in, as far as it knows. */
    private static final class Running {
        private int number;
        private long time;
        private final Set<String> in = new LinkedHashSet<>();
    }

    private static final int RING = 1, YES = 2, BACK = 3, NO = 4, END = 5, HEAD = 5;
    /** After the key of a ring for a group: which one it is, and which of its calls. */
    private static final int ROOM = 16 + 4;
    /** The first one, and the last ones without anything after them, are what phones before 0.8.0 say. */
    private static final Pattern SIGNAL = Pattern.compile("^\\[oPhone] (?:(Calling) \\(\\w{4,16}\\)|(?:Calling|Call ended|Call declined|Call(?: ([1-4])/([1-4]))?) \\(([\\w-]{6,200})\\)|Call ended|Call declined|Camera (?:front|back|off))$");
    /** A whole command may have 256 letters, and the name of the player is one of them. */
    private static final int PART = 190;
    private static final int PATIENCE = 30 * 20, CONNECTS = 25 * 20, DETOUR = 3 * 20, AWAY = 40 * 20, FAREWELL = 30, RINGS = 40, MOST = 50, LOOKS = 1500;
    /** How long somebody in a group's call has to let the player in, before it's a new one. */
    private static final int JOINS = 8 * 20, LATE = 5 * 20;
    /** After that long, a call that has only just got here is one that was missed. */
    private static final long OLD = 180_000;
    /** For how long there's a way into a call that nothing has been heard of. */
    private static final long RUNS = 60 * 60_000;
    private static final Gson GSON = new Gson();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Voice voice;
    private final Line line;
    private State state = State.NONE;
    private String name = "";
    /** Which one of the group's calls it is, or null if it isn't with one. */
    private @Nullable Integer room;
    /** Everybody there's a line to, or who's being called. Only a group has more than one. */
    private final List<Other> others = new ArrayList<>();
    private @Nullable Wire last;
    private boolean mine, quieted, muted, microphone = true, joins;
    /** How long it has been like this, and how long the player hasn't been in any world. */
    private int ticks, rung, away;
    /** Why it's over, as a key. */
    private String reason = "";
    private List<Past> past = new ArrayList<>();
    private int missed;
    private Shows shown = Shows.FRONT;
    private @Nullable Path file;
    /** Calls that were over before they got here. */
    private final Set<Integer> ended = new LinkedHashSet<>();
    private final Set<Integer> lost = new HashSet<>();
    private final Map<String, String[]> parts = new HashMap<>();
    /** By which number everybody in this group knows the call. */
    private final Map<String, Integer> numbers = new HashMap<>();
    /** The groups that calls with a number belong to, and who's in them right now. */
    private final Map<Integer, String> groups = new LinkedHashMap<>();
    private final Map<String, Running> running = new HashMap<>();
    /** Calls of groups that don't ring here anymore, and the ones that count as missed. */
    private final Set<String> done = new LinkedHashSet<>(), noted = new LinkedHashSet<>();

    Calls(Voice voice, Line line) {
        this.voice = voice;
        this.line = line;
    }

    State state() {
        return state;
    }

    /** Of the other player, or of the group. */
    String name() {
        return name;
    }

    /** How long they've been talking. */
    int seconds() {
        return state == State.TALKING ? ticks / 20 : 0;
    }

    String reason() {
        return reason;
    }

    /** Why there can't be any calls right now, as a key, or null. */
    @Nullable String trouble() {
        return line.trouble();
    }

    boolean busy() {
        return state != State.NONE && state != State.OVER;
    }

    /** Whether the player is on their way into a call that the others are in already. */
    boolean joins() {
        return state == State.CALLING && joins;
    }

    /** Whether the others in a group are talking right now, without the player. */
    boolean running(String name) {
        Running there = running.get(name);
        return there != null && !there.in.isEmpty() && System.currentTimeMillis() - there.time < RUNS && !(busy() && this.name.equals(name));
    }

    /** Whether that player is in this call, or called by it. */
    boolean with(String player) {
        return busy() && other(player) != null;
    }

    @Nullable Other other(String player) {
        for (Other one : others) if (one.name.equals(player)) return one;
        return null;
    }

    /** Everybody who has picked up. */
    List<Other> there() {
        return others.stream().filter(Other::there).toList();
    }

    /** Whether the microphone is open. */
    boolean listens() {
        return (state == State.CONNECTING || state == State.TALKING) && microphone;
    }

    /** Whether it has broken off and may come back. */
    boolean shaky() {
        return state == State.TALKING && room == null && !others.isEmpty() && others.getFirst().shaky;
    }

    /** Whether nobody can hear this player, as there's nothing to hear them with. */
    boolean silent() {
        return (state == State.CONNECTING || state == State.TALKING) && !microphone;
    }

    List<Past> past() {
        return past;
    }

    int missed() {
        return missed;
    }

    /** Whether the player has called them before, or talked to them. */
    boolean called(String name) {
        for (Past one : past) if (one.name.equals(name) && (one.mine || one.seconds >= 0)) return true;
        return false;
    }

    void looked() {
        missed = 0;
    }

    /** One of them, for what's the same for all of them. */
    @Nullable Wire wire() {
        for (Other one : others) if (one.wire != null) return one.wire;
        return null;
    }

    boolean muted() {
        return muted;
    }

    void mute() {
        muted = !muted;
        quiet();
        tell("muted", muted ? "on" : "off");
    }

    private void quiet() {
        // Nobody can see that it's on while there's no world to be in.
        Wire wire = wire();
        if (wire != null) wire.mute(muted || away > 0);
    }

    /** What the others get to see. */
    Shows shown() {
        return shown;
    }

    /** What the other one shows. */
    Shows seen() {
        return others.isEmpty() ? Shows.FRONT : others.getFirst().seen;
    }

    void film() {
        show(shown == Shows.NOTHING ? Shows.FRONT : Shows.NOTHING);
    }

    void flip() {
        show(shown == Shows.FRONT ? Shows.BACK : Shows.FRONT);
    }

    private void show(Shows what) {
        shown = what;
        tell("camera", shown.name());
    }

    private void tell(String what, String how) {
        for (Other one : others) if (one.state == State.TALKING) one.tell(what, how);
    }

    /** Whether somebody wants to see what this phone films. */
    boolean films() {
        return state == State.TALKING && shown != Shows.NOTHING && away == 0 && others.stream().anyMatch(one -> one.state == State.TALKING && one.asked);
    }

    // ---------------------------------------------------------------- what the player does

    /** @param name of a player or a group */
    void call(String name) {
        if (busy()) return;
        start(State.CALLING, name, true);
        String trouble = line.trouble();
        if (trouble != null) {
            over(trouble);
            return;
        }
        List<String> all = line.members(name);
        if (all != null) {
            Running there = running.get(name);
            joins = there != null && !there.in.isEmpty();
            room = joins ? there.number : RANDOM.nextInt();
        }
        for (String one : all == null ? List.of(name) : all) ring(one);
        if (others.isEmpty()) over("not_here");
    }

    private void ring(String who) {
        Way way = line.way(who);
        if (way == null) return;
        Other one = new Other(who, way, true, RANDOM.nextInt(), State.CALLING);
        one.open();
        others.add(one);
        one.ring();
    }

    /** Nobody's in the group's call anymore, so everybody's called again for a new one. */
    private void again() {
        List<Other> before = List.copyOf(others);
        joins = false;
        room = RANDOM.nextInt();
        running.remove(name);
        ticks = rung = 0;
        for (String one : line.members(name)) ring(one);
        before.forEach(this::drop);
        if (others.isEmpty()) over("not_here");
    }

    void accept() {
        if (state != State.RINGING) return;
        String trouble = line.trouble();
        if (trouble != null) {
            others.forEach(one -> one.send(NO));
            over(trouble);
            return;
        }
        for (Other one : List.copyOf(others)) one.pick();
        if (room != null && busy()) for (String one : line.members(name)) if (other(one) == null) ring(one);
    }

    /** Ends it for this player, or says no. */
    void hangUp() {
        if (!busy()) return;
        boolean rings = state == State.RINGING;
        if (rings) others.forEach(one -> one.send(NO));
        else {
            for (Other one : List.copyOf(others)) {
                if (one.state == State.TALKING) one.tell("end", "");
                // Whispers are only for when nothing else gets there. In a group, somebody else may be leaving at the same moment, who only hears it this way.
                if (room != null || one.state != State.TALKING || one.shaky || one.way != Way.WHISPER) one.send(END);
            }
            farewell();
        }
        over(rings ? "declined" : "call_ended");
    }

    /** Without that player, for when they've just been blocked. The rest of a group goes on. */
    void without(String player) {
        Other one = busy() ? other(player) : null;
        if (one == null) return;
        if (room == null) {
            hangUp();
            return;
        }
        one.send(one.state == State.RINGING ? NO : END);
        gone(one, "call_ended");
    }

    /** Tells everybody in the group who isn't in the call that this player isn't in it either anymore. */
    private void farewell() {
        if (room == null) return;
        for (String one : line.members(name)) {
            Integer number = numbers.get(one);
            Way way = number == null || other(one) != null ? null : line.way(one);
            if (way != null) line.send(way, one, signal(END, number));
        }
    }

    // ---------------------------------------------------------------- signals

    private static byte[] signal(int kind, int id, byte... what) {
        return ByteBuffer.allocate(HEAD + what.length).put((byte) kind).putInt(id).put(what).array();
    }

    /** As lines for the server's private messages. The ones that other players could get to see say what it is. */
    static List<String> texts(byte[] signal) {
        String all = Base64.getUrlEncoder().withoutPadding().encodeToString(signal);
        if (all.length() <= PART) return List.of("[oPhone] " + (signal[0] == RING ? "Calling" : signal[0] == NO ? "Call declined" : signal[0] == END ? "Call ended" : "Call") + " (" + all + ")");
        int count = (all.length() + PART - 1) / PART;
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < count; i++) texts.add("[oPhone] Call " + (i + 1) + "/" + count + " (" + all.substring(i * PART, Math.min(all.length(), (i + 1) * PART)) + ")");
        return texts;
    }

    /** @return whether that was for the phone, and not something somebody wrote */
    boolean signal(boolean mine, String from, String text) {
        Matcher found = SIGNAL.matcher(text.strip());
        if (!found.matches()) return false;
        // The server repeats what was sent from here.
        if (mine) return true;
        String data = found.group(4);
        if (data == null) {
            // Their phone is too old to talk to, but they've called.
            if (found.group(1) != null) miss(from);
            return true;
        }
        if (found.group(2) != null) {
            int at = Integer.parseInt(found.group(2)) - 1, count = Integer.parseInt(found.group(3));
            if (at >= count) return true;
            if (parts.size() > 16) parts.clear();
            String[] all = parts.compute(from, (one, before) -> before == null || before.length != count ? new String[count] : before);
            all[at] = data;
            if (Arrays.asList(all).contains(null)) return true;
            parts.remove(from);
            data = String.join("", all);
        }
        try {
            hear(Way.WHISPER, from, Base64.getUrlDecoder().decode(data), 0);
        } catch (IllegalArgumentException ignored) {
            // Nothing a phone would send.
        }
        return true;
    }

    static boolean rings(byte[] signal) {
        return signal.length > 0 && signal[0] == RING;
    }

    /** Whether it says yes to talking with somebody. */
    static boolean opens(byte[] signal) {
        return signal.length > 0 && (signal[0] == RING || signal[0] == YES);
    }

    /** Whether that's for a call with a whole group. */
    static boolean group(byte[] signal) {
        return signal.length == HEAD + Secret.KEY + ROOM;
    }

    /** Whether it's worth knowing later: that there was a call, and that it's over. */
    static boolean kept(byte[] signal) {
        return signal[0] == RING || signal[0] == END;
    }

    /** One of the signals from here can't get to somebody. It may still be on its way out of here, so it only counts a moment later. */
    void lost(byte[] signal) {
        lost.add(ByteBuffer.wrap(signal, 1, 4).getInt());
    }

    private void lose() {
        for (Other one : List.copyOf(others)) if (lost.contains(one.id)) gone(one, one.state == State.CALLING ? "not_here" : "no_connection");
        lost.clear();
    }

    /** @param age how long ago it was sent, in milliseconds, as far as anybody knows */
    void hear(Way by, String from, byte[] signal, long age) {
        if (signal.length < HEAD) return;
        int kind = signal[0], call = ByteBuffer.wrap(signal, 1, 4).getInt();
        byte[] rest = Arrays.copyOfRange(signal, HEAD, signal.length);
        if (kind == RING) {
            if (rest.length == Secret.KEY) rang(by, from, call, rest, age);
            else if (group(signal)) rangAll(by, from, call, rest, age);
            return;
        }
        Other one = busy() ? other(from) : null;
        if (one != null && one.id == call) one.hear(kind, rest);
        else if (kind == END) {
            String group = groups.get(call);
            if (group != null) out(group, from);
            // Its ring may still come.
            else keep(ended, call);
        }
    }

    private static <T> void keep(Set<T> all, T one) {
        if (all.add(one) && all.size() > MOST) all.remove(all.iterator().next());
    }

    /** Somebody has called who can't be answered anymore. */
    private void miss(String name) {
        remember(new Past(name, System.currentTimeMillis(), false, -1));
        if (line.hushes(name)) return;
        missed++;
        line.missed(name);
    }

    private void rang(Way by, String from, int call, byte[] key, long age) {
        if (ended.remove(call) || age > OLD) {
            miss(from);
            return;
        }
        Other before = room == null && state == State.CALLING && from.equals(name) ? other(from) : null;
        // It goes on ringing over there, and nobody can tell that from somebody who isn't looking.
        if (before == null && line.hushes(from)) {
            miss(from);
            return;
        }
        if (busy() && before == null) {
            if (room == null && from.equals(name)) return;
            line.send(by, from, signal(NO, call));
            miss(from);
            return;
        }
        // Both of them have called at the same moment. The one with the smaller number counts, and that's a yes.
        if (before != null && call >= before.id) return;
        String trouble = line.trouble();
        if ("no_connection".equals(trouble)) return;
        Other one = new Other(from, by, false, call, State.RINGING);
        one.theirs = key;
        if (before == null) start(State.RINGING, from, false);
        else {
            state = State.RINGING;
            mine = false;
        }
        if (trouble == null) one.prepare();
        others.add(one);
        if (before == null) return;
        drop(before);
        accept();
    }

    /** The same for a call with a whole group, where several of them ring, one after the other. */
    private void rangAll(Way by, String from, int call, byte[] rest, long age) {
        ByteBuffer data = ByteBuffer.wrap(rest);
        byte[] key = new byte[Secret.KEY], id = new byte[ROOM - 4];
        data.get(key).get(id);
        int number = data.getInt();
        String group = Groups.MARK + HexFormat.of().formatHex(id), which = group + " " + number;
        List<String> members = line.members(group);
        // Only somebody who's in it can call it.
        if (members == null || !members.contains(from)) return;
        belongs(call, group);
        if (ended.remove(call) || age > OLD) {
            note(group, which);
            return;
        }
        in(group, number, from);
        String trouble = line.trouble();
        boolean same = busy() && name.equals(group);
        if (!same) {
            if (busy() || done.contains(which)) {
                line.send(by, from, signal(NO, call));
                keep(done, which);
                note(group, which);
                return;
            }
            if ("no_connection".equals(trouble)) return;
            start(State.RINGING, group, false);
            room = number;
        }
        Other before = other(from), one = new Other(from, by, false, call, State.RINGING);
        // Two of them have started one at the same moment, and that's the same call.
        room = Math.min(room, number);
        // Both have picked up at the same moment, so both have rung. Theirs may even get here after they've said yes to the other one.
        if (before != null && (call == before.id || before.mine && call > before.id && (before.state != State.TALKING || before.ticks < LATE))) return;
        one.theirs = key;
        if (trouble == null) one.prepare();
        others.add(one);
        if (before != null) drop(before);
        if (state == State.RINGING) return;
        joins = false;
        one.pick();
    }

    // ---------------------------------------------------------------- the calls of groups

    private void belongs(int call, String group) {
        groups.put(call, group);
        if (groups.size() > 4 * MOST) groups.remove(groups.keySet().iterator().next());
    }

    /** Somebody's in the call of a group. */
    private void in(String group, int number, String who) {
        Running there = running.computeIfAbsent(group, one -> new Running());
        there.number = number;
        there.time = System.currentTimeMillis();
        there.in.add(who);
    }

    /** And not anymore. */
    private void out(String group, String who) {
        Running there = running.get(group);
        if (there != null && there.in.remove(who) && there.in.isEmpty()) running.remove(group);
    }

    /** Once for every call, however many of them have rung. */
    private void note(String group, String which) {
        if (noted.contains(which)) return;
        keep(noted, which);
        miss(group);
    }

    // ---------------------------------------------------------------- the others

    /** One of the others, and the line to them. */
    final class Other implements Ear {
        final String name;
        private final Way way;
        private final boolean mine;
        private final int id;
        private final Secret secret = new Secret();
        private State state;
        private int ticks;
        private @Nullable Wire wire;
        /** The other phone's key, and how to reach this one. */
        private byte @Nullable [] theirs, pack;
        private boolean told, watched, asked, hidden, away, shaky, speaks, quiet;
        /** When somebody last looked at what they film. */
        private long looked;
        private Shows seen = Shows.FRONT;

        /** @param mine whether they've been called from here */
        private Other(String name, Way way, boolean mine, int id, State state) {
            this.name = name;
            this.way = way;
            this.mine = mine;
            this.id = id;
            this.state = state;
        }

        boolean there() {
            return state == State.CONNECTING || state == State.TALKING;
        }

        boolean talks() {
            return state == State.TALKING;
        }

        Shows seen() {
            return seen;
        }

        /** Whether it has broken off and may come back. */
        boolean shaky() {
            return shaky;
        }

        /** Whether they're saying something right now, and whether they've muted themselves. */
        boolean speaking() {
            return speaks && !quiet;
        }

        boolean muted() {
            return quiet;
        }

        @Nullable Wire wire() {
            return wire;
        }

        /** Somebody looks at what they film, who isn't anywhere near, so their phone has to send it. */
        void look() {
            looked = System.currentTimeMillis();
        }

        private void send(int kind, byte... what) {
            line.send(way, name, signal(kind, id, what));
        }

        private void ring() {
            numbers.put(name, id);
            if (room == null) {
                send(RING, secret.key());
                return;
            }
            belongs(id, Calls.this.name);
            send(RING, ByteBuffer.allocate(Secret.KEY + ROOM).put(secret.key()).put(HexFormat.of().parseHex(Calls.this.name.substring(Groups.MARK.length()))).putInt(room).array());
        }

        private byte[] about() {
            return ByteBuffer.allocate(4).putInt(id).array();
        }

        private void tell(String what, String how) {
            if (wire == null) return;
            JsonObject all = new JsonObject();
            all.addProperty(what, how);
            wire.tell(all.toString());
        }

        private void hear(int kind, byte[] rest) {
            switch (kind) {
                case YES, BACK -> {
                    if (kind == YES ? state != State.CALLING : state != State.CONNECTING || mine) return;
                    byte[] opened = secret.open(kind, about(), rest);
                    if (opened == null) return;
                    if (kind == BACK) wire.accept(opened);
                    else {
                        theirs = Secret.from(rest);
                        joins = false;
                        if (room != null) in(Calls.this.name, room, name);
                        connect();
                        wire.answer(opened);
                    }
                    // There's no other way, so there's nothing to wait for.
                    if (hidden) wire.detour(name);
                }
                case NO -> gone(this, "declined");
                case END -> gone(this, "call_ended");
                default -> {
                }
            }
        }

        // ------------------------------------------------------------ the way to each other

        private void open() {
            Wire near = Calls.this.wire();
            wire = near == null ? line.open(this) : near.beside(this);
            hidden = way == Way.HERE && line.hides(name);
            if (hidden) wire.hide();
        }

        /** That takes a moment, so it's done while it still rings. Nobody's told about it yet. */
        private void prepare() {
            numbers.put(name, id);
            open();
            wire.offer();
        }

        private void pick() {
            if (wire == null) prepare();
            connect();
            yes();
        }

        private void connect() {
            state = State.CONNECTING;
            ticks = 0;
            if (Calls.this.state != State.CONNECTING && Calls.this.state != State.TALKING) {
                Calls.this.state = State.CONNECTING;
                Calls.this.ticks = 0;
                if (!quieted && !voice.muted()) {
                    quieted = true;
                    voice.muted(true);
                }
            }
            wire.listen();
        }

        /** Once somebody has picked up, and it's known how this phone can be reached. */
        private void yes() {
            if (state == State.CONNECTING && pack != null && !told) told = answer(YES);
        }

        private boolean answer(int kind) {
            byte[] closed = secret.close(theirs, kind, about(), pack);
            if (closed == null) gone(this, "no_connection");
            else send(kind, closed);
            return closed != null;
        }

        @Override
        public void ready(byte[] pack) {
            if (away) return;
            this.pack = pack;
            if (mine) told = answer(BACK);
            else yes();
        }

        @Override
        public void state(Telephone.State now) {
            if (away) return;
            switch (now) {
                case CONNECTED -> {
                    shaky = false;
                    if (state == State.CONNECTING) talk();
                }
                case SHAKY -> shaky = true;
                case LOST, NO_BROWSER -> {
                    send(state == State.RINGING ? NO : END);
                    gone(this, state == State.TALKING ? "call_failed" : "no_connection");
                }
            }
        }

        private void talk() {
            state = State.TALKING;
            ticks = 0;
            if (Calls.this.state != State.TALKING) {
                Calls.this.state = State.TALKING;
                Calls.this.ticks = 0;
            }
            // Everybody starts with their face and with a voice, so there's nothing to say about that.
            if (shown != Shows.FRONT) tell("camera", shown.name());
            if (muted) tell("muted", "on");
        }

        @Override
        public void microphone(boolean there) {
            if (!away) microphone = there;
        }

        @Override
        public void speaks(boolean on) {
            speaks = on;
        }

        /** The other phone could say anything. */
        @Override
        public void said(String text) {
            if (away) return;
            try {
                JsonObject all = JsonParser.parseString(text).getAsJsonObject();
                if (all.has("camera")) seen = Shows.valueOf(all.get("camera").getAsString());
                if (all.has("muted")) quiet = all.get("muted").getAsString().equals("on");
                if (all.has("watch")) wire.wants(asked = all.get("watch").getAsString().equals("on"));
                if (all.has("end")) gone(this, "call_ended");
            } catch (RuntimeException ignored) {
                // Nothing a phone would say.
            }
        }

        private void tick() {
            ticks++;
            switch (state) {
                case CALLING -> {
                    if (ticks <= PATIENCE) return;
                    // In a group, that would say that this player has left.
                    if (room == null) send(END);
                    gone(this, "no_answer");
                }
                case CONNECTING -> {
                    if (ticks == DETOUR) wire.detour(name);
                    if (ticks <= CONNECTS) return;
                    send(END);
                    gone(this, "no_connection");
                }
                case TALKING -> {
                    boolean looks = System.currentTimeMillis() - looked < LOOKS;
                    if (looks == watched) return;
                    watched = looks;
                    wire.watch(looks);
                    tell("watch", looks ? "on" : "off");
                }
                default -> {
                }
            }
        }

        private void close() {
            away = true;
            if (wire == null) return;
            wire.close();
            last = wire;
        }
    }

    /** Only the line to them, whatever comes next. */
    private void drop(Other one) {
        others.remove(one);
        one.close();
    }

    /** They aren't in the call anymore. It goes on as long as there's somebody else. */
    private void gone(Other one, String why) {
        if (one.away) return;
        if (room != null) out(name, one.name);
        if (others.size() > 1) {
            drop(one);
            // Whoever had picked up is gone, and the rest hasn't yet.
            if (state == State.CONNECTING && there().isEmpty()) {
                state = State.CALLING;
                ticks = 0;
            }
            return;
        }
        if (joins()) {
            again();
            return;
        }
        boolean never = state == State.RINGING && (why.equals("call_ended") || why.equals("no_answer"));
        if (room != null && state != State.RINGING) {
            drop(one);
            farewell();
        }
        over(why);
        if (!never) return;
        missed++;
        line.missed(name);
    }

    // ---------------------------------------------------------------- all the time

    void tick() {
        ticks++;
        if (!lost.isEmpty()) lose();
        if (state == State.OVER && ticks > FAREWELL) {
            state = State.NONE;
            line.over();
        }
        if (away > 0) {
            away = 0;
            quiet();
        }
        if (state == State.CALLING) {
            if (joins && ticks > JOINS) again();
            else if (!joins && rung++ % RINGS == 0) line.ring(false);
        }
        if (state == State.RINGING) {
            if (rung++ % RINGS == 0) line.ring(true);
            // The other phone gives up first, so this only happens when it's gone, or when more of a group have rung in the meantime.
            if (ticks > PATIENCE + 60) {
                over("no_answer");
                missed++;
                line.missed(name);
            }
        }
        for (Other one : List.copyOf(others)) if (!one.away) one.tick();
    }

    /** Instead of that while the player isn't in any world, for example on their way to another server. Nobody can hear them, and it only waits for so long. */
    void outside() {
        if (!busy()) return;
        if (state != State.TALKING || away++ > AWAY) hangUp();
        else {
            ticks++;
            if (away == 1) quiet();
        }
    }

    private void start(State how, String with, boolean mine) {
        state = how;
        name = with;
        this.mine = mine;
        room = null;
        numbers.clear();
        ticks = rung = away = 0;
        muted = quieted = joins = false;
        microphone = true;
        shown = Shows.FRONT;
        reason = "";
    }

    private void over(String why) {
        remember(new Past(name, System.currentTimeMillis(), mine, state == State.TALKING ? ticks / 20 : -1));
        if (quieted) voice.muted(false);
        quieted = false;
        if (room != null) {
            keep(done, name + " " + room);
            keep(noted, name + " " + room);
            Running there = running.get(name);
            if (there != null) there.time = System.currentTimeMillis();
        }
        List.copyOf(others).forEach(this::drop);
        boolean unanswered = mine && room == null && state == State.CALLING && (why.equals("no_answer") || why.equals("declined") || why.equals("not_here"));
        state = State.OVER;
        reason = why;
        ticks = 0;
        if (unanswered) line.unanswered(name);
    }

    /** The game closes, so nothing goes on a moment longer. */
    void stop() {
        if (busy()) hangUp();
        if (last instanceof Talking talking) talking.cut();
    }

    /** What the server has brought from another phone, for the call. */
    void detoured(String from, byte[] what) {
        Other one = busy() ? other(from) : null;
        if (one != null && one.wire instanceof Talking talking) talking.hear(what);
    }

    // ---------------------------------------------------------------- remembering

    private void remember(Past one) {
        past.addFirst(one);
        while (past.size() > MOST) past.removeLast();
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(past));
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't save the calls", e);
        }
    }

    /** Somebody who's talking goes on talking, wherever that is. */
    void enter(@Nullable Path world) {
        if (busy() && state != State.TALKING) hangUp();
        if (state == State.OVER) state = State.NONE;
        parts.clear();
        missed = 0;
        past = new ArrayList<>();
        file = world == null ? null : world.resolve("calls.json");
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            List<Past> read = GSON.fromJson(Files.readString(file), new TypeToken<ArrayList<Past>>() {
            }.getType());
            if (read != null) for (Past one : read) if (one != null && one.name != null) past.add(one);
        } catch (IOException | JsonParseException e) {
            OPhone.LOG.warn("oPhone couldn't read the calls", e);
        }
    }
}
