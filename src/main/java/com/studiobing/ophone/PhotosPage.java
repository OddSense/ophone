package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Every photo and video: all of them by time, in albums, or what somebody looks for. Websites get theirs from here too. */
final class PhotosPage extends Page implements Viewer.Host {
    private enum Tab { LIBRARY, COLLECTIONS, SEARCH }

    /** How much time is on one picture of the library. */
    private enum Span { YEARS, MONTHS, ALL }

    private static final float BAR = Canvas.BOTTOM - 16.5F, HIGH = 12, SIDE = 4, UNDER = 31, SPANS = BAR - 10.5F, FIRST = Canvas.LARGE + 2, CARD = 46, DAY = 40, DAYS_HIGH = 48;
    private static final int LONG = 260;

    private Tab tab = Tab.LIBRARY;
    private Span span = Span.ALL;
    private final Shelf shelf;
    private final Grid library, found;
    /** An album or a day that's open, with its grid, and the one that goes away while another one comes in. */
    private Shelf.@Nullable Album album, gone;
    private @Nullable Grid inside, goneInside;
    private final Slide slide = new Slide();
    private @Nullable Viewer viewer;
    private @Nullable Retouch retouch;
    private final Sharing sharing;
    private final Choices menu = new Choices();
    private @Nullable Ask ask;
    private final Field search = new Field(40);
    private String sought = "";
    private int soughtAt = -1;
    private List<Path> matches = List.of();
    /** For the years and months, and how far the row of days has gone to the side. */
    private final Scroll cards = new Scroll();
    private final Scroll days = new Scroll();
    private boolean newest = true;
    /** When something else began to show, which comes in softly. */
    private long since = -LONG;
    private final Pull tools = new Pull();
    /** The website that wants a photo, and what it takes. */
    private @Nullable Site site;
    private Web.@Nullable Wants wants;
    /** Only here for something from a message, so that's where it goes back to. */
    private boolean visits;
    private long drawn;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean sideways, moved;

    PhotosPage(Phone phone) {
        super(phone, App.PHOTOS);
        shelf = new Shelf(phone.photos);
        library = new Grid(phone, FIRST, HIGH + 20);
        found = new Grid(phone, Canvas.LARGE + 13, HIGH + 12);
        sharing = new Sharing(phone, question -> ask = question, this::unselect);
    }

    /** Says how many of the player's own pictures are on the phone now. */
    static void added(Phone phone, int count) {
        phone.notices.post(App.PHOTOS, "added", App.PHOTOS.title(), Canvas.say(count == 0 ? "nothing_added" : count == 1 ? "one_added" : "some_added", count), () -> phone.open(App.PHOTOS));
    }

    // ---------------------------------------------------------------- getting around

    @Override
    void opened() {
        phone.photos.refresh();
        phone.photos.lookAround();
    }

    @Override
    void closed() {
        if (viewer != null) viewer.stop();
        if (retouch != null) retouch.close();
        viewer = null;
        retouch = null;
        album = gone = null;
        inside = goneInside = null;
        ask = null;
        menu.close();
        sharing.close();
        unselect();
        search.focused = false;
        site = null;
        visits = false;
    }

    /** With "show:" and a path, for a video that somebody has sent. */
    @Override
    void start(String how) {
        if (!how.startsWith("show:")) return;
        show(Path.of(how.substring(5)));
        visits = true;
    }

    /** Opens one that's just been taken. */
    void show(Path photo) {
        visits = false;
        if (retouch != null) retouch.close();
        if (viewer != null) viewer.stop();
        retouch = null;
        site = null;
        album = null;
        inside = null;
        menu.close();
        sharing.close();
        unselect();
        tab = Tab.LIBRARY;
        span = Span.ALL;
        library.show(phone.photos.all());
        List<Path> all = library.all().contains(photo) ? library.all() : List.of(photo);
        viewer = new Viewer(phone, this, all, photo, false, library::place);
    }

    void pick(Site site, Web.Wants wants) {
        this.site = site;
        this.wants = wants;
        if (viewer != null) viewer.stop();
        viewer = null;
        album = null;
        inside = null;
        unselect();
        // For one, a tap is enough.
        if (wants.several()) library.chosen = new HashSet<>();
    }

    /** Gives the website everything that's chosen. */
    private void give() {
        Site to = site;
        Set<Path> chosen = library.chosen;
        if (to == null || chosen == null || chosen.isEmpty()) return;
        // The oldest first, as they're in the library.
        List<Path> all = library.all().stream().filter(chosen::contains).toList();
        phone.open(App.of(to));
        phone.turner.give(to, all);
    }

    @Override
    void tick() {
        // It would go on without anybody watching.
        if (viewer != null && (phone.shut() || !phone.out())) viewer.pause();
    }

    @Override
    boolean back() {
        if (ask != null) {
            ask.close();
            return true;
        }
        if (menu.close() || sharing.back()) return true;
        if (retouch != null) return retouch.back();
        if (viewer != null) return viewer.back();
        if (site != null) {
            phone.open(App.of(site));
            return true;
        }
        if (grid() != null && grid().chosen != null) {
            unselect();
            return true;
        }
        if (album != null) {
            leave();
            return true;
        }
        if (tab == Tab.SEARCH && (search.focused || !search.text.isEmpty())) {
            search.set("", false);
            search.focused = false;
            return true;
        }
        return false;
    }

