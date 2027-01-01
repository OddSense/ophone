package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** After an interrupted trade, the things of whoever is gone are safe from the one who's still there. */
@Mixin(ClientPlayerInteractionManager.class)
abstract class ClientPlayerInteractionManagerMixin {
    @Inject(method = "interactBlock", at = @At("HEAD"), cancellable = true)
    private void ophone$leaveClosed(ClientPlayerEntity player, Hand hand, BlockHitResult hit, CallbackInfoReturnable<ActionResult> info) {
        if (OPhone.phone() != null && OPhone.phone().locks(hit.getBlockPos())) info.setReturnValue(ActionResult.FAIL);
    }

    @Inject(method = "attackBlock", at = @At("HEAD"), cancellable = true)
    private void ophone$leaveWhole(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> info) {
        if (OPhone.phone() != null && OPhone.phone().locks(pos)) info.setReturnValue(false);
    }

    @Inject(method = "updateBlockBreakingProgress", at = @At("HEAD"), cancellable = true)
    private void ophone$stayWhole(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> info) {
        if (OPhone.phone() != null && OPhone.phone().locks(pos)) info.setReturnValue(false);
    }
}
