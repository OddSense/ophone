package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The mouse with the camera up, through the game's own way from a button to what it does. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class ClickTest {
    private static final InputUtil.Key RIGHT = InputUtil.Type.MOUSE.createFromCode(GLFW.GLFW_MOUSE_BUTTON_RIGHT);

    /** As many of the game's ticks, 20 for a second. */
    private static void ticks(int count) throws Exception {
        var input = MinecraftClient.class.getDeclaredMethod("handleInputEvents");
        input.setAccessible(true);
        for (int i = 0; i < count; i++) {
            input.invoke(MinecraftClient.getInstance());
            Thread.sleep(50);
        }
    }

    private static void down() {
        KeyBinding.setKeyPressed(RIGHT, true);
        KeyBinding.onKeyPressed(RIGHT);
    }

    private static void up() {
        KeyBinding.setKeyPressed(RIGHT, false);
    }

    @Test
    void turnsOnce() throws Exception {
        Shots shots = new Shots("click");
        PictureTest.set(null, OPhone.class, "phone", shots.phone);
        Studio.put("mouse", TestWorld.make(Mouse.class));
        Studio.put("currentScreen", null);
        shots.phone.home.install(App.CAMERA);
        shots.phone.open(App.CAMERA);
        shots.finger.set("where", Phone.Where.AIM);
        shots.finger.pause(500);
        CameraPage camera = (CameraPage) shots.phone.page();
        assertTrue(shots.phone.aiming());
        assertFalse(camera.selfie());

        int turns = 0;
        boolean before = false;
        down();
        for (int i = 0; i < 30; i++) {
            ticks(1);
            if (camera.selfie() != before) turns++;
            before = camera.selfie();
        }
        up();
        assertEquals(1, turns, "held down for a second and a half");
        assertTrue(camera.selfie());

        // A worn button that clicks twice.
        down();
        up();
        down();
        up();
        ticks(4);
        assertFalse(camera.selfie());
        ticks(10);
        down();
        up();
        ticks(1);
        assertTrue(camera.selfie(), "and the next real click");
        PictureTest.set(null, OPhone.class, "phone", null);
        shots.close();
    }
}
