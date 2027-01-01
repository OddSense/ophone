package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.PalettedContainer;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * Finds out what can be seen of a chunk. On the game's own thread it only takes a copy of it and of the ones around it, which is a few kilobytes, and
 * everything that takes any time is done with that copy in the background.
 */
final class Survey {
    /** The part in the middle of the nine, and with one more block around it. */
    private static final int FROM = 16, TO = 32;
    private static final ColorResolver[] COLORS = {BiomeColors.GRASS_COLOR, BiomeColors.FOLIAGE_COLOR, BiomeColors.DRY_FOLIAGE_COLOR, BiomeColors.WATER_COLOR};

    private final int bottom, top;
    /** All the sections of each of the nine, from the lowest one up, with null for an empty one. */
    private final PalettedContainer<BlockState> @Nullable [][] sections;
    private final int[] tints = new int[Plot.SQUARES * Plot.COLORS];
    /** There's no sky over this world, so everything that isn't inside of something can be seen. */
    private final boolean roofed;

    private Survey(ClientWorld world, Chunk[] nine, int cx, int cz) {
        bottom = world.getBottomY();
        roofed = world.getDimension().hasCeiling();
        sections = sections(nine);
        int most = 0;
        for (var one : sections) if (one != null) most = Math.max(most, one.length);
        top = roofed ? Math.min(bottom + most * 16, bottom + world.getDimension().logicalHeight()) : bottom + most * 16;
        BlockPos.Mutable at = new BlockPos.Mutable();
        for (int i = 0; i < Plot.SQUARES; i++) {
            int x = (i & 3) * 4 + 2, z = (i >> 2) * 4 + 2;
            at.set(cx * 16 + x, roofed ? 64 : nine[4].sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x, z), cz * 16 + z);
            for (int color = 0; color < Plot.COLORS; color++) tints[i * Plot.COLORS + color] = world.getColor(at, COLORS[color]) & 0xFFFFFF;
        }
    }

    @SuppressWarnings("unchecked")
    private static PalettedContainer<BlockState> @Nullable [][] sections(Chunk[] nine) {
        PalettedContainer<BlockState>[][] all = new PalettedContainer[9][];
        for (int i = 0; i < 9; i++) {
            if (nine[i] == null) continue;
            ChunkSection[] from = nine[i].getSectionArray();
            all[i] = new PalettedContainer[nine[i].getHighestNonEmptySection() + 1];
            for (int j = 0; j < all[i].length; j++) if (!from[j].isEmpty()) all[i][j] = from[j].getBlockStateContainer().copy();
        }
        return all;
    }

    /** @return null if it isn't loaded, or one right next to it isn't, from where light could come in */
    static @Nullable Survey of(ClientWorld world, int cx, int cz) {
        Chunk[] nine = new Chunk[9];
        for (int i = 0; i < 9; i++) {
            nine[i] = world.getChunkManager().getChunk(cx + i % 3 - 1, cz + i / 3 - 1, ChunkStatus.FULL, false);
            if (nine[i] == null && (i == 4 || i % 2 == 1)) return null;
        }
        return new Survey(world, nine, cx, cz);
    }

    /** Null where nothing's loaded. */
    private @Nullable BlockState state(int x, int y, int z) {
        if (y >= top) return roofed ? null : Plot.AIR;
        if (y < bottom) return null;
        var all = Daylight.of(sections, x, z);
        if (all == null) return null;
        int section = y - bottom >> 4;
        if (section >= all.length || all[section] == null) return Plot.AIR;
        return all[section].get(x & 15, y - bottom & 15, z & 15);
    }

    private static final int OPEN = 1, KEPT = 2, UP = Daylight.WIDE * Daylight.WIDE;

    /** In the background. */
    Plot look() {
        int tall = top - bottom, wide = Daylight.WIDE;
        if (tall <= 0) return Plot.NOTHING;
        byte[] light = roofed ? null : new Daylight(bottom, top, (x, y, z) -> Plot.dims(state(x, y, z))).sky().light, marks = new byte[tall * UP];
        if (roofed) reached(marks, tall);
        // Where somebody could look at something from. That's also the room next to a stair, which the light itself doesn't get to.
        for (int y = 0; y < tall; y++) {
            for (int z = FROM - 2; z < TO + 2; z++) {
                for (int x = FROM - 2; x < TO + 2; x++) {
                    int at = (y * wide + z) * wide + x;
                    if (light == null || light[at] == 0) continue;
                    marks[at] = OPEN;
                    if (light[at - 1] == 0) beside(marks, at - 1, x - 1, y, z);
                    if (light[at + 1] == 0) beside(marks, at + 1, x + 1, y, z);
                    if (light[at - wide] == 0) beside(marks, at - wide, x, y, z - 1);
                    if (light[at + wide] == 0) beside(marks, at + wide, x, y, z + 1);
                    if (y > 0 && light[at - UP] == 0) beside(marks, at - UP, x, y - 1, z);
                    if (y < tall - 1 && light[at + UP] == 0) beside(marks, at + UP, x, y + 1, z);
                }
            }
        }
        Plot.Maker maker = new Plot.Maker(bottom, top);
        System.arraycopy(tints, 0, maker.tints, 0, tints.length);
        for (int y = 0; y < tall; y++) {
            for (int z = FROM; z < TO; z++) {
                for (int x = FROM; x < TO; x++) {
                    int at = (y * wide + z) * wide + x;
                    boolean open = (marks[at] & OPEN) != 0;
                    if (!open && ((marks[at - 1] | marks[at + 1] | marks[at - wide] | marks[at + wide] | (y > 0 ? marks[at - UP] : 0) | (y < tall - 1 ? marks[at + UP] : roofed ? 0 : OPEN)) & OPEN) == 0) continue;
                    BlockState state = state(x, bottom + y, z);
                    if (state != null && (open || !state.isAir())) maker.put(x - FROM, bottom + y, z - FROM, state);
                }
            }
        }
        return maker.done(false);
    }

    /** Without a sky it's everywhere that's open and goes on beyond these chunks. So a room that's closed from all sides stays as hidden as it is under a sky. */
    private void reached(byte[] marks, int tall) {
        int wide = Daylight.WIDE, count = 0;
        int[] next = new int[1 << 14];
        for (int y = 0; y < tall; y++) {
            for (int i = 0; i < 4 * (wide - 1); i++) {
                int side = i / (wide - 1), along = i % (wide - 1), x = side == 0 ? along : side == 1 ? wide - 1 : side == 2 ? wide - 1 - along : 0, z = side == 0 ? 0 : side == 1 ? along : side == 2 ? wide - 1 : wide - 1 - along;
                int at = (y * wide + z) * wide + x;
                if (!open(x, y, z)) continue;
                marks[at] = OPEN;
                if (count == next.length) next = Arrays.copyOf(next, count * 2);
                next[count++] = at;
            }
        }
        while (count > 0) {
            int from = next[--count], x = from % wide, z = from / wide % wide, y = from / UP;
            for (Direction way : Direction.values()) {
                int nx = x + way.getOffsetX(), ny = y + way.getOffsetY(), nz = z + way.getOffsetZ();
                if (nx < 0 || nz < 0 || ny < 0 || nx >= wide || nz >= wide || ny >= tall) continue;
                int at = (ny * wide + nz) * wide + nx;
                if (marks[at] != 0 || !open(nx, ny, nz)) continue;
                marks[at] = OPEN;
                if (count == next.length) next = Arrays.copyOf(next, count * 2);
                next[count++] = at;
            }
        }
    }

    private boolean open(int x, int y, int z) {
        BlockState state = state(x, bottom + y, z);
        return state != null && !Plot.solid(state);
    }

    private void beside(byte[] marks, int at, int x, int y, int z) {
        if (marks[at] != 0) return;
        BlockState state = state(x, bottom + y, z);
        if (state != null && !state.isAir() && !state.isOpaqueFullCube()) marks[at] = OPEN;
    }
}
