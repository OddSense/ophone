package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LightType;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Looks at the world from the south and from above, halfway between the two. From there, the top and the south side of every block are equally high, so
 * each place on the map is exactly one of them. A place on the map is x and v, where v is how far south something is minus how high it is.
 */
final class Tracer {
    /** How high the sun is, and how far to the south, for each block toward it. It's in the west. */
    private static final float SUN_UP = 1.05F, SUN_SOUTH = 0.4F;
    private static final int LONGEST_SHADOW = 26;

    private final Looks looks;
    private ClientWorld world;
    private int bottom, top;
    /** There's a roof over the whole world, which has to be looked through. */
    private boolean roofed;
    private final Map<Long, Chunk> chunks = new HashMap<>();
    private long lastKey = Long.MIN_VALUE;
    private @Nullable Chunk last;
    private final BlockPos.Mutable at = new BlockPos.Mutable();

    /** What's at a place: its four colors, how high it is, whether it's a side, and the light there. */
    final int[] colors = new int[4];
    private final int[] ground = new int[4];
    int y, light;
    boolean side, shadow;
    /** How deep each of its corners is between other blocks, two bits for each. */
    int corners;

    Tracer(Looks looks) {
        this.looks = looks;
    }

    /** Chunks can be gone in the next tick. */
    void start(ClientWorld world) {
        this.world = world;
        bottom = world.getBottomY();
        roofed = world.getDimension().hasCeiling();
        top = roofed ? bottom + world.getDimension().logicalHeight() : world.getTopYInclusive() + 1;
        chunks.clear();
        lastKey = Long.MIN_VALUE;
        last = null;
    }

    private @Nullable Chunk chunk(int x, int z) {
        long key = (long) x << 32 | z & 0xFFFFFFFFL;
        if (key == lastKey) return last;
        lastKey = key;
        if (!chunks.containsKey(key)) chunks.put(key, world.getChunkManager().getChunk(x, z, ChunkStatus.FULL, false));
        return last = chunks.get(key);
    }

    private BlockState state(int x, int y, int z) {
        Chunk chunk = y < bottom || y >= top ? null : chunk(x >> 4, z >> 4);
        if (chunk == null) return Blocks.AIR.getDefaultState();
        ChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
        return section.isEmpty() ? Blocks.AIR.getDefaultState() : section.getBlockState(x & 15, y & 15, z & 15);
    }

