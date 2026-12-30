package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The pictures of the emoji. A Mac has Apple's own, which only it may use, so they're read from there and never part of the mod. Every other computer gets
 * Google's. There are thousands of them, so only the ones that were seen last are kept.
 */
final class EmojiArt {
    private static final Path APPLE = Path.of("/System/Library/Fonts/Apple Color Emoji.ttc");
    /** Whether to look for Apple's at all. Without them it's like on every other computer. */
    static boolean apple = true;
    /** From how many pixels of the window on one needs its large picture. */
    private static final float SHARP = 124;
    private static final EmojiArt SMALL = new EmojiArt(96, 10, 8), LARGE = new EmojiArt(160, 6, 2);
    /** Room around each one, so none shows the edge of the one next to it, and how many sizes there are of them. */
    private static final int GAP = 4, LEVELS = 3;
    /** How many can go to the graphics card in one picture of the game. */
    private static final int ONCE = 24;

    private final int size, across, cell, pages;
    private final GpuTexture[] textures;
    private final GpuTextureView[] views;
    private final Map<Character, Place> places = new HashMap<>();
    private final Queue<Made> made = new ConcurrentLinkedQueue<>();
    private int sent;
    private long frame;

    /** Where one is. Another one can have its place later. */
    private static final class Place {
        final int at;
        boolean there;
        long used;

        Place(int at) {
            this.at = at;
        }
    }

    private record Made(char letter, Place place, @Nullable List<NativeImage> sizes) {
    }

    /** Part of a picture. */
    record Part(GpuTextureView view, float u1, float v1, float u2, float v2) {
    }

    private EmojiArt(int size, int across, int pages) {
        this.size = size;
        this.across = across;
        this.pages = pages;
        cell = size + 2 * GAP;
        textures = new GpuTexture[pages];
        views = new GpuTextureView[pages];
    }

    /** @param pixels how many of the window's it's wide
     *  @return nothing until it has been read, which takes a moment */
    static @Nullable Part of(char letter, float pixels) {
        Part small = pixels > SHARP ? LARGE.get(letter) : null;
        return small != null ? small : SMALL.get(letter);
    }

    private @Nullable Part get(char letter) {
        long now = Util.getMeasuringTimeMs();
        if (now != frame) {
            frame = now;
            sent = 0;
        }
        while (sent < ONCE && !made.isEmpty()) put(made.poll());
        Place place = places.get(letter);
        if (place == null) {
            place = room(now);
            if (place == null) return null;
            places.put(letter, place);
            Place there = place;
            Util.getMainWorkerExecutor().execute(() -> made.add(new Made(letter, there, make(letter))));
        }
        place.used = now;
        if (!place.there) return null;
        float whole = across * cell, u = (place.at % across * cell + GAP) / whole, v = (place.at / across % across * cell + GAP) / whole;
        return new Part(views[place.at / (across * across)], u, v, u + size / whole, v + size / whole);
    }

    /** One that's free, or the one that nobody has seen for the longest time. */
    private @Nullable Place room(long now) {
        if (places.size() < across * across * pages) return new Place(places.size());
        Map.Entry<Character, Place> oldest = null;
        for (Map.Entry<Character, Place> one : places.entrySet()) if (one.getValue().there && (oldest == null || one.getValue().used < oldest.getValue().used)) oldest = one;
        if (oldest == null || now - oldest.getValue().used < 500) return null;
        places.remove(oldest.getKey());
        return new Place(oldest.getValue().at);
    }

    private void put(Made one) {
        if (one.sizes == null) return;
        sent++;
        int page = one.place.at / (across * across), whole = across * cell, x = one.place.at % across * cell, y = one.place.at / across % across * cell;
        var device = RenderSystem.getDevice();
        if (textures[page] == null) {
            textures[page] = device.createTexture("oPhone emoji", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, whole, whole, 1, LEVELS);
            views[page] = device.createTextureView(textures[page]);
        }
        for (int i = 0; i < one.sizes.size(); i++) {
            NativeImage image = one.sizes.get(i);
            device.createCommandEncoder().writeToTexture(textures[page], image, i, 0, x >> i, y >> i, image.getWidth(), image.getHeight(), 0, 0);
            image.close();
        }
        one.place.there = true;
    }

    // ---------------------------------------------------------------- reading them

    private @Nullable List<NativeImage> make(char letter) {
        try {
            Emoji.One one = Emoji.of(letter);
            Apple font = apple ? Apple.FONT : null;
            boolean[] turned = {false};
            byte[] bytes = font == null ? null : font.picture(one.glyph(), size, turned);
            if (bytes == null) bytes = Google.picture(letter - Emoji.FIRST);
            List<NativeImage> sizes = new ArrayList<>();
            try (NativeImage read = NativeImage.read(bytes)) {
                NativeImage first = new NativeImage(cell, cell, true);
                if (read.getWidth() == size && read.getHeight() == size) lay(read, first, turned[0]);
                else {
                    try (NativeImage fit = new NativeImage(size, size, false)) {
                        spill(read);
                        read.resizeSubRectTo(0, 0, read.getWidth(), read.getHeight(), fit);
                        lay(fit, first, turned[0]);
                    }
                }
                sizes.add(first);
            }
            while (sizes.size() < LEVELS) sizes.add(Art.half(sizes.getLast()));
            sizes.forEach(EmojiArt::spill);
            return sizes;
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't read the picture of an emoji", e);
            return null;
        }
    }

