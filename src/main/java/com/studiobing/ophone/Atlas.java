package com.studiobing.ophone;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.registry.Registries;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The map of everywhere the player has been: the world like a little model on a table, seen from the south and from above, with shadows, and see-through
 * where nobody has been. It's made of what the game has loaded anyway, a little at a time, and never asks the server for anything.
 * <p>
 * Places on it are x and v, see {@link Tracer}. What's saved is what each of them shows, and {@link Tiles} has the pictures of that.
 */
final class Atlas {
    /** How many places each side of a piece of the map has. */
    static final int SIZE = 256;
    private static final int TILES_PER_TICK = 6, AGAIN = 20 * 15, SAVE_EVERY = 20 * 60, KEPT = 48;
    /** What looking around may take in a tick, in nanoseconds. */
    private static final long PATIENCE = 1_500_000;
    private static final int CELL = Coast.CELL, CELLS = Coast.CELLS;
    /** It's looked at in tiles of this many places. */
    private static final int STEP = 16, STEPS = SIZE / STEP;

    /** What kind of place it is. The light of it is in the upper half. */
    static final int KNOWN = 1, SIDE = 2, SHADOW = 4, LOOSE = 8;

    /** One piece. */
    static final class Region {
        final int x, v;
        /** For each place which of the faces it has, how high it is, what kind of place it is, and its corners. */
        final short[] looks = new short[SIZE * SIZE], heights = new short[SIZE * SIZE];
        final byte[] kinds = new byte[SIZE * SIZE], corners = new byte[SIZE * SIZE];
        /** All there are. New ones only ever come after the others, so the ones before them can be used in the background. */
        Face[] faces = new Face[64];
        private int count;
        private final Map<Face, Integer> numbers = new HashMap<>();
        private final short[] seen = new short[CELLS * CELLS];
        /** When each tile of it was last different. */
        private final int[] stamps = new int[STEPS * STEPS];
        /** Counts up when there's more to see. */
        private int more;

        private final Path file;
        private boolean unsaved;
        volatile boolean loaded;
        private int used, around = -1;
        private @Nullable Coast coast;

        private Region(int x, int v, Path file) {
            this.x = x;
            this.v = v;
            this.file = file;
        }

        private int look(Face face) {
            Integer had = numbers.get(face);
            if (had != null) return had;
            // There can't be more. That's only possible where every block has a color of its own.
            if (count == 65_535) return count - 1;
            if (count == faces.length) faces = Arrays.copyOf(faces, count * 2);
            Face one = face.copy();
            faces[count] = one;
            numbers.put(one, count);
            return count++;
        }

        /** When a part of it was last different. */
        int stamp(int x, int v, int size) {
            int last = 0;
            for (int j = v / STEP; j <= (v + size - 1) / STEP; j++) for (int i = x / STEP; i <= (x + size - 1) / STEP; i++) last = Math.max(last, stamps[j * STEPS + i]);
            return last;
        }

        /** Whether there's anything to see on a part of it. */
        boolean anything(int x, int v, int size) {
            int left = Math.floorMod(x, SIZE) / CELL, top = Math.floorMod(v, SIZE) / CELL, cells = Math.max(1, size / CELL);
            for (int j = top; j < top + cells; j++) for (int i = left; i < left + cells; i++) if (seen[j * CELLS + i] > 0) return true;
            return false;
        }

        private void see(int at) {
            if ((kinds[at] & KNOWN) == 0 && ++seen[at / SIZE / CELL * CELLS + at % SIZE / CELL] == CELL * CELL) more++;
        }
    }

    final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone map");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    final Looks blocks = new Looks();
    final Tiles tiles = new Tiles(this);
    private final Tracer tracer = new Tracer(blocks);
    private final Map<Long, Region> regions = new HashMap<>();
    /** When each tile of 16 by 16 places was last looked at. */
    private final Map<Long, Integer> looked = new HashMap<>();
    private @Nullable Path world, folder, before;
    private String dimension = "";
    private int ticks, spiral, changes;

    void enter(@Nullable Path world) {
        leave();
        this.world = world;
        dimension = "";
        folder = null;
    }

    private void leave() {
        for (Region region : regions.values()) {
            save(region);
            tiles.forget(region);
        }
        regions.clear();
        looked.clear();
    }

