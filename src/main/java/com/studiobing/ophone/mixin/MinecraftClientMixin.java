package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** With the camera up, the mouse buttons are its own and don't hit or place anything. */
@Mixin(MinecraftClient.class)
abstract class MinecraftClientMixin {
    /** A container that's only open for a trade never shows its menu. */
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void ophone$catch(@Nullable Screen screen, CallbackInfo info) {
        if (OPhone.phone() != null && OPhone.phone().catches(screen)) info.cancel();
    }

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void ophone$shoot(CallbackInfoReturnable<Boolean> info) {
        if (OPhone.phone() == null || !OPhone.phone().aiming()) return;
        OPhone.phone().shoot();
        info.setReturnValue(false);
    }

    /** The first of the two is for a click. The other one goes on for as long as the button is down, which would turn the camera over and over. */
    @Inject(method = "handleInputEvents", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MinecraftClient;doItemUse()V", ordinal = 0))
    private void ophone$flip(CallbackInfo info) {
        if (OPhone.phone() != null && OPhone.phone().aiming()) OPhone.phone().flip();
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void ophone$leaveItems(CallbackInfo info) {
        if (OPhone.phone() != null && OPhone.phone().aiming()) info.cancel();
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void ophone$leaveBlocks(boolean breaking, CallbackInfo info) {
        if (OPhone.phone() != null && OPhone.phone().aiming()) info.cancel();
    }
}
