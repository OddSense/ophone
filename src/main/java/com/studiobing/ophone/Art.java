package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** The phone's own pictures. Each one is kept in smaller sizes too, so it stays smooth on a phone that's far away. */
final class Art {
    static final String MARKS = "marks", CLOUD = "cloud", GLOW = "glow", MOON = "moon", BEAM = "maps_beam", STAR = "maps_star", NEEDLE = "maps_pin";
    private static final Map<String, CompletableFuture<List<NativeImage>>> read = new HashMap<>();
    private static final Map<String, GpuTextureView> views = new HashMap<>();

    private Art() {
    }

    /** Reads everything ahead of time, so taking the phone out for the first time doesn't stop the game for a moment. */
    static void load() {
        for (App app : App.values()) read(app.id);
        Util.getMainWorkerExecutor().execute(Emoji::load);
        Util.getMainWorkerExecutor().execute(Figures::load);
        for (String name : new String[]{MARKS, CLOUD, GLOW, MOON, BEAM, STAR, NEEDLE}) read(name);
    }

    /** The same for one that isn't needed until later. */
    static void ahead(String name) {
        if (!views.containsKey(name)) read(name);
    }

    private static CompletableFuture<List<NativeImage>> read(String name) {
        return read.computeIfAbsent(name, one -> CompletableFuture.supplyAsync(() -> {
            try (var in = MinecraftClient.getInstance().getResourceManager().open(OPhone.id("textures/gui/" + one + ".png"))) {
                return sizes(NativeImage.read(in));
            } catch (IOException e) {
                throw new IllegalStateException("oPhone's picture " + one + " is missing", e);
            }
        }, Util.getMainWorkerExecutor()));
    }

    /** All of its sizes, the largest one first. */
    static List<NativeImage> sizes(NativeImage image) {
        List<NativeImage> sizes = new ArrayList<>();
        sizes.add(image);
        while (Math.min(sizes.getLast().getWidth(), sizes.getLast().getHeight()) > 24 && sizes.size() < 5) sizes.add(half(sizes.getLast()));
        return sizes;
    }

    /** Half as large. */
    static NativeImage half(NativeImage from) {
        int width = from.getWidth() / 2, height = from.getHeight() / 2;
        NativeImage to = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int alpha = 0, red = 0, green = 0, blue = 0;
                for (int i = 0; i < 4; i++) {
                    int color = from.getColorArgb(x * 2 + (i & 1), y * 2 + (i >> 1)), a = color >>> 24;
                    alpha += a;
                    // What can't be seen has no say in the color.
                    red += (color >> 16 & 255) * a;
                    green += (color >> 8 & 255) * a;
                    blue += (color & 255) * a;
                }
                to.setColorArgb(x, y, alpha == 0 ? 0x00FFFFFF : (alpha + 2) / 4 << 24 | red / alpha << 16 | green / alpha << 8 | blue / alpha);
            }
        }
        return to;
    }

    static GpuTextureView view(String name) {
        GpuTextureView view = views.get(name);
        if (view != null) return view;
        view = upload(name, read(name).join());
        views.put(name, view);
        read.remove(name);
        return view;
    }

    /** Onto the graphics chip. The pictures are gone after that. */
    static GpuTextureView upload(String name, List<NativeImage> sizes) {
        NativeImage first = sizes.getFirst();
        var device = RenderSystem.getDevice();
        GpuTexture texture = device.createTexture("oPhone " + name, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, first.getWidth(), first.getHeight(), 1, sizes.size());
        for (int i = 0; i < sizes.size(); i++) {
            NativeImage one = sizes.get(i);
            device.createCommandEncoder().writeToTexture(texture, one, i, 0, 0, 0, one.getWidth(), one.getHeight(), 0, 0);
            one.close();
        }
        return device.createTextureView(texture);
    }

    static GpuSampler smooth() {
        return RenderSystem.getSamplerCache().get(FilterMode.LINEAR, true);
    }
}
