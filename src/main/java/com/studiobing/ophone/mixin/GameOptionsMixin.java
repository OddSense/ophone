package com.studiobing.ophone.mixin;

import com.studiobing.ophone.Chats;
import net.minecraft.client.option.GameOptions;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells other phones that this player has one, with a part of the skin that doesn't exist. */
@Mixin(GameOptions.class)
abstract class GameOptionsMixin {
    @Inject(method = "getSyncedOptions", at = @At("RETURN"), cancellable = true)
    private void ophone$mark(CallbackInfoReturnable<SyncedClientOptions> info) {
        info.setReturnValue(Chats.mark(info.getReturnValue()));
    }
}
