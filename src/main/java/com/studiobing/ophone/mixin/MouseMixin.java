package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import com.studiobing.ophone.Phone;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** With a video in hand, the mouse wheel is for that and not for the hotbar. The camera zooms with it. */
@Mixin(Mouse.class)
abstract class MouseMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void ophone$scroll(long window, double sideways, double up, CallbackInfo info) {
        Phone phone = OPhone.phone();
        if (phone == null || window != client.getWindow().getHandle() || client.currentScreen != null || client.getOverlay() != null || client.player == null || !phone.scrolls()) return;
        phone.scroll(up);
        info.cancel();
    }

    /** What's far away would fly past otherwise. */
    @ModifyArg(method = "updateMouse", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/network/ClientPlayerEntity;changeLookDirection(DD)V"), index = 0)
    private double ophone$slowAcross(double across) {
        return OPhone.phone() == null ? across : across / OPhone.phone().steady();
    }

    @ModifyArg(method = "updateMouse", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/network/ClientPlayerEntity;changeLookDirection(DD)V"), index = 1)
    private double ophone$slowDown(double down) {
        return OPhone.phone() == null ? down : down / OPhone.phone().steady();
    }
}
