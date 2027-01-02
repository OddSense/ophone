package com.studiobing.ophone.far;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Brings the pictures that other players have chosen, for themselves or for their phone, and shows them the one of this player, see {@link Likeness}. Messages and Cubit both
 * need them and can be used without each other, so this has a connection of its own to the same relays. It's only there while somebody looks at players.
 */
public final class Gallery {
    /** Always on the game's own thread. */
    public interface Ear {
        /** @param time when they chose it, in milliseconds. @param file what it's called in the folder, or null if they don't have one anymore */
        void picture(UUID player, long time, @Nullable String file);
    }

    private static final class Keys {
        String secret = "";
    }

    /** What this phone last said about its own player. */
    private static final class Mine {
        /** Somebody can have several accounts, and use all of them on this computer. */
        @Nullable UUID player;
        @Nullable JsonObject event;
        /** Which picture it was, or nothing for none, and when that was said. */
        String name = "";
        long time;
        transient @Nullable Event read;
    }

    private static final class Known {
        long time, asked;
        @Nullable String file;
    }

    private static final class People extends HashMap<UUID, Known> {
    }

    /** Something that relays were asked about some players. */
    private static final class Question {
        final Map<String, UUID> players = new HashMap<>();
        final Set<Link> left = new HashSet<>();
        final long since = System.currentTimeMillis();
    }

    private static final long DAY = TimeUnit.DAYS.toMillis(1), KEPT = 60 * DAY, FRESH = 30 * DAY;
    /** How long a picture that's looked at counts as the newest one, how long nobody has to look before it's disconnected, and how long relays get. */
    private static final long EACH = 60_000, IDLE = 90_000, PATIENCE = 6000, AGAIN = 5 * 60_000;
    private static final int BATCH = 50;
    private static final String ME = "me", WHO = "who";

