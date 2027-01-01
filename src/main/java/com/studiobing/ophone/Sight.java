package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Who can be seen in what the camera sees, and where. The phone knows how the game has drawn it, so it can say where anything in the world has ended up
 * without looking at the picture. Whoever's behind something, invisible, or hides their name isn't noticed, or a photo would give them away.
 *
 * @param eye     where it's seen from
 * @param turned  which way that looks
 * @param through what makes everything smaller that's farther away
 * @param shape   how wide all of it is for its height, before the camera cuts off the sides
 */
record Sight(Vec3d eye, Matrix4f turned, Matrix4f through, float shape) {
    /** Whoever's smaller than this part of its height is only a dot. */
    private static final float DOT = 0.035F;
    /** Parts of a player, from the feet to the eyes: the chest, where a popup points if it can, the eyes, and the middle. */
    private static final float[] PARTS = {0.78F, 1, 0.5F};

    /**
     * Where something is in the part of it that a photo keeps, from 0 to 1 if it's in there. That's the middle, as large as fits.
     *
     * @param crop how many times closer it is than that
     * @param kept the shape of the photo
     * @return null for what's behind the camera
     */
    float @Nullable [] place(Vec3d point, float crop, float kept) {
        Vector4f at = new Vector4f((float) (point.x - eye.x), (float) (point.y - eye.y), (float) (point.z - eye.z), 1);
        turned.transform(at);
        through.transform(at);
        if (at.w < 0.05F) return null;
        float high = Math.min(1, shape / kept) / crop;
        return new float[]{0.5F + at.x / at.w / 2 * shape / (high * kept), 0.5F - at.y / at.w / 2 / high};
    }

    private static final float NEAR = 0.05F;

    private Vector4f seen(Vec3d point) {
        Vector4f at = new Vector4f((float) (point.x - eye.x), (float) (point.y - eye.y), (float) (point.z - eye.z), 1);
        turned.transform(at);
        return through.transform(at);
    }

    /** Where a line goes in the picture, from one end to the other, or null if all of it is behind the camera. What's behind it is cut off. */
    float @Nullable [] line(Vec3d from, Vec3d to, float crop, float kept) {
        Vector4f a = seen(from), b = seen(to);
        if (a.w < NEAR && b.w < NEAR) return null;
        if (a.w < NEAR) a.lerp(b, (NEAR - a.w) / (b.w - a.w));
        else if (b.w < NEAR) b.lerp(a, (NEAR - b.w) / (a.w - b.w));
        float high = Math.min(1, shape / kept) / crop, wide = high * kept / shape;
        return new float[]{0.5F + a.x / a.w / 2 / wide, 0.5F - a.y / a.w / 2 / high, 0.5F + b.x / b.w / 2 / wide, 0.5F - b.y / b.w / 2 / high};
    }

    /** How much of the picture's height a block takes there, seen straight from the front. */
    float size(Vec3d at, float crop, float kept) {
        float far = seen(at).w;
        return far < NEAR ? 0 : Math.abs(through.m11()) / far / 2 / (Math.min(1, shape / kept) / crop);
    }

    /** The other way around: the way from the eye to whatever is at a place of the picture. */
    Vec3d way(float u, float v, float crop, float kept) {
        float high = Math.min(1, shape / kept) / crop, x = (u - 0.5F) * 2 * high * kept / shape, y = (0.5F - v) * 2 * high;
        Matrix4f all = new Matrix4f(through).mul(turned), back = new Matrix4f(all).invert();
        // Two places behind each other that end up at the same one.
        Vector4f near = back.transform(new Vector4f(x, y, 0.2F, 1)), far = back.transform(new Vector4f(x, y, 0.8F, 1));
        Vec3d way = new Vec3d(far.x / far.w - near.x / near.w, far.y / far.w - near.y / near.w, far.z / far.w - near.z / near.w).normalize();
        Vector4f to = all.transform(new Vector4f((float) way.x, (float) way.y, (float) way.z, 0));
        return to.w < 0 ? way.negate() : way;
    }

