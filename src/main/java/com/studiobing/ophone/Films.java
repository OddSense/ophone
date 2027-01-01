package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Records what the phone shows, or what its camera sees. Both go on while the player plays, as long as the phone is out. */
final class Films {
    /** The camera's videos are as high as they are on an iPhone. A recording of the screen has the shape of the glass. */
    static final int WIDTH = 640, HEIGHT = 1136;
    private static final int RATE = 30, COUNTDOWN = 3000;

    /** What the camera makes. */
    enum Kind { VIDEO, LAPSE, SLOW }
    /** How often it's noticed who's in a video, in milliseconds. */
    private static final int LOOKS = 400;
    /**
     * In a time-lapse, one of so many pictures is kept, so a minute goes by in four seconds. After so many it's one of twice as many, again and again, so
     * it's never much longer than half a minute, however long it was filmed.
     */
    static final int LAPSE = 15, LONGEST = 1200;

    /** One that's being made. */
    private final class Shot {
        final FilmRecorder recorder;
        final long since = Util.getMeasuringTimeMs();
        final Hearing.@Nullable Take sound;
        final @Nullable Speech speech;
        final Kind kind;
        final int rate;
        final Facts.Fact fact;
        private int lapse, taken;

        /** @param rate how many pictures a second, if the game shows that many */
        Shot(int width, int height, Kind kind, int rate, Facts.Fact fact, @Nullable Boolean voice) throws IOException {
            this.kind = kind;
            this.rate = rate;
            lapse = kind == Kind.LAPSE ? LAPSE : 1;
            recorder = new FilmRecorder(phone.photos.fresh(".mov"), width, height, (double) rate / lapse);
            this.fact = fact;
            fact.lapse = kind == Kind.LAPSE;
            // Nobody could understand anything at that speed.
            sound = lapse > 1 ? null : ears.listen(since);
            speech = lapse > 1 || !Boolean.TRUE.equals(voice) ? null : speech(since);
            if (speech != null) sound.speech = speech;
        }

        void frame(Consumer<Canvas> drawing) {
            long time = Util.getMeasuringTimeMs();
            if (!recorder.due(time - since)) return;
            recorder.easel.draw(drawing);
            recorder.take((int) ((time - since) / lapse));
            if (kind != Kind.LAPSE || ++taken < LONGEST) return;
            recorder.thin();
            lapse *= 2;
            taken = (taken + 1) / 2;
        }

        private long looked;

        /** Whoever comes into it on the way is in it too. */
        void look(Viewfinder finder) {
            long now = Util.getMeasuringTimeMs();
            if (now - looked < LOOKS || fact.seen.size() >= Bit.Tag.MOST) return;
            looked = now;
            for (Bit.Tag one : finder.players((float) WIDTH / HEIGHT)) {
                if (fact.seen.size() < Bit.Tag.MOST && fact.seen.stream().noneMatch(other -> other.player().equals(one.player()))) fact.seen.add(one.at(-1, -1));
            }
        }

        void end(Consumer<@Nullable Path> done) {
            if (sound != null) sound.end();
            if (speech != null) speech.end();
            int length = (int) ((Util.getMeasuringTimeMs() - since) / lapse);
            recorder.finish(length, sound, file -> {
                if (speech != null) speech.close();
                // As slow as there were pictures for, and not as slow as somebody wanted it.
                if (kind == Kind.SLOW) fact.slow = Slow.of(recorder.frames(), length, rate);
                if (file == null) done.accept(null);
                else phone.photos.add(file, fact, done::accept);
            });
        }
    }

    private final Phone phone;
    final Hearing ears = new Hearing();
    /** Tests bring their own. */
    Microphone microphone = new ComputerMicrophone();
    /** What Clips needs: how loud everything is over time, and what makes a video out of a project. */
    final Peaks peaks = new Peaks();
    final Exporter exporter;
    private @Nullable Shot screen, camera;
    /** When a recording of the screen will start, or 0. */
    private long starts;
    /** How many are still being put together. */
    private int saving;

    Films(Phone phone) {
        this.phone = phone;
        exporter = new Exporter(phone);
    }

