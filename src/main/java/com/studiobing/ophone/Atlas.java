package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.world.ClientWorld;
import org.jspecify.annotations.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The map of everywhere the player has been: the world like a little model on a table, seen from the south and from above, with shadows, and see-through
 * where nobody has been. It's made of what the game has loaded anyway, a little at a time, and never asks the server for anything.
 * <p>
 * Places on it are x and v, see {@link Tracer}. What's saved is what each of them shows. The picture of that is made in the background.
 */
final class Atlas {
    /** How many places each side of a piece of the map has, and how many pixels of its picture. */
    static final int SIZE = 256, WIDE = SIZE * 2;
    private static final int TILES_PER_TICK = 6, AGAIN = 20 * 15, SAVE_EVERY = 20 * 60, KEPT = 48;
    /** The least time between two pictures of the same piece, in milliseconds, and what looking around may take in a tick, in nanoseconds. */
    private static final int SLOWLY = 900;
    private static final long PATIENCE = 1_500_000;
    /** What's known starts and ends in steps of this many places. */
    private static final int CELL = 8, CELLS = SIZE / CELL;
    /** How many of those steps away something unknown still counts for the shape of the edge. */
    private static final int AROUND = 7;

    private static final int KNOWN = 1, SIDE = 2, SHADOW = 4;

    /** One piece. */
    static final class Region {
        final int x, v;
        /** For each place which of the looks it has, how high it is, what kind of place it is with its light in the upper half, and its corners. */
        private final short[] looks = new short[SIZE * SIZE], heights = new short[SIZE * SIZE];
        private final byte[] kinds = new byte[SIZE * SIZE], corners = new byte[SIZE * SIZE];
        /** All looks there are, each with four colors. */
        private int[] colors = new int[256];
        private int count;
        private final Map<Long, Integer> numbers = new HashMap<>();
        private final short[] seen = new short[CELLS * CELLS];
        /** Counts up when there's more to see. */
        private int more;

        private final Path file;
        private boolean unsaved, redraw = true, busy;
        private volatile boolean loaded;
        private int used, around = -1;
        private long drawn = -SLOWLY, came;
        private @Nullable GpuTexture texture, glow;
        private @Nullable GpuTextureView view, glowView;

        private Region(int x, int v, Path file) {
            this.x = x;
            this.v = v;
            this.file = file;
        }

        private int look(int a, int b, int c, int d) {
            long key = ((a * 31L + b) * 1_000_003L + c) * 1_000_003L + d;
            Integer had = numbers.get(key);
            if (had != null) return had;
            // There can't be more. That's only possible where every block has a color of its own.
            if (count == 65_535) return count - 1;
            if (colors.length < (count + 1) * 4) colors = Arrays.copyOf(colors, colors.length * 2);
            colors[count * 4] = a;
            colors[count * 4 + 1] = b;
            colors[count * 4 + 2] = c;
            colors[count * 4 + 3] = d;
            numbers.put(key, count);
            return count++;
        }

        private void see(int at) {
            if ((kinds[at] & KNOWN) == 0 && ++seen[at / SIZE / CELL * CELLS + at % SIZE / CELL] == CELL * CELL) more++;
        }
    }

    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone map");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private final ConcurrentLinkedQueue<Painted> painted = new ConcurrentLinkedQueue<>();
    private final Looks blocks = new Looks();
    private final Tracer tracer = new Tracer(blocks);
    private final Map<Long, Region> regions = new HashMap<>();
    /** When each tile of 16 by 16 places was last looked at. */
    private final Map<Long, Integer> looked = new HashMap<>();
    private @Nullable Path world, folder, before;
    private String dimension = "";
    private int ticks, spiral;

    void enter(@Nullable Path world) {
        leave();
        this.world = world;
        dimension = "";
        folder = null;
    }

