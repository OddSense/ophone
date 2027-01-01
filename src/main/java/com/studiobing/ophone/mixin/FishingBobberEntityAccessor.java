package com.studiobing.ophone.mixin;

import net.minecraft.entity.projectile.FishingBobberEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether something pulls on the line, which is also why it goes down. */
@Mixin(FishingBobberEntity.class)
public interface FishingBobberEntityAccessor {
    @Accessor("caughtFish")
    boolean ophone$bites();
}
