package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.far.Bit;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Cubit, with its bar at the bottom. Each of its five places is a view, and what's opened in there comes on top of it and stays there while somebody's
 * looking at another one. What {@link Feed} knows is all there is to see.
 */
final class CubitPage extends Page {
    /** Royal blue. */
    static final int COLOR = 0xFF4169E1;
    static final float BAR = Canvas.BOTTOM - 16.5F, HIGH = 12, SIDE = 4, ROW = 14.5F;
    /** Why something can be reported. */
    static final List<String> REASONS = List.of("rude", "unsafe", "spam", "other");

    enum Tab {
        HOME(Canvas.Mark.HOUSE), EXPLORE(Canvas.Mark.SEARCH), NEW(Canvas.Mark.PLUS), REELS(Canvas.Mark.FILM), PROFILE(Canvas.Mark.PERSON_CIRCLE);

        final Canvas.Mark mark;

        Tab(Canvas.Mark mark) {
            this.mark = mark;
        }
    }

    /** One of the places in Cubit. What it doesn't care about does nothing. */
    abstract static class View {
        final CubitPage page;
        final Phone phone;
        final Feed feed;
        final Scroll scroll = new Scroll();
        final long[] frame = {0};

        View(CubitPage page) {
            this.page = page;
            phone = page.phone;
            feed = phone.feed;
        }

        abstract void draw(Canvas c);

        /** Whether the bar's below it. */
        boolean bar() {
            return true;
        }

        boolean night() {
            return false;
        }

        /** Whether it went back a step on its own. */
        boolean back() {
            return false;
        }

        /** It's not to be seen anymore, at least for now. */
        void rest() {
            Field field = field();
            if (field != null) field.focused = false;
        }

        /** Its place in the bar was pressed again. */
        void top() {
            scroll.at = 0;
        }

        boolean touches(Vector2f at) {
            return false;
        }

        void down(Vector2f at) {
        }

        void drag(Vector2f at) {
        }

        void up(Vector2f at) {
        }

        void slide(float by) {
            scroll.by(by);
        }

        void wheel(Vector2f at, double down) {
            slide((float) down * 14);
        }

        @Nullable Field field() {
            return null;
        }

        void typed() {
        }

        boolean key(KeyInput input) {
            Field field = field();
            if (field == null || !field.focused) return false;
            if (input.isEnter()) field.focused = false;
            else field.key(input);
            typed();
            return true;
        }
    }

    final Feed feed;
    private final Map<Tab, List<View>> views = new EnumMap<>(Tab.class);
    private Tab tab = Tab.HOME;
    private final Slide slide = new Slide();
    private @Nullable View before;
    final Popup popup = new Popup();
    private @Nullable CommentSheet comments;
    private final ShareSheet share;
    /** For a picture from before others could see it. Once each time the app is open. */
    private final Consent consent;
    private boolean told;
    private @Nullable Ask ask;
    /** What's being reported. */
    private @Nullable Bit reports;
    private final Pull reporting = new Pull();
    private final long[] frame = {0};

    CubitPage(Phone phone) {
        super(phone, App.CUBIT);
        feed = phone.feed;
        share = new ShareSheet(this);
        consent = new Consent(phone);
    }

    // ---------------------------------------------------------------- getting around

    private List<View> stack() {
        return views.computeIfAbsent(tab, one -> new ArrayList<>(List.of(switch (one) {
            case HOME -> new HomeView(this);
            case EXPLORE -> new ExploreView(this);
            case NEW -> new NewPost(this);
            case REELS -> new ReelsView(this);
            case PROFILE -> new ProfileView(this, feed.me(), true);
        })));
    }

    View view() {
        return stack().getLast();
    }

    /** One step deeper. */
    void go(View view) {
        view().rest();
        before = view();
        stack().add(view);
        slide.go(true);
    }