    private void leave() {
        for (Region region : regions.values()) {
            save(region);
            forget(region);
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
        blocks.check();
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
                int[] c = tracer.colors;
                short look = (short) region.look(c[0], c[1], c[2], c[3]), height = (short) tracer.y;
                byte kind = (byte) (KNOWN | (tracer.side ? SIDE : 0) | (tracer.shadow ? SHADOW : 0) | tracer.light << 4), corners = (byte) tracer.corners;
                if (region.kinds[at] == kind && region.looks[at] == look && region.heights[at] == height && region.corners[at] == corners) continue;
                region.see(at);
                region.looks[at] = look;
                region.heights[at] = height;
                region.kinds[at] = kind;
                region.corners[at] = corners;
                changed = true;
            }
        }
        if (changed) region.unsaved = region.redraw = true;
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

    private @Nullable Region region(int x, int v) {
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

    private static final int VERSION = 1;

    private static void read(Region region) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(region.file), 1 << 16))) {
            if (in.readInt() != VERSION) return;
            int count = in.readInt();
            byte[] colors = in.readNBytes(count * 16), looks = in.readNBytes(SIZE * SIZE * 2), heights = in.readNBytes(SIZE * SIZE * 2), kinds = in.readNBytes(SIZE * SIZE), corners = in.readNBytes(SIZE * SIZE);
            if (corners.length < SIZE * SIZE) return;
            int[] all = new int[count * 4];
            ByteBuffer.wrap(colors).asIntBuffer().get(all);
            for (int i = 0; i < count; i++) region.look(all[i * 4], all[i * 4 + 1], all[i * 4 + 2], all[i * 4 + 3]);
            ByteBuffer.wrap(looks).asShortBuffer().get(region.looks);
            ByteBuffer.wrap(heights).asShortBuffer().get(region.heights);
            System.arraycopy(corners, 0, region.corners, 0, corners.length);
            for (int i = 0; i < kinds.length; i++) {
                if ((kinds[i] & KNOWN) == 0 || (region.looks[i] & 0xFFFF) >= region.count) continue;
                region.see(i);
                region.kinds[i] = kinds[i];
            }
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
                    region.looks[at] = (short) region.look(one, one, one, one);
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
        ByteBuffer all = ByteBuffer.allocate(8 + region.count * 16 + SIZE * SIZE * 6);
        all.putInt(VERSION).putInt(region.count);
        for (int i = 0; i < region.count * 4; i++) all.putInt(region.colors[i]);
        for (short look : region.looks) all.putShort(look);
        for (short height : region.heights) all.putShort(height);
        all.put(region.kinds).put(region.corners);
        work.execute(() -> {
            try {
                Files.createDirectories(region.file.getParent());
                Path half = region.file.resolveSibling(region.file.getFileName() + ".new");
                try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(half), 1 << 16))) {
                    out.write(all.array());
                }
                Files.move(half, region.file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't save a piece of the map", e);
            }
        });
    }

    /** Gives up the pieces that are far away. */
    private void tidy() {
        if (regions.size() <= KEPT) return;
        for (Iterator<Region> all = regions.values().iterator(); all.hasNext(); ) {
            Region region = all.next();
            if (!region.loaded || region.busy || ticks - region.used < SAVE_EVERY) continue;
            save(region);
            forget(region);
            all.remove();
        }
    }

    private void forget(Region region) {
        for (AutoCloseable one : new AutoCloseable[]{region.view, region.glowView, region.texture, region.glow}) {
            try {
                if (one != null) one.close();
            } catch (Exception e) {
                OPhone.LOG.warn("oPhone couldn't give up a piece of the map", e);
            }
        }
        region.view = region.glowView = null;
        region.texture = region.glow = null;
    }

    // ---------------------------------------------------------------- their pictures

    /** What a piece looks like by day, what's lit in it at night, and how far it has come in, from 0 to 1. */
    record Picture(GpuTextureView day, @Nullable GpuTextureView glow, float in) {
    }

    /** What one looks like, or null as long as it's still being made. */
    @Nullable Picture picture(int x, int v) {
        for (Painted done; (done = painted.poll()) != null; ) upload(done);
        Region region = region(x, v);
        if (region == null || !region.loaded) return null;
        // Its edges depend on what's known next to it.
        int around = 0;
        for (int i = 0; i < 9; i++) {
            Region next = i == 4 ? region : region(x + i % 3 - 1, v + i / 3 - 1);
            around = around * 31 + (next == null || !next.loaded ? -1 : next.more);
        }
        long now = net.minecraft.util.Util.getMeasuringTimeMs();
        if (!region.busy && (region.redraw || around != region.around) && now - region.drawn > SLOWLY) {
            region.busy = true;
            region.redraw = false;
            region.around = around;
            region.drawn = now;
            boolean[] known = new boolean[(CELLS + 2 * AROUND) * (CELLS + 2 * AROUND)];
            for (int j = -AROUND; j < CELLS + AROUND; j++) {
                for (int i = -AROUND; i < CELLS + AROUND; i++) {
                    Region of = regions.get(key(x + Math.floorDiv(i, CELLS), v + Math.floorDiv(j, CELLS)));
                    known[(j + AROUND) * (CELLS + 2 * AROUND) + i + AROUND] = of != null && of.loaded && of.seen[Math.floorMod(j, CELLS) * CELLS + Math.floorMod(i, CELLS)] == CELL * CELL;
                }
            }
            Job job = new Job(region, region.looks.clone(), region.kinds.clone(), region.corners.clone(), region.colors.clone(), known);
            work.execute(() -> {
                try {
                    painted.add(paint(job));
                } catch (RuntimeException e) {
                    OPhone.LOG.warn("oPhone couldn't draw a piece of the map", e);
                }
            });
        }
        return region.view == null ? null : new Picture(region.view, region.glowView, Math.min(1, (now - region.came) / 260F));
    }

    private record Job(Region region, short[] looks, byte[] kinds, byte[] corners, int[] colors, boolean[] known) {
    }

    private record Painted(Region region, List<NativeImage> day, @Nullable List<NativeImage> glow) {
    }

    private void upload(Painted done) {
        Region region = done.region;
        region.busy = false;
        // It was given up in the meantime.
        if (regions.get(key(region.x, region.v)) == region) {
            if (region.texture == null) {
                region.texture = texture();
                region.view = RenderSystem.getDevice().createTextureView(region.texture);
                region.came = net.minecraft.util.Util.getMeasuringTimeMs();
            }
            write(region.texture, done.day);
            if (done.glow != null) {
                if (region.glow == null) {
                    region.glow = texture();
                    region.glowView = RenderSystem.getDevice().createTextureView(region.glow);
                }
                write(region.glow, done.glow);
            }
        }
        done.day.forEach(NativeImage::close);
        if (done.glow != null) done.glow.forEach(NativeImage::close);
    }

    private static final int LEVELS = 4;

    private static GpuTexture texture() {
        return RenderSystem.getDevice().createTexture("oPhone map", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, WIDE, WIDE, 1, LEVELS);
    }

    private static void write(GpuTexture texture, List<NativeImage> sizes) {
        for (int i = 0; i < sizes.size(); i++) RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, sizes.get(i), i, 0, 0, 0, WIDE >> i, WIDE >> i, 0, 0);
    }

    private static List<NativeImage> sizes(NativeImage first) {
        List<NativeImage> all = new ArrayList<>(List.of(first));
        while (all.size() < LEVELS) all.add(Art.half(all.getLast()));
        return all;
    }

    /** How bright a corner is with none, one, two, or three blocks around it. */
    private static final float[] DEEP = {1, 0.87F, 0.76F, 0.66F};

    private static Painted paint(Job job) {
        NativeImage day = new NativeImage(WIDE, WIDE, false), glow = null;
        float[] edge = edges(job.known);
        for (int v = 0; v < WIDE; v++) {
            for (int x = 0; x < WIDE; x++) {
                int at = (v >> 1) * SIZE + (x >> 1), kind = job.kinds[at];
                float there = (kind & KNOWN) == 0 ? 0 : there(edge, x, v);
                // The color of the paper below, so nothing dark comes in when it's made smaller.
                int land = 0xFFFFFF;
                if (there > 0) {
                    int part = (v & 1) << 1 | x & 1, color = job.colors[(job.looks[at] & 0xFFFF) * 4 + part];
                    float light = DEEP[job.corners[at] >> part * 2 & 3] * ((kind & SIDE) != 0 ? 0.8F : 1.06F), red = light * 1.02F, blue = light * 0.98F;
                    if ((kind & SHADOW) != 0) {
                        // Only the sky's own light gets there.
                        red *= 0.58F;
                        light *= 0.66F;
                        blue *= 0.8F;
                    }
                    // A little stronger than the blocks are, like the paint on a model.
                    float gray = ((color >> 16 & 255) * 0.3F + (color >> 8 & 255) * 0.59F + (color & 255) * 0.11F) * (1 - STRONG);
                    land = part(color >> 16, gray, red) << 16 | part(color >> 8, gray, light) << 8 | part(color, gray, blue);
                    int lit = kind >> 4 & 15;
                    if (lit > 1) {
                        if (glow == null) glow = new NativeImage(WIDE, WIDE, true);
                        float strong = lit / 15F;
                        glow.setColorArgb(x, v, Math.round(255 * strong * (0.35F + 0.65F * strong) * there) << 24 | part(color >> 16, 0, 1.12F / STRONG) << 16 | part(color >> 8, 0, 0.98F / STRONG) << 8 | part(color, 0, 0.72F / STRONG));
                    }
                }
                day.setColorArgb(x, v, Math.round(255 * there) << 24 | land);
            }
        }
        return new Painted(job.region, sizes(day), glow == null ? null : sizes(glow));
    }

    private static final float STRONG = 1.22F;

    private static int part(int color, float gray, float light) {
        return Math.clamp(Math.round(((color & 255) * STRONG + gray) * light), 0, 255);
    }

    /** At each corner of a cell how many cells away the next one is that isn't known, and how much of what's around there isn't. */
    private static float[] edges(boolean[] known) {
        int across = CELLS + 1, wide = CELLS + 2 * AROUND;
        float[] edge = new float[across * across * 2], weights = new float[AROUND * 2];
        float all = 0;
        for (int i = 0; i < weights.length; i++) {
            float off = i - AROUND + 0.5F;
            all += weights[i] = (float) Math.exp(-off * off / 2 / 2.4F / 2.4F);
        }
        boolean clear = true;
        for (boolean one : known) clear &= one;
        for (int j = 0; j < across; j++) {
            for (int i = 0; i < across; i++) {
                float next = 9, part = 0;
                if (!clear) for (int b = 0; b < AROUND * 2; b++) {
                    for (int a = 0; a < AROUND * 2; a++) {
                        if (known[(j + b) * wide + i + a]) continue;
                        float dx = Math.max(0, Math.abs(a - AROUND + 0.5F) - 0.5F), dy = Math.max(0, Math.abs(b - AROUND + 0.5F) - 0.5F);
                        next = Math.min(next, (float) Math.sqrt(dx * dx + dy * dy));
                        part += weights[a] * weights[b];
                    }
                }
                edge[(j * across + i) * 2] = next;
                edge[(j * across + i) * 2 + 1] = part / all / all;
            }
        }
        return edge;
    }

    /** How much of a place is shown: all or nothing, except right on the edge, which goes around what's known in one smooth line. */
    private static float there(float[] edge, int x, int v) {
        float part = at(edge, x, v, 1);
        return part <= 0 ? 1 : Math.clamp(Math.min((at(edge, x, v, 0) - 0.9F) * 10, (0.3F - part) / 0.016F), 0, 1);
    }

    private static float at(float[] edge, int x, int v, int which) {
        int step = CELL * 2, across = CELLS + 1, i = (v / step * across + x / step) * 2 + which, below = i + across * 2;
        float px = (x % step + 0.5F) / step, py = (v % step + 0.5F) / step, up = edge[i] + (edge[i + 2] - edge[i]) * px, down = edge[below] + (edge[below + 2] - edge[below]) * px;
        return up + (down - up) * py;
    }
}
