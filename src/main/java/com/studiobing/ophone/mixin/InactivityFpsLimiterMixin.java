package com.studiobing.ophone.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.studiobing.ophone.OPhone;
import com.studiobing.ophone.Spare;
import net.minecraft.client.option.InactivityFpsLimiter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Without the world to draw, the game would make hundreds of pictures a second, and the film would have to share with all of them. */
@Mixin(InactivityFpsLimiter.class)
abstract class InactivityFpsLimiterMixin {
    @ModifyReturnValue(method = "update", at = @At("RETURN"), require = 0)
    private int ophone$calm(int most) {
        return most > Spare.MOST && OPhone.phone() != null && OPhone.phone().spare.on() ? Spare.MOST : most;
    }
}
