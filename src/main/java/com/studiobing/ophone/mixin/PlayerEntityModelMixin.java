package com.studiobing.ophone.mixin;

import com.studiobing.ophone.Within;
import com.studiobing.ophone.Held;
import com.studiobing.ophone.OPhone;
import com.studiobing.ophone.Reach;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The arm that holds the phone is where the phone is, and in a selfie and in a call it reaches for the camera. */
@Mixin(PlayerEntityModel.class)
abstract class PlayerEntityModelMixin extends BipedEntityModel<PlayerEntityRenderState> {
    private PlayerEntityModelMixin(ModelPart root) {
        super(root);
    }

    @Inject(method = "setAngles(Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;)V", at = @At("TAIL"))
    private void ophone$reach(PlayerEntityRenderState state, CallbackInfo info) {
        Reach reach = state.getData(Reach.KEY);
        if (reach == null) {
            var client = MinecraftClient.getInstance();
            if (OPhone.phone() == null || client.player == null || state.id != client.player.getId() || !OPhone.phone().selfie()) {
                Held held = state.getData(Held.KEY);
                if (held != null) held.pose(state, leftArm, rightArm);
                return;
            }
            var camera = client.gameRenderer.getCamera();
            float most = Reach.far(-state.pitch), far = camera == null ? most : (float) camera.getCameraPos().distanceTo(client.player.getCameraPosVec(camera.getLastTickProgress()));
            reach = Reach.selfie(client.player.getMainArm().getOpposite(), state, Within.of(far, 0.3F, most), OPhone.phone().corner());
        }
        reach.pose(state, leftArm, rightArm);
    }
}