    // ---------------------------------------------------------------- the player's voice

    /** A video without it is better than none. */
    private @Nullable Speech speech(long since) {
        try {
            return new Speech(microphone, Util::getMeasuringTimeMs, since);
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't keep a voice: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    /** Whether the microphone is open for a video. */
    boolean hears() {
        return screen != null && screen.speech != null || camera != null && camera.speech != null;
    }

    /** The phone has just shown that. */
    void seen() {
        if (screen != null && screen.speech != null) screen.speech.seen();
        if (camera != null && camera.speech != null) camera.speech.seen();
    }

    /** Whether the camera should hear the player, but can't. */
    boolean silent() {
        return camera != null && camera.speech != null && camera.speech.silent();
    }

    // ---------------------------------------------------------------- the phone's own screen

    /** Whether the phone's own screen is being recorded. */
    boolean records() {
        return screen != null;
    }

    private static boolean wide() {
        return Canvas.WIDTH > 200;
    }

    int seconds() {
        return screen == null ? 0 : (int) ((Util.getMeasuringTimeMs() - screen.since) / 1000);
    }

    /** Three, two, one, or 0 when it isn't about to start. */
    int counting() {
        return starts == 0 ? 0 : Math.clamp((starts - Util.getMeasuringTimeMs() + 999) / 1000, 1, 3);
    }

    /** The button for it: counts down first, so there's time to get everything ready. */
    void toggle() {
        if (starts != 0) starts = 0;
        else if (records()) record(false);
        else phone.voice(true, () -> starts = Util.getMeasuringTimeMs() + COUNTDOWN);
    }

    void record(boolean on) {
        starts = 0;
        if (on == records()) return;
        if (on) {
            try {
                Facts.Fact fact = Facts.here(false, 1);
                fact.screen = true;
                screen = new Shot(wide() ? 1312 : Canvas.WIDTH * 8, wide() ? 928 : Canvas.HEIGHT * 8, Kind.VIDEO, RATE, fact, phone.look().voiceOnScreen);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't start to record", e);
            }
            return;
        }
        Shot done = screen;
        screen = null;
        saving++;
        done.end(file -> {
            saving--;
            if (file != null) phone.notices.post(App.PHOTOS, "recording", Canvas.say("control.record"), Canvas.say("recording_saved"), () -> phone.photo(file));
        });
    }

    // ---------------------------------------------------------------- the camera

    boolean filming() {
        return camera != null;
    }

    /** How long it's been filming, in milliseconds. */
    int filmed() {
        return camera == null ? 0 : (int) (Util.getMeasuringTimeMs() - camera.since);
    }

    boolean saving() {
        return saving > 0;
    }

    void film(boolean selfie, float zoom, Kind kind) {
        if (camera != null) return;
        try {
            camera = new Shot(WIDTH, HEIGHT, kind, kind == Kind.SLOW ? phone.look().slowRate : RATE, Facts.here(selfie, zoom), phone.look().voiceInVideos);
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't start to film", e);
        }
    }

    /** What the camera sees now, if it's time for that. */
    void see(Viewfinder finder) {
        if (camera == null) return;
        camera.frame(c -> finder.draw(c, Canvas.X, Canvas.Y, Canvas.WIDTH, Easel.high(WIDTH, HEIGHT)));
        camera.look(finder);
    }

    void cut() {
        if (camera == null) return;
        Shot done = camera;
        camera = null;
        saving++;
        done.end(file -> saving--);
    }

    // ---------------------------------------------------------------- all the time

    void tick() {
        ears.tick();
        exporter.tick();
        if (starts != 0 && Util.getMeasuringTimeMs() >= starts) record(true);
        // Nothing's on it then, and nobody's holding it.
        if (!phone.out() || phone.battery.dead()) {
            starts = 0;
            record(false);
            cut();
        }
        if (screen != null && screen.recorder.broken()) record(false);
        if (camera != null && camera.recorder.broken()) cut();
    }

    /** After the phone has been drawn. */
    void drawn() {
        if (screen != null) screen.frame(phone::glass);
        exporter.step();
    }
}