    private static void lay(NativeImage from, NativeImage to, boolean turned) {
        int size = from.getWidth();
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) to.setColorArgb(x + GAP, y + GAP, from.getColorArgb(turned ? size - 1 - x : x, y));
    }

    /** What can't be seen gets the color of what's next to it. Otherwise it'd shine through at the edges as black once it's drawn smaller. */
    private static void spill(NativeImage image) {
        int wide = image.getWidth(), high = image.getHeight();
        int[] was = image.copyPixelsArgb();
        for (int y = 0; y < high; y++) {
            for (int x = 0; x < wide; x++) {
                if (was[y * wide + x] >>> 24 != 0) continue;
                int red = 0, green = 0, blue = 0, all = 0;
                for (int i = Math.max(0, y - 1); i <= Math.min(high - 1, y + 1); i++) {
                    for (int j = Math.max(0, x - 1); j <= Math.min(wide - 1, x + 1); j++) {
                        int color = was[i * wide + j], alpha = color >>> 24;
                        red += (color >> 16 & 255) * alpha;
                        green += (color >> 8 & 255) * alpha;
                        blue += (color & 255) * alpha;
                        all += alpha;
                    }
                }
                if (all > 0) image.setColorArgb(x, y, red / all << 16 | green / all << 8 | blue / all);
            }
        }
    }

    /** The ones in the mod, one after the other, after a list of where each of them starts. */
    private static final class Google {
        private static final ByteBuffer ALL = read();

        private static ByteBuffer read() {
            try (var in = EmojiArt.class.getResourceAsStream("/assets/ophone/emoji/pictures.bin")) {
                if (in == null) throw new IOException("They aren't there");
                return ByteBuffer.wrap(in.readAllBytes());
            } catch (IOException e) {
                throw new IllegalStateException("oPhone's pictures of emoji are missing", e);
            }
        }

        static byte[] picture(int number) {
            int from = ALL.getInt(4 + 4 * number), to = ALL.getInt(8 + 4 * number);
            return Arrays.copyOfRange(ALL.array(), from, to);
        }
    }

    /** The font of a Mac, which has a picture of each one in a few sizes. */
    private static final class Apple {
        static final @Nullable Apple FONT = open();
        private final MappedByteBuffer font;
        private final Map<String, Integer> names = new HashMap<>();
        /** How large the pictures of each size are, and where they are. */
        private final Map<Integer, Integer> sizes = new HashMap<>();

        private static @Nullable Apple open() {
            if (!Files.isRegularFile(APPLE)) return null;
            try (FileChannel file = FileChannel.open(APPLE)) {
                return new Apple(file.map(FileChannel.MapMode.READ_ONLY, 0, file.size()));
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't read the emoji of this Mac, so it uses its own", e);
                return null;
            }
        }

        private Apple(MappedByteBuffer font) throws IOException {
            this.font = font;
            int start = font.getInt(0) == 0x74746366 ? font.getInt(12) : 0, post = 0, pictures = 0;
            for (int i = 0; i < font.getShort(start + 4); i++) {
                int at = start + 12 + 16 * i;
                if (font.getInt(at) == 0x706F7374) post = font.getInt(at + 8);
                if (font.getInt(at) == 0x73626978) pictures = font.getInt(at + 8);
            }
            if (post == 0 || pictures == 0 || font.getInt(post) != 0x00020000) throw new IOException("It's another kind of font");
            int count = font.getShort(post + 32) & 0xFFFF, at = post + 34 + 2 * count;
            // The first 258 names are the same in every font, so they aren't in there.
            Map<Integer, List<Integer>> wanted = new HashMap<>();
            int last = 0;
            for (int i = 0; i < count; i++) {
                int name = (font.getShort(post + 34 + 2 * i) & 0xFFFF) - 258;
                if (name < 0) continue;
                wanted.computeIfAbsent(name, one -> new ArrayList<>()).add(i);
                last = Math.max(last, name);
            }
            for (int i = 0; i <= last; i++) {
                byte[] name = new byte[font.get(at) & 0xFF];
                font.get(at + 1, name);
                at += 1 + name.length;
                for (int glyph : wanted.getOrDefault(i, List.of())) names.put(new String(name, StandardCharsets.ISO_8859_1), glyph);
            }
            for (int i = 0; i < font.getInt(pictures + 4); i++) {
                int from = pictures + font.getInt(pictures + 8 + 4 * i);
                sizes.put(font.getShort(from) & 0xFFFF, from);
            }
        }

        /** The smallest picture that's large enough, or the largest one there is. */
        byte @Nullable [] picture(String name, int size, boolean[] turned) {
            Integer glyph = names.get(name);
            if (glyph == null) return null;
            List<Integer> order = new ArrayList<>(sizes.keySet());
            order.sort((a, b) -> a >= size && b >= size ? a - b : b - a);
            for (int one : order) {
                byte[] bytes = picture(sizes.get(one), glyph, turned);
                if (bytes != null) return bytes;
            }
            return null;
        }

        private byte @Nullable [] picture(int from, int glyph, boolean[] turned) {
            int at = from + font.getInt(from + 4 + 4 * glyph), end = from + font.getInt(from + 8 + 4 * glyph);
            if (end - at <= 8) return null;
            int kind = font.getInt(at + 4);
            // The same as another one, looking the other way.
            if (kind == 0x666C6970 && !turned[0]) {
                turned[0] = true;
                byte[] bytes = picture(from, font.getShort(at + 8) & 0xFFFF, turned);
                turned[0] = bytes != null;
                return bytes;
            }
            if (kind != 0x706E6720) return null;
            byte[] bytes = new byte[end - at - 8];
            font.get(at + 8, bytes);
            return bytes;
        }
    }
}
