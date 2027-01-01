package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * What somebody outside could see of a chunk when they last came by: every block that light from the sky gets to, and the air between those. What's behind
 * them is only ever "hidden", so looking at a place again can't give away a cave, an ore, or a closed room.
 */
final class Plot {
    static final BlockState AIR = Blocks.AIR.getDefaultState();
    /** The colors a place gives its blocks: of grass, of leaves, of dry leaves, and of water. Each is kept for squares of 4 by 4 blocks. */
    static final int COLORS = 4, SQUARES = 16;
    private static final int HIDDEN = 0, CLEAR = 1, FIRST = 2;
    /** Nobody has ever been there. */
    static final Plot NOTHING = new Plot(0, 0, new short[0], new BlockState[0], new int[SQUARES * COLORS], false);

    /** The lowest height that's known anything about, and the one above the highest. */
    final int low, high;
    /** One for each place, going along x, then z, then up. */
    private final short[] cells;
    private final BlockState[] states;
    final int[] tints;
    /** Put together from the map alone, so only what can be seen from above is right. */
    final boolean rough;

    private Plot(int low, int high, short[] cells, BlockState[] states, int[] tints, boolean rough) {
        this.low = low;
        this.high = high;
        this.cells = cells;
        this.states = states;
        this.tints = tints;
        this.rough = rough;
    }

    boolean known() {
        return high > low;
    }

    /** What's there, all three within the chunk but y, or null if that's hidden. */
    @Nullable BlockState at(int x, int y, int z) {
        if (y >= high) return AIR;
        if (y < low) return null;
        int cell = cells[((y - low) * 16 + z) * 16 + x];
        return cell == HIDDEN ? null : cell == CLEAR ? AIR : states[cell - FIRST];
    }

    int tint(int x, int z, int color) {
        return tints[(z >> 2 << 2 | x >> 2) * COLORS + color];
    }

    /** One that's still being put together. */
    static final class Maker {
        private final int low, high;
        private final short[] cells;
        private final Map<BlockState, Integer> numbers = new LinkedHashMap<>();
        final int[] tints = new int[SQUARES * COLORS];
        private BlockState last = AIR;
        private short number = CLEAR;

        Maker(int low, int high) {
            this.low = low;
            this.high = high;
            cells = new short[Math.max(0, high - low) * 256];
        }

        void put(int x, int y, int z, BlockState state) {
            if (y < low || y >= high) return;
            // Mostly the same one as right before.
            if (state != last) {
                last = state;
                number = state.isAir() ? CLEAR : (short) (FIRST + numbers.computeIfAbsent(state, one -> numbers.size()));
            }
            cells[((y - low) * 16 + z) * 16 + x] = number;
        }

        boolean has(int x, int y, int z) {
            return y >= low && y < high && cells[((y - low) * 16 + z) * 16 + x] >= FIRST;
        }

        /** Without the empty parts above and below. */
        Plot done(boolean rough) {
            int from = high, to = low;
            for (int i = 0; i < cells.length; i++) {
                if (cells[i] < FIRST) continue;
                int y = low + i / 256;
                from = Math.min(from, y);
                to = y + 1;
            }
            if (to <= from) return NOTHING;
            short[] some = new short[(to - from) * 256];
            System.arraycopy(cells, (from - low) * 256, some, 0, some.length);
            return new Plot(from, to, some, numbers.keySet().toArray(BlockState[]::new), tints, rough);
        }
    }

    // ---------------------------------------------------------------- how it's kept

    /**
     * As few bytes as possible: each column from its top down, as how many of the same there are below each other. Most columns are nothing but some air, one
     * plant, one block of grass, and then whatever is hidden.
     */
    byte[] write(ToIntFunction<BlockState> number) {
        int[] numbers = new int[states.length + FIRST];
        numbers[CLEAR] = CLEAR;
        for (int i = 0; i < states.length; i++) numbers[i + FIRST] = number.applyAsInt(states[i]) + FIRST;
        ByteArrayOutputStream all = new ByteArrayOutputStream(1024);
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(all))) {
            out.writeShort(low);
            out.writeShort(high);
            for (int color = 0; color < COLORS; color++) {
                for (int i = 0; i < SQUARES; i++) {
                    int now = tints[i * COLORS + color], before = i == 0 ? 0 : tints[(i - 1) * COLORS + color];
                    // Most places only have one of each.
                    for (int shift = 16; shift >= 0; shift -= 8) out.writeByte((now >> shift) - (before >> shift));
                }
            }
            int[] runs = new int[2 * (high - low)];
            for (int column = 0; column < 256; column++) {
                int count = 0, used = 0;
                for (int y = high - low - 1; y >= 0; y--) {
                    int cell = cells[y * 256 + column];
                    if (count > 0 && runs[count - 2] == cell) runs[count - 1]++;
                    else {
                        runs[count++] = cell;
                        runs[count++] = 1;
                    }
                    if (cell != HIDDEN) used = count;
                }
                number(out, used / 2);
                for (int i = 0; i < used; i += 2) {
                    number(out, numbers[runs[i]]);
                    number(out, runs[i + 1]);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return all.toByteArray();
    }

    /** @param state what a number stands for, which is air for a block that doesn't exist anymore */
    static Plot read(byte[] kept, IntFunction<BlockState> state) throws IOException {
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(kept)))) {
            int low = in.readShort(), high = in.readShort();
            if (high < low || high - low > 4096) throw new IOException("not a place");
            Maker maker = new Maker(low, high);
            for (int color = 0; color < COLORS; color++) {
                for (int i = 0; i < SQUARES; i++) {
                    int before = i == 0 ? 0 : maker.tints[(i - 1) * COLORS + color], now = 0;
                    for (int shift = 16; shift >= 0; shift -= 8) now |= ((before >> shift) + in.readByte() & 255) << shift;
                    maker.tints[i * COLORS + color] = now;
                }
            }
            for (int column = 0; column < 256; column++) {
                int y = high - 1;
                for (int left = number(in); left > 0; left--) {
                    int what = number(in), times = number(in);
                    BlockState one = what < CLEAR ? null : what == CLEAR ? AIR : state.apply(what - FIRST);
                    for (int i = 0; i < times; i++, y--) if (one != null) maker.put(column & 15, y, column >> 4, one);
                }
            }
            return maker.done(false);
        }
    }

    private static void number(DataOutputStream out, int number) throws IOException {
        while (number > 127) {
            out.writeByte(number & 127 | 128);
            number >>>= 7;
        }
        out.writeByte(number);
    }

    private static int number(DataInputStream in) throws IOException {
        int number = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            int next = in.readUnsignedByte();
            number |= (next & 127) << shift;
            if (next < 128) return number;
        }
        throw new IOException("not a number");
    }

    // ---------------------------------------------------------------- what blocks are like, wherever they are

    /** Whether nothing at all can be seen through it. */
    static boolean solid(@Nullable BlockState state) {
        return state == null || state.isOpaqueFullCube();
    }

    /** How much light is lost in it, up to 15, which is all of it. A stair lets none through, although there's room next to it. */
    static int dims(@Nullable BlockState state) {
        return solid(state) || state.hasSidedTransparency() ? 15 : state.getOpacity();
    }

    /** How high somebody stands on it, from 0 to 1, or 0 if they fall through. */
    static float stands(BlockState state) {
        if (state.isAir()) return 0;
        var shape = state.getCollisionShape(net.minecraft.world.EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
        return shape.isEmpty() ? 0 : (float) Math.min(1, shape.getMax(net.minecraft.util.math.Direction.Axis.Y));
    }
}
