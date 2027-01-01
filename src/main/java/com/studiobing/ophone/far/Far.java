package com.studiobing.ophone.far;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Messages between phones that aren't on the same server. There's no server of oPhone's own: they go over public relays, which are there for everybody
 * and need no account. A relay only ever sees closed letters, see {@link Letter}, with an address but without a sender. Every letter goes to all of the
 * relays on the list, and whoever gets it more than once only looks at the first one.
 * <p>
 * Everything happens on a thread of its own. While it's off, nothing goes out and nothing's connected.
 */
public final class Far {
    /** Where a message is. */
    public enum State {
        /** The other player has no phone yet, as far as anybody knows, or this one isn't connected. */
        WAITING, SENDING, SENT, ARRIVED, READ, LOST
    }

    /** What the phone does with everything that comes in. Always on the game's own thread. */
    public interface Ear {
        /** @param name the player's name, or null if nobody knows it */
        void letter(Letter letter, @Nullable String name, boolean friend);

        void state(UUID with, String id, State state);
    }

    /** Remembers things. Never asked on the game's own thread. */
    public interface Shelf {
        <T> @Nullable T read(String name, Class<T> type);

        void write(String name, Object what);
    }

    /** Somebody in the list of all players with a phone. As long as Mojang hasn't confirmed what they're called, it's only what their phone says. */
    public record Listed(UUID player, String name, boolean sure) {
    }

    /** Whoever this player knows, who's not to get through at all, and who else is in a group with them. */
    public record Friends(Set<UUID> all, Set<UUID> blocked, Set<UUID> fellows) {
        public Friends(Set<UUID> all, Set<UUID> blocked) {
            this(all, blocked, Set.of());
        }

        private boolean knows(UUID player) {
            return all.contains(player) || fellows.contains(player);
        }
    }

    /** Which relays and places are used. The file with it can be changed by hand. */
    public static final class Ways {
        List<String> relays = List.of("wss://nos.lol", "wss://relay.primal.net", "wss://relay.damus.io", "wss://offchain.pub", "wss://nostr.mom");
        List<String> places = List.of("https://blossom.ditto.pub", "https://nostr.download", "https://blossom.data.haus", "https://files.sovbit.host");

        public static Ways of(List<String> relays, List<String> places) {
            Ways ways = new Ways();
            ways.relays = relays;
            ways.places = places;
            return ways;
        }

        private static List<String> right(@Nullable List<String> all, String start, String here) {
            if (all == null) return List.of();
            return all.stream().filter(one -> one != null && one.length() < 200 && (one.startsWith(start) || one.startsWith(here))).map(one -> one.replaceAll("/+$", "")).distinct().limit(8).toList();
        }

        Ways mended() {
            return of(right(relays, "wss://", "ws://127.0.0.1:"), right(places, "https://", "http://127.0.0.1:"));
        }
    }

    // ---------------------------------------------------------------- what's remembered

    /** Somebody's keys. */
    private static final class Known {
        @Nullable JsonObject claim;
        /** All the phones they've ever had. */
        Set<String> hands = new LinkedHashSet<>();
        long asked;
        /** They have this player as a contact too, because their phone has answered. */
        boolean friend;
        transient @Nullable Claim read;
    }

    /** Something that's still on its way out. */
    private static final class Out {
        @Nullable JsonObject letter;
        /** A photo that still has to be brought somewhere, and who else gets the same one. */
        @Nullable String file;
        List<UUID> also = List.of();
        transient Letter read;
        /** Something's already being done about it. */
        transient boolean busy;
        transient int tries;
    }

    /** A photo that's lying somewhere until it has arrived. */
    private static final class Left {
        String id = "", hash = "", secret = "";
        @Nullable UUID to;
        /** Who else in a group doesn't have it yet. */
        List<UUID> also = List.of();
        List<String> places = List.of();
        long time;
    }

    private static final class Saved {
        /** When it was last connected, and when its keys were last shown. */
        long last, shown;
        Map<String, Long> seen = new LinkedHashMap<>();
        List<Out> out = new ArrayList<>();
        List<Left> left = new ArrayList<>();
    }

    private static final class People extends HashMap<UUID, Known> {
    }

    /** A letter that relays haven't answered yet. */
    private static final class Flight {
        final Out out;
        final Event event;
        final Set<Link> asked = new HashSet<>();
        final long since = System.currentTimeMillis();
        boolean taken;

        Flight(Out out, Event event) {
            this.out = out;
            this.event = event;
        }
    }

    /** Somebody whose keys are being looked for, which relays haven't said yet whether they know them, and what's to be done then. */
    private static final class Look {
        final Set<Link> left = new HashSet<>();
        final List<Runnable> then = new ArrayList<>();
        final long since = System.currentTimeMillis();
    }

    /** How many letters a relay has handed over so far, and the oldest one of them. */
    private static final class Page {
        int count, turned;
        long oldest = Long.MAX_VALUE;
    }

    private static final class Entry {
        String name = "";
        long time;
        /** When Mojang was last asked what they're called, or 0 while it's only what their phone says. */
        long named;
    }

    /** Everybody with a phone who can be found. */
    private static final class Roll {
        /** When all of it was last there. */
        long read;
        Map<UUID, Entry> players = new HashMap<>();
    }

    /** All of the list, on its way from the relays. */
    private static final class Tour {
        final Map<UUID, Entry> found = new HashMap<>();
        final Map<Link, Page> pages = new HashMap<>();
        final Set<Link> left = new HashSet<>();
        final long since = System.currentTimeMillis();
        boolean whole;
    }

    /** What a relay has about this player. */
    private record Shown(Claim claim, boolean listed) {
    }

    static final int LETTERS = 1059;
    private static final long DAY = TimeUnit.DAYS.toMillis(1), KEPT = 30 * DAY, CLAIMED = 120 * DAY, SHOWN = 7 * DAY, FRESH = TimeUnit.HOURS.toMillis(6), MINUTE = 60_000;
    private static final int SEEN = 8000, PAGE = 90, PAGES = 40, WAITING = 300, STRANGERS = 20, NOBODIES = 200, FRIENDS = 400, PATIENCE = 6000, TRIES = 3;
    /** How old the list may get while somebody looks at it, how long it's kept up to date after that, and how long a name is good for. */
    private static final long READ = 15 * MINUTE, WATCHED = 5 * MINUTE, NAMED = 7 * DAY;
    /** How long relays get for the whole list, and the most players that are in it. */
    private static final int LONG = 20_000, PLAYERS = 20_000;
    private static final String IN = "in", MORE = "more", ME = "me", WHO = "who", ROLL = "roll", REST = "rest";

