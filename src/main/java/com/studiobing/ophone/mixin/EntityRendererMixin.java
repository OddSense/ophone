package com.studiobing.ophone.mixin;

import com.studiobing.ophone.OPhone;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Whoever the flashlight shines on isn't in the dark. */
@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
    @Inject(method = "updateRenderState", at = @At("TAIL"), require = 0)
    private void ophone$light(Entity entity, EntityRenderState state, float part, CallbackInfo info) {
        if (OPhone.phone() != null) state.light = OPhone.phone().beam.on(state.light, new Vec3d(state.x, state.y, state.z), state.height);
    }
}
