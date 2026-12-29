package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The game wouldn't even start with a mixin that doesn't fit, and that only shows when its class is loaded. */
class MixinTest {
    @Test
    void fits() throws Exception {
        for (String name : new String[]{"net.minecraft.client.Mouse", "net.minecraft.client.render.GameRenderer", "net.minecraft.client.render.entity.EntityRenderer",
            "net.minecraft.client.render.block.entity.state.BlockEntityRenderState", "net.minecraft.client.world.ClientWorld", "net.minecraft.client.option.InactivityFpsLimiter"}) {
            Class<?> type = Class.forName(name, false, getClass().getClassLoader());
            long ours = Arrays.stream(type.getDeclaredMethods()).filter(method -> method.getName().contains("ophone$")).count();
            System.out.println("LIVE " + name + " has " + ours + " of ours");
            assertTrue(ours > 0, name);
        }
    }
}
