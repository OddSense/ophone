package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/** What's where the text field is in a conversation while somebody talks instead: how it goes, and then all of it to listen to before it's sent. */
final class VoiceBar {
    private static final float HIGH = 11, LEFT = Canvas.X + 16, WAVE = 5.6F, WIDE = 0.62F, STEP = 1.12F;
    /** How far a second goes. Two moments that are measured are one line. */
    private static final float SECOND = Levels.RATE / 2F * STEP;
    private final Phone phone;
    private final Draft draft;
    /** How long it is, without the small steps in which it comes in. */
    private double flows;

    VoiceBar(Phone phone, Draft draft) {
        this.phone = phone;
        this.draft = draft;
    }

    boolean on() {
        return draft.records || draft.voice != null;
    }

    /** Asks for the microphone if it has to, and begins. */
    void begin() {
        if (on()) return;
        phone.speaks(App.MESSAGES, () -> {
            flows = 0;
            phone.voices.record(Packed.NOTE, take -> {
                draft.records = false;
                draft.voice = take;
            });
            draft.records = phone.voices.recorder.on();
        }, () -> {
        });
    }

    /** It's kept until it's sent or thrown away. */
    void stop() {
        if (draft.records) phone.voices.stop();
    }

    void drop() {
        if (draft.records) phone.voices.drop();
        draft.records = false;
        if (draft.voice != null) phone.voices.delete(draft.voice.file());
        draft.voice = null;
    }

    /** Leaving the conversation. What has been said until now is still there afterwards. */
    void rest() {
        stop();
        if (draft.voice != null && phone.voices.has(draft.voice.file())) phone.voices.unload();
    }

    void draw(Canvas c, float bottom, float seconds, boolean green, Runnable send) {
        float top = bottom - HIGH, middle = top + HIGH / 2, right = Canvas.RIGHT - 3, last = right - HIGH / 2;
        c.glassMark(Canvas.Mark.CROSS, Canvas.X + 3 + HIGH / 2, middle, HIGH, this::drop);
        c.glass(LEFT, top, right - LEFT, HIGH, HIGH / 2, Canvas.bar(false));
        Levels levels = draft.records ? phone.voices.hears() : null;
        Voices.Take take = draft.voice;
        if (levels != null) {
            phone.voices.recorder.seen();
            double now = phone.voices.seconds();
            flows += seconds;
            flows += (now - flows) * Math.min(1, seconds * 6);
            String length = CallsPage.length((int) flows);
            float room = c.boldWidth(length) * 0.38F, end = last - 6.4F - room - 2;
            wave(c, levels, LEFT + 4, end, middle);
            c.bold(length, end + 2, middle - 1.3F, 0.38F, Canvas.RED);
            boolean lit = c.lit(c.spot(last - 5.5F, top, HIGH, HIGH, this::stop));
            c.disc(last, middle, 4.2F, lit ? Canvas.mix(Canvas.RED, Canvas.WHITE, 0.2F) : Canvas.RED);
            c.box(last - 1.5F, middle - 1.5F, 3, 3, 0.6F, Canvas.WHITE);
            if (phone.voices.silent()) c.centered(Canvas.say("no_microphone_sound"), Canvas.MIDDLE, top - 4.4F, 0.36F, Canvas.ORANGE);
        } else if (take != null) {
            boolean plays = phone.voices.plays(take.file()), loaded = phone.voices.has(take.file());
            double at = phone.voices.at(take.file());
            boolean over = c.lit(c.spot(LEFT, top, 10.5F, HIGH, () -> phone.voices.toggle(take.file(), null)));
            c.mark(plays ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, LEFT + 3, middle - 2.8F, 5.6F, over ? Canvas.SOFT : Canvas.INK);
            String length = CallsPage.length((int) Math.round(loaded && at > 0 ? at : take.seconds()));
            float room = c.width("0:00") * 0.38F, end = last - 6.4F - room - 2;
            MemoWave.whole(c, second -> Packed.wave(take.waves(), second / take.seconds()), take.seconds(), at, LEFT + 10.6F, middle - WAVE / 2, end - LEFT - 10.6F, WAVE, Canvas.INK, loaded ? Canvas.FAINT : Canvas.SOFT);
            c.text(length, end + 2, middle - 1.3F, 0.38F, Canvas.SOFT);
            boolean lit = c.lit(c.spot(last - 5.5F, top, HIGH, HIGH, send));
            int color = green ? Canvas.GREEN : Canvas.BLUE;
            c.disc(last, middle, 4.2F, lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
            c.mark(Canvas.Mark.SEND, last - 3.9F, middle - 3.9F, 7.8F, Canvas.WHITE);
        }
    }

    /** The last seconds, which move to the left. */
    private void wave(Canvas c, Levels levels, float from, float to, float middle) {
        wave(c, levels, flows, from, to, middle, WAVE, Canvas.RED);
    }

    static void wave(Canvas c, Levels levels, double now, float from, float to, float middle, float most, int color) {
        c.sides(from, to);
        for (int i = (int) (now * SECOND / STEP); i >= 0; i--) {
            float x = to - WIDE - (float) (now * SECOND - i * STEP);
            if (x + WIDE < from) break;
            float high = Math.max(WIDE, most * Math.max(levels.at(i * 2), levels.at(i * 2 + 1)));
            c.box(x, middle - high / 2, WIDE, high, WIDE / 2, color);
        }
        c.sides(Canvas.X, Canvas.RIGHT);
    }

    /** A button for how fast it's played, with the number on it. */
    static void speed(Canvas c, TapePlayer player, float middle, float y, int color, int ink) {
        float wide = 9.4F, high = 5.6F;
        String times = MemosPage.times(player.speed());
        boolean lit = c.lit(c.spot(middle - wide / 2 - 1, y - high / 2 - 2, wide + 2, high + 4, () -> player.speed(player.speed() >= 2 ? 1 : player.speed() >= 1.5F ? 2 : 1.5F)));
        c.box(middle - wide / 2, y - high / 2, wide, high, high / 2, lit ? Canvas.mix(color, Canvas.INK, 0.12F) : color);
        c.boldCentered(times, middle, y - 1.2F, 0.35F, ink);
    }
}
