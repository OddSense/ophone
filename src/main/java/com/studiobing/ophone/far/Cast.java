package com.studiobing.ophone.far;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import javax.crypto.Cipher;

/**
 * This player's own live on its way out. Every few seconds of it are closed and left at one of the public places for files, and a moment later everybody who
 * watches is told where. After a minute the phone takes them away again, so there's never more than a few megabytes of it anywhere, and nobody who watches
 * ever learns where this computer is.
 * <p>
 * Everything but bringing files happens on the thread of {@link Cubit}.
 */
final class Cast {
    interface Way {
        void tell(Air.What what, String live, Air.State state);

        /** Back on the thread of all of this. */
        void run(Runnable what);

        /** What has to be taken away later, also if the game crashes before that. */
        void left(String address, @Nullable String with);
    }

    private record Gone(Air.Piece piece, long since) {
    }

    private static final long STAYS = 70_000;
    /** How long there may be nothing new before it counts as cut off. */
    private static final long PATIENCE = 14_000;
    /** How many can wait to be brought, as a late one is worth nothing. */
    private static final int WAITING = 3;

    final String id;
    private final Depot depot;
    private final Way way;
    private final byte[] open = new byte[32], secret = Curve.secret();
    private final String with = HexFormat.of().formatHex(secret);
    /** Two at once, so one slow place doesn't hold up the next piece. */
    private final ExecutorService work = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "oPhone Cubit live");
        thread.setDaemon(true);
        return thread;
    });
    private final TreeMap<Integer, Air.Piece> pieces = new TreeMap<>();
    private final List<Gone> old = new ArrayList<>();
    /** Places that didn't want something, and until when they're left alone. */
    private final Map<String, Long> rests = new HashMap<>();
    /** What's on its way, and since when. */
    private final TreeMap<Integer, Long> going = new TreeMap<>();
    private final Set<String> known = new HashSet<>();
    private volatile long worked = System.currentTimeMillis();
    private int watching;
    private long hearts, told;
    private boolean paused, asked;
    private List<UUID> away = List.of();

    Cast(String id, Depot depot, Way way) {
        this.id = id;
        this.depot = depot;
        this.way = way;
        Curve.RANDOM.nextBytes(open);
    }

    /** Whether what's sent gets anywhere. */
    boolean works() {
        return paused || System.currentTimeMillis() - worked < PATIENCE;
    }

    /** A few seconds of it are ready. */
    void bring(int number, int milliseconds, byte[] what) {
        if (going.size() >= WAITING || what.length > Air.LARGEST - 16) return;
        going.put(number, System.currentTimeMillis());
        try {
            work.execute(() -> {
                Air.Piece piece = null;
                try {
                    byte[] closed = Seal.file(Cipher.ENCRYPT_MODE, open, Air.nonce(number), what);
                    String hash = HexFormat.of().formatHex(Curve.sha().digest(closed)), place = leave(number, closed, hash);
                    if (place != null) piece = new Air.Piece(number, place, hash, closed.length, milliseconds);
                } catch (GeneralSecurityException | RuntimeException ignored) {
                    // Then this one's missing, and it goes on with the next.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                Air.Piece done = piece;
                way.run(() -> {
                    going.remove(number);
                    if (done == null) {
                        tell(false);
                        return;
                    }
                    worked = System.currentTimeMillis();
                    way.left(done.place(), with);
                    old.add(new Gone(done, worked));
                    pieces.put(number, done);
                    while (pieces.size() > 5) pieces.pollFirstEntry();
                    tell(false);
                });
            });
        } catch (RejectedExecutionException e) {
            going.remove(number);
        }
    }

    /** At every place in turn, so none of them gets more than its part. */
    private @Nullable String leave(int number, byte[] closed, String hash) throws InterruptedException {
        List<String> all = depot.places();
        for (int i = 0; i < all.size(); i++) {
            String place = all.get((number + i) % all.size());
            synchronized (rests) {
                if (rests.getOrDefault(place, 0L) > System.currentTimeMillis()) continue;
            }
            try {
                return depot.leave(place, closed, hash, secret);
            } catch (IOException e) {
                synchronized (rests) {
                    rests.put(place, System.currentTimeMillis() + 60_000);
                    // If nobody wants anything, all of them get another chance.
                    if (rests.size() == all.size() && rests.values().stream().allMatch(until -> until > System.currentTimeMillis())) rests.clear();
                }
            }
        }
        return null;
    }

    void set(int watching, long hearts, boolean paused, List<UUID> away) {
        boolean now = paused != this.paused || !away.equals(this.away);
        if (this.paused && !paused) worked = System.currentTimeMillis();
        this.watching = watching;
        this.hearts = hearts;
        this.paused = paused;
        this.away = away;
        if (now) tell(false);
    }

    /** Somebody has just come, who doesn't have to wait for the next piece. @param here or whether they've left */
    void greet(String key, boolean here) {
        if (!here) known.remove(key);
        else if (known.size() < 5000 && known.add(key)) asked = true;
    }

    private void tell(boolean over) {
        told = System.currentTimeMillis();
        asked = false;
        // They're told in their order, so one that isn't between two others won't come anymore. Only a very slow one isn't waited for.
        int until = Integer.MAX_VALUE;
        for (Map.Entry<Integer, Long> one : going.descendingMap().entrySet()) if (told - one.getValue() < 6000) until = one.getKey();
        way.tell(Air.What.STATE, id, new Air.State(watching, hearts, paused, over, open, List.copyOf(pieces.headMap(until).values()), away));
    }

    /** Every now and then. */
    void tick() {
        long now = System.currentTimeMillis();
        // Many who come at once get one answer.
        if (now - told > 5000 || asked && now - told > 900) tell(false);
        while (!old.isEmpty() && now - old.getFirst().since > STAYS) remove(old.removeFirst());
    }

    private void remove(Gone one) {
        String place = one.piece.place(), hash = one.piece.hash();
        try {
            work.execute(() -> {
                try {
                    depot.remove(List.of(place), hash, secret);
                    way.run(() -> way.left(place, null));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        } catch (RejectedExecutionException ignored) {
            // It's still remembered, and done the next time.
        }
    }

    /** That's it. Whoever watches is a little behind, so the last pieces stay for a moment. */
    void end() {
        tell(true);
    }

    /** @return whether there's nothing left of it */
    boolean tidy(long since) {
        if (System.currentTimeMillis() - since < 25_000) return false;
        while (!old.isEmpty()) remove(old.removeFirst());
        work.shutdown();
        return true;
    }

    void cut() {
        work.shutdownNow();
    }
}
