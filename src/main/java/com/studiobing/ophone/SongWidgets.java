package com.studiobing.ophone;

import net.minecraft.util.Util;

import java.util.List;

/** The widgets of everything that plays music. */
final class SongWidgets {
    /** The wood of the jukebox, from its icon. */
    private static final int WOOD = 0xFF8A5836, LOW = 0xFF4A2A18;

    private SongWidgets() {
    }

    // ---------------------------------------------------------------- the jukebox

    /** The disc that's on, or was last, and then others to put on. */
    static void jukebox(Canvas c, Phone phone, Layout.Size size, float x, float y, float wide, float high) {
        Music music = phone.music;
        List<Music.Album> recent = music.recent().isEmpty() ? music.albums() : music.recent();
        Music.Song song = music.song();
        c.fade(x, y, wide, high, Widgets.ROUND, WOOD, LOW);
        c.rim(x, y, wide, high, Widgets.ROUND, 0.6F);
        if (song == null && recent.isEmpty()) return;
        boolean plays = music.playing(), small = size == Layout.Size.SMALL;
        Jukebox.Vinyl look = song != null ? Jukebox.of(song) : Jukebox.of(recent.getFirst());
        String title = song != null ? song.title() : recent.getFirst().title(), artist = song != null ? song.artist() : recent.getFirst().artist();
        // Once around takes as long as in the app.
        float turn = plays ? Util.getMeasuringTimeMs() % 2500 / 2500F : 0, radius = 6.9F, middleX = x + 10, middleY = y + 10;
        if (plays) c.glow(middleX, middleY, radius * 1.5F, 0x59000000 | look.light() & 0xFFFFFF);
        Jukebox.disc(c, look, middleX, middleY, radius, turn);
        float left = small ? x + 3.2F : x + 20, room = small ? wide - 6.4F : wide - 20 - 11, top = small ? y + 18.4F : y + 5;
        if (!small) {
            c.bold(Canvas.say(plays ? "widget.playing" : "recently_played").toUpperCase(java.util.Locale.ROOT), left, top - 0.4F, 0.22F, Jukebox.FADED);
            top += 3;
        }
        float fits = Within.of(room / Math.max(1, c.boldWidth(title)), 0.28F, small ? 0.34F : 0.4F);
        c.bold(c.boldFit(title, fits, room + 0.1F), left, top, fits, Jukebox.CREAM);
        c.text(c.fit(artist, 0.3F, room), left, top + (small ? 4 : 4.4F), 0.3F, Jukebox.FADED);
        float button = small ? 3.7F : 4.2F, buttonX = x + wide - button - 2.8F, buttonY = small ? y + 7 : y + 10;
        c.disc(buttonX, buttonY, button, 0x40FFF1D8);
        c.mark(plays ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, buttonX - button * 0.62F, buttonY - button * 0.62F, button * 1.24F, Jukebox.CREAM);
        c.spot(buttonX - button - 1.5F, buttonY - button - 1.5F, 2 * button + 3, 2 * button + 3, () -> {
            if (music.song() != null) music.toggle();
            else music.play(recent.getFirst().songs(), 0);
        });
        if (small) return;
        boolean large = size == Layout.Size.LARGE;
        int across = large ? 4 : 5, rows = large ? 2 : 1;
        float step = (wide - 4) / across, each = large ? 20.5F : 9, disc = large ? 5.9F : 3.7F, from = large ? y + 22.6F : y + high - 2.6F - 2 * disc;
        List<Music.Album> others = new java.util.ArrayList<>(recent);
        for (Music.Album one : music.albums()) if (!others.contains(one)) others.add(one);
        for (int i = 0; i < Math.min(across * rows, others.size()); i++) {
            Music.Album one = others.get(i);
            float at = x + 2 + step * (i % across + 0.5F), line = from + each * (i / across);
            Jukebox.disc(c, Jukebox.of(one), at, line + disc, disc, 0);
            if (large) c.centered(c.fit(one.title(), 0.28F, step - 1), at, line + 2 * disc + 1.6F, 0.28F, Jukebox.CREAM);
            c.spot(at - step / 2, line, step, each, () -> music.play(one.songs(), 0));
        }
    }

    // ---------------------------------------------------------------- the music sites

    /** What one of them is playing. They only say so while they're open or playing. */
    static void site(Canvas c, Phone phone, App app, boolean small, float x, float y, float wide, float high) {
        Player player = phone.player();
        boolean on = player.app() == app && player.title() != null;
        int[] colors = StorePage.colors(app);
        int above = on && player.color() != Canvas.WHITE ? Canvas.mix(player.color(), Canvas.BLACK, 0.25F) : colors[0], below = Canvas.mix(on && player.color() != Canvas.WHITE ? player.color() : colors[1], Canvas.BLACK, 0.55F);
        c.fade(x, y, wide, high, Widgets.ROUND, above, below);
        c.rim(x, y, wide, high, Widgets.ROUND, 0.6F);
        float cover = small ? 13 : high - 6.4F;
        if (on) player.cover(c, x + 3.2F, y + 3.2F, cover, 1.8F);
        else {
            c.box(x + 3.2F, y + 3.2F, cover, cover, 1.8F, 0x33FFFFFF);
            c.mark(Canvas.Mark.NOTE, x + 3.2F + cover / 2 - 3, y + 3.2F + cover / 2 - 3, 6, 0xB3FFFFFF);
        }
        c.icon(app, x + wide - 8.4F, y + 3.2F, 5.2F);
        float left = small ? x + 3.2F : x + cover + 6.4F, room = x + wide - 3.2F - left, top = small ? y + 18.6F : y + 9.4F;
        c.bold(c.boldFit(on ? player.title() : Canvas.say("not_playing"), small ? 0.34F : 0.42F, room), left, top, small ? 0.34F : 0.42F, Canvas.WHITE);
        c.text(c.fit(on ? player.artist() : app.title(), 0.31F, room), left, top + (small ? 4 : 4.8F), 0.31F, 0xCCFFFFFF);
        if (small || !on) return;
        // The same three as everywhere else.
        float middle = (left + x + wide - 3.2F) / 2, line = y + high - 6.4F;
        button(c, Canvas.Mark.REWIND, middle - 11, line, 2.6F, player.rewinds(), player::rewind);
        button(c, player.playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, middle, line, 3.4F, true, player::toggle);
        button(c, Canvas.Mark.SKIP, middle + 11, line, 2.6F, player.skips(), player::skip);
    }

    private static void button(Canvas c, Canvas.Mark mark, float x, float y, float half, boolean can, Runnable action) {
        c.mark(mark, x - half, y - half, half * 2, can ? Canvas.WHITE : 0x59FFFFFF);
        if (can) c.spot(x - 5, y - 5, 10, 10, action);
    }
}
