package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.DoubleSupplier;

/** A video that somebody watches: where it is, whether it's playing, and its sound at the same time. Only used on the game's own thread. */
final class Film implements AutoCloseable {
    private final Reel reel;
    private final Strip strip;
    private final Playhead head;
    private boolean held, still;
    boolean muted;

    /** Reading the list of what's in it takes a moment, but not one that anybody could notice. */
    Film(Path file, Music.Speaker speaker, DoubleSupplier loudness) throws IOException {
        reel = Reel.open(file);
        strip = new Strip(reel);
        head = new Playhead(speaker, loudness);
    }

    int width() {
        return reel.width;
    }

    int height() {
        return reel.height;
    }

    double seconds() {
        return reel.seconds();
    }

    double position() {
        return head.position;
    }

    boolean playing() {
        return head.playing() || held && still;
    }

    boolean over() {
        return head.position >= seconds() - 0.001;
    }

    void play() {
        if (over()) head.position = 0;
        held = false;
        begin();
    }

    private void begin() {
        head.play(muted ? null : reel::sound, reel.samples);
    }

    void pause() {
        held = false;
        head.pause();
    }

    void toggle() {
        if (playing()) pause();
        else play();
    }

    void mute(boolean on) {
        muted = on;
        if (head.playing()) begin();
    }

    /** The finger is on the line below it, and it stays wherever that is. */
    void hold(double seconds) {
        if (!held) {
            held = true;
            still = head.playing();
            head.pause();
        }
        head.position = Math.clamp(seconds, 0, seconds());
    }

    void let() {
        if (!held) return;
        held = false;
        if (still && !over()) begin();
    }

    /** Goes on, and gives the picture that belongs to where it is now. */
    @Nullable GpuTextureView view() {
        head.go(seconds());
        strip.show(reel.at(head.position), head.playing() ? Strip.AHEAD : 0);
        return strip.view();
    }

    @Override
    public void close() {
        pause();
        strip.close();
    }
}
