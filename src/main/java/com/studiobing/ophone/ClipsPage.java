package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Makes videos out of videos: all the projects somebody has, choosing what goes into one, and {@link Cutting} where it's put together. */
final class ClipsPage extends Page implements Cutting.Host {
    private enum Kind { ALL, VIDEOS, PHOTOS }

    private static final float SIDE = 4, BIG = 36, FIRST = Canvas.LARGE + 2;

    private final Montages montages;
    private @Nullable Cutting cutting;
    private final Pull edits = new Pull();
    private final Choices menu = new Choices();
    private @Nullable Ask ask;

    /** For choosing photos and videos: what happens with them, and whether only one video's sound is wanted. */
    private @Nullable Consumer<List<Path>> then;
    private boolean onlySound;
    private Kind kind = Kind.ALL;
    private Grid grid;
    private final Pull picks = new Pull();
    private int counted = -1;
    private List<Path> all = List.of(), videos = List.of(), photos = List.of();
    private long drawn;

    ClipsPage(Phone phone) {
        super(phone, App.CLIPS);
        montages = new Montages(phone.settings.folder().resolve("clips"));
        grid = grid();
    }

    private Grid grid() {
        Grid grid = new Grid(phone, FIRST, 24);
        grid.chosen = new LinkedHashSet<>();
        return grid;
    }

    // ---------------------------------------------------------------- getting around

    @Override
    boolean night() {
        return true;
    }

    @Override
    void opened() {
        phone.photos.refresh();
        montages.all();
    }

    @Override
    void closed() {
        if (cutting != null) cutting.close();
        cutting = null;
        edits.part = 0;
        then = null;
        ask = null;
        menu.close();
    }

    /** From Photos: a new project with these. */
    @Override
    void start(String how) {
        if (!how.startsWith("new:")) return;
        List<Path> files = new ArrayList<>();
        for (String name : how.substring(4).split("\\|")) if (phone.photos.named(name) instanceof Path file && Files.isRegularFile(file)) files.add(file);
        then = null;
        create(files);
    }

    @Override
    void tick() {
        // It would go on without anybody watching.
        if (cutting != null && (phone.shut() || !phone.out())) cutting.pause();
    }

    private void create(List<Path> files) {
        if (files.isEmpty()) return;
        Montage one = new Montage();
        int number = 1;
        while (named(Canvas.say("clips.project", number))) number++;
        one.name = Canvas.say("clips.project", number);
        enter(one);
        cutting.add(files);
        cutting.seek(0);
    }

    private boolean named(String name) {
        return montages.all().stream().anyMatch(one -> one.name.equals(name));
    }

    private void enter(Montage one) {
        if (cutting != null) cutting.close();
        cutting = new Cutting(phone, one, montages, this);
        edits.part = 0;
    }

    @Override
    public void leave() {
        if (cutting != null) cutting.pause();
        leaving = true;
    }

    /** The editor is on its way down. */
    private boolean leaving;

    @Override
    public void choose(boolean onlySound, Consumer<List<Path>> then) {
        if (cutting != null) cutting.pause();
        this.onlySound = onlySound;
        this.then = then;
        kind = onlySound ? Kind.VIDEOS : Kind.ALL;
        grid = grid();
        counted = -1;
    }

    private void chosen() {
        List<Path> files = grid.chosen == null ? List.of() : List.copyOf(grid.chosen);
        Consumer<List<Path>> to = then;
        then = null;
        if (to != null && !files.isEmpty()) to.accept(files);
    }

    @Override
    boolean back() {
        if (ask != null) {
            ask.close();
            return true;
        }
        if (menu.close()) return true;
        if (then != null) {
            then = null;
            return true;
        }
        if (cutting == null || leaving) return false;
        if (!cutting.back()) leave();
        return true;
    }

    // ---------------------------------------------------------------- the finger

    private boolean over() {
        return ask != null || menu.isOpen();
    }

    @Override
    boolean touches(Vector2f at) {
        if (over()) return false;
        if (then != null) return at.y > Canvas.LARGE && at.y < Canvas.BOTTOM - 17;
        return cutting != null && !leaving && cutting.touches(at);
    }

    @Override
    void down(Vector2f at) {
        if (then != null) grid.down(at);
        else if (cutting != null) cutting.down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (then != null) grid.drag(at);
        else if (cutting != null) cutting.drag(at);
    }

    @Override
    void up(Vector2f at) {
        if (then != null) {
            Path before = onlySound && grid.chosen != null && !grid.chosen.isEmpty() ? grid.chosen.iterator().next() : null;
            grid.up(at);
            if (before != null && grid.chosen.size() > 1) grid.chosen.remove(before);
        } else if (cutting != null) cutting.up(at);
    }

    @Override
    void slide(float by) {
        if (over()) return;
        if (then != null) grid.slide(by);
        else if (cutting != null) cutting.slide(by, true);
        else scroll.by(by);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (!over() && then == null && cutting != null) cutting.wheel(at, down);
        else super.wheel(at, down);
    }