    private static int surface(Chunk chunk, int x, int z) {
        return chunk.sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x & 15, z & 15);
    }

    /** From where on something could be in the way in a column of the map. */
    int highest(int x, int v) {
        if (roofed) return top - 1;
        int most = bottom;
        for (int z = v + bottom >> 4; z <= v + 16 + top >> 4; z++) {
            Chunk chunk = chunk(x >> 4, z);
            if (chunk == null) continue;
            int up = bottom + (chunk.getHighestNonEmptySection() + 1) * 16;
            // This part of it is only seen from as high as it's far south.
            most = Math.max(most, Math.min(up, z * 16 + 16 - v));
        }
        return Math.min(most, top - 1);
    }

    /** @return whether anybody can know what's there */
    boolean trace(int x, int v, int from) {
        boolean gone = false, roof = roofed;
        BlockState flat = null;
        Looks.Look flatLook = null;
        for (int y = from; y >= bottom; y--) {
            // Down through the top of one block, then on through the side of the one behind it.
            for (int part = 0; part < 2; part++) {
                int z = v + y + 1 - part;
                Chunk chunk = chunk(x >> 4, z >> 4);
                if (chunk == null) {
                    if (roofed) return false;
                    gone = true;
                    flat = null;
                    continue;
                }
                if (!roofed && y > surface(chunk, x, z)) {
                    gone = false;
                    flat = null;
                    continue;
                }
                BlockState state = state(x, y, z);
                Looks.Look look = looks.of(state);
                if (roof) {
                    roof = look.kind() != Looks.Kind.NOTHING;
                    continue;
                }
                boolean fromTop = part == 0;
                if (look.kind() == Looks.Kind.NOTHING || look.kind() == Looks.Kind.PLANT && fromTop) {
                    gone = false;
                    if (!fromTop) flat = null;
                    continue;
                }
                if (look.kind() == Looks.Kind.THIN) {
                    // It belongs to the top of the block below, which is next.
                    if (!fromTop) {
                        flat = state;
                        flatLook = look;
                    }
                    continue;
                }
                // Straight into the ground from where nothing's loaded. That's inside of a hill and not what it looks like.
                if (gone) return false;
                hit(state, look, x, y, z, fromTop, flat, flatLook);
                return true;
            }
        }
        if (gone) return false;
        nothing();
        return true;
    }

    /** The void, or the inside of the Nether's rock. */
    private void nothing() {
        java.util.Arrays.fill(colors, roofed ? 0xFF1A1012 : 0xFF0B0913);
        y = bottom;
        light = 0;
        side = shadow = false;
        corners = 0;
    }

    private void hit(BlockState state, Looks.Look look, int x, int y, int z, boolean fromTop, @Nullable BlockState flat, Looks.@Nullable Look flatLook) {
        this.y = y;
        side = !fromTop;
        at.set(x, y, z);
        int glow = look.glow();
        if (look.kind() == Looks.Kind.WATER) {
            int deep = 1;
            BlockState below = state(x, y - 1, z);
            while (deep < 14 && looks.of(below).kind() == Looks.Kind.WATER) below = state(x, y - ++deep, z);
            Looks.Look floor = looks.of(below);
            if (floor.kind() == Looks.Kind.NOTHING) java.util.Arrays.fill(ground, 0xFF20304A);
            else looks.colors(below, floor, true, world, at, ground);
            looks.water(world, at, ground, fromTop ? deep : 14, colors);
        } else if (fromTop && flat != null) {
            looks.colors(flat, flatLook, true, world, at.up(), colors);
            glow = Math.max(glow, flatLook.glow());
        } else looks.colors(state, look, fromTop, world, at, colors);

        int ox = x, oy = fromTop ? y + 1 : y, oz = fromTop ? z : z + 1;
        light = glow > 0 ? Math.max(glow, 12) : world.getLightLevel(LightType.BLOCK, at.set(ox, oy, oz));
        corners = look.kind() == Looks.Kind.PLANT ? 0 : corners(ox, oy, oz, fromTop);
        shadow = !roofed && shadow(x + 0.5F, fromTop ? y + 1.01F : y + 0.5F, fromTop ? z + 0.5F : z + 1.01F);
    }

    private boolean full(int x, int y, int z) {
        return looks.of(state(x, y, z)).shades();
    }

    /** The way the game itself darkens corners: by the three blocks around each one. */
    private int corners(int x, int y, int z, boolean fromTop) {
        boolean west = full(x - 1, y, z), east = full(x + 1, y, z);
        boolean before = fromTop ? full(x, y, z - 1) : full(x, y + 1, z), after = fromTop ? full(x, y, z + 1) : full(x, y - 1, z);
        int all = 0;
        for (int i = 0; i < 4; i++) {
            boolean one = (i & 1) == 0 ? west : east, two = i < 2 ? before : after;
            int dx = (i & 1) * 2 - 1, d = i < 2 ? -1 : 1;
            boolean corner = fromTop ? full(x + dx, y, z + d) : full(x + dx, y - d, z);
            all |= (one && two ? 3 : (one ? 1 : 0) + (two ? 1 : 0) + (corner ? 1 : 0)) << i * 2;
        }
        return all;
    }

    private boolean shadow(float x, float y, float z) {
        for (int i = 1; i <= LONGEST_SHADOW; i++) {
            float height = y + (i - 0.5F) * SUN_UP;
            int bx = (int) Math.floor(x - i + 0.5F), by = (int) Math.floor(height), bz = (int) Math.floor(z + (i - 0.5F) * SUN_SOUTH);
            Chunk chunk = chunk(bx >> 4, bz >> 4);
            if (chunk == null || by > surface(chunk, bx, bz)) continue;
            if (full(bx, by, bz)) return true;
        }
        return false;
    }
}
