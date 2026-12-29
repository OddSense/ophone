package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * What the player says while something's filmed. The microphone writes it into a file that nobody else can see, each word where it belongs in the video,
 * and at the end {@link Hearing} puts it on top of what the world sounded like. While nothing on the phone shows that somebody's listening, it's silent.
 */
final class Speech implements Microphone.Ear, AutoCloseable {
    private static final int RATE = Reel.RATE, PIECE = RATE / 50, LATE = RATE / 5, WAKES = RATE * 3;
    private static final long UNSEEN = 1_000_000_000L;
    /** As loud as somebody should be on average while they talk, and how much louder a quiet microphone may get for that. */
    private static final float WANTED = 0.13F, MOST = 8, LEAST = 0.5F;
    /** Whatever's below that is never a word, and how much is left of the room between words. */
    private static final float NOTHING = 0.004F, ROOM = 0.08F;
    /** How long it stays open after a word, and how early it opens before one, in pieces. */
    private static final int AFTER = 15, BEFORE = 3;
    /** Rumbling from a desk or the wind isn't part of a voice. */
    private static final float DEEP = 1 / (1 + 2 * (float) Math.PI * 80 / RATE);

    private final LongSupplier clock;
    private final long since;
    private final FileChannel file;
    private final Microphone.Open open;
    private ByteBuffer room = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
    private long count;
    /** How loud each piece is. */
    private float[] loud = new float[3000];
    private double sum;
    private float last, passed;
    private boolean over;
    private volatile boolean lost, heard;
    private volatile long seen = System.nanoTime();
    /** How much of each piece is in the video, once it's over. */
    private float @Nullable [] parts;

    /**
     * @param clock in milliseconds
     * @param since when the video began, on that clock
     */
    Speech(Microphone microphone, LongSupplier clock, long since) throws IOException {
        this.clock = clock;
        this.since = since;
        Path path = Files.createTempFile("ophone", ".voice");
        // It's gone with the last one who has it open, also when the game crashes.
        file = FileChannel.open(path, StandardOpenOption.READ, StandardOpenOption.WRITE, StandardOpenOption.DELETE_ON_CLOSE);
        open = microphone.listen(RATE, this);
    }

    /** Something on the phone that says so has just been drawn. */
    void seen() {
        seen = System.nanoTime();
    }

    /** Whether there's no microphone, or the computer doesn't let anybody hear it. */
    boolean silent() {
        return lost || !heard && (clock.getAsLong() - since) * RATE / 1000 > WAKES;
    }

    @Override
    public synchronized void heard(short[] sound, int length) {
        if (over) return;
        boolean kept = System.nanoTime() - seen <= UNSEEN;
        long behind = (clock.getAsLong() - since) * RATE / 1000 - length - count;
        try {
            // It wakes up late, can leave something out, and never counts exactly as fast as the computer.
            if (count == 0 || behind > LATE) skip(behind);
            else if (behind < -LATE) return;
            if (room.capacity() < length * 2) room = ByteBuffer.allocate(length * 2).order(ByteOrder.LITTLE_ENDIAN);
            room.clear();
            for (int i = 0; i < length; i++) {
                if (sound[i] != 0) heard = true;
                float now = sound[i] / 32768F;
                passed = DEEP * (passed + now - last);
                last = now;
                float value = kept ? passed : 0;
                room.putShort((short) Math.round(Math.clamp(value, -1, 1) * 32767));
                measure(value);
            }
            put(room.flip());
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't keep a voice: {}", e.getClass().getSimpleName());
            over = lost = true;
        }
    }

    private void skip(long length) throws IOException {
        for (long left = length; left > 0; ) {
            int some = (int) Math.min(left, room.capacity() / 2);
            room.clear();
            for (int i = 0; i < some; i++) {
                room.putShort((short) 0);
                measure(0);
            }
            put(room.flip());
            left -= some;
        }
    }

    private void put(ByteBuffer what) throws IOException {
        while (what.hasRemaining()) file.write(what);
    }

    private void measure(float value) {
        sum += value * value;
        if (++count % PIECE != 0) return;
        int at = (int) (count / PIECE) - 1;
        if (at >= loud.length) loud = Arrays.copyOf(loud, loud.length * 2);
        loud[at] = (float) Math.sqrt(sum / PIECE);
        sum = 0;
    }

    @Override
    public void gone() {
        lost = true;
    }

    /** Nothing more belongs to it. */
    void end() {
        open.close();
        synchronized (this) {
            over = true;
        }
    }

    /** How loud each piece should be: words as loud as they usually are in videos, and hardly anything of the room in between. */
    private static float[] parts(float[] loud, int all) {
        float[] sorted = Arrays.copyOf(loud, all), parts = new float[all + 1];
        Arrays.sort(sorted);
        int first = 0;
        while (first < all && sorted[first] == 0) first++;
        if (first == all) return parts;
        float quiet = sorted[first + (all - first) / 5], words = sorted[first + (all - first) * 19 / 20];
        float opens = Math.max(NOTHING, Math.min(quiet * 2.2F, words / 2)), gain = Math.clamp(WANTED / words, LEAST, MOST), now = ROOM;
        int since = AFTER + 1;
        for (int i = 0; i <= all; i++) {
            for (int j = i; j <= i + BEFORE && j < all; j++) if (loud[j] >= opens) since = 0;
            now = since++ <= AFTER ? Math.min(1, now + 0.5F) : Math.max(ROOM, now - 0.1F);
            parts[i] = now * gain;
        }
        return parts;
    }

    /**
     * Adds it to both sides of a part of the video. Only once it's over.
     *
     * @param from the first sample
     */
    synchronized void add(float[] mix, long from, int some) throws IOException {
        if (from >= count) return;
        if (parts == null) parts = parts(loud, (int) (count / PIECE));
        int length = (int) Math.min(some, count - from);
        ByteBuffer raw = ByteBuffer.allocate(length * 2).order(ByteOrder.LITTLE_ENDIAN);
        if (!Wav.fill(file, raw, from * 2)) return;
        ShortBuffer samples = raw.asShortBuffer();
        for (int i = 0; i < length; i++) {
            long at = from + i;
            int piece = Math.min((int) (at / PIECE), parts.length - 1), next = Math.min(piece + 1, parts.length - 1);
            float value = samples.get(i) / 32768F * (parts[piece] + (parts[next] - parts[piece]) * (at % PIECE) / PIECE);
            mix[i * 2] += value;
            mix[i * 2 + 1] += value;
        }
    }

    @Override
    public void close() {
        end();
        try {
            file.close();
        } catch (IOException e) {
            OPhone.LOG.debug("A voice didn't close", e);
        }
    }
}
