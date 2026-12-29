package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import com.studiobing.ophone.Spare;
import net.minecraft.client.option.InactivityFpsLimiter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Without the world to draw, the game would make hundreds of pictures a second, and the film would have to share with all of them. */
@Mixin(InactivityFpsLimiter.class)
abstract class InactivityFpsLimiterMixin {
    @Inject(method = "update", at = @At("RETURN"), cancellable = true, require = 0)
    private void ophone$calm(CallbackInfoReturnable<Integer> info) {
        if (info.getReturnValueI() > Spare.MOST && OPhone.phone() != null && OPhone.phone().spare.on()) info.setReturnValue(Spare.MOST);
    }
}
