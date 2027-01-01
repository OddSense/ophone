package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Photos as they're sent: small JPEGs. The ones that come in are from somebody else and could be anything, so they're read by Java's own reader, which
 * nothing can break out of as easily, and only after a look at how large they'd be. All of it is slow, so it never happens on the game's own thread.
 */
final class Prints {
    /** The longest side of what's sent, and how large the file may get. */
    static final int LONGEST = 1280, LARGEST = 250_000;
    private static final long PIXELS = 40_000_000;

    private Prints() {
    }

    /** @param longest its longest side is never longer than this */
    static BufferedImage read(byte[] file, int longest) throws IOException {
        return read(file, longest, PIXELS);
    }

    /** @param most how many pixels it may have before that */
    static BufferedImage read(byte[] file, int longest, long most) throws IOException {
        try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("Not a picture");
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                String kind = reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
                if (!kind.equals("jpeg") && !kind.equals("png")) throw new IOException("Not a photo");
                int wide = reader.getWidth(0), high = reader.getHeight(0);
                if (wide < 1 || high < 1 || (long) wide * high > most) throw new IOException("Too large");
                return shrink(reader.read(0), longest);
            } finally {
                reader.dispose();
            }
        } catch (IllegalArgumentException | IllegalStateException | IndexOutOfBoundsException e) {
            throw new IOException("Not a picture", e);
        }
    }

    /** Every new pixel is the average of the old ones it stands for. */
    static BufferedImage shrink(BufferedImage from, int longest) {
        int wide = from.getWidth(), high = from.getHeight();
        float by = Math.min(1, (float) longest / Math.max(wide, high));
        int width = Math.max(1, Math.round(wide * by)), height = Math.max(1, Math.round(high * by));
        BufferedImage to = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        int[] line = new int[width];
        int[] rows = null;
        for (int y = 0; y < height; y++) {
            int y1 = (int) ((long) y * high / height), y2 = Math.max(y1 + 1, (int) ((long) (y + 1) * high / height));
            rows = from.getRGB(0, y1, wide, y2 - y1, rows != null && rows.length >= wide * (y2 - y1) ? rows : null, 0, wide);
            for (int x = 0; x < width; x++) {
                int x1 = (int) ((long) x * wide / width), x2 = Math.max(x1 + 1, (int) ((long) (x + 1) * wide / width)), red = 0, green = 0, blue = 0, count = 0;
                for (int j = 0; j < y2 - y1; j++) {
                    for (int i = x1; i < x2; i++) {
                        int color = rows[j * wide + i];
                        red += color >> 16 & 255;
                        green += color >> 8 & 255;
                        blue += color & 255;
                        count++;
                    }
                }
                line[x] = red / count << 16 | green / count << 8 | blue / count;
            }
            to.setRGB(0, y, width, 1, line, 0, width);
        }
        return to;
    }

    static byte[] jpeg(BufferedImage image, float quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(all)) {
            ImageWriteParam how = writer.getDefaultWriteParam();
            how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            how.setCompressionQuality(quality);
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), how);
        } finally {
            writer.dispose();
        }
        return all.toByteArray();
    }

    /** As good as it gets without being larger than that. */
    static byte[] jpeg(BufferedImage image, int most) throws IOException {
        byte[] last = {};
        for (float quality : new float[]{0.86F, 0.76F, 0.64F, 0.5F, 0.35F}) {
            last = jpeg(image, quality);
            if (last.length <= most) return last;
        }
        return image.getWidth() < 64 ? last : jpeg(shrink(image, Math.max(image.getWidth(), image.getHeight()) * 3 / 4), most);
    }

    /** From the game's kind of picture, which stays open. */
    static BufferedImage picture(NativeImage from) {
        int wide = from.getWidth(), high = from.getHeight();
        BufferedImage to = new BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) to.setRGB(x, y, from.getColorArgb(x, y));
        return to;
    }

    /** For the graphics chip. */
    static NativeImage image(BufferedImage from) {
        int wide = from.getWidth(), high = from.getHeight();
        NativeImage to = new NativeImage(wide, high, false);
        int[] line = new int[wide];
        for (int y = 0; y < high; y++) {
            from.getRGB(0, y, wide, 1, line, 0, wide);
            for (int x = 0; x < wide; x++) to.setColorArgb(x, y, line[x] | 0xFF000000);
        }
        return to;
    }
}
