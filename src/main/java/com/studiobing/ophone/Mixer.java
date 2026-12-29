package com.studiobing.ophone;

import net.minecraft.client.sound.OggAudioStream;
import net.minecraft.util.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * What a montage sounds like, any part of it at a time: every video at its own speed, and the songs over it. The same one is heard while it's put
 * together and written into the finished video. Each is only used on one thread.
 */
final class Mixer implements Tone.Source, FilmRecorder.Sound, AutoCloseable {
    /** Between two pieces, so nothing clicks. */
    private static final double EDGE = 0.008;
    private static final int BLOCK = Reel.RATE * 5;

    /** A song that's unpacked a little at a time, as all of it at once would need far too much room. */
    static final class Tape implements AutoCloseable {
        private final Hearing.Files files;
        private final Identifier file;
        private @Nullable OggAudioStream stream;
        private int ears = 2;
        private float rate = Reel.RATE;
        /** What's unpacked right now: where that starts, and how much it is. */
        private short[] kept = new short[0];
        private long from;
        private int count;
        private boolean over;

        Tape(Hearing.Files files, Identifier file) {
            this.files = files;
            this.file = file;
        }

        private void open(long first) throws IOException {
            close();
            InputStream in = files.open(file);
            boolean start = first < rate / 5;
            Skip rest = start ? null : new Skip(in, first / (double) rate);
            stream = new OggAudioStream(start ? in : rest);
            ears = stream.getFormat().getChannels();
            rate = stream.getFormat().getSampleRate();
            count = 0;
            over = false;
            from = 0;
            more();
            if (rest != null) from = Math.round(rest.start() * rate);
        }

        private void more() throws IOException {
            if (stream == null) return;
            ShortBuffer some = stream.read(16384).order(ByteOrder.nativeOrder()).asShortBuffer();
            int samples = some.remaining() / ears;
            if (samples == 0) {
                over = true;
                return;
            }
            if (kept.length < (count + samples) * ears) kept = Arrays.copyOf(kept, Math.max((count + samples) * ears, kept.length * 2));
            some.get(kept, count * ears, samples * ears);
            count += samples;
        }

        /** Has everything between two places ready, and forgets what's long gone. */
        private void ready(long first, long last) throws IOException {
            if (stream == null || first < from || first > from + count + 5L * Reel.RATE) open(first);
            if (first - from > 2L * Reel.RATE) {
                int gone = (int) Math.min(count, first - from);
                System.arraycopy(kept, gone * ears, kept, 0, (count - gone) * ears);
                from += gone;
                count -= gone;
            }
            while (!over && from + count < last + 2) more();
        }

        /** Adds a part of it to what's there, getting louder or quieter on the way. */
        void add(float[] mix, int into, int some, double second, float before, float after) throws IOException {
            double start = second * rate, step = rate / Reel.RATE;
            ready((long) start, (long) (start + some * step) + 1);
            // It only knows how fast it is once it's open.
            start = second * rate;
            step = rate / Reel.RATE;
            for (int i = 0; i < some; i++) {
                double at = start + i * step - from;
                int whole = (int) at;
                if (whole < 0) continue;
                if (whole + 1 >= count) break;
                float rest = (float) (at - whole), loud = (before + (after - before) * i / some) / 32768F;
                for (int ear = 0; ear < 2; ear++) {
                    int in = Math.min(ear, ears - 1);
                    float a = kept[whole * ears + in], b = kept[(whole + 1) * ears + in];
                    mix[(into + i) * 2 + ear] += (a + (b - a) * rest) * loud;
                }
            }
        }

        @Override
        public void close() throws IOException {
            if (stream != null) stream.close();
            stream = null;
        }
    }

    private final Montage montage;
    private final Function<String, @Nullable Path> videos;
    private final Hearing.Files files;
    private final Map<String, @Nullable Reel> reels = new HashMap<>();
    private final Map<Montage.Song, Tape> tapes = new HashMap<>();
    private boolean closed;

    /** @param montage isn't changed anymore */
    Mixer(Montage montage, Function<String, @Nullable Path> videos, Hearing.Files files) {
        this.montage = montage;
        this.videos = videos;
        this.files = files;
    }

    /** Where the game has a song. */
    static Identifier song(String path) {
        return Identifier.ofVanilla("sounds/" + path + ".ogg");
    }

    long samples() {
        return Math.round(montage.seconds() * Reel.RATE);
    }

    private @Nullable Reel reel(String name) {
        if (reels.containsKey(name)) return reels.get(name);
        Reel reel = null;
        Path file = videos.apply(name);
        try {
            if (file != null) reel = Reel.open(file);
        } catch (IOException e) {
            OPhone.LOG.info("oPhone can't hear {}: {}", name, e.getMessage());
        }
        reels.put(name, reel);
        return reel;
    }

