package com.studiobing.ophone;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a chunk probably looks like that's only on the map, because nobody has been there since the phone remembers more than that. The map knows what's on
 * top and the sides toward the south. Everything else is made up in the plainest way: the ground goes on below, and a tree gets a trunk.
 */
final class Guess {
    /** One more on each side, so walls go down far enough at the edge as well. */
    private static final int WIDE = 18;
    /** How thick leaves are that are only known from above, and how much room is always left below them. */
    private static final int THICK = 3, ROOM = 2;
    private static final int GRASS = 0x79C05A, LEAVES = 0x59AE30, DRY = 0xA17448, WATER = 0x3F76E4;

    /** What's at one place seen from above. */
    private static final class Column {
        int top = Integer.MIN_VALUE, deep;
        @Nullable BlockState state, plant, floor;
        final Map<Integer, BlockState> sides = new TreeMap<>();

        boolean tree() {
            return state != null && tree(state);
        }

        static boolean tree(BlockState state) {
            return state.getBlock() instanceof LeavesBlock || state.isIn(BlockTags.LOGS);
        }
    }

    private final Looks looks;
    private final Column[] columns = new Column[WIDE * WIDE];
    private final int[] tints = new int[Plot.SQUARES * Plot.COLORS];
    private boolean anything;

    private Guess(Looks looks) {
        this.looks = looks;
        for (int i = 0; i < columns.length; i++) columns[i] = new Column();
        for (int i = 0; i < Plot.SQUARES; i++) {
            int[] all = {GRASS, LEAVES, DRY, WATER};
            System.arraycopy(all, 0, tints, i * Plot.COLORS, Plot.COLORS);
        }
    }

    /** On the game's own thread, as the map can change there. @return null if the map is still being read */
    static @Nullable Guess of(Atlas atlas, int cx, int cz) {
        Guess guess = new Guess(atlas.blocks);
        int left = cx * 16 - 1, back = cz * 16 - 1, from = back - 320, to = back + WIDE + 64;
        boolean waits = false;
        for (int rv = Math.floorDiv(from, Atlas.SIZE); rv <= Math.floorDiv(to, Atlas.SIZE); rv++) {
            for (int rx = Math.floorDiv(left, Atlas.SIZE); rx <= Math.floorDiv(left + WIDE - 1, Atlas.SIZE); rx++) {
                Atlas.Region region = atlas.region(rx, rv);
                if (region == null) continue;
                if (!region.loaded) waits = true;
                else if (!waits) guess.take(region, left, back, from, to);
            }
        }
        return waits ? null : guess;
    }

    boolean anything() {
        return anything;
    }

    private void take(Atlas.Region region, int left, int back, int from, int to) {
        int size = Atlas.SIZE, startX = region.x * size, startV = region.v * size;
        for (int v = Math.max(from, startV); v <= Math.min(to, startV + size - 1); v++) {
            for (int x = Math.max(left, startX); x < Math.min(left + WIDE, startX + size); x++) {
                int at = (v - startV) * size + x - startX, kind = region.kinds[at];
                if ((kind & Atlas.KNOWN) == 0) continue;
                boolean side = (kind & Atlas.SIDE) != 0;
                int y = region.heights[at], z = v + y + (side ? 0 : 1);
                if (z < back || z >= back + WIDE) continue;
                Face face = region.faces[region.looks[at] & 0xFFFF];
                // From before the map knew any blocks. Colors alone aren't a place.
                if (face.count() > 0) place(columns[(z - back) * WIDE + x - left], face, y, side, x - left - 1, z - back - 1);
            }
        }
    }

    private void place(Column column, Face face, int y, boolean side, int x, int z) {
        for (int i = 0; i < face.count(); i++) {
            BlockState state = face.block(i);
            Looks.Kind kind = looks.of(state).kind();
            if (kind == Looks.Kind.PLANT || kind == Looks.Kind.THIN) {
                if (!side && face.lower(i) && y >= column.top) column.plant = state;
                continue;
            }
            if (face.lower(i) != side) continue;
            tint(state, face.tints(i), x, z);
            if (side) column.sides.put(y, state);
            else if (y > column.top) {
                column.top = y;
                column.state = state;
                column.deep = face.deep(i);
                column.floor = column.deep > 0 && i + 1 < face.count() ? face.block(i + 1) : null;
            }
            anything = true;
            return;
        }
    }

    private void tint(BlockState state, int[] colors, int x, int z) {
        if (colors.length == 0 || colors[0] == 0xFFFFFF || (x | z) < 0 || x > 15 || z > 15) return;
        int color = !state.getFluidState().isEmpty() ? 3 : state.getBlock() instanceof LeavesBlock ? 1 : 0;
        // The colors of spruce and birch are always the same and not the place's.
        if (color == 1 && (state.isOf(Blocks.SPRUCE_LEAVES) || state.isOf(Blocks.BIRCH_LEAVES))) return;
        tints[(z >> 2 << 2 | x >> 2) * Plot.COLORS + color] = colors[0];
    }

