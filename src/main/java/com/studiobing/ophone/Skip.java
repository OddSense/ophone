package com.studiobing.ophone;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * A song from some second on: the start of the file, which says how to read it, and then everything after that place. What's in between is never
 * unpacked, so going to the end of a long song is as quick as going to its start.
 */
final class Skip extends InputStream {
    private static final int[] SUMS = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            int sum = i << 24;
            for (int j = 0; j < 8; j++) sum = sum << 1 ^ (sum < 0 ? 0x04C11DB7 : 0);
            SUMS[i] = sum;
        }
    }

    private final InputStream in;
    private final double seconds;
    private int rate = 1;
    /** How many of the three parts at the start have been passed on, and how many pages. */
    private int heads, pages;
    /** How many samples were left out, or -1 while that's going on. */
    private long gone = -1, before;
    private byte[] page = new byte[0];
    private int at;

    /** Reads up to the right place, so this can take a moment. */
    Skip(InputStream in, double seconds) throws IOException {
        this.in = in;
        this.seconds = seconds;
        next();
    }

    /** Where it really starts, which is up to a page before what was asked for. Only known once the first sound is read. */
    double start() {
        return Math.max(0, gone) / (double) rate;
    }

    private boolean next() throws IOException {
        while (true) {
            byte[] head = in.readNBytes(27);
            if (head.length < 27) return false;
            if (head[0] != 'O' || head[1] != 'g' || head[2] != 'g' || head[3] != 'S') throw new IOException("Not a page of an Ogg file");
            byte[] sizes = in.readNBytes(head[26] & 255);
            int length = 0, ends = 0;
            for (byte size : sizes) {
                length += size & 255;
                if (size != -1) ends++;
            }
            byte[] body = in.readNBytes(length);
            if (body.length < length) return false;
            ByteBuffer fields = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
            if (heads < 3) {
                if (pages == 0) rate = Math.max(1, ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).getInt(12));
                heads += ends;
                give(head, sizes, body);
                return true;
            }
            long upTo = fields.getLong(6);
            boolean last = (head[5] & 4) != 0;
            if (gone < 0) {
                if (!last && upTo < seconds * rate) {
                    if (upTo >= 0) before = upTo;
                    continue;
                }
                // It may start with the rest of something from the page before, which means nothing without its start.
                if ((head[5] & 1) != 0) {
                    int cut = 0, bytes = 0;
                    while (cut < sizes.length && sizes[cut] == -1) bytes += sizes[cut++] & 255;
                    if (cut == sizes.length) continue;
                    bytes += sizes[cut++] & 255;
                    sizes = Arrays.copyOfRange(sizes, cut, sizes.length);
                    body = Arrays.copyOfRange(body, bytes, body.length);
                    head[5] &= ~1;
                    head[26] = (byte) sizes.length;
                }
                gone = before;
            }
            if (upTo >= 0) fields.putLong(6, upTo - gone);
            give(head, sizes, body);
            return true;
        }
    }

    /** The pages count up as if nothing were missing, and each has a sum that has to be right. */
    private void give(byte[] head, byte[] sizes, byte[] body) {
        ByteBuffer all = ByteBuffer.allocate(head.length + sizes.length + body.length).order(ByteOrder.LITTLE_ENDIAN).put(head).put(sizes).put(body);
        all.putInt(18, pages++).putInt(22, 0);
        int sum = 0;
        for (byte one : all.array()) sum = sum << 8 ^ SUMS[(sum >>> 24 ^ one) & 255];
        all.putInt(22, sum);
        page = all.array();
        at = 0;
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
    }

    @Override
    public int read(byte[] to, int from, int length) throws IOException {
        if (length == 0) return 0;
        while (at == page.length) if (!next()) return -1;
        int count = Math.min(length, page.length - at);
        System.arraycopy(page, at, to, from, count);
        at += count;
        return count;
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
