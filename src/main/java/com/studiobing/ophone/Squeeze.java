package com.studiobing.ophone;

import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A video on its way in a message: smaller pictures, fewer of them, and sound for one ear in a quarter of the room (IMA ADPCM). It's a format of its own,
 * so nothing that comes from outside is ever read as a video file, and every picture in it is unpacked and packed again before anything else sees it.
 */
final class Squeeze {
    /** Whatever a video is read from. */
    interface From {
        int wide();

        int high();

        /** In milliseconds. */
        int length();

        int count();

        int time(int at);

        byte[] picture(int at) throws IOException;

        /** How many there are for each ear, at {@link #RATE}. */
        long samples();

        /** Both ears after one another. */
        void sound(long from, short[] to, int count) throws IOException;
    }

    /** Whatever it's written to. */
    interface To {
        void picture(byte[] jpeg, int time) throws IOException;

        void sound(short[] both, int count) throws IOException;

        void finish(int length) throws IOException;
    }

    interface Opens {
        To open(int wide, int high) throws IOException;
    }

    static final int RATE = 44_100;
    /** The longest one that's sent, in milliseconds. What's after that is left out. */
    static final int LONGEST = 60_000;
    private static final int MARK = 0x6F505631, BLOCK = 2048, MOST_PICTURES = 2000, MOST_PICTURE = 1 << 20, MOST_WIDE = 1280;
    /** How long the longer side is and how many a second, from the best to what always fits. */
    private static final int[][] LOOKS = {{720, 24}, {640, 20}, {560, 16}, {480, 14}, {400, 12}, {320, 10}, {240, 8}};
    private static final float QUALITY = 0.62F, WORST = 0.25F;

    private Squeeze() {
    }

    // ---------------------------------------------------------------- making it small