    @Override
    void across(Vector2f at, double right) {
        if (!over() && then == null && cutting != null) cutting.across(right);
    }

    @Override
    boolean typing() {
        return ask != null ? ask.typing() : then == null && cutting != null && cutting.typing();
    }

    @Override
    void type(String text) {
        if (ask != null) ask.type(text);
        else if (cutting != null) cutting.type(text);
    }

    @Override
    boolean hears(String text) {
        return !over() && then == null && cutting != null && cutting.hears(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (ask != null) {
            ask.key(input);
            return true;
        }
        if (then != null) {
            if (!input.isEnter() || grid.chosen == null || grid.chosen.isEmpty()) return false;
            chosen();
            return true;
        }
        return !menu.isOpen() && cutting != null && cutting.key(input);
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        drawn = now;
        edits.go(cutting != null && !leaving, seconds * 15);
        if (leaving && edits.part < 0.01F) {
            leaving = false;
            if (cutting != null) cutting.close();
            cutting = null;
        }
        if (cutting == null || edits.part < 0.995F) {
            projects(c);
            if (cutting != null) c.cover();
        }
        if (cutting != null) c.lower((1 - edits.part) * Canvas.HEIGHT, () -> cutting.draw(c, seconds));
        picks.go(then != null, seconds * 15);
        if (picks.part > 0.01F) {
            c.cover();
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x80 * picks.part) << 24);
            c.lower((1 - picks.part) * Canvas.HEIGHT, () -> picker(c));
        }
        if (menu.shows()) menu.draw(c, seconds);
        if (ask == null) return;
        ask.draw(c, seconds);
        if (ask.gone()) ask = null;
    }

    private void projects(Canvas c) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        List<Montage> all = montages.all();
        float y = FIRST - scroll.at, x = Canvas.X + SIDE, wide = Canvas.WIDTH - 2 * SIDE;
        boolean lit = c.lit(c.spot(x, y, wide, BIG, () -> choose(false, this::create)));
        c.fade(x, y, wide, BIG, 6.5F, lit ? 0xFFFF7A5C : 0xFFFF6A45, lit ? 0xFFFF4A73 : 0xFFFF2D55);
        c.disc(Canvas.MIDDLE, y + 14, 7.4F, Canvas.WHITE);
        c.mark(Canvas.Mark.PLUS, Canvas.MIDDLE - 4, y + 10, 8, 0xFFFF375F);
        c.boldCentered(Canvas.say("clips.new"), Canvas.MIDDLE, y + 25.5F, 0.52F, Canvas.WHITE);
        y += BIG + 7;
        if (!all.isEmpty()) {
            c.bold(Canvas.say("clips.projects"), x, y, 0.52F, Canvas.WHITE);
            y += 8;
        }
        int across = Canvas.columns(2);
        float cell = (wide + 3) / across - 3, high = cell + 12;
        for (int i = 0; i < all.size(); i++) {
            float top = y + i / across * high;
            if (top < Canvas.BOTTOM && top + high > Canvas.Y) project(c, all.get(i), x + i % across * (cell + 3), top, cell);
        }
        scroll.fit(y + scroll.at - FIRST + (all.size() + across - 1) / across * high + 8, Canvas.BOTTOM - FIRST);
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, 28, 0, 0xFF000000, 0xF4000000, 0xD8000000, 0x94000000, 0);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.LARGE - Canvas.Y, () -> {
        });
        c.bold(app.title(), x, Canvas.TOP + 3, 0.8F, Canvas.WHITE);
    }

    private void project(Canvas c, Montage one, float x, float y, float size) {
        boolean lit = c.lit(c.spot(x, y, size, size + 10, () -> enter(one)));
        c.box(x, y, size, size, 4, 0xFF1C1C1E);
        Path file = phone.photos.named(Objects.requireNonNullElse(one.cover(), ""));
        Photos.Shown shown = one.cover() == null || file == null ? null : phone.photos.small(file);
        if (shown != null) PhotosPage.picture(c, shown, x, y, size, size, 4);
        else c.mark(Canvas.Mark.FILM, x + size / 2 - 5, y + size / 2 - 5, 10, 0xFF48484C);
        c.fade(x, y + size - 10, size, 10, 4, 0, 0x99000000);
        c.boldRight(Grid.time(one.seconds(), false), x + size - 2.2F, y + size - 4.6F, 0.34F, Canvas.WHITE);
        if (lit) c.box(x, y, size, size, 4, 0x1EFFFFFF);
        if (phone.films.exporter.makes(one)) {
            c.box(x, y, size, size, 4, 0x80000000);
            c.ring(x + size / 2, y + size / 2, 6, 1.2F, phone.films.exporter.part(), Canvas.WHITE);
        }
        c.bold(c.boldFit(one.name, 0.4F, size - 8), x + 0.5F, y + size + 1.8F, 0.4F, Canvas.WHITE);
        c.text(Shelf.date(Instant.ofEpochMilli(one.changed).atZone(ZoneId.systemDefault()).toLocalDate()), x + 0.5F, y + size + 6.1F, 0.33F, 0xFF8E8E93);
        float middle = x + size - 3, line = y + size + 4.4F;
        lit = c.lit(c.spot(middle - 4.5F, line - 4.4F, 8, 9, () -> menu.open(middle, line > 110 ? line - 4 : line + 4, line > 110,
            new Choices.Choice(Canvas.Mark.PENCIL, Canvas.say("clips.rename"), () -> ask = Ask.name(Canvas.say("clips.rename"), one.name, Canvas.say("save"), name -> {
                one.name = name;
                montages.keep(one);
            })),
            new Choices.Choice(Canvas.Mark.LAYERS, Canvas.say("duplicate"), () -> montages.duplicate(one)),
            new Choices.Choice(Canvas.Mark.TRASH, Canvas.say("delete"), true, () -> ask = Ask.sure(Canvas.say("clips.delete"), one.name, Canvas.say("delete"), () -> montages.delete(one))))));
        c.mark(Canvas.Mark.MORE, middle - 2.6F, line - 2.6F, 5.2F, lit ? Canvas.WHITE : 0xFF8E8E93);
    }

    private void picker(Canvas c) {
        c.box(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0xFF000000);
        if (counted != phone.photos.changes) {
            counted = phone.photos.changes;
            all = phone.photos.all();
            videos = all.stream().filter(Photos::video).toList();
            photos = all.stream().filter(one -> !Photos.video(one)).toList();
        }
        List<Path> these = switch (kind) {
            case ALL -> all;
            case VIDEOS -> videos;
            case PHOTOS -> photos;
        };
        // What was chosen stays chosen while only the videos are shown.
        LinkedHashSet<Path> chosen = new LinkedHashSet<>(Objects.requireNonNullElse(grid.chosen, List.<Path>of()));
        grid.show(these);
        if (grid.chosen != null && grid.chosen.size() < chosen.size()) {
            chosen.retainAll(all);
            grid.chosen = chosen;
        }
        grid.draw(c, null, false, one -> {
        });
        if (these.isEmpty()) {
            c.mark(Canvas.Mark.PICTURES, Canvas.MIDDLE - 7, 66, 14, 0xFF48484C);
            c.boldCentered(Canvas.say("no_photos"), Canvas.MIDDLE, 84, 0.55F, 0xFF8E8E93);
        }
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, 29, 0, 0xFF000000, 0xF4000000, 0xD8000000, 0x94000000, 0);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.LARGE - Canvas.Y, () -> {
        });
        float y = Canvas.TOP + 5.6F;
        c.glassMark(Canvas.Mark.CROSS, Canvas.X + 8, y, 9.4F, () -> then = null);
        int count = grid.chosen == null ? 0 : grid.chosen.size();
        String text = count < 2 || onlySound ? Canvas.say("clips.add") : Canvas.say("clips.add_some", count);
        float wide = c.boldWidth(text) * 0.42F + 8, left = Canvas.RIGHT - 3.3F - wide;
        boolean lit = count > 0 && c.lit(c.spot(left, y - 5.5F, wide, 11, this::chosen));
        c.box(left, y - 4.7F, wide, 9.4F, 4.7F, count == 0 ? 0xFF2C2C2E : lit ? 0xFFFF6482 : Cutting.ACCENT);
        c.boldCentered(text, left + wide / 2, y - 3.5F * 0.42F, 0.42F, count == 0 ? 0xFF77777C : Canvas.WHITE);
        String title = Canvas.say(onlySound ? "clips.video_sound" : count == 0 ? "select_items" : count == 1 ? "one_selected" : "some_selected", count);
        float from = Canvas.X + 14, room = left - from - 2;
        c.boldCentered(c.boldFit(title, 0.44F, room), Math.max(from + Math.min(room, c.boldWidth(title) * 0.44F) / 2, Math.min(Canvas.MIDDLE, left - 2 - Math.min(room, c.boldWidth(title) * 0.44F) / 2)), y - 3.5F * 0.44F, 0.44F, Canvas.WHITE);
        if (onlySound) return;
        float part = 17, x = Canvas.MIDDLE - part * 1.5F, bar = Canvas.BOTTOM - 16;
        c.fade(Canvas.X, bar - 8, Canvas.WIDTH, Canvas.BOTTOM - bar + 8, 0, 0, 0xB3000000);
        c.glass(x - 0.8F, bar, part * 3 + 1.6F, 9.6F, 4.8F, Canvas.bar(false));
        for (Kind one : Kind.values()) {
            boolean on = one == kind, over = c.lit(c.spot(x, bar - 1, part, 11.6F, () -> kind = one));
            if (on || over) c.box(x, bar + 0.8F, part, 8, 4, on ? 0x40FFFFFF : 0x1AFFFFFF);
            c.boldCentered(Canvas.say(one == Kind.ALL ? "span.all" : one == Kind.VIDEOS ? "videos" : "photos"), x + part / 2, bar + 4.8F - 3.5F * 0.38F, 0.38F, Canvas.WHITE);
            x += part;
        }
    }
}