    private final String use;
    private final Account account;
    private final Far.Shelf shelf, ways;
    private final Path folder;
    private final Ear ear;
    private final Executor game;
    private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "oPhone profile pictures");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    /** When somebody was last looked at, for the game's own thread. */
    private final Map<UUID, Long> wanted = new ConcurrentHashMap<>();
    private volatile boolean on;

    private byte @Nullable [] secret;
    private Mine mine = new Mine();
    private final People people = new People();
    private boolean peopleChanged;
    private @Nullable HttpClient http;
    private final List<Link> links = new ArrayList<>();
    private final Set<UUID> waiting = new LinkedHashSet<>();
    private final Map<String, Question> questions = new HashMap<>();
    private final Set<String> seen = new HashSet<>();
    /** The relays that have the newest one of this player. */
    private final Set<String> told = new HashSet<>();
    private final Map<Link, Long> has = new HashMap<>();
    private int number, asks;
    private long busy;
    private boolean ticks;

    /**
     * @param ways where the list of relays is
     * @param folder for the pictures of others
     */
    public Gallery(Account account, Far.Shelf shelf, Far.Shelf ways, Path folder, Ear ear, Executor game) {
        this(Likeness.PROFILE, account, shelf, ways, folder, ear, game);
    }

    /** What's on the phones in the hands of others, which goes the same way. */
    public static Gallery backdrops(Account account, Far.Shelf shelf, Far.Shelf ways, Path folder, Ear ear, Executor game) {
        return new Gallery(Likeness.BACKDROP, account, shelf, ways, folder, ear, game);
    }

    private Gallery(String use, Account account, Far.Shelf shelf, Far.Shelf ways, Path folder, Ear ear, Executor game) {
        this.use = use;
        this.account = account;
        this.shelf = shelf;
        this.ways = ways;
        this.folder = folder;
        this.ear = ear;
        this.game = game;
        run(this::prepare);
    }

    // ---------------------------------------------------------------- from the game's own thread

    /** Whether it may connect. Can be said again and again. */
    public void on(boolean now) {
        if (now == on) return;
        on = now;
        if (!now) run(this::stop);
        else {
            wanted.clear();
            run(() -> {
                if (owes()) start();
            });
        }
    }

    /** Somebody is looked at. Can be said for every frame. */
    public void want(UUID player) {
        if (!on) return;
        long now = System.currentTimeMillis();
        Long last = wanted.get(player);
        if (last != null && now - last < EACH) return;
        wanted.put(player, now);
        run(() -> {
            waiting.add(player);
            start();
        });
    }

    /**
     * What others see of this player from now on. Nothing happens if it's the same one as before.
     *
     * @param name what the picture is called on this phone, or null for none
     * @param picture makes it small enough, on another thread
     */
    public void mine(@Nullable String name, Supplier<byte @Nullable []> picture) {
        String now = name == null ? "" : name;
        run(() -> {
            prepare();
            asks++;
            if (now.equals(mine.name) && (now.isEmpty() || System.currentTimeMillis() - mine.time < FRESH)) return;
            say(now, picture);
        });
    }

    public static String id(UUID player, long time) {
        return Likeness.id(player, time);
    }

    public void close() {
        on = false;
        run(this::stop);
        work.shutdown();
        try {
            if (!work.awaitTermination(300, TimeUnit.MILLISECONDS)) work.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------------------------------------------------------------- its own thread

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

    private static void safely(Runnable what) {
        try {
            what.run();
        } catch (RuntimeException e) {
            LoggerFactory.getLogger("oPhone").warn("oPhone had a problem with profile pictures: {} at {}", e.getClass().getSimpleName(), e.getStackTrace().length == 0 ? "?" : e.getStackTrace()[0]);
        }
    }

    /** Reads what's remembered, once. */
    private void prepare() {
        if (secret != null) return;
        try {
            Keys keys = shelf.read("keys", Keys.class);
            if (keys != null) secret = HexFormat.of().parseHex(keys.secret);
        } catch (RuntimeException ignored) {
            // Then it gets a new one.
        }
        if (secret == null || secret.length != 32) {
            secret = Curve.secret();
            Keys keys = new Keys();
            keys.secret = HexFormat.of().formatHex(secret);
            shelf.write("keys", keys);
        }
        Mine before = shelf.read("mine", Mine.class);
        if (before != null && before.name != null && before.event != null && account.id().equals(before.player) && (before.read = Event.read(before.event)) != null) mine = before;
        People known = shelf.read("people", People.class);
        if (known == null) return;
        long now = System.currentTimeMillis();
        known.forEach((player, one) -> {
            if (player == null || one == null) return;
            boolean old = now - one.asked > KEPT || one.file != null && !file(player, one.time).equals(one.file);
            if (old) {
                if (one.file != null && one.file.equals(file(player, one.time))) drop(one.file);
                peopleChanged = true;
                return;
            }
            people.put(player, one);
            if (one.file != null) tell(player, one);
        });
    }

    private static String file(UUID player, long time) {
        return player + "-" + time + ".jpg";
    }

    private void tell(UUID player, Known one) {
        long time = one.time;
        String file = one.file;
        game.execute(() -> ear.picture(player, time, file));
    }

    private void drop(String file) {
        try {
            Files.deleteIfExists(folder.resolve(file));
        } catch (IOException ignored) {
            // It's only in the way.
        }
    }

    private void start() {
        busy = System.currentTimeMillis();
        if (!on || !links.isEmpty()) return;
        prepare();
        Far.Ways all = ways.read("ways", Far.Ways.class);
        if (all == null) ways.write("ways", all = new Far.Ways());
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();
        Hears hears = new Hears();
        for (String relay : all.mended().relays) links.add(new Link(relay, http, work, hears, secret));
        links.forEach(Link::open);
        if (!ticks) tick();
    }

    private void stop() {
        links.forEach(Link::close);
        links.clear();
        questions.clear();
        has.clear();
        if (http != null) http.shutdownNow();
        http = null;
        keep();
    }

    private void tick() {
        ticks = !links.isEmpty();
        if (!ticks) return;
        try {
            long now = System.currentTimeMillis();
            for (Map.Entry<String, Question> one : List.copyOf(questions.entrySet())) if (now - one.getValue().since > PATIENCE) over(one.getKey());
            if (!waiting.isEmpty() && questions.isEmpty() && links.stream().anyMatch(Link::up)) ask();
            if (now - busy > IDLE) stop();
        } finally {
            later(this::tick, 300);
        }
    }

    private void keep() {
        if (peopleChanged) shelf.write("people", people);
        peopleChanged = false;
    }

    // ---------------------------------------------------------------- others

    private static JsonObject filter(Collection<String> addresses) {
        JsonObject filter = new JsonObject();
        JsonArray kinds = new JsonArray(), all = new JsonArray();
        kinds.add(Claim.KIND);
        addresses.forEach(all::add);
        filter.add("kinds", kinds);
        filter.add("#d", all);
        filter.addProperty("limit", 200);
        return filter;
    }

    /** Whoever was never asked about before, or the others, where only something new counts. */
    private void ask() {
        UUID first = waiting.iterator().next();
        boolean known = people.containsKey(first);
        Question question = new Question();
        long since = Long.MAX_VALUE;
        for (UUID one : List.copyOf(waiting)) {
            Known there = people.get(one);
            if ((there != null) != known || question.players.size() >= BATCH) continue;
            waiting.remove(one);
            question.players.put(Likeness.address(use, one), one);
            if (there != null) since = Math.min(since, there.asked);
        }
        JsonObject filter = filter(question.players.keySet());
        // Clocks can be wrong, so it always looks a little further back.
        if (known) filter.addProperty("since", Math.max(0, (since - 2 * DAY) / 1000));
        String name = WHO + number++;
        questions.put(name, question);
        for (Link link : links) if (link.up()) {
            question.left.add(link);
            link.ask(name, filter);
        }
    }

    /** All relays have said what they know, or it took them too long. */
    private void over(String name) {
        Question question = questions.remove(name);
        if (question == null) return;
        for (Link link : links) link.forget(name);
        long now = System.currentTimeMillis();
        for (UUID player : question.players.values()) people.computeIfAbsent(player, one -> new Known()).asked = now;
        peopleChanged = true;
        if (waiting.isEmpty()) keep();
    }

    private final class Hears implements Link.Ear {
        @Override
        public void up(Link link) {
            if (mine.read != null && !told.contains(link.address)) link.ask(ME, filter(List.of(Likeness.address(use, account.id()))));
        }

        @Override
        public void event(Link link, String question, Event event) {
            if (question.equals(ME)) {
                // Only what this phone has said, as another one's is in another place.
                if (mine.read != null && event.from().equals(mine.read.from())) has.merge(link, event.time(), Math::max);
                return;
            }
            Question asked = questions.get(question);
            UUID player = asked == null ? null : asked.players.get(event.tag("d"));
            if (player == null || player.equals(account.id())) return;
            if (seen.size() > 20_000) seen.clear();
            // The same one from another relay.
            if (!seen.add(event.id())) return;
            Likeness one = Likeness.open(use, event, player, account, System.currentTimeMillis());
            if (one != null) found(one);
        }

        @Override
        public void all(Link link, String question) {
            if (question.equals(ME)) {
                link.forget(ME);
                if (mine.read != null && has.getOrDefault(link, 0L) < mine.read.time()) link.publish(mine.read);
                else told.add(link.address);
                return;
            }
            Question asked = questions.get(question);
            if (asked != null && asked.left.remove(link) && asked.left.isEmpty()) over(question);
        }

        @Override
        public void answer(Link link, String id, boolean taken, String why) {
            if (mine.read != null && id.equals(mine.read.id()) && (taken || why.startsWith("duplicate"))) told.add(link.address);
        }
    }

    private void found(Likeness one) {
        Known known = people.computeIfAbsent(one.player(), player -> new Known());
        if (known.time >= one.time()) return;
        String before = known.file, file = one.picture().length == 0 ? null : file(one.player(), one.time());
        if (file != null) {
            try {
                Files.createDirectories(folder);
                Path next = folder.resolve(file + ".new");
                Files.write(next, one.picture());
                Files.move(next, folder.resolve(file), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                // It's asked for again the next time.
                seen.clear();
                return;
            }
        }
        known.time = one.time();
        known.file = file;
        known.asked = System.currentTimeMillis();
        peopleChanged = true;
        tell(one.player(), known);
        if (before != null && !before.equals(file)) drop(before);
    }

    // ---------------------------------------------------------------- this player's own

    /** Whether some relay may still have an older one, or none. */
    private boolean owes() {
        prepare();
        return mine.read != null;
    }

    private void say(String name, Supplier<byte @Nullable []> picture) {
        // Nobody has to hear that there's none if there never was one.
        if (name.isEmpty() && mine.read == null) return;
        byte[] made = name.isEmpty() ? new byte[0] : picture.get();
        Account.Proof proof = made == null ? null : account.proof();
        if (proof == null) {
            // Mojang may know more in a while.
            int which = asks;
            if (made != null) later(() -> {
                if (which == asks && on) say(name, picture);
            }, AGAIN);
            return;
        }
        if (made.length > Likeness.MOST) return;
        long now = Math.max(System.currentTimeMillis(), mine.time + 1000);
        try {
            Likeness one = Likeness.make(use, account.id(), account.name(), made, now, proof);
            if (!one.real(account, now)) return;
            Mine next = new Mine();
            next.player = account.id();
            next.read = one.event(secret, now);
            next.event = next.read.json();
            next.name = name;
            next.time = now;
            mine = next;
        } catch (GeneralSecurityException e) {
            return;
        }
        shelf.write("mine", mine);
        told.clear();
        start();
        for (Link link : links) if (link.up()) link.publish(mine.read);
    }
}
