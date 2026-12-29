package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.function.DoubleSupplier;

/** Where something that plays is right now, in time with its sound. Only for the game's own thread. */
final class Playhead {
    /** Without a sound that starts, it doesn't wait for one longer than this. */
    private static final int PATIENCE = 700;
    private final Music.Speaker speaker;
    private final DoubleSupplier loudness;
    private @Nullable Tone tone;
    private long counted, begun;
    private boolean playing;
    /** In seconds. */
    double position;

    Playhead(Music.Speaker speaker, DoubleSupplier loudness) {
        this.speaker = speaker;
        this.loudness = loudness;
    }

    boolean playing() {
        return playing;
    }

    /**
     * Goes on from where it is.
     *
     * @param sound or null for none
     * @param samples how long the sound is
     */
    void play(Tone.@Nullable Source sound, long samples) {
        silence();
        playing = true;
        counted = 0;
        begun = Util.getMeasuringTimeMs();
        if (sound == null || samples <= 0) return;
        tone = new Tone(sound, Math.round(position * Reel.RATE), samples, loudness);
        speaker.play(tone);
    }

    void pause() {
        playing = false;
        silence();
    }

    void silence() {
        if (tone == null) return;
        tone.done = true;
        speaker.stop(tone);
        tone = null;
    }

    /** Moves on by the time that has passed, up to the end. */
    void go(double end) {
        if (!playing) return;
        long now = Util.getMeasuringTimeMs();
        // It waits for its sound, so both start at once.
        if (counted == 0 && tone != null && tone.began == 0 && now - begun < PATIENCE) return;
        if (counted == 0) counted = tone != null && tone.began > 0 ? Math.max(begun, tone.began) : now;
        position = Math.min(end, position + (now - counted) / 1000.0);
        counted = now;
        if (position >= end - 0.001) pause();
    }
}
