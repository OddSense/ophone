package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Everything that messages need to know about videos, in one place. */
final class VideoLink {
    private VideoLink() {
    }

    /** @param picture the first one, as a JPEG */
    record Cover(int wide, int high, int seconds, byte[] picture) {
    }

    static boolean is(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mov");
    }

    static @Nullable Cover cover(Path video) {
        try (Reel reel = Reel.open(video)) {
            return new Cover(reel.width, reel.height, Math.max(1, (int) Math.round(reel.seconds())), reel.frame(0));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Makes a video small enough to be sent. */
    static void pack(Path video, Path to, long most) throws IOException {
        try (Reel reel = Reel.open(video)) {
            Squeeze.pack(new Squeeze.From() {
                @Override
                public int wide() {
                    return reel.width;
                }

                @Override
                public int high() {
                    return reel.height;
                }

                @Override
                public int length() {
                    return reel.length;
                }

                @Override
                public int count() {
                    return reel.count();
                }

                @Override
                public int time(int at) {
                    return reel.time(at);
                }

                @Override
                public byte[] picture(int at) throws IOException {
                    return reel.frame(at);
                }

                @Override
                public long samples() {
                    return reel.samples;
                }

                @Override
                public void sound(long from, short[] both, int count) throws IOException {
                    reel.sound(from, both, count);
                }
            }, to, most);
        }
    }

    /** And back into one that can be played. */
    static void unpack(Path packed, Path to) throws IOException {
        Reel.Writer[] writer = {null};
        try {
            Squeeze.unpack(packed, (wide, high) -> {
                Reel.Writer reel = writer[0] = new Reel.Writer(to, wide, high);
                return new Squeeze.To() {
                    @Override
                    public void picture(byte[] jpeg, int time) throws IOException {
                        reel.frame(jpeg, time);
                    }

                    @Override
                    public void sound(short[] both, int count) throws IOException {
                        reel.sound(both, count);
                    }

                    @Override
                    public void finish(int length) throws IOException {
                        reel.finish(length);
                    }
                };
            });
        } finally {
            if (writer[0] != null) writer[0].close();
            Files.deleteIfExists(to.resolveSibling(to.getFileName() + Reel.PART));
        }
    }
}
