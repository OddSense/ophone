package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;

/** The one that's chosen in the phone's settings, or else in the computer's own, see {@link Microphones}. Opening it can take a moment, or ask for permission, so all of that is on a thread of its own. */
final class ComputerMicrophone implements Microphone {
    private static final int[] RATES = {48_000, 44_100, 16_000, 32_000, 96_000, 8_000};
    private static final int BITS = 16;
    /** How many times a second something is passed on, and how long nothing may come before it counts as unplugged. Some wireless ones need seconds to wake up. */
    private static final int PIECES = 25, PATIENCE = 5000, NAP = 8;

    @Override
    public Open listen(int rate, Ear ear) {
        Listener listener = new Listener(rate, ear);
        Thread thread = new Thread(listener, "oPhone microphone");
        thread.setDaemon(true);
        thread.start();
        return listener;
    }

    private static final class Listener implements Runnable, Open {
        private final int rate;
        private final Ear ear;
        private volatile boolean over;

        Listener(int rate, Ear ear) {
            this.rate = rate;
            this.ear = ear;
        }

        @Override
        public void close() {
            over = true;
        }

        @Override
        public void run() {
            // Some computers have no sound at all, not even the parts of Java for it.
            try (TargetDataLine line = open(rate)) {
                if (line != null) hear(line);
            } catch (LineUnavailableException | RuntimeException | LinkageError e) {
                OPhone.LOG.warn("oPhone can't use the microphone: {}", e.toString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (over) return;
            over = true;
            ear.gone();
        }

        private void hear(TargetDataLine line) throws InterruptedException {
            AudioFormat format = line.getFormat();
            int channels = format.getChannels(), has = (int) format.getSampleRate(), piece = has / PIECES;
            Resampler turns = has == rate ? null : new Resampler(has, rate);
            byte[] raw = new byte[piece * format.getFrameSize()];
            short[] sound = new short[piece];
            line.start();
            long last = System.nanoTime();
            while (!over) {
                // Reading would wait forever for one that's been unplugged, so it only takes what's there.
                if (line.available() < raw.length) {
                    if (System.nanoTime() - last > PATIENCE * 1_000_000L) return;
                    Thread.sleep(NAP);
                    continue;
                }
                int read = line.read(raw, 0, raw.length) / format.getFrameSize();
                if (over || read <= 0) return;
                last = System.nanoTime();
                for (int i = 0; i < read; i++) {
                    int all = 0;
                    for (int j = 0; j < channels; j++) {
                        int at = (i * channels + j) * 2;
                        all += (short) (raw[at] & 255 | raw[at + 1] << 8);
                    }
                    sound[i] = (short) (all / channels);
                }
                if (turns == null) ear.heard(sound, read);
                else {
                    int count = turns.pass(sound, read);
                    if (count > 0) ear.heard(turns.out, count);
                }
            }
        }

        private static @Nullable TargetDataLine open(int wanted) throws LineUnavailableException {
            Mixer.Info chosen = Microphones.get();
            if (chosen != null) {
                try {
                    TargetDataLine line = open(wanted, AudioSystem.getMixer(chosen));
                    if (line != null) return line;
                } catch (LineUnavailableException | RuntimeException e) {
                    OPhone.LOG.warn("oPhone can't use that microphone, so it takes the usual one: {}", e.toString());
                }
            }
            return open(wanted, null);
        }

        /** The first way that works, best the one that's wanted. */
        private static @Nullable TargetDataLine open(int wanted, @Nullable Mixer on) throws LineUnavailableException {
            LineUnavailableException busy = null;
            for (int channels = 1; channels <= 2; channels++) {
                for (int i = -1; i < RATES.length; i++) {
                    int rate = i < 0 ? wanted : RATES[i];
                    if (i >= 0 && rate == wanted) continue;
                    AudioFormat format = new AudioFormat(rate, BITS, channels, true, false);
                    DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
                    if (on == null ? !AudioSystem.isLineSupported(info) : !on.isLineSupported(info)) continue;
                    try {
                        TargetDataLine line = (TargetDataLine) (on == null ? AudioSystem.getLine(info) : on.getLine(info));
                        line.open(format, rate / 2 * format.getFrameSize());
                        return line;
                    } catch (LineUnavailableException e) {
                        busy = e;
                    } catch (IllegalArgumentException e) {
                        // It was only said to work.
                    }
                }
            }
            if (busy != null) throw busy;
            return null;
        }
    }
}
