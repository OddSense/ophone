package com.studiobing.ophone;

import com.studiobing.ophone.Music.Album;
import com.studiobing.ophone.Music.Song;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** The songs in their albums, and the one that's playing on a page of its own that comes up from below. */
final class MusicPage extends Page {
    static final int PINK = 0xFFFF375F;
    private static final float SIDE = 4, COVER = (Canvas.WIDTH - 2 * SIDE - 2) / 2F, GRID = COVER + 12, ROW = 12;
    /** The bar with the parts of the app, and the song above it. */
    private static final float BAR = Canvas.BOTTOM - 16.5F, HIGH = 12, MINI = BAR - HIGH - 1.5F;
    /** On the page of the song: how far it is, the buttons, and how loud it is. */
    private static final float FAR = 106, KEYS = 117, LOUD = 137, LINE = Canvas.WIDTH - 2 * SIDE - 2, LEFT = Canvas.X + SIDE + 1;
    private static final float LIST_FROM = 47, LIST_TO = 100, NEXT = 11;

    private enum Tab { HOME, LIBRARY, SEARCH }

    private enum Kind { SONGS, ARTISTS, LOVED, ALBUM, ARTIST }

    private enum Grab { NOTHING, FAR, LOUD }

    /** Somewhere deeper in the app, and how far the list before it was. */
    private record Place(Kind kind, @Nullable Album album, String artist, float before) {
    }

    private Tab tab = Tab.HOME;
    private final List<Place> deep = new ArrayList<>();
    private final Field search = new Field(40);
    private boolean full, lists;
    private final Pull pull = new Pull();
    private final Scroll next = new Scroll();
    private Grab grab = Grab.NOTHING;
    private double wanted;
    /** The cover is larger while it plays. */
    private float large = 1;
    private long drawn;

    MusicPage(Phone phone) {
        super(phone, App.MUSIC);
        search.accent = PINK;
    }

    /** The page of a song is dark, whatever's below it. */
    @Override
    boolean pale() {
        return super.pale() && pull.part < 0.5F;
    }

    // ---------------------------------------------------------------- getting around

    /** Right to the song that's playing. */
    void show() {
        if (phone.music.song() == null) return;
        full = true;
        pull.to(1);
    }

    private void go(Kind kind, @Nullable Album album, String artist) {
        deep.add(new Place(kind, album, artist, scroll.at));
        scroll.at = 0;
        search.focused = false;
    }

    private void to(Tab other) {
        search.focused = other == Tab.SEARCH && (tab == Tab.SEARCH && deep.isEmpty());
        tab = other;
        deep.clear();
        scroll.at = 0;
    }

    @Override
    boolean back() {
        if (full) full = false;
        else if (!deep.isEmpty()) {
            // The list knows how long it is once it's drawn, and until then it may be anywhere.
            scroll.most = Float.MAX_VALUE;
            scroll.at = deep.removeLast().before;
        } else if (tab == Tab.SEARCH && (search.focused || !search.text.isEmpty())) {
            search.set("", false);
            search.focused = false;
        } else return false;
        return true;
    }

    @Override
    void closed() {
        search.focused = false;
        grab = Grab.NOTHING;
    }

    @Override
    boolean typing() {
        return search.focused && !full && tab == Tab.SEARCH && deep.isEmpty();
    }

    @Override
    void type(String text) {
        search.type(text);
        scroll.at = 0;
    }

    @Override
    boolean key(KeyInput input) {
        if (!typing()) return false;
        if (input.isEnter()) search.focused = false;
        else search.key(input);
        return true;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        return full && pull.part > 0.99F && !pull.held && (Math.abs(at.y - FAR) < 4 || Math.abs(at.y - LOUD) < 4);
    }

    @Override
    void down(Vector2f at) {
        grab = Math.abs(at.y - FAR) < 4 ? Grab.FAR : Grab.LOUD;
        drag(at);
    }

    @Override
    void drag(Vector2f at) {
        float part = Math.clamp((at.x - LEFT) / LINE, 0, 1);
        if (grab == Grab.FAR) wanted = part;
        if (grab != Grab.LOUD) return;
        phone.settings.volume((at.x - LEFT - 7) / (LINE - 14));
    }

