package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/** Plays one recording at a time: from any place, and slower or faster. */
final class TapePlayer {
    static final float SLOWEST = 0.5F, FASTEST = 2;
    static final double JUMP = 15;
    private final Phone phone;
    private @Nullable Tape tape;
    private @Nullable TapeSound sound;
    private boolean playing;
    private double at;
    private float speed = 1, loudness = 1;
    /** Until when the place has been counted, or 0 before anything could be heard. */
    private long counted;
    /** How often the sound was gone in the middle of it. */
    private int lost;

    TapePlayer(Phone phone) {
        this.phone = phone;
    }

    /** Puts another one in, or none. The same one that's been changed stays where it was, as far as that's still there. */
    void load(@Nullable Tape next) {
        if (tape == next) return;
        pause();
        at = tape != null && next != null && tape.file.equals(next.file) ? Math.min(at, next.seconds()) : 0;
        tape = next;
    }

    @Nullable Tape tape() {
        return tape;
    }

    boolean playing() {
        return playing;
    }

    float speed() {
        return speed;
    }

    /** Where it is, in seconds, also between two ticks. */
    double at() {
        if (tape == null) return 0;
        double since = playing && counted != 0 ? (Util.getMeasuringTimeMs() - counted) / 1000.0 * speed : 0;
        return Math.clamp(at + since, 0, tape.seconds());
    }

    void toggle() {
        if (playing) pause();
        else play();
    }

    void play() {
        if (tape == null || playing) return;
        if (at > tape.seconds() - 0.05) at = 0;
        phone.music.pause();
        if (phone.web.loud()) phone.web.hush();
        lost = 0;
        open();
    }

    private void open() {
        end();
        playing = true;
        counted = 0;
        sound = new TapeSound(tape, at, speed, () -> loudness);
        phone.music.speaker.play(sound);
    }

    void pause() {
        if (!playing) return;
        at = at();
        playing = false;
        end();
    }

    private void end() {
        if (sound == null) return;
        sound.done = true;
        phone.music.speaker.stop(sound);
        sound = null;
    }

    void seek(double seconds) {
        if (tape == null) return;
        at = Math.clamp(seconds, 0, tape.seconds());
        if (playing) open();
    }

    void speed(float speed) {
        if (this.speed == speed) return;
        at = at();
        this.speed = speed;
        if (playing) open();
    }

    /**
     * Twenty times a second, also with the phone away.
     *
     * @param hush whether something else may be heard now, like a call or a song
     */
    void tick(boolean hush, float loudness) {
        this.loudness = loudness;
        if (!playing) return;
        TapeSound now = sound;
        if (hush || now == null || now.failed) {
            pause();
            return;
        }
        if (!now.started) return;
        long time = Util.getMeasuringTimeMs();
        if (counted != 0) at += (time - counted) / 1000.0 * speed;
        counted = time;
        if (at >= tape.seconds()) {
            // It starts over the next time.
            playing = false;
            at = 0;
            end();
        } else if (now.age > 20 && !phone.music.speaker.plays(now) && at < tape.seconds() - 1) {
            // Something else stopped all sounds, like loading other resource packs.
            if (lost++ < 3) open();
            else pause();
        }
    }
}
