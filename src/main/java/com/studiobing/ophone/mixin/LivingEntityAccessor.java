package com.studiobing.ophone.mixin;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.particle.ParticleEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** What the game keeps to itself about somebody. */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
    /** The particles around somebody with effects. It's all the game knows about the effects of others. */
    @Accessor("POTION_SWIRLS")
    static TrackedData<List<ParticleEffect>> ophone$swirls() {
        throw new AssertionError();
    }

    /** How far they've lain down to swim or crawl, once a tick. */
    @Invoker("updateLeaningPitch")
    void ophone$lean();
}
