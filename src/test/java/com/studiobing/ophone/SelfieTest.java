package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** A selfie like it is in the game: the phone in the middle of the window, and behind it the player whose hand holds it. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class SelfieTest {
    private static final int W = 2576, H = 1449;

    @Test
    void holds() throws Exception {
        Shots shots = new Shots("selfie");
        Phone phone = shots.phone;
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        var stage = shots.stage;
        var me = stage.visit("OddSense_", 12, 14, 200);
        Scenery scenery = new Scenery();
        Lens lens = new Lens(scenery);
        for (int i = 0; i < 400 && (i < 40 || !scenery.done()); i++) {
            lens.film(me, true, 480, 640);
            Thread.sleep(16);
        }
        var state = Lens.class.getDeclaredMethod("state", MinecraftClient.class, net.minecraft.entity.Entity.class, float.class);
        state.setAccessible(true);
        var ready = Lens.class.getDeclaredMethod("ready", long.class, Object.class, int.class, int.class);
        ready.setAccessible(true);
        var draw = Lens.class.getDeclaredMethod("draw", ClientWorld.class, Vec3d.class, Vector3f.class, List.class, int.class, int.class, float.class);
        draw.setAccessible(true);
        MinecraftClient client = MinecraftClient.getInstance();
        phone.home.install(App.CAMERA);
        phone.open(App.CAMERA, "selfie");
        shots.finger.pause(700);
        assertTrue(phone.selfie());
        for (int[] way : new int[][]{{0, 0}, {28, 0}, {55, 0}, {-30, 0}, {-60, 0}, {10, 45}}) {
            PlayerEntityRenderState player = (PlayerEntityRenderState) (EntityRenderState) state.invoke(null, client, me, 1F);
            player.pitch = way[0];
            player.relativeHeadYaw = way[1];
            Reach.face(player);
            float yaw = player.bodyYaw * MathHelper.RADIANS_PER_DEGREE, pitch = way[0] * MathHelper.RADIANS_PER_DEGREE, far = Reach.far(-way[0]);
            Vector3f look = new Vector3f(-MathHelper.sin(yaw) * MathHelper.cos(pitch), -MathHelper.sin(pitch), MathHelper.cos(yaw) * MathHelper.cos(pitch));
            // The window has this size before anybody asks for the corner of the phone in it.
            Studio.show(W / 2, H / 2, 2, context -> {
            });
            player.setData(Reach.KEY, Reach.selfie(Arm.LEFT, player, far, phone.corner()));
            Vec3d eyes = new Vec3d(me.getX(), me.getY() + me.getStandingEyeHeight(), me.getZ()), at = eyes.add(look.x * far, look.y * far, look.z * far);
            ready.invoke(lens, System.nanoTime(), "game" + way[0], W, H - H % 2);
            draw.invoke(lens, stage.world, at, new Vector3f(look).negate(), List.of(player), W, H - H % 2, 0.65F / (float) Reach.WIDE);
            var picture = lens.picture();
            Studio.behind = () -> RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(picture, client.getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, W, H - H % 2);
            long end = System.nanoTime() + 700_000_000L;
            while (System.nanoTime() < end) Studio.show(W / 2, H / 2, 2, context -> phone.draw(context, -1, -1));
            BufferedImage image = Studio.draw(W / 2, H / 2, 2, 0xFF000000, context -> phone.draw(context, -1, -1));
            BufferedImage solid = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            solid.createGraphics().drawImage(image, 0, 0, null);
            Studio.save(solid, new File(System.getProperty("pictures"), "selfie-" + way[0] + "-" + way[1] + ".png"));
        }
        Studio.behind = null;
        client.options.setPerspective(Perspective.FIRST_PERSON);
        shots.close();
    }
}
