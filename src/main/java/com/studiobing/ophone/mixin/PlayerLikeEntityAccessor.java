package com.studiobing.ophone.mixin;

import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.entity.data.TrackedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which parts of the skin somebody shows. */
@Mixin(PlayerLikeEntity.class)
public interface PlayerLikeEntityAccessor {
    @Accessor("PLAYER_MODE_CUSTOMIZATION_ID")
    static TrackedData<Byte> ophone$parts() {
        throw new AssertionError();
    }
}
