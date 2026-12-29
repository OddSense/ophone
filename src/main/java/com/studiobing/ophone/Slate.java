package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;

/** A picture on the graphics chip that's replaced again and again, like those of a video. Only for the game's own thread. */
final class Slate implements AutoCloseable {
    private @Nullable GpuTexture texture;
    private @Nullable GpuTextureView view;

    @Nullable GpuTextureView view() {
        return view;
    }

    float shape() {
        return texture == null ? 1 : (float) texture.getWidth(0) / texture.getHeight(0);
    }

    void put(NativeImage image) {
        var device = RenderSystem.getDevice();
        if (texture == null || texture.getWidth(0) != image.getWidth() || texture.getHeight(0) != image.getHeight()) {
            close();
            texture = device.createTexture("oPhone picture", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, image.getWidth(), image.getHeight(), 1, 1);
            view = device.createTextureView(texture);
        }
        device.createCommandEncoder().writeToTexture(texture, image);
    }

    @Override
    public void close() {
        if (view != null) view.close();
        if (texture != null) texture.close();
        view = null;
        texture = null;
    }
}
