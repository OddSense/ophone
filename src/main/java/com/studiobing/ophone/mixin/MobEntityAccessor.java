package com.studiobing.ophone.mixin;

import net.minecraft.entity.mob.MobEntity;
import net.minecraft.sound.SoundEvent;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What an animal sounds like when nothing's going on, so a pet can be heard when somebody looks for it. */
@Mixin(MobEntity.class)
public interface MobEntityAccessor {
    @Invoker("getAmbientSound")
    @Nullable SoundEvent ophone$sound();
}
