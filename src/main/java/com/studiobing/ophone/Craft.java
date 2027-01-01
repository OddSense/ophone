package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;

import java.util.Locale;

/** What a sticker can be made of. It's all in its picture, so it looks the same wherever it's stuck, also on phones that know nothing about this. */
enum Craft {
    ORIGINAL, OUTLINE, COMIC, PUFFY, SHINY;

    /** How wide the white edge is, for how large the sticker is, and how much of the gaps between its parts is filled for that. */
    private static final float EDGE = 0.034F, GAPS = 0.05F;

    String title() {
        return Canvas.say("sticker." + name().toLowerCase(Locale.ROOT));
    }

    /** Never on the game's own thread. Only as large as it has to be. */
    NativeImage make(Cut cut) {
        int n = cut.width * cut.height;
        float[][] to = {new float[n], new float[n], new float[n], cut.solid.clone()};
        for (int i = 0; i < n; i++) for (int k = 0; k < 3; k++) to[k][i] = cut.colors[i] >> 16 - 8 * k & 255;
        if (this == COMIC) ink(cut, to);
        if (this != ORIGINAL) {
            float[] edge = edge(cut.solid, cut, EDGE * cut.size * (this == COMIC ? 1.25F : 1), GAPS * cut.size);
            if (this == COMIC) {
                float[] line = edge(cut.solid, cut, 0.011F * cut.size, 0.012F * cut.size);
                under(to, line, 18);
            }
            under(to, edge, 255);
        }
        if (this == PUFFY) puff(cut, to);
        if (this == SHINY) shine(cut, to);
        return trim(cut, to);
    }

    /** All of it and a bit around that, with round corners. Where two parts are close to each other there's no gap. */
    private static float[] edge(float[] solid, Cut cut, float wide, float gaps) {
        int w = cut.width, h = cut.height;
        float[] far = Spread.away(solid, w, h), all = new float[far.length];
        gaps = Math.min(gaps, cut.room - wide - 2);
        for (int i = 0; i < far.length; i++) all[i] = far[i] <= wide + gaps ? 1 : 0;
        float[] deep = Spread.deep(all, w, h);
        for (int i = 0; i < far.length; i++) all[i] = deep[i] > Math.max(0, gaps) + 0.5F ? 1 : 0;
        all = Spread.soft(all, w, h, 1);
        for (int i = 0; i < far.length; i++) all[i] = Math.max(solid[i], Math.clamp((all[i] - 0.5F) * 1.5F + 0.5F, 0, 1));
        return all;
    }

    /** Puts a gray shape below everything. */
    private static void under(float[][] to, float[] shape, float gray) {
        for (int i = 0; i < shape.length; i++) {
            float there = to[3][i], all = there + shape[i] * (1 - there);
            if (all <= 0) continue;
            for (int k = 0; k < 3; k++) to[k][i] = (to[k][i] * there + gray * shape[i] * (1 - there)) / all;
            to[3][i] = all;
        }
    }

