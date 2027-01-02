package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The pictures of the phone's own wallpapers. All the large ones together would fill a graphics card, so there's a small one of each to choose from, and
 * only the large ones that were in use last stay.
 */
final class Walls {
    /** More than there are ever next to each other. */
    private static final int MOST = 6;
    private static final Map<String, CompletableFuture<List<NativeImage>>> read = new HashMap<>();
    private static final Map<String, GpuTextureView> small = new HashMap<>();
    private static final Map<String, GpuTextureView> large = new LinkedHashMap<>(16, 0.75F, true);

    private Walls() {
    }

    /** The small ones, so there's no wait once somebody looks at all of them. */
    static void ahead() {
        for (String own : Wallpaper.OWN) if (!small.containsKey(own)) read("small/" + own);
    }

    /** The one that's behind everything. */
    static void ahead(String own) {
        if (!large.containsKey(own)) read(own);
    }

    private static CompletableFuture<List<NativeImage>> read(String file) {
        return read.computeIfAbsent(file, one -> CompletableFuture.supplyAsync(() -> {
            try (var in = MinecraftClient.getInstance().getResourceManager().open(OPhone.id("textures/gui/wall/" + one + ".jpg"))) {
                return Art.sizes(Jpeg.read(in.readAllBytes()));
            } catch (IOException e) {
                throw new IllegalStateException("oPhone's wallpaper " + one + " is missing", e);
            }
        }, Util.getMainWorkerExecutor()));
    }

    private static GpuTextureView upload(String file) {
        return Art.upload("wallpaper " + file, read.remove(file).join());
    }

    /** The small one, or null while it's still being read, so nothing ever waits for it. */
    static @Nullable GpuTextureView small(String own) {
        GpuTextureView view = small.get(own);
        if (view == null && read("small/" + own).isDone()) small.put(own, view = upload("small/" + own));
        return view;
    }

    /** @param whole whether it's large. Until that one is read, the small one is there, if it's been seen before. */
    static GpuTextureView view(String own, boolean whole) {
        GpuTextureView view = large.get(own);
        if (view != null) return view;
        if (whole && (read(own).isDone() || !small.containsKey(own))) {
            view = upload(own);
            large.put(own, view);
            var all = large.values().iterator();
            for (int more = large.size() - MOST; more > 0; more--) {
                GpuTextureView oldest = all.next();
                all.remove();
                oldest.close();
                oldest.texture().close();
            }
            return view;
        }
        view = small.get(own);
        if (view == null) {
            read("small/" + own);
            small.put(own, view = upload("small/" + own));
        }
        return view;
    }
}
