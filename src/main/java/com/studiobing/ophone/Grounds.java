package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.command.argument.BlockArgumentParser;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Remembers what everywhere the player comes by looks like, for Look Around: a {@link Plot} for each chunk. Like the map it only uses what the game has
 * loaded anyway, a little at a time. What's kept is how it was the last time, and nothing about whoever was there.
 */
final class Grounds {
    /** How many chunks each side of a piece has, which is one file. */
    private static final int SIZE = 16;
    /** How often a chunk is looked at again, in ticks: one that the player is next to, and one farther away. */
    private static final int NEAR = 20 * 15, AGAIN = 20 * 120, RINGS = 3;
    private static final int SAVE_EVERY = 20 * 60, KEPT = 24, READY = 500, AT_ONCE = 3, TRIES = 48, VERSION = 1;
    private static final long PATIENCE = 400_000;

    private record Key(String world, int x, int z) {
    }

    private static final class Piece {
        private final Path file;
        /** What's known of each chunk, packed, and when somebody was there, in minutes. All of this only while holding on to the piece. */
        private final byte[][] plots = new byte[SIZE * SIZE][];
        private final int[] seen = new int[SIZE * SIZE];
        private final List<BlockState> states = new ArrayList<>();
        private final Map<BlockState, Integer> numbers = new HashMap<>();
        private boolean unsaved;
        private volatile boolean loaded;
        private int used;

        private Piece(Path file) {
            this.file = file;
        }

        private int number(BlockState state) {
            return numbers.computeIfAbsent(state, one -> {
                states.add(one);
                return states.size() - 1;
            });
        }

        private synchronized BlockState state(int number) {
            return number < states.size() ? states.get(number) : Plot.AIR;
        }
    }