    @Override
    void up(Vector2f at) {
        Song song = phone.music.song();
        if (grab == Grab.FAR && song != null) phone.music.seek(wanted * song.seconds());
        grab = Grab.NOTHING;
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        boolean list = lists && from.y >= LIST_FROM && from.y < LIST_TO && next.at > 0;
        if (phone.music.song() == null || (full ? down < 0 || list : down > 0 || from.y < MINI || from.y >= MINI + HIGH)) return null;
        return Page.sheet(pull, Canvas.HEIGHT, open -> full = open);
    }

    @Override
    void slide(float by) {
        if (!full) scroll.by(by);
        else if (lists) next.by(by);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        drawn = now;
        Song song = phone.music.song();
        if (song == null) full = false;
        pull.go(full, seconds * 13);
        c.accent = PINK;
        c.back();
        if (pull.part < 1) {
            view(c);
            bars(c, song);
        }
        if (pull.part == 0 || song == null) return;
        c.cover();
        c.lower((1 - pull.part) * Canvas.HEIGHT, () -> song(c, song, seconds));
        // Nothing of it can be pressed where it isn't yet.
        if (pull.part < 1) c.cover();
    }

    private void view(Canvas c) {
        if (!deep.isEmpty()) {
            Place place = deep.getLast();
            c.clip(Canvas.LIST, Canvas.BOTTOM);
            float y = Canvas.LIST + 3 - scroll.at, from = y;
            String title = switch (place.kind) {
                case SONGS -> "songs";
                case ARTISTS -> "artists";
                default -> "favorites";
            };
            switch (place.kind) {
                case ALBUM -> y = album(c, place.album, y);
                case ARTISTS -> y = artists(c, y);
                case SONGS -> y = songs(c, phone.music.songs(), y);
                case LOVED -> y = songs(c, phone.music.loved(), y);
                case ARTIST -> y = songs(c, by(place.artist), y);
            }
            end(c, y - from);
            c.title(switch (place.kind) {
                case ALBUM -> "";
                case ARTIST -> place.artist;
                default -> Canvas.say(title);
            }, phone::back);
            return;
        }
        float top = tab == Tab.SEARCH ? Canvas.LARGE + 12 : Canvas.LARGE;
        c.clip(top, Canvas.BOTTOM);
        float y = top + 2 - scroll.at, from = y;
        y = switch (tab) {
            case HOME -> home(c, y);
            case LIBRARY -> library(c, y);
            case SEARCH -> search(c, y);
        };
        end(c, y - from + top - Canvas.LARGE);
        c.large(Canvas.say(switch (tab) {
            case HOME -> "music_home";
            case LIBRARY -> "library";
            case SEARCH -> "search";
        }));
        if (tab != Tab.SEARCH) return;
        c.rect(Canvas.X, Canvas.LARGE - 0.1F, Canvas.WIDTH, 12, Canvas.BACK);
        c.spot(Canvas.X + SIDE, Canvas.LARGE + 0.5F, Canvas.WIDTH - 2 * SIDE, 10, () -> search.focused = true);
        c.box(Canvas.X + SIDE, Canvas.LARGE + 0.5F, Canvas.WIDTH - 2 * SIDE, 9.5F, 4.75F, Canvas.FILL);
        c.mark(Canvas.Mark.SEARCH, Canvas.X + SIDE + 3, Canvas.LARGE + 2.7F, 5, Canvas.SOFT);
        search.draw(c, Canvas.X + SIDE + 6, Canvas.LARGE + 0.5F, Canvas.WIDTH - 2 * SIDE - 8, 9.5F, Canvas.say("search_music"), 0);
    }

    /** What's below the bars at the bottom can be pulled out from under them. */
    private void end(Canvas c, float length) {
        scroll.fit(length + 5 + Canvas.BOTTOM - (phone.music.song() == null ? BAR : MINI), Canvas.BOTTOM - (deep.isEmpty() ? Canvas.LARGE : Canvas.LIST));
        c.clip();
    }

    private static boolean seen(float y, float high) {
        return y + high > Canvas.TOP && y < Canvas.BOTTOM;
    }

    private static float heading(Canvas c, String key, float y) {
        c.bold(Canvas.say(key), Canvas.X + SIDE, y + 1, 0.58F, Canvas.INK);
        return y + 8.5F;
    }

