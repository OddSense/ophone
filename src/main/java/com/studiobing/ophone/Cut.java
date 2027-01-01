package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * Somebody or something that was cut out of a photo, with room around it for an edge, and what it needs to float above the photo: the light along its edge and
 * its shadow, which are white and black with more or less of it there. It's always about as large, however small it was, so an edge looks the same on all of them.
 */
final class Cut implements AutoCloseable {
    /** How long its longer side is, in pixels, and the least it's made larger to. With the room around it it's still as large as a sticker can be. */
    private static final int LONG = 424, SMALL = 300;
    private static final int FINE = 4;

    final int width, height;
    /** How long its longer side is without the room around it, and how wide that room is. */
    final int size, room;
    /** The colors, without anything that's clear, and how much of each pixel is there. */
    final int[] colors;
    final float[] solid;
    /** Where all of it is in the photo, with the room, from 0 to 1: left, top, right and bottom. */
    final float[] rect;
    private @Nullable NativeImage light, shade;

    private Cut(int width, int height, int size, int room, float[] rect) {
        this.width = width;
        this.height = height;
        this.size = size;
        this.room = room;
        this.rect = rect;
        colors = new int[width * height];
        solid = new float[width * height];
    }

    /** @param which its number in there */
    static @Nullable Cut of(NativeImage photo, Cutouts all, int which) {
        float[] at = all.rect(which);
        if (at == null) return null;
        int wide = photo.getWidth(), high = photo.getHeight();
        float left = at[0] * wide, top = at[1] * high, across = (at[2] - at[0]) * wide, down = (at[3] - at[1]) * high, longer = Math.max(across, down), scale = Within.of(longer, SMALL, LONG) / longer;
        // As wide as the light around it, which is as wide on the glass for everybody.
        float unit = wide * scale / 80;
        int size = Math.round(longer * scale), room = Math.round(Math.max(size * 0.065F + 3, Math.min(unit * 4.5F, size * 0.75F)));
        int width = Math.round(across * scale) + 2 * room, height = Math.round(down * scale) + 2 * room;
        float fromX = left - room / scale, fromY = top - room / scale;
        Cut to = new Cut(width, height, size, room, new float[]{fromX / wide, fromY / high, (fromX + width / scale) / wide, (fromY + height / scale) / high});
        boolean[] known = new boolean[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int red = 0, green = 0, blue = 0, count = 0;
            for (int i = 0; i < FINE * FINE; i++) {
                float px = fromX + (x + (i % FINE + 0.5F) / FINE) / scale, py = fromY + (y + (i / FINE + 0.5F) / FINE) / scale;
                if (px < 0 || py < 0 || px >= wide || py >= high) continue;
                if ((all.which[(int) (py * all.height / high) * all.width + (int) (px * all.width / wide)] & 255) != which) continue;
                int color = photo.getColorArgb((int) px, (int) py);
                red += color >> 16 & 255;
                green += color >> 8 & 255;
                blue += color & 255;
                count++;
            }
            if (count == 0) continue;
            to.colors[y * width + x] = red / count << 16 | green / count << 8 | blue / count;
            to.solid[y * width + x] = (float) count / (FINE * FINE);
            known[y * width + x] = count > FINE * FINE / 2;
        }
        to.tidy();
        // The steps of large pixels are gone, and a corner is still one.
        float[] soft = Spread.soft(to.solid, width, height, Math.max(1, Math.round(scale * 0.8F)));
        for (int i = 0; i < soft.length; i++) to.solid[i] = Math.clamp((soft[i] - 0.5F) * 1.7F + 0.5F, 0, 1);
        to.bleed(known, 3 + Math.round(scale));
        to.lit(Math.max(1, unit));
        return to;
    }