    /** Saves everything and waits for it, for when the game closes. */
    void close() {
        leave();
        work.shutdown();
        try {
            work.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static String name(ClientWorld world) {
        return world.getRegistryKey().getValue().toString();
    }

    // ---------------------------------------------------------------- looking around

    void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || world == null) return;
        String in = name(client.world);
        if (!in.equals(dimension)) {
            leave();
            dimension = in;
            String clean = in.replaceAll("[^a-z0-9_.-]", "_");
            folder = world.resolve("model").resolve(clean);
            before = world.resolve("map").resolve(clean);
        }
        ticks++;
        if (blocks.check()) {
            changes++;
            for (Region region : regions.values()) Arrays.fill(region.stamps, changes);
        }
        tracer.start(client.world);
        int middleX = player.getBlockX() >> 4, middleV = (int) Math.floor(MapsPage.down(player)) >> 4, far = client.options.getClampedViewDistance() + 2, all = (2 * far + 1) * (2 * far + 1);
        long start = System.nanoTime();
        // Goes around in a spiral, so what's near is there first.
        for (int done = 0, tried = 0; done < TILES_PER_TICK && tried < 60 && System.nanoTime() - start < PATIENCE; tried++) {
            spiral = (spiral + 1) % all;
            int[] at = spiral(spiral);
            int x = middleX + at[0], v = middleV + at[1];
            long key = key(x, v);
            Integer last = looked.get(key);
            if (last != null && (ticks - last < AGAIN || System.nanoTime() - start > PATIENCE / 3)) continue;
            if (!scan(x * 16, v * 16)) {
                // Its file is on its way. Going on without it would leave the middle for last.
                spiral = -1;
                break;
            }
            looked.put(key, ticks);
            done++;
        }
        if (ticks % SAVE_EVERY == 0) {
            regions.values().forEach(this::save);
            looked.values().removeIf(last -> ticks - last > AGAIN * 4);
            tidy();
        }
        if (ticks % 20 == 0) tiles.tidy();
    }

    /** The place number n on a square spiral around 0, 0. */
    static int[] spiral(int n) {
        if (n == 0) return new int[]{0, 0};
        int ring = (int) Math.ceil((Math.sqrt(n + 1) - 1) / 2), side = 2 * ring, at = n - (side - 1) * (side - 1), part = at % side;
        return switch (at / side) {
            case 0 -> new int[]{ring, -ring + 1 + part};
            case 1 -> new int[]{ring - 1 - part, ring};
            case 2 -> new int[]{-ring, ring - 1 - part};
            default -> new int[]{-ring + 1 + part, -ring};
        };
    }

    private static long key(int x, int v) {
        return (long) x << 32 | v & 0xFFFFFFFFL;
    }

    /** @return false if the piece it belongs to is still being read */
    private boolean scan(int left, int top) {
        Region region = region(Math.floorDiv(left, SIZE), Math.floorDiv(top, SIZE));
        if (region == null || !region.loaded) return false;
        int from = tracer.highest(left, top);
        boolean changed = false;
        for (int v = top; v < top + 16; v++) {
            for (int x = left; x < left + 16; x++) {
                if (!tracer.trace(x, v, from)) continue;
                int at = Math.floorMod(v, SIZE) * SIZE + Math.floorMod(x, SIZE);
                short look = (short) region.look(tracer.face), height = (short) tracer.y;
                byte kind = (byte) (KNOWN | (tracer.side ? SIDE : 0) | (tracer.shadow ? SHADOW : 0) | (tracer.loose ? LOOSE : 0) | tracer.light << 4), corners = (byte) tracer.corners;
                if (region.kinds[at] == kind && region.looks[at] == look && region.heights[at] == height && region.corners[at] == corners) continue;
                region.see(at);
                region.looks[at] = look;
                region.heights[at] = height;
                region.kinds[at] = kind;
                region.corners[at] = corners;
                changed = true;
            }
        }
        if (changed) {
            region.unsaved = true;
            region.stamps[Math.floorMod(top, SIZE) / STEP * STEPS + Math.floorMod(left, SIZE) / STEP] = ++changes;
        }
        return true;
    }

    // ---------------------------------------------------------------- finding places on it

    /** Where the ground is that's under a place on the map: x, and z. */
    int[] under(int x, int v) {
        Region region = regions.get(key(Math.floorDiv(x, SIZE), Math.floorDiv(v, SIZE)));
        int at = Math.floorMod(v, SIZE) * SIZE + Math.floorMod(x, SIZE);
        if (region == null || !region.loaded || (region.kinds[at] & KNOWN) == 0) return new int[]{x, v + LEVEL + 1};
        return new int[]{x, v + region.heights[at] + ((region.kinds[at] & SIDE) == 0 ? 1 : 0)};
    }

    /** The other way around: how far down the map the top of the ground is, or where it would be at the height of the sea. */
    int show(int x, int z) {
        Integer top = top(x, z);
        return z - (top == null ? LEVEL : top) - 1;
    }

