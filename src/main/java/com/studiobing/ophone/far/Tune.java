package com.studiobing.ophone.far;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import javax.crypto.Cipher;

/** Somebody else's live on its way here: gets its pieces from wherever they are, and hands them over one after the other. */
final class Tune {
    interface Taker {
        /** Never on the game's own thread, and always in their order. */
        void piece(int number, byte[] what);
    }

    private static final byte[] LOST = {};
    /** How long the next one is waited for, when later ones are there already. */
    private static final long PATIENCE = 5000;

    final String id, key;
    private final Depot depot;
    private final Taker to;
    private final ExecutorService work = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "oPhone Cubit watching");
        thread.setDaemon(true);
        return thread;
    });
    /** The last one that was asked for, and the last one that was handed over. */
    private int asked = -1, given = -1;
    private final TreeMap<Integer, byte[]> there = new TreeMap<>();
    private long waits;

    /** @param key of whoever is live, as nobody else can say anything about it */
    Tune(String id, String key, Depot depot, Taker to) {
        this.id = id;
        this.key = key;
        this.depot = depot;
        this.to = to;
    }

    synchronized void hear(Air.State state) {
        List<Air.Piece> pieces = state.pieces().stream().sorted(java.util.Comparator.comparingInt(Air.Piece::number)).toList();
        if (pieces.isEmpty()) return;
        // Whoever comes, or was away for a while, starts with the newest one.
        int newest = pieces.getLast().number();
        if (asked < 0 || newest - asked > pieces.size()) {
            asked = newest - 1;
            given = Math.max(given, asked);
        }
        for (Air.Piece piece : pieces) {
            if (piece.number() <= asked) continue;
            // What's left out was never sent, as while it rests.
            for (int lost = asked + 1; lost < piece.number(); lost++) arrived(lost, LOST);
            asked = piece.number();
            try {
                work.execute(() -> fetch(piece, state.open()));
            } catch (RejectedExecutionException ignored) {
                return;
            }
        }
    }

    private void fetch(Air.Piece piece, byte[] open) {
        byte[] what = LOST;
        for (int i = 0; i < 2 && what == LOST; i++) {
            try {
                if (i > 0) Thread.sleep(700);
                what = Seal.file(Cipher.DECRYPT_MODE, open, Air.nonce(piece.number()), depot.fetch(List.of(piece.place()), piece.hash(), piece.size(), part -> {
                }));
            } catch (IOException | GeneralSecurityException | RuntimeException ignored) {
                // Once more, and then it goes on without it.
            } catch (InterruptedException e) {
                return;
            }
        }
        arrived(piece.number(), what);
    }

    private synchronized void arrived(int number, byte[] what) {
        if (number <= given) return;
        there.put(number, what);
        long now = System.currentTimeMillis();
        if (there.size() == 1) waits = now;
        while (!there.isEmpty() && (there.firstKey() == given + 1 || now - waits > PATIENCE || there.size() > 2)) {
            var next = there.pollFirstEntry();
            given = next.getKey();
            waits = now;
            if (next.getValue() != LOST) to.piece(given, next.getValue());
        }
    }

    void close() {
        work.shutdownNow();
    }
}
