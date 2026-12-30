package com.studiobing.ophone.far;

import com.google.gson.Gson;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** One of the phones in a test, with everything it hears. */
public final class Side implements Far.Ear, Far.Shelf, AutoCloseable {
    private static final Gson GSON = new Gson();
    public final TestAccount account;
    final Map<String, String> files = new ConcurrentHashMap<>();
    public final List<Letter> letters = new CopyOnWriteArrayList<>();
    final List<String> strangers = new CopyOnWriteArrayList<>();
    public final Map<String, Far.State> states = new ConcurrentHashMap<>();
    final List<String> path = new CopyOnWriteArrayList<>();
    final List<UUID> moved = new CopyOnWriteArrayList<>();
    private final Set<UUID> friends = new HashSet<>(), blocked = new HashSet<>();
    public Far far;

    /** One that uses the real relays. */
    Side(TestAccount account) {
        this.account = account;
        open();
    }

    public Side(TestAccount account, TestRelay... relays) {
        this.account = account;
        write("ways", Far.Ways.of(java.util.Arrays.stream(relays).map(TestRelay::address).toList(), java.util.Arrays.stream(relays).map(TestRelay::place).toList()));
        open();
    }

    /** The game starts. */
    public void open() {
        far = new Far(account, this, this, what -> {
            synchronized (this) {
                what.run();
            }
        });
        far.friends(new Far.Friends(Set.copyOf(friends), Set.copyOf(blocked)));
        far.on(true);
    }

    /** Somebody who isn't one of these. */
    public Side knows(UUID other) {
        friends.add(other);
        far.friends(new Far.Friends(Set.copyOf(friends), Set.copyOf(blocked)));
        return this;
    }

    Side knows(Side... others) {
        for (Side other : others) friends.add(other.account.id());
        far.friends(new Far.Friends(Set.copyOf(friends), Set.copyOf(blocked)));
        return this;
    }

    void blocks(Side other) {
        blocked.add(other.account.id());
        far.friends(new Far.Friends(Set.copyOf(friends), Set.copyOf(blocked)));
    }

    public UUID id() {
        return account.id();
    }

    Set<String> names() {
        return far.everybody().stream().map(Far.Listed::name).collect(java.util.stream.Collectors.toSet());
    }

    public List<String> texts() {
        return letters.stream().map(Letter::text).toList();
    }

    static void until(String what, BooleanSupplier done) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
        while (!done.getAsBoolean()) {
            if (System.nanoTime() > end) throw new AssertionError("Never happened: " + what);
            Thread.sleep(10);
        }
    }

    @Override
    public void letter(Letter letter, String name, boolean friend) {
        letters.add(letter);
        if (!friend) strangers.add(name);
    }

    @Override
    public void state(UUID with, String id, Far.State state) {
        states.put(id, state);
        path.add(state.name());
    }

    @Override
    public void moved(UUID with) {
        moved.add(with);
    }

    @Override
    public <T> T read(String name, Class<T> type) {
        return GSON.fromJson(files.get(name), type);
    }

    @Override
    public void write(String name, Object what) {
        files.put(name, GSON.toJson(what));
    }

    @Override
    public void close() {
        far.close();
    }
}
