package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fitness counts the blocks that the player puts down, which nothing else tells about, and the island looks after what was planted. */
@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    @Inject(method = "place(Lnet/minecraft/item/ItemPlacementContext;)Lnet/minecraft/util/ActionResult;", at = @At("RETURN"))
    private void ophone$placed(ItemPlacementContext context, CallbackInfoReturnable<ActionResult> info) {
        // In a world of one's own, the server's side of it runs in the same game.
        if (OPhone.phone() != null && context.getWorld().isClient() && info.getReturnValue().isAccepted() && context.getPlayer() == MinecraftClient.getInstance().player) {
            OPhone.phone().placed();
            OPhone.phone().planted(context.getBlockPos());
        }
    }
}