    private float home(Canvas c, float y) {
        Music music = phone.music;
        y = heading(c, "top_picks", y);
        float high = 44, x = Canvas.X + SIDE, right = x + COVER + 2;
        // Everything, in any order.
        boolean lit = c.lit(c.spot(x, y, COVER, high, () -> music.shuffle(music.songs())));
        c.fade(x, y, COVER, high, 4.5F, 0xFFFF5B7C, 0xFFC52A8E, 0xFF5A2AA8);
        c.mark(Canvas.Mark.SHUFFLE, x + COVER / 2 - 8, y + 9, 16, Canvas.WHITE);
        pick(c, x, y, high, Canvas.say("shuffle_all"), count(music.songs().size()), lit);
        // Another one each day.
        List<Album> all = music.albums();
        if (!all.isEmpty()) {
            Album album = all.get(java.time.LocalDate.now().getDayOfYear() * 7 % all.size());
            lit = c.lit(c.spot(right, y, COVER, high, () -> go(Kind.ALBUM, album, "")));
            c.picture(album.cover(), right, y, COVER, high, 4.5F);
            c.fade(right, y, COVER, high, 4.5F, 0x00000000, 0x00000000, 0xB8000000);
            pick(c, right, y, high, album.title(), album.artist(), lit);
        }
        y += high + 5;
        List<Album> recent = music.recent();
        if (!recent.isEmpty()) y = grid(c, recent.subList(0, Math.min(4, recent.size())), heading(c, "recently_played", y)) + 2;
        List<Album> latest = new ArrayList<>(all.reversed());
        return grid(c, latest.subList(0, Math.min(4, latest.size())), heading(c, "latest_albums", y));
    }

    private static void pick(Canvas c, float x, float y, float high, String title, String more, boolean lit) {
        if (lit) c.box(x, y, COVER, high, 4.5F, 0x26FFFFFF);
        c.rim(x, y, COVER, high, 4.5F, 0.5F);
        c.tight(title, x + 3, y + high - 11, 0.42F, COVER - 6, Canvas.WHITE);
        c.text(c.fit(more, 0.35F, COVER - 6), x + 3, y + high - 5.8F, 0.35F, 0xCCFFFFFF);
    }

    private static String count(int songs) {
        return songs == 1 ? Canvas.say("one_song") : Canvas.say("count_songs", songs);
    }

    private float library(Canvas c, float y) {
        y = shelf(c, Canvas.Mark.NOTE, "songs", y, Kind.SONGS);
        y = shelf(c, Canvas.Mark.MIC, "artists", y, Kind.ARTISTS);
        y = shelf(c, Canvas.Mark.STAR, "favorites", y, Kind.LOVED);
        return grid(c, phone.music.albums(), heading(c, "albums", y + 4));
    }

