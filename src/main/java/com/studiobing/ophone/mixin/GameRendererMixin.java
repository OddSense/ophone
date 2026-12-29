package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.RenderTickCounter;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The phone's camera zooms like a spyglass does, so what it sees stays sharp. Its flashlight shines on the world that was
 * just drawn, and a film on it leaves the world out most of the time.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "renderWorld", at = @At("HEAD"), cancellable = true, require = 0)
    private void ophone$spare(RenderTickCounter counter, CallbackInfo info) {
        if (OPhone.phone() != null && OPhone.phone().spare.skip()) info.cancel();
    }

    @Inject(method = "renderWorld", at = @At("TAIL"), require = 0)
    private void ophone$keep(RenderTickCounter counter, CallbackInfo info) {
        if (OPhone.phone() != null) OPhone.phone().spare.drawn();
    }

    @ModifyArg(method = "renderWorld", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/RawProjectionMatrix;set(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"), require = 0)
    private Matrix4f ophone$drawn(Matrix4f projection) {
        if (OPhone.phone() != null) OPhone.phone().beam.drawn(projection);
        return projection;
    }

    @Inject(method = "renderWorld", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/WorldRenderer;render(Lnet/minecraft/client/util/memory/ObjectAllocator;Lnet/minecraft/client/render/RenderTickCounter;ZLnet/minecraft/client/render/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V", shift = At.Shift.AFTER), require = 0)
    private void ophone$shine(RenderTickCounter counter, CallbackInfo info) {
        if (OPhone.phone() != null) OPhone.phone().beam.after();
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void ophone$zoom(Camera camera, float tickProgress, boolean changing, CallbackInfoReturnable<Float> info) {
        if (OPhone.phone() == null) return;
        float zoom = OPhone.phone().optic();
        if (zoom != 1) info.setReturnValue((float) Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(info.getReturnValueF()) / 2) / zoom)));
    }
}