    private final Account account;
    private final Shelf shelf;
    private final Ear ear;
    private final Executor game;
    private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor(thread("oPhone messages"));
    /** Photos take longer, and no letter should have to wait for them. */
    private final ExecutorService carry = Executors.newSingleThreadExecutor(thread("oPhone parcels"));
    /** Mojang sometimes takes long too, and somebody who calls can't wait for a photo. */
    private final ExecutorService names = Executors.newSingleThreadExecutor(thread("oPhone names"));

    /** What the game's own thread sees of it. */
    private volatile Friends friends = new Friends(Set.of(), Set.of());
    private volatile boolean wanted, able = true, connected, listed, reads;
    private volatile List<Listed> everybody = List.of();
    private volatile long browsed;
    private final Set<UUID> checked = ConcurrentHashMap.newKeySet();
    private final Set<UUID> phones = ConcurrentHashMap.newKeySet(), both = ConcurrentHashMap.newKeySet();
    private final Map<String, Float> parts = new ConcurrentHashMap<>();

    private boolean ready, changed, peopleChanged;
    private @Nullable HttpClient http;
    private volatile @Nullable Depot depot;
    private @Nullable Ring ring;
    private final People people = new People();
    private Saved saved = new Saved();
    private final List<Link> links = new ArrayList<>();
    private @Nullable ScheduledFuture<?> timer;
    private int ticks;

    private final Map<String, Flight> flights = new HashMap<>();
    private final Map<UUID, Look> looks = new HashMap<>();
    /** Whose keys the last question was about, by where they are. */
    private Map<String, UUID> asked = Map.of();
    private int question;
    /** The newest keys that each relay knows of this player. */
    private final Map<Link, Shown> shown = new HashMap<>();
    private Roll roll = new Roll();
    private boolean rollChanged, leaves;
    private @Nullable Tour tour;
    /** What was already checked of it, by the names relays have for it. */
    private final Set<String> read = new HashSet<>();
    /** What Mojang has said in this session. */
    private final Map<UUID, String> called = new ConcurrentHashMap<>();
    private final Map<Link, Page> pages = new HashMap<>();
    /** What has come in this session, by the names relays have for it. */
    private final Set<String> events = new HashSet<>();
    /** How much somebody has written in this session, and what they should be told. */
    private final Map<UUID, Integer> counts = new HashMap<>();
    private final Map<UUID, Map<Letter.Kind, Set<String>>> notes = new HashMap<>();

