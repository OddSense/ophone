package com.studiobing.ophone.mixin;

import com.studiobing.ophone.Awake;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** So a phone that films somebody knows whether the game has moved all of them. */
@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    @Inject(method = "baseTick", at = @At("HEAD"))
    private void ophone$whole(CallbackInfo info) {
        LivingEntity who = (LivingEntity) (Object) this;
        if (who.getEntityWorld().isClient()) Awake.whole(who);
    }
}
