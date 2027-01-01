package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** The App Store, for the apps that don't come with the phone: something for today, the games, everything else by what it's for, and a search. */
final class StorePage extends Page {
    private enum Tab {
        TODAY(Canvas.Mark.TODAY), GAMES(Canvas.Mark.ROCKET), APPS(Canvas.Mark.LAYERS), SEARCH(Canvas.Mark.SEARCH);

        final Canvas.Mark mark;

        Tab(Canvas.Mark mark) {
            this.mark = mark;
        }

        String title() {
            return Canvas.say("store." + name().toLowerCase(Locale.ROOT));
        }
    }

    private static final List<App> ALL = Stream.of(App.values()).filter(App::extra).toList();
    private static final List<App.Group> GROUPS = List.of(App.Group.SOCIAL, App.Group.STREAMING, App.Group.ENTERTAINMENT, App.Group.PRODUCTIVITY, App.Group.CREATIVITY, App.Group.EDUCATION, App.Group.SHOPPING);
    static final float ROW = 18, SIDE = 4, BAR = Canvas.BOTTOM - 16.5F, HIGH = 12, CARD = 54;
    private static final int CARDS = 5;
    private Tab tab = Tab.TODAY;
    private @Nullable App open;
    private float before;
    private final Field search = new Field(24);

    /** What it's opened with to show an app. */
    static final String SHOW = "show:";

    StorePage(Phone phone) {
        super(phone, App.STORE);
    }

    // ---------------------------------------------------------------- getting around

    void show(App app) {
        if (open == null) before = scroll.at;
        open = app;
        search.focused = false;
        scroll.at = 0;
    }

    private void to(Tab other) {
        search.focused = other == Tab.SEARCH && tab == Tab.SEARCH;
        tab = other;
        open = null;
        scroll.at = 0;
    }

    @Override
    boolean back() {
        if (open != null) {
            open = null;
            // The list knows how long it is once it's drawn, and until then it may be anywhere.
            scroll.most = Float.MAX_VALUE;
            scroll.at = before;
        } else if (tab == Tab.SEARCH && (search.focused || !search.text.isEmpty())) {
            search.set("", false);
            search.focused = false;
        } else return false;
        return true;
    }

    @Override
    void closed() {
        search.focused = false;
    }

