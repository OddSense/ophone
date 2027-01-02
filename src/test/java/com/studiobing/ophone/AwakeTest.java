package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

/** Somebody on a call who isn't on the screen, with a mod that only moves a part of them then. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class AwakeTest {
    /** All that such a mod does for somebody nobody looks at. */
    private static void little(OtherClientPlayerEntity who) {
        who.resetPosition();
        who.age++;
        who.tickMovement();
    }

    @Test
    void calm() throws Exception {
        Studio.open();
        Stage stage = new Stage(null, false);
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        OtherClientPlayerEntity kai = stage.visit("Kai", 6, -14, 150);
        TestWorld.putAny(net.minecraft.client.world.ClientWorld.class, stage.world, "client", MinecraftClient.getInstance());
        // What made them spin: where the head was long ago.
        float without = most(kai, false), with = most(kai, true);
        System.out.printf("LIVE the head jumps %.1f degrees without it and %.1f with it%n", without, with);
        assertTrue(without > 40, "that's the mistake");
        assertTrue(with < 12, "and it's gone");
        Stage.leave();
    }

    /** Turns around slowly and walks. @return how far the head jumps at most from one picture to the next */
    private static float most(OtherClientPlayerEntity kai, boolean filmed) {
        kai.setYaw(150);
        kai.headYaw = kai.lastHeadYaw = kai.bodyYaw = kai.lastBodyYaw = 150;
        Awake.clear();
        Float before = null;
        float most = 0, legs = 0;
        Vec3d at = kai.getEntityPos();
        for (int tick = 0; tick < 60; tick++) {
            kai.updateTrackedHeadRotation(150 + tick * 4, 3);
            at = at.add(0.05, 0, 0.1);
            little(kai);
            kai.setPosition(at);
            if (filmed) {
                Awake.filmed(kai);
                Awake.tick();
            }
            for (float part = 0; part < 1; part += 0.25F) {
                var state = (PlayerEntityRenderState) Lens.state(MinecraftClient.getInstance(), kai, part);
                float head = state.bodyYaw + state.relativeHeadYaw;
                if (before != null && tick > 2) most = Math.max(most, Math.abs(MathHelper.wrapDegrees(head - before)));
                before = head;
                legs = Math.max(legs, state.limbSwingAmplitude);
                if (filmed && tick > 20) assertTrue(Math.abs(state.relativeHeadYaw) <= 62, "the body follows: " + state.relativeHeadYaw);
            }
        }
        if (filmed) assertTrue(legs > 0.1F, "and they walk");
        return most;
    }
}
