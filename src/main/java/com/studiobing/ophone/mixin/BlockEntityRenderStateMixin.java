package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.block.entity.state.BlockEntityRenderState;
import net.minecraft.client.render.command.ModelCommandRenderer;
import net.minecraft.util.math.Vec3d;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The same for chests, signs, and everything else that isn't drawn with the other blocks. */
@Mixin(BlockEntityRenderState.class)
abstract class BlockEntityRenderStateMixin {
    @Inject(method = "updateBlockEntityRenderState", at = @At("TAIL"), require = 0)
    private static void ophone$light(BlockEntity thing, BlockEntityRenderState state, ModelCommandRenderer.@Nullable CrumblingOverlayCommand cracks, CallbackInfo info) {
        if (OPhone.phone() != null) state.lightmapCoordinates = OPhone.phone().beam.on(state.lightmapCoordinates, Vec3d.ofBottomCenter(state.pos).add(0, 0.6, 0), 0.8F);
    }
}
