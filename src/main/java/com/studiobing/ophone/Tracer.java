package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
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
    /** How far down it's looked through what has holes in it. */
    private static final int FARTHEST = 32;
    private static final BlockState AIR = Blocks.AIR.getDefaultState();

    private final Looks looks;
    private ClientWorld world;
    private int bottom, top;
    /** There's a roof over the whole world, which has to be looked through. */
    private boolean roofed;
    private final Map<Long, Chunk> chunks = new HashMap<>();
    private long lastKey = Long.MIN_VALUE;
    private @Nullable Chunk last;
    private final BlockPos.Mutable at = new BlockPos.Mutable();

    /** What's at a place: all that can be seen of it, how high it is, whether it's a side, and the light there. */
    final Face face = new Face();
    int y, light;
    boolean side, shadow;
    /** Whether it doesn't fill its place, like a fence, so there's no edge around it. */
    boolean loose;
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
        if (chunk == null) return AIR;
        ChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
        return section.isEmpty() ? AIR : section.getBlockState(x & 15, y & 15, z & 15);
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

    /** What fills most of the place, which is what the light falls on. */
    private int onX, onY, onZ, glow;
    private boolean onTop, grows;
    private float most, clear;

    /** @return whether anybody can know what's there */
    boolean trace(int x, int v, int from) {
        face.clear();
        boolean gone = false, roof = roofed, hit = false;
        BlockState before = AIR;
        most = glow = 0;
        clear = 1;
        for (int y = from; y >= bottom; y--) {
            // Down through the top of one block, then on through the side of the one behind it.
            for (int part = 0; part < 2; part++) {
                boolean fromTop = part == 0;
                int z = v + y + 1 - part;
                Chunk chunk = chunk(x >> 4, z >> 4);
                if (chunk == null) {
                    if (hit) return done();
                    if (roofed) return false;
                    gone = true;
                    continue;
                }
                if (!roofed && y > surface(chunk, x, z)) {
                    gone = false;
                    before = AIR;
                    continue;
                }
                BlockState state = state(x, y, z);
                Looks.Look look = looks.of(state);
                Looks.Kind kind = look.kind();
                if (roof) {
                    roof = kind != Looks.Kind.NOTHING;
                    continue;
                }
                if (kind == Looks.Kind.NOTHING || kind == Looks.Kind.PLANT && fromTop) gone = false;
                if (kind == Looks.Kind.NOTHING) {
                    before = state;
                    continue;
                }
                // What lies flat belongs to the top of the block below, which is next, and what stands there is only as high as its side.
                boolean firm = kind != Looks.Kind.THIN && !(kind == Looks.Kind.PLANT && fromTop);
                // Straight into the ground from where nothing's loaded. That's inside of a hill and not what it looks like.
                if (gone && firm) return false;
                at.set(x, y, z);
                boolean water = kind == Looks.Kind.WATER;
                int way = water ? 0 : looks.way(state, look, at);
                Looks.Half half = look.halves()[way][part];
                if (firm && !hit) {
                    hit = true;
                    this.y = y;
                    side = !fromTop;
                    loose = !water && half.covers() < 0.9F;
                }
                if (water) {
                    water(state, x, y, z, fromTop);
                    on(x, y, z, fromTop, false, 1, look.glow());
                    return done();
                }
                // Between two blocks of glass there's nothing to be seen.
                if (half.covers() > 0 && (half.full() || !state.isSideInvisible(before, fromTop ? Direction.UP : Direction.SOUTH))) {
                    face.add(state, !fromTop, way, 0, tints(state, look));
                    if (kind == Looks.Kind.THIN && !fromTop) on(x, y - 1, z, true, false, half.covers(), look.glow());
                    else on(x, y, z, fromTop, kind == Looks.Kind.PLANT, half.covers(), look.glow());
                }
                before = state;
                if (half.full() || face.count() == Face.MOST || hit && this.y - y > FARTHEST) {
                    if (!hit) {
                        if (gone) return false;
                        this.y = y - 1;
                        side = loose = false;
                    }
                    return done();
                }
            }
        }
        if (hit) return done();
        if (gone) return false;
        nothing();
        return true;
    }

    /** The void, or the inside of the Nether's rock. */
    private void nothing() {
        int color = roofed ? 0xFF1A1012 : 0xFF0B0913;
        face.plain(new int[]{color, color, color, color});
        y = bottom;
        light = 0;
        side = shadow = loose = false;
        corners = 0;
    }

    private static final int[] NONE = {};

    /** The colors that the place gives a block, like the green of its grass. */
    private int[] tints(BlockState state, Looks.Look look) {
        if (look.tints().length == 0) return NONE;
        int[] all = new int[look.tints().length];
        for (int i = 0; i < all.length; i++) {
            int tint = MinecraftClient.getInstance().getBlockColors().getColor(state, world, at, look.tints()[i]);
            // Close shades count as the same, or every block next to another biome would have its own.
            all[i] = tint == -1 ? 0xFFFFFF : tint & 0xF8F8F8 | 0x040404;
        }
        return all;
    }

    /** With what's on the ground below it. */
    private void water(BlockState state, int x, int y, int z, boolean fromTop) {
        int tint = BiomeColors.getWaterColor(world, at) & 0xF8F8F8 | 0x040404;
        if (!fromTop) {
            face.add(state, true, 0, 15, tint);
            return;
        }
        int deep = 1;
        BlockState below = state(x, y - 1, z);
        while (deep < 14 && looks.of(below).kind() == Looks.Kind.WATER) below = state(x, y - ++deep, z);
        face.add(state, false, 0, deep, tint);
        Looks.Look floor = looks.of(below);
        if (floor.kind() == Looks.Kind.NOTHING || floor.kind() == Looks.Kind.WATER || face.count() == Face.MOST) return;
        at.set(x, y - deep, z);
        face.add(below, false, looks.way(below, floor, at), 0, tints(below, floor));
    }

    private void on(int x, int y, int z, boolean fromTop, boolean plant, float covers, int glow) {
        float part = covers * clear;
        clear -= part;
        if (part > 0.05F) this.glow = Math.max(this.glow, glow);
        if (part <= most) return;
        most = part;
        onX = x;
        onY = fromTop ? y + 1 : y;
        onZ = fromTop ? z : z + 1;
        onTop = fromTop;
        grows = plant;
    }

    private boolean done() {
        light = glow > 0 ? Math.max(glow, 12) : most == 0 ? 0 : world.getLightLevel(LightType.BLOCK, at.set(onX, onY, onZ));
        corners = grows || most == 0 ? 0 : corners(onX, onY, onZ, onTop);
        shadow = !roofed && most > 0 && shadow(onX + 0.5F, onTop ? onY + 0.01F : onY + 0.5F, onTop ? onZ + 0.5F : onZ + 0.01F);
        return true;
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
