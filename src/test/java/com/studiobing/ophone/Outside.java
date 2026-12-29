package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/** A picture of the game behind the phone that slowly moves to the side, for the camera to look at. */
final class Outside {
    private static final int ROOM = 600;
    private final GpuTexture texture;
    private final long began = System.nanoTime();
    float speed = 60;

    Outside() throws Exception {
        int width = Finger.WIDTH + ROOM, height = Finger.HEIGHT;
        BufferedImage world = javax.imageio.ImageIO.read(new File(System.getProperty("behind"))), large = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = large.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        int high = Math.min(world.getHeight(), world.getWidth() * height / width), top = (world.getHeight() - high) / 2;
        g.drawImage(world, 0, 0, width, height, 0, top, world.getWidth(), top + high, null);
        g.dispose();
        texture = RenderSystem.getDevice().createTexture("outside", 15, TextureFormat.RGBA8, width, height, 1, 1);
        try (NativeImage image = new NativeImage(width, height, false)) {
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setColorArgb(x, height - 1 - y, 0xFF000000 | large.getRGB(x, y));
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image);
        }
        Studio.behind = this::show;
    }

    private void show() {
        int at = Math.floorMod((int) ((System.nanoTime() - began) / 1e9 * speed), 2 * ROOM);
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(texture, MinecraftClient.getInstance().getFramebuffer().getColorAttachment(), 0, 0, 0, at > ROOM ? 2 * ROOM - at : at, 0, Finger.WIDTH, Finger.HEIGHT);
    }
}
