package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Where the dot in the middle of the Measure app is in the world: on the first thing that's in the way of the eye, so it never gets behind a wall. It goes
 * to whatever's worth measuring close to it: ends of other lines, corners, and the middles of edges and sides. How close that has to be goes by the
 * picture and not by the blocks, so it's the same for something far away.
 *
 * @param side  which way the surface faces that it's on
 * @param block the one it's on, or null for a place in the air right above or below the start of a line
 */
record Probe(Vec3d at, Direction side, Kind kind, @Nullable BlockPos block) {
    enum Kind {
        /** An end of another line. */
        POINT,
        CORNER,
        MIDDLE,
        /** Straight on from the start of the line. */
        LINE,
        EDGE,
        FREE
    }

    /** As far as it measures, and as far as there can still be something to walk closer to. */
    static final double FAR = 64;
    private static final double BEYOND = 256;
    /** In heights of the picture. */
    private static final double POINT = 0.036, CORNER = 0.034, MIDDLE = 0.022, LINE = 0.02, EDGE = 0.014;

    static @Nullable Probe of(@Nullable Sight sight, float crop, float kept, List<Vec3d> points, @Nullable Vec3d start) {
        if (sight == null) return null;
        Vec3d way = sight.way(0.5F, 0.5F, crop, kept);
        BlockHitResult hit = ray(sight.eye(), sight.eye().add(way.multiply(FAR)));
        ClientWorld world = MinecraftClient.getInstance().world;
        if (hit == null || world == null) {
            // A tower can also be measured next to it.
            Probe up = start == null ? null : along(sight, crop, kept, start, way, null);
            return up != null && up.at.distanceTo(sight.eye()) < FAR ? up : null;
        }
        BlockPos pos = hit.getBlockPos();
        Direction side = hit.getSide();
        Vec3d best = null;
        double least = POINT;
        for (Vec3d one : points) {
            // Only one that isn't behind something.
            if (one.distanceTo(hit.getPos()) > 1.5 && one.distanceTo(sight.eye()) > hit.getPos().distanceTo(sight.eye())) continue;
            double off = off(sight, crop, kept, one);
            if (off >= least) continue;
            least = off;
            best = one;
        }
        if (best != null) return new Probe(best, side, Kind.POINT, pos);
        Box box = piece(world.getBlockState(pos).getOutlineShape(world, pos), pos, side, hit.getPos());
        Direction.Axis[] on = flat(side);
        double[] u = {box.getMin(on[0]), (box.getMin(on[0]) + box.getMax(on[0])) / 2, box.getMax(on[0])}, v = {box.getMin(on[1]), (box.getMin(on[1]) + box.getMax(on[1])) / 2, box.getMax(on[1])};
        Kind kind = Kind.FREE;
        least = 1;
        for (int i = 0; i < 9; i++) {
            Vec3d one = hit.getPos().withAxis(on[0], u[i % 3]).withAxis(on[1], v[i / 3]);
            boolean corner = i % 3 != 1 && i / 3 != 1;
            double off = off(sight, crop, kept, one) / (corner ? CORNER : MIDDLE);
            if (off >= least) continue;
            least = off;
            best = one;
            kind = corner ? Kind.CORNER : Kind.MIDDLE;
        }
        if (best != null) return new Probe(best, side, kind, pos);
        if (start != null) {
            Probe straight = along(sight, crop, kept, start, way, hit);
            if (straight != null) return straight;
        }
        least = EDGE;
        for (int i = 0; i < 4; i++) {
            Vec3d one = hit.getPos().withAxis(on[i / 2], (i / 2 == 0 ? u : v)[i % 2 * 2]);
            double off = off(sight, crop, kept, one);
            if (off >= least) continue;
            least = off;
            best = one;
        }
        return best != null ? new Probe(best, side, Kind.EDGE, pos) : new Probe(hit.getPos(), side, Kind.FREE, pos);
    }

    /** Whether there's something that's only too far away. */
    static boolean beyond(@Nullable Sight sight, float crop, float kept) {
        return sight != null && ray(sight.eye(), sight.eye().add(sight.way(0.5F, 0.5F, crop, kept).multiply(BEYOND))) != null;
    }

