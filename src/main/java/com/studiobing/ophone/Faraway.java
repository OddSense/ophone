package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/** Pictures that keep coming from somewhere else, of which only the newest one counts. */
final class Faraway {
    /** Nobody's phone films larger than this. */
    private static final int LARGEST = 2048;
    private static final long FRESH = 3_000_000_000L;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone call pictures");
        thread.setDaemon(true);
        return thread;
    });

    private final AtomicReference<byte @Nullable []> packed = new AtomicReference<>();
    private final AtomicReference<@Nullable NativeImage> ready = new AtomicReference<>();
    private @Nullable GpuTexture picture;
    private @Nullable GpuTextureView view;
    private long shown;
    private volatile boolean over;

    /** From any thread. */
    void next(byte[] jpeg) {
        // The one before hasn't been unpacked yet, so this takes its place.
        if (packed.getAndSet(jpeg) == null) WORK.execute(this::unpack);
    }

    private void unpack() {
        byte[] jpeg = packed.getAndSet(null);
        if (jpeg == null || over) return;
        try {
            NativeImage image = Jpeg.read(jpeg);
            if (image.getWidth() > LARGEST || image.getHeight() > LARGEST) image.close();
            else put(image);
        } catch (IOException ignored) {
            // The next one comes in a moment.
        }
    }

    private void put(@Nullable NativeImage image) {
        NativeImage before = ready.getAndSet(image);
        if (before != null) before.close();
        if (over && image != null) put(null);
    }

    /** What it shows right now, or null if nothing has come for a while. Only while drawing. */
    @Nullable GpuTextureView view() {
        NativeImage next = ready.getAndSet(null);
        if (next != null) try (next) {
            var device = RenderSystem.getDevice();
            if (picture == null || picture.getWidth(0) != next.getWidth() || picture.getHeight(0) != next.getHeight()) {
                away();
                picture = device.createTexture("oPhone call", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, next.getWidth(), next.getHeight(), 1, 1);
                view = device.createTextureView(picture);
            }
            device.createCommandEncoder().writeToTexture(picture, next);
            shown = System.nanoTime();
        }
        return System.nanoTime() - shown < FRESH ? view : null;
    }

    /** The last one, however long ago that was. Only while drawing. */
    @Nullable GpuTextureView last() {
        view();
        return view;
    }

    /** Whether something has come in the last moments. */
    boolean moves() {
        return view != null && System.nanoTime() - shown < FRESH / 2;
    }

    private void away() {
        if (view != null) view.close();
        if (picture != null) picture.close();
        view = null;
        picture = null;
    }

    /** On the game's own thread. */
    void close() {
        over = true;
        put(null);
        away();
    }
}
