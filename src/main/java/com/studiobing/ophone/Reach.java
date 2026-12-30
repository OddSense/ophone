package com.studiobing.ophone;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.EntityPose;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * An arm that holds the phone out to take a picture. The hand is where the phone's lower corner is, as seen by the camera, and as far away from it as an
 * arm is long. So it looks as if the player really held the phone that everybody is looking through.
 *
 * @param from where the camera is, from the player's feet, in blocks of the world
 * @param ray  from there to the hand, and how far that is for each block that the camera looks ahead
 */
public record Reach(Arm arm, Vector3f from, Vector3f ray) {
    public static final RenderStateDataKey<Reach> KEY = RenderStateDataKey.create(() -> "oPhone");
    /** How far a selfie's camera is from the eyes, in blocks. */
    static final float FAR = 1.08F;
    /** How much of a block fits above the middle of the picture one block away. This close it has to be as wide as the front camera of every phone. */
    static final double WIDE = 1.2;
    /** Where the hand is without a phone to see, like in a call: it leaves the picture in its lower corner. */
    private static final Vector2f CORNER = new Vector2f(0.5F, 1.36F);
    /** How long an arm is, from the joint in the shoulder, and how long it may get, in the model's own measure. */
    private static final float HAND = 10, LONG = 11, LONGEST = 12.6F;
    /** Closer than this the hand would be larger than the phone. */
    private static final float NEAREST = 0.42F;

    /** @param pitch how much the camera looks down, in degrees. Nobody's arm reaches as far up as it does ahead. */
    public static float far(float pitch) {
        return FAR - 0.25F * Math.max(0, MathHelper.sin(pitch * MathHelper.RADIANS_PER_DEGREE));
    }

    /**
     * @param camera from the player's feet
     * @param look   where the camera looks
     * @param hand   how far to the side and down the hand is, for each block ahead
     */
    private static Reach toward(Arm arm, Vector3f camera, Vector3f look, Vector2f hand) {
        Vector3f side = new Vector3f(look).cross(0, 1, 0).normalize(), up = new Vector3f(side).cross(look);
        // It comes from the player's own side, which is the other one in the picture.
        return new Reach(arm, camera, new Vector3f(look).fma(arm == Arm.LEFT ? hand.x : -hand.x, side).fma(-hand.y, up));
    }

    static Reach toward(Arm arm, Vector3f camera, Vector3f look) {
        return toward(arm, camera, look, CORNER);
    }

    /** Without the phone's own camera, which is the case for the game's selfies: the camera is straight in front of the eyes. */
    public static Reach selfie(Arm arm, PlayerEntityRenderState state, float far, Vector2f hand) {
        float yaw = (state.bodyYaw + state.relativeHeadYaw) * MathHelper.RADIANS_PER_DEGREE, pitch = state.pitch * MathHelper.RADIANS_PER_DEGREE;
        Vector3f look = new Vector3f(-MathHelper.sin(yaw) * MathHelper.cos(pitch), -MathHelper.sin(pitch), MathHelper.cos(yaw) * MathHelper.cos(pitch));
        return toward(arm, new Vector3f(0, state.standingEyeHeight, 0).fma(far, look), look.negate(), hand);
    }

    /** Turns all of the player to the camera and not only the head, or the shoulder could be too far away. */
    static void face(PlayerEntityRenderState state) {
        state.bodyYaw += state.relativeHeadYaw;
        state.relativeHeadYaw = 0;
    }

    public void pose(PlayerEntityRenderState state, ModelPart left, ModelPart right) {
        if (state.isInPose(EntityPose.SLEEPING) || state.isInPose(EntityPose.SWIMMING) || state.isInPose(EntityPose.GLIDING) || state.isInPose(EntityPose.SPIN_ATTACK)) return;
        ModelPart part = arm == Arm.LEFT ? left : right;
        // The other way around from how the game puts a player into the world.
        float size = state.baseScale;
        Matrix4f back = new Matrix4f().scale(size).rotateY((180 - state.bodyYaw) * MathHelper.RADIANS_PER_DEGREE).scale(-0.9375F, -0.9375F, 0.9375F).translate(0, -1.501F, 0).scale(1 / 16F).invert();
        Vector3f camera = back.transformPosition(from, new Vector3f()).sub(part.originX, part.originY, part.originZ), way = back.transformDirection(ray, new Vector3f());
        // Where that line comes closest to the shoulder, and from there toward the camera for as long as the arm is.
        float ahead = -camera.dot(way) / way.lengthSquared(), off = new Vector3f(camera).fma(ahead, way).lengthSquared();
        if (off < LONG * LONG) ahead -= (float) Math.sqrt((LONG * LONG - off) / way.lengthSquared());
        way.mul(Math.max(ahead, NEAREST * size)).add(camera);
        float length = way.length();
        way.normalize();
        part.pitch = -(float) Math.acos(Math.clamp(way.y, -1, 1));
        part.yaw = (float) Math.atan2(-way.x, -way.z);
        part.roll = 0;
        part.yScale = Math.clamp(length, 0.75F * HAND, LONGEST) / HAND;
    }
}
