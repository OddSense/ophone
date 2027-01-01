package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * How far away everything in a picture was, and what of it is whoever it's of. It comes from the game itself, so it's right for every single pixel. In a file
 * it's a picture too, whose colors are numbers, and that's only on this computer and never sent along with the photo.
 */
final class Depth {
    /** What's as close as this has the largest number there is. */
    static final float CLOSEST = 0.25F;
    final int width, height;
    /** One over the distance in blocks, and how much of it is them, from 0 to 1. */
    final float[] over, who;

    Depth(int width, int height) {
        this.width = width;
        this.height = height;
        over = new float[width * height];
        who = new float[width * height];
    }

    /** From the numbers that {@link Gauge} has written. */
    static Depth of(NativeImage from) {
        Depth to = new Depth(from.getWidth(), from.getHeight());
        long at = from.imageId();
        for (int i = 0; i < to.over.length; i++, at += 4) {
            int color = MemoryUtil.memGetInt(at);
            to.over[i] = ((color & 255) * 256 + (color >> 8 & 255)) / 65535F / CLOSEST;
            to.who[i] = (color >> 16 & 255) / 255F;
        }
        return to;
    }

    NativeImage image() {
        NativeImage to = new NativeImage(width, height, false);
        long at = to.imageId();
        for (int i = 0; i < over.length; i++, at += 4) {
            int far = Math.clamp(Math.round(over[i] * CLOSEST * 65535), 0, 65535);
            MemoryUtil.memPutInt(at, 0xFF000000 | Math.round(who[i] * 255) << 16 | (far & 255) << 8 | far >> 8);
        }
        return to;
    }

    /** As large as the picture it's for. Nothing in between two distances is ever made up, as nothing is there. */
    Depth fit(int wide, int high) {
        if (wide == width && high == height) return this;
        Depth to = new Depth(wide, high);
        for (int y = 0; y < high; y++) {
            int row = Math.min(height - 1, (int) ((y + 0.5F) * height / high)) * width;
            for (int x = 0; x < wide; x++) {
                int from = row + Math.min(width - 1, (int) ((x + 0.5F) * width / wide));
                to.over[y * wide + x] = over[from];
                to.who[y * wide + x] = who[from];
            }
        }
        return to;
    }

    // ---------------------------------------------------------------- in a file

    static Path file(Path folder, Path photo) {
        return folder.resolve(photo.getFileName() + ".depth.png");
    }

    /** Never on the game's own thread. */
    void write(Path folder, Path photo) throws IOException {
        Files.createDirectories(folder);
        Path to = file(folder, photo), next = to.resolveSibling(to.getFileName() + ".new");
        try (NativeImage image = image()) {
            image.writeTo(next);
        }
        Files.move(next, to, StandardCopyOption.REPLACE_EXISTING);
    }

    static @Nullable Depth read(Path folder, Path photo) {
        Path file = file(folder, photo);
        if (!Files.isRegularFile(file)) return null;
        try (NativeImage image = NativeImage.read(Files.newInputStream(file))) {
            return of(image);
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.warn("oPhone doesn't know how far away everything in a photo was: {}", e.getClass().getSimpleName());
            return null;
        }
    }
}