    /** Fills holes that are only a few pixels, and throws away crumbs that don't touch the rest. */
    private void tidy() {
        int[] part = new int[solid.length], stack = new int[solid.length];
        int parts = 0, largest = 0;
        int[] counts = new int[64];
        boolean[] in = new boolean[64];
        for (int start = 0; start < part.length; start++) {
            if (part[start] != 0) continue;
            if (++parts == counts.length) {
                counts = Arrays.copyOf(counts, parts * 2);
                in = Arrays.copyOf(in, parts * 2);
            }
            boolean there = in[parts] = solid[start] >= 0.5F;
            int top = 0;
            stack[top++] = start;
            part[start] = parts;
            while (top > 0) {
                int at = stack[--top], x = at % width, y = at / width;
                counts[parts]++;
                for (int i = 0; i < 4; i++) {
                    int nx = x + (i == 0 ? 1 : i == 1 ? -1 : 0), ny = y + (i == 2 ? 1 : i == 3 ? -1 : 0), next = ny * width + nx;
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height || part[next] != 0 || solid[next] >= 0.5F != there) continue;
                    part[next] = parts;
                    stack[top++] = next;
                }
            }
            if (there) largest = Math.max(largest, counts[parts]);
        }
        for (int i = 0; i < part.length; i++) {
            if (in[part[i]] && counts[part[i]] < largest * 0.012F) solid[i] = 0;
            if (!in[part[i]] && counts[part[i]] < largest * 0.0009F) solid[i] = 1;
        }
    }

    /** What's next to its edge gets the edge's own colors, so nothing of what was behind it can be seen there. */
    private void bleed(boolean[] known, int far) {
        for (int i = 0; i < known.length; i++) known[i] &= solid[i] > 0.6F;
        for (int round = 0; round < far; round++) {
            boolean[] next = known.clone();
            for (int y = 1; y < height - 1; y++) for (int x = 1; x < width - 1; x++) {
                int at = y * width + x, red = 0, green = 0, blue = 0, count = 0;
                if (known[at]) continue;
                for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
                    int from = at + j * width + i;
                    if (!known[from]) continue;
                    red += colors[from] >> 16 & 255;
                    green += colors[from] >> 8 & 255;
                    blue += colors[from] & 255;
                    count++;
                }
                if (count == 0) continue;
                colors[at] = red / count << 16 | green / count << 8 | blue / count;
                next[at] = true;
            }
            known = next;
        }
    }

    /** @param unit how many of its pixels are as long as one of the phone's own */
    private void lit(float unit) {
        float[] out = Spread.away(solid, width, height), in = Spread.deep(solid, width, height), soft = Spread.soft(solid, width, height, Math.max(1, Math.round(unit * 1.2F)));
        light = new NativeImage(width, height, false);
        shade = new NativeImage(width, height, false);
        for (int i = 0; i < out.length; i++) {
            float d = (out[i] > 0 ? out[i] - 0.5F : 0.5F - in[i]) / unit, line = (float) Math.exp(-d * d * 9), glow = d > 0 ? 0.55F * (float) Math.exp(-d * 1.15F) : 0.4F * (float) Math.exp(d * 1.5F);
            int x = i % width, y = i / width;
            // It's gone before the picture ends.
            float end = Math.clamp(Math.min(Math.min(x, width - 1 - x), Math.min(y, height - 1 - y)) / (unit * 1.4F), 0, 1);
            light.setColorArgb(x, y, Math.round(255 * Math.min(1, line + glow) * end) << 24 | 0xFFFFFF);
            shade.setColorArgb(x, y, Math.round(255 * Math.clamp(soft[i], 0, 1) * end) << 24);
        }
    }

    NativeImage light() {
        return light;
    }

    NativeImage shade() {
        return shade;
    }

    /** What it looks like without anything around it. */
    NativeImage picture() {
        NativeImage to = new NativeImage(width, height, false);
        for (int i = 0; i < solid.length; i++) to.setColorArgb(i % width, i / width, Math.round(255 * solid[i]) << 24 | colors[i]);
        return to;
    }

    @Override
    public void close() {
        if (light != null) light.close();
        if (shade != null) shade.close();
        light = shade = null;
    }
}
