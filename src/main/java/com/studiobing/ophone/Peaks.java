package com.studiobing.ophone;

import net.minecraft.client.sound.OggAudioStream;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** How loud something is over time, for drawing it. It's listened to once in the background and then known. */
final class Peaks {
    /** How many there are for each second. */
    static final int RATE = 20;
    private static final float[] NONE = new float[0];
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone waves");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private final Map<String, float[]> known = new ConcurrentHashMap<>();

    /** Empty until it's done. */
    float[] video(Path file) {
        return get("video/" + file, () -> {
            try (Reel reel = Reel.open(file)) {
                int step = Reel.RATE / RATE;
                float[] peaks = new float[(int) (reel.samples / step)];
                short[] some = new short[step * 2];
                for (int i = 0; i < peaks.length; i++) {
                    reel.sound((long) i * step, some, step);
                    peaks[i] = most(ShortBuffer.wrap(some));
                }
                return peaks;
            }
        });
    }

    float[] song(String path, Hearing.Files files) {
        return get("song/" + path, () -> {
            try (OggAudioStream stream = new OggAudioStream(files.open(Mixer.song(path)))) {
                int ears = stream.getFormat().getChannels(), step = Math.round(stream.getFormat().getSampleRate() / RATE) * ears, count = 0, filled = 0;
                float[] peaks = new float[RATE * 240];
                float most = 0;
                while (true) {
                    ShortBuffer some = stream.read(65536).order(ByteOrder.nativeOrder()).asShortBuffer();
                    if (!some.hasRemaining()) break;
                    while (some.hasRemaining()) {
                        most = Math.max(most, Math.abs(some.get()) / 32768F);
                        if (++filled < step) continue;
                        if (count == peaks.length) peaks = Arrays.copyOf(peaks, count * 2);
                        peaks[count++] = most;
                        most = 0;
                        filled = 0;
                    }
                }
                return Arrays.copyOf(peaks, count);
            }
        });
    }

    private interface Listening {
        float[] all() throws IOException;
    }

    private float[] get(String key, Listening listening) {
        float @Nullable [] found = known.putIfAbsent(key, NONE);
        if (found != null) return found;
        WORK.execute(() -> {
            try {
                known.put(key, listening.all());
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.info("oPhone couldn't listen to {}: {}", key, e.toString());
            }
        });
        return NONE;
    }

    private static float most(ShortBuffer some) {
        float most = 0;
        while (some.hasRemaining()) most = Math.max(most, Math.abs(some.get()) / 32768F);
        return most;
    }
}
