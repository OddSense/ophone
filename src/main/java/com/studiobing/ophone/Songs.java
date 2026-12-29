package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/** The phone's songs to choose one from for a video. A tap plays it to find out, and that isn't what the music app is playing. */
final class Songs {
    private static final float ROW = 12.4F;
    private final Phone phone;
    final Page.Scroll scroll = new Page.Scroll();
    private @Nullable List<Music.Song> all;
    private Music.@Nullable Song heard;
    private @Nullable Tone tone;
    private Mixer.@Nullable Tape tape;

    Songs(Phone phone) {
        this.phone = phone;
    }

    void quiet() {
        heard = null;
        if (tone == null) return;
        tone.done = true;
        phone.music.speaker.stop(tone);
        tone = null;
        Mixer.Tape done = tape;
        tape = null;
        if (done != null) Thread.startVirtualThread(() -> shut(done));
    }

    private static void shut(Mixer.Tape tape) {
        synchronized (tape) {
            try {
                tape.close();
            } catch (IOException e) {
                OPhone.LOG.debug("oPhone couldn't close a song", e);
            }
        }
    }

    private void hear(Music.Song song) {
        boolean same = song.equals(heard);
        quiet();
        if (same) return;
        phone.music.pause();
        heard = song;
        Mixer.Tape from = tape = new Mixer.Tape(phone.music.speaker::open, Mixer.song(song.path()));
        tone = new Tone((at, to, count) -> {
            float[] mix = new float[count * 2];
            synchronized (from) {
                from.add(mix, 0, count, at / (double) Reel.RATE, 1, 1);
            }
            for (int i = 0; i < mix.length; i++) to[i] = (short) Math.round(32767 * Hearing.soft(mix[i]));
        }, 0, Math.round(song.seconds() * Reel.RATE), phone.settings::volume);
        phone.music.speaker.play(tone);
    }

    void draw(Canvas c, float top, float seconds, Consumer<Music.Song> add, Runnable video) {
        if (all == null) all = phone.music.songs();
        float bottom = Canvas.BOTTOM;
        scroll.fit((all.size() + 1) * ROW + 10, bottom - top);
        c.clip(top, bottom);
        float y = top - scroll.at;
        if (y + ROW > top) {
            boolean lit = c.lit(c.spot(Canvas.X, Math.max(top, y), Canvas.WIDTH, y + ROW - Math.max(top, y), video));
            if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, ROW, 0xFF2C2C2E);
            c.box(Canvas.X + 5, y + 1.6F, 9.2F, 9.2F, 2, Cutting.ACCENT);
            c.mark(Canvas.Mark.WAVEFORM, Canvas.X + 6.8F, y + 3.4F, 5.6F, Canvas.WHITE);
            c.text(Canvas.say("clips.video_sound"), Canvas.X + 18, y + ROW / 2 - 3.5F * 0.44F, 0.44F, Canvas.WHITE);
            c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - 9, y + ROW / 2 - 2, 4, 0xFF6E6E73);
        }
        for (int i = 0; i < all.size(); i++) {
            float at = y + (i + 1) * ROW;
            if (at > bottom || at + ROW < top) continue;
            Music.Song song = all.get(i);
            boolean on = song.equals(heard);
            float from = Math.max(top, at), high = at + ROW - from;
            boolean lit = c.lit(c.spot(Canvas.X, from, Canvas.WIDTH - 15, high, () -> hear(song)));
            if (lit) c.rect(Canvas.X, at, Canvas.WIDTH, ROW, 0xFF2C2C2E);
            c.rect(Canvas.X + 18, at - 0.12F, Canvas.WIDTH - 18, 0.24F, 0xFF38383B);
            c.picture(song.album().cover(), Canvas.X + 5, at + 1.6F, 9.2F, 9.2F, 1.6F);
            if (on) {
                c.box(Canvas.X + 5, at + 1.6F, 9.2F, 9.2F, 1.6F, 0x80000000);
                c.mark(Canvas.Mark.PAUSE, Canvas.X + 7.2F, at + 3.8F, 4.8F, Canvas.WHITE);
            }
            c.text(c.fit(song.title(), 0.44F, 36), Canvas.X + 18, at + 2.4F, 0.44F, on ? Cutting.ACCENT : Canvas.WHITE);
            c.text(c.fit(song.artist(), 0.33F, 30) + "  " + Grid.time(song.seconds(), false), Canvas.X + 18, at + 7.4F, 0.33F, 0xFF8E8E93);
            boolean plus = c.lit(c.spot(Canvas.RIGHT - 15, from, 15, high, () -> add.accept(song)));
            c.disc(Canvas.RIGHT - 8, at + ROW / 2, 3.6F, plus ? 0xFFFF6482 : 0xFF343438);
            c.mark(Canvas.Mark.PLUS, Canvas.RIGHT - 8 - 2, at + ROW / 2 - 2, 4, Canvas.WHITE);
        }
        c.clip();
    }
}