    /** The place on the line along one of the axes that's closest to the middle of the picture. Without a surface it only goes up and down. */
    private static @Nullable Probe along(Sight sight, float crop, float kept, Vec3d start, Vec3d way, @Nullable BlockHitResult hit) {
        Vec3d best = null;
        Direction.Axis which = null;
        double least = LINE;
        for (Direction.Axis axis : Direction.Axis.values()) {
            Vec3d on = nearest(start, axis, sight.eye(), way);
            if (on == null || hit == null && axis != Direction.Axis.Y || on.squaredDistanceTo(start) < 0.01) continue;
            if (hit != null && on.distanceTo(hit.getPos()) > Math.max(0.35, hit.getPos().distanceTo(sight.eye()) * 0.02)) continue;
            double off = off(sight, crop, kept, on);
            if (off >= least) continue;
            least = off;
            best = on;
            which = axis;
        }
        if (best == null) return null;
        // Whole blocks first, then halves of them.
        for (int parts = 1; parts < 3; parts++) {
            Vec3d even = best.withAxis(which, (double) Math.round(best.getComponentAlongAxis(which) * parts) / parts);
            if (even.squaredDistanceTo(start) < 0.01 || off(sight, crop, kept, even) > CORNER) continue;
            best = even;
            break;
        }
        return new Probe(best, hit != null ? hit.getSide() : Direction.UP, Kind.LINE, hit == null ? null : hit.getBlockPos());
    }

    /** Where a line along an axis is closest to where somebody looks, or null if that's behind them or nowhere. */
    static @Nullable Vec3d nearest(Vec3d start, Direction.Axis axis, Vec3d eye, Vec3d way) {
        Vec3d line = Vec3d.ZERO.withAxis(axis, 1), from = eye.subtract(start);
        double both = way.dotProduct(line), even = 1 - both * both;
        if (even < 1e-5) return null;
        double ahead = (both * from.dotProduct(line) - from.dotProduct(way)) / even;
        return ahead <= 0 ? null : start.add(line.multiply(from.dotProduct(line) + ahead * both));
    }

    private static double off(Sight sight, float crop, float kept, Vec3d at) {
        float[] in = sight.place(at, crop, kept);
        return in == null ? 9 : Math.hypot((in[0] - 0.5) * kept, in[1] - 0.5);
    }

    /** The two axes that a side goes along. */
    static Direction.Axis[] flat(Direction side) {
        return switch (side.getAxis()) {
            case X -> new Direction.Axis[]{Direction.Axis.Z, Direction.Axis.Y};
            case Y -> new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z};
            case Z -> new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Y};
        };
    }

    /** Which part of the block that is, as stairs and fences have several. */
    private static Box piece(VoxelShape shape, BlockPos pos, Direction side, Vec3d hit) {
        for (Box one : shape.getBoundingBoxes()) {
            Box box = one.offset(pos);
            double edge = side.getDirection() == Direction.AxisDirection.POSITIVE ? box.getMax(side.getAxis()) : box.getMin(side.getAxis());
            if (Math.abs(edge - hit.getComponentAlongAxis(side.getAxis())) < 1e-3 && box.expand(1e-3).contains(hit)) return box;
        }
        return shape.isEmpty() ? new Box(pos) : shape.getBoundingBox().offset(pos);
    }

    /** The first block that somebody can see on the way. Grass isn't what anybody wants to measure, and nobody should find a barrier with this. */
    static @Nullable BlockHitResult ray(Vec3d from, Vec3d to) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        ClientPlayerEntity player = client.player;
        if (world == null || player == null) return null;
        ShapeContext who = ShapeContext.of(player);
        return BlockView.raycast(from, to, world, (in, pos) -> {
            BlockState state = in.getBlockState(pos);
            if (state.isAir() || state.isOf(Blocks.BARRIER) || state.isReplaceable() && state.getCollisionShape(in, pos).isEmpty()) return null;
            return in.raycastBlock(from, to, pos, state.getOutlineShape(in, pos, who), state);
        }, in -> null);
    }

    /** Whether nothing's in front of a place. */
    static boolean sees(Vec3d eye, Vec3d at) {
        double far = at.distanceTo(eye);
        BlockHitResult hit = ray(eye, at);
        return hit == null || hit.getPos().distanceTo(eye) > far - 0.06;
    }
}