    private float shelf(Canvas c, Canvas.Mark mark, String key, float y, Kind kind) {
        c.row(Canvas.X, y, Canvas.WIDTH, ROW, () -> go(kind, null, ""));
        c.mark(mark, Canvas.X + SIDE, y + 2.7F, 6.6F, PINK);
        c.text(Canvas.say(key), Canvas.X + SIDE + 10, y + 4.1F, 0.53F, Canvas.INK);
        c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - SIDE - 4, y + 4, 4, Canvas.FAINT);
        c.rect(Canvas.X + SIDE + 10, y + ROW - 0.25F, Canvas.WIDTH - SIDE - 10, 0.25F, Canvas.LINE);
        return y + ROW;
    }

    /** Two next to each other. */
    private float grid(Canvas c, List<Album> albums, float y) {
        for (int i = 0; i < albums.size(); i++) {
            Album album = albums.get(i);
            float x = Canvas.X + SIDE + i % 2 * (COVER + 2), top = y + i / 2 * GRID;
            if (!seen(top, GRID)) continue;
            boolean lit = c.lit(c.spot(x, top, COVER, GRID - 2, () -> go(Kind.ALBUM, album, "")));
            c.art(album.cover(), x, top, COVER, COVER, 2.6F, Canvas.WHITE);
            c.rim(x, top, COVER, COVER, 2.6F, 0.3F);
            if (lit) c.box(x, top, COVER, COVER, 2.6F, 0x26FFFFFF);
            c.text(c.fit(album.title(), 0.4F, COVER), x, top + COVER + 1.8F, 0.4F, Canvas.INK);
            c.text(c.fit(album.artist(), 0.36F, COVER), x, top + COVER + 6, 0.36F, Canvas.SOFT);
        }
        return y + (albums.size() + 1) / 2 * GRID;
    }

    /** To hear all of them. */
    private float pair(Canvas c, List<Song> songs, float y) {
        float wide = COVER, x = Canvas.X + SIDE;
        for (int i = 0; i < 2; i++) {
            boolean mix = i == 1, lit = c.lit(c.spot(x, y, wide, 10, () -> {
                if (mix) phone.music.shuffle(songs);
                else phone.music.play(songs, 0);
            }));
            String text = Canvas.say(mix ? "shuffle" : "play");
            float size = 0.44F, all = 7 + c.boldWidth(text) * size, from = x + (wide - all) / 2;
            c.box(x, y, wide, 10, 5, lit ? Canvas.GRAY : Canvas.FILL);
            c.mark(mix ? Canvas.Mark.SHUFFLE : Canvas.Mark.PLAY, from, y + 2.6F, 4.8F, PINK);
            c.bold(text, from + 7, y + 3.5F, size, PINK);
            x += wide + 2;
        }
        return y + 14;
    }

    private float album(Canvas c, Album album, float y) {
        float size = 42;
        c.art(album.cover(), Canvas.MIDDLE - size / 2, y, size, size, 3.4F, Canvas.WHITE);
        c.rim(Canvas.MIDDLE - size / 2, y, size, size, 3.4F, 0.35F);
        y += size + 4;
        c.boldCentered(c.boldFit(album.title(), 0.6F, Canvas.WIDTH - 8), Canvas.MIDDLE, y, 0.6F, Canvas.INK);
        c.centered(c.fit(album.artist(), 0.5F, Canvas.WIDTH - 8), Canvas.MIDDLE, y + 7, 0.5F, PINK);
        c.centered(String.valueOf(album.year()), Canvas.MIDDLE, y + 13, 0.36F, Canvas.SOFT);
        y = pair(c, album.songs(), y + 19);
        for (int i = 0; i < album.songs().size(); i++) {
            Song song = album.songs().get(i);
            if (seen(y, ROW)) track(c, song, i, album, y);
            y += ROW;
        }
        double all = 0;
        for (Song song : album.songs()) all += song.seconds();
        c.text(Canvas.say("count_minutes", count(album.songs().size()), Math.max(1, Math.round(all / 60))), Canvas.X + SIDE, y + 3, 0.36F, Canvas.SOFT);
        return y + 8;
    }

    private void track(Canvas c, Song song, int at, Album album, float y) {
        boolean now = song.equals(phone.music.song()), other = !song.artist().equals(album.artist());
        c.row(Canvas.X, y, Canvas.WIDTH, ROW, () -> phone.music.play(album.songs(), at));
        if (now) wave(c, Canvas.X + SIDE + 0.5F, y + 4, 4.4F, PINK, phone.music.playing());
        else c.centered(String.valueOf(at + 1), Canvas.X + SIDE + 2.7F, y + 4.4F, 0.42F, Canvas.SOFT);
        String long_ = length(song.seconds());
        float x = Canvas.X + SIDE + 9, room = Canvas.RIGHT - SIDE - x - c.width(long_) * 0.36F - 3;
        c.text(c.fit(song.title(), 0.47F, room), x, y + (other ? 2.4F : 4.3F), 0.47F, Canvas.INK);
        if (other) c.text(c.fit(song.artist(), 0.34F, room), x, y + 7.2F, 0.34F, Canvas.SOFT);
        c.right(long_, Canvas.RIGHT - SIDE, y + 4.8F, 0.36F, Canvas.SOFT);
        c.rect(x, y + ROW - 0.25F, Canvas.RIGHT - x, 0.25F, Canvas.LINE);
    }

    private float songs(Canvas c, List<Song> songs, float y) {
        if (songs.isEmpty()) {
            c.lines(Canvas.say("no_favorites"), 78, 0.5F, Canvas.SOFT);
            return y;
        }
        y = pair(c, songs, y);
        for (int i = 0; i < songs.size(); i++) {
            int at = i;
            if (seen(y, ROW)) line(c, songs.get(i), y, () -> phone.music.play(songs, at));
            y += ROW;
        }
        return y;
    }

    private void line(Canvas c, Song song, float y, Runnable play) {
        c.row(Canvas.X, y, Canvas.WIDTH, ROW, play);
        float x = Canvas.X + SIDE, size = 9;
        c.art(song.album().cover(), x, y + 1.5F, size, size, 1.4F, Canvas.WHITE);
        if (song.equals(phone.music.song())) {
            c.box(x, y + 1.5F, size, size, 1.4F, 0x80000000);
            wave(c, x + 2.3F, y + 3.8F, 4.4F, Canvas.WHITE, phone.music.playing());
        }
        x += size + 3;
        float room = Canvas.RIGHT - SIDE - x;
        c.text(c.fit(song.title(), 0.46F, room), x, y + 2.5F, 0.46F, Canvas.INK);
        c.text(c.fit(song.artist(), 0.36F, room), x, y + 7, 0.36F, Canvas.SOFT);
        c.rect(x, y + ROW - 0.25F, Canvas.RIGHT - x, 0.25F, Canvas.LINE);
    }

    private List<Song> by(String artist) {
        return phone.music.songs().stream().filter(song -> song.artist().equals(artist)).toList();
    }

    private float artists(Canvas c, float y) {
        Map<String, Album> all = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        // Each has the cover of the first album.
        for (Album album : phone.music.albums()) for (Song song : album.songs()) all.putIfAbsent(song.artist(), album);
        float high = 14;
        for (Map.Entry<String, Album> one : all.entrySet()) {
            c.row(Canvas.X, y, Canvas.WIDTH, high, () -> go(Kind.ARTIST, null, one.getKey()));
            c.art(one.getValue().cover(), Canvas.X + SIDE, y + 1.5F, 11, 11, 5.5F, Canvas.WHITE);
            c.text(c.fit(one.getKey(), 0.5F, 42), Canvas.X + SIDE + 14, y + 5.2F, 0.5F, Canvas.INK);
            c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - SIDE - 4, y + 5, 4, Canvas.FAINT);
            c.rect(Canvas.X + SIDE + 14, y + high - 0.25F, Canvas.WIDTH - SIDE - 14, 0.25F, Canvas.LINE);
            y += high;
        }
        return y;
    }

    private float search(Canvas c, float y) {
        String text = search.text.strip().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            float high = 17;
            List<Album> all = phone.music.albums();
            for (int i = 0; i < all.size(); i++) {
                Album album = all.get(i);
                float x = Canvas.X + SIDE + i % 2 * (COVER + 2), top = y + i / 2 * (high + 2);
                boolean lit = c.lit(c.spot(x, top, COVER, high, () -> go(Kind.ALBUM, album, "")));
                c.picture(album.cover(), x, top, COVER, high, 3.5F);
                c.fade(x, top, COVER, high, 3.5F, 0x10000000, 0xA0000000);
                if (lit) c.box(x, top, COVER, high, 3.5F, 0x26FFFFFF);
                c.tight(album.title(), x + 2.5F, top + high - 5.4F, 0.4F, COVER - 5, Canvas.WHITE);
            }
            return y + (all.size() + 1) / 2 * (high + 2);
        }
        List<Song> found = new ArrayList<>();
        // What starts with it is most likely what's meant.
        Map<Song, Boolean> more = new LinkedHashMap<>();
        for (Song song : phone.music.songs()) {
            if (song.title().toLowerCase(Locale.ROOT).startsWith(text)) found.add(song);
            else if ((song.title() + "\n" + song.artist() + "\n" + song.album().title()).toLowerCase(Locale.ROOT).contains(text)) more.put(song, true);
        }
        found.addAll(more.keySet());
        if (found.isEmpty()) c.lines(Canvas.say("no_results"), 78, 0.5F, Canvas.SOFT);
        for (Song song : found) {
            if (seen(y, ROW)) line(c, song, y, () -> phone.music.play(List.of(song), 0));
            y += ROW;
        }
        return y;
    }

    private void bars(Canvas c, @Nullable Song song) {
        float from = (song == null ? BAR : MINI) - 8;
        c.fade(Canvas.X, from, Canvas.WIDTH, Canvas.BOTTOM - from, 0, Canvas.BACK & 0xFFFFFF, Canvas.BACK & 0xFFFFFF | 0xB8000000, Canvas.BACK & 0xFFFFFF | 0xF0000000);
        // A finger between them doesn't press what's below.
        c.spot(Canvas.X, from + 8, Canvas.WIDTH, Canvas.BOTTOM - from - 8, () -> {
        });
        float x = Canvas.X + SIDE, wide = 48, part = wide / 2;
        c.glass(x, BAR, wide, HIGH, HIGH / 2, Canvas.bar(false));
        for (Tab one : new Tab[]{Tab.HOME, Tab.LIBRARY}) {
            boolean on = tab == one, lit = c.lit(c.spot(x, BAR, part, HIGH, () -> to(one)));
            if (on || lit) c.box(x + 0.8F, BAR + 0.8F, part - 1.6F, HIGH - 1.6F, HIGH / 2 - 0.8F, (on ? 0x24000000 : 0x14000000) | Canvas.INK & 0xFFFFFF);
            c.mark(one == Tab.HOME ? Canvas.Mark.HOUSE : Canvas.Mark.ALBUMS, x + part / 2 - 2.6F, BAR + 1.5F, 5.2F, on ? PINK : Canvas.INK);
            c.boldCentered(Canvas.say(one == Tab.HOME ? "music_home" : "library"), x + part / 2, BAR + 7.6F, 0.28F, on ? PINK : Canvas.INK);
            x += part;
        }
        x = Canvas.RIGHT - SIDE - HIGH;
        boolean lit = c.lit(c.spot(x, BAR, HIGH, HIGH, () -> to(Tab.SEARCH)));
        c.glass(x, BAR, HIGH, HIGH, HIGH / 2, Canvas.bar(lit));
        c.mark(Canvas.Mark.SEARCH, x + 3.2F, BAR + 3.2F, 5.6F, tab == Tab.SEARCH ? PINK : Canvas.INK);
        if (song == null) return;

        x = Canvas.X + SIDE;
        wide = Canvas.WIDTH - 2 * SIDE;
        lit = c.lit(c.spot(x, MINI, wide, HIGH, () -> full = true));
        c.glass(x, MINI, wide, HIGH, HIGH / 2, Canvas.bar(lit));
        c.art(song.album().cover(), x + 3, MINI + 2, 8, 8, 1.6F, Canvas.WHITE);
        c.text(c.fit(song.title(), 0.43F, wide - 34), x + 13.5F, MINI + 4.5F, 0.43F, Canvas.INK);
        press(c, phone.music.playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, x + wide - 15.5F, MINI + HIGH / 2, 6, phone.music::toggle);
        press(c, Canvas.Mark.SKIP, x + wide - 7, MINI + HIGH / 2, 6, phone.music::skip);
    }

    /** One of the buttons that are only a picture. */
    private static void press(Canvas c, Canvas.Mark mark, float x, float y, float size, @Nullable Runnable action) {
        boolean lit = action != null && c.lit(c.spot(x - size * 0.7F, y - size * 0.8F, size * 1.4F, size * 1.6F, action));
        c.mark(mark, x - size / 2, y - size / 2, size, action == null ? 0x4DFFFFFF : lit ? 0xB0FFFFFF : Canvas.WHITE);
    }

    // ---------------------------------------------------------------- the song that's playing

    private void song(Canvas c, Song song, float seconds) {
        Music music = phone.music;
        Album album = song.album();
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0xFF000000 | Canvas.mix(album.above(), Canvas.BLACK, 0.42F), 0xFF000000 | Canvas.mix(album.below(), Canvas.BLACK, 0.5F), 0xFF000000 | Canvas.mix(album.below(), Canvas.BLACK, 0.76F));
        c.box(Canvas.MIDDLE - 5, Canvas.TOP + 1.5F, 10, 1, 0.5F, 0x80FFFFFF);
        large = Phone.toward(large, music.playing() ? 1 : 0, seconds * 9);
        float name = 88, x = LEFT;
        if (lists) {
            c.art(album.cover(), LEFT, Canvas.TOP + 6, 16, 16, 2.2F, Canvas.WHITE);
            name = Canvas.TOP + 8;
            x += 19;
        } else {
            float size = 46 + 12 * large, middle = Canvas.TOP + 37;
            for (float i = 0.5F; i < 6; i += 0.5F) c.box(Canvas.MIDDLE - size / 2 - i * 0.7F, middle - size / 2 + 1.5F - i * 0.7F, size + 1.4F * i, size + 1.4F * i, 3.6F + i, 0x08000000);
            c.art(album.cover(), Canvas.MIDDLE - size / 2, middle - size / 2, size, size, 3.6F, Canvas.WHITE);
            c.rim(Canvas.MIDDLE - size / 2, middle - size / 2, size, size, 3.6F, 0.35F);
        }
        float room = LEFT + LINE - 12 - x;
        c.bold(c.boldFit(song.title(), 0.55F, room), x, name, 0.55F, Canvas.WHITE);
        c.text(c.fit(song.artist(), 0.48F, room), x, name + 6.5F, 0.48F, 0xB3FFFFFF);
        boolean loves = music.loves(song);
        float star = 9, right = LEFT + LINE - star;
        boolean lit = c.lit(c.spot(right - 1, name, star + 2, star + 2, () -> music.love(song)));
        c.disc(right + star / 2, name + 1 + star / 2, star / 2, lit ? 0x4DFFFFFF : 0x2EFFFFFF);
        c.mark(loves ? Canvas.Mark.STAR : Canvas.Mark.STAR_OUT, right + 2, name + 3, 5, Canvas.WHITE);
        if (lists) next(c);

        double at = grab == Grab.FAR ? wanted * song.seconds() : Math.min(music.position(), song.seconds());
        bar(c, LEFT, FAR, LINE, (float) (at / song.seconds()), grab == Grab.FAR);
        c.text(length(at), LEFT, FAR + 3, 0.32F, 0xA6FFFFFF);
        c.right("-" + length(song.seconds() - at), LEFT + LINE, FAR + 3, 0.32F, 0xA6FFFFFF);

        press(c, Canvas.Mark.REWIND, Canvas.MIDDLE - 20, KEYS + 7, 10.5F, music::rewind);
        press(c, music.playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, Canvas.MIDDLE, KEYS + 7, 14, music::toggle);
        press(c, Canvas.Mark.SKIP, Canvas.MIDDLE + 20, KEYS + 7, 10.5F, music::skip);

        c.mark(Canvas.Mark.SPEAKER, LEFT - 0.6F, LOUD - 2, 4, 0xA6FFFFFF);
        c.mark(Canvas.Mark.SOUND, LEFT + LINE - 3.6F, LOUD - 2, 4, 0xA6FFFFFF);
        bar(c, LEFT + 7, LOUD, LINE - 14, phone.settings.muted() ? 0 : phone.settings.volume(), grab == Grab.LOUD);

        Music.Repeat repeat = music.repeat();
        choice(c, Canvas.Mark.SHUFFLE, Canvas.MIDDLE - 21, music.shuffles(), () -> music.shuffles(!music.shuffles()));
        choice(c, Canvas.Mark.REPEAT, Canvas.MIDDLE, repeat != Music.Repeat.OFF, music::again);
        if (repeat == Music.Repeat.ONE) {
            c.disc(Canvas.MIDDLE + 3.4F, 145.6F, 1.7F, Canvas.WHITE);
            c.boldCentered("1", Canvas.MIDDLE + 3.4F, 144.55F, 0.3F, 0xFF000000 | Canvas.mix(album.below(), Canvas.BLACK, 0.6F));
        }
        choice(c, Canvas.Mark.LIST, Canvas.MIDDLE + 21, lists, () -> {
            lists = !lists;
            next.at = 0;
        });
    }

    /** At the bottom, with something light behind it while it's on. */
    private static void choice(Canvas c, Canvas.Mark mark, float x, boolean on, Runnable action) {
        float y = 143.4F;
        boolean lit = c.lit(c.spot(x - 7, y, 14, 10, action));
        if (on) c.box(x - 5.5F, y + 0.4F, 11, 8.4F, 2.6F, 0x33FFFFFF);
        c.mark(mark, x - 2.8F, y + 1.8F, 5.6F, on || lit ? Canvas.WHITE : 0xA6FFFFFF);
    }

    /** How much of something there is, which gets thicker under a finger. */
    private static void bar(Canvas c, float x, float y, float wide, float part, boolean held) {
        float high = held ? 2.6F : 1.5F, full = wide * Math.clamp(part, 0, 1);
        c.box(x, y - high / 2, wide, high, high / 2, 0x40FFFFFF);
        if (full > 0.1F) c.part(x, y - high / 2, wide, high, high / 2, x, y - high / 2, x + full, y + high / 2, held ? Canvas.WHITE : 0xD9FFFFFF);
    }

    private void next(Canvas c) {
        List<Song> all = phone.music.next();
        c.bold(Canvas.say("playing_next"), LEFT, 40, 0.46F, Canvas.WHITE);
        next.fit(all.size() * NEXT, LIST_TO - LIST_FROM);
        c.clip(LIST_FROM, LIST_TO);
        for (int i = 0; i < all.size(); i++) {
            int further = i;
            Song song = all.get(i);
            float y = LIST_FROM + i * NEXT - next.at;
            if (y + NEXT <= LIST_FROM || y >= LIST_TO) continue;
            boolean lit = c.lit(c.spot(Canvas.X, y, Canvas.WIDTH, NEXT, () -> phone.music.jump(further)));
            if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, NEXT, 0x1FFFFFFF);
            c.art(song.album().cover(), LEFT, y + 1.25F, 8.5F, 8.5F, 1.3F, Canvas.WHITE);
            c.text(c.fit(song.title(), 0.44F, LINE - 12), LEFT + 11.5F, y + 2.2F, 0.44F, Canvas.WHITE);
            c.text(c.fit(song.artist(), 0.35F, LINE - 12), LEFT + 11.5F, y + 6.6F, 0.35F, 0xA6FFFFFF);
        }
        c.clip();
    }

    // ---------------------------------------------------------------- also outside of the app

    static String length(double seconds) {
        long all = Math.max(0, Math.round(seconds));
        return all / 60 + ":" + (all % 60 < 10 ? "0" : "") + all % 60;
    }

    /** How high the bars stay without music, so they never look like the dots of a button. */
    private static final float[] RESTS = {0.3F, 0.55F, 0.38F, 0.6F, 0.3F};

    /** Bars that go up and down with nothing in particular, like the ones on a phone. */
    static void wave(Canvas c, float x, float y, float size, int color, boolean moves) {
        double time = Util.getMeasuringTimeMs() / 1000.0;
        float wide = size * 0.12F, step = (size - wide) / (RESTS.length - 1);
        for (int i = 0; i < RESTS.length; i++) {
            double up = moves ? 0.52 + 0.32 * Math.sin(time * (7.1 + i * 1.7) + i * 2.1) + 0.18 * Math.sin(time * (11.3 - i * 1.3) + i) : RESTS[i];
            float high = size * (float) Math.clamp(up, 0.2, 1);
            c.box(x + i * step, y + (size - high) / 2, wide, high, wide / 2, color);
        }
    }

    static final float CARD = 37;

    /** What's playing with its buttons, for the lock screen and the controls. */
    static void card(Canvas c, Phone phone, float x, float y, float wide, int color) {
        c.spot(x, y, wide, CARD, () -> phone.player().open(phone));
        c.glass(x, y, wide, CARD, 7, color);
        playing(c, phone, x, y, wide);
    }

    /** The same without the glass below it. */
    static void playing(Canvas c, Phone phone, float x, float y, float wide) {
        Player music = phone.player();
        String song = music.title();
        float cover = 13, left = x + 4, middle = x + wide / 2;
        if (song == null) {
            c.box(left, y + 4, cover, cover, 2.4F, 0x33FFFFFF);
            c.mark(Canvas.Mark.NOTE, left + 3, y + 7, 7, 0x99FFFFFF);
        } else music.cover(c, left, y + 4, cover, 2.4F);
        float text = left + cover + 3, room = x + wide - 4 - text - (song == null ? 0 : 8);
        c.bold(c.boldFit(song == null ? Canvas.say("not_playing") : song, 0.44F, room), text, y + (song == null ? 8.8F : 6), 0.44F, Canvas.WHITE);
        // Nobody knows how long something is that's live.
        double all = music.length(), at = all > 0 ? Math.min(music.position(), all) : 0;
        if (song != null) {
            c.text(c.fit(music.artist(), 0.39F, room), text, y + 11.4F, 0.39F, 0xB3FFFFFF);
            wave(c, x + wide - 9.5F, y + 7.6F, 5.5F, 0xE6FFFFFF, music.playing());
        }
        bar(c, left, y + 21, wide - 8, all > 0 ? (float) (at / all) : 0, false);
        if (all > 0) {
            c.text(length(at), left, y + 22.8F, 0.28F, 0x99FFFFFF);
            c.right("-" + length(all - at), x + wide - 4, y + 22.8F, 0.28F, 0x99FFFFFF);
        }
        press(c, Canvas.Mark.REWIND, middle - 15, y + 30, 7.5F, music.rewinds() ? music::rewind : null);
        press(c, music.playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, middle, y + 30, 9.5F, music::toggle);
        press(c, Canvas.Mark.SKIP, middle + 15, y + 30, 7.5F, music.skips() ? music::skip : null);
    }
}