    /** In the background. */
    Plot plot() {
        int[] ground = new int[columns.length];
        BlockState[] of = new BlockState[columns.length];
        Arrays.fill(ground, Integer.MIN_VALUE);
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i = 0; i < columns.length; i++) {
            Column one = columns[i];
            if (one.state == null) continue;
            high = Math.max(high, one.top + 2);
            low = Math.min(low, one.top - one.deep - 1);
            if (one.tree()) continue;
            ground[i] = one.top;
            of[i] = one.state;
        }
        if (high == Integer.MIN_VALUE) return Plot.NOTHING;
        spread(ground, of, low);
        int[] floor = new int[ground.length];
        for (int i = 0; i < floor.length; i++) {
            floor[i] = ground[i] - (columns[i].tree() ? 0 : columns[i].deep);
            low = Math.min(low, floor[i] - 4);
        }
        Plot.Maker maker = new Plot.Maker(low, high);
        System.arraycopy(tints, 0, maker.tints, 0, tints.length);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = (z + 1) * WIDE + x + 1;
                Column one = columns[i];
                int top = ground[i], deep = one.tree() ? 0 : one.deep, down = Math.min(Math.min(floor[i - 1], floor[i + 1]), Math.min(floor[i - WIDE], floor[i + WIDE]));
                for (int y = top + 1; y < high; y++) maker.put(x, y, z, Plot.AIR);
                if (deep > 0) {
                    BlockState below = one.floor == null ? Blocks.SAND.getDefaultState() : one.floor;
                    for (int y = top; y > top - deep; y--) maker.put(x, y, z, of[i]);
                    for (int y = top - deep; y >= Math.min(top - deep, down) - 2; y--) maker.put(x, y, z, below);
                    continue;
                }
                BlockState under = under(of[i]);
                for (int y = top; y >= Math.min(top, down) - 2; y--) maker.put(x, y, z, y == top ? of[i] : one.sides.getOrDefault(y, under));
                if (one.plant != null && !one.tree()) maker.put(x, top + 1, z, one.plant);
                if (one.tree()) tree(maker, one, x, z, top);
            }
        }
        return maker.done(true);
    }

    /** What's under a tree is as high as what's next to it, and so is everything that was behind a hill. */
    private static void spread(int[] ground, BlockState[] of, int low) {
        int[] line = new int[ground.length];
        int last = 0;
        for (int i = 0; i < ground.length; i++) if (ground[i] != Integer.MIN_VALUE) line[last++] = i;
        if (last == 0) {
            Arrays.fill(ground, low - 5);
            Arrays.fill(of, Blocks.GRASS_BLOCK.getDefaultState());
            return;
        }
        for (int first = 0; first < last; first++) {
            int at = line[first], x = at % WIDE;
            for (int next : new int[]{x > 0 ? at - 1 : at, x < WIDE - 1 ? at + 1 : at, at - WIDE, at + WIDE}) {
                if (next < 0 || next >= ground.length || ground[next] != Integer.MIN_VALUE) continue;
                ground[next] = ground[at];
                // Water doesn't go on under a tree.
                of[next] = of[at].getFluidState().isEmpty() ? of[at] : Blocks.SAND.getDefaultState();
                line[last++] = next;
            }
        }
    }

    private void tree(Plot.Maker maker, Column one, int x, int z, int ground) {
        for (int y = one.top; y > Math.max(one.top - THICK, ground + ROOM); y--) maker.put(x, y, z, one.state);
        one.sides.forEach((y, state) -> {
            if (y > ground && Column.tree(state)) maker.put(x, y, z, state);
        });
        // Where it's the highest is where it grows.
        if (!(one.state.getBlock() instanceof LeavesBlock)) return;
        for (int b = -2; b <= 2; b++) {
            for (int a = -2; a <= 2; a++) {
                int px = x + 1 + a, pz = z + 1 + b;
                if ((px | pz) < 0 || px >= WIDE || pz >= WIDE) return;
                Column other = columns[pz * WIDE + px];
                if (other.tree() && (other.top > one.top || other.top == one.top && (b < 0 || b == 0 && a < 0))) return;
            }
        }
        BlockState trunk = trunk(one.state);
        for (int y = ground + 1; y < one.top; y++) maker.put(x, y, z, trunk);
    }

    private static BlockState trunk(BlockState leaves) {
        Identifier id = Registries.BLOCK.getId(leaves.getBlock());
        Block log = Registries.BLOCK.get(id.withPath(path -> path.replace("flowering_", "").replace("azalea_leaves", "oak_log").replace("_leaves", "_log")));
        return (log == Blocks.AIR ? Blocks.OAK_LOG : log).getDefaultState();
    }

    private static BlockState under(BlockState state) {
        return state.isOf(Blocks.GRASS_BLOCK) || state.isOf(Blocks.PODZOL) || state.isOf(Blocks.MYCELIUM) || state.isOf(Blocks.DIRT_PATH) || state.isOf(Blocks.FARMLAND) ? Blocks.DIRT.getDefaultState() : state;
    }
}
