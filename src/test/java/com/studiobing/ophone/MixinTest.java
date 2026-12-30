package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    /** Other mods zoom too, and the phone may only change the view for its own camera. */
    @Test
    void zooms() throws Exception {
        Phone real = new Shots("zooms").phone;
        var renderer = net.minecraft.client.MinecraftClient.getInstance().gameRenderer;
        var fov = net.minecraft.client.render.GameRenderer.class.getDeclaredMethod("getFov", net.minecraft.client.render.Camera.class, float.class, boolean.class);
        fov.setAccessible(true);
        float usual = (float) fov.invoke(renderer, renderer.getCamera(), 1F, false);
        assertEquals(70, usual, 0.01F);
        try {
            for (boolean phone : new boolean[]{false, true}) {
                PictureTest.set(null, OPhone.class, "phone", phone ? real : null);
                System.setProperty("OtherZoom.closer", "4");
                System.setProperty("OtherZoom.earlier", "1");
                assertEquals(usual / 4, (float) fov.invoke(renderer, renderer.getCamera(), 1F, false), 0.01F, "after the phone's turn, with a phone: " + phone);
                System.setProperty("OtherZoom.earlier", "2");
                assertEquals(usual / 8, (float) fov.invoke(renderer, renderer.getCamera(), 1F, false), 0.01F, "and before it");
                System.setProperty("OtherZoom.closer", "1");
                System.setProperty("OtherZoom.earlier", "1");
            }
        } finally {
            System.clearProperty("OtherZoom.closer");
            System.clearProperty("OtherZoom.earlier");
            PictureTest.set(null, OPhone.class, "phone", null);
        }
    }
}
