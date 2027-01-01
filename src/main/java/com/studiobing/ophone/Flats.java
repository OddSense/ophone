package com.studiobing.ophone;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import org.jspecify.annotations.Nullable;

/**
 * Rectangles that the Measure app finds by itself: a painting, or a flat place that's all of one kind of block and ends on every side, like a window, a door
 * or the top of a table. Like on a real phone, all of it has to be in the picture with nothing in front of its corners, so it never tells how large
 * something is that the player can't see.
 */
final class Flats {
    /** Something larger than this is the ground. */
    private static final int MOST = 32;
    private static final double EVEN = 1e-3;

    private Flats() {
    }

    /** What the middle of the picture is on. */
    static Lengths.@Nullable Area in(@Nullable Sight sight, float crop, float kept, @Nullable Probe probe) {
        ClientWorld world = MinecraftClient.getInstance().world;
        if (sight == null || world == null) return null;
        Lengths.Area found = painting(world, sight.eye(), sight.way(0.5F, 0.5F, crop, kept));
        if (found == null && probe != null && probe.block() != null) found = of(world, probe.block(), probe.side());
        return found != null && seen(sight, crop, kept, found) ? found : null;
    }

    static Lengths.@Nullable Area of(BlockView world, BlockPos at, Direction side) {
        Block block = world.getBlockState(at).getBlock();
        double plane = plane(world, at, block, side);
        if (Double.isNaN(plane)) return null;
        Direction.Axis[] on = Probe.flat(side);
        int[] ends = new int[4];
        for (int i = 0; i < 4; i++) {
            Direction to = Direction.from(on[i / 2], i % 2 == 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
            while (plane(world, at.offset(to, ends[i] + 1), block, side) == plane) if (++ends[i] >= MOST) return null;
        }
        int wide = ends[0] + ends[1] + 1, high = ends[2] + ends[3] + 1;
        // One block alone isn't worth a word.
        if (wide * high < 2 || wide > MOST || high > MOST) return null;
        BlockPos first = at.offset(on[0], -ends[0]).offset(on[1], -ends[2]);
        for (int i = -1; i <= wide; i++) for (int k = -1; k <= high; k++) {
            boolean inside = i >= 0 && i < wide && k >= 0 && k < high, corner = (i < 0 || i == wide) && (k < 0 || k == high);
            // It has to be full, and end there.
            if (!corner && plane(world, first.offset(on[0], i).offset(on[1], k), block, side) == plane != inside) return null;
        }
        Vec3d a = Vec3d.of(first).withAxis(side.getAxis(), at.getComponentAlongAxis(side.getAxis()) + plane), b = a.offset(Direction.from(on[0], Direction.AxisDirection.POSITIVE), wide);
        Direction down = Direction.from(on[1], Direction.AxisDirection.POSITIVE);
        return new Lengths.Area(a, b, b.offset(down, high), a.offset(down, high));
    }

    /** How deep in its block a side is that's as large as the block and not covered, or not a number if it isn't like that. */
    private static double plane(BlockView world, BlockPos pos, Block block, Direction side) {
        BlockState state = world.getBlockState(pos);
        if (!state.isOf(block) || world.getBlockState(pos.offset(side)).isOpaqueFullCube()) return Double.NaN;
        VoxelShape shape = state.getOutlineShape(world, pos);
        if (shape.isEmpty()) return Double.NaN;
        Box box = shape.getBoundingBox();
        for (Direction.Axis axis : Probe.flat(side)) if (box.getMin(axis) > EVEN || box.getMax(axis) < 1 - EVEN) return Double.NaN;
        return side.getDirection() == Direction.AxisDirection.POSITIVE ? box.getMax(side.getAxis()) : box.getMin(side.getAxis());
    }

    private static Lengths.@Nullable Area painting(ClientWorld world, Vec3d eye, Vec3d way) {
        PaintingEntity best = null;
        double least = Probe.FAR * Probe.FAR;
        for (Entity one : world.getEntities()) {
            if (!(one instanceof PaintingEntity painting) || one.isInvisible()) continue;
            Vec3d hit = one.getBoundingBox().raycast(eye, eye.add(way.multiply(Probe.FAR))).orElse(null);
            if (hit == null || hit.squaredDistanceTo(eye) >= least) continue;
            least = hit.squaredDistanceTo(eye);
            best = painting;
        }
        if (best == null) return null;
        Direction side = best.getHorizontalFacing();
        Box box = best.getBoundingBox();
        Direction.Axis[] on = Probe.flat(side);
        double front = side.getDirection() == Direction.AxisDirection.POSITIVE ? box.getMax(side.getAxis()) : box.getMin(side.getAxis());
        Vec3d a = box.getMinPos().withAxis(side.getAxis(), front), b = a.withAxis(on[0], box.getMax(on[0]));
        return new Lengths.Area(a, b, b.withAxis(on[1], box.getMax(on[1])), a.withAxis(on[1], box.getMax(on[1])));
    }

    /** Whether all four corners can be seen. */
    static boolean seen(Sight sight, float crop, float kept, Lengths.Area area) {
        Vec3d middle = area.middle();
        for (Vec3d corner : area.corners()) {
            float[] in = sight.place(corner, crop, kept);
            if (in == null || in[0] < 0.01F || in[0] > 0.99F || in[1] < 0.01F || in[1] > 0.99F) return false;
            Vec3d at = corner.lerp(middle, 0.05);
            if (!Probe.sees(sight.eye(), at.add(sight.eye().subtract(at).normalize().multiply(0.04)))) return false;
        }
        return true;
    }
}
