package com.studiobing.ophone.other;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Zooms the way Zoomify does, to see whether the phone lets other mods do that. */
@Mixin(GameRenderer.class)
abstract class ZoomMixin {
    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private float other$later(float fov) {
        return fov / Float.parseFloat(System.getProperty("OtherZoom.closer", "1"));
    }
}
