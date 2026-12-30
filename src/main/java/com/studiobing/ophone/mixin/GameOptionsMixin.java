package com.studiobing.ophone.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.studiobing.ophone.Chats;
import net.minecraft.client.option.GameOptions;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Tells other phones that this player has one, with a part of the skin that doesn't exist. */
@Mixin(GameOptions.class)
abstract class GameOptionsMixin {
    @ModifyReturnValue(method = "getSyncedOptions", at = @At("RETURN"))
    private SyncedClientOptions ophone$mark(SyncedClientOptions options) {
        return Chats.mark(options);
    }
}