    void to(Tab other) {
        View was = view();
        if (other == tab) {
            if (stack().size() > 1) while (back()) if (stack().size() == 1) break;
            was = view();
            was.top();
            return;
        }
        was.rest();
        tab = other;
        slide.stop();
        before = null;
        if (stack().size() == 1) view().top();
    }

    /** It's on its way, which can be seen at home. */
    void posted() {
        view().rest();
        while (stack().size() > 1) stack().removeLast();
        tab = Tab.HOME;
        while (stack().size() > 1) stack().removeLast();
        view().top();
        before = null;
        slide.stop();
    }

    void person(UUID player) {
        if (player.equals(feed.me()) && tab == Tab.PROFILE && stack().size() == 1) return;
        close();
        go(new ProfileView(this, player, false));
    }

    void post(Bit post) {
        close();
        go(new PostsView(this, Canvas.say("cubit.post"), () -> feed.shows(post) ? List.of(post) : List.of(), post, null));
    }

    void live(Bit live) {
        close();
        go(new LiveView(this, live.id()));
    }

    /** To this player's own live, wherever that was opened, or to where one begins. */
    void desk() {
        close();
        for (Map.Entry<Tab, List<View>> one : views.entrySet()) for (View view : List.copyOf(one.getValue())) {
            if (!(view instanceof LiveDesk) || view == view()) continue;
            view().rest();
            tab = one.getKey();
            while (view() != view) stack().removeLast();
            before = null;
            slide.stop();
            return;
        }
        if (!(view() instanceof LiveDesk)) go(new LiveDesk(this));
    }

    @Override
    boolean back() {
        if (consent.close() || popup.close() || share.back() || tags != null && tags.close() || comments != null && comments.back()) return true;
        if (reports != null) {
            reports = null;
            return true;
        }
        if (ask != null) {
            ask.close();
            return true;
        }
        View now = view();
        if (now.back()) return true;
        if (stack().size() > 1) {
            now.rest();
            before = now;
            stack().removeLast();
            slide.go(false);
            return true;
        }
        if (tab == Tab.HOME) return false;
        to(Tab.HOME);
        return true;
    }

    /** Everything that's over the view goes away. */
    private void close() {
        popup.close();
        share.close();
        if (tags != null) tags.close();
        if (comments != null) comments.close();
        reports = null;
    }

    @Override
    void opened() {
        // What it says is in here now, and it would only cover the buttons.
        Notices.Notice banner = phone.notices.banner();
        if (banner != null && banner.app() == App.CUBIT) phone.notices.hide();
        feed.tick();
    }

    @Override
    void closed() {
        view().rest();
        close();
        ask = null;
        slide.stop();
        before = null;
        still();
    }

    /** @param how a post, a player, or the news, by whatever has opened it */
    @Override
    void start(String how) {
        close();
        if (how.equals("news")) go(new NewsView(this));
        else if (how.startsWith("new:")) {
            java.nio.file.Path photo = phone.photos.named(how.substring(4));
            to(Tab.NEW);
            if (photo != null && feed.game(photo)) go(new ComposeView(this, photo));
        }
        else if (how.equals("live")) desk();
        else if (how.startsWith("live:")) {
            if (!(view() instanceof LiveView now && now.id().equals(how.substring(5)))) go(new LiveView(this, how.substring(5)));
        } else if (how.startsWith("player:")) person(UUID.fromString(how.substring(7)));
        else if (how.startsWith("post:")) {
            String id = how.substring(5);
            go(new PostsView(this, Canvas.say("cubit.post"), () -> {
                // It may take a moment until it's here.
                feed.want(id);
                Bit post = feed.post(id);
                return post == null || !feed.shows(post) ? List.of() : List.of(post);
            }, null, null));
        }
        slide.stop();
    }

    // ---------------------------------------------------------------- what can be done with a post

    void talk(Bit post) {
        comments = new CommentSheet(this, post);
    }

    void share(Bit post) {
        share.open(post);
    }

    private @Nullable TagSheet tags;

    /** Who can be seen in a post. */
    void tags(Bit post) {
        tags(post.shot().video(), () -> feed.tags(post), null);
    }