    private void leave() {
        gone = album;
        goneInside = inside;
        album = null;
        inside = null;
        slide.go(false);
    }

    private void enter(Shelf.Album one) {
        search.focused = false;
        album = one;
        inside = new Grid(phone, FIRST, 16);
        inside.show(one.photos());
        slide.go(true);
    }

    private void to(Tab other) {
        if (tab == Tab.SEARCH && other == Tab.SEARCH) search.focused = true;
        if (tab == other) return;
        search.focused = false;
        tab = other;
        scroll.at = 0;
        since = Util.getMeasuringTimeMs();
    }

    private void to(Span other) {
        if (span == other) return;
        span = other;
        newest = true;
        since = Util.getMeasuringTimeMs();
    }

    /** The photos that can be seen, or null while there are only cards. */
    private @Nullable Grid grid() {
        if (inside != null) return inside;
        if (tab == Tab.LIBRARY) return span == Span.ALL || site != null ? library : null;
        return tab == Tab.SEARCH && !sought.isEmpty() ? found : null;
    }

    private boolean over() {
        return viewer != null || retouch != null || sharing.isOpen() || menu.isOpen() || ask != null;
    }

    private void select() {
        Grid grid = grid();
        if (grid != null) grid.chosen = new HashSet<>();
    }

    private void unselect() {
        library.chosen = found.chosen = null;
        if (inside != null) inside.chosen = null;
    }

    private void open(Path photo) {
        Grid grid = grid();
        if (grid == null) return;
        Site to = site;
        if (to != null) {
            phone.open(App.of(to));
            phone.turner.give(to, List.of(photo));
            return;
        }
        search.focused = false;
        viewer = new Viewer(phone, this, grid.all(), photo, album != null && album.id().equals(Shelf.BIN), grid::place);
    }

    // ---------------------------------------------------------------- what's done with photos

    @Override
    public void share(List<Path> photos, float x) {
        if (viewer != null) viewer.pause();
        sharing.open(photos, false);
    }

    @Override
    public void edit(Path photo) {
        if (Photos.video(photo)) {
            phone.open(App.CLIPS, "new:" + photo.getFileName());
            return;
        }
        retouch = new Retouch(phone, photo, () -> retouch = null);
    }

    @Override
    public void more(Path photo, float x, float y) {
        List<Path> one = List.of(photo);
        List<Choices.Choice> all = new ArrayList<>();
        if (phone.photos.mine(photo)) {
            all.add(new Choices.Choice(Canvas.Mark.ALBUMS, Canvas.say("add_to_album"), () -> sharing.open(one, true)));
            all.add(new Choices.Choice(Canvas.Mark.COPY, Canvas.say("duplicate"), () -> phone.photos.duplicate(one, () -> {
            })));
            if (phone.photos.facts.of(photo).live != null) all.add(new Choices.Choice(Canvas.Mark.VIDEO, Canvas.say("save_as_video"), () -> phone.photos.filmed(photo, video -> {
                if (video != null && viewer != null) viewer.tell(Canvas.say("video_saved"));
            })));
            if (phone.photos.edited(photo)) all.add(new Choices.Choice(Canvas.Mark.UNDO, Canvas.say("revert"), () -> phone.photos.edit(photo, new Edit(), () -> {
            })));
        }
        all.add(new Choices.Choice(Canvas.Mark.FOLDER, Canvas.say("show_in_folder"), () -> Sharing.reveal(photo)));
        menu.open(x, y, false, all.toArray(Choices.Choice[]::new));
    }

    @Override
    public void trash(List<Path> photos) {
        if (photos.isEmpty() || !photos.stream().allMatch(photo -> phone.photos.mine(photo) || phone.photos.deleted().contains(photo))) return;
        boolean forever = phone.photos.deleted().contains(photos.getFirst()), one = photos.size() == 1;
        String title = one ? Canvas.say(Photos.video(photos.getFirst()) ? "delete_video" : "delete_photo") : Canvas.say("delete_some", Shelf.count(photos));
        if (viewer != null) viewer.pause();
        ask = Ask.sure(title, Canvas.say(forever ? "delete_forever" : "delete_later"), Canvas.say("delete"), () -> {
            String wallpaper = phone.settings.wallpaper();
            if (photos.stream().anyMatch(photo -> photo.getFileName().toString().equals(wallpaper))) phone.settings.wallpaper(null);
            if (forever) phone.photos.erase(photos);
            else phone.photos.delete(photos);
            if (viewer != null) viewer.remove(photos);
            unselect();
        });
    }

    @Override
    public void recover(List<Path> photos) {
        phone.photos.recover(photos);
        if (viewer != null) viewer.remove(photos);
        unselect();
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        if (ask != null || menu.isOpen() || sharing.isOpen()) return false;
        if (retouch != null) return retouch.touches(at);
        if (viewer != null) return !viewer.chooses();
        Grid grid = grid();
        if (grid != null && grid.chosen != null) return at.y > Canvas.LARGE && at.y < BAR;
        return daysAt(at);
    }

    private boolean daysAt(Vector2f at) {
        return album == null && site == null && tab == Tab.COLLECTIONS && at.y > Canvas.LARGE && Math.abs(at.y - (daysTop() + DAYS_HIGH / 2)) < DAYS_HIGH / 2 && at.y < BAR;
    }

    private float daysTop() {
        return FIRST + 9 - scroll.at;
    }