    /** Few strong colors, dots in the shadows, and black lines where something ends. */
    private static void ink(Cut cut, float[][] to) {
        int w = cut.width, h = cut.height;
        float[] light = new float[w * h];
        for (int i = 0; i < light.length; i++) light[i] = to[0][i] * 0.3F + to[1][i] * 0.59F + to[2][i] * 0.11F;
        float[] soft = Spread.soft(light, w, h, Math.max(1, cut.size / 160)), around = Spread.soft(light, w, h, Math.max(2, cut.size / 26));
        float step = cut.size / 52F;
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
            int i = y * w + x;
            if (cut.solid[i] <= 0) continue;
            float much = Math.clamp(soft[i] * 1.12F + 10, 1, 255), level = (float) Math.floor(much / 255 * 5) / 5 + 0.14F, more = Math.min(1, level) * 255 / Math.max(24, light[i]);
            float gx = soft[i + 1] - soft[i - 1], gy = soft[i + w] - soft[i - w], line = Math.clamp(((float) Math.hypot(gx, gy) - 13) / 16, 0, 1);
            // Rows of dots that lean, larger where it's darker.
            float a = (x + y) / 1.4142F / step, b = (x - y) / 1.4142F / step, dx = a - Math.round(a), dy = b - Math.round(b), dark = Math.clamp(1.1F - around[i] / 150, 0, 1);
            float dot = Math.clamp((0.52F * (float) Math.sqrt(dark) - (float) Math.hypot(dx, dy)) * step + 0.5F, 0, 1) * 0.42F;
            for (int k = 0; k < 3; k++) {
                float color = Math.clamp(to[k][i] * more, 0, 255), gray = level * 255;
                color = Math.clamp(gray + (color - gray) * 1.5F, 0, 255);
                to[k][i] = (color * (1 - dot) + 14 * dot) * (1 - line) + 14 * line;
            }
        }
    }

    /** Like something that's filled with air: light from the upper left, and a soft shadow on the other side. */
    private static void puff(Cut cut, float[][] to) {
        int w = cut.width, h = cut.height;
        float round = cut.size * 0.075F;
        float[] high = height(to[3], w, h, round), body = height(cut.solid, w, h, round * 1.5F);
        for (int i = 0; i < high.length; i++) high[i] = high[i] * 0.9F + body[i] * 0.7F;
        high = Spread.soft(high, w, h, Math.max(1, Math.round(round / 7)));
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
            int i = y * w + x;
            if (to[3][i] <= 0) continue;
            float nx = (high[i - 1] - high[i + 1]) / 2, ny = (high[i - w] - high[i + w]) / 2, long_ = (float) Math.sqrt(nx * nx + ny * ny + 1);
            nx /= long_;
            ny /= long_;
            float nz = 1 / long_, lit = nx * -0.45F + ny * -0.62F + nz * 0.643F, gloss = nx * -0.25F + ny * -0.345F + nz * 0.905F;
            float much = Math.clamp(0.5F + 0.78F * lit, 0.42F, 1.16F), white = (float) Math.pow(Math.max(0, gloss), 60) * (1 - nz * nz * nz) * 2.1F;
            for (int k = 0; k < 3; k++) {
                float color = to[k][i] * much;
                to[k][i] = Math.clamp(color + (255 - color) * Math.clamp(white, 0, 0.85F), 0, 255);
            }
        }
    }

    private static float[] height(float[] in, int w, int h, float round) {
        float[] deep = Spread.deep(in, w, h);
        for (int i = 0; i < deep.length; i++) {
            float part = Math.min(1, deep[i] / round);
            deep[i] = (float) Math.sqrt(1 - (1 - part) * (1 - part)) * round;
        }
        return deep;
    }

    /** Foil that has every color, depending on how the light falls on it. */
    private static void shine(Cut cut, float[][] to) {
        int w = cut.width, h = cut.height;
        float long_ = cut.size;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            if (to[3][i] <= 0) continue;
            float u = (x - cut.room) / long_, v = (y - cut.room) / long_, along = u * 0.75F + v, wave = along * 1.55F + 0.07F * (float) Math.sin(u * 9 - v * 5);
            float light = (to[0][i] * 0.3F + to[1][i] * 0.59F + to[2][i] * 0.11F) / 255, band = bell(along - 0.34F, 0.05F) * 0.62F + bell(along - 0.47F, 0.016F) * 0.45F + bell(along - 1.12F, 0.065F) * 0.5F;
            for (int k = 0; k < 3; k++) {
                float foil = 0.5F + 0.5F * (float) Math.cos(2 * Math.PI * (wave - k / 3F)), color = to[k][i] / 255;
                // On white it takes some color away, and on dark it adds some.
                float bright = 1 - (1 - color) * (1 - foil * 0.42F), dim = color * (0.66F + 0.34F * foil);
                color = bright + (dim - bright) * light;
                to[k][i] = 255 * Math.clamp(color + (1 - color) * band, 0, 1);
            }
        }
    }

    private static float bell(float x, float wide) {
        return (float) Math.exp(-x * x / (2 * wide * wide));
    }

    /** Without the rows and columns at the sides where nothing is. */
    private static NativeImage trim(Cut cut, float[][] from) {
        int w = cut.width, h = cut.height, left = w, top = h, right = -1, bottom = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (from[3][y * w + x] < 0.01F) continue;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = y;
        }
        if (right < 0) return new NativeImage(1, 1, true);
        left = Math.max(0, left - 1);
        top = Math.max(0, top - 1);
        right = Math.min(w - 1, right + 1);
        bottom = Math.min(h - 1, bottom + 1);
        NativeImage to = new NativeImage(right - left + 1, bottom - top + 1, false);
        for (int y = top; y <= bottom; y++) for (int x = left; x <= right; x++) {
            int i = y * w + x, color = Math.round(255 * Math.clamp(from[3][i], 0, 1)) << 24;
            for (int k = 0; k < 3; k++) color |= Math.clamp(Math.round(from[k][i]), 0, 255) << 16 - 8 * k;
            to.setColorArgb(x - left, y - top, color);
        }
        return to;
    }
}
