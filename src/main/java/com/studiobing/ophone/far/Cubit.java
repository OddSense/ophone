package com.studiobing.ophone.far;

import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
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
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.stream.Stream;

import javax.crypto.Cipher;

/**
 * Brings what everybody posts in Cubit to this phone, and what this player posts to everybody. It uses the same public relays and places for files as
 * messages do, see {@link Far}, but with a key of its own, as everything in here is public.
 * <p>
 * It only hands over what it has checked: that it's signed, by a key that belongs to a real account, and that nobody else could have made it. Everything
 * happens on threads of its own.
 */
public final class Cubit {
    /** The account whose word counts when something was reported. */
    public static final UUID ODDSENSE = UUID.fromString("92c46e7f-b5b4-4895-af9d-65b346927984");

    /** Always on the game's own thread. */
    public interface Ear {
        /** @param name what Mojang says they're called, or what they say themselves until that's known */
        void member(Pass pass, String name);

        void bits(List<Bit> bits);

        /** @param id what the post is called now, or null if it couldn't be posted */
        void posted(String ticket, @Nullable String id);

        /** What's said around the lives that this phone is in, in the order it comes. */
        default void airs(List<Air> airs) {
        }
    }

    /** What's to be posted. */
    public record Draft(String ticket, Path small, Path large, Letter.Parcel.Sort sort, int smallWide, int smallHigh, int wide, int high, int seconds, byte[] look, String text, List<Bit.Tag> tags) {
    }

    // ---------------------------------------------------------------- what's remembered

    private static final class Keys {
        String secret = "";
    }

    /** Something of this player's own, and what takes its files away again. */
    private static final class Mine {
        @Nullable JsonObject event;
        /** What makes its id, for a post. */
        String nonce = "";
        Map<String, String> files = new HashMap<>();
        transient @Nullable Event read;
    }

    private static final class Saved {
        /** By where they are on a relay. */
        Map<String, Mine> mine = new LinkedHashMap<>();
        String bio = "";
        /** Pieces of a live that are still at some place, and what takes them away. */
        Map<String, String> left = new LinkedHashMap<>();
    }

    private static final class Seen {
        List<JsonObject> events = new ArrayList<>();
        /** What Mojang has said that players are called, and when. */
        Map<UUID, String> names = new HashMap<>();
        Map<UUID, Long> asked = new HashMap<>();
    }

    /** Something that relays were asked. */
    private static final class Question {
        final JsonObject filter;
        final boolean stays;
        final Set<Link> left = new HashSet<>();
        final long since = System.currentTimeMillis();
        /** How many each relay has handed over, and the oldest one of them. */
        final Map<Link, long[]> pages = new HashMap<>();
        @Nullable Runnable then, first;

        Question(JsonObject filter, boolean stays, @Nullable Runnable then) {
            this.filter = filter;
            this.stays = stays;
            this.then = then;
        }
    }

    /** A post that relays haven't answered yet. */
    private record Flight(String ticket, String place, Set<Link> asked, long since) {
    }

    private static final long DAY = TimeUnit.DAYS.toMillis(1), NAMED = 7 * DAY, SKEW = 600, FILES = 400L << 20;
    private static final int PATIENCE = 6000, HELD = 4000, KEPT = 700, OWN = 300;
    private static final String BOSS = "boss", RULES = "rules", ME = "me", MINE = "mine", LIKES = "likes", TALK = "talk", REPORTS = "reports", LIVE = "live", LIVES = "lives", AIR = "air";

    private final Account account;
    private final Far.Shelf shelf, ways;
    private final Path folder;
    private final Ear ear;
    private final Executor game;
    private final UUID boss;
    private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor(thread("oPhone Cubit"));
    private final ExecutorService carry = Executors.newSingleThreadExecutor(thread("oPhone Cubit posts")), names = Executors.newSingleThreadExecutor(thread("oPhone Cubit names"));
    private final ExecutorService bring = Executors.newFixedThreadPool(4, thread("oPhone Cubit pictures"));

    /** What the game's own thread sees of it. */
    private volatile boolean wanted, able = true, connected;
    private volatile String key = "";
    private final Map<String, Float> parts = new ConcurrentHashMap<>();
    private volatile @Nullable Depot depot;

    private byte @Nullable [] secret;
    private Saved saved = new Saved();
    private Seen seen = new Seen();
    private boolean ready, changed, seenChanged;
    private @Nullable HttpClient http;
    private final List<Link> links = new ArrayList<>();
    private final Map<String, Question> questions = new LinkedHashMap<>();
    private final Map<String, Flight> flights = new HashMap<>();
    private int number, ticks;
    private long started;

    private final Map<String, Pass> passes = new HashMap<>();
    /** Events from keys that nobody knows yet, and keys that belong to nobody, since when. */
    private final Map<String, List<Event>> held = new LinkedHashMap<>();
    private final Map<String, Long> nobody = new HashMap<>();
    private final Set<String> ids = new HashSet<>();
    /** The newest of everything, by key and place, to have something to show before anything's connected. */
    private final Map<String, Event> newest = new LinkedHashMap<>();
    private List<Bit> out = new ArrayList<>();
    private List<Air> airs = new ArrayList<>();
    /** This player's own live, one that's over but not gone yet, and one that's being watched. */
    private @Nullable Cast cast, past;
    private @Nullable Tune tune;
    private long ended, said;
    /** How much each key has said around a live lately, as anybody can say anything. */
    private final Map<String, long[]> talks = new HashMap<>();
    private volatile boolean casts = true;
    /** What each relay has of this player, and how new. */
    private final Map<Link, Map<String, Long>> has = new HashMap<>();

