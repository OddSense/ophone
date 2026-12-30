package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** A small picture of the map around a place, which goes along with it, as whoever gets it may never have been there. */
final class Glimpse {
    /** In a message, in the phone's pixels, and how many of them a block is wide there. */
    static final float WIDE = 50, HIGH = 29, ZOOM = 0.9F;
    private static final int PIXELS = 400, LARGEST = 8000;

    private Glimpse() {
    }

    /** The map around it, with the place in the middle. It's always day on it. */
    static void draw(Canvas c, Atlas atlas, Pin pin, float x, float y, float wide, float high, float round, float zoom) {
        draw(c, atlas, pin, x, y, wide, high, round, zoom, high / 2);
    }

    /** @param middle how far down the place is */
    static void draw(Canvas c, Atlas atlas, Pin pin, float x, float y, float wide, float high, float round, float zoom, float middle) {
        double left = pin.x() + 0.5, down = (pin.near() ? atlas.show(pin.x(), pin.z()) : pin.z() - Atlas.LEVEL - 1) + 0.5 + (high / 2 - middle) / zoom / MapsPage.LOW;
        if (pin.near()) MapsPage.map(c, atlas, x, y, wide, high, round, left, down, zoom, 0);
        else MapsPage.paper(c, x, y, wide, high, round, left - wide / 2 / zoom, down - high / 2 / zoom / MapsPage.LOW, zoom);
    }

    /** @param then gets a JPEG, or null if there's no picture of it */
    static void take(Atlas atlas, Pin pin, Consumer<byte @Nullable []> then) {
        CompletableFuture<byte @Nullable []> done = new CompletableFuture<>();
        // A message never waits for this forever.
        done.completeOnTimeout(null, 3, TimeUnit.SECONDS).thenAccept(picture -> MinecraftClient.getInstance().execute(() -> then.accept(picture)));
        if (!pin.near()) {
            done.complete(null);
            return;
        }
        int wide = PIXELS, high = Math.round(PIXELS * HIGH / WIDE);
        try (Easel easel = new Easel(wide, high)) {
            easel.draw(c -> draw(c, atlas, pin, Canvas.X, Canvas.Y, Canvas.WIDTH, Easel.high(wide, high), 0, ZOOM * Canvas.WIDTH / WIDE));
            var device = RenderSystem.getDevice();
            GpuBuffer buffer = device.createBuffer(() -> "oPhone map", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, wide * high * 4);
            device.createCommandEncoder().copyTextureToBuffer(easel.picture(), buffer, 0, () -> {
                BufferedImage image = new BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB);
                try (buffer; var view = device.createCommandEncoder().mapBuffer(buffer, true, false)) {
                    ByteBuffer data = view.data();
                    // The graphics chip starts at the bottom.
                    for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) {
                        int at = ((high - 1 - y) * wide + x) * 4;
                        image.setRGB(x, y, (data.get(at) & 255) << 16 | (data.get(at + 1) & 255) << 8 | data.get(at + 2) & 255);
                    }
                }
                CompletableFuture.runAsync(() -> {
                    try {
                        done.complete(Prints.jpeg(image, LARGEST));
                    } catch (IOException e) {
                        done.complete(null);
                    }
                });
            }, 0);
        } catch (RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't take a picture of the map", e);
            done.complete(null);
        }
    }
}