    void tags(boolean video, Supplier<List<Bit.Tag>> who, @Nullable Consumer<Bit.Tag> away) {
        tags = new TagSheet(this, video, who, away);
    }

    private boolean tagged() {
        return tags != null && tags.isOpen();
    }

    void ask(Ask what) {
        ask = what;
    }

    /** What the three dots open, for a post and for a comment. */
    void more(Bit bit, float x, float y) {
        List<Popup.Choice> all = new ArrayList<>();
        boolean post = bit.kind() == Bit.Kind.POST;
        if (bit.kind() != Bit.Kind.COMMENT) all.add(new Popup.Choice(Canvas.Mark.SHARE, "share", () -> share(bit)));
        if (feed.mine(bit)) {
            if (feed.own(bit)) all.add(new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> ask(Ask.sure(Canvas.say(post ? "cubit.delete_post" : "cubit.delete_comment"), "", Canvas.say("delete"), () -> feed.remove(bit)))));
        } else {
            all.add(new Popup.Choice(Canvas.Mark.FLAG, "cubit.report", true, () -> reports = bit));
            all.add(new Popup.Choice(Canvas.Mark.EYE_OFF, "cubit.block", true, () -> block(bit.player())));
        }
        if (feed.cubit.decides() && !feed.mine(bit)) all.add(new Popup.Choice(Canvas.Mark.SHIELD, "cubit.remove", true, () -> remove(bit)));
        boolean up = y > 95;
        popup.open(x, up ? y - 4 : y + 4, up, all);
    }

    void report(Bit bit) {
        reports = bit;
    }

    void block(UUID player) {
        ask(Ask.sure(Canvas.say("cubit.block_name", feed.person(player).name()), "", Canvas.say("cubit.block"), () -> feed.block(player, true)));
    }

    /** Only OddSense can. */
    void remove(Bit bit) {
        ask(Ask.sure(Canvas.say(switch (bit.kind()) {
            case POST -> "cubit.remove_post";
            case LIVE -> "cubit.remove_live";
            case MEMBER -> "remove_photo_ask";
            default -> "cubit.remove_comment";
        }), Canvas.say("cubit.remove_info"), Canvas.say("cubit.remove"), () -> feed.rule(bit.id(), Bit.REMOVED)));
    }

    void ban(UUID player) {
        ask(Ask.sure(Canvas.say("cubit.ban_name", feed.person(player).name()), Canvas.say("cubit.ban_info"), Canvas.say("cubit.ban"), () -> feed.rule(player.toString(), Bit.BANNED)));
    }

    // ---------------------------------------------------------------- the one video that plays

    private @Nullable Film film;
    private @Nullable String filmed;
    /** Whether videos between posts have sound, too. */
    boolean sound;
    private long watched;

    /**
     * What a video looks like right now, or null as long as it isn't here. It plays for as long as somebody asks for that, and starts over at its end.
     *
     * @param goes whether it moves, and with sound or without
     */
    @Nullable GpuTextureView film(Bit post, boolean goes, boolean loud) {
        Media.Shot shot = feed.shot(post, true);
        feed.bring(post, true);
        if (shot.file == null) return null;
        if (!post.id().equals(filmed)) {
            still();
            filmed = post.id();
            try {
                film = new Film(feed.media.file(shot.file), phone.music.speaker, phone.settings::volume);
                film.muted = !loud;
            } catch (IOException e) {
                OPhone.LOG.info("A video in Cubit can't be played");
            }
        }
        if (film == null) return null;
        watched = Util.getMeasuringTimeMs();
        if (film.muted == loud) film.mute(!loud);
        if (goes && (!film.playing() || film.over())) film.play();
        else if (!goes && film.playing()) film.pause();
        return film.view();
    }

    /** From 0 to 1. */
    float filmed() {
        return film == null || film.seconds() <= 0 ? 0 : (float) Math.clamp(film.position() / film.seconds(), 0, 1);
    }

    private void still() {
        if (film != null) film.close();
        film = null;
        filmed = null;
    }

    /** All the time, also with the phone put away: nothing plays that nobody sees. */
    void watch() {
        if (film != null && Util.getMeasuringTimeMs() - watched > 400) still();
    }

    // ---------------------------------------------------------------- the finger and the keys

    private boolean free() {
        return phone.look().cubit && !consent.isOpen() && ask == null && reports == null && !popup.isOpen() && !share.isOpen() && !tagged();
    }

    private boolean talks() {
        return comments != null && comments.isOpen();
    }

    @Override
    boolean touches(Vector2f at) {
        return free() && (talks() ? comments.touches(at) : (!view().bar() || at.y < BAR) && view().touches(at));
    }

    @Override
    void down(Vector2f at) {
        if (talks()) comments.down(at);
        else view().down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (talks()) comments.drag(at);
        else view().drag(at);
    }

    @Override
    void up(Vector2f at) {
        if (talks()) comments.up(at);
        else view().up(at);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (consent.isOpen()) return consent.sheet();
        if (share.isOpen()) return share.sheet(from, down);
        if (tagged()) return tags.sheet(from, down);
        return talks() && free() ? comments.sheet(from, down) : null;
    }

    @Override
    void lost() {
        up(new Vector2f(-999, -999));
    }

    @Override
    void slide(float by) {
        if (share.isOpen()) share.slide(by);
        else if (tagged()) tags.slide(by);
        else if (!free()) return;
        else if (talks()) comments.slide(by);
        else view().slide(by);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (free() && !talks()) view().wheel(at, down);
        else if (talks() && free()) comments.wheel(at, down);
        else slide((float) down * 14);
    }

    @Override
    boolean typing() {
        if (ask != null) return ask.typing();
        if (!free()) return false;
        Field field = talks() ? comments.field() : view().field();
        return field != null && field.focused;
    }

    @Override
    void type(String text) {
        if (ask != null) {
            ask.type(text);
            return;
        }
        Field field = talks() ? comments.field() : view().field();
        if (field == null) return;
        field.type(text);
        if (!talks()) view().typed();
    }

    @Override
    boolean key(KeyInput input) {
        if (ask != null) {
            if (!ask.typing()) return false;
            ask.key(input);
            return true;
        }
        if (!free()) return false;
        return talks() ? comments.key(input) : view().key(input);
    }

    @Override
    boolean night() {
        return phone.look().cubit && view().night();
    }

    // ---------------------------------------------------------------- how it looks

    /** What somebody looks like, with the player's own picture of them if they're in the contacts. */
    void face(Canvas c, UUID player, float x, float y, float size) {
        String name = feed.person(player).name();
        if (phone.contacts.of(name) == null) {
            Contacts.Contact stranger = phone.contacts.faces.stranger(name);
            if (stranger.uuid == null) stranger.uuid = player;
        }
        ContactsLink.face(c, name, x, y, size);
    }

    /** A row about somebody, with the button to follow them. */
    void person(Canvas c, UUID player, float y) {
        boolean on = feed.follows(player), can = feed.able() && !player.equals(feed.me());
        person(c, player, y, can ? Canvas.say(on ? "cubit.following" : "cubit.follow") : "", on ? Canvas.FILL : COLOR, () -> feed.follow(player, !on));
    }

    void person(Canvas c, UUID player, float y, String does, int color, Runnable action) {
        person(c, player, feed.person(player).name(), y, does, color, action);
    }

    /** @param name what they're called if nobody else has said it */
    void person(Canvas c, UUID player, String name, float y, String does, int color, Runnable action) {
        Feed.Person who = feed.person(player);
        if (who.name().isEmpty()) who = new Feed.Person(player, name, "");
        if (c.lit(c.spot(Canvas.X, y, Canvas.WIDTH, ROW, () -> person(player)))) c.rect(Canvas.X, y, Canvas.WIDTH, ROW, Canvas.isDark() ? 0x14FFFFFF : 0x0F000000);
        face(c, player, Canvas.X + 4, y + 2, 10.5F);
        float wide = does.isEmpty() ? 0 : 20, room = Canvas.WIDTH - 24 - wide;
        // Whoever has another name on this phone.
        String title = ContactsLink.title(who.name()), below = title.equals(who.name()) ? who.bio() : title;
        c.bold(c.boldFit(who.name(), 0.42F, room), Canvas.X + 17, y + (below.isEmpty() ? 5.8F : 3.4F), 0.42F, Canvas.INK);
        c.text(c.fit(below, 0.34F, room), Canvas.X + 17, y + 8.4F, 0.34F, Canvas.SOFT);
        if (does.isEmpty()) return;
        float x = Canvas.RIGHT - 4 - wide;
        boolean lit = c.lit(c.spot(x, y + 3.2F, wide, 8, action));
        c.box(x, y + 3.4F, wide, 7.6F, 3.8F, lit ? Canvas.mix(color, Canvas.INK, 0.14F) : color);
        c.boldCentered(c.boldFit(does, 0.36F, wide - 2), x + wide / 2, y + 5.9F, 0.36F, color == COLOR ? Canvas.WHITE : Canvas.INK);
    }

    /** Three dots that wait for something. */
    static void waits(Canvas c, float middle, float y, int color) {
        for (int i = 0; i < 3; i++) {
            double wave = Math.sin(Util.getMeasuringTimeMs() / 210.0 - i * 0.9);
            c.disc(middle + (i - 1) * 3, y, 0.9F, Canvas.mix(color, color & 0xFFFFFF, 0.4F - 0.35F * (float) wave));
        }
    }

    /** What a list says without anything in it. @return where it ends */
    float none(Canvas c, Canvas.Mark mark, String key, float y) {
        c.ring(Canvas.MIDDLE, y + 9, 8.4F, 0.6F, 1, Canvas.SOFT);
        c.mark(mark, Canvas.MIDDLE - 5, y + 4, 10, Canvas.SOFT);
        return c.lines(Canvas.say(key), y + 21, 0.5F, Canvas.SOFT);
    }

    /** Whether it's still on its way, or can't come at all. @return whether that was to be said */
    boolean waits(Canvas c, float y) {
        if (!phone.online()) none(c, Canvas.Mark.WIFI, "no_internet", y);
        else if (feed.fresh()) waits(c, Canvas.MIDDLE, y + 14, Canvas.SOFT);
        else return false;
        return true;
    }

    @Override
    boolean narrow() {
        return true;
    }

    @Override
    void draw(Canvas c) {
        float seconds = MessagesPage.seconds(frame);
        if (!phone.look().cubit) {
            welcome(c);
            return;
        }
        View view = view(), was = before;
        if (slide.moves() && was != null && was != view) slide.draw(c, () -> all(c, was), () -> all(c, view));
        else {
            before = null;
            all(c, view);
        }
        if (comments != null) {
            comments.draw(c, seconds);
            if (comments.gone()) comments = null;
        }
        if (tags != null) {
            tags.draw(c, seconds);
            if (tags.gone()) tags = null;
        }
        share.draw(c, seconds);
        popup.draw(c, seconds, true);
        reporting.go(reports != null, seconds * 15);
        if (reports != null) reported = reports;
        if (reported != null) report(c, reported);
        if (!told && view instanceof HomeView && !slide.moves() && free() && !talks() && phone.profiles.asks()) {
            told = true;
            consent.photo();
        }
        consent.draw(c, seconds);
        if (ask == null) return;
        ask.draw(c, seconds);
        if (ask.gone()) ask = null;
    }

    private @Nullable Bit reported;

    private void report(Canvas c, Bit bit) {
        List<Sheets.Choice> all = new ArrayList<>();
        for (String why : REASONS) all.add(new Sheets.Choice(Canvas.say("cubit.why." + why), Canvas.RED, () -> {
            feed.report(bit, why);
            reports = null;
        }));
        Sheets.choose(c, reporting.part, Canvas.say(switch (bit.kind()) {
            case POST -> "cubit.report_post";
            case LIVE -> "cubit.report_live";
            case MEMBER -> "report_photo";
            default -> "cubit.report_comment";
        }), () -> reports = null, all);
    }

    private void all(Canvas c, View view) {
        Canvas.always(view.night() || Canvas.isDark(), () -> {
            view.draw(c);
            if (view.bar()) bar(c);
        });
    }

    private void bar(Canvas c) {
        boolean night = view().night();
        int back = night ? 0 : Canvas.BACK & 0xFFFFFF;
        float from = BAR - 8;
        if (!night) c.fade(Canvas.X, from, Canvas.WIDTH, Canvas.BOTTOM - from, 0, back, back | 0xB8000000, back | 0xF0000000);
        // A finger between them doesn't press what's below.
        c.spot(Canvas.X, from + 8, Canvas.WIDTH, Canvas.BOTTOM - from - 8, () -> {
        });
        float x = Canvas.X + SIDE, wide = Canvas.WIDTH - 2 * SIDE, part = wide / Tab.values().length;
        c.glass(x, BAR, wide, HIGH, HIGH / 2, Canvas.bar(false));
        for (Tab one : Tab.values()) {
            boolean on = tab == one, lit = c.lit(c.spot(x, BAR, part, HIGH, () -> to(one)));
            if (on || lit) c.box(x + 0.8F, BAR + 0.8F, part - 1.6F, HIGH - 1.6F, HIGH / 2 - 0.8F, (on ? 0x24000000 : 0x14000000) | Canvas.INK & 0xFFFFFF);
            if (one == Tab.PROFILE) {
                if (on) c.disc(x + part / 2, BAR + HIGH / 2, 3.9F, COLOR);
                face(c, feed.me(), x + part / 2 - 3.3F, BAR + HIGH / 2 - 3.3F, 6.6F);
            } else c.mark(one.mark, x + part / 2 - 3.1F, BAR + HIGH / 2 - 3.1F, 6.2F, on ? COLOR : Canvas.INK);
            x += part;
        }
    }

    // ---------------------------------------------------------------- the first time

    /** What somebody has to know before they're a part of it. */
    private void welcome(Canvas c) {
        c.back();
        c.icon(App.CUBIT, Canvas.MIDDLE - 9, Canvas.TOP + 7, 18);
        float y = c.lines(Canvas.say("cubit.welcome"), Canvas.TOP + 30, 0.72F, Canvas.INK) + 5;
        y = row(c, Canvas.Mark.GLOBE, "cubit.public", y);
        y = row(c, Canvas.Mark.CLOUD, "cubit.free", y);
        row(c, Canvas.Mark.FLAG, "cubit.reports", y);
        c.button(Canvas.say("continue"), Canvas.X + 6, Canvas.BOTTOM - 30, Canvas.WIDTH - 12, 12.5F, COLOR, () -> turn(true));
        c.link(Canvas.say("not_now"), Canvas.BOTTOM - 13.5F, COLOR, phone::home);
    }

    /** Joins, or leaves. What was posted stays there. */
    void turn(boolean on) {
        phone.look().cubit = on;
        phone.settings.changed();
        feed.tick();
        if (on) return;
        still();
        views.clear();
        tab = Tab.HOME;
    }

    private static float row(Canvas c, Canvas.Mark mark, String key, float y) {
        c.mark(mark, Canvas.X + 7, y + 0.6F, 7.4F, COLOR);
        c.bold(Canvas.say(key), Canvas.X + 18.5F, y, 0.42F, Canvas.INK);
        var lines = c.wrap(Canvas.say(key + "_info"), 0.38F, Canvas.WIDTH - 18.5F - 6);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), Canvas.X + 18.5F, y + 4.6F + i * 4, 0.38F, Canvas.SOFT);
        return y + 4.6F + lines.size() * 4 + 4;
    }
}