    @Override
    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        sideways = moved = false;
        if (retouch != null) retouch.down(at);
        else if (viewer != null) viewer.down(at);
        else if (grid() != null && grid().chosen != null) grid().down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (retouch != null) retouch.drag(at);
        else if (viewer != null) viewer.drag(at);
        else if (grid() != null && grid().chosen != null) grid().drag(at);
        else {
            if (!moved && at.distance(start) > 2.5F) {
                moved = true;
                sideways = Math.abs(at.x - start.x) > Math.abs(at.y - start.y);
            }
            if (moved && sideways) days.by(last.x - at.x);
            else if (moved) scroll.by(last.y - at.y);
            last.set(at);
        }
    }

    @Override
    void up(Vector2f at) {
        if (retouch != null) retouch.up(at);
        else if (viewer != null) viewer.up(at);
        else if (grid() != null && grid().chosen != null) grid().up(at);
        else if (!moved) {
            int on = (int) Math.floor((at.x - Canvas.X - SIDE + days.at) / (DAY + 2.5F));
            List<Shelf.Group> all = shelf.days();
            if (on >= 0 && on < all.size()) enter(new Shelf.Album("day", all.get(on).title(), Canvas.Mark.CALENDAR, all.get(on).photos(), false));
        }
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (retouch != null || ask != null) return null;
        return sharing.isOpen() ? sharing.sheet(down) : null;
    }

    @Override
    void slide(float by) {
        if (ask != null || menu.isOpen() || retouch != null) return;
        if (sharing.isOpen()) sharing.slide(by);
        else if (viewer != null) return;
        else if (grid() != null) grid().slide(by);
        else if (tab == Tab.LIBRARY) {
            cards.by(by);
            newest = cards.at >= cards.most - 0.5F;
        } else scroll.by(by);
    }

    /** With Shift, it makes the photos larger or smaller, which is what two fingers do on a real one. */
    @Override
    void wheel(Vector2f at, double down) {
        if (retouch != null) retouch.wheel(at, down);
        else if (viewer != null && !over(true)) viewer.wheel(at, down);
        else if (MinecraftClient.getInstance().isShiftPressed()) size(down < 0, at.y);
        else super.wheel(at, down);
    }

    @Override
    void across(Vector2f at, double right) {
        if (retouch != null || ask != null || menu.isOpen() || sharing.isOpen()) return;
        if (viewer != null) viewer.across(right);
        // Macs turn the wheel to the side while Shift is held.
        else if (MinecraftClient.getInstance().isShiftPressed()) size(right < 0, at.y);
        else if (daysAt(at)) days.by((float) right * 14);
    }

    private boolean over(boolean viewer) {
        return ask != null || menu.isOpen() || sharing.isOpen();
    }

    private void size(boolean larger, float around) {
        if (grid() != null && !over()) grid().resize(larger, around);
    }

    // ---------------------------------------------------------------- the keys

    @Override
    boolean typing() {
        return ask != null && ask.typing() || viewer != null && !over(true) && viewer.typing() || !over() && search.focused && tab == Tab.SEARCH && album == null;
    }

    @Override
    void type(String text) {
        if (ask != null && ask.typing()) ask.type(text);
        else if (viewer != null) viewer.type(text);
        else search.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (ask != null) {
            ask.key(input);
            return true;
        }
        if (typing() && viewer == null) {
            if (input.isEnter()) search.focused = false;
            else search.key(input);
            return true;
        }
        return retouch != null ? retouch.key(input) : viewer != null && !over(true) && viewer.key(input);
    }

    @Override
    boolean hears(String text) {
        if (over() || !text.equals("+") && !text.equals("-") && !text.equals("=")) return false;
        size(!text.equals("-"), 90);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    boolean night() {
        return retouch != null || viewer != null && viewer.asks();
    }

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        drawn = now;
        if (retouch != null) {
            retouch.draw(c, seconds);
            return;
        }
        if (viewer != null && viewer.gone()) {
            viewer = null;
            if (visits) {
                visits = false;
                phone.open(App.MESSAGES);
                c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BACK);
                return;
            }
        }
        if (viewer == null || !viewer.covers()) slide.draw(c, () -> {
            if (gone != null && goneInside != null) inside(c, gone, goneInside);
            else root(c);
        }, () -> {
            if (album != null && inside != null) inside(c, album, inside);
            else root(c);
        });
        else c.back();
        if (!slide.moves()) {
            gone = null;
            goneInside = null;
        }
        Grid grid = grid();
        boolean chooses = grid != null && grid.chosen != null;
        tools.go(chooses, seconds * 16);
        if (viewer == null && tools.part > 0.02F) c.lower((1 - tools.part) * 26, () -> tools(c, grid));
        if (viewer != null) viewer.draw(c, seconds);
        sharing.draw(c, seconds);
        if (menu.shows()) menu.draw(c, seconds);
        if (ask != null) {
            ask.draw(c, seconds);
            if (ask.gone()) ask = null;
        }
    }

    private void root(Canvas c) {
        c.back();
        if (site != null) {
            picking(c);
            return;
        }
        switch (tab) {
            case LIBRARY -> library(c);
            case COLLECTIONS -> collections(c);
            case SEARCH -> searching(c);
        }
        // What's new comes in out of the page's own color.
        long passed = Util.getMeasuringTimeMs() - since;
        if (passed < LONG) c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(255 * (1 - passed / (float) LONG)) << 24 | Canvas.BACK & 0xFFFFFF);
        if (tab == Tab.LIBRARY) head(c, Canvas.say("library"), under(), true);
        else if (tab == Tab.COLLECTIONS) head(c, Canvas.say("collections"), "", false);
        else searchHead(c);
        if (tools.part < 0.98F) bars(c);
    }

    private String under() {
        if (span != Span.ALL) return "";
        Path first = library.first(), last = library.last();
        if (first == null || last == null) return "";
        return library.atEnd() ? Shelf.count(phone.photos.all()) : shelf.span(first, last);
    }

    /** The title over the photos, which get lost in the page's color up there. */
    private void head(Canvas c, String title, String under, boolean buttons) {
        shade(c, under.isEmpty() ? 28 : 31);
        c.spot(Canvas.X, Canvas.TOP, Canvas.WIDTH, 12, () -> {
        });
        boolean chooses = library.chosen != null && tab == Tab.LIBRARY;
        c.bold(title, Canvas.X + SIDE, Canvas.TOP + (under.isEmpty() ? 3 : 1.6F), 0.8F, Canvas.INK);
        if (!under.isEmpty()) {
            // Thousands of them still end before the buttons.
            float size = Math.clamp(UNDER / c.boldWidth(under), 0.26F, 0.36F);
            c.bold(c.boldFit(under, size, UNDER + 0.2F), Canvas.X + SIDE, Canvas.TOP + 8.9F + (0.36F - size) * 4, size, Canvas.mix(Canvas.INK, Canvas.SOFT, 0.35F));
        }
        if (!buttons) return;
        float right = Canvas.RIGHT - SIDE;
        if (span == Span.ALL && !phone.photos.all().isEmpty()) right = chooser(c, chooses, right) - 1.8F;
        if (!chooses) c.glassMark(Canvas.Mark.PLUS, right - 4.7F, Canvas.TOP + 5.6F, 9.4F, phone.photos::choose);
    }

    private static void shade(Canvas c, float high) {
        int back = Canvas.BACK & 0xFFFFFF;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, high, 0, 0xFF000000 | back, 0xF4000000 | back, 0xD8000000 | back, 0x94000000 | back, back);
    }

    /** Starts to choose several, or ends that. Returns where it starts. */
    private float chooser(Canvas c, boolean chooses, float right) {
        String text = Canvas.say(chooses ? "cancel" : "select");
        float wide = c.boldWidth(text) * 0.42F + 7, x = right - wide, y = Canvas.TOP + 0.9F;
        boolean lit = c.lit(c.spot(x, y - 1, wide, 11.4F, chooses ? this::unselect : this::select));
        c.glass(x, y, wide, 9.4F, 4.7F, Canvas.bar(lit));
        c.boldCentered(text, x + wide / 2, y + 4.7F - 3.5F * 0.42F, 0.42F, Canvas.INK);
        return x;
    }

    private void picking(Canvas c) {
        boolean films = phone.turner.ready() && wants != null && wants.videos(), several = library.chosen != null;
        library.show(films ? phone.photos.all() : phone.photos.pictures());
        library.draw(c, null, false, this::open);
        if (library.all().isEmpty()) nothing(c, Canvas.say("no_photos"));
        shade(c, 30);
        c.spot(Canvas.X, Canvas.TOP, Canvas.WIDTH, 12, () -> {
        });
        c.boldCentered(Canvas.say(films ? "choose_item" : "choose_photo"), Canvas.MIDDLE, Canvas.TOP + 3.8F, 0.5F, Canvas.INK);
        c.titleButton(Canvas.Mark.BACK, false, phone::back);
        if (!several || library.chosen.isEmpty()) return;
        String text = Canvas.say("add");
        float wide = c.boldWidth(text) * 0.42F + 7, x = Canvas.RIGHT - SIDE - wide, y = Canvas.TOP + 0.9F;
        boolean lit = c.lit(c.spot(x, y - 1, wide, 11.4F, this::give));
        c.glass(x, y, wide, 9.4F, 4.7F, lit ? Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.2F) : Canvas.BLUE);
        c.boldCentered(text, x + wide / 2, y + 4.7F - 3.5F * 0.42F, 0.42F, Canvas.WHITE);
    }

    private void nothing(Canvas c, String text) {
        c.mark(Canvas.Mark.PICTURES, Canvas.MIDDLE - 7, 66, 14, Canvas.FAINT);
        c.boldCentered(text, Canvas.MIDDLE, 84, 0.55F, Canvas.SOFT);
    }

    private void library(Canvas c) {
        library.show(phone.photos.all());
        if (library.all().isEmpty()) nothing(c, Canvas.say("no_photos"));
        else if (span == Span.ALL) library.draw(c, viewer == null ? null : viewer.hidden(), false, this::open);
        else cards(c, span == Span.YEARS ? shelf.years() : shelf.months());
    }

    /** One large picture for a month or a year. */
    private void cards(Canvas c, List<Shelf.Group> all) {
        cards.fit(all.size() * (CARD + 3) + HIGH + 22, Canvas.BOTTOM - FIRST);
        if (newest) cards.at = cards.most;
        float x = Canvas.X + 3, wide = Canvas.WIDTH - 6, y = FIRST - cards.at;
        for (int i = all.size() - 1; i >= 0; i--, y += CARD + 3) {
            if (y > Canvas.BOTTOM || y + CARD < Canvas.Y) continue;
            Shelf.Group one = all.get(i);
            boolean lit = c.lit(c.spot(x, y, wide, CARD, () -> into(one)));
            cover(c, best(one.photos()), x, y, wide, CARD, 5);
            c.fade(x, y, wide, 18, 5, 0x8C000000, 0);
            c.bold(one.title(), x + 4, y + 4, 0.62F, Canvas.WHITE);
            c.boldRight(one.more(), x + wide - 4, y + 5, 0.4F, 0xE6FFFFFF);
            if (lit) c.box(x, y, wide, CARD, 5, 0x1EFFFFFF);
        }
    }

    /** One that somebody loves, or else one from the middle, so it isn't always the same as the next month's. */
    private Path best(List<Path> some) {
        for (Path one : some) if (phone.photos.facts.of(one).loved) return one;
        return some.get(some.size() / 2);
    }

    private void into(Shelf.Group one) {
        Path oldest = one.photos().getLast();
        if (span == Span.YEARS) {
            to(Span.MONTHS);
            List<Shelf.Group> months = shelf.months();
            newest = false;
            for (int i = 0; i < months.size(); i++) if (months.get(i).photos().contains(oldest)) {
                cards.fit(months.size() * (CARD + 3) + HIGH + 22, Canvas.BOTTOM - FIRST);
                cards.at = Within.of((months.size() - 1 - i) * (CARD + 3), 0, cards.most);
            }
        } else {
            to(Span.ALL);
            library.reveal(oldest, true);
        }
    }

    private void cover(Canvas c, @Nullable Path photo, float x, float y, float wide, float high, float round) {
        c.box(x, y, wide, high, round, Canvas.FILL);
        if (photo == null) return;
        Photos.Shown shown = wide > 45 ? phone.photos.large(photo) : null;
        if (shown == null) shown = phone.photos.small(photo);
        if (shown != null) picture(c, shown, x, y, wide, high, round);
    }

    // ---------------------------------------------------------------- albums

    private static void section(Canvas c, String text, float y) {
        c.bold(text, Canvas.X + SIDE, y, 0.52F, Canvas.INK);
    }

    private void collections(Canvas c) {
        float y = FIRST - scroll.at;
        List<Shelf.Group> all = shelf.days();
        if (!all.isEmpty()) {
            section(c, Canvas.say("recent_days"), y + 1);
            y += 9;
            days.fit(all.size() * (DAY + 2.5F) - 2.5F + 2 * SIDE, Canvas.WIDTH);
            for (int i = 0; i < all.size(); i++) {
                float x = Canvas.X + SIDE + i * (DAY + 2.5F) - days.at;
                if (x > Canvas.RIGHT || x + DAY < Canvas.X) continue;
                Shelf.Group one = all.get(i);
                cover(c, best(one.photos()), x, y, DAY, DAYS_HIGH, 4.5F);
                c.fade(x, y + DAYS_HIGH - 20, DAY, 20, 4.5F, 0, 0xA6000000);
                c.bold(c.boldFit(one.title(), 0.46F, DAY - 6), x + 3, y + DAYS_HIGH - 10.4F, 0.46F, Canvas.WHITE);
                c.text(c.fit(one.more(), 0.34F, DAY - 6), x + 3, y + DAYS_HIGH - 5.2F, 0.34F, 0xD9FFFFFF);
            }
            y += DAYS_HIGH + 6;
        }
        section(c, Canvas.say("albums"), y + 1);
        y += 9;
        List<Shelf.Album> albums = shelf.albums();
        int across = Canvas.columns(2);
        float wide = (Canvas.WIDTH - 2 * SIDE + 3) / across - 3, high = wide + 11.5F;
        for (int i = 0; i <= albums.size(); i++) {
            float x = Canvas.X + SIDE + i % across * (wide + 3), top = y + i / across * high;
            if (top > Canvas.BOTTOM || top + high < Canvas.Y) continue;
            if (i == albums.size()) {
                boolean lit = c.lit(c.spot(x, top, wide, high - 2, () -> ask = Ask.name(Canvas.say("new_album"), "", Canvas.say("save"), name -> {
                    phone.photos.facts.album(name, true);
                    phone.photos.change(List.of(), fact -> {
                    });
                })));
                c.box(x, top, wide, wide, 4, lit ? Canvas.GRAY : Canvas.FILL);
                c.mark(Canvas.Mark.PLUS, x + wide / 2 - 4, top + wide / 2 - 4, 8, Canvas.SOFT);
                c.text(Canvas.say("new_album"), x + 0.5F, top + wide + 1.8F, 0.4F, Canvas.INK);
                continue;
            }
            Shelf.Album one = albums.get(i);
            boolean lit = c.lit(c.spot(x, top, wide, high - 2, () -> enter(one)));
            cover(c, one.cover(), x, top, wide, wide, 4);
            if (one.cover() == null) c.mark(one.mark(), x + wide / 2 - 5, top + wide / 2 - 5, 10, Canvas.FAINT);
            else if (one.id().equals("favorites")) c.mark(Canvas.Mark.HEART, x + 2.2F, top + wide - 7, 4.8F, Canvas.WHITE);
            if (lit) c.box(x, top, wide, wide, 4, 0x1EFFFFFF);
            c.text(c.fit(one.title(), 0.4F, wide), x + 0.5F, top + wide + 1.8F, 0.4F, Canvas.INK);
            c.text(String.valueOf(one.photos().size()), x + 0.5F, top + wide + 6.1F, 0.36F, Canvas.SOFT);
        }
        y += (albums.size() + across) / across * high + 3;
        y = list(c, Canvas.say("media_types"), shelf.kinds(), y);
        y = list(c, Canvas.say("utilities"), shelf.others(), y);
        scroll.fit(y + scroll.at - FIRST + HIGH + 8, Canvas.BOTTOM - FIRST);
    }

    private float list(Canvas c, String title, List<Shelf.Album> all, float y) {
        section(c, title, y + 1);
        y += 8;
        float row = 11.4F;
        for (int i = 0; i < all.size(); i++) {
            Shelf.Album one = all.get(i);
            boolean lit = c.lit(c.spot(Canvas.X, y, Canvas.WIDTH, row, () -> enter(one)));
            if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, row, Canvas.FILL);
            c.mark(one.mark(), Canvas.X + SIDE, y + row / 2 - 3, 6, Canvas.BLUE);
            c.text(one.title(), Canvas.X + SIDE + 9, y + row / 2 - 3.5F * 0.45F, 0.45F, Canvas.INK);
            c.right(String.valueOf(one.photos().size()), Canvas.RIGHT - SIDE - 5, y + row / 2 - 3.5F * 0.42F, 0.42F, Canvas.SOFT);
            c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - SIDE - 3.8F, y + row / 2 - 2, 4, Canvas.FAINT);
            y += row;
            if (i < all.size() - 1) c.rect(Canvas.X + SIDE + 9, y - 0.12F, Canvas.WIDTH - SIDE - 9, 0.24F, Canvas.LINE);
        }
        return y + 5;
    }

    private void inside(Canvas c, Shelf.Album one, Grid grid) {
        c.back();
        boolean bin = one.id().equals(Shelf.BIN);
        // Others may have come or gone since it was opened.
        Shelf.Album now = one.id().equals("day") ? one : shelf.find(one.id());
        List<Path> photos = now == null ? List.of() : now.photos();
        if (one.id().equals("day")) photos = photos.stream().filter(phone.photos.all()::contains).toList().equals(photos) ? photos : photos.stream().filter(phone.photos.all()::contains).toList();
        grid.show(photos);
        grid.draw(c, viewer == null ? null : viewer.hidden(), bin, this::open);
        if (photos.isEmpty()) nothing(c, Canvas.say("no_photos"));
        shade(c, 30);
        c.spot(Canvas.X, Canvas.TOP, Canvas.WIDTH, 12, () -> {
        });
        boolean chooses = grid.chosen != null;
        if (!chooses) c.titleButton(Canvas.Mark.BACK, false, this::leave);
        float right = photos.isEmpty() ? Canvas.RIGHT - 14 : chooser(c, chooses, Canvas.RIGHT - SIDE + 0.7F);
        // Between the two buttons, and a little smaller before anything's cut off.
        float left = Canvas.X + 14, room = right - left - 2, half = Math.min(Canvas.MIDDLE - left, right - Canvas.MIDDLE) - 1, title = c.boldWidth(one.title()) * 0.46F, middle = title / 2 > half ? (left + right) / 2 : Canvas.MIDDLE;
        float size = Math.clamp(0.46F * room / Math.max(1, title), 0.38F, 0.46F);
        c.boldCentered(c.boldFit(one.title(), size, room), middle, Canvas.TOP + 5.2F - 7 * size, size, Canvas.INK);
        c.centered(String.valueOf(photos.size()), middle, Canvas.TOP + 6.8F, 0.34F, Canvas.SOFT);
        if (photos.isEmpty() && one.own()) c.titleButton(Canvas.Mark.TRASH, true, () -> dissolve(one));
    }

    private void dissolve(Shelf.Album one) {
        ask = Ask.sure(Canvas.say("delete_album"), one.title(), Canvas.say("delete"), () -> {
            phone.photos.facts.album(one.title(), false);
            phone.photos.change(List.of(), fact -> {
            });
            leave();
        });
    }

    // ---------------------------------------------------------------- looking for something

    private void searchHead(Canvas c) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.LARGE + 11 - Canvas.Y, Canvas.BACK);
        c.bold(Canvas.say("search"), Canvas.X + SIDE, Canvas.TOP + 3, 0.8F, Canvas.INK);
        float y = Canvas.LARGE - 1;
        c.spot(Canvas.X + SIDE, y, Canvas.WIDTH - 2 * SIDE, 10, () -> search.focused = true);
        search.draw(c, Canvas.X + SIDE, y, Canvas.WIDTH - 2 * SIDE, 10, Canvas.say("search_photos"), Canvas.FILL);
        if (sought.isEmpty()) return;
        float x = Canvas.RIGHT - SIDE - 5;
        c.spot(x - 5, y, 10, 10, () -> search.set("", false));
        c.disc(x, y + 5, 2.4F, Canvas.GRAY);
        c.mark(Canvas.Mark.CROSS, x - 1.4F, y + 3.6F, 2.8F, Canvas.INK);
    }

    private void searching(Canvas c) {
        String words = search.text.strip().toLowerCase(Locale.ROOT);
        if (!words.equals(sought) || soughtAt != phone.photos.changes) {
            sought = words;
            soughtAt = phone.photos.changes;
            matches = words.isEmpty() ? List.of() : shelf.find(words.split("\\s+"));
            found.show(matches);
        }
        if (!sought.isEmpty()) {
            if (matches.isEmpty()) nothing(c, Canvas.say("no_results"));
            else found.draw(c, viewer == null ? null : viewer.hidden(), false, this::open);
            return;
        }
        float y = Canvas.LARGE + 14 - scroll.at;
        y = known(c, "places", shelf.known(false), y);
        y = known(c, "players", shelf.known(true), y);
        scroll.fit(y + scroll.at - Canvas.LARGE - 14 + HIGH + 8, Canvas.BOTTOM - Canvas.LARGE - 14);
        if (y + scroll.at < Canvas.LARGE + 15) nothing(c, Canvas.say("no_places"));
    }

    private float known(Canvas c, String key, Map<String, List<Path>> all, float y) {
        if (all.isEmpty()) return y;
        section(c, Canvas.say(key), y);
        y += 7.5F;
        float row = 13.5F;
        for (Map.Entry<String, List<Path>> one : all.entrySet()) {
            if (y < Canvas.BOTTOM && y > Canvas.Y - row) {
                boolean lit = c.lit(c.spot(Canvas.X, y, Canvas.WIDTH, row, () -> search.set(one.getKey(), false)));
                if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, row, Canvas.FILL);
                cover(c, one.getValue().getFirst(), Canvas.X + SIDE, y + 1.2F, 11, 11, 2.2F);
                c.text(c.fit(one.getKey(), 0.44F, 42), Canvas.X + SIDE + 14, y + 2.8F, 0.44F, Canvas.INK);
                c.text(Shelf.count(one.getValue()), Canvas.X + SIDE + 14, y + 7.8F, 0.35F, Canvas.SOFT);
                c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - SIDE - 3.8F, y + row / 2 - 2, 4, Canvas.FAINT);
                c.rect(Canvas.X + SIDE + 14, y + row - 0.12F, Canvas.WIDTH - SIDE - 14, 0.24F, Canvas.LINE);
            }
            y += row;
        }
        return y + 5;
    }

    // ---------------------------------------------------------------- the bars at the bottom

    private void bars(Canvas c) {
        int back = Canvas.BACK & 0xFFFFFF;
        boolean spans = tab == Tab.LIBRARY && !phone.photos.all().isEmpty();
        float from = (spans ? SPANS : BAR) - 8;
        c.fade(Canvas.X, from, Canvas.WIDTH, Canvas.BOTTOM - from, 0, back, back | 0x8C000000, back | 0xD9000000);
        c.spot(Canvas.X, from + 6, Canvas.WIDTH, Canvas.BOTTOM - from - 6, () -> {
        });
        if (spans) {
            float wide = 46, x = Canvas.MIDDLE - wide / 2, part = wide / 3;
            c.glass(x, SPANS, wide, 8.4F, 4.2F, Canvas.bar(false));
            for (Span one : Span.values()) {
                boolean on = span == one, lit = c.lit(c.spot(x, SPANS - 0.5F, part, 9.4F, () -> to(one)));
                if (on || lit) c.box(x + 0.7F, SPANS + 0.7F, part - 1.4F, 7, 3.5F, (on ? 0x26000000 : 0x14000000) | Canvas.INK & 0xFFFFFF);
                c.boldCentered(Canvas.say("span." + one.name().toLowerCase(Locale.ROOT)), x + part / 2, SPANS + 4.2F - 3.5F * 0.37F, 0.37F, Canvas.INK);
                x += part;
            }
        }
        float x = Canvas.X + SIDE, wide = 48, part = wide / 2;
        c.glass(x, BAR, wide, HIGH, HIGH / 2, Canvas.bar(false));
        for (Tab one : new Tab[]{Tab.LIBRARY, Tab.COLLECTIONS}) {
            boolean on = tab == one, lit = c.lit(c.spot(x, BAR, part, HIGH, () -> to(one)));
            if (on || lit) c.box(x + 0.8F, BAR + 0.8F, part - 1.6F, HIGH - 1.6F, HIGH / 2 - 0.8F, (on ? 0x24000000 : 0x14000000) | Canvas.INK & 0xFFFFFF);
            c.mark(one == Tab.LIBRARY ? Canvas.Mark.PICTURES : Canvas.Mark.ALBUMS, x + part / 2 - 2.6F, BAR + 1.5F, 5.2F, on ? Canvas.BLUE : Canvas.INK);
            c.boldCentered(Canvas.say(one == Tab.LIBRARY ? "library" : "collections"), x + part / 2, BAR + 7.6F, 0.28F, on ? Canvas.BLUE : Canvas.INK);
            x += part;
        }
        x = Canvas.RIGHT - SIDE - HIGH;
        boolean lit = c.lit(c.spot(x, BAR, HIGH, HIGH, () -> to(Tab.SEARCH)));
        c.glass(x, BAR, HIGH, HIGH, HIGH / 2, Canvas.bar(lit));
        c.mark(Canvas.Mark.SEARCH, x + 3.2F, BAR + 3.2F, 5.6F, tab == Tab.SEARCH ? Canvas.BLUE : Canvas.INK);
    }

    /** What can be done with the chosen ones, in place of the other bars. */
    private void tools(Canvas c, @Nullable Grid grid) {
        List<Path> chosen = grid == null || grid.chosen == null ? List.of() : grid.all().stream().filter(grid.chosen::contains).toList();
        boolean bin = album != null && album.id().equals(Shelf.BIN), mine = album == null || !album.id().equals(Shelf.SHOTS);
        int back = Canvas.BACK & 0xFFFFFF;
        c.fade(Canvas.X, BAR - 10, Canvas.WIDTH, Canvas.BOTTOM - BAR + 10, 0, back, back | 0xA0000000, back | 0xE0000000);
        c.spot(Canvas.X, BAR - 2, Canvas.WIDTH, Canvas.BOTTOM - BAR + 2, () -> {
        });
        float y = BAR + HIGH / 2 - 1;
        String text = chosen.isEmpty() ? Canvas.say("select_items") : Canvas.say(chosen.size() == 1 ? "one_selected" : "some_selected", chosen.size());
        if (bin) {
            boolean all = chosen.isEmpty() && grid != null;
            List<Path> these = all ? grid.all() : chosen;
            c.button(Canvas.say(all ? "delete_all" : "delete"), Canvas.X + 5, y - 5.5F, 30, 11, Canvas.FILL, () -> trash(these));
            c.button(Canvas.say(all ? "recover_all" : "recover"), Canvas.RIGHT - 35, y - 5.5F, 30, 11, Canvas.BLUE, () -> recover(these));
            return;
        }
        // In the middle of what the buttons leave free.
        float middle = mine ? (Canvas.X + 15.3F + Canvas.RIGHT - 27.3F) / 2 : Canvas.MIDDLE, wide = Math.min(27, c.boldWidth(text) * 0.36F + 6);
        c.glass(middle - wide / 2, y - 4.6F, wide, 9.2F, 4.6F, Canvas.bar(false));
        c.boldCentered(c.boldFit(text, 0.36F, wide - 3), middle, y - 3.5F * 0.36F, 0.36F, Canvas.INK);
        tool(c, Canvas.Mark.SHARE, Canvas.X + 10, y, !chosen.isEmpty(), () -> share(chosen, 0));
        if (!mine) {
            return;
        }
        tool(c, Canvas.Mark.TRASH, Canvas.RIGHT - 10, y, !chosen.isEmpty(), () -> trash(chosen));
        if (chosen.isEmpty()) tool(c, Canvas.Mark.MORE, Canvas.RIGHT - 22, y, false, () -> {
        });
        else {
            boolean loved = chosen.stream().allMatch(photo -> phone.photos.facts.of(photo).loved);
            List<Choices.Choice> more = new ArrayList<>();
            more.add(new Choices.Choice(loved ? Canvas.Mark.HEART_OUT : Canvas.Mark.HEART, Canvas.say(loved ? "unlove" : "love"), () -> {
                phone.photos.change(chosen, fact -> fact.loved = !loved);
                unselect();
            }));
            more.add(new Choices.Choice(Canvas.Mark.ALBUMS, Canvas.say("add_to_album"), () -> sharing.open(chosen, true)));
            Shelf.Album in = album;
            if (in != null && in.own()) {
                more.add(new Choices.Choice(Canvas.Mark.MINUS, Canvas.say("remove_from_album"), () -> {
                    phone.photos.change(chosen, fact -> fact.albums.remove(in.title()));
                    unselect();
                }));
                more.add(new Choices.Choice(Canvas.Mark.TRASH, Canvas.say("delete_album"), true, () -> dissolve(in)));
            }
            tool(c, Canvas.Mark.MORE, Canvas.RIGHT - 22, y, true, () -> menu.open(Canvas.RIGHT - 22, y - 7, true, more.toArray(Choices.Choice[]::new)));
        }
    }

    private static void tool(Canvas c, Canvas.Mark mark, float middle, float y, boolean on, Runnable action) {
        if (on) c.glassMark(mark, middle, y, 10.6F, action);
        else {
            c.glass(middle - 5.3F, y - 5.3F, 10.6F, 10.6F, 5.3F, Canvas.bar(false));
            c.mark(mark, middle - 3.1F, y - 3.1F, 6.2F, Canvas.FAINT);
        }
    }

    // ---------------------------------------------------------------- for other pages

    static GpuTextureView view(Photos.Shown photo) {
        return MinecraftClient.getInstance().getTextureManager().getTexture(photo.id()).getGlTextureView();
    }

    /** Fills a place with a picture and leaves out what's too much. */
    static void picture(Canvas c, Photos.Shown photo, float x, float y, float width, float height, float round) {
        picture(c, photo, x, y, width, height, round, Canvas.WHITE);
    }

    /** All of it in a place of its shape, but without a part of each edge. */
    static void closer(Canvas c, Photos.Shown photo, float[] at, float in, int color) {
        c.image(view(photo), FilterMode.LINEAR, at[0], at[1], at[2], at[3], 0, in, in, 1 - in, 1 - in, color);
    }

    static void picture(Canvas c, Photos.Shown photo, float x, float y, float width, float height, float round, int color) {
        float shape = (float) photo.width() / photo.height(), room = width / height, u = shape > room ? room / shape : 1, v = shape > room ? 1 : shape / room;
        c.image(view(photo), FilterMode.LINEAR, x, y, width, height, round, (1 - u) / 2, (1 - v) / 2, (1 + u) / 2, (1 + v) / 2, color);
    }
}