    /** The highest block there that's on the map, or null where nobody has been yet. */
    @Nullable Integer top(int x, int z) {
        for (int y = 319; y >= -64; y--) {
            int v = z - y - 1;
            Region region = regions.get(key(Math.floorDiv(x, SIZE), Math.floorDiv(v, SIZE)));
            if (region == null || !region.loaded) continue;
            int at = Math.floorMod(v, SIZE) * SIZE + Math.floorMod(x, SIZE);
            if ((region.kinds[at] & (KNOWN | SIDE)) == KNOWN && region.heights[at] == y) return y;
        }
        return null;
    }

    /** What most of the ground is at, for what nobody knows better. */
    static final int LEVEL = 63;

    // ---------------------------------------------------------------- the pieces

    @Nullable Region region(int x, int v) {
        if (folder == null) return null;
        Region region = regions.get(key(x, v));
        if (region == null) {
            Region made = new Region(x, v, folder.resolve(x + "." + v + ".gz"));
            Path flat = before;
            work.execute(() -> {
                try {
                    if (Files.isRegularFile(made.file)) read(made);
                    else if (flat != null && Files.isDirectory(flat)) flat(made, flat);
                } catch (IOException | RuntimeException e) {
                    OPhone.LOG.warn("oPhone couldn't read a piece of the map", e);
                }
                made.loaded = true;
            });
            regions.put(key(x, v), region = made);
        }
        region.used = ticks;
        return region;
    }

    /** The first one had only four colors for every place, which is what's still shown there until somebody comes by again. */
    private static final int VERSION = 2, COLORS = 1;