    final Atlas atlas;
    /** Two are enough, and they let everything else go first. */
    final ExecutorService hands = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "oPhone look around");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private final Map<Key, Piece> pieces = new HashMap<>();
    /** The ones that were asked for lately, unpacked. */
    private final Map<Key, CompletableFuture<Plot>> ready = new LinkedHashMap<>(64, 0.75F, true);
    private final Map<Key, Integer> looked = new HashMap<>(), stamps = new HashMap<>();
    private final Queue<Key> changed = new ConcurrentLinkedQueue<>();
    private final AtomicInteger busy = new AtomicInteger();
    private @Nullable Path folder;
    private int ticks, spiral;

    Grounds(Atlas atlas) {
        this.atlas = atlas;
    }

    void enter(@Nullable Path world) {
        pieces.values().forEach(this::save);
        pieces.clear();
        ready.clear();
        looked.clear();
        stamps.clear();
        folder = world == null ? null : world.resolve("around");
    }

    /** Saves everything. The map, which writes it, waits for that. */
    void close() {
        hands.shutdown();
        try {
            hands.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        enter(null);
    }

    // ---------------------------------------------------------------- looking at where the player is

    void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || folder == null) return;
        ticks++;
        for (Key key = changed.poll(); key != null; key = changed.poll()) {
            ready.remove(key);
            stamps.merge(key, 1, Integer::sum);
        }
        String world = Atlas.name(client.world);
        int cx = player.getBlockX() >> 4, cz = player.getBlockZ() >> 4, far = client.options.getClampedViewDistance() + 1, all = (2 * far + 1) * (2 * far + 1);
        long start = System.nanoTime();
        for (int tried = 0; tried < TRIES && busy.get() < AT_ONCE && System.nanoTime() - start < PATIENCE; tried++) {
            spiral = (spiral + 1) % all;
            int[] at = Atlas.spiral(spiral);
            Key key = new Key(world, cx + at[0], cz + at[1]);
            Integer last = looked.get(key);
            if (last != null && ticks - last < (Math.max(Math.abs(at[0]), Math.abs(at[1])) <= RINGS ? NEAR : AGAIN)) continue;
            Piece piece = piece(key);
            if (!piece.loaded) {
                // Its file is on its way, and what's nearest still comes first.
                spiral = -1;
                break;
            }
            Survey survey = Survey.of(client.world, key.x, key.z);
            if (survey == null) continue;
            looked.put(key, ticks);
            busy.incrementAndGet();
            hands.execute(() -> {
                try {
                    keep(piece, key, survey.look());
                } catch (RuntimeException e) {
                    OPhone.LOG.warn("oPhone couldn't remember a place", e);
                } finally {
                    busy.decrementAndGet();
                }
            });
        }
        if (ticks % SAVE_EVERY == 0) {
            pieces.values().forEach(this::save);
            looked.values().removeIf(last -> ticks - last > AGAIN * 2);
            tidy();
        }
    }

    static int now() {
        return (int) (System.currentTimeMillis() / 60_000);
    }

    private void keep(Piece piece, Key key, Plot plot) {
        int at = at(key);
        synchronized (piece) {
            // Nothing but air, like between the islands of the End.
            if (!plot.known() && piece.plots[at] == null) return;
            byte[] now = plot.write(piece::number);
            boolean same = Arrays.equals(now, piece.plots[at]);
            // It doesn't have to be written again every minute just because somebody is still there.
            if (!same || now() - piece.seen[at] > 30) piece.unsaved = true;
            piece.plots[at] = now;
            piece.seen[at] = now();
            if (same) return;
        }
        changed.add(key);
    }

    private static int at(Key key) {
        return Math.floorMod(key.z, SIZE) * SIZE + Math.floorMod(key.x, SIZE);
    }

    // ---------------------------------------------------------------- asking for a place

    /** Goes up whenever a chunk looks different from before. */
    int stamp(String world, int cx, int cz) {
        return stamps.getOrDefault(new Key(world, cx, cz), 0);
    }

    /** When somebody was there the last time, in minutes, or 0 if nobody knows. */
    int seen(String world, int cx, int cz) {
        if (folder == null) return 0;
        Key key = new Key(world, cx, cz);
        Piece piece = piece(key);
        synchronized (piece) {
            return piece.loaded ? piece.seen[at(key)] : 0;
        }
    }

    /** What's known of a chunk, which is {@link Plot#NOTHING} if nobody has been there. @return null while its file is still being read */
    @Nullable CompletableFuture<Plot> plot(String world, int cx, int cz) {
        if (folder == null) return CompletableFuture.completedFuture(Plot.NOTHING);
        Key key = new Key(world, cx, cz);
        CompletableFuture<Plot> had = ready.get(key);
        if (had != null) return had;
        Piece piece = piece(key);
        if (!piece.loaded) return null;
        byte[] kept;
        synchronized (piece) {
            kept = piece.plots[at(key)];
        }
        CompletableFuture<Plot> plot;
        if (kept != null) plot = CompletableFuture.supplyAsync(() -> {
            try {
                return Plot.read(kept, piece::state);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't read what a place looks like", e);
                return Plot.NOTHING;
            }
        }, hands);
        else if (!world.equals(MapsPage.world())) plot = CompletableFuture.completedFuture(Plot.NOTHING);
        else {
            Guess guess = Guess.of(atlas, cx, cz);
            if (guess == null) return null;
            plot = guess.anything() ? CompletableFuture.supplyAsync(guess::plot, hands).exceptionally(e -> {
                OPhone.LOG.warn("oPhone couldn't guess what a place looks like", e);
                return Plot.NOTHING;
            }) : CompletableFuture.completedFuture(Plot.NOTHING);
        }
        ready.put(key, plot);
        for (Iterator<CompletableFuture<Plot>> old = ready.values().iterator(); ready.size() > READY && old.hasNext(); ) {
            old.next();
            old.remove();
        }
        return plot;
    }

    // ---------------------------------------------------------------- the files

    private Piece piece(Key key) {
        Key of = new Key(key.world, Math.floorDiv(key.x, SIZE), Math.floorDiv(key.z, SIZE));
        Piece piece = pieces.get(of);
        if (piece == null) {
            Piece made = new Piece(folder.resolve(of.world.replaceAll("[^a-z0-9_.-]", "_")).resolve(of.x + "." + of.z + ".bin"));
            pieces.put(of, piece = made);
            atlas.work.execute(() -> {
                synchronized (made) {
                    try {
                        if (Files.isRegularFile(made.file)) read(made);
                    } catch (IOException | RuntimeException e) {
                        OPhone.LOG.warn("oPhone couldn't read what places look like", e);
                    }
                }
                made.loaded = true;
            });
        }
        piece.used = ticks;
        return piece;
    }

    private static void read(Piece piece) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(piece.file), 1 << 16))) {
            if (in.readInt() != VERSION) return;
            byte[] names = in.readNBytes(in.readInt());
            try (DataInputStream words = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(names)))) {
                for (int left = words.readInt(); left > 0; left--) {
                    BlockState state = Atlas.state(words.readUTF());
                    // From a mod that's gone. Its number still has to stay taken.
                    piece.states.add(state == null ? Plot.AIR : state);
                    if (state != null) piece.numbers.putIfAbsent(state, piece.states.size() - 1);
                }
            }
            for (int i = 0; i < SIZE * SIZE; i++) {
                int seen = in.readInt(), length = in.readInt();
                if (length == 0) continue;
                byte[] plot = in.readNBytes(length);
                if (plot.length < length) return;
                piece.seen[i] = seen;
                piece.plots[i] = plot;
            }
        }
    }

    private void save(Piece piece) {
        byte[][] plots;
        int[] seen;
        List<BlockState> states;
        synchronized (piece) {
            if (!piece.unsaved) return;
            piece.unsaved = false;
            // What's packed never changes, it's only replaced.
            plots = piece.plots.clone();
            seen = piece.seen.clone();
            states = List.copyOf(piece.states);
        }
        atlas.work.execute(() -> {
            try {
                Files.createDirectories(piece.file.getParent());
                Path half = piece.file.resolveSibling(piece.file.getFileName() + ".new");
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(half), 1 << 16))) {
                    ByteArrayOutputStream names = new ByteArrayOutputStream();
                    try (DataOutputStream words = new DataOutputStream(new DeflaterOutputStream(names))) {
                        words.writeInt(states.size());
                        for (BlockState state : states) words.writeUTF(BlockArgumentParser.stringifyBlockState(state));
                    }
                    out.writeInt(VERSION);
                    out.writeInt(names.size());
                    names.writeTo(out);
                    for (int i = 0; i < plots.length; i++) {
                        out.writeInt(seen[i]);
                        out.writeInt(plots[i] == null ? 0 : plots[i].length);
                        if (plots[i] != null) out.write(plots[i]);
                    }
                }
                Files.move(half, piece.file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save what places look like", e);
            }
        });
    }

    /** Gives up the pieces nobody has needed for a while. */
    private void tidy() {
        if (pieces.size() <= KEPT) return;
        for (Iterator<Piece> all = pieces.values().iterator(); all.hasNext(); ) {
            Piece piece = all.next();
            if (!piece.loaded || ticks - piece.used < SAVE_EVERY) continue;
            save(piece);
            all.remove();
        }
    }
}
