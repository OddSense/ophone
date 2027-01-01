package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/** What the camera sees right now, for Siri. Everything moves, so it's looked up again whenever somebody wants to know where something is. */
final class Live implements Glance.View {
    private static final double FAR = 128;
    /** How close to somebody a touch still counts, in blocks. */
    private static final double NEXT = 0.12;

    private final Phone phone;
    private final Viewfinder finder;
    private final Supplier<float[]> place;

    Live(Phone phone, Viewfinder finder, Supplier<float[]> place) {
        this.phone = phone;
        this.finder = finder;
        this.place = place;
    }

    @Override
    public Scene scene() {
        return finder.scene(Photos.SHAPE);
    }

    @Override
    public float[] place() {
        return place.get();
    }

    private static @Nullable Entity who(ClientWorld world, Thing one) {
        for (Entity other : world.getEntities()) if (one.uuid != null && other.getUuid().equals(one.uuid)) return other;
        return null;
    }

    @Override
    public float @Nullable [] frame(Thing one) {
        ClientWorld world = MinecraftClient.getInstance().world;
        Sight sight = finder.sight();
        if (world == null || sight == null) return null;
        Box box;
        if (one.kind == Thing.Kind.BLOCK) {
            BlockPos at = BlockPos.ofFloored(one.x, one.y, one.z);
            VoxelShape shape = world.getBlockState(at).getOutlineShape(world, at);
            // Water has none.
            if (world.getBlockState(at).isAir()) return null;
            box = (shape.isEmpty() ? new Box(0, 0, 0, 1, 1, 1) : shape.getBoundingBox()).offset(at);
        } else {
            Entity who = who(world, one);
            if (who == null) return null;
            box = Scene.box(who);
        }
        float[] in = sight.rect(box, finder.crop(), Photos.SHAPE);
        return in == null || in[0] > 1 || in[1] > 1 || in[2] < 0 || in[3] < 0 || !sight.sees(box, finder.crop(), Photos.SHAPE) ? null : in;
    }

    @Override
    public @Nullable Thing at(float u, float v) {
        MinecraftClient client = MinecraftClient.getInstance();
        Sight sight = finder.sight();
        if (client.world == null || client.player == null || sight == null || u < 0 || v < 0 || u > 1 || v > 1) return null;
        Vec3d eye = sight.eye(), end = eye.add(sight.way(u, v, finder.crop(), Photos.SHAPE).multiply(FAR));
        BlockPos block = sight.block(u, v, finder.crop(), Photos.SHAPE, FAR);
        // Grass in front of somebody isn't what's meant, but a wall is.
        double most = block == null ? FAR : client.world.getBlockState(block).getCollisionShape(client.world, block).isEmpty() ? Math.sqrt(Vec3d.ofCenter(block).squaredDistanceTo(eye)) + 6 : Math.sqrt(Vec3d.ofCenter(block).squaredDistanceTo(eye)) + 0.5;
        Entity best = null;
        for (Entity one : client.world.getEntities()) {
            if (one == client.player || !Scene.counts(one) || one.isSpectator()) continue;
            var hit = Scene.box(one).expand(NEXT).raycast(eye, end);
            double far = hit.isEmpty() ? FAR : hit.get().distanceTo(eye);
            if (far >= most) continue;
            most = far;
            best = one;
        }
        if (best != null) return Thing.of(best, client.player);
        return block == null ? null : Scene.block(client.world, block, eye);
    }

    @Override
    public void finger() {
        phone.finger();
    }
}