    private void read(Region region) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(region.file), 1 << 16), 1 << 16))) {
            int version = in.readInt();
            if (version != VERSION && version != COLORS) return;
            BlockState[] states = new BlockState[version == COLORS ? 0 : in.readInt()];
            for (int i = 0; i < states.length; i++) states[i] = state(in.readUTF());
            Face[] faces = new Face[in.readInt()];
            for (int i = 0; i < faces.length; i++) {
                Face face = Face.plain(in.readInt(), in.readInt(), in.readInt(), in.readInt());
                int count = version == COLORS ? 0 : in.readByte();
                Face blocks = new Face();
                boolean all = count > 0;
                for (int j = 0; j < count; j++) {
                    BlockState state = states[in.readInt()];
                    int how = in.readByte(), way = in.readByte(), deep = in.readByte();
                    int[] tints = new int[in.readByte()];
                    for (int k = 0; k < tints.length; k++) tints[k] = in.readInt();
                    // From a mod that's gone.
                    if (state == null) all = false;
                    else if (j < Face.MOST) blocks.add(state, how == 1, way, deep, tints);
                }
                faces[i] = all ? blocks : face;
            }
            byte[] looks = in.readNBytes(SIZE * SIZE * 2), heights = in.readNBytes(SIZE * SIZE * 2), kinds = in.readNBytes(SIZE * SIZE), corners = in.readNBytes(SIZE * SIZE);
            if (corners.length < SIZE * SIZE) return;
            ByteBuffer.wrap(heights).asShortBuffer().get(region.heights);
            System.arraycopy(corners, 0, region.corners, 0, corners.length);
            // Only the ones that are still on it.
            int[] now = new int[faces.length];
            for (int i = 0; i < kinds.length; i++) {
                int look = (looks[i * 2] & 255) << 8 | looks[i * 2 + 1] & 255;
                if ((kinds[i] & KNOWN) == 0 || look >= faces.length) continue;
                if (now[look] == 0) now[look] = region.look(faces[look]) + 1;
                region.looks[i] = (short) (now[look] - 1);
                region.see(i);
                region.kinds[i] = kinds[i];
            }
        }
    }

    static @Nullable BlockState state(String name) {
        try {
            return BlockArgumentParser.block(Registries.BLOCK, name, false).blockState();
        } catch (CommandSyntaxException | RuntimeException e) {
            return null;
        }
    }

    /** From before the map had any depth: 512 by 512 blocks in the colors of the game's own maps. It's as if all of that was as high as the sea. */
    private static void flat(Region region, Path folder) throws IOException {
        int old = 512, left = region.x * SIZE, from = region.v * SIZE + LEVEL + 1;
        for (int oz = Math.floorDiv(from, old); oz <= Math.floorDiv(from + SIZE - 1, old); oz++) {
            Path file = folder.resolve(Math.floorDiv(left, old) + "." + oz + ".gz");
            if (!Files.isRegularFile(file)) continue;
            byte[] colors;
            try (var in = new GZIPInputStream(Files.newInputStream(file))) {
                colors = in.readNBytes(old * old);
            }
            if (colors.length < old * old) continue;
            for (int z = Math.max(from, oz * old); z < Math.min(from + SIZE, (oz + 1) * old); z++) {
                for (int x = left; x < left + SIZE; x++) {
                    int color = colors[Math.floorMod(z, old) * old + Math.floorMod(x, old)] & 255, at = (z - from) * SIZE + x - left;
                    if (color < 4) continue;
                    int one = 0xFF000000 | flat(color);
                    region.see(at);
                    region.looks[at] = (short) region.look(Face.plain(one, one, one, one));
                    region.heights[at] = LEVEL;
                    region.kinds[at] = KNOWN;
                }
            }
        }
    }

    /** The game's own maps are much brighter than what the blocks look like from here. */
    private static int flat(int color) {
        MapColor of = MapColor.get(color >> 2);
        int now = of == MapColor.PALE_GREEN ? 0x4F7A35 : of == MapColor.WATER_BLUE ? 0x4871C6 : of == MapColor.DARK_GREEN ? 0x2C531B : MapColor.getRenderColor(color) & 0xFFFFFF;
        return Canvas.mix(0xFF000000, now | 0xFF000000, now == (MapColor.getRenderColor(color) & 0xFFFFFF) ? 0.85F : 0.8F + 0.1F * (color & 1)) & 0xFFFFFF;
    }

    private void save(Region region) {
        if (!region.unsaved) return;
        region.unsaved = false;
        Face[] faces = region.faces;
        int count = region.count;
        ByteBuffer places = ByteBuffer.allocate(SIZE * SIZE * 6);
        places.asShortBuffer().put(region.looks).put(region.heights);
        places.position(SIZE * SIZE * 4).put(region.kinds).put(region.corners);
        work.execute(() -> {
            try {
                Files.createDirectories(region.file.getParent());
                Path half = region.file.resolveSibling(region.file.getFileName() + ".new");
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(half), 1 << 16), 1 << 16))) {
                    write(out, faces, count);
                    out.write(places.array());
                }
                Files.move(half, region.file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't save a piece of the map", e);
            }
        });
    }

    /** Which blocks can be seen, by their names, and four colors of each face for when one of them doesn't exist anymore. */
    private void write(DataOutputStream out, Face[] faces, int count) throws IOException {
        Map<BlockState, Integer> states = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) for (int j = 0; j < faces[i].count(); j++) states.putIfAbsent(faces[i].block(j), states.size());
        out.writeInt(VERSION);
        out.writeInt(states.size());
        for (BlockState state : states.keySet()) out.writeUTF(BlockArgumentParser.stringifyBlockState(state));
        out.writeInt(count);
        for (int i = 0; i < count; i++) {
            Face face = faces[i];
            for (int color : blocks.picture(face)[3]) out.writeInt(color);
            out.writeByte(face.count());
            for (int j = 0; j < face.count(); j++) {
                int[] tints = face.tints(j);
                out.writeInt(states.get(face.block(j)));
                out.writeByte(face.lower(j) ? 1 : 0);
                out.writeByte(face.way(j));
                out.writeByte(face.deep(j));
                out.writeByte(tints.length);
                for (int tint : tints) out.writeInt(tint);
            }
        }
    }

    /** Gives up the pieces that are far away. */
    private void tidy() {
        if (regions.size() <= KEPT) return;
        for (Iterator<Region> all = regions.values().iterator(); all.hasNext(); ) {
            Region region = all.next();
            if (!region.loaded || ticks - region.used < SAVE_EVERY) continue;
            save(region);
            tiles.forget(region);
            all.remove();
        }
    }

    // ---------------------------------------------------------------- what its pictures need

    /** The one that a place next to a piece is on, or null if nobody has been there. */
    @Nullable Region beside(Region region, int x, int v) {
        Region next = regions.get(key(region.x + Math.floorDiv(x, SIZE), region.v + Math.floorDiv(v, SIZE)));
        return next == null || !next.loaded ? null : next;
    }

    /** Where it ends, which also depends on what's known next to it. */
    Coast coast(Region region) {
        int around = 0;
        for (int i = 0; i < 9; i++) {
            Region next = i == 4 ? region : region(region.x + i % 3 - 1, region.v + i / 3 - 1);
            around = around * 31 + (next == null || !next.loaded ? -1 : next.more);
        }
        if (region.coast == null || around != region.around) {
            region.around = around;
            region.coast = new Coast((i, j) -> {
                Region of = regions.get(key(region.x + Math.floorDiv(i, CELLS), region.v + Math.floorDiv(j, CELLS)));
                return of != null && of.loaded && of.seen[Math.floorMod(j, CELLS) * CELLS + Math.floorMod(i, CELLS)] == CELL * CELL;
            });
        }
        return region.coast;
    }
}