    private static java.util.concurrent.ThreadFactory thread(String name) {
        return task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        };
    }

    /**
     * @param ways where the list of relays is
     * @param folder for the files of this player's own posts, which public places don't keep forever
     * @param boss see {@link #ODDSENSE}
     */
    public Cubit(Account account, Far.Shelf shelf, Far.Shelf ways, Path folder, Ear ear, Executor game, UUID boss) {
        this.account = account;
        this.shelf = shelf;
        this.ways = ways;
        this.folder = folder;
        this.ear = ear;
        this.game = game;
        this.boss = boss;
    }

    // ---------------------------------------------------------------- from the game's own thread

    /** Whether it should be connected. Can be said again and again. */
    public void on(boolean on) {
        if (on == wanted) return;
        wanted = on;
        run(on ? this::start : this::stop);
    }

    /** Whether this account can prove who it is. Everybody can look, but only then there's something to say. */
    public boolean able() {
        return able && account.able();
    }

    public boolean connected() {
        return connected;
    }

    public UUID me() {
        return account.id();
    }

    /** Whether this player decides about what was reported. */
    public boolean decides() {
        return account.id().equals(boss);
    }

    /** What everything of this phone is signed with, or nothing as long as that isn't known. */
    public String key() {
        return key;
    }

    /** How much of a post or a picture is on its way, from 0 to 1, or -1. */
    public float part(String what) {
        return parts.getOrDefault(what, -1F);
    }

    /** The next ones that are older than that. @param done gets where to go on from there, or 0 if there are no more */
    public void older(long before, LongConsumer done) {
        run(() -> page(with(filter(PAGE), "#t", List.of(Bit.tag(Bit.Kind.POST))), before, done));
    }

    private static final int PAGE = 60;

    private void page(JsonObject filter, long before, LongConsumer done) {
        filter.addProperty("until", before / 1000);
        Question[] question = {null};
        long[] next = {0};
        // Relays that had enough have more, and nothing of theirs should be missed.
        question[0] = once(filter, () -> done.accept(next[0]), () -> {
            for (long[] one : question[0].pages.values()) if (one[0] >= PAGE - 10) next[0] = Math.max(next[0], one[1] * 1000 - 1);
        });
    }

    /** Only what these players have posted. */
    public void of(Collection<UUID> players, long before, LongConsumer done) {
        List<String> all = players.stream().limit(200).map(Bit::address).toList();
        run(() -> page(with(with(filter(PAGE), "#t", List.of(Bit.tag(Bit.Kind.POST))), "#p", all), before, done));
    }

    public void one(String id, Runnable done) {
        run(() -> once(with(with(filter(5), "#t", List.of(Bit.tag(Bit.Kind.POST))), "#d", List.of(id)), done));
    }

    /** Who follows them, and whom they follow. */
    public void follows(UUID player, Runnable done) {
        run(() -> {
            List<String> tag = List.of(Bit.tag(Bit.Kind.FOLLOW)), keys = passes.values().stream().filter(pass -> pass.player().equals(player)).map(Pass::key).toList();
            once(with(with(filter(500), "#t", tag), "#p", List.of(Bit.address(player))), done);
            if (!keys.isEmpty()) once(with(with(filter(500), "#t", tag), "authors", keys), () -> {
            });
        });
    }

    /** Players whose names start like that. */
    public void find(String start, Runnable done) {
        if (Pass.searchable(start)) run(() -> once(with(filter(40), "#t", List.of(Pass.start(start))), done));
        else done.run();
    }

    /** Somebody that this phone has only heard of. */
    public void who(UUID player, Runnable done) {
        run(() -> once(with(with(filter(10), "#t", List.of(Bit.tag(Bit.Kind.MEMBER))), "#p", List.of(Bit.address(player))), done));
    }

    /** What everybody says about these posts and comments, now and as long as nobody asks about others. */
    public void about(Collection<String> ids) {
        List<String> all = ids.stream().limit(100).toList();
        run(() -> {
            if (all.isEmpty()) {
                forget(LIKES);
                forget(TALK);
                return;
            }
            ask(LIKES, with(with(filter(500), "#t", List.of(Bit.tag(Bit.Kind.LIKE))), "#e", all), true, null);
            ask(TALK, with(with(filter(500), "#t", List.of(Bit.tag(Bit.Kind.COMMENT), Bit.tag(Bit.Kind.REPORT))), "#e", all), true, null);
        });
    }

    // ---------------------------------------------------------------- lives

    /** How often a live says that it's still going on, and after how long without that it isn't, in milliseconds. */
    public static final int BEAT = 30_000, DEAD = 95_000;

    /** What a live with that nonce is called. Only once {@link #key} is known. */
    public String live(String nonce) {
        return Bit.id(Bit.Kind.LIVE, key, nonce);
    }

    /** From now on this player is live, and everybody can know. */
    public void go(String nonce, String title) {
        run(() -> {
            Depot to = depot;
            if (to == null || !introduced()) return;
            if (cast != null) end();
            quiet();
            long now = System.currentTimeMillis();
            cast = new Cast(live(nonce), to, new Cast.Way() {
                @Override
                public void tell(Air.What what, String live, Air.State state) {
                    air(what, live, "", 0, state);
                }

                @Override
                public void run(Runnable what) {
                    Cubit.this.run(what);
                }

                @Override
                public void left(String address, @Nullable String with) {
                    if (with == null) saved.left.remove(address);
                    else saved.left.put(address, with);
                    changed = true;
                }
            });
            casts = true;
            began = now;
            called = title;
            named = nonce;
            said = now;
            // The other way around, whoever's very quick wouldn't be heard.
            listen(cast.id);
            publish(Bit.Kind.LIVE, nonce, "", account.id(), now, true, title, null, Map.of());
        });
    }

    private long began;
    private String called = "", named = "";

    /** The next seconds of it. */
    public void cast(int number, int milliseconds, byte[] what) {
        run(() -> {
            if (cast != null) cast.bring(number, milliseconds, what);
        });
    }

    /** What everybody who watches should know. */
    public void set(int watching, long hearts, boolean paused, List<UUID> away) {
        run(() -> {
            if (cast != null) cast.set(watching, hearts, paused, away);
        });
    }

    /** Whether this player's live gets to anybody. */
    public boolean casts() {
        return casts && connected;
    }

    public void over() {
        run(this::end);
    }

    private void end() {
        if (cast == null) return;
        cast.end();
        if (past != null) past.cut();
        past = cast;
        ended = System.currentTimeMillis();
        cast = null;
        forget(AIR);
        publish(Bit.Kind.LIVE, named, "", account.id(), began, false, "", null, Map.of());
    }

    /** Watches somebody's live from now on, and no other one. */
    public void tune(Bit live, Consumer<byte[]> pieces) {
        run(() -> {
            Depot from = depot;
            quiet();
            if (from == null || cast != null) return;
            tune = new Tune(live.id(), live.key(), from, (number, what) -> pieces.accept(what));
            listen(live.id());
            introduced();
            air(Air.What.HERE, live.id(), "", 0, null);
        });
    }

    /** Doesn't watch anymore. */
    public void leave() {
        run(() -> {
            if (tune != null) air(Air.What.LEFT, tune.id, "", 0, null);
            quiet();
        });
    }

    private void quiet() {
        if (tune == null) return;
        tune.close();
        tune = null;
        if (cast == null) forget(AIR);
    }

    private void listen(String live) {
        talks.clear();
        ask(AIR, with(airFilter(), "#e", List.of(live)), true, null);
    }

    private static JsonObject airFilter() {
        JsonObject filter = filter(20);
        JsonArray kinds = new JsonArray();
        kinds.add(Air.KIND);
        filter.add("kinds", kinds);
        return filter;
    }

    /** Says something in a live: that somebody's still there, with some hearts, or a comment. */
    public void air(Air.What what, String live, String text, int hearts) {
        run(() -> air(what, live, text, hearts, null));
    }

    private void air(Air.What what, String live, String text, int hearts, Air.@Nullable State state) {
        // Whoever can't say who they are can still watch.
        if (!ready || !introduced()) return;
        try {
            Event event = Air.event(secret, what, live, text, hearts, state);
            for (Link link : links) if (link.up()) link.publish(event);
        } catch (GeneralSecurityException e) {
            LoggerFactory.getLogger("oPhone").warn("oPhone couldn't say something in a live: {}", e.getClass().getSimpleName());
        }
    }

    /** The first ones at once, and then only as fast as somebody could. */
    private boolean fair(String from) {
        long now = System.currentTimeMillis();
        if (talks.size() > 5000) talks.clear();
        long[] one = talks.computeIfAbsent(from, key -> new long[]{8000, now});
        one[0] = Math.min(8000, one[0] + now - one[1]);
        one[1] = now;
        if (one[0] < 700) return false;
        one[0] -= 700;
        return true;
    }

    private void air(Event event, Pass pass) {
        String live = event.tag("e");
        boolean own = cast != null && cast.id.equals(live), other = tune != null && tune.id.equals(live);
        if (!own && !other || !event.real()) return;
        Air air = Air.read(event, pass.player());
        if (air == null) return;
        if (air.what() == Air.What.STATE) {
            if (!other || !air.key().equals(tune.key)) return;
            tune.hear(air.state());
        } else if (own) cast.greet(air.key(), air.what() != Air.What.LEFT);
        airs.add(air);
    }

    private void lives() {
        long now = System.currentTimeMillis();
        if (past != null && past.tidy(ended)) past = null;
        if (cast == null) return;
        cast.tick();
        casts = cast.works();
        if (now - said < BEAT) return;
        said = now;
        publish(Bit.Kind.LIVE, named, "", account.id(), began, true, called, null, Map.of());
    }

    /** What a crash has left behind. */
    private void sweep() {
        Mine live = saved.mine.get("live");
        Bit bit = live == null || live.read == null ? null : Bit.read(live.read, account.id());
        if (bit != null && bit.on() && cast == null) publish(Bit.Kind.LIVE, live.nonce, "", account.id(), bit.time(), false, "", null, Map.of());
        Depot from = depot;
        if (from == null || cast != null || past != null) return;
        saved.left.forEach((address, with) -> carry(() -> {
            from.remove(List.of(address), address.substring(address.lastIndexOf('/') + 1), HexFormat.of().parseHex(with));
            run(() -> {
                saved.left.remove(address);
                changed = true;
            });
        }));
    }

    /** What this player says about themselves. */
    public void bio(String text) {
        run(() -> {
            prepare();
            saved.bio = text;
            changed = true;
            if (ready) introduce(true);
        });
    }

    /** A like, a follow, a report or a rule, or that it's taken back. @param whose who should hear about it */
    public void say(Bit.Kind kind, String about, @Nullable UUID whose, boolean on, String text) {
        run(() -> publish(kind, "", about, whose, System.currentTimeMillis(), on, text, null, Map.of()));
    }

    public void comment(String post, UUID whose, String text) {
        run(() -> publish(Bit.Kind.COMMENT, Letter.newId(), post, whose, System.currentTimeMillis(), true, text, null, Map.of()));
    }

    /** Takes a post or a comment of this phone away again, as far as that's possible in public. */
    public void remove(Bit bit) {
        run(() -> {
            prepare();
            Mine mine = saved.mine.get(bit.id());
            if (mine == null) return;
            Map<String, String> files = mine.files;
            publish(bit.kind(), mine.nonce, bit.about(), bit.kind() == Bit.Kind.POST ? account.id() : null, bit.time(), false, "", null, Map.of());
            Depot from = depot;
            if (from != null && bit.shot() != null) for (Letter.Parcel one : List.of(bit.shot().small(), bit.shot().large())) {
                String with = files.get(one.hash());
                if (with != null) carry(() -> from.remove(one.places(), one.hash(), HexFormat.of().parseHex(with)));
                carry(() -> Files.deleteIfExists(folder.resolve(one.hash())));
            }
        });
    }

    /** Brings a picture or a video here. Says whether it's there on the game's own thread. */
    public void fetch(Letter.Parcel parcel, Path to, Consumer<Boolean> done) {
        if (parts.putIfAbsent(parcel.hash(), 0F) != null) return;
        try {
            bring.execute(() -> {
                boolean there = false;
                try {
                    Depot from = depot;
                    byte[] closed;
                    Path own = folder.resolve(parcel.hash());
                    if (Files.isRegularFile(own) && Files.size(own) == parcel.size()) closed = Files.readAllBytes(own);
                    else if (from == null) throw new IOException("Not connected");
                    else closed = from.fetch(parcel.places(), parcel.hash(), parcel.size(), part -> parts.put(parcel.hash(), part));
                    write(to, Seal.file(Cipher.DECRYPT_MODE, parcel.key(), parcel.nonce(), closed));
                    there = true;
                } catch (IOException | GeneralSecurityException | RuntimeException ignored) {
                    // It can be tried again.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                parts.remove(parcel.hash());
                boolean fine = there;
                game.execute(() -> done.accept(fine));
            });
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    private static void write(Path to, byte[] what) throws IOException {
        Files.createDirectories(to.getParent());
        Path next = to.resolveSibling(to.getFileName() + ".new");
        Files.write(next, what);
        Files.move(next, to, StandardCopyOption.REPLACE_EXISTING);
    }

    /** First its files, and then the post that says where they are. */
    public void post(Draft draft) {
        parts.put(draft.ticket(), 0F);
        run(() -> {
            prepare();
            Depot to = depot;
            if (to == null || !connected || !introduced()) {
                posted(draft.ticket(), null);
                return;
            }
            carry(() -> {
                Map<String, String> files = new HashMap<>();
                Bit.Shot shot = null;
                try {
                    // The large one is nearly all of it.
                    Letter.Parcel small = parcel(to, draft.small(), Letter.Parcel.Sort.PHOTO, draft.smallWide(), draft.smallHigh(), 0, draft.look(), files, part -> parts.put(draft.ticket(), 0.08F * part));
                    Letter.Parcel large = parcel(to, draft.large(), draft.sort(), draft.wide(), draft.high(), draft.seconds(), new byte[0], files, part -> parts.put(draft.ticket(), 0.08F + 0.92F * part));
                    shot = new Bit.Shot(small, large, draft.tags());
                } catch (IOException | GeneralSecurityException | RuntimeException e) {
                    LoggerFactory.getLogger("oPhone").warn("oPhone couldn't upload a post: {}", e.getClass().getSimpleName());
                }
                Bit.Shot there = shot;
                run(() -> {
                    if (there == null || !ready) {
                        posted(draft.ticket(), null);
                        return;
                    }
                    String nonce = Letter.newId();
                    Event event = publish(Bit.Kind.POST, nonce, "", account.id(), System.currentTimeMillis(), true, draft.text(), there, files);
                    Set<Link> asked = new HashSet<>(links.stream().filter(Link::up).toList());
                    if (event == null || asked.isEmpty()) posted(draft.ticket(), null);
                    else flights.put(event.id(), new Flight(draft.ticket(), event.tag("d"), asked, System.currentTimeMillis()));
                });
            });
        });
    }

    private Letter.Parcel parcel(Depot to, Path file, Letter.Parcel.Sort sort, int wide, int high, int seconds, byte[] look, Map<String, String> files, Depot.Progress progress) throws IOException, GeneralSecurityException, InterruptedException {
        if (Files.size(file) > Depot.MOST - 16) throw new IOException("Too large");
        byte[] key = new byte[32], nonce = new byte[12], with = Curve.secret();
        Curve.RANDOM.nextBytes(key);
        Curve.RANDOM.nextBytes(nonce);
        byte[] closed = Seal.file(Cipher.ENCRYPT_MODE, key, nonce, Files.readAllBytes(file));
        String hash = HexFormat.of().formatHex(Curve.sha().digest(closed));
        List<String> places = null;
        for (int i = 0; places == null; i++) {
            try {
                places = to.bring(closed, hash, with, progress);
            } catch (IOException e) {
                if (i == 2) throw e;
                Thread.sleep(1500L * (i + 1));
            }
        }
        write(folder.resolve(hash), closed);
        files.put(hash, HexFormat.of().formatHex(with));
        return new Letter.Parcel(sort, places, key, nonce, hash, closed.length, wide, high, seconds, look);
    }

    private void posted(String ticket, @Nullable String id) {
        parts.remove(ticket);
        game.execute(() -> ear.posted(ticket, id));
    }

    /** The game closes, which nothing in here may hold up for long. */
    public void close() {
        wanted = false;
        run(this::stop);
        work.shutdown();
        carry.shutdownNow();
        names.shutdownNow();
        bring.shutdownNow();
        try {
            if (!work.awaitTermination(400, TimeUnit.MILLISECONDS)) work.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------------------------------------------------------------- threads

    private interface Job {
        void run() throws IOException, InterruptedException;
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

    private void carry(Job what) {
        try {
            carry.execute(() -> safely(() -> {
                try {
                    what.run();
                } catch (IOException ignored) {
                    // Nothing that anybody has to know.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    private static void safely(Runnable what) {
        try {
            what.run();
        } catch (RuntimeException e) {
            LoggerFactory.getLogger("oPhone").warn("oPhone had a problem with Cubit: {} at {}", e.getClass().getSimpleName(), e.getStackTrace().length == 0 ? "?" : e.getStackTrace()[0]);
        }
    }

    // ---------------------------------------------------------------- starting and stopping

    /** Reads what's remembered, once. */
    private void prepare() {
        if (secret != null) return;
        try {
            Keys keys = shelf.read("keys", Keys.class);
            byte[] before = keys == null ? null : HexFormat.of().parseHex(keys.secret);
            if (before != null) key = HexFormat.of().formatHex(Curve.open(before));
            secret = before;
        } catch (RuntimeException ignored) {
            // Then it gets a new one.
        }
        if (secret == null) {
            secret = Curve.secret();
            key = HexFormat.of().formatHex(Curve.open(secret));
            Keys keys = new Keys();
            keys.secret = HexFormat.of().formatHex(secret);
            shelf.write("keys", keys);
        }
        Saved before = shelf.read("mine", Saved.class);
        if (before != null && before.mine != null) saved = before;
        if (saved.bio == null) saved.bio = "";
        if (saved.left == null) saved.left = new LinkedHashMap<>();
        saved.mine.values().removeIf(mine -> mine == null || mine.event == null || mine.files == null || mine.nonce == null || (mine.read = Event.read(mine.event)) == null || !mine.read.from().equals(key));
        Seen known = shelf.read("seen", Seen.class);
        if (known != null && known.events != null && known.names != null && known.asked != null) seen = known;
        List<Event> events = new ArrayList<>();
        for (JsonObject one : seen.events) {
            Event event = one == null ? null : Event.read(one);
            if (event != null) events.add(event);
        }
        seen.events = new ArrayList<>();
        for (Mine mine : saved.mine.values()) events.add(mine.read);
        // Everybody has to be known before what they've done. All of it has been checked when it came in.
        for (Event event : events) if (Bit.kind(event) == Bit.Kind.MEMBER) hear(event, true);
        for (Event event : events) if (Bit.kind(event) != Bit.Kind.MEMBER) hear(event, true);
        held.clear();
        hand();
    }

    private void start() {
        if (!wanted || ready) return;
        prepare();
        Far.Ways all = ways.read("ways", Far.Ways.class);
        if (all == null) ways.write("ways", all = new Far.Ways());
        all = all.mended();
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();
        depot = new Depot(http, all.places);
        ready = true;
        started = System.currentTimeMillis();
        ticks = 0;
        // What's on its way in from now on. Older ones are only asked for when somebody looks.
        JsonObject live = with(filter(60), "#t", List.of(Bit.tag(Bit.Kind.POST)));
        ask(LIVE, live, true, null);
        ask(BOSS, with(with(filter(20), "#t", List.of(Bit.tag(Bit.Kind.MEMBER))), "#p", List.of(Bit.address(boss))), true, null);
        JsonObject me = with(with(filter(300), "#t", List.of(Bit.tag(Bit.Kind.LIKE), Bit.tag(Bit.Kind.COMMENT), Bit.tag(Bit.Kind.FOLLOW))), "#p", List.of(Bit.address(account.id())));
        me.addProperty("since", (started - 60 * DAY) / 1000);
        ask(ME, me, true, null);
        ask(MINE, with(filter(500), "authors", List.of(key)), true, null);
        JsonObject lives = with(filter(200), "#t", List.of(Bit.tag(Bit.Kind.LIVE)));
        lives.addProperty("since", (started - 2 * DEAD) / 1000);
        ask(LIVES, lives, true, null);
        if (decides()) ask(REPORTS, with(filter(300), "#t", List.of(Bit.tag(Bit.Kind.REPORT))), true, null);
        rules();
        Hears hears = new Hears();
        for (String relay : all.relays) links.add(new Link(relay, http, work, hears, secret));
        links.forEach(Link::open);
        int mine = ++number;
        tick(mine);
    }

    private void stop() {
        end();
        quiet();
        if (past != null) past.cut();
        past = null;
        number++;
        links.forEach(Link::close);
        links.clear();
        ready = connected = false;
        questions.clear();
        flights.values().forEach(flight -> posted(flight.ticket, null));
        flights.clear();
        has.clear();
        if (http != null) http.shutdownNow();
        http = null;
        depot = null;
        if (secret == null) return;
        changed = seenChanged = true;
        keep();
    }

    private void tick(int which) {
        if (which != number) return;
        try {
            long now = System.currentTimeMillis();
            connected = links.stream().anyMatch(Link::up);
            for (Map.Entry<String, Question> one : List.copyOf(questions.entrySet())) if (one.getValue().then != null && now - one.getValue().since > PATIENCE) over(one.getKey());
            for (Map.Entry<String, Flight> one : List.copyOf(flights.entrySet())) if (now - one.getValue().since > 20_000) failed(one.getKey());
            who();
            lives();
            hand();
            if (++ticks % 40 == 0) keep();
            // Once it's calm, it looks whether everything of this player's is still where it was.
            if (ticks == 240) mend();
            if (ticks == 20) sweep();
        } finally {
            later(() -> tick(which), 250);
        }
    }

    private void keep() {
        if (changed) shelf.write("mine", saved);
        changed = false;
        if (!seenChanged) return;
        seenChanged = false;
        List<Event> all = new ArrayList<>(newest.values());
        all.sort(Comparator.comparingLong(Event::time).reversed());
        Set<String> keys = new HashSet<>();
        List<JsonObject> kept = new ArrayList<>();
        for (Event event : all) {
            if (kept.size() >= KEPT) break;
            if (Bit.kind(event) == Bit.Kind.MEMBER || event.from().equals(key)) continue;
            keys.add(event.from());
            kept.add(event.json());
        }
        for (Event event : all) if (Bit.kind(event) == Bit.Kind.MEMBER && keys.contains(event.from())) kept.add(event.json());
        seen.events = kept;
        shelf.write("seen", seen);
        seen.events = new ArrayList<>();
        if (newest.size() > KEPT * 6) {
            newest.clear();
            for (Event event : all.subList(0, KEPT * 3)) newest.put(event.from() + event.tag("d"), event);
        }
    }

    // ---------------------------------------------------------------- asking

    private static JsonObject filter(int most) {
        JsonObject filter = new JsonObject();
        JsonArray kinds = new JsonArray();
        kinds.add(Bit.KIND);
        filter.add("kinds", kinds);
        filter.addProperty("limit", most);
        return filter;
    }

    private static JsonObject with(JsonObject filter, String name, Collection<String> is) {
        JsonArray all = new JsonArray();
        is.forEach(all::add);
        filter.add(name, all);
        return filter;
    }

    private Question ask(String name, JsonObject filter, boolean stays, @Nullable Runnable then) {
        Question question = new Question(filter, stays, then);
        questions.put(name, question);
        for (Link link : links) if (link.up()) {
            question.left.add(link);
            link.ask(name, filter);
        }
        return question;
    }

    private void forget(String name) {
        if (questions.remove(name) == null) return;
        for (Link link : links) link.forget(name);
    }

    /** @param done runs on the game's own thread once all relays have said what they know, or it took them too long */
    private @Nullable Question once(JsonObject filter, Runnable done) {
        return once(filter, done, () -> {
        });
    }

    /** @param first runs before that on the thread of all of this, if anything was asked */
    private @Nullable Question once(JsonObject filter, Runnable done, Runnable first) {
        if (!connected || links.stream().noneMatch(Link::up)) {
            game.execute(done);
            return null;
        }
        String name = "once" + number + "-" + asked++;
        Question question = ask(name, filter, false, done);
        question.first = first;
        return question;
    }

    private int asked;

    private void over(String name) {
        Question question = questions.get(name);
        if (question == null) return;
        Runnable then = question.then;
        question.then = null;
        if (question.first != null) question.first.run();
        if (!question.stays) forget(name);
        if (then == null) return;
        // Whoever has done all of that is looked up first, or it would seem that there's nothing.
        if (held.isEmpty() || name.startsWith("who")) finish(name, then);
        else ask("who" + asked++, with(with(filter(500), "#t", List.of(Bit.tag(Bit.Kind.MEMBER))), "authors", held.keySet().stream().limit(200).toList()), false, () -> finish("", then));
    }

    private void finish(String name, Runnable then) {
        if (name.startsWith("who")) {
            then.run();
            return;
        }
        hand();
        game.execute(then);
    }

    /** What the one who decides has decided. It's asked again when they have another key. */
    private void rules() {
        List<String> keys = passes.values().stream().filter(pass -> pass.player().equals(boss)).map(Pass::key).sorted().toList();
        if (!keys.isEmpty()) ask(RULES, with(with(filter(500), "#t", List.of(Bit.tag(Bit.Kind.RULE))), "authors", keys), true, null);
    }

    /** Looks up everybody who isn't known yet and has done something. */
    private void who() {
        if (held.isEmpty() || !connected || questions.keySet().stream().anyMatch(name -> name.startsWith("who"))) return;
        List<String> keys = held.keySet().stream().limit(100).toList();
        ask("who" + asked++, with(with(filter(200), "#t", List.of(Bit.tag(Bit.Kind.MEMBER))), "authors", keys), false, () -> {
            long now = System.currentTimeMillis();
            for (String one : keys) if (held.remove(one) != null) nobody.put(one, now);
        });
    }

    // ---------------------------------------------------------------- what relays say

    private final class Hears implements Link.Ear {
        @Override
        public void up(Link link) {
            connected = true;
            has.put(link, new HashMap<>());
            questions.forEach((name, question) -> {
                question.left.add(link);
                link.ask(name, question.filter);
            });
        }

        @Override
        public void event(Link link, String question, Event event) {
            Question asked = questions.get(question);
            if (asked != null && asked.first != null) {
                long[] page = asked.pages.computeIfAbsent(link, one -> new long[]{0, Long.MAX_VALUE});
                page[0]++;
                page[1] = Math.min(page[1], event.time());
            }
            if (event.from().equals(key)) {
                Map<String, Long> there = has.get(link);
                if (there != null && event.tag("d") != null) there.merge(event.tag("d"), event.time(), Math::max);
            }
            hear(event, false);
        }

        @Override
        public void all(Link link, String name) {
            if (name.equals(MINE)) missing(link);
            Question question = questions.get(name);
            if (question != null && question.left.remove(link) && question.left.isEmpty()) over(name);
        }

        @Override
        public void answer(Link link, String id, boolean taken, String why) {
            Flight flight = flights.get(id);
            if (flight == null) return;
            flight.asked.remove(link);
            if (taken || why.startsWith("duplicate")) {
                flights.remove(id);
                posted(flight.ticket, flight.place);
            } else if (flight.asked.isEmpty()) failed(id);
        }
    }

    /** No relay wants it, so it's as if it had never been there. */
    private void failed(String id) {
        Flight flight = flights.remove(id);
        if (flight == null) return;
        Mine mine = saved.mine.get(flight.place);
        Bit bit = mine == null || mine.read == null ? null : Bit.read(mine.read, account.id());
        if (bit != null) remove(bit);
        posted(flight.ticket, null);
    }

    /** @param known whether it comes from this phone, where it was checked before */
    private void hear(Event event, boolean known) {
        if (event.kind() == Air.KIND) {
            // Only what's said right now, and every relay brings the same.
            if (known || Math.abs(event.time() - System.currentTimeMillis() / 1000) > SKEW || event.from().equals(key) || !ids.add(event.id() + event.signature()) || !fair(event.from())) return;
            Pass pass = passes.get(event.from());
            if (pass != null) air(event, pass);
            else hold(event);
            return;
        }
        Bit.Kind kind = Bit.kind(event);
        if (kind == null || event.kind() != Bit.KIND || event.time() > System.currentTimeMillis() / 1000 + SKEW) return;
        if (ids.size() > 60_000) ids.clear();
        String place = event.from() + event.tag("d");
        Event before = newest.get(place);
        if (before != null && before.time() >= event.time() || !known && !ids.add(event.id())) return;
        if (kind == Bit.Kind.MEMBER) {
            if (!known && !event.real()) return;
            Pass pass = Pass.open(event, account, System.currentTimeMillis());
            if (pass == null) return;
            keep(place, event);
            nobody.remove(pass.key());
            boolean first = passes.put(pass.key(), pass) == null;
            name(pass);
            List<Event> waits = held.remove(pass.key());
            if (waits != null) for (Event one : waits) {
                if (one.kind() == Air.KIND) air(one, pass);
                else take(one, pass, false);
            }
            if (first && ready && pass.player().equals(boss)) rules();
            return;
        }
        Pass pass = passes.get(event.from());
        if (pass != null) {
            take(event, pass, known);
            return;
        }
        if (!known) hold(event);
    }

    /** Until it's clear who that is. */
    private void hold(Event event) {
        Long since = nobody.get(event.from());
        if (since != null && System.currentTimeMillis() - since < 10 * 60_000) return;
        if (held.values().stream().mapToInt(List::size).sum() < HELD) held.computeIfAbsent(event.from(), one -> new ArrayList<>()).add(event);
    }

    private void take(Event event, Pass pass, boolean known) {
        String place = event.from() + event.tag("d");
        Event before = newest.get(place);
        if (before != null && before.time() >= event.time() || !known && !event.real()) return;
        Bit bit = Bit.read(event, pass.player());
        if (bit == null || bit.kind() == Bit.Kind.RULE && !pass.player().equals(boss)) return;
        keep(place, event);
        out.add(bit);
    }

    private void keep(String place, Event event) {
        // At the end again, as it's new.
        newest.remove(place);
        newest.put(place, event);
        seenChanged = true;
    }

    private void hand() {
        if (!airs.isEmpty()) {
            List<Air> all = List.copyOf(airs);
            airs = new ArrayList<>();
            game.execute(() -> ear.airs(all));
        }
        if (out.isEmpty()) return;
        List<Bit> all = List.copyOf(out);
        out = new ArrayList<>();
        game.execute(() -> ear.bits(all));
    }

    /** The key proves which account it is, but only Mojang knows what that's called. */
    private void name(Pass pass) {
        UUID player = pass.player();
        String known = seen.names.get(player);
        game.execute(() -> ear.member(pass, known == null ? pass.name() : known));
        if (known != null && known.equals(pass.name()) && System.currentTimeMillis() - seen.asked.getOrDefault(player, 0L) < NAMED) return;
        try {
            names.execute(() -> {
                String found = null;
                try {
                    found = account.name(player);
                } catch (RuntimeException ignored) {
                    // Then nobody knows right now.
                }
                String name = found;
                if (name != null) run(() -> {
                    seen.names.put(player, name);
                    seen.asked.put(player, System.currentTimeMillis());
                    seenChanged = true;
                    game.execute(() -> ear.member(pass, name));
                });
            });
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    // ---------------------------------------------------------------- this player's own

    /** Whether everybody can know who this is, which is needed before anything else. */
    private boolean introduced() {
        return introduce(false);
    }

    private boolean introduce(boolean again) {
        String place = Bit.tag(Bit.Kind.MEMBER);
        Pass before = passes.get(key);
        if (!again && saved.mine.containsKey(place) && before != null && before.name().equals(account.name())) return true;
        Account.Proof proof = account.proof();
        able = proof != null;
        if (proof == null) return false;
        try {
            long now = System.currentTimeMillis();
            Pass pass = Pass.make(key, account.id(), account.name(), saved.bio, now, proof);
            if (!pass.real(account, now)) {
                able = false;
                return false;
            }
            Event event = Event.of(secret, stamp(place), Bit.KIND, pass.tags(), Bit.closed(pass.json()));
            send(event, "", Map.of());
            return true;
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    /** Always later than the one before, or relays couldn't tell which of the two is the newest. */
    private long stamp(String place) {
        Mine before = saved.mine.get(place);
        long now = System.currentTimeMillis() / 1000;
        return before == null || before.read == null ? now : Math.max(now, before.read.time() + 1);
    }

    private @Nullable Event publish(Bit.Kind kind, String nonce, String about, @Nullable UUID whose, long time, boolean on, String text, Bit.@Nullable Shot shot, Map<String, String> files) {
        prepare();
        if (!introduced()) return null;
        try {
            String place = Bit.place(kind, nonce.isEmpty() ? "" : Bit.id(kind, key, nonce), about);
            Event event = Bit.event(secret, kind, nonce, about, whose, time, stamp(place), on, text, shot);
            send(event, nonce, files);
            return event;
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    private void send(Event event, String nonce, Map<String, String> files) {
        Mine mine = new Mine();
        mine.event = event.json();
        mine.read = event;
        mine.nonce = nonce;
        mine.files = new HashMap<>(files);
        // The newest ones are at the end.
        saved.mine.remove(event.tag("d"));
        saved.mine.put(event.tag("d"), mine);
        changed = true;
        hear(event, true);
        hand();
        for (Link link : links) if (link.up()) {
            link.publish(event);
            Map<String, Long> there = has.get(link);
            if (there != null) there.put(event.tag("d"), event.time());
        }
    }

    /** Tells a relay everything of this player's that it doesn't have, or not anymore. */
    private void missing(Link link) {
        Map<String, Long> there = has.get(link);
        if (there == null) return;
        List<Mine> all = new ArrayList<>(saved.mine.values());
        Mine pass = saved.mine.get(Bit.tag(Bit.Kind.MEMBER));
        if (pass == null) return;
        all = new ArrayList<>(all.subList(Math.max(0, all.size() - OWN), all.size()));
        all.remove(pass);
        all.addFirst(pass);
        for (Mine mine : all) {
            String place = mine.read.tag("d");
            if (there.getOrDefault(place, 0L) >= mine.read.time()) continue;
            there.put(place, mine.read.time());
            link.publish(mine.read);
        }
    }

    /** Public places throw files away at some point, so the phone brings its own ones again. */
    private void mend() {
        Depot to = depot;
        if (to == null) return;
        List<Mine> posts = saved.mine.values().stream().filter(mine -> !mine.files.isEmpty()).toList();
        for (Mine mine : posts.subList(Math.max(0, posts.size() - 60), posts.size())) {
            Bit bit = Bit.read(mine.read, account.id());
            if (bit == null || bit.shot() == null) continue;
            carry(() -> {
                Letter.Parcel small = mended(to, bit.shot().small(), mine.files), large = mended(to, bit.shot().large(), mine.files);
                if (small == bit.shot().small() && large == bit.shot().large()) return;
                run(() -> {
                    if (ready && saved.mine.get(bit.id()) == mine) publish(Bit.Kind.POST, mine.nonce, "", account.id(), bit.time(), true, bit.text(), new Bit.Shot(small, large, bit.shot().tags()), mine.files);
                });
            });
        }
        carry(this::tidy);
    }

    private Letter.Parcel mended(Depot to, Letter.Parcel parcel, Map<String, String> files) throws IOException, InterruptedException {
        Path own = folder.resolve(parcel.hash());
        String with = files.get(parcel.hash());
        if (with == null || !Files.isRegularFile(own)) return parcel;
        for (String place : parcel.places()) if (to.has(place)) return parcel;
        List<String> places = to.bring(Files.readAllBytes(own), parcel.hash(), HexFormat.of().parseHex(with), part -> {
        });
        return new Letter.Parcel(parcel.sort(), places, parcel.key(), parcel.nonce(), parcel.hash(), parcel.size(), parcel.wide(), parcel.high(), parcel.seconds(), parcel.look());
    }

    /** The oldest ones go when all of them together get too large. */
    private void tidy() throws IOException {
        if (!Files.isDirectory(folder)) return;
        List<Path> all;
        try (Stream<Path> files = Files.list(folder)) {
            all = new ArrayList<>(files.filter(file -> Bit.isId(file.getFileName().toString())).toList());
        }
        long size = 0;
        Map<Path, Long> times = new HashMap<>();
        for (Path one : all) {
            size += Files.size(one);
            times.put(one, Files.getLastModifiedTime(one).toMillis());
        }
        all.sort(Comparator.comparingLong(times::get));
        for (Path one : all) {
            if (size <= FILES) break;
            size -= Files.size(one);
            Files.deleteIfExists(one);
        }
    }
}