    /** The block at a place of the picture, or null for the sky. Water counts, unless the eye's in it. */
    @Nullable BlockPos block(float u, float v, float crop, float kept, double far) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return null;
        var water = client.world.getFluidState(BlockPos.ofFloored(eye)).isEmpty() ? RaycastContext.FluidHandling.ANY : RaycastContext.FluidHandling.NONE;
        return Scene.hit(client.world.raycast(new RaycastContext(eye, eye.add(way(u, v, crop, kept).multiply(far)), RaycastContext.ShapeType.OUTLINE, water, client.player)));
    }

    private static Vec3d corner(Box box, int which) {
        return new Vec3d((which & 1) == 0 ? box.minX : box.maxX, (which & 2) == 0 ? box.minY : box.maxY, (which & 4) == 0 ? box.minZ : box.maxZ);
    }

    /** The place in the picture that something as large as this has: left, top, right and bottom. Null if it's behind the camera. */
    float @Nullable [] rect(Box box, float crop, float kept) {
        float[] all = {9, 9, -9, -9};
        boolean any = false;
        for (int i = 0; i < 8; i++) {
            float[] at = place(corner(box, i), crop, kept);
            if (at == null) continue;
            any = true;
            all[0] = Math.min(all[0], at[0]);
            all[1] = Math.min(all[1], at[1]);
            all[2] = Math.max(all[2], at[0]);
            all[3] = Math.max(all[3], at[1]);
        }
        return any ? all : null;
    }

    /** Whether some part of it can be seen in the picture, with nothing in front of it. */
    boolean sees(Box box, float crop, float kept) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return false;
        Vec3d middle = box.getCenter();
        // A block is in front of its own middle.
        Box self = box.expand(0.01);
        for (int i = -1; i < 11; i++) {
            Vec3d point = i < 0 ? middle : i < 8 ? middle.lerp(corner(box, i), 0.8) : new Vec3d(middle.x, box.minY + (box.maxY - box.minY) * (i == 8 ? 0.9 : i == 9 ? 0.75 : 0.25), middle.z);
            if (!inside(place(point, crop, kept))) continue;
            HitResult hit = client.world.raycast(new RaycastContext(eye, point, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, client.player));
            if (hit.getType() == HitResult.Type.MISS || hit.getPos().squaredDistanceTo(eye) > point.squaredDistanceTo(eye) - 0.1 || self.contains(hit.getPos())) return true;
        }
        return false;
    }

    private static boolean inside(float @Nullable [] at) {
        return at != null && at[0] >= 0 && at[0] <= 1 && at[1] >= 0 && at[1] <= 1;
    }

    /** Everybody in it, the closest first. */
    List<Bit.Tag> players(float crop, float kept, boolean selfie) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client.world;
        if (world == null || client.player == null) return List.of();
        float part = client.getRenderTickCounter().getTickProgress(true);
        List<AbstractClientPlayerEntity> all = new ArrayList<>(world.getPlayers());
        all.sort(Comparator.comparingDouble(one -> one.squaredDistanceTo(eye)));
        List<Bit.Tag> found = new ArrayList<>();
        for (AbstractClientPlayerEntity one : all) {
            boolean self = one == client.player;
            if (found.size() >= Bit.Tag.MOST || !Bit.Tag.named(one.getGameProfile().name()) || (self ? !selfie || one.isSpectator() : !shown(client, one))) continue;
            Vec3d feet = one.getLerpedPos(part);
            float[] at = where(world, client, feet, one.getStandingEyeHeight(), crop, kept, self);
            if (at != null) found.add(new Bit.Tag(one.getUuid(), one.getGameProfile().name(), at[0], at[1]));
        }
        return found;
    }

    private float @Nullable [] where(ClientWorld world, MinecraftClient client, Vec3d feet, float eyes, float crop, float kept, boolean self) {
        float[] head = place(feet.add(0, eyes, 0), crop, kept), foot = place(feet, crop, kept);
        if (head != null && foot != null && Math.hypot((head[0] - foot[0]) * kept, head[1] - foot[1]) < DOT) return null;
        for (float one : PARTS) {
            Vec3d point = feet.add(0, eyes * one, 0);
            float[] at = place(point, crop, kept);
            if (!inside(at)) continue;
            if (self) return at;
            HitResult hit = world.raycast(new RaycastContext(eye, point, RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, client.player));
            if (hit.getType() == HitResult.Type.MISS || hit.getPos().squaredDistanceTo(eye) > point.squaredDistanceTo(eye) - 0.1) return at;
        }
        return null;
    }

    /** Whether the player could also read this one's name in the game. Whoever isn't in the list of players isn't one, like the shopkeepers on some servers. */
    private static boolean shown(MinecraftClient client, AbstractClientPlayerEntity one) {
        if (one.isInvisible() || one.isSpectator() || client.getNetworkHandler() == null || client.getNetworkHandler().getPlayerListEntry(one.getUuid()) == null) return false;
        AbstractTeam team = one.getScoreboardTeam(), own = client.player.getScoreboardTeam();
        return team == null || switch (team.getNameTagVisibilityRule()) {
            case ALWAYS -> true;
            case NEVER -> false;
            case HIDE_FOR_OTHER_TEAMS -> team.isEqual(own);
            case HIDE_FOR_OWN_TEAM -> !team.isEqual(own);
        };
    }
}
