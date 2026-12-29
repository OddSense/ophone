package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;
import org.lwjgl.stb.STBIWriteCallback;
import org.lwjgl.stb.STBImage;
import org.lwjgl.stb.STBImageWrite;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;

/** Packs and unpacks pictures with what the game brings along. Slow enough that it never belongs on the game's own thread. */
final class Jpeg {
    private Jpeg() {
    }

    /** Collects what comes out, and keeps its memory for the next one. Each thread needs its own. */
    static final class Press implements AutoCloseable {
        private byte[] out = new byte[1 << 17];
        private int length;
        private final STBIWriteCallback write = STBIWriteCallback.create((context, from, size) -> {
            if (length + size > out.length) out = Arrays.copyOf(out, Math.max(out.length * 2, length + size));
            MemoryUtil.memByteBuffer(from, size).get(out, length, size);
            length += size;
        });

        /** @param pixels four bytes for each, from the top down */
        byte[] pack(ByteBuffer pixels, int width, int height, int quality) {
            length = 0;
            STBImageWrite.stbi_write_jpg_to_func(write, 0, width, height, 4, pixels, quality);
            return Arrays.copyOf(out, length);
        }

        @Override
        public void close() {
            write.free();
        }
    }

    static byte[] pack(NativeImage image, int quality) {
        try (Press press = new Press()) {
            return press.pack(pixels(image), image.getWidth(), image.getHeight(), quality);
        }
    }

    /** What's in a picture, without copying it. It's gone when the picture is. */
    static ByteBuffer pixels(NativeImage image) {
        return MemoryUtil.memByteBuffer(image.imageId(), image.getWidth() * image.getHeight() * 4);
    }

    /** Every kind of picture that can be read, which are JPEG, PNG, GIF, BMP and a few that nobody uses anymore. */
    static NativeImage read(byte[] file) throws IOException {
        ByteBuffer data = MemoryUtil.memAlloc(file.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            data.put(file).flip();
            IntBuffer width = stack.mallocInt(1), height = stack.mallocInt(1), kind = stack.mallocInt(1);
            ByteBuffer pixels = STBImage.stbi_load_from_memory(data, width, height, kind, 4);
            if (pixels == null) throw new IOException("Not a picture: " + STBImage.stbi_failure_reason());
            try {
                NativeImage image = new NativeImage(width.get(0), height.get(0), false);
                MemoryUtil.memCopy(MemoryUtil.memAddress(pixels), image.imageId(), pixels.remaining());
                return image;
            } finally {
                STBImage.stbi_image_free(pixels);
            }
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    /** Which way a photo from a camera has to be turned, from 1 to 8 as cameras count them, or 1 if it doesn't say so. */
    static int turned(byte[] file) {
        if (file.length < 12 || (file[0] & 255) != 0xFF || (file[1] & 255) != 0xD8) return 1;
        int at = 2;
        while (at + 4 < file.length && (file[at] & 255) == 0xFF) {
            int kind = file[at + 1] & 255, length = (file[at + 2] & 255) << 8 | file[at + 3] & 255;
            if (kind == 0xDA) return 1;
            if (kind == 0xE1 && at + 4 + length <= file.length && length > 16 && file[at + 4] == 'E' && file[at + 5] == 'x' && file[at + 6] == 'i' && file[at + 7] == 'f') return exif(file, at + 10, at + 2 + length);
            at += 2 + length;
        }
        return 1;
    }

    private static int exif(byte[] file, int from, int to) {
        ByteBuffer data = ByteBuffer.wrap(file, from, to - from).slice().order(file[from] == 'I' ? java.nio.ByteOrder.LITTLE_ENDIAN : java.nio.ByteOrder.BIG_ENDIAN);
        try {
            int list = data.getInt(4), count = data.getShort(list) & 0xFFFF;
            for (int i = 0; i < count; i++) {
                int entry = list + 2 + i * 12;
                if ((data.getShort(entry) & 0xFFFF) == 0x0112) return Math.clamp(data.getShort(entry + 8) & 0xFFFF, 1, 8);
            }
        } catch (IndexOutOfBoundsException e) {
            // Whatever wrote that wasn't a camera.
        }
        return 1;
    }

    /** The picture as it should be seen. The one that was given is closed if it's another one. */
    static NativeImage upright(NativeImage from, int turned) {
        if (turned <= 1) return from;
        int wide = from.getWidth(), high = from.getHeight();
        boolean aside = turned >= 5;
        NativeImage to = new NativeImage(aside ? high : wide, aside ? wide : high, false);
        for (int y = 0; y < high; y++) {
            for (int x = 0; x < wide; x++) {
                int color = from.getColorArgb(x, y);
                switch (turned) {
                    case 2 -> to.setColorArgb(wide - 1 - x, y, color);
                    case 3 -> to.setColorArgb(wide - 1 - x, high - 1 - y, color);
                    case 4 -> to.setColorArgb(x, high - 1 - y, color);
                    case 5 -> to.setColorArgb(y, x, color);
                    case 6 -> to.setColorArgb(high - 1 - y, x, color);
                    case 7 -> to.setColorArgb(high - 1 - y, wide - 1 - x, color);
                    default -> to.setColorArgb(y, wide - 1 - x, color);
                }
            }
        }
        from.close();
        return to;
    }

    /** Null instead of an error, for one of many. */
    static @Nullable NativeImage tried(byte[] file) {
        try {
            return read(file);
        } catch (IOException e) {
            return null;
        }
    }
}
