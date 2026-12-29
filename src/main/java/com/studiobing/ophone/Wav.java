package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Writes an ordinary .wav file while the sound is still coming in. Its start always says how much there is, so it can be played even if the game crashes. */
final class Wav implements AutoCloseable {
    private static final int HEAD = 44, BYTES = 2;

    /**
     * What the start of a file says.
     *
     * @param start where the sound begins in it
     * @param count how many samples there are of each channel
     */
    record Head(int rate, int channels, long start, long count) {
    }

    /** Null if it's something else than plain sound with 16 bits. */
    static @Nullable Head read(FileChannel in) throws IOException {
        ByteBuffer some = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
        if (!fill(in, some, 0) || !name(some, 0).equals("RIFF") || !name(some, 8).equals("WAVE")) return null;
        int rate = 0, channels = 0;
        // It's made of pieces with a name and a length, and there can be others between the two that matter.
        for (long at = 12; at + 8 <= in.size(); ) {
            ByteBuffer piece = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
            if (!fill(in, piece, at)) return null;
            long length = piece.getInt(4) & 0xFFFFFFFFL;
            at += 8;
            if (name(piece, 0).equals("fmt ")) {
                ByteBuffer format = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
                if (!fill(in, format, at)) return null;
                int kind = format.getShort(0) & 0xFFFF;
                channels = format.getShort(2);
                rate = format.getInt(4);
                if (kind != 1 && kind != 0xFFFE || format.getShort(14) != 8 * BYTES || channels < 1 || channels > 8 || rate < 4000 || rate > 400_000) return null;
            } else if (name(piece, 0).equals("data")) {
                return rate == 0 ? null : new Head(rate, channels, at, Math.min(length, in.size() - at) / (BYTES * channels));
            }
            at += length + length % 2;
        }
        return null;
    }

    static boolean fill(FileChannel in, ByteBuffer to, long at) throws IOException {
        while (to.hasRemaining()) {
            int read = in.read(to, at + to.position());
            if (read < 0) return false;
        }
        to.flip();
        return true;
    }

    private static String name(ByteBuffer from, int at) {
        return new String(from.array(), at, 4, StandardCharsets.US_ASCII);
    }

    private final FileChannel out;
    private final int rate;
    private ByteBuffer room = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
    private long count, told;

    Wav(Path file, int rate) throws IOException {
        this.rate = rate;
        out = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        head();
    }

    void write(short[] sound, int length) throws IOException {
        if (room.capacity() < length * BYTES) room = ByteBuffer.allocate(length * BYTES).order(ByteOrder.LITTLE_ENDIAN);
        room.clear();
        for (int i = 0; i < length; i++) room.putShort(sound[i]);
        room.flip();
        put(room, HEAD + count * BYTES);
        count += length;
        if (count - told > rate) head();
    }

    private void head() throws IOException {
        int bytes = (int) Math.min(count * BYTES, 0xFFFFFFFFL - HEAD);
        ByteBuffer head = ByteBuffer.allocate(HEAD).order(ByteOrder.LITTLE_ENDIAN);
        head.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(HEAD - 8 + bytes).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
        head.putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * BYTES).putShort((short) BYTES).putShort((short) (8 * BYTES));
        head.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(bytes).flip();
        put(head, 0);
        told = count;
    }

    private void put(ByteBuffer what, long at) throws IOException {
        while (what.hasRemaining()) at += out.write(what, at);
    }

    @Override
    public void close() throws IOException {
        try (out) {
            head();
        }
    }
}
