package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import net.minecraft.client.sound.MusicTracker;
import net.minecraft.client.sound.SoundInstance;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game's own music waits while the phone plays some, and doesn't start the moment that's over. */
@Mixin(MusicTracker.class)
abstract class MusicTrackerMixin {
    @Shadow
    private @Nullable SoundInstance current;
    @Shadow
    private int timeUntilNextSong;

    @Shadow
    public abstract void stop();

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void ophone$wait(CallbackInfo info) {
        if (OPhone.phone() == null || !OPhone.phone().plays()) return;
        if (current != null) stop();
        timeUntilNextSong = 1200;
        info.cancel();
    }
}
