package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;

/**
 * A Live Photo that somebody looks at. While it's held, it goes from the photo over into what happened around it, a little closer and softer on the way, and
 * back again after that. Somebody who swipes to it sees the last moment before it. One that never stops just goes on.
 */
final class LivePhoto implements AutoCloseable {
    /** How long before the photo it starts when somebody swipes to it, in seconds. */
    private static final double GLIMPSE = 0.75;
    private static final float CLOSER = 0.045F;
    private final Phone phone;
    private final Film film;
    private final Motion how;
    private final double still;
    /** How much of the film shows instead of the photo. */
    private float much;
    private boolean plays, glimpse, ready;

    /** @param still when the photo itself was, in seconds */
    LivePhoto(Phone phone, Path file, Motion how, double still) throws IOException {
        this.phone = phone;
        film = new Film(file, phone.music.speaker, phone.settings::volume);
        this.how = how;
        this.still = still;
        if (!how.rolls()) return;
        film.muted = true;
        film.play();
    }

    /** Whether the finger makes it play. */
    boolean holds() {
        return !how.rolls();
    }

    boolean plays() {
        return plays;
    }

    /** All of it from its start, with its sound. */
    void play() {
        if (!holds()) return;
        glimpse = false;
        plays = true;
        // It would wait for a sound that nobody hears.
        film.muted = phone.settings.volume() <= 0;
        film.hold(0);
        film.play();
    }

    /** What was right before the photo, without a sound. */
    void glimpse() {
        if (!holds()) return;
        plays = glimpse = true;
        film.muted = true;
        film.hold(Math.max(0, still - GLIMPSE));
        film.play();
        much = 1;
    }

    /** Back to the photo. */
    void let() {
        plays = false;
        film.pause();
    }

    void pause() {
        let();
    }

    /** Whether nothing of the photo itself shows. */
    boolean covers() {
        return ready && much >= 1;
    }

    /** On top of the photo. @param soft the same photo with few pixels, or null */
    void draw(Canvas c, float[] at, float seconds, Photos.@Nullable Shown soft) {
        if (how.rolls()) {
            if (film.over()) {
                film.hold(0);
                film.play();
            }
            GpuTextureView view = film.view();
            if (view != null) c.image(view, FilterMode.LINEAR, at[0], at[1], at[2], at[3], 0, 0, 0, 1, 1);
            return;
        }
        if (plays && (film.over() || glimpse && film.position() >= still - 0.02)) let();
        // Out of focus and back takes a moment, and a glimpse ends where the photo begins.
        much = Phone.toward(much, plays ? 1 : 0, seconds * (plays ? 11 : 8));
        if (much > 0.985F && plays) much = 1;
        if (much < 0.01F) {
            much = 0;
            ready = false;
            return;
        }
        GpuTextureView view = film.view();
        float in = CLOSER * much / 2;
        ready = view != null;
        // The small photo is all that's seen halfway, so nobody is there twice.
        boolean blurs = soft != null && !glimpse;
        float there = blurs ? Within.of((much - 0.25F) * 4, 0, 1) : much, blur = !blurs ? 0 : much < 0.4F ? much / 0.4F : (1 - much) / 0.6F;
        if (view != null) c.image(view, FilterMode.LINEAR, at[0], at[1], at[2], at[3], 0, in, in, 1 - in, 1 - in, Math.round(255 * there) << 24 | 0xFFFFFF);
        if (blur > 0.02F) PhotosPage.closer(c, soft, at, in, Math.round(255 * Math.min(1, blur * 1.2F)) << 24 | 0xFFFFFF);
    }

    @Override
    public void close() {
        film.close();
    }
}
