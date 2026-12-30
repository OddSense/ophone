package com.studiobing.ophone.other;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The same from a mod whose turn comes before the phone's. */
@Mixin(value = GameRenderer.class, priority = 900)
abstract class EarlyZoomMixin {
    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private float other$earlier(float fov) {
        return fov / Float.parseFloat(System.getProperty("OtherZoom.earlier", "1"));
    }
}
