package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import net.minecraft.block.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The flashlight has to know about every block that comes or goes in its light. */
@Mixin(ClientWorld.class)
abstract class ClientWorldMixin {
    @Inject(method = "updateListeners", at = @At("HEAD"), require = 0)
    private void ophone$changed(BlockPos at, BlockState before, BlockState now, int flags, CallbackInfo info) {
        if (OPhone.phone() != null) OPhone.phone().beam.changed(at.getX(), at.getY(), at.getZ());
    }
}