    @Override
    public synchronized void read(long from, short[] to, int count) throws IOException {
        if (closed) {
            Arrays.fill(to, 0, count * 2, (short) 0);
            return;
        }
        float[] mix = new float[count * 2];
        double start = 0;
        for (int i = 0; i < montage.pieces.size(); i++) {
            Montage.Piece piece = montage.pieces.get(i);
            long first = Math.round(start * Reel.RATE), last = Math.round((start + piece.seconds()) * Reel.RATE);
            start += piece.seconds();
            if (piece.still() || piece.volume == 0 || last <= from || first >= from + count) continue;
            piece(mix, from, count, piece, first, last, Math.max(EDGE, montage.change(i - 1) / 2), Math.max(EDGE, montage.change(i) / 2));
        }
        for (Montage.Song song : montage.songs) song(mix, from, count, song);
        for (int i = 0; i < mix.length; i++) to[i] = (short) Math.round(32767 * Hearing.soft(mix[i]));
    }

    private void piece(float[] mix, long from, int count, Montage.Piece piece, long first, long last, double before, double after) throws IOException {
        Reel reel = reel(piece.file);
        if (reel == null || reel.samples == 0) return;
        long a = Math.max(from, first), b = Math.min(from + count, last);
        double left = piece.source((a - first) / (double) Reel.RATE) * Reel.RATE, right = piece.source((b - first) / (double) Reel.RATE) * Reel.RATE;
        long low = Math.max(0, (long) Math.min(left, right) - 1), high = Math.min(reel.samples, (long) Math.max(left, right) + 3);
        if (high <= low) return;
        short[] some = new short[(int) (high - low) * 2];
        reel.sound(low, some, (int) (high - low));
        double step = (piece.reversed ? -1 : 1) * piece.speed;
        for (long i = a; i < b; i++) {
            double at = left + (i - a) * step - low;
            int whole = (int) at;
            if (whole < 0 || whole + 1 >= high - low) continue;
            double in = (i - first) / (double) Reel.RATE, out = (last - i) / (double) Reel.RATE;
            float rest = (float) (at - whole), loud = (float) (piece.volume * Math.min(1, Math.min(in / before, out / after))) / 32768F;
            int to = (int) (i - from) * 2;
            mix[to] += (some[whole * 2] + (some[whole * 2 + 2] - some[whole * 2]) * rest) * loud;
            mix[to + 1] += (some[whole * 2 + 1] + (some[whole * 2 + 3] - some[whole * 2 + 1]) * rest) * loud;
        }
    }

    private void song(float[] mix, long from, int count, Montage.Song song) throws IOException {
        long first = Math.round(song.from * Reel.RATE), last = Math.round(Math.min(song.to, montage.seconds()) * Reel.RATE), a = Math.max(from, first), b = Math.min(from + count, last);
        if (a >= b || song.volume == 0) return;
        // It gets quiet at its end instead of just breaking off.
        int part = Reel.RATE / 20;
        for (long at = a; at < b; at += part) {
            int some = (int) Math.min(part, b - at);
            float before = song.volume * fade(at - first, last - at), after = song.volume * fade(at + some - first, last - at - some);
            double second = song.start + (at - first) / (double) Reel.RATE;
            if (song.video) {
                Reel reel = reel(song.path);
                long low = Math.round(second * Reel.RATE);
                if (reel == null || low >= reel.samples) return;
                int there = (int) Math.min(some, reel.samples - low);
                short[] samples = new short[there * 2];
                reel.sound(low, samples, there);
                for (int i = 0; i < there * 2; i++) mix[(int) (at - from) * 2 + i] += samples[i] / 32768F * (before + (after - before) * (i / 2) / some);
            } else tapes.computeIfAbsent(song, one -> new Tape(files, song(one.path))).add(mix, (int) (at - from), some, second, before, after);
        }
    }

    private static float fade(long in, long out) {
        return (float) Math.clamp(Math.min(in / (Reel.RATE * 0.05), out / (Reel.RATE * 0.8)), 0, 1);
    }

    /** All of it into a finished video. */
    @Override
    public void write(Reel.Writer to, int milliseconds) throws IOException {
        long all = (long) milliseconds * Reel.RATE / 1000;
        short[] samples = new short[BLOCK * 2];
        try (this) {
            for (long from = 0; from < all; from += BLOCK) {
                int some = (int) Math.min(BLOCK, all - from);
                read(from, samples, some);
                to.sound(samples, some);
            }
        }
    }

    @Override
    public synchronized void close() throws IOException {
        closed = true;
        for (Reel reel : reels.values()) if (reel != null) reel.close();
        for (Tape tape : tapes.values()) tape.close();
        reels.clear();
        tapes.clear();
    }
}
