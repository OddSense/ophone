package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * A recording on the disk, or what's left of it after something was cut out. Cutting only changes which parts of the file count, so it's done at once and can
 * be taken back, and the file stays as it is until somebody wants to keep that.
 */
final class Tape {
    /** From one sample of the file to before another one. */
    private record Part(long from, long to) {
    }

    final Path file;
    final Wav.Head head;
    private final List<Part> parts;
    private final long length;
    /** How loud the whole file is. */
    final Levels levels;

    private Tape(Path file, Wav.Head head, Levels levels, List<Part> parts) {
        this.file = file;
        this.head = head;
        this.levels = levels;
        this.parts = parts;
        length = parts.stream().mapToLong(part -> part.to - part.from).sum();
    }

    /** Reads all of it once for its levels, so never on the game's own thread. Null if it can't be played. */
    static @Nullable Tape read(Path file) {
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ)) {
            Wav.Head head = Wav.read(in);
            if (head == null || head.count() == 0) return null;
            Tape tape = new Tape(file, head, new Levels(head.rate()), List.of(new Part(0, head.count())));
            short[] some = new short[16384];
            for (long at = 0; at < head.count(); ) {
                int count = tape.read(in, at, some, some.length);
                if (count <= 0) break;
                tape.levels.add(some, count);
                at += count;
            }
            return tape;
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't read {}", file.getFileName(), e);
            return null;
        }
    }

    double seconds() {
        return (double) length / head.rate();
    }

    long length() {
        return length;
    }

    private long sample(double seconds) {
        return Math.clamp(Math.round(seconds * head.rate()), 0, length);
    }

    /** Only what's between two places, in seconds. */
    Tape keep(double from, double to) {
        return new Tape(file, head, levels, between(sample(from), sample(to)));
    }

    /** Everything else. */
    Tape without(double from, double to) {
        List<Part> rest = new ArrayList<>(between(0, sample(from)));
        rest.addAll(between(sample(to), length));
        return new Tape(file, head, levels, rest);
    }

    private List<Part> between(long from, long to) {
        List<Part> some = new ArrayList<>();
        long before = 0;
        for (Part part : parts) {
            long high = part.to - part.from, first = Math.max(0, from - before), last = Math.min(high, to - before);
            if (last > first) some.add(new Part(part.from + first, part.from + last));
            before += high;
        }
        return some;
    }

    /** How loud it is there, from 0 to 1. */
    float loud(double seconds) {
        if (seconds < 0) return 0;
        long at = (long) (seconds * head.rate());
        for (Part part : parts) {
            long high = part.to - part.from;
            if (at < high) return levels.at((int) ((part.from + at) * Levels.RATE / head.rate()));
            at -= high;
        }
        return 0;
    }

    /** One channel of it from that sample on. Returns how many there are, which is 0 at its end. */
    int read(FileChannel in, long at, short[] into, int count) throws IOException {
        long before = 0;
        for (Part part : parts) {
            long high = part.to - part.from;
            if (at >= before + high) {
                before += high;
                continue;
            }
            int channels = head.channels(), some = (int) Math.min(count, before + high - at);
            ByteBuffer raw = ByteBuffer.allocate(some * channels * 2).order(ByteOrder.LITTLE_ENDIAN);
            if (!Wav.fill(in, raw, head.start() + (part.from + at - before) * channels * 2)) return 0;
            for (int i = 0; i < some; i++) {
                int all = 0;
                for (int j = 0; j < channels; j++) all += raw.getShort((i * channels + j) * 2);
                into[i] = (short) (all / channels);
            }
            return some;
        }
        return 0;
    }

    /** Writes what's left of it into a file of its own. */
    void write(Path to) throws IOException {
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ); Wav out = new Wav(to, head.rate())) {
            short[] some = new short[16384];
            for (long at = 0; at < length; ) {
                int count = read(in, at, some, some.length);
                if (count <= 0) throw new IOException("It ends too early");
                out.write(some, count);
                at += count;
            }
        }
    }
}
