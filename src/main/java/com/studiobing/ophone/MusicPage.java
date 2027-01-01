package com.studiobing.ophone;

import com.studiobing.ophone.Music.Album;
import com.studiobing.ophone.Music.Song;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** The game's songs in a jukebox: its discs on boards, cards with all the songs, and the front of it with the disc that's playing, which comes up from below. */
final class MusicPage extends Page {
    private static final float SIDE = 4;
    /** Below the sign at the top. */
    private static final float HEAD = Canvas.TOP + 13;
    /** The cards with songs: how high they are with the room below them, and how many are next to each other. */
    private static final float ROW = 12.5F, CARD_HIGH = 11.2F;
    private static int CARDS, ACROSS;
    /** How much room a disc has on its board, how large it is, and how far it is to the next board. */
    private static float COVER, DISC, SHELF;

    static {
        Canvas.fit(() -> {
            CARDS = Canvas.columns(1);
            ACROSS = Canvas.columns(2);
            COVER = (Canvas.WIDTH - 2 * SIDE + 2) / ACROSS - 2;
            DISC = Math.min(COVER / 2 - 0.8F, 19);
            SHELF = DISC * 1.5F + 15;
        });
    }

    /** The keys at the bottom, and the board above them with the disc that's playing. */
    private static final float BAR = Canvas.BOTTOM - 16.5F, HIGH = 11.5F, MINI = BAR - 14.5F, MINI_HIGH = 12;
    /** On the front: how far the song is, the keys, and how loud it is. */
    private static final float FAR = 106, KEYS = 123, LOUD = 137;
    /** The round window, and the board that the disc stands in. */
    private static final float WINDOW = 60, WINDOW_TOP = Canvas.TOP + 5.5F, STAND = 80, LARGE = 27;
    private static final float LIST_FROM = 47, LIST_TO = 101, NEXT = 11.5F;
    /** What's in the middle of a wide screen doesn't get as wide as that. */
    private static float LINE, LEFT;

    static {
        Canvas.fit(() -> {
            LINE = Math.min(Canvas.WIDTH - 2 * SIDE - 2, Canvas.TABS);
            LEFT = Canvas.MIDDLE - LINE / 2;
        });
    }

    private enum Tab {
        DISCS(null), SONGS(Canvas.Mark.NOTE), ARTISTS(Canvas.Mark.MIC), FAVORITES(Canvas.Mark.STAR), SEARCH(Canvas.Mark.SEARCH);

        /** The first one has a disc. */
        final Canvas.@Nullable Mark mark;

        Tab(Canvas.@Nullable Mark mark) {
            this.mark = mark;
        }

        String title() {
            return Canvas.say(name().toLowerCase(Locale.ROOT));
        }
    }

    private enum Grab { NOTHING, FAR, LOUD }

    /** Somewhere deeper in the app: a disc, or all songs of somebody. And how far the list before it was. */
    private record Place(@Nullable Album album, String artist, float before) {
    }

    private Tab tab = Tab.DISCS;
    private final List<Place> deep = new ArrayList<>();
    private final Field search = new Field(40);
    private boolean full, lists;
    private final Pull pull = new Pull();
    private final Scroll next = new Scroll();
    private Grab grab = Grab.NOTHING;
    private double wanted;
    /** The light in it, which goes out when the song stops. The disc comes out a little then. */
    private float power;
    /** How far around the disc is, in whole turns. */
    private float turn;
    /** The one in the slot, which first goes down when another one's next, and how much of it is up. */
    private @Nullable Song stands;
    private float up = 1;
    private long drawn;

    MusicPage(Phone phone) {
        super(phone, App.JUKEBOX);
        search.accent = Jukebox.LAMP;
    }

    @Override
    boolean night() {
        return true;
    }

    // ---------------------------------------------------------------- getting around

    /** Right to the song that's playing. */
    void show() {
        if (phone.music.song() == null) return;
        full = true;
        pull.to(1);
    }

    private void go(@Nullable Album album, String artist) {
        deep.add(new Place(album, artist, scroll.at));
        scroll.at = 0;
        search.focused = false;
    }