    private static ThreadFactory thread(String name) {
        return task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        };
    }

    /** @param game does something on the game's own thread */
    public Far(Account account, Shelf shelf, Ear ear, Executor game) {
        this.account = account;
        this.shelf = shelf;
        this.ear = ear;
        this.game = game;
    }

    // ---------------------------------------------------------------- from the game's own thread

    /** Whether it should be connected. Can be said again and again. */
    public void on(boolean on) {
        if (on == wanted) return;
        wanted = on;
        run(on ? this::start : this::stop);
    }

    public void friends(Friends now) {
        friends = now;
    }

    /** Whether everybody with a phone may come across this player, as long as it's on. */
    public void listed(boolean on) {
        if (on == listed) return;
        listed = on;
        run(() -> {
            for (Link link : links) if (link.up()) ask(link);
        });
    }

    /** Everybody else in the list, as far as this phone knows. It's another list whenever something about it is different. */
    public List<Listed> everybody() {
        return everybody;
    }

    /** Whether the list is on its way. */
    public boolean reads() {
        return reads;
    }

    /** Somebody looks at the list. Can be said again and again. */
    public void browse() {
        long now = System.currentTimeMillis();
        if (now - browsed < 1000) return;
        browsed = now;
        run(this::roll);
    }

    /** Makes sure that somebody in the list really has that name. Can be said again and again too. */
    public void check(UUID player) {
        if (!checked.add(player)) return;
        run(() -> {
            Entry one = roll.players.get(player);
            if (one == null || one.named > System.currentTimeMillis() - NAMED) return;
            named(player, name -> {
                Entry now = roll.players.get(player);
                if (now == null || name == null) return;
                boolean other = now.named == 0 || !now.name.equals(name);
                now.named = System.currentTimeMillis();
                now.name = name;
                rollChanged = true;
                if (other) roster();
            });
        });
    }

    /** False once it's clear that this account can't prove who it is. */
    public boolean able() {
        return able && account.able();
    }

    public boolean connected() {
        return connected;
    }

    /** Whether this player has a phone that can be reached from anywhere, as far as this one knows. */
    public boolean reaches(@Nullable UUID player) {
        return player != null && phones.contains(player);
    }

    /** Whether letters also get through to them, because they have this player as a contact too. */
    public boolean mutual(@Nullable UUID player) {
        return player != null && both.contains(player);
    }

    /** How much of a photo is there or gone, from 0 to 1, or -1 if it isn't on its way. */
    public float part(String id) {
        return parts.getOrDefault(id, -1F);
    }

    /** Looks whether somebody has a phone by now, because this player is about to write to them. */
    public void look(UUID player) {
        run(() -> {
            if (ready && !fresh(player)) look(player, () -> {
            });
        });
    }

    public Letter text(UUID to, String text, @Nullable String about) {
        return text(to, text, about, null, null);
    }

    public Letter text(UUID to, String text, @Nullable String about, byte @Nullable [] view) {
        return text(to, text, about, view, null);
    }

    /** @param view what a place in it looks like on a map
     *  @param more what it has besides its words */
    public Letter text(UUID to, String text, @Nullable String about, byte @Nullable [] view, @Nullable String more) {
        return send(new Letter(Letter.newId(), System.currentTimeMillis(), account.id(), to, Letter.Kind.TEXT, Letter.clean(text), null, about, List.of(), null, view, more), null);
    }

    /** Changes one that was already sent: other words for it, none of it anymore, or what was chosen in it. */
    public void change(UUID to, Letter.Kind kind, String about, String text, @Nullable String more) {
        send(new Letter(Letter.newId(), System.currentTimeMillis(), account.id(), to, kind, Letter.clean(text), null, about, List.of(), null, null, more), null);
    }

    /** What an app has for the same one on another phone. Nobody sees whether it's there. */
    public void sign(UUID to, String what) {
        send(letter(to, Letter.Kind.SIGN, Letter.clean(what), null, null, List.of()), null);
    }

    /** Something that doesn't work. */
    public Letter report(UUID to, String what) {
        return send(letter(to, Letter.Kind.REPORT, Letter.clean(what), null, null, List.of()), null);
    }

    /** A photo or a video that goes with one. */
    public Letter report(UUID to, String about, Path file, Letter.Parcel.Sort sort, int wide, int high, int seconds, byte[] look) {
        Letter letter = letter(to, Letter.Kind.REPORT, "", new Letter.Parcel(sort, List.of(), new byte[32], new byte[12], "0".repeat(64), 16, wide, high, seconds, look), about, List.of());
        parts.put(letter.id(), 0F);
        return send(letter, file);
    }

    /** @param with what it's called, or nothing to take it back */
    public void react(UUID to, String about, String with) {
        send(letter(to, Letter.Kind.REACTION, with, null, about, List.of()), null);
    }

    /** Where it'll be and what opens it isn't known yet. */
    public Letter parcel(UUID to, Path file, Letter.Parcel.Sort sort, int wide, int high, int seconds, byte[] look) {
        return parcel(to, file, sort, wide, high, seconds, look, null, null);
    }

    /** The account that messages are from. */
    public Account account() {
        return account;
    }

    /** What an account is called, or null. Says so on the game's own thread. */
    public void name(UUID player, Consumer<@Nullable String> then) {
        named(player, name -> game.execute(() -> then.accept(name)));
    }

    /** The same, but it says so on the thread of all of this. */
    private void named(UUID player, Consumer<@Nullable String> then) {
        String known = called.get(player);
        if (known != null) {
            run(() -> then.accept(known));
            return;
        }
        try {
            names.execute(() -> {
                String found = called.get(player);
                try {
                    if (found == null) found = account.name(player);
                } catch (RuntimeException ignored) {
                    // Then nobody knows right now.
                }
                if (found != null) called.put(player, found);
                String name = found;
                run(() -> then.accept(name));
            });
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    /** To somebody in a group. All of them get the same one with the same number, each from this phone and closed for them. */
    public void group(UUID to, String id, long time, Letter.Kind kind, String text, @Nullable String about, Letter.Group group) {
        group(to, id, time, kind, text, about, group, null, null);
    }

    public void group(UUID to, String id, long time, Letter.Kind kind, String text, @Nullable String about, Letter.Group group, byte @Nullable [] view, @Nullable String more) {
        send(new Letter(id, time, account.id(), to, kind, text, null, about, List.of(), group, view, more), null);
    }

    public void group(List<UUID> to, String id, long time, Path file, Letter.Parcel.Sort sort, int wide, int high, int seconds, byte[] look, Letter.Group group) {
        group(to, id, time, file, sort, wide, high, seconds, look, group, null, null);
    }

    /** A photo for some of a group, which only has to be brought somewhere once. */
    public void group(List<UUID> to, String id, long time, Path file, Letter.Parcel.Sort sort, int wide, int high, int seconds, byte[] look, Letter.Group group, @Nullable String about, @Nullable String more) {
        Letter.Parcel plan = new Letter.Parcel(sort, List.of(), new byte[32], new byte[12], "0".repeat(64), 16, wide, high, seconds, look);
        Letter letter = new Letter(id, time, account.id(), to.getFirst(), Letter.Kind.PARCEL, "", plan, about, List.of(), group, null, more);
        parts.put(id, 0F);
        run(() -> {
            prepare();
            put(letter, file, List.copyOf(to.subList(1, to.size())));
        });
    }

    public Letter parcel(UUID to, Path file, Letter.Parcel.Sort sort, int wide, int high, int seconds, byte[] look, @Nullable String about) {
        return parcel(to, file, sort, wide, high, seconds, look, about, null);
    }

    /** @param about what the other phone has said yes to, or the message it's for, or null */
    public Letter parcel(UUID to, Path file, Letter.Parcel.Sort sort, int wide, int high, int seconds, byte[] look, @Nullable String about, @Nullable String more) {
        Letter letter = new Letter(Letter.newId(), System.currentTimeMillis(), account.id(), to, Letter.Kind.PARCEL, "", new Letter.Parcel(sort, List.of(), new byte[32], new byte[12], "0".repeat(64), 16, wide, high, seconds, look), about, List.of(), null, null, more);
        parts.put(letter.id(), 0F);
        return send(letter, file);
    }

    /**
     * Something about a call. It's only worth something right now, so it isn't tried again later.
     *
     * @param kept whether somebody whose phone is off may still find it when it's on again
     * @param lost says so on the game's own thread, if it can't get to them
     */
    public void call(UUID to, byte[] what, boolean kept, Runnable lost) {
        Letter letter = letter(to, Letter.Kind.CALL, Base64.getEncoder().encodeToString(what), null, null, List.of());
        run(() -> {
            prepare();
            Runnable go = () -> {
                Claim claim = claim(to);
                boolean gone = false;
                if (claim != null && ready) try {
                    Event event = event(letter, claim, kept ? DAY : 2 * MINUTE);
                    for (Link link : links) if (link.up()) {
                        link.publish(event);
                        gone = true;
                    }
                } catch (GeneralSecurityException ignored) {
                    // Then it's lost.
                }
                if (!gone) game.execute(lost);
            };
            if (!ready || links.stream().noneMatch(Link::up)) game.execute(lost);
            else if (fresh(to)) go.run();
            else look(to, go);
        });
    }

    private Letter letter(UUID to, Letter.Kind kind, String text, Letter.@Nullable Parcel parcel, @Nullable String about, List<String> ids) {
        return new Letter(Letter.newId(), System.currentTimeMillis(), account.id(), to, kind, text, parcel, about, ids);
    }

    private Letter send(Letter letter, @Nullable Path file) {
        run(() -> {
            prepare();
            put(letter, file);
        });
        return letter;
    }

    /** Tells somebody that this player has seen what they've written. */
    public void read(UUID from, List<String> ids) {
        if (!ids.isEmpty()) run(() -> note(from, Letter.Kind.READ, ids));
    }

    /** Somebody is a contact now, so they may know that what they've written is here. */
    public void arrived(UUID from, List<String> ids) {
        if (!ids.isEmpty()) run(() -> note(from, Letter.Kind.ARRIVED, ids));
    }

    /** Which account a name belongs to, or null. Says so on the game's own thread. */
    public void find(String name, Consumer<@Nullable UUID> then) {
        carry(() -> {
            UUID found = null;
            try {
                found = account.find(name);
            } catch (RuntimeException ignored) {
                // Then nobody knows right now.
            }
            UUID player = found;
            game.execute(() -> then.accept(player));
        });
    }

    /** Doesn't try to send it anymore. */
    public void forget(String id) {
        run(() -> {
            if (saved.out.removeIf(out -> out.read.id().equals(id))) changed = true;
            parts.remove(id);
        });
    }

    /** Brings a photo here, and then says whether it's there, on the game's own thread. */
    public void fetch(Letter letter, Path to, Consumer<Boolean> done) {
        Letter.Parcel parcel = letter.parcel();
        if (parcel == null || parts.putIfAbsent(letter.id(), 0F) != null) return;
        carry(() -> {
            boolean there = false;
            try {
                Depot from = depot;
                if (from == null) throw new IOException("Not connected");
                byte[] closed = from.fetch(parcel.places(), parcel.hash(), parcel.size(), part -> parts.put(letter.id(), part));
                write(to, Seal.file(Cipher.DECRYPT_MODE, parcel.key(), parcel.nonce(), closed));
                there = true;
            } catch (IOException | GeneralSecurityException | RuntimeException ignored) {
                // The message shows it, and can be pressed to try again.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            parts.remove(letter.id());
            boolean fine = there;
            if (fine) run(() -> note(letter.from(), Letter.Kind.TAKEN, List.of(letter.id())));
            game.execute(() -> done.accept(fine));
        });
    }

    private static void write(Path to, byte[] what) throws IOException {
        Files.createDirectories(to.getParent());
        Path next = to.resolveSibling(to.getFileName() + ".new");
        Files.write(next, what);
        Files.move(next, to, StandardCopyOption.REPLACE_EXISTING);
    }

    /** The game closes, which nothing in here may hold up for long. */
    public void close() {
        wanted = false;
        run(this::stop);
        work.shutdown();
        carry.shutdownNow();
        names.shutdownNow();
        try {
            if (!work.awaitTermination(400, TimeUnit.MILLISECONDS)) work.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void run(Runnable what) {
        try {
            work.execute(() -> safely(what));
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    private void later(Runnable what, long milliseconds) {
        try {
            work.schedule(() -> safely(what), milliseconds, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    private void carry(Runnable what) {
        try {
            carry.execute(what);
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    /** Never says what was in a message or who it was from. */
    private static void safely(Runnable what) {
        try {
            what.run();
        } catch (RuntimeException e) {
            LoggerFactory.getLogger("oPhone").warn("oPhone had a problem with messages: {} at {}", e.getClass().getSimpleName(), e.getStackTrace().length == 0 ? "?" : e.getStackTrace()[0]);
        }
    }

    // ---------------------------------------------------------------- starting and stopping

    /** Reads what's remembered, once. */
    private void prepare() {
        if (ring != null) return;
        try {
            Ring.Saved keys = shelf.read("keys", Ring.Saved.class);
            if (keys != null) ring = Ring.read(keys);
        } catch (RuntimeException ignored) {
            // Then it gets new ones.
        }
        if (ring == null) {
            try {
                ring = Ring.make();
            } catch (GeneralSecurityException e) {
                able = false;
                throw new IllegalStateException(e);
            }
            shelf.write("keys", ring.save());
        }
        People known = shelf.read("people", People.class);
        if (known != null) known.forEach((player, one) -> {
            if (player == null || one == null) return;
            if (one.hands == null) one.hands = new LinkedHashSet<>();
            one.read = Claim.read(one.claim);
            people.put(player, one);
            if (one.read != null) phones.add(player);
            if (one.friend) both.add(player);
        });
        Saved before = shelf.read("letters", Saved.class);
        if (before != null && before.seen != null && before.out != null && before.left != null) saved = before;
        saved.out.removeIf(out -> out == null || out.letter == null || (out.read = Letter.read(out.letter)) == null);
        saved.left.removeIf(left -> left == null || left.places == null || left.hash == null || left.secret == null);
        saved.seen.values().removeIf(time -> time == null || time < System.currentTimeMillis() - KEPT - 3 * DAY);
        Roll was = shelf.read("players", Roll.class);
        if (was == null || was.players == null) return;
        was.players.entrySet().removeIf(one -> one.getKey() == null || one.getValue() == null || one.getValue().name == null);
        roll = was;
        roster();
    }

    private void start() {
        if (!wanted || ready) return;
        prepare();
        // Without a way to say who it is, nobody could answer.
        able = saved.shown > System.currentTimeMillis() - KEPT || account.proof() != null;
        if (!able) {
            later(this::start, 10 * MINUTE);
            return;
        }
        Ways ways = shelf.read("ways", Ways.class);
        if (ways == null) shelf.write("ways", ways = new Ways());
        ways = ways.mended();
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();
        depot = new Depot(http, ways.places);
        ready = true;
        Hears hears = new Hears();
        for (String relay : ways.relays) links.add(new Link(relay, http, work, hears, ring.box()));
        links.forEach(Link::open);
        timer = work.scheduleWithFixedDelay(() -> safely(this::tick), 1, 1, TimeUnit.SECONDS);
    }

    private void stop() {
        // Whoever can't be reached anymore shouldn't be in the list, and that has to be said before it's off.
        if (!listed && ready && !leaves && shown.values().stream().anyMatch(Shown::listed)) {
            leaves = true;
            for (Link link : links) if (link.up()) show(link);
            later(() -> {
                if (!wanted) stop();
                leaves = false;
            }, 2500);
            return;
        }
        links.forEach(Link::close);
        links.clear();
        ready = connected = false;
        flights.clear();
        looks.clear();
        pages.clear();
        shown.clear();
        tour = null;
        reads = false;
        asked = Map.of();
        for (Out out : saved.out) out.busy = false;
        if (timer != null) timer.cancel(false);
        timer = null;
        if (http != null) http.shutdownNow();
        http = null;
        depot = null;
        changed = true;
        keep();
    }

    private void tick() {
        long now = System.currentTimeMillis();
        connected = links.stream().anyMatch(Link::up);
        if (connected) saved.last = now;
        if (++ticks % 2 == 0 && connected) answer();
        if (tour != null && now - tour.since > LONG) toured();
        if (tour == null && ticks % 20 == 0 && now - browsed > WATCHED) links.forEach(link -> link.forget(ROLL));
        for (Map.Entry<UUID, Look> look : List.copyOf(looks.entrySet())) if (now - look.getValue().since > PATIENCE) over(look.getKey());
        for (Flight flight : List.copyOf(flights.values())) if (now - flight.since > 20_000) {
            flights.remove(flight.event.id());
            if (!flight.taken) again(flight.out);
        }
        if (ticks % 60 == 0) {
            changed = true;
            for (Left left : List.copyOf(saved.left)) if (now - left.time > KEPT) take(left);
            for (Out out : List.copyOf(saved.out)) if (now - out.read.time() > KEPT) lost(out);
        }
        if (ticks % 5 == 0) keep();
    }

    private void keep() {
        if (ring == null) return;
        if (peopleChanged) shelf.write("people", people);
        peopleChanged = false;
        if (rollChanged) shelf.write("players", roll);
        rollChanged = false;
        if (!changed) return;
        changed = false;
        Iterator<String> seen = saved.seen.keySet().iterator();
        for (int over = saved.seen.size() - SEEN; over > 0; over--) {
            seen.next();
            seen.remove();
        }
        shelf.write("letters", saved);
    }

    // ---------------------------------------------------------------- what relays say

    private static JsonObject filter(int kind, String tag, Iterable<String> is, int most) {
        JsonObject filter = new JsonObject();
        JsonArray kinds = new JsonArray(), all = new JsonArray();
        kinds.add(kind);
        is.forEach(all::add);
        filter.add("kinds", kinds);
        filter.add(tag, all);
        filter.addProperty("limit", most);
        return filter;
    }

    private JsonObject letters() {
        JsonObject filter = filter(LETTERS, "#p", List.of(ring.address()), 500);
        long now = System.currentTimeMillis();
        // Clocks can be wrong, so it always looks a little further back.
        filter.addProperty("since", (Math.max(now - KEPT, saved.last == 0 ? 0 : Math.min(saved.last, now)) - (saved.last == 0 ? 0 : 2 * DAY)) / 1000);
        return filter;
    }

    private final class Hears implements Link.Ear {
        @Override
        public void up(Link link) {
            boolean first = links.stream().noneMatch(one -> one != link && one.up());
            connected = true;
            pages.put(link, new Page());
            link.ask(IN, letters());
            ask(link);
            if (!asked.isEmpty()) {
                link.ask(WHO + question, filter(Claim.KIND, "#d", asked.keySet(), 200));
                for (UUID player : asked.values()) if (looks.containsKey(player)) looks.get(player).left.add(link);
            }
            if (link.asks(ROLL)) {
                if (tour != null && tour.left.contains(link)) tour.pages.put(link, new Page());
                link.ask(ROLL, rollFilter());
            }
            // Also what this relay was told right before the connection broke. It may never have heard it, and it doesn't mind hearing it twice.
            for (Flight flight : flights.values()) {
                flight.asked.add(link);
                link.publish(flight.event);
            }
            // A moment for the others to connect too.
            if (first) later(() -> List.copyOf(saved.out).forEach(Far.this::go), 1200);
        }

        @Override
        public void event(Link link, String question, Event event) {
            switch (question) {
                case IN, MORE -> {
                    Page page = pages.get(link);
                    if (page == null || event.kind() != LETTERS) return;
                    page.count++;
                    page.oldest = Math.min(page.oldest, event.time());
                    if (events.size() > 50_000) events.clear();
                    if (events.add(event.id())) letter(event);
                }
                case ME -> {
                    Claim claim = Claim.open(event, account.id(), account, System.currentTimeMillis());
                    Shown before = shown.get(link);
                    if (claim == null || before != null && claim.time() < before.claim.time()) return;
                    sent = Math.max(sent, event.time() * 1000);
                    shown.put(link, new Shown(claim, Claim.listed(event) != null));
                }
                case ROLL, REST -> listed(link, event);
                default -> {
                    UUID player = asked.get(event.tag("d"));
                    Claim claim = player == null ? null : Claim.open(event, player, account, System.currentTimeMillis());
                    if (claim != null) found(player, claim);
                }
            }
        }

        @Override
        public void all(Link link, String question) {
            switch (question) {
                case IN, MORE -> more(link, question);
                case ME -> show(link);
                case ROLL, REST -> turn(link);
                default -> {
                    if (!question.equals(WHO + Far.this.question)) return;
                    for (UUID player : asked.values()) {
                        Look look = looks.get(player);
                        if (look != null && look.left.remove(link) && look.left.isEmpty()) over(player);
                    }
                }
            }
        }

        @Override
        public void answer(Link link, String id, boolean taken, String why) {
            Flight flight = flights.get(id);
            if (flight == null) return;
            flight.asked.remove(link);
            if ((taken || why.startsWith("duplicate")) && !flight.taken) {
                flight.taken = true;
                saved.out.remove(flight.out);
                changed = true;
                state(flight.out.read, State.SENT);
            }
            if (!flight.asked.isEmpty()) return;
            flights.remove(id);
            if (!flight.taken) again(flight.out);
        }
    }

    /** Relays only hand over so many at once, the newest ones first. */
    private void more(Link link, String question) {
        Page page = pages.get(link);
        if (page == null) return;
        if (page.count < PAGE || page.turned++ >= PAGES) {
            link.forget(MORE);
            return;
        }
        JsonObject filter = letters();
        filter.addProperty("until", page.oldest - (page.turned > 1 ? 1 : 0));
        page.count = 0;
        link.ask(MORE, filter);
    }

    /** What it has about this player. */
    private void ask(Link link) {
        link.ask(ME, filter(Claim.KIND, "#d", List.of(Claim.address(account.id())), 20));
    }

    /** Puts this phone's keys where others look for them, unless they're there already. */
    private void show(Link link) {
        link.forget(ME);
        long now = System.currentTimeMillis();
        boolean list = listed;
        Shown there = shown.get(link);
        boolean own = there != null && Arrays.equals(there.claim.hand(), ring.hand().open());
        if (own && there.listed == list && there.claim.name().equals(account.name()) && now - there.claim.time() < SHOWN) return;
        // Nobody should stay in the list only because the account can't prove itself right now.
        if (!prove(now) && (mine = own ? there.claim : null) == null) return;
        try {
            if (myEvent == null || myListed != list || myClaim != mine) {
                // Relays only take it for a newer one if it's from another second.
                sent = Math.max(now, sent + 1000);
                myEvent = mine.event(ring, sent, CLAIMED, list);
                myClaim = mine;
                myListed = list;
            }
        } catch (GeneralSecurityException e) {
            return;
        }
        link.publish(myEvent);
        shown.put(link, new Shown(mine, list));
        saved.shown = now;
        changed = true;
    }

    /** Whether there's something new enough to say about this phone. */
    private boolean prove(long now) {
        if (mine != null && now - mine.time() < DAY && mine.name().equals(account.name())) return true;
        Account.Proof proof = account.proof();
        if (proof == null) return false;
        try {
            Claim made = Claim.make(ring, account.id(), account.name(), now, proof);
            if (made.real(account, now)) {
                mine = made;
                return true;
            }
            // Nobody would believe it, and that can only be the account.
            able = false;
        } catch (GeneralSecurityException ignored) {
            // Then there's nothing to say.
        }
        return false;
    }

    /** What this phone says about itself in this session, how that went out, and when. */
    private @Nullable Claim mine, myClaim;
    private @Nullable Event myEvent;
    private boolean myListed;
    private long sent;

    // ---------------------------------------------------------------- everybody with a phone

    private static JsonObject rollFilter() {
        return filter(Claim.KIND, "#t", List.of(Claim.LIST), 500);
    }

    /** Asks for all of it, unless it isn't old. Whoever is new comes in by themselves for a while after that. */
    private void roll() {
        if (!wanted || !ready || tour != null || links.stream().noneMatch(Link::up)) return;
        boolean asks = links.stream().anyMatch(link -> link.up() && link.asks(ROLL));
        if (asks && System.currentTimeMillis() - roll.read < READ) return;
        tour = new Tour();
        reads = true;
        read.clear();
        for (Link link : links) if (link.up()) {
            tour.pages.put(link, new Page());
            tour.left.add(link);
            link.ask(ROLL, rollFilter());
        }
    }

    private void listed(Link link, Event event) {
        Page page = tour == null ? null : tour.pages.get(link);
        if (page != null) {
            page.count++;
            page.oldest = Math.min(page.oldest, event.time());
        }
        UUID player = Claim.listed(event);
        if (player == null || player.equals(account.id())) return;
        // The same one from another relay.
        if (read.size() > 3 * PLAYERS) read.clear();
        if (!read.add(event.id())) return;
        long now = System.currentTimeMillis();
        Claim claim = Claim.open(event, player, account, now);
        if (claim == null || now - claim.time() > CLAIMED) return;
        Map<UUID, Entry> to = tour == null ? roll.players : tour.found;
        Entry there = to.get(player), known = roll.players.get(player);
        if (there != null && there.time >= claim.time() || there == null && to.size() >= PLAYERS) return;
        Entry one = new Entry();
        one.time = claim.time();
        // What Mojang has said counts more than what a phone says.
        one.name = known != null && known.named > 0 ? known.name : claim.name();
        one.named = known == null || !known.name.equals(claim.name()) ? 0 : known.named;
        if (one.named == 0) checked.remove(player);
        to.put(player, one);
        phones.add(player);
        if (tour == null) {
            rollChanged = true;
            roster();
        }
    }

    /** Relays only hand over so many at once here too. */
    private void turn(Link link) {
        Page page = tour == null ? null : tour.pages.get(link);
        if (page == null || !tour.left.contains(link)) return;
        if (page.count >= PAGE && page.turned++ < PAGES) {
            JsonObject filter = rollFilter();
            filter.addProperty("until", page.oldest - (page.turned > 1 ? 1 : 0));
            page.count = 0;
            link.ask(REST, filter);
            return;
        }
        link.forget(REST);
        tour.whole = true;
        tour.left.remove(link);
        if (tour.left.isEmpty()) toured();
    }

    /** That's all of it. Whoever wasn't in there anymore has left. */
    private void toured() {
        for (Link link : tour.left) link.forget(REST);
        if (tour.whole) {
            roll.players = tour.found;
            roll.read = System.currentTimeMillis();
            rollChanged = true;
            roster();
        }
        tour = null;
        reads = false;
    }

    /** For the game's own thread. */
    private void roster() {
        everybody = roll.players.entrySet().stream().filter(one -> !one.getKey().equals(account.id())).map(one -> new Listed(one.getKey(), one.getValue().name, one.getValue().named > 0)).toList();
    }

    // ---------------------------------------------------------------- finding somebody

    private boolean fresh(UUID player) {
        Known known = people.get(player);
        return known != null && known.read != null && System.currentTimeMillis() - known.asked < FRESH;
    }

    private @Nullable Claim claim(UUID player) {
        Known known = people.get(player);
        return known == null ? null : known.read;
    }

    private void look(UUID player, Runnable then) {
        Look look = looks.get(player);
        if (look != null) {
            look.then.add(then);
            return;
        }
        looks.put(player, look = new Look());
        look.then.add(then);
        // Also everybody who isn't known yet and has something waiting for them, so it's clear at once when they are.
        Map<String, UUID> all = new LinkedHashMap<>();
        for (UUID one : looks.keySet()) all.put(Claim.address(one), one);
        for (Out out : saved.out) for (UUID one : waiting(out)) if (claim(one) == null && all.size() < 100) all.put(Claim.address(one), one);
        asked = all;
        String before = WHO + question++;
        for (Link link : links) if (link.up()) {
            link.forget(before);
            link.ask(WHO + question, filter(Claim.KIND, "#d", asked.keySet(), 200));
            for (Look one : looks.values()) one.left.add(link);
        }
    }

    /** All relays have said what they know, or it took them too long. */
    private void over(UUID player) {
        Look look = looks.remove(player);
        if (look == null) return;
        if (connected) people.computeIfAbsent(player, one -> new Known()).asked = System.currentTimeMillis();
        peopleChanged = true;
        for (Runnable one : look.then) safely(one);
    }

    private void found(UUID player, Claim claim) {
        Known known = people.computeIfAbsent(player, one -> new Known());
        if (known.read != null && known.read.time() >= claim.time()) return;
        known.read = claim;
        known.claim = claim.json();
        known.hands.add(HexFormat.of().formatHex(claim.hand()));
        phones.add(player);
        peopleChanged = true;
        // Somebody has only got a phone now.
        if (!looks.containsKey(player)) for (Out out : List.copyOf(saved.out)) if (waiting(out).contains(player)) go(out);
    }

    // ---------------------------------------------------------------- sending

    private void state(Letter letter, State state) {
        if (letter.kind() == Letter.Kind.TEXT || letter.kind() == Letter.Kind.PARCEL || letter.kind() == Letter.Kind.REPORT) game.execute(() -> ear.state(letter.to(), letter.id(), state));
    }

    /** The same for everybody that a photo is for. */
    private void state(Out out, State state) {
        state(out.read, state);
        if (out.file != null) for (UUID one : out.also) state(to(out.read, one, out.read.parcel()), state);
    }

    private static Letter to(Letter letter, UUID to, Letter.@Nullable Parcel parcel) {
        return new Letter(letter.id(), letter.time(), letter.from(), to, letter.kind(), letter.text(), parcel, letter.about(), letter.ids(), letter.group(), letter.view(), letter.more());
    }

    private void put(Letter letter, @Nullable Path file) {
        put(letter, file, List.of());
    }

    private void put(Letter letter, @Nullable Path file, List<UUID> also) {
        Out out = new Out();
        out.also = also;
        out.read = letter;
        out.letter = letter.json();
        out.file = file == null ? null : file.toString();
        saved.out.add(out);
        while (saved.out.size() > WAITING) lost(saved.out.getFirst());
        changed = true;
        go(out);
    }

    /** Everybody it's for. */
    private static List<UUID> waiting(Out out) {
        List<UUID> all = new ArrayList<>(out.file == null ? List.of() : out.also);
        all.addFirst(out.read.to());
        return all;
    }

    /** Whoever in a group already has a phone doesn't wait for a photo until the others have one. */
    private void turn(Out out) {
        if (out.file == null || claim(out.read.to()) != null) return;
        for (UUID one : out.also) if (claim(one) != null) {
            List<UUID> rest = new ArrayList<>(out.also);
            rest.set(rest.indexOf(one), out.read.to());
            out.also = rest;
            out.read = to(out.read, one, out.read.parcel());
            out.letter = out.read.json();
            return;
        }
    }

    /** Brings it as far as it can get right now. */
    private void go(Out out) {
        if (out.busy || !saved.out.contains(out)) return;
        turn(out);
        if (!ready || links.stream().noneMatch(Link::up)) {
            state(out, State.WAITING);
            return;
        }
        UUID to = out.read.to();
        if (fresh(to)) {
            post(out);
            return;
        }
        out.busy = true;
        look(to, () -> {
            out.busy = false;
            if (claim(to) != null) post(out);
            else if (note(out)) saved.out.remove(out);
            else state(out, State.WAITING);
        });
    }

    /** Whether it's only for the other phone, and not worth waiting for. */
    private static boolean note(Out out) {
        return switch (out.read.kind()) {
            case ARRIVED, READ, TAKEN -> true;
            default -> false;
        };
    }

    private void post(Out out) {
        Claim to = claim(out.read.to());
        if (to == null || out.busy || !ready) return;
        if (out.file != null) {
            bring(out);
            return;
        }
        try {
            Event event = event(out.read, to, KEPT);
            Flight flight = new Flight(out, event);
            for (Link link : links) if (link.up() && flight.asked.add(link)) link.publish(event);
            if (flight.asked.isEmpty()) {
                state(out.read, State.WAITING);
                return;
            }
            out.busy = true;
            flights.put(event.id(), flight);
            state(out.read, State.SENDING);
        } catch (GeneralSecurityException e) {
            lost(out);
        }
    }

    /** Signed with a key that's never used again, so nobody can see that two letters are from the same phone. */
    private Event event(Letter letter, Claim to, long kept) throws GeneralSecurityException {
        long now = System.currentTimeMillis() / 1000;
        return Event.of(Curve.secret(), now, LETTERS, List.of(List.of("p", to.inbox()), List.of("expiration", String.valueOf(now + kept / 1000))), letter.close(ring, to));
    }

    /** First the photo, and then the letter that says where it is. */
    private void bring(Out out) {
        Depot to = depot;
        if (to == null) return;
        out.busy = true;
        state(out, State.SENDING);
        String id = out.read.id();
        parts.put(id, 0F);
        Path file = Path.of(out.file);
        carry(() -> {
            Letter.Parcel parcel = null;
            byte[] secret = Curve.secret();
            boolean gone = false;
            try {
                byte[] key = new byte[32], nonce = new byte[12];
                Curve.RANDOM.nextBytes(key);
                Curve.RANDOM.nextBytes(nonce);
                gone = !Files.isRegularFile(file) || Files.size(file) > Depot.MOST - 16;
                byte[] closed = gone ? null : Seal.file(Cipher.ENCRYPT_MODE, key, nonce, Files.readAllBytes(file));
                if (closed != null) {
                    String hash = HexFormat.of().formatHex(Curve.sha().digest(closed));
                    Letter.Parcel plan = out.read.parcel();
                    parcel = new Letter.Parcel(plan.sort(), to.bring(closed, hash, secret, part -> parts.put(id, part)), key, nonce, hash, closed.length, plan.wide(), plan.high(), plan.seconds(), plan.look());
                }
            } catch (IOException | GeneralSecurityException | RuntimeException ignored) {
                // It's tried again.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            Letter.Parcel there = parcel;
            boolean never = gone;
            run(() -> brought(out, there, secret, never));
        });
    }

    private void brought(Out out, Letter.@Nullable Parcel parcel, byte[] secret, boolean never) {
        out.busy = false;
        if (parcel != null) {
            Left left = new Left();
            left.id = out.read.id();
            left.to = out.read.to();
            left.also = out.also;
            left.hash = parcel.hash();
            left.places = parcel.places();
            left.secret = HexFormat.of().formatHex(secret);
            left.time = System.currentTimeMillis();
            saved.left.add(left);
            changed = true;
            if (!saved.out.contains(out)) {
                // Somebody has thought better of it in the meantime.
                take(left);
                return;
            }
            out.read = to(out.read, out.read.to(), parcel);
            out.letter = out.read.json();
            out.file = null;
            parts.remove(out.read.id());
            post(out);
            for (UUID one : out.also) put(to(out.read, one, parcel), null);
        } else if (never) lost(out);
        else again(out);
    }

    private void again(Out out) {
        out.busy = false;
        if (!saved.out.contains(out)) return;
        if (++out.tries >= TRIES) lost(out);
        else later(() -> go(out), 4000L * out.tries * out.tries);
    }

    private void lost(Out out) {
        saved.out.remove(out);
        changed = true;
        parts.remove(out.read.id());
        state(out, State.LOST);
    }

    private void take(Left left) {
        saved.left.remove(left);
        changed = true;
        Depot from = depot;
        if (from != null) carry(() -> {
            try {
                from.remove(left.places, left.hash, HexFormat.of().parseHex(left.secret));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    // ---------------------------------------------------------------- receiving

    private void letter(Event event) {
        Letter.Opened opened = Letter.open(event.content(), ring, account.id());
        if (opened == null) return;
        Letter letter = opened.letter();
        UUID from = letter.from();
        long now = System.currentTimeMillis();
        // The same one again, or one that somebody has kept to send it another time.
        if (letter.time() > now + DAY || letter.time() < now - KEPT - DAY || saved.seen.containsKey(letter.id())) return;
        if (from.equals(account.id()) || friends.blocked().contains(from)) return;
        Claim claim = claim(from);
        if (claim != null && opened.by(claim, ring)) {
            accept(letter, claim);
            return;
        }
        // Whoever that is may have another phone now. But it can also be somebody else, so it's not asked again and again.
        Known known = people.get(from);
        if (!looks.containsKey(from) && known != null && now - known.asked < MINUTE) return;
        if (!friends.knows(from) && counts.getOrDefault(NOBODY, 0) >= NOBODIES) return;
        if (!friends.knows(from)) counts.merge(NOBODY, 1, Integer::sum);
        look(from, () -> {
            Claim now2 = claim(from);
            if (now2 != null && opened.by(now2, ring)) accept(letter, now2);
        });
    }

    /** Counts everybody together who isn't known at all. */
    private static final UUID NOBODY = new UUID(0, 0);
    /** What a phone says with a note to somebody who's no contact, but in a group with its player. */
    private static final String FELLOW = "fellow";

    private void accept(Letter letter, Claim claim) {
        UUID from = letter.from();
        boolean friend = friends.all().contains(from), knows = friends.knows(from);
        if (saved.seen.containsKey(letter.id()) || counts.merge(from, 1, Integer::sum) > (knows ? FRIENDS : STRANGERS)) return;
        saved.seen.put(letter.id(), letter.time());
        changed = true;
        Known known = people.get(from);
        // Somebody in a group with this player doesn't have to know them.
        if (known != null && !known.friend && letter.group() == null && letter.kind() != Letter.Kind.CALL && letter.kind() != Letter.Kind.REPORT && (letter.kind() == Letter.Kind.TEXT || !letter.text().equals(FELLOW))) {
            known.friend = peopleChanged = true;
            both.add(from);
        }
        switch (letter.kind()) {
            case ARRIVED, READ -> {
                State state = letter.kind() == Letter.Kind.READ ? State.READ : State.ARRIVED;
                game.execute(() -> letter.ids().forEach(id -> ear.state(from, id, state)));
            }
            case TAKEN -> {
                for (Left left : List.copyOf(saved.left)) if (letter.ids().contains(left.id)) {
                    if (left.also.contains(from)) left.also = left.also.stream().filter(one -> !one.equals(from)).toList();
                    else if (from.equals(left.to) && !left.also.isEmpty()) {
                        left.to = left.also.getFirst();
                        left.also = List.copyOf(left.also.subList(1, left.also.size()));
                    } else if (from.equals(left.to)) take(left);
                }
            }
            case CALL -> {
                if (knows) game.execute(() -> ear.letter(letter, null, friend));
                else name(from, name -> ear.letter(letter, name, false));
            }
            default -> {
                if (friend) {
                    if (!letter.kind().quiet()) note(from, Letter.Kind.ARRIVED, List.of(letter.id()));
                    game.execute(() -> ear.letter(letter, null, true));
                    return;
                }
                if (knows && letter.group() != null && !letter.kind().quiet()) note(from, Letter.Kind.ARRIVED, List.of(letter.id()));
                // The keys prove which account it is, but not what it's called.
                name(from, name -> ear.letter(letter, name, false));
            }
        }
    }

    /** Collects what somebody should be told, so it's one letter for many of theirs. */
    private void note(UUID to, Letter.Kind kind, List<String> ids) {
        notes.computeIfAbsent(to, one -> new EnumMap<>(Letter.Kind.class)).computeIfAbsent(kind, one -> new LinkedHashSet<>()).addAll(ids);
    }

    private void answer() {
        if (notes.isEmpty()) return;
        Map<UUID, Map<Letter.Kind, Set<String>>> all = new HashMap<>(notes);
        notes.clear();
        all.forEach((to, kinds) -> {
            // Whoever has read something also has it.
            if (kinds.containsKey(Letter.Kind.READ) && kinds.containsKey(Letter.Kind.ARRIVED)) kinds.get(Letter.Kind.ARRIVED).removeAll(kinds.get(Letter.Kind.READ));
            kinds.forEach((kind, ids) -> {
                List<String> left = new ArrayList<>(ids);
                for (int i = 0; i < left.size(); i += Letter.IDS) put(letter(to, kind, friends.all().contains(to) ? "" : FELLOW, null, null, List.copyOf(left.subList(i, Math.min(left.size(), i + Letter.IDS)))), null);
            });
        });
    }
}
