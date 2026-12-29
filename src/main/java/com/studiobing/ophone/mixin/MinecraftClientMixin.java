package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** With the camera up, the mouse buttons are its own and don't hit or place anything. */
@Mixin(MinecraftClient.class)
abstract class MinecraftClientMixin {
    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void ophone$shoot(CallbackInfoReturnable<Boolean> info) {
        if (OPhone.phone() == null || !OPhone.phone().aiming()) return;
        OPhone.phone().shoot();
        info.setReturnValue(false);
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void ophone$flip(CallbackInfo info) {
        if (OPhone.phone() == null || !OPhone.phone().aiming()) return;
        OPhone.phone().flip();
        info.cancel();
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void ophone$leaveBlocks(boolean breaking, CallbackInfo info) {
        if (OPhone.phone() != null && OPhone.phone().aiming()) info.cancel();
    }
}
