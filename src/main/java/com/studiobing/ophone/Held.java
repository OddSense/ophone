package com.studiobing.ophone;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.EntityPose;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;

/**
 * A phone in somebody's hand, as others see it: the arm without the sword comes up, and the phone is in front of them, turned to their eyes. It's part of
 * what the game remembers about a player for one picture, so it's there in every picture of them, also in a selfie of somebody else.
 *
 * @param wear  which phone it is
 * @param open  how far it's open, from 0 to 1
 * @param close whether they're really looking at it, so it's higher
 * @param mine  whether it's this player's own, so everybody can see what's on it
 * @param turn  1 for something wide
 * @param lit   whether its flashlight is on
 * @param who   whose it is
 */
public record Held(Arm arm, Wear wear, float open, boolean close, boolean mine, float turn, boolean lit, java.util.UUID who) {
    public static final RenderStateDataKey<Held> KEY = RenderStateDataKey.create(() -> "oPhone in the hand");

    /** Right after the game has looked at how a player is. */
    public static void see(AbstractClientPlayerEntity player, PlayerEntityRenderState state) {
        Held held = OPhone.phone() == null ? null : OPhone.phone().held(player);
        if (player == net.minecraft.client.MinecraftClient.getInstance().player && OPhone.phone() != null && OPhone.phone().selfie()) Reach.face(state);
        // Whatever needs the other hand too is more important, and so is lying in bed.
        if (held != null && (state.spectator || player.isUsingItem() && (player.getActiveHand() == net.minecraft.util.Hand.OFF_HAND || pose(state, held.arm.getOpposite()).isTwoHanded())
            || state.isInPose(EntityPose.SLEEPING) || state.isInPose(EntityPose.SWIMMING) || state.isInPose(EntityPose.GLIDING) || state.isInPose(EntityPose.SPIN_ATTACK))) held = null;
        state.setData(KEY, held);
        if (held == null) return;
        if (held.arm == Arm.LEFT) {
            state.leftHandItemState.clear();
            state.leftHandItem = ItemStack.EMPTY;
            state.leftArmPose = BipedEntityModel.ArmPose.EMPTY;
        } else {
            state.rightHandItemState.clear();
            state.rightHandItem = ItemStack.EMPTY;
            state.rightArmPose = BipedEntityModel.ArmPose.EMPTY;
        }
    }

    private static BipedEntityModel.ArmPose pose(PlayerEntityRenderState state, Arm arm) {
        return arm == Arm.LEFT ? state.leftArmPose : state.rightArmPose;
    }

    public void pose(PlayerEntityRenderState state, ModelPart left, ModelPart right) {
        ModelPart part = arm == Arm.LEFT ? left : right;
        // Walking hardly moves it, like for anybody who's reading something.
        float step = MathHelper.cos(state.limbSwingAnimationProgress * 0.6662F) * Math.min(state.limbSwingAmplitude, 1) * 0.07F;
        part.pitch = (close ? -1.45F : -1.22F) + step + (state.isInSneakingPose ? 0.2F : 0) + MathHelper.sin(state.age * 0.067F) * 0.012F;
        part.yaw = arm == Arm.LEFT ? 0.07F : -0.07F;
        part.roll = 0;
    }
}
