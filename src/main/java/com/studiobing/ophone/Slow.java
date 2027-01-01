package com.studiobing.ophone;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Which part of a video is slow, and how slow. What was filmed stays as it is in the folder for originals, and the video in the library is made out of it: the
 * same pictures, only at other times. So whatever plays or sends that video gets the slow one, without having to know about any of this.
 *
 * @param rate   how many pictures a second there really are
 * @param much   how many times slower that part is
 * @param from   where it starts in what was filmed, in milliseconds
 * @param to     where it ends
 * @param length how long all of what was filmed is
 */
record Slow(int rate, float much, int from, int to, int length) {
    /** What plays every second, so a second with four times as many pictures takes four. */
    static final int PLAYS = 30;
    /** Less than this isn't slow. */
    private static final float LEAST = 1.15F;
    /** How long it takes to get slow and fast again, in milliseconds. */
    private static final int RAMP = 260;
    /** Pictures closer to each other than this are left out where it's as fast as it was. */
    private static final int CLOSE = 27;
    private static final int BLOCK = Reel.RATE * 10, STEP = Reel.RATE / 100;

    /** A new one, which is slow in the middle, or null if there weren't enough pictures for that. */
    static @org.jspecify.annotations.Nullable Slow of(int pictures, int length, int wanted) {
        if (length <= 0) return null;
        int rate = Math.min(wanted, Math.round(pictures * 1000F / length)), edge = Math.min(700, length / 5);
        return (float) rate / PLAYS < LEAST ? null : new Slow(rate, (float) rate / PLAYS, edge, length - edge, length);
    }

    /** How many times slower something can be with that many pictures a second. */
    static float much(int rate) {
        return Math.max(1, (float) rate / PLAYS);
    }

    Slow part(int from, int to) {
        int start = Within.of(from, 0, length);
        return new Slow(rate, much, start, Within.of(to, start, length), length);
    }

    /** Somebody could have changed the file. */
    boolean fine() {
        return rate > 0 && Float.isFinite(much) && much >= 1 && much <= 64 && from >= 0 && to >= from && length >= to;
    }

    // ---------------------------------------------------------------- one time and the other

    private double ramp() {
        return Math.min(RAMP, (to - from) / 3.0);
    }

    /** How much of a ramp is behind it, from its start on. */
    private static double under(double part) {
        double x = Math.max(0, Math.min(1, part));
        return x * x * x - x * x * x * x / 2;
    }

    /** When something that was filmed at some time is in the finished video. Both in milliseconds. */
    double out(double raw) {
        // At the very start or end there's nothing to come from.
        double ramp = ramp(), up = from > 0 ? ramp : 0, down = to < length ? ramp : 0, slow = Math.max(0, Math.min(raw, to - down) - from - up);
        if (up > 0) slow += up * under((raw - from) / up);
        if (down > 0) {
            double part = Math.max(0, Math.min(1, (raw - to + down) / down));
            slow += down * (part - under(part));
        }
        return raw + (much - 1) * slow;
    }

    /** The other way around. */
    double raw(double out) {
        double least = 0, most = length;
        if (out <= 0) return 0;
        if (out >= out(length)) return length;
        for (int i = 0; i < 40; i++) {
            double middle = (least + most) / 2;
            if (out(middle) < out) least = middle;
            else most = middle;
        }
        return (least + most) / 2;
    }

    // ---------------------------------------------------------------- the finished video

    /** Not on the game's own thread. */
    void make(Path filmed, Path to) throws IOException {
        try (Reel in = Reel.open(filmed); Reel.Writer made = new Reel.Writer(to, in.width, in.height)) {
            double last = -1000;
            for (int i = 0; i < in.count(); i++) {
                int time = in.time(i);
                double at = out(time);
                // Where it's slow, every one of them counts.
                if ((time < from || time > this.to) && at - last < CLOSE) continue;
                made.frame(in.frame(i), (int) Math.round(at));
                last = at;
            }
            int all = (int) Math.round(out(length));
            if (in.samples > 0) sound(in, made, all);
            made.finish(all);
        }
    }

    /** Slower sound is also lower, as it is on a tape. */
    private void sound(Reel in, Reel.Writer made, int all) throws IOException {
        long count = (long) all * Reel.RATE / 1000;
        double samples = Reel.RATE / 1000.0;
        for (long from = 0; from < count; from += BLOCK) {
            int some = (int) Math.min(BLOCK, count - from);
            long start = (long) (raw(from / samples) * samples);
            int room = (int) ((long) (raw((from + some) / samples) * samples) - start) + 3;
            short[] heard = new short[room * 2], to = new short[some * 2];
            in.sound(start, heard, room);
            for (int part = 0; part < some; ) {
                int next = Math.min(some, part + STEP);
                double first = raw((from + part) / samples) * samples - start, step = (raw((from + next) / samples) * samples - start - first) / (next - part);
                for (int i = part; i < next; i++) {
                    double at = first + step * (i - part);
                    int whole = Within.of((long) at, 0, room - 2);
                    float rest = (float) (at - whole);
                    for (int ear = 0; ear < 2; ear++) to[i * 2 + ear] = (short) Math.round(heard[whole * 2 + ear] + (heard[whole * 2 + 2 + ear] - heard[whole * 2 + ear]) * rest);
                }
                part = next;
            }
            made.sound(to, some);
        }
    }
}
