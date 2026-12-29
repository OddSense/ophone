package com.studiobing.ophone;

import net.minecraft.client.sound.AudioStream;
import org.jspecify.annotations.Nullable;

import javax.sound.sampled.AudioFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;

/**
 * A recording from some place on for the game's sound engine, slower or faster without changing how high the voice is. It's put together from short pieces of
 * the recording that are closer together or further apart than they were, each of them moved a little to where its waves go on like the ones before.
 */
final class TapeStream implements AudioStream {
    /** How long a piece is, how much of it blends into the next one, and how far it may be moved, as parts of a second. */
    private static final int PIECE = 24, BLEND = 85, NEAR = 70;
    /** Comparing every few samples is good enough to find the best place. */
    private static final int SKIP = 4;
    private final Tape tape;
    private final FileChannel in;
    private final float speed;
    private final int piece, blend, near;
    private double at;
    /** The end of the last piece, which blends into the next one. */
    private short @Nullable [] tail;
    /** Around the place that's needed, so the disk is only asked for more once in a while. */
    private final short[] around;
    private long first;
    private int has;
    /** What's finished and still waits to be fetched. */
    private final short[] made;
    private int ready, taken;

    TapeStream(Tape tape, double from, float speed) throws IOException {
        this.tape = tape;
        this.speed = speed;
        int rate = tape.head.rate();
        piece = rate / PIECE;
        blend = rate / BLEND;
        near = rate / NEAR;
        at = Math.max(0, from * rate);
        around = new short[rate];
        made = new short[piece];
        in = FileChannel.open(tape.file, StandardOpenOption.READ);
    }

    @Override
    public AudioFormat getFormat() {
        return new AudioFormat(tape.head.rate(), 16, 1, true, false);
    }

    @Override
    public @Nullable ByteBuffer read(int size) throws IOException {
        ByteBuffer out = ByteBuffer.allocateDirect(size / 2 * 2).order(ByteOrder.nativeOrder());
        while (out.remaining() >= 2) {
            if (taken == ready && !next()) break;
            while (taken < ready && out.remaining() >= 2) out.putShort(made[taken++]);
        }
        out.flip();
        return out.hasRemaining() ? out : null;
    }

    /** One more piece. */
    private boolean next() throws IOException {
        taken = ready = 0;
        if (at >= tape.length()) return false;
        int step = piece - blend;
        if (speed == 1) {
            for (int i = 0; i < step; i++) made[i] = sample((long) at + i);
            at += step;
            ready = step;
            return true;
        }
        long from = (long) at;
        if (tail != null) from += best(from);
        for (int i = 0; i < step; i++) {
            float sound = sample(from + i);
            if (tail != null && i < blend) {
                float part = (float) i / blend;
                sound = tail[i] * (1 - part) + sound * part;
            }
            made[i] = (short) sound;
        }
        if (tail == null) tail = new short[blend];
        for (int i = 0; i < blend; i++) tail[i] = sample(from + step + i);
        at += step * speed;
        ready = step;
        return true;
    }

    /** How far the piece has to be moved, so it fits best to the end of the last one. */
    private int best(long from) throws IOException {
        int best = 0;
        double most = Double.NEGATIVE_INFINITY;
        for (int by = -near; by <= near; by += SKIP) {
            double same = 0, strong = 1;
            for (int i = 0; i < blend; i += SKIP) {
                double one = sample(from + by + i);
                same += one * tail[i];
                strong += one * one;
            }
            double fits = same / Math.sqrt(strong);
            if (fits <= most) continue;
            most = fits;
            best = by;
        }
        return best;
    }

    private short sample(long at) throws IOException {
        if (at < 0 || at >= tape.length()) return 0;
        if (at < first || at >= first + has) {
            first = Math.max(0, at - around.length / 4);
            has = 0;
            while (has < around.length) {
                int read = tape.read(in, first + has, piece(around.length - has), around.length - has);
                if (read <= 0) break;
                System.arraycopy(some, 0, around, has, read);
                has += read;
            }
            if (at >= first + has) return 0;
        }
        return around[(int) (at - first)];
    }

    private short[] some = new short[0];

    private short[] piece(int size) {
        if (some.length < size) some = new short[size];
        return some;
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
