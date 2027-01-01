package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Records from the microphone into a file. It never does that without a sign: everything red that says so tells it here that it's been drawn, and while
 * nothing did for a moment, what the microphone hears is thrown away.
 */
final class Recorder {
    static final int RATE = 44_100;
    /** How many samples a second there are in what it writes. */
    private final int rate;
    private static final long UNSEEN = 1_000_000_000L, HIDDEN = 250_000_000L;
    /** Tests bring their own. */
    Microphone microphone = new ComputerMicrophone();

    Recorder() {
        this(RATE);
    }

    Recorder(int rate) {
        this.rate = rate;
    }

    /** One recording. The microphone writes it on a thread of its own, and the file is closed on the one for files. */
    static final class Take implements Microphone.Ear {
        final String title;
        private final Path folder;
        /** It only gets one with the first sound. */
        private volatile @Nullable Path file;
        final Levels levels;
        private final Recorder recorder;
        private @Nullable Wav out;
        private volatile Microphone.@Nullable Open open;
        private volatile long count;
        /** How many samples in a row were nothing at all, which only happens when the computer doesn't let anybody hear. */
        private volatile int nothing;
        volatile boolean paused, lost;
        private boolean over;

        private Take(Recorder recorder, Path folder, String title) {
            this.recorder = recorder;
            levels = new Levels(recorder.rate);
            this.folder = folder;
            this.title = title;
        }

        @Nullable Path file() {
            return file;
        }

        double seconds() {
            return (double) count / recorder.rate;
        }

        boolean silent() {
            return nothing >= recorder.rate;
        }

        @Override
        public synchronized void heard(short[] sound, int length) {
            if (over || paused || System.nanoTime() - recorder.seen > UNSEEN) return;
            try {
                if (out == null) {
                    Files.createDirectories(folder);
                    Path free = free(folder, title);
                    out = new Wav(free, recorder.rate);
                    file = free;
                }
                out.write(sound, length);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't record into {}", folder, e);
                gone();
                return;
            }
            levels.add(sound, length);
            boolean all = true;
            for (int i = 0; i < length && all; i++) all = sound[i] == 0;
            nothing = all ? nothing + length : 0;
            count += length;
        }

        @Override
        public void gone() {
            lost = true;
        }

        private void listen() {
            close();
            open = recorder.microphone.listen(recorder.rate, this);
        }

        private void close() {
            Microphone.Open was = open;
            open = null;
            if (was != null) was.close();
        }

        private synchronized void finish() {
            over = true;
            try {
                if (out != null) out.close();
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't finish {}", file, e);
            }
        }
    }

    /** A file for that title that isn't there yet, so whoever looks into the folder knows what's what. */
    static Path free(Path folder, String title) {
        String name = OPhone.clean(title).strip();
        if (name.isEmpty()) name = "Memo";
        Path file = folder.resolve(name + ".wav");
        for (int i = 2; Files.exists(file); i++) file = folder.resolve(name + " " + i + ".wav");
        return file;
    }

    /** When something red was drawn the last time, and when that was on the phone and not only in the corner of the window. */
    private volatile long seen;
    private long shown;
    private @Nullable Take take;

    @Nullable Take take() {
        return take;
    }

    /** Whether something's being recorded, or could go on. */
    boolean on() {
        return take != null;
    }

    /** Whether the microphone is open right now. */
    boolean records() {
        return take != null && !take.paused;
    }

    /** Something red on the phone that says so has just been drawn. */
    void seen() {
        seen = shown = System.nanoTime();
    }

    /** The same for the one in the corner of the window. */
    void alone() {
        seen = System.nanoTime();
        shown = seen - HIDDEN - 1;
    }

    /** Whether nothing on the phone says so right now, so something else has to. */
    boolean hidden() {
        return records() && System.nanoTime() - shown > HIDDEN;
    }

    /** Whether nothing red has been drawn for so long that nothing of it is kept anymore. */
    boolean unseen() {
        return records() && System.nanoTime() - seen > UNSEEN;
    }

    void start(Path folder, String title) {
        if (take != null) return;
        // The first sign of it is in the next picture.
        seen();
        take = new Take(this, folder, title);
        take.listen();
    }

    void pause() {
        if (!records()) return;
        take.paused = true;
        take.close();
    }

    void resume() {
        if (take == null || !take.paused) return;
        seen();
        take.nothing = 0;
        take.paused = false;
        take.listen();
    }

    /** Ends it. Its file is finished a moment later. */
    @Nullable Take stop() {
        Take was = take;
        if (was == null) return null;
        take = null;
        was.paused = true;
        was.close();
        Chores.later(was::finish);
        return was;
    }
}