    @Override
    boolean typing() {
        return search.focused && tab == Tab.SEARCH && open == null;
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

    // ---------------------------------------------------------------- about the apps

    static String about(App app) {
        return Canvas.say("about." + app.id);
    }

    @Override
    void start(String how) {
        if (how.startsWith(SHOW)) for (App app : ALL) if (app.id.equals(how.substring(SHOW.length()))) show(app);
    }

    /** The colors behind the large one at the top. */
    static int[] colors(App app) {
        return switch (app) {
            case YOUTUBE -> new int[]{0xFFFF4A5F, 0xFF9E0420};
            case TIKTOK -> new int[]{0xFF2A8F93, 0xFF7A1734};
            case INSTAGRAM -> new int[]{0xFFC02BD0, 0xFFF0582E};
            case CHATGPT, CAPCUT, APPLETV, NYTGAMES -> new int[]{0xFF56565C, 0xFF161618};
            case CLAUDE -> new int[]{0xFFE08A68, 0xFFB4502E};
            case GEMINI -> new int[]{0xFF6FA8FF, 0xFF7B4FD6};
            case GMAIL -> new int[]{0xFFEF6A5E, 0xFF3C68C8};
            case VOICE -> new int[]{0xFF4CC98E, 0xFF0B7F4A};
            case SNAPCHAT -> new int[]{0xFFF0CF1C, 0xFFD98F00};
            case TWITCH -> new int[]{0xFFA970FF, 0xFF4B1FA3};
            case APPLEMUSIC -> new int[]{0xFFFF4A68, 0xFFB3062E};
            case SPOTIFY -> new int[]{0xFF1ED760, 0xFF0A5A2A};
            case YTMUSIC -> new int[]{0xFFFF4A5F, 0xFF5A0A18};
            case NETFLIX -> new int[]{0xFFC4141C, 0xFF3A0508};
            case PRIME -> new int[]{0xFF2C9BE8, 0xFF0B3A6B};
            case DISNEY -> new int[]{0xFF1F5FA8, 0xFF07123F};
            case HULU -> new int[]{0xFF1FD07C, 0xFF07603A};
            case MAX -> new int[]{0xFF5A4BE0, 0xFF120A52};
            case PEACOCK -> new int[]{0xFFF2A93B, 0xFF7A2E9E};
            case PARAMOUNT -> new int[]{0xFF2F7BFF, 0xFF0A2F9A};
            case CRUNCHYROLL -> new int[]{0xFFFF8A3C, 0xFFC2410C};
            case TUBI -> new int[]{0xFF9B3CFF, 0xFF3F0A8C};
            case PLUTO -> new int[]{0xFF3B3B8F, 0xFF0E0E38};
            case CHESS -> new int[]{0xFF86B558, 0xFF3C5A22};
            case GEOMETRY -> new int[]{0xFF3CC8F0, 0xFF1B4FC0};
            case ROBLOX -> new int[]{0xFF4A78FF, 0xFF16246B};
            case BLOCKS -> new int[]{0xFF3F7BFF, 0xFFB13CE8};
            case MINECRAFT -> new int[]{0xFF6CC349, 0xFF66412C};
            case AMAZON -> new int[]{0xFFFFB13D, 0xFF22405C};
            case DOORDASH -> new int[]{0xFFFF5A3C, 0xFFB31B0B};
            case UBER -> new int[]{0xFF4A4A50, 0xFF0C0C0E};
            case UBEREATS -> new int[]{0xFF1FD37C, 0xFF04733D};
            case DUOLINGO -> new int[]{0xFF6BD91C, 0xFF2C8A00};
            case LIBBY -> new int[]{0xFFB4506E, 0xFF5B1C3A};
            default -> new int[]{0xFF7C86FF, 0xFF3540B8};
        };
    }

    /** Whoever makes it. */
    private static String maker(App app) {
        return switch (app) {
            case YOUTUBE, GEMINI, GMAIL, VOICE, YTMUSIC -> "Google";
            case TIKTOK, CAPCUT -> "ByteDance";
            case INSTAGRAM -> "Meta";
            case CHATGPT -> "OpenAI";
            case CLAUDE -> "Anthropic";
            case SNAPCHAT -> "Snap";
            case TWITCH, PRIME, AMAZON -> "Amazon";
            case NETFLIX -> "Netflix";
            case SPOTIFY -> "Spotify";
            case DISNEY, HULU -> "Disney";
            case MAX -> "HBO";
            case PEACOCK -> "Peacock TV";
            case PARAMOUNT, PLUTO -> "Paramount";
            case APPLETV, APPLEMUSIC -> "Apple";
            case CRUNCHYROLL -> "Crunchyroll";
            case TUBI -> "Tubi";
            case CHESS -> "Chess.com";
            case NYTGAMES -> "NY Times";
            case GEOMETRY -> "RobTop";
            case ROBLOX -> "Roblox";
            case BLOCKS -> "OddSense";
            case MINECRAFT -> "Mojang";
            case DOORDASH -> "DoorDash";
            case UBER, UBEREATS -> "Uber";
            case DUOLINGO -> "Duolingo";
            case LIBBY -> "OverDrive";
            default -> "Discord";
        };
    }

    /** What's in the large cards today: every day other ones, and never one that's here already as long as there are enough. */
    static List<App> today(Phone phone) {
        List<App> left = new ArrayList<>(ALL), today = new ArrayList<>();
        java.util.Random random = new java.util.Random(LocalDate.now().toEpochDay());
        java.util.Collections.shuffle(left, random);
        left.sort(java.util.Comparator.comparing(phone::has));
        App.Group last = null;
        while (today.size() < CARDS && !left.isEmpty()) {
            App.Group not = last;
            App next = left.stream().filter(app -> app.group != not).findFirst().orElse(left.getFirst());
            left.remove(next);
            today.add(next);
            last = next.group;
        }
        return today;
    }

    // ---------------------------------------------------------------- drawing

    private List<App> cards = List.of();
    private long day = -1;

    @Override
    void opened() {
        // They don't jump around while somebody's looking at them.
        day = -1;
    }

    @Override
    void draw(Canvas c) {
        c.back();
        if (open != null) {
            one(c, open);
            bar(c);
            return;
        }
        if (day != LocalDate.now().toEpochDay()) {
            day = LocalDate.now().toEpochDay();
            cards = today(phone);
        }
        float top = tab == Tab.SEARCH ? Canvas.LARGE + 12 : tab == Tab.TODAY ? Canvas.LARGE + 1 : Canvas.LARGE, y = top + 1 - scroll.at, from = y;
        c.clip(top, Canvas.BOTTOM);
        y = switch (tab) {
            case TODAY -> day(c, y);
            case GAMES -> list(c, games(), y + 1);
            case APPS -> groups(c, y);
            case SEARCH -> found(c, y);
        };
        scroll.fit(y - from + 5 + Canvas.BOTTOM - BAR, Canvas.BOTTOM - top);
        c.clip();
        c.large(tab.title());
        if (tab == Tab.TODAY) c.boldRight(java.time.format.DateTimeFormatter.ofPattern("MMMM d", Locale.US).format(LocalDate.now()), Canvas.RIGHT - SIDE, Canvas.TOP + 6.4F, 0.42F, Canvas.SOFT);
        if (tab == Tab.SEARCH) {
            c.rect(Canvas.X, Canvas.LARGE - 0.1F, Canvas.WIDTH, 12, Canvas.BACK);
            c.spot(Canvas.X + SIDE, Canvas.LARGE + 0.5F, Canvas.WIDTH - 2 * SIDE, 10, () -> search.focused = true);
            c.box(Canvas.X + SIDE, Canvas.LARGE + 0.5F, Canvas.WIDTH - 2 * SIDE, 9.5F, 4.75F, Canvas.FILL);
            c.mark(Canvas.Mark.SEARCH, Canvas.X + SIDE + 3, Canvas.LARGE + 2.7F, 5, Canvas.SOFT);
            search.draw(c, Canvas.X + SIDE + 6, Canvas.LARGE + 0.5F, Canvas.WIDTH - 2 * SIDE - 8, 9.5F, Canvas.say("search_store"), 0);
        }
        bar(c);
    }

    private static List<App> games() {
        return ALL.stream().filter(app -> app.group == App.Group.GAMES).toList();
    }

    private void bar(Canvas c) {
        float from = BAR - 8;
        c.fade(Canvas.X, from, Canvas.WIDTH, Canvas.BOTTOM - from, 0, Canvas.BACK & 0xFFFFFF, Canvas.BACK & 0xFFFFFF | 0xB8000000, Canvas.BACK & 0xFFFFFF | 0xF0000000);
        // A finger between them doesn't press what's below.
        c.spot(Canvas.X, from + 8, Canvas.WIDTH, Canvas.BOTTOM - from - 8, () -> {
        });
        float x = Canvas.X + SIDE, wide = 49.5F, part = wide / 3;
        c.glass(x, BAR, wide, HIGH, HIGH / 2, Canvas.bar(false));
        for (Tab one : new Tab[]{Tab.TODAY, Tab.GAMES, Tab.APPS}) {
            boolean on = tab == one, lit = c.lit(c.spot(x, BAR, part, HIGH, () -> to(one)));
            if (on || lit) c.box(x + 0.8F, BAR + 0.8F, part - 1.6F, HIGH - 1.6F, HIGH / 2 - 0.8F, (on ? 0x24000000 : 0x14000000) | Canvas.INK & 0xFFFFFF);
            c.mark(one.mark, x + part / 2 - 2.6F, BAR + 1.5F, 5.2F, on ? Canvas.BLUE : Canvas.INK);
            c.boldCentered(one.title(), x + part / 2, BAR + 7.6F, 0.28F, on ? Canvas.BLUE : Canvas.INK);
            x += part;
        }
        x = Canvas.RIGHT - SIDE - HIGH;
        boolean lit = c.lit(c.spot(x, BAR, HIGH, HIGH, () -> to(Tab.SEARCH)));
        c.glass(x, BAR, HIGH, HIGH, HIGH / 2, Canvas.bar(lit));
        c.mark(Canvas.Mark.SEARCH, x + 3.2F, BAR + 3.2F, 5.6F, tab == Tab.SEARCH ? Canvas.BLUE : Canvas.INK);
    }

    private static boolean seen(float y, float high) {
        return y + high > Canvas.TOP && y < Canvas.BOTTOM;
    }

    private float day(Canvas c, float y) {
        int across = Canvas.columns(1);
        float wide = (Canvas.WIDTH - 2 * SIDE + 4) / across - 4;
        for (int i = 0; i < cards.size(); i++) {
            float top = y + i / across * (CARD + 5);
            if (seen(top, CARD)) card(c, cards.get(i), Canvas.X + SIDE + i % across * (wide + 4), top, wide);
        }
        return y + (cards.size() + across - 1) / across * (CARD + 5) - 5;
    }

    /** Large, in the app's own colors, with its icon again as a soft pattern. */
    private void card(Canvas c, App app, float left, float y, float wide) {
        c.spot(left, y, wide, CARD, () -> show(app));
        c.fade(left, y, wide, CARD, 6, colors(app));
        c.rim(left, y, wide, CARD, 6, 0.5F);
        c.bold(app.group.title().toUpperCase(Locale.ROOT), left + 5, y + 4.5F, 0.33F, 0xB3FFFFFF);
        c.bold(c.boldFit(about(app), 0.62F, wide - 10), left + 5, y + 8.8F, 0.62F, Canvas.WHITE);
        c.icon(app, left + wide / 2 - 9, y + 17.5F, 18);
        float below = y + CARD - 14.5F;
        c.part(left, y, wide, CARD, 6, left, below, left + wide, y + CARD, 0x2E000000);
        c.icon(app, left + 4, below + 2.5F, 9.5F);
        c.bold(app.title(), left + 16.5F, below + 3.3F, 0.42F, Canvas.WHITE);
        c.text(maker(app), left + 16.5F, below + 8, 0.34F, 0xBFFFFFFF);
        get(c, app, left + wide - 4, below + 7.2F, 0x40FFFFFF, Canvas.WHITE);
    }

    private float list(Canvas c, List<App> apps, float y) {
        // Next to each other in the order somebody reads.
        int across = Canvas.columns(1), rows = (apps.size() + across - 1) / across;
        float wide = (Canvas.WIDTH - 2 * SIDE + 8) / across - 8;
        for (int i = 0; i < apps.size(); i++) {
            float top = y + i / across * ROW;
            if (seen(top, ROW)) row(c, apps.get(i), Canvas.X + SIDE + i % across * (wide + 8), top, wide, i / across < rows - 1);
        }
        return y + rows * ROW;
    }

    private void row(Canvas c, App app, float left, float y, float wide, boolean line) {
        if (c.lit(c.spot(left - SIDE, y, wide + 2 * SIDE, ROW, () -> show(app)))) c.rect(left - SIDE, y, wide + 2 * SIDE, ROW, Canvas.FILL);
        c.icon(app, left, y + 2.5F, 13);
        float room = wide - 16 - 16.5F;
        bold(c, app.title(), left + 16.5F, y + 4.4F, 0.46F, room, Canvas.INK);
        text(c, about(app), left + 16.5F, y + 10.2F, 0.37F, room, Canvas.SOFT);
        get(c, app, left + wide, y + ROW / 2, Canvas.FILL, Canvas.BLUE);
        if (line) c.rect(left + 16.5F, y + ROW - 0.25F, wide - 16.5F, 0.25F, Canvas.LINE);
    }

    /** A little smaller before anything's cut off. */
    private static void bold(Canvas c, String text, float x, float y, float size, float room, int color) {
        float fits = Within.of(room * 0.99F / Math.max(1, c.boldWidth(text)), size * 0.75F, size);
        c.bold(c.boldFit(text, fits, room), x, y + (size - fits) * 4, fits, color);
    }

    private static void text(Canvas c, String text, float x, float y, float size, float room, int color) {
        float fits = Within.of(room * 0.99F / Math.max(1, c.width(text)), size * 0.75F, size);
        c.text(c.fit(text, fits, room), x, y + (size - fits) * 4, fits, color);
    }

    private float groups(Canvas c, float y) {
        for (App.Group group : GROUPS) {
            List<App> apps = ALL.stream().filter(app -> app.group == group).toList();
            if (apps.isEmpty()) continue;
            if (seen(y, 8)) c.bold(group.title(), Canvas.X + SIDE, y + 1, 0.58F, Canvas.INK);
            y = list(c, apps, y + 8) + 5;
        }
        return y - 5;
    }

    private float found(Canvas c, float y) {
        String word = search.text.strip().toLowerCase(Locale.ROOT);
        if (word.isEmpty()) {
            c.bold(Canvas.say("discover"), Canvas.X + SIDE, y + 1, 0.58F, Canvas.INK);
            y += 9;
            // Two next to each other, or more where there's room, for each thing they're for.
            int across = Canvas.columns(2);
            float wide = (Canvas.WIDTH - 2 * SIDE + 3) / across - 3, high = 24;
            List<App.Group> all = new ArrayList<>(GROUPS);
            all.add(1, App.Group.GAMES);
            for (int i = 0; i < all.size(); i++) {
                App.Group group = all.get(i);
                float x = Canvas.X + SIDE + i % across * (wide + 3), top = y + i / across * (high + 3);
                if (!seen(top, high)) continue;
                App first = ALL.stream().filter(app -> app.group == group).findFirst().orElse(App.DISCORD);
                boolean lit = c.lit(c.spot(x, top, wide, high, () -> search.set(group.title(), false)));
                c.fade(x, top, wide, high, 5, colors(first));
                if (lit) c.box(x, top, wide, high, 5, 0x1FFFFFFF);
                c.rim(x, top, wide, high, 5, 0.5F);
                c.icon(first, x + wide - 13.5F, top + 3, 10.5F);
                bold(c, group.title(), x + 3.5F, top + high - 6.4F, 0.42F, wide - 6, Canvas.WHITE);
            }
            return y + (all.size() + across - 1) / across * (high + 3) - 3;
        }
        List<App> all = ALL.stream().filter(app -> (app.title() + "\n" + about(app) + "\n" + app.group.title() + "\n" + maker(app)).toLowerCase(Locale.ROOT).contains(word))
            .sorted(java.util.Comparator.comparing(app -> !app.title().toLowerCase(Locale.ROOT).startsWith(word))).toList();
        if (all.isEmpty()) c.boldCentered(Canvas.say("no_results"), Canvas.MIDDLE, 75, 0.6F, Canvas.SOFT);
        return list(c, all, y);
    }

    /** The button to get it or open it, or how far it is. */
    private void get(Canvas c, App app, float right, float middle, int color, int text) {
        float part = phone.home.arrived(app), wide = 14, high = 8, x = right - wide;
        if (part < 1) {
            c.ring(x + wide / 2, middle, 3.4F, 0.8F, part, text);
            c.box(x + wide / 2 - 1.1F, middle - 1.1F, 2.2F, 2.2F, 0.5F, text);
            return;
        }
        boolean has = phone.has(app), lit = c.lit(c.spot(x - 2, middle - high / 2 - 2, wide + 4, high + 4, () -> {
            if (has) phone.open(app);
            else phone.home.install(app);
        }));
        c.box(x, middle - high / 2, wide, high, high / 2, lit ? Canvas.mix(color, Canvas.WHITE, 0.25F) : color);
        c.boldCentered(Canvas.say(has ? "open" : "get"), x + wide / 2, middle - 1.55F, 0.44F, text);
    }

    private void one(Canvas c, App app) {
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        float y = Canvas.LIST + 5 - scroll.at, from = y, left = Canvas.X + SIDE + 1;
        c.icon(app, left, y, 24);
        bold(c, app.title(), left + 28, y + 1.5F, 0.62F, 37, Canvas.INK);
        text(c, about(app), left + 28, y + 8.8F, 0.38F, 37, Canvas.SOFT);
        get(c, app, left + 28 + 14, y + 20, Canvas.BLUE, Canvas.WHITE);
        y += 31;
        c.rect(left, y, Canvas.WIDTH - 2 * SIDE - 2, 0.25F, Canvas.LINE);
        String[] heads = {"category", "developer", "account"};
        String[] values = {app.group.title(), maker(app), Canvas.say(app.site == null ? "none" : app.site.needsAccount() ? "required" : "optional")};
        float each = (Canvas.WIDTH - 2 * SIDE) / 3F;
        for (int i = 0; i < 3; i++) {
            float middle = Canvas.X + SIDE + each * (i + 0.5F);
            c.boldCentered(Canvas.say(heads[i]), middle, y + 4, 0.27F, Canvas.SOFT);
            float size = Math.clamp((each - 2) / Math.max(1, c.boldWidth(values[i])), 0.28F, 0.36F);
            c.boldCentered(c.boldFit(values[i], size, each - 1), middle, y + 9 + (0.36F - size) * 4, size, Canvas.INK);
            if (i > 0) c.rect(Canvas.X + SIDE + each * i, y + 4, 0.25F, 9, Canvas.LINE);
        }
        c.rect(left, y + 17, Canvas.WIDTH - 2 * SIDE - 2, 0.25F, Canvas.LINE);
        y += 23;
        // Others of the same kind.
        List<App> more = ALL.stream().filter(other -> other != app && other.group == app.group).toList();
        if (phone.has(app) && phone.home.arrived(app) == 1) {
            c.button(Canvas.say("delete_app"), y, Canvas.CARD, () -> phone.delete(app));
            y += 19;
        }
        if (!more.isEmpty()) {
            c.bold(Canvas.say("more_like_this"), Canvas.X + SIDE, y + 1, 0.58F, Canvas.INK);
            y = list(c, more, y + 8);
        }
        scroll.fit(y - from + 5 + 5 + Canvas.BOTTOM - BAR, Canvas.BOTTOM - Canvas.LIST);
        c.clip();
        c.title("", phone::back);
    }
}
