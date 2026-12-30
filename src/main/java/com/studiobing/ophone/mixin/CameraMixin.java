package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import com.studiobing.ophone.Reach;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** For a selfie, the camera is only as far away as an arm. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow
    private float pitch;

    @ModifyVariable(method = "clipToSpace", at = @At("HEAD"), argsOnly = true)
    private float ophone$arm(float far) {
        return OPhone.phone() != null && OPhone.phone().selfie() ? Math.min(far, Reach.far(pitch)) : far;
    }
}
