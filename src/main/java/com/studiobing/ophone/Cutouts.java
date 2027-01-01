package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Who and what can be lifted out of a photo: for every pixel the number of whoever it is, or 0. {@link Stencil} finds that out when the photo is taken, as
 * nobody could tell from the picture alone. Like everything else the phone knows about a photo, it never leaves this computer.
 */
final class Cutouts {
    /** How high one is that's only looked at, and how high one can be. */
    static final int SEEN = 480, LARGEST = 4096;
    /** How many there can be. */
    static final int MOST = 8;
    /** Whoever takes less than this part of the photo, or of its longer side, is only a dot. */
    private static final float LEAST = 0.0009F, SHORT = 0.035F;

    final int width, height;
    final byte[] which;

    private Cutouts(int width, int height, byte[] which) {
        this.width = width;
        this.height = height;
        this.which = which;
    }

    /** From what the graphics chip has found, or null if there's nobody in it who's large enough. */
    static @Nullable Cutouts of(NativeImage from) {
        Cutouts all = new Cutouts(from.getWidth(), from.getHeight(), new byte[from.getWidth() * from.getHeight()]);
        long at = from.imageId();
        for (int i = 0; i < all.which.length; i++, at += 4) all.which[i] = MemoryUtil.memGetByte(at);
        return all.cleared() ? all : null;
    }

    /** @return whether there's still somebody */
    private boolean cleared() {
        int[] count = new int[256];
        int[][] sides = new int[256][];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int one = which[y * width + x] & 255;
            if (one == 0) continue;
            count[one]++;
            int[] at = sides[one] == null ? sides[one] = new int[]{x, y, x, y} : sides[one];
            at[0] = Math.min(at[0], x);
            at[2] = Math.max(at[2], x);
            at[3] = y;
        }
        boolean any = false;
        boolean[] fine = new boolean[256];
        for (int i = 1; i < 256; i++) {
            if (count[i] == 0) continue;
            fine[i] = count[i] >= LEAST * which.length && Math.max(sides[i][2] - sides[i][0], sides[i][3] - sides[i][1]) >= SHORT * Math.max(width, height);
            any |= fine[i];
        }
        for (int i = 0; i < which.length; i++) if (!fine[which[i] & 255]) which[i] = 0;
        return any;
    }

    /** Whoever is at a place of the photo, or close to it, as nobody hits somebody small exactly. 0 is nobody. */
    int at(float u, float v, float reach) {
        int x = (int) (u * width), y = (int) (v * height), far = Math.round(reach * width), found = 0, least = far * far + 1;
        for (int j = Math.max(0, y - far); j <= Math.min(height - 1, y + far); j++) {
            for (int i = Math.max(0, x - far); i <= Math.min(width - 1, x + far); i++) {
                int off = (i - x) * (i - x) + (j - y) * (j - y);
                if (off >= least || which[j * width + i] == 0) continue;
                least = off;
                found = which[j * width + i] & 255;
            }
        }
        return found;
    }

    /** All of one, from 0 to 1: left, top, right and bottom. Null if it isn't in there. */
    float @Nullable [] rect(int one) {
        int left = width, top = height, right = -1, bottom = -1;
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            if ((which[y * width + x] & 255) != one) continue;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = y;
        }
        return right < 0 ? null : new float[]{(float) left / width, (float) top / height, (right + 1F) / width, (bottom + 1F) / height};
    }

    /** The same after the photo was edited, where whoever was cut off isn't in it anymore. Null if that's everybody. */
    @Nullable Cutouts edited(Edit edit, float shape) {
        boolean aside = edit.turns % 2 != 0;
        float grow = edit.lean == 0 ? 1 : Edit.grown(edit.shape(shape), edit.lean);
        int wide = Math.max(1, Math.round((aside ? height : width) * (edit.right - edit.left) / grow)), high = Math.max(1, Math.round((aside ? width : height) * (edit.bottom - edit.top) / grow));
        Cutouts to = new Cutouts(wide, high, new byte[wide * high]);
        float[] place = new float[2];
        for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) {
            edit.from((x + 0.5F) / wide, (y + 0.5F) / high, shape, place);
            to.which[y * wide + x] = which[Within.of((int) (place[1] * height), 0, height - 1) * width + Within.of((int) (place[0] * width), 0, width - 1)];
        }
        return to.cleared() ? to : null;
    }

    /** With fewer pixels, if it's higher than that. */
    private Cutouts fit(int highest) {
        if (height <= highest) return this;
        int wide = Math.max(1, Math.round((float) width * highest / height));
        Cutouts to = new Cutouts(wide, highest, new byte[wide * highest]);
        for (int y = 0; y < highest; y++) for (int x = 0; x < wide; x++) {
            to.which[y * wide + x] = which[(int) ((y + 0.5F) * height / highest) * width + (int) ((x + 0.5F) * width / wide)];
        }
        return to;
    }

    // ---------------------------------------------------------------- in a file

    static Path file(Path folder, Path photo) {
        return folder.resolve(photo.getFileName() + ".who.png");
    }

    /** Never on the game's own thread. */
    void write(Path folder, Path photo) throws IOException {
        Files.createDirectories(folder);
        Path to = file(folder, photo), next = to.resolveSibling(to.getFileName() + ".new");
        try (NativeImage image = new NativeImage(width, height, false)) {
            long at = image.imageId();
            for (int i = 0; i < which.length; i++, at += 4) MemoryUtil.memPutInt(at, 0xFF000000 | which[i] & 255);
            image.writeTo(next);
        }
        Files.move(next, to, StandardCopyOption.REPLACE_EXISTING);
    }

    /** What's known about a photo. An older portrait at least knows who it's of. */
    static @Nullable Cutouts read(Path folder, Path photo, int highest) {
        Path file = file(folder, photo);
        try {
            if (Files.isRegularFile(file)) try (NativeImage image = NativeImage.read(Files.newInputStream(file))) {
                Cutouts all = of(image);
                return all == null ? null : all.fit(highest);
            }
            Depth depth = Depth.read(folder, photo);
            if (depth == null) return null;
            Cutouts all = new Cutouts(depth.width, depth.height, new byte[depth.who.length]);
            for (int i = 0; i < depth.who.length; i++) all.which[i] = (byte) (depth.who[i] > 0.5F ? 1 : 0);
            return all.cleared() ? all.fit(highest) : null;
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.warn("oPhone doesn't know who's where in a photo: {}", e.getClass().getSimpleName());
            return null;
        }
    }
}
