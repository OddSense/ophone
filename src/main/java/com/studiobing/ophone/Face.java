package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * What can be seen at one place of the map: halves of blocks, the nearest one first, until nothing behind them can be seen anymore. That's what's kept and
 * saved, and not the picture of it, so the map follows the resource pack, and the game's textures never end up in a file.
 */
final class Face {
    /** How many there can be behind each other. */
    static final int MOST = 6;
    /** In each code: whether it's the lower half, which of the block's models it is, how deep the water is, and how many colors it has of the place it's at. */
    private static final int LOWER = 1, WAY = 1, DEEP = 8, TINTS = 12;

    private BlockState[] blocks = new BlockState[MOST];
    private int[] codes = new int[MOST], tints = new int[MOST * 2];
    private int count, tinted;
    /** Only four colors, for what was saved before the map knew more than that, and for where there's nothing. */
    private int @Nullable [] plain;

    static Face plain(int a, int b, int c, int d) {
        Face face = new Face();
        face.plain(new int[]{a, b, c, d});
        return face;
    }

    void plain(int[] colors) {
        clear();
        plain = colors;
    }

    void clear() {
        Arrays.fill(blocks, 0, count, null);
        count = tinted = 0;
        plain = null;
    }

    int count() {
        return count;
    }

    int @Nullable [] plain() {
        return plain;
    }

    /** @param deep how much water there is, or 0 for anything else */
    void add(BlockState block, boolean lower, int way, int deep, int... colors) {
        blocks[count] = block;
        codes[count++] = (lower ? LOWER : 0) | (way & 127) << WAY | (deep & 15) << DEEP | colors.length << TINTS;
        if (tinted + colors.length > tints.length) tints = Arrays.copyOf(tints, (tinted + colors.length) * 2);
        for (int color : colors) tints[tinted++] = color;
    }

    BlockState block(int i) {
        return blocks[i];
    }

    boolean lower(int i) {
        return (codes[i] & LOWER) != 0;
    }

    int way(int i) {
        return codes[i] >> WAY & 127;
    }

    int deep(int i) {
        return codes[i] >> DEEP & 15;
    }

    int[] tints(int i) {
        int from = 0;
        for (int j = 0; j < i; j++) from += codes[j] >> TINTS;
        return Arrays.copyOfRange(tints, from, from + (codes[i] >> TINTS));
    }

    /** One that stays as it is. */
    Face copy() {
        Face one = new Face();
        one.blocks = Arrays.copyOf(blocks, count);
        one.codes = Arrays.copyOf(codes, count);
        one.tints = Arrays.copyOf(tints, tinted);
        one.count = count;
        one.tinted = tinted;
        one.plain = plain == null ? null : plain.clone();
        return one;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Face face) || face.count != count || face.tinted != tinted || !Arrays.equals(plain, face.plain)) return false;
        for (int i = 0; i < count; i++) if (blocks[i] != face.blocks[i] || codes[i] != face.codes[i]) return false;
        for (int i = 0; i < tinted; i++) if (tints[i] != face.tints[i]) return false;
        return true;
    }

    @Override
    public int hashCode() {
        int all = Arrays.hashCode(plain);
        for (int i = 0; i < count; i++) all = (all * 31 + System.identityHashCode(blocks[i])) * 31 + codes[i];
        for (int i = 0; i < tinted; i++) all = all * 31 + tints[i];
        return all;
    }
}
