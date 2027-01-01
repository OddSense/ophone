package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Talking on its way to another phone. A minute of it as a plain file would take longer to get there than to listen to, so it's made a quarter of that size:
 * every sample only says how far it is from the one before, in steps that grow and shrink with the sound. That's an old and simple way, which needs nothing
 * that isn't in here, and whoever gets it can tell from its size alone whether it's right. It's in pieces that each start over, so nothing adds up.
 */
final class Packed {
    /** As much as a voice has in it. */
    static final int RATE = 16_000;
    /** The longest a message in a conversation, one after nobody has picked up, and what's said before that can be, in seconds. */
    static final int NOTE = 5 * 60, MAIL = 2 * 60, GREETING = 30;
    /** What it starts with, and how many samples are in a piece. */
    private static final int MARK = 0x6F_56_6F_31, HEAD = 8, PIECE = 1024, START = 4;
    /** How many lines a small picture of it has. */
    static final int WAVES = 60;
    /** How much louder a quiet microphone may get, and how loud the loudest moment is then. */
    private static final float LOUDER = 4, PEAK = 0.8F * Short.MAX_VALUE;

    private static final int[] TURNS = {-1, -1, -1, -1, 2, 4, 6, 8}, STEPS = new int[89];

    static {
        // Each step is a tenth larger than the one before.
        double step = 7;
        for (int i = 0; i < STEPS.length; i++, step *= 1.1) STEPS[i] = (int) Math.min(Short.MAX_VALUE, Math.round(step));
    }

    private Packed() {
    }

    /** How many bytes that many samples are. */
    static int size(int samples) {
        int size = HEAD + samples / PIECE * (START + PIECE / 2), rest = samples % PIECE;
        return rest == 0 ? size : size + START + rest / 2;
    }

    /** The most bytes that something may have that's this many seconds long. A little more than that is never cut off in the middle of a tick. */
    static int most(int seconds) {
        return size((seconds + 1) * RATE);
    }

    /** Where the sound is after a step, which has to come out the same on both phones. */
    private static final class Hand {
        int at, step;

        void go(int code) {
            int size = STEPS[step], far = size >> 3;
            if ((code & 4) != 0) far += size;
            if ((code & 2) != 0) far += size >> 1;
            if ((code & 1) != 0) far += size >> 2;
            at = Within.of((code & 8) != 0 ? at - far : at + far, Short.MIN_VALUE, Short.MAX_VALUE);
            step = Within.of(step + TURNS[code & 7], 0, STEPS.length - 1);
        }

        /** The step that gets closest to the next sample. */
        int code(int next) {
            int far = next - at, code = 0, size = STEPS[step];
            if (far < 0) {
                code = 8;
                far = -far;
            }
            for (int bit = 4; bit > 0; bit >>= 1, size >>= 1) if (far >= size) {
                code |= bit;
                far -= size;
            }
            return code;
        }
    }

    static byte[] pack(short[] sound, int count) {
        ByteBuffer out = ByteBuffer.allocate(size(count)).putInt(MARK).putInt(count);
        Hand hand = new Hand();
        for (int from = 0; from < count; from += PIECE) {
            int to = Math.min(count, from + PIECE), half = 0;
            hand.at = sound[from];
            out.putShort(sound[from]).put((byte) hand.step).put((byte) 0);
            for (int i = from + 1; i < to; i++) {
                int code = hand.code(sound[i]);
                hand.go(code);
                if ((i - from) % 2 == 1) half = code;
                else out.put((byte) (half | code << 4));
            }
            // The last one of an even number is on its own.
            if ((to - from) % 2 == 0) out.put((byte) half);
        }
        return out.array();
    }

    /** @param seconds how long it may be
     *  @return null if it's anything else than what {@link #pack} makes, as another phone could send anything */
    static short @Nullable [] open(byte[] packed, int seconds) {
        if (packed.length < HEAD) return null;
        ByteBuffer in = ByteBuffer.wrap(packed);
        int mark = in.getInt(), count = in.getInt();
        if (mark != MARK || count < 1 || count > (seconds + 1) * RATE || packed.length != size(count)) return null;
        short[] sound = new short[count];
        Hand hand = new Hand();
        for (int from = 0; from < count; from += PIECE) {
            int to = Math.min(count, from + PIECE), both = 0;
            hand.at = sound[from] = in.getShort();
            hand.step = in.get();
            if (hand.step < 0 || hand.step >= STEPS.length || in.get() != 0) return null;
            for (int i = from + 1; i < to; i++) {
                if ((i - from) % 2 == 1) both = in.get();
                hand.go((i - from) % 2 == 1 ? both & 15 : both >> 4 & 15);
                sound[i] = (short) hand.at;
            }
        }
        return sound;
    }

    // ---------------------------------------------------------------- files

    /** Reads a recording, never on the game's own thread. Somebody who's hard to hear is a little louder afterwards. */
    static short[] read(Path file, int seconds) throws IOException {
        Tape tape = Tape.read(file);
        if (tape == null || tape.head.rate() != RATE) throw new IOException("Not a recording");
        short[] all = new short[(int) Math.min(tape.length(), (long) seconds * RATE)];
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ)) {
            short[] some = new short[8192];
            for (int at = 0; at < all.length; ) {
                int count = tape.read(in, at, some, Math.min(some.length, all.length - at));
                if (count <= 0) throw new IOException("It ends too early");
                System.arraycopy(some, 0, all, at, count);
                at += count;
            }
        }
        int peak = 1;
        for (short one : all) peak = Math.max(peak, Math.abs(one));
        float more = Math.min(LOUDER, PEAK / peak);
        if (more > 1) for (int i = 0; i < all.length; i++) all[i] = (short) (all[i] * more);
        return all;
    }

    /** As an ordinary file, which is what everything here plays. */
    static void write(Path to, short[] sound) throws IOException {
        Files.createDirectories(to.getParent());
        Files.deleteIfExists(to);
        try (Wav out = new Wav(to, RATE)) {
            out.write(sound, sound.length);
        }
    }

    // ---------------------------------------------------------------- what it looks like

    static Levels levels(short[] sound) {
        Levels levels = new Levels(RATE);
        levels.add(sound, sound.length);
        return levels;
    }

    /** All of it in a few lines, which are there before the sound is. */
    static byte[] waves(Levels levels) {
        byte[] waves = new byte[WAVES];
        int count = levels.count();
        for (int i = 0; i < WAVES; i++) {
            float most = 0;
            int from = i * count / WAVES;
            for (int at = from; at < Math.max(from + 1, (i + 1) * count / WAVES); at++) most = Math.max(most, levels.at(at));
            waves[i] = (byte) Math.round(most * 255);
        }
        return waves;
    }

    /** How high the line is at some part of it, from 0 to 1. */
    static float wave(byte[] waves, double part) {
        return waves.length == 0 || part < 0 || part >= 1 ? 0 : (waves[(int) (part * waves.length)] & 255) / 255F;
    }

    /** Whether somebody has said something, and it isn't only the noise of a room or a click. */
    static boolean says(Levels levels) {
        int loud = 0;
        for (int i = 0; i < levels.count(); i++) if (levels.at(i) > 0.12F && ++loud >= 6) return true;
        return false;
    }
}