    static void pack(From from, Path to, long most) throws IOException {
        int length = Math.min(from.length(), LONGEST);
        if (from.count() == 0 || length <= 0) throw new IOException("There's nothing in it");
        int samples = (int) Math.min(from.samples(), (long) length * RATE / 1000) / 2;
        long room = most - 64 - samples / 2 - (samples / BLOCK + 1) * 4L;
        int[] look = look(from, length, room);
        Files.createDirectories(to.toAbsolutePath().getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(to)))) {
            BufferedImage first = Prints.read(from.picture(0), look[0]);
            out.writeInt(MARK);
            out.writeShort(first.getWidth());
            out.writeShort(first.getHeight());
            out.writeInt(length);
            float quality = QUALITY;
            long used = 0;
            int next = 0;
            for (int i = 0; i < from.count() && from.time(i) < length; i++) {
                int time = from.time(i);
                if (time < next) continue;
                next = Math.max(next, time - 1000 / look[1]) + 1000 / look[1];
                BufferedImage image = i == 0 ? first : Prints.read(from.picture(i), look[0]);
                byte[] picture = Prints.jpeg(image, quality);
                // Whatever moves a lot takes more, so the rest has to do with less.
                float should = (float) room * (time + 1000F / look[1]) / length, is = used + picture.length + 8;
                quality = Math.clamp(quality * (is > should ? 0.93F : 1.03F), WORST, QUALITY);
                // It rather stutters than stops early.
                if (is > Math.min(room, should + 2000F * room / length) && i > 0) continue;
                out.writeInt(picture.length);
                out.writeInt(time);
                out.write(picture);
                used += picture.length + 8;
            }
            out.writeInt(0);
            sound(from, out, samples);
        }
    }

    /** The best look that a few of its pictures say there's room for. */
    private static int[] look(From from, int length, long room) throws IOException {
        int side = Math.max(from.wide(), from.high());
        for (int[] look : LOOKS) {
            if (look[0] > side && look != LOOKS[LOOKS.length - 1] && look[0] * 0.8F > side) continue;
            long size = 0;
            int tries = 4;
            for (int i = 0; i < tries; i++) size += Prints.jpeg(Prints.read(from.picture((int) ((long) from.count() * i / tries)), look[0]), QUALITY).length + 8;
            float many = Math.min(look[1], from.count() * 1000F / Math.max(1, from.length())) * length / 1000F;
            if (size / tries * many < room * 0.85F) return look;
        }
        return LOOKS[LOOKS.length - 1];
    }

    private static void sound(From from, DataOutputStream out, int samples) throws IOException {
        out.writeInt(samples);
        short[] both = new short[BLOCK * 4];
        int index = 0;
        for (int at = 0; at < samples; at += BLOCK) {
            int some = Math.min(BLOCK, samples - at);
            from.sound(at * 2L, both, some * 2);
            int guess = (both[0] + both[1] + both[2] + both[3]) / 4;
            out.writeShort(guess);
            out.writeShort(index);
            for (int i = 0; i < some; i += 2) {
                int packed = 0;
                for (int j = 0; j < 2; j++) {
                    int k = Math.min(i + j, some - 1) * 4, code = code((both[k] + both[k + 1] + both[k + 2] + both[k + 3]) / 4 - guess, STEPS[index]);
                    guess = guess(guess, code, STEPS[index]);
                    index = Math.clamp(index + MOVES[code & 7], 0, STEPS.length - 1);
                    packed |= code << j * 4;
                }
                out.writeByte(packed);
            }
        }
    }

    // ---------------------------------------------------------------- the sound, as the IMA has written it down

    private static final int[] MOVES = {-1, -1, -1, -1, 2, 4, 6, 8};
    private static final int[] STEPS = {7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371,
        408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487,
        12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767};

    private static int code(int off, int step) {
        int code = 0;
        if (off < 0) {
            code = 8;
            off = -off;
        }
        if (off >= step) {
            code |= 4;
            off -= step;
        }
        if (off >= step >> 1) {
            code |= 2;
            off -= step >> 1;
        }
        return off >= step >> 2 ? code | 1 : code;
    }

    private static int guess(int before, int code, int step) {
        int by = step >> 3;
        if ((code & 4) != 0) by += step;
        if ((code & 2) != 0) by += step >> 1;
        if ((code & 1) != 0) by += step >> 2;
        return Math.clamp((code & 8) != 0 ? before - by : before + by, Short.MIN_VALUE, Short.MAX_VALUE);
    }

    // ---------------------------------------------------------------- and back

    /** Believes nothing about it: a wrong size or a picture that isn't one ends it. */
    static void unpack(Path packed, Opens opens) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(packed)))) {
            if (in.readInt() != MARK) throw new IOException("Not a video from a message");
            int wide = in.readUnsignedShort(), high = in.readUnsignedShort(), length = in.readInt();
            if (wide < 1 || high < 1 || wide > MOST_WIDE || high > MOST_WIDE || length < 1 || length > LONGEST) throw new IOException("Not a video from a message");
            To to = opens.open(wide, high);
            int before = -1, count = 0;
            for (int size; (size = in.readInt()) != 0; count++) {
                int time = in.readInt();
                if (size < 0 || size > MOST_PICTURE || time <= before || time > length || count >= MOST_PICTURES) throw new IOException("Not a video from a message");
                byte[] picture = in.readNBytes(size);
                BufferedImage image = Prints.read(picture, MOST_WIDE);
                if (picture.length < size || image.getWidth() != wide || image.getHeight() != high) throw new IOException("Not a video from a message");
                to.picture(Prints.jpeg(image, 0.8F), time);
                before = time;
            }
            if (count == 0) throw new IOException("Not a video from a message");
            sound(in, to, length);
            to.finish(length);
        }
    }

    private static void sound(DataInputStream in, To to, int length) throws IOException {
        int samples = in.readInt();
        if (samples < 0 || samples > (long) length * RATE / 2000 + BLOCK) throw new IOException("Not a video from a message");
        short[] both = new short[BLOCK * 4];
        int last = 0;
        for (int at = 0; at < samples; at += BLOCK) {
            int some = Math.min(BLOCK, samples - at), guess = in.readShort(), index = in.readUnsignedShort();
            if (index >= STEPS.length) throw new IOException("Not a video from a message");
            byte[] packed = in.readNBytes((some + 1) / 2);
            if (packed.length < (some + 1) / 2) throw new IOException("Not a video from a message");
            for (int i = 0; i < some; i++) {
                int code = packed[i / 2] >> (i % 2) * 4 & 15;
                guess = guess(guess, code, STEPS[index]);
                index = Math.clamp(index + MOVES[code & 7], 0, STEPS.length - 1);
                // Halfway between two of them there's one more.
                both[i * 4] = both[i * 4 + 1] = (short) ((last + guess) / 2);
                both[i * 4 + 2] = both[i * 4 + 3] = (short) guess;
                last = guess;
            }
            to.sound(both, some * 2);
        }
    }
}