    private void to(Tab other) {
        search.focused = other == Tab.SEARCH && tab == Tab.SEARCH && deep.isEmpty();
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
        return full && pull.part > 0.99F && !pull.held && at.x > LEFT - 3 && at.x < LEFT + LINE + 3 && (Math.abs(at.y - FAR) < 4 || Math.abs(at.y - LOUD) < 4);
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
        if (phone.music.song() == null || (full ? down < 0 || list : down > 0 || from.y < MINI - 6 || from.y >= MINI + MINI_HIGH)) return null;
        return Page.sheet(pull, Canvas.HEIGHT, open -> full = open);
    }

    @Override
    void slide(float by) {
        if (!full) scroll.by(by);
        else if (lists) next.by(by);
    }

    // ---------------------------------------------------------------- drawing

    /** Next to the page there's only wood, and the boards go on there. */
    @Override
    boolean back(Canvas c) {
        Jukebox.wood(c);
        if (pull.part < 1) {
            clip(c, low);
            for (float board : boards) board(c, board, 0);
            if (scroll.at > 0.3F) Jukebox.under(c, top, Math.min(3, scroll.at), 0);
            c.clip();
            rest(c, phone.music.song(), 0);
        }
        if (pull.part > 0) c.lower((1 - pull.part) * Canvas.HEIGHT, () -> {
            Jukebox.wood(c);
            if (!lists) stand(c, 0);
        });
        return true;
    }

    /** How much longer something is that goes on there. */
    private float more() {
        return backed ? 1 : 0;
    }

    private static void board(Canvas c, float y, float more) {
        Jukebox.board(c, y, 9.6F, Jukebox.BOARD, more);
    }

    /** What the keys and the disc at the bottom are on. */
    private static void rest(Canvas c, @Nullable Song song, float more) {
        float shade = song == null ? 5 : 17, from = song == null ? BAR - 3 : MINI;
        c.fade(Canvas.X, from - shade, Canvas.WIDTH + more, shade, 0, Jukebox.LOW & 0xFFFFFF, (song == null ? 0x99000000 : 0xF2000000) | Jukebox.LOW & 0xFFFFFF);
        if (song != null) Jukebox.board(c, MINI, MINI_HIGH, Jukebox.BOARD, more);
        c.rect(Canvas.X, BAR - 3, Canvas.WIDTH, Canvas.BOTTOM - BAR + 3, Jukebox.LOW);
        c.rect(Canvas.X, BAR - 3, Canvas.WIDTH + more, 0.5F, 0xFF604D40);
    }

    /** What the large disc is in. */
    private static void stand(Canvas c, float more) {
        Jukebox.board(c, STAND, 21, Jukebox.BOARD, more);
    }

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        drawn = now;
        Song song = phone.music.song();
        if (song == null) full = false;
        pull.go(full, seconds * 13);
        power = Phone.toward(power, phone.music.playing() ? 1 : 0, seconds * 7);
        turn = (turn + seconds * 0.4F * power) % 1;
        if (stands == null) stands = song;
        up = Phone.toward(up, song == null || song.equals(stands) ? 1 : 0, seconds * 13);
        if (song != null && !song.equals(stands) && up < 0.06F) stands = song;

