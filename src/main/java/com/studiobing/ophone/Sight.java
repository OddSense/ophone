package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.util.hit.HitResult;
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
