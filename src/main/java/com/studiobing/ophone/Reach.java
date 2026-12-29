package com.studiobing.ophone;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.EntityPose;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * An arm that holds the phone out to take a picture. It ends right next to the camera and out of sight, however far away that is, so it always looks as
 * if the camera was in that hand.
 *
 * @param to where the hand is, from the player's feet, in blocks of the world
 */
public record Reach(Arm arm, Vector3f to) {
    public static final RenderStateDataKey<Reach> KEY = RenderStateDataKey.create(() -> "oPhone");
    /** Where an arm ends, in the model's own measure. */
    private static final float HAND = 10;

    /**
     * @param camera from the player's feet
     * @param look   where the camera looks
     */
    static Reach toward(Arm arm, Vector3f camera, Vector3f look) {
        Vector3f side = new Vector3f(look).cross(0, 1, 0).normalize(), up = new Vector3f(side).cross(look);
        // It comes from the player's own side, which is the other one in the picture.
        float left = arm == Arm.LEFT ? 1 : -1;
        return new Reach(arm, new Vector3f(camera).fma(0.16F, look).fma(0.2F * left, side).fma(-0.3F, up));
    }

    /** Without the phone's own camera, which is the case for the game's selfies: the camera is straight in front of the eyes. */
    public static Reach selfie(Arm arm, PlayerEntityRenderState state, float far) {
        float yaw = (state.bodyYaw + state.relativeHeadYaw) * MathHelper.RADIANS_PER_DEGREE, pitch = state.pitch * MathHelper.RADIANS_PER_DEGREE;
        Vector3f look = new Vector3f(-MathHelper.sin(yaw) * MathHelper.cos(pitch), -MathHelper.sin(pitch), MathHelper.cos(yaw) * MathHelper.cos(pitch));
        return toward(arm, new Vector3f(0, state.standingEyeHeight, 0).fma(far, look), look.negate());
    }

    public void pose(PlayerEntityRenderState state, ModelPart left, ModelPart right) {
        if (state.isInPose(EntityPose.SLEEPING) || state.isInPose(EntityPose.SWIMMING) || state.isInPose(EntityPose.GLIDING) || state.isInPose(EntityPose.SPIN_ATTACK)) return;
        ModelPart part = arm == Arm.LEFT ? left : right;
        // The other way around from how the game puts a player into the world.
        float size = state.baseScale;
        Vector3f way = new Matrix4f().scale(size).rotateY((180 - state.bodyYaw) * MathHelper.RADIANS_PER_DEGREE).scale(-0.9375F, -0.9375F, 0.9375F).translate(0, -1.501F, 0).scale(1 / 16F)
            .invert().transformPosition(to, new Vector3f()).sub(part.originX, part.originY, part.originZ);
        float length = way.length();
        way.normalize();
        part.pitch = -(float) Math.acos(Math.clamp(way.y, -1, 1));
        part.yaw = (float) Math.atan2(-way.x, -way.z);
        part.roll = 0;
        part.yScale = Math.clamp(length / HAND, 0.8F, 4);
    }
}