        c.accent = Jukebox.LAMP;
        if (backed) Jukebox.wood(c, Canvas.TOP + 1, BAR);
        else Jukebox.wood(c);
        if (pull.part < 1) {
            view(c);
            bars(c, song);
        }
        if (pull.part == 0 || song == null) return;
        c.cover();
        c.lower((1 - pull.part) * Canvas.HEIGHT, () -> front(c, song));
        // Nothing of it can be pressed where it isn't yet.
        if (pull.part < 1) c.cover();
    }

    /** Where the list below the sign starts and where it ends, as discs are cut off by their slots and then by that. */
    private float top = HEAD, low = Canvas.BOTTOM;
    /** Where its boards were the last time. */
    private final List<Float> boards = new ArrayList<>();

    private void clip(Canvas c, float to) {
        c.clip(top, Math.max(top, Math.min(to, low)));
    }

    private void view(Canvas c) {
        Place place = deep.isEmpty() ? null : deep.getLast();
        top = place == null && tab == Tab.SEARCH ? HEAD + 13 : HEAD;
        // A little of it is under what's there.
        low = phone.music.song() == null ? BAR - 2 : MINI + 1;
        boards.clear();
        clip(c, low);
        float y = top + 2 - scroll.at, from = y;
        if (place != null) y = place.album != null ? album(c, place.album, y) : songs(c, by(place.artist), y);
        else y = switch (tab) {
            case DISCS -> discs(c, y);
            case SONGS -> songs(c, phone.music.songs(), y);
            case ARTISTS -> artists(c, y);
            case FAVORITES -> songs(c, phone.music.loved(), y);
            case SEARCH -> search(c, y);
        };
        // What's below the keys can be pulled out from under them.
        scroll.fit(y - from + 5 + Canvas.BOTTOM - (phone.music.song() == null ? BAR : MINI - 6), Canvas.BOTTOM - top);
        if (scroll.at > 0.3F) Jukebox.under(c, top, Math.min(3, scroll.at), more());
        c.clip();
        sign(c, place == null ? tab.title() : place.album != null ? place.album.title() : place.artist, place != null);
        if (place != null || tab != Tab.SEARCH) return;
        float x = Canvas.X + SIDE, wide = Canvas.WIDTH - 2 * SIDE;
        c.spot(x, HEAD, wide, 10.5F, () -> search.focused = true);
        c.box(x, HEAD, wide, 10.5F, 2.4F, Jukebox.DARK);
        c.mark(Canvas.Mark.SEARCH, x + 3, HEAD + 2.8F, 5, Jukebox.FADED);
        if (search.text.isEmpty() && !search.focused) c.text(Canvas.say("search_music"), x + 10, HEAD + 3.7F, 0.45F, Jukebox.FADED);
        else search.draw(c, x + 6, HEAD, wide - 8, 10.5F, "", 0);
    }

    /** What's on this part of it, between two tubes of light. */
    private void sign(Canvas c, String text, boolean deeper) {
        float size = 0.6F, y = Canvas.TOP + 6.2F, room = Canvas.WIDTH - (deeper ? 30 : 24);
        String shown = c.boldFit(text, size, room);
        float half = c.boldWidth(shown) * size / 2 + 3.5F, start = Canvas.X + SIDE + (deeper ? 11 : 0.5F), end = Canvas.RIGHT - SIDE - 0.5F;
        c.boldCentered(shown, Canvas.MIDDLE, y - 3.5F * size, size, Jukebox.CREAM);
        // As long on both sides, or a short one would only look forgotten.
        float wide = Math.min(Canvas.MIDDLE - half - start, end - Canvas.MIDDLE - half);
        if (wide > 5) for (float x : new float[]{Canvas.MIDDLE - half - wide, Canvas.MIDDLE + half}) Jukebox.tube(c, x, y, wide, Jukebox.LAMP);
        if (deeper) Jukebox.push(c, Canvas.Mark.BACK, Canvas.X + SIDE + 4.2F, y, 4.2F, phone::back);
    }

    private static boolean seen(float y, float high) {
        return y + high > Canvas.TOP && y < Canvas.BOTTOM;
    }

    private static float heading(Canvas c, String key, float y) {
        c.bold(Canvas.say(key), Canvas.X + SIDE, y + 1, 0.5F, Jukebox.CREAM);
        return y + 7;
    }

    // ---------------------------------------------------------------- the discs

    private float discs(Canvas c, float y) {
        Music music = phone.music;
        // Everything, in any order.
        float x = Canvas.X + SIDE + 2.5F, wide = Canvas.WIDTH - 2 * SIDE - 5, high = 27, stand = y + 5 + high;
        boolean lit = c.lit(c.spot(x, y + 2.5F, wide, high + 5, () -> music.shuffle(music.songs())));
        Jukebox.window(c, x, y + 5, wide, high, 4.5F, Jukebox.LAMP, lit ? 1 : 0.8F);
        List<Album> all = music.albums();
        clip(c, stand);
        Jukebox.disc(c, Jukebox.green(), x + wide - 15.6F, stand - 7.5F - (lit ? 1.6F : 0), 13.8F, 0);
        clip(c, low);
        c.bold(Canvas.say("shuffle_all"), x + 4.5F, stand - 17, 0.5F, Jukebox.CREAM);
        c.text(count(music.songs().size()), x + 4.5F, stand - 11, 0.4F, Jukebox.FADED);
        y = stand + 7.5F;
        List<Album> recent = music.recent();
        if (!recent.isEmpty()) y = heading(c, "all_discs", shelves(c, recent.subList(0, Math.min(ACROSS, recent.size())), heading(c, "recently_played", y)) + 1);
        return shelves(c, all, y);
    }

    /** Boards with slots, and a disc in each of those. */
    private float shelves(Canvas c, List<Album> albums, float y) {
        Song song = phone.music.song();
        for (int i = 0; i < albums.size(); i += ACROSS) {
            float above = y + i / ACROSS * SHELF, stand = above + DISC * 1.5F + 2;
            if (!seen(above, SHELF)) continue;
            board(c, stand, more());
            boards.add(stand);
            for (int j = 0; j < ACROSS && i + j < albums.size(); j++) {
                Album album = albums.get(i + j);
                float x = Canvas.X + SIDE + j * (COVER + 2), middle = x + COVER / 2;
                boolean lit = c.lit(c.spot(x, above, COVER, SHELF - 2, () -> go(album, ""))), now = song != null && song.album().equals(album);
                Jukebox.Vinyl look = Jukebox.of(album);
                if (now) c.glow(middle, stand - DISC * 0.5F, DISC * 1.5F, Math.round(0x66 * power) << 24 | look.light() & 0xFFFFFF);
                Jukebox.slot(c, middle, stand, DISC * 1.86F);
                clip(c, stand);
                Jukebox.disc(c, look, middle, stand - DISC * 0.5F - (lit ? 1.6F : 0), DISC, now ? turn : 0);
                clip(c, low);
                Jukebox.card(c, x, stand + 1.6F, COVER, 6.4F, lit);
                Jukebox.code(c, phone.music.letter(album), x + 0.8F, stand + 2.4F, 5, 4.8F, Jukebox.tab(album));
                c.tight(album.title(), x + 7, stand + 3.6F, 0.36F, COVER - 9.2F, Jukebox.INK);
            }
        }
        return y + (albums.size() + ACROSS - 1) / ACROSS * SHELF;
    }

    private static String count(int songs) {
        return songs == 1 ? Canvas.say("one_song") : Canvas.say("count_songs", songs);
    }

    private float album(Canvas c, Album album, float y) {
        Song song = phone.music.song();
        boolean now = song != null && song.album().equals(album);
        Jukebox.Vinyl look = Jukebox.of(album);
        float wide = Math.min(Canvas.WIDTH - 2 * SIDE - 5, 74), x = Canvas.MIDDLE - wide / 2, high = 38, stand = y + 5 + high, sleeve = 32, left = Canvas.MIDDLE - (sleeve + 13) / 2, radius = 14.6F;
        Jukebox.window(c, x, y + 5, wide, high, 4.5F, look.light(), now ? 0.35F + 0.65F * power : 0.35F);
        // It comes out of its sleeve.
        Jukebox.disc(c, look, left + sleeve - 2, stand - sleeve / 2 - 1, radius, now ? turn : 0);
        c.box(left + 0.6F, stand - sleeve - 0.4F, sleeve, sleeve, 1, 0x66000000);
        c.art(album.cover(), left, stand - sleeve - 1, sleeve, sleeve, 1, Canvas.WHITE);
        y = stand + 5;
        double all = 0;
        for (Song one : album.songs()) all += one.seconds();
        c.boldCentered(c.boldFit(album.artist(), 0.48F, Canvas.WIDTH - 8), Canvas.MIDDLE, y, 0.48F, Jukebox.CREAM);
        c.centered(album.year() + "  \u00B7  " + Canvas.say("count_minutes", count(album.songs().size()), Math.max(1, Math.round(all / 60))), Canvas.MIDDLE, y + 6, 0.36F, Jukebox.FADED);
        return cards(c, album.songs(), pair(c, album.songs(), y + 12), album.artist(), true);
    }

    // ---------------------------------------------------------------- the songs

    /** To hear all of them. */
    private float pair(Canvas c, List<Song> songs, float y) {
        float all = Math.min(Canvas.WIDTH - 2 * SIDE, Canvas.TABS), wide = (all - 3) / 2, x = Canvas.MIDDLE - all / 2;
        for (int i = 0; i < 2; i++) {
            boolean mix = i == 1;
            String text = Canvas.say(mix ? "shuffle" : "play");
            float size = 0.44F, from = x + (wide - 7 - c.boldWidth(text) * size) / 2;
            Jukebox.key(c, x, y, wide, 10.5F, false, () -> {
                if (mix) phone.music.shuffle(songs);
                else phone.music.play(songs, 0);
            }, (left, above, high) -> {
                c.mark(mix ? Canvas.Mark.SHUFFLE : Canvas.Mark.PLAY, from, above + (high - 4.8F) / 2, 4.8F, Jukebox.INK);
                c.bold(text, from + 7, above + (high - 7 * size) / 2, size, Jukebox.INK);
            });
            x += wide + 3;
        }
        return y + 14.5F;
    }

    private float songs(Canvas c, List<Song> songs, float y) {
        if (!songs.isEmpty()) return cards(c, songs, pair(c, songs, y), null, false);
        c.lines(Canvas.say("no_favorites"), 78, 0.5F, Jukebox.FADED);
        return y;
    }

    /** @param known who made nearly all of them, if that's written above them already */
    private float cards(Canvas c, List<Song> songs, float y, @Nullable String known, boolean lengths) {
        for (int i = 0; i < songs.size(); i++) {
            int at = i;
            Song song = songs.get(i);
            card(c, i, y, phone.music.code(song), song, known, lengths, () -> phone.music.play(songs, at));
        }
        return y + (songs.size() + CARDS - 1) / CARDS * ROW;
    }

    /** One of the cards of a jukebox: what to pick for a song, and what it is. */
    private void card(Canvas c, int i, float y, String code, Song song, @Nullable String known, boolean length, Runnable play) {
        float wide = (Canvas.WIDTH - 2 * SIDE + 2) / CARDS - 2, x = Canvas.X + SIDE + i % CARDS * (wide + 2);
        y += i / CARDS * ROW;
        if (!seen(y, ROW)) return;
        boolean now = song.equals(phone.music.song()), lit = c.lit(c.spot(x, y, wide, ROW, play));
        Jukebox.card(c, x, y, wide, CARD_HIGH, lit);
        float tab = 10.5F, left = x + tab + 3.4F, end = x + wide - 2.4F;
        Jukebox.code(c, now ? "" : code, x + 1.2F, y + 1.2F, tab, CARD_HIGH - 2.4F, now ? Jukebox.LOW : Jukebox.tab(song.album()));
        if (now) wave(c, x + 1.2F + (tab - 5) / 2, y + (CARD_HIGH - 5) / 2, 5, Jukebox.LAMP, phone.music.playing());
        if (length) {
            String text = length(song.seconds());
            c.right(text, end, y + 4.4F, 0.36F, Jukebox.PALE);
            end -= c.width(text) * 0.36F + 2.5F;
        }
        boolean named = !song.artist().equals(known);
        c.tight(song.title(), left, y + (named ? 2 : 3.9F), 0.46F, end - left, Jukebox.INK);
        if (named) c.text(c.fit(song.artist(), 0.35F, end - left), left, y + 6.9F, 0.35F, Jukebox.PALE);
    }

    private List<Song> by(String artist) {
        return phone.music.songs().stream().filter(song -> song.artist().equals(artist)).toList();
    }

    private float artists(Canvas c, float y) {
        Map<String, Song> all = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        // Each has the disc of the first song.
        for (Album album : phone.music.albums()) for (Song song : album.songs()) all.putIfAbsent(song.artist(), song);
        int i = 0;
        for (Map.Entry<String, Song> one : all.entrySet()) plain(c, i++, y, Jukebox.of(one.getValue()), null, 0, one.getKey(), count(by(one.getKey()).size()), () -> go(null, one.getKey()));
        return y + (all.size() + CARDS - 1) / CARDS * ROW;
    }

    /** A card that leads to more of them, with a disc or a letter on it. */
    private void plain(Canvas c, int i, float y, Jukebox.@Nullable Vinyl look, @Nullable String letter, int color, String title, String more, Runnable open) {
        float wide = (Canvas.WIDTH - 2 * SIDE + 2) / CARDS - 2, x = Canvas.X + SIDE + i % CARDS * (wide + 2);
        y += i / CARDS * ROW;
        if (!seen(y, ROW)) return;
        Jukebox.card(c, x, y, wide, CARD_HIGH, c.lit(c.spot(x, y, wide, ROW, open)));
        if (look != null) Jukebox.disc(c, look, x + 1.2F + 5.25F, y + CARD_HIGH / 2, 4.6F, 0);
        else Jukebox.code(c, letter, x + 1.2F, y + 1.2F, 10.5F, CARD_HIGH - 2.4F, color);
        float left = x + 13.9F, room = x + wide - 7.5F - left;
        c.tight(title, left, y + 2, 0.46F, room, Jukebox.INK);
        c.text(c.fit(more, 0.35F, room), left, y + 6.9F, 0.35F, Jukebox.PALE);
        c.mark(Canvas.Mark.NEXT, x + wide - 5.6F, y + CARD_HIGH / 2 - 2, 4, Jukebox.PALE);
    }

    private float search(Canvas c, float y) {
        String text = search.text.strip().toLowerCase(Locale.ROOT);
        List<Album> discs = phone.music.albums();
        if (text.isEmpty()) {
            for (int i = 0; i < discs.size(); i++) {
                Album album = discs.get(i);
                plain(c, i, y, null, phone.music.letter(album), Jukebox.tab(album), album.title(), album.artist(), () -> go(album, ""));
            }
            return y + (discs.size() + CARDS - 1) / CARDS * ROW;
        }
        // What's on the cards comes first, then what starts with it, and then what has it anywhere.
        Set<Song> found = new LinkedHashSet<>();
        List<Song> all = phone.music.songs();
        if (text.matches("[a-z]\\d+")) for (Song song : all) if (phone.music.code(song).equalsIgnoreCase(text)) found.add(song);
        for (Song song : all) if (song.title().toLowerCase(Locale.ROOT).startsWith(text)) found.add(song);
        for (Song song : all) if ((song.title() + "\n" + song.artist() + "\n" + song.album().title()).toLowerCase(Locale.ROOT).contains(text)) found.add(song);
        if (found.isEmpty()) c.lines(Canvas.say("no_results"), 78, 0.5F, Jukebox.FADED);
        int i = 0;
        for (Song song : found) card(c, i++, y, phone.music.code(song), song, null, false, () -> phone.music.play(List.of(song), 0));
        return y + (found.size() + CARDS - 1) / CARDS * ROW;
    }

    // ---------------------------------------------------------------- the keys at the bottom

    private void bars(Canvas c, @Nullable Song song) {
        float from = song == null ? BAR - 3 : MINI;
        // A finger between them doesn't press what's below.
        c.spot(Canvas.X, from, Canvas.WIDTH, Canvas.BOTTOM - from, () -> {
        });
        rest(c, song, more());
        if (song != null) {
            c.spot(Canvas.X, MINI - 6, Canvas.WIDTH, MINI_HIGH + 6, () -> full = true);
            Jukebox.Vinyl look = Jukebox.of(stands);
            float middle = LEFT + 10, radius = 9.4F;
            c.clip(Canvas.TOP, MINI);
            Jukebox.disc(c, look, middle, MINI + 1 + (1 - up) * 11 - (1 - power) * 1.2F, radius, turn);
            c.clip();
            Jukebox.slot(c, middle, MINI, radius * 1.9F);
            float room = LINE - 24;
            c.tight(song.title(), LEFT, MINI + 2.6F, 0.44F, room, Jukebox.CREAM);
            c.text(c.fit(song.artist(), 0.35F, room), LEFT, MINI + 7.3F, 0.35F, Jukebox.FADED);
            Jukebox.push(c, phone.music.playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, LEFT + LINE - 15.5F, MINI + MINI_HIGH / 2 - 0.4F, 4.3F, phone.music::toggle);
            Jukebox.push(c, Canvas.Mark.SKIP, LEFT + LINE - 4.3F, MINI + MINI_HIGH / 2 - 0.4F, 4.3F, phone.music::skip);
        }
        int count = Tab.values().length;
        float all = Math.min(Canvas.WIDTH - 2 * SIDE, Canvas.TABS), wide = (all - (count - 1) * 1.8F) / count, x = Canvas.MIDDLE - all / 2;
        for (Tab one : Tab.values()) {
            Jukebox.key(c, x, BAR, wide, HIGH, one == tab, () -> to(one), (left, above, high) -> {
                float size = 5.4F, middle = left + wide / 2, at = above + 1.1F;
                if (one.mark != null) c.mark(one.mark, middle - size / 2, at, size, Jukebox.INK);
                else {
                    c.disc(middle, at + size / 2, size / 2, Jukebox.INK);
                    c.disc(middle, at + size / 2, size * 0.2F, one == tab ? Jukebox.LAMP : Jukebox.CREAM);
                    c.disc(middle, at + size / 2, size * 0.07F, Jukebox.INK);
                }
                String text = one.title();
                float small = Math.min(0.27F, (wide - 1) / c.boldWidth(text));
                c.boldCentered(text, middle, above + high - 1.1F - 7 * small, small, Jukebox.INK);
            });
            x += wide + 1.8F;
        }
    }

    // ---------------------------------------------------------------- the front, with the song that's playing

    private void front(Canvas c, Song song) {
        Music music = phone.music;
        Jukebox.Vinyl look = Jukebox.of(stands);
        int light = look.light();
        if (backed && pull.part == 1) Jukebox.wood(c, Canvas.TOP + 1, Canvas.BOTTOM - 1);
        else Jukebox.wood(c);
        c.box(Canvas.MIDDLE - 5, Canvas.TOP + 0.4F, 10, 1, 0.5F, 0x80FFF1D8);
        if (lists) next(c, song);
        else {
            float x = Canvas.MIDDLE - WINDOW / 2, high = STAND - WINDOW_TOP, beat = 0.9F + 0.1F * (float) Math.sin(Util.getMeasuringTimeMs() / 460.0);
            Jukebox.arch(c, x, WINDOW_TOP, WINDOW, high, light, power * beat);
            c.glow(Canvas.MIDDLE, 55, WINDOW / 2 - 0.5F, Math.round(0xB8 * power * beat) << 24 | light & 0xFFFFFF);
            // Its lower part is in the slot. The next one waits until it's all the way down.
            float y = STAND + 9.5F - LARGE - (1 - power) * 5 + (1 - up) * 2 * LARGE;
            c.clip(Canvas.Y, STAND);
            Jukebox.disc(c, look, Canvas.MIDDLE, y, LARGE, turn);
            Jukebox.notes(c, Canvas.MIDDLE, WINDOW, STAND - 3, WINDOW_TOP + 9, power);
            c.clip();
            stand(c, more());
            Jukebox.slot(c, Canvas.MIDDLE, STAND, LARGE * 1.96F);
            title(c, song, LEFT, STAND + 4, LINE, true);
        }

        double at = grab == Grab.FAR ? wanted * song.seconds() : Math.min(music.position(), song.seconds());
        Jukebox.groove(c, LEFT, FAR, LINE, (float) (at / song.seconds()), light, grab == Grab.FAR);
        c.text(length(at), LEFT, FAR + 2.8F, 0.32F, Jukebox.FADED);
        c.right("-" + length(song.seconds() - at), LEFT + LINE, FAR + 2.8F, 0.32F, Jukebox.FADED);

        Jukebox.push(c, Canvas.Mark.REWIND, Canvas.MIDDLE - 20, KEYS, 6.4F, music::rewind);
        Jukebox.push(c, music.playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, Canvas.MIDDLE, KEYS, 8.4F, music::toggle);
        Jukebox.push(c, Canvas.Mark.SKIP, Canvas.MIDDLE + 20, KEYS, 6.4F, music::skip);

        c.mark(Canvas.Mark.SPEAKER, LEFT - 0.6F, LOUD - 2, 4, Jukebox.FADED);
        c.mark(Canvas.Mark.SOUND, LEFT + LINE - 3.6F, LOUD - 2, 4, Jukebox.FADED);
        Jukebox.grille(c, LEFT + 7, LOUD, LINE - 14, grab == Grab.LOUD ? 5.4F : 4.6F, phone.settings.muted() ? 0 : phone.settings.volume(), light);

        Music.Repeat repeat = music.repeat();
        choice(c, Canvas.Mark.SHUFFLE, Canvas.MIDDLE - 21, music.shuffles(), "", () -> music.shuffles(!music.shuffles()));
        choice(c, Canvas.Mark.REPEAT, Canvas.MIDDLE, repeat != Music.Repeat.OFF, repeat == Music.Repeat.ONE ? "1" : "", music::again);
        choice(c, Canvas.Mark.LIST, Canvas.MIDDLE + 21, lists, "", () -> {
            lists = !lists;
            next.at = 0;
        });
    }

    /** The card of the song that's playing, with the star to keep it. */
    private void title(Canvas c, Song song, float x, float y, float wide, boolean coded) {
        float size = coded ? 0.52F : 0.47F, high = 13.5F, left = x + 3.4F, star = x + wide - 10.4F;
        Jukebox.card(c, x, y, wide, high, false);
        if (coded) {
            Jukebox.code(c, phone.music.code(song), x + 1.4F, y + 1.4F, 11.4F, high - 2.8F, Jukebox.tab(song.album()));
            left += 12.4F;
        }
        c.tight(song.title(), left, y + 2.6F + (0.52F - size) * 4, size, star - left - 0.5F, Jukebox.INK);
        c.text(c.fit(song.artist(), 0.4F, star - left), left, y + 8.2F, 0.4F, Jukebox.PALE);
        boolean loves = phone.music.loves(song), lit = c.lit(c.spot(star, y, 10.4F, high, () -> phone.music.love(song)));
        c.mark(loves ? Canvas.Mark.STAR : Canvas.Mark.STAR_OUT, star + 1.8F, y + high / 2 - 3.2F, 6.4F, loves ? 0xFFE59A12 : lit ? Jukebox.INK : Jukebox.PALE);
    }

    private static void choice(Canvas c, Canvas.Mark mark, float x, boolean on, String more, Runnable action) {
        Jukebox.key(c, x - 8.5F, 143.2F, 17, 8.8F, on, action, (left, y, high) -> {
            c.mark(mark, x - 2.8F, y + (high - 5.6F) / 2, 5.6F, Jukebox.INK);
            if (!more.isEmpty()) c.boldCentered(more, x + 5.6F, y + (high - 7 * 0.4F) / 2, 0.4F, Jukebox.INK);
        });
    }

    private void next(Canvas c, Song song) {
        float radius = 7.4F;
        Jukebox.disc(c, Jukebox.of(song), LEFT + radius, Canvas.TOP + 13.2F, radius, turn);
        title(c, song, LEFT + 2 * radius + 2.4F, Canvas.TOP + 6.5F, LINE - 2 * radius - 2.4F, false);
        List<Song> all = phone.music.next();
        c.bold(Canvas.say("playing_next"), LEFT, 39.5F, 0.46F, Jukebox.CREAM);
        next.fit(all.size() * NEXT, LIST_TO - LIST_FROM);
        c.clip(LIST_FROM, LIST_TO);
        for (int i = 0; i < all.size(); i++) {
            int further = i;
            Song one = all.get(i);
            float y = LIST_FROM + i * NEXT - next.at, high = NEXT - 1.2F, left = LEFT + 13.4F;
            if (y + NEXT <= LIST_FROM || y >= LIST_TO) continue;
            Jukebox.card(c, LEFT, y, LINE, high, c.lit(c.spot(LEFT, y, LINE, NEXT, () -> phone.music.jump(further))));
            Jukebox.code(c, phone.music.code(one), LEFT + 1.2F, y + 1.2F, 10, high - 2.4F, Jukebox.tab(one.album()));
            c.tight(one.title(), left, y + 1.6F, 0.44F, LEFT + LINE - 2 - left, Jukebox.INK);
            c.text(c.fit(one.artist(), 0.34F, LEFT + LINE - 2 - left), left, y + 6.2F, 0.34F, Jukebox.PALE);
        }
        c.clip();
    }

    // ---------------------------------------------------------------- also outside of the app

    /** One of the buttons that are only a picture. */
    private static void press(Canvas c, Canvas.Mark mark, float x, float y, float size, @Nullable Runnable action) {
        boolean lit = action != null && c.lit(c.spot(x - size * 0.7F, y - size * 0.8F, size * 1.4F, size * 1.6F, action));
        c.mark(mark, x - size / 2, y - size / 2, size, action == null ? 0x4DFFFFFF : lit ? 0xB0FFFFFF : Canvas.WHITE);
    }

    /** How much of something there is, which gets thicker under a finger. */
    private static void bar(Canvas c, float x, float y, float wide, float part, boolean held) {
        float high = held ? 2.6F : 1.5F, full = wide * Math.clamp(part, 0, 1);
        c.box(x, y - high / 2, wide, high, high / 2, 0x40FFFFFF);
        if (full > 0.1F) c.part(x, y - high / 2, wide, high, high / 2, x, y - high / 2, x + full, y + high / 2, held ? Canvas.WHITE : 0xD9FFFFFF);
    }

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
