package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The film that belongs to a Live Photo. It's kept the way it was filmed, next to the photos and not among them. What plays if the photo was edited, or if it
 * should go around forever, is made out of it and can always be made again. Nothing of this is for the game's own thread.
 *
 * @param times  when each picture is, in milliseconds
 * @param still  when the photo itself was
 * @param sound  both ears after one another, or null if there was nothing to hear
 */
record LiveFilm(List<byte[]> pictures, List<Integer> times, int length, int still, @Nullable Supplier<short[]> sound) {
    /** How long the end of a loop is mixed with its start, in milliseconds. */
    private static final int MIXED = 420;
    private static final int QUALITY = 80;
    /** How much something has to change while it's filmed to be soft in a long exposure, and when it's all soft. */
    private static final float STILL = 5, MOVES = 20;

    void write(Path to) throws IOException {
        try (Reel.Writer writer = new Reel.Writer(to, LiveTape.WIDTH, LiveTape.HEIGHT)) {
            for (int i = 0; i < pictures.size(); i++) writer.frame(pictures.get(i), times.get(i));
            short[] heard = sound == null ? null : sound.get();
            if (heard != null) writer.sound(heard, heard.length / 2);
            writer.finish(length);
        }
    }

    /** Whether there's nothing to make, as what was filmed plays. */
    static boolean plain(@Nullable Edit edit, Motion how) {
        return (edit == null || edit.plain()) && !how.rolls();
    }

    /** What plays: the same part of it in the same colors as the photo, and once around for what never stops. */
    static void make(Path film, Path to, @Nullable Edit edit, Motion how) throws IOException {
        try (Reel reel = Reel.open(film)) {
            List<byte[]> pictures = new ArrayList<>();
            List<Integer> times = new ArrayList<>();
            int count = reel.count(), pace = Math.max(1, Math.round((float) reel.length / count)), wide = 0, high = 0;
            for (int i = 0; i < count; i++) {
                byte[] data = reel.frame(i);
                if (edit != null && !edit.plain()) {
                    try (NativeImage before = Jpeg.read(data); NativeImage now = edit.make(before)) {
                        data = Jpeg.pack(now, QUALITY);
                        wide = now.getWidth();
                        high = now.getHeight();
                    }
                }
                pictures.add(data);
                times.add(reel.time(i));
            }
            if (wide == 0) {
                wide = reel.width;
                high = reel.height;
            }
            int length = reel.length;
            if (how == Motion.BOUNCE) {
                int last = times.getLast();
                for (int i = count - 2; i > 0; i--) {
                    pictures.add(pictures.get(i));
                    times.add(2 * last - times.get(i));
                }
                length = 2 * last;
            }
            if (how == Motion.LOOP) {
                int mixed = Math.min(count / 3, Math.round((float) MIXED / pace)), first = times.get(mixed);
                for (int i = 0; i < mixed; i++) pictures.set(count - mixed + i, mix(pictures.get(count - mixed + i), pictures.get(i), (i + 1F) / (mixed + 1)));
                pictures = pictures.subList(mixed, count);
                times = times.subList(mixed, count).stream().map(one -> one - first).toList();
                length = times.getLast() + pace;
            }
            try (Reel.Writer writer = new Reel.Writer(to, wide, high)) {
                for (int i = 0; i < pictures.size(); i++) writer.frame(pictures.get(i), times.get(i));
                if (!how.rolls() && reel.samples > 0) {
                    short[] all = new short[(int) reel.samples * 2];
                    reel.sound(0, all, (int) reel.samples);
                    writer.sound(all, (int) reel.samples);
                }
                writer.finish(length);
            }
        }
    }

    private static byte[] mix(byte[] from, byte[] into, float much) throws IOException {
        try (NativeImage a = Jpeg.read(from); NativeImage b = Jpeg.read(into)) {
            long x = a.imageId(), y = b.imageId();
            for (int i = 0, n = a.getWidth() * a.getHeight() * 4; i < n; i++) {
                int one = MemoryUtil.memGetByte(x + i) & 255, two = MemoryUtil.memGetByte(y + i) & 255;
                MemoryUtil.memPutByte(x + i, (byte) Math.round(one + (two - one) * much));
            }
            return Jpeg.pack(a, QUALITY);
        }
    }

    /** A photo as if it had been taken for all that time. What doesn't move stays as sharp as it is. */
    static NativeImage exposure(NativeImage photo, Path film) throws IOException {
        int wide, high;
        float[] all, light, squares;
        try (Reel reel = Reel.open(film)) {
            wide = reel.width;
            high = reel.height;
            int n = wide * high, count = reel.count();
            all = new float[n * 3];
            light = new float[n];
            squares = new float[n];
            for (int k = 0; k < count; k++) {
                try (NativeImage one = Jpeg.read(reel.frame(k))) {
                    long at = one.imageId();
                    for (int i = 0; i < n; i++, at += 4) {
                        int color = MemoryUtil.memGetInt(at), r = color & 255, g = color >> 8 & 255, b = color >> 16 & 255;
                        // Light adds up, and numbers of colors aren't light.
                        all[i * 3] += (float) (r * r) / count;
                        all[i * 3 + 1] += (float) (g * g) / count;
                        all[i * 3 + 2] += (float) (b * b) / count;
                        float much = (r * 2 + g * 5 + b) / 8F;
                        light[i] += much / count;
                        squares[i] += much * much / count;
                    }
                }
            }
        }
        float[] moves = new float[light.length];
        for (int i = 0; i < moves.length; i++) {
            float off = (float) Math.sqrt(Math.max(0, squares[i] - light[i] * light[i])), part = Math.clamp((off - STILL) / (MOVES - STILL), 0, 1);
            moves[i] = part * part * (3 - 2 * part);
        }
        // What's next to something that moves is soft too, or its edges would stay.
        moves = Spread.soft(moves, wide, high, 3);
        int width = photo.getWidth(), height = photo.getHeight();
        NativeImage to = new NativeImage(width, height, false);
        long from = photo.imageId(), into = to.imageId();
        for (int y = 0; y < height; y++) {
            float v = Within.of((y + 0.5F) * high / height - 0.5F, 0, high - 1.001F);
            int row = (int) v;
            float down = v - row;
            for (int x = 0; x < width; x++, from += 4, into += 4) {
                float u = Within.of((x + 0.5F) * wide / width - 0.5F, 0, wide - 1.001F);
                int left = (int) u, at = row * wide + left;
                float right = u - left, a = (1 - right) * (1 - down), b = right * (1 - down), c = (1 - right) * down, d = right * down;
                float much = Math.min(1, 1.5F * (moves[at] * a + moves[at + 1] * b + moves[at + wide] * c + moves[at + wide + 1] * d));
                int color = MemoryUtil.memGetInt(from), mixed = 0xFF000000;
                for (int i = 0; i < 3; i++) {
                    float sharp = color >> 8 * i & 255, soft = (float) Math.sqrt(all[at * 3 + i] * a + all[at * 3 + 3 + i] * b + all[(at + wide) * 3 + i] * c + all[(at + wide) * 3 + 3 + i] * d);
                    mixed |= Math.clamp(Math.round(sharp + (soft - sharp) * much), 0, 255) << 8 * i;
                }
                MemoryUtil.memPutInt(into, mixed);
            }
        }
        return to;
    }
}
