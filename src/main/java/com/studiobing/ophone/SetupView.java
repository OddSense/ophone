package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * What setting up the phone looks like: "hello" on the wallpaper, a page for each thing to choose, four ways to move around that are really tried, and "welcome".
 * It has all of the glass, and nothing of the phone below it can be reached. {@link Setup} knows what comes when, and this is what happens on each of them.
 */
final class SetupView {
    /** What's on both sides of the words, and how large they are. The title is as large as what's below it, only bold. */
    private static final float SIDE = 7.5F, TITLE = 0.52F, TEXT = 0.46F, LINE = 5.2F;
    private static final float BUTTON = 12;
    /** How long a word takes to write itself, how long it stays, and how long it takes to go again. */
    private static final int WRITES = 2400, STAYS = 2600, GOES = 900, WORD = WRITES + STAYS + GOES + 300;
    /** How long it can be seen that something has worked. */
    private static final int SHOWS = 1500;
    private static final float TAP = 2.5F;

    /** A word that's written on the wallpaper, and how to go on in the same language, with and without a key below the glass. */
    private record Hello(String word, String swipe, String key) {
    }

    private static final Hello[] HELLOS = {new Hello("hello", "Swipe up to open", "Press home to open"),
        new Hello("hoLa", "Desliza hacia arriba para abrir", "Pulsa el botón de inicio para abrir"), new Hello("hallo", "Zum Öffnen nach oben streichen", "Zum Öffnen die Home-Taste drücken")};

    private final Phone phone;
    private final Setup setup;
    /** What the last picture was of, and what that came from. */
    private Setup.@Nullable Step shown, before;
    private final Slide slide = new Slide();
    private final GlassLine glass = new GlassLine();
    private long since, drawn;

    SetupView(Phone phone, Setup setup) {
        this.phone = phone;
        this.setup = setup;
    }

    // ---------------------------------------------------------------- getting around

    /** From the beginning, which comes down over whatever there was. */
    void start() {
        shown = null;
        up.part = 1;
        rises = false;
        falls = true;
    }

    /** It was away for a while. */
    void rest() {
        since = calm = now();
    }

    private static long now() {
        return Util.getMeasuringTimeMs();
    }

    private void go(Setup.Step to) {
        setup.go(to);
    }

    private void next() {
        if (shown != null) go(setup.next(shown));
    }

    void back() {
        Setup.Step now = setup.step();
        if (now == null || rises) return;
        if (now == Setup.Step.HELLO) {
            setup.leaves();
            return;
        }
        go(setup.last(now));
    }

    /** The key below the glass, on those that have one. @param twice whether it's the second time in a moment */
    void home(boolean twice) {
        Setup.Step now = setup.step();
        if (now == null) return;
        if (now.cover()) lift();
        else if (now == Setup.Step.GO_HOME && done == 0) done = now();
        else if (now == Setup.Step.SWITCH && done == 0 && twice) done = now();
    }

    /** Opens what's behind "hello" and "welcome". */
    void lift() {
        if (setup.step() != null && setup.step().cover()) rises = true;
    }

    /** Between two pictures of the game. */
    void tick() {
        stills.tick();
    }

    /** Gives back what only this needed. */
    void forget() {
        table.close();
        glass.close();
        stills.forget();
        shown = before = null;
        up.part = 0;
        rises = false;
    }

    /** Another one has begun. */
    private void enter(Setup.Step to) {
        Setup.Step from = shown;
        before = from;
        shown = to;
        since = calm = now();
        done = 0;
        hold = Hold.NONE;
        keeps();
        list.at = 0;
        models.show = colors.show = true;
        listed = !phone.look().toldListed || phone.look().listed;
        boolean deeper = from != null && to.ordinal() > from.ordinal();
        rises = false;
        if (to.cover()) {
            // It comes down like a lock screen, but the first one of all is just there.
            if (from != null) {
                up.part = 1;
                falls = true;
            }
        } else if (from != null && !from.cover() && !to.lesson()) slide.go(deeper);
        else slide.stop();
        if (to.lesson()) {
            // The page of the next one opens like an app. After looking at the open ones it's the one that's in the middle.
            if (from == null) card.whole();
            else if (!from.lesson()) card.set(Canvas.MIDDLE - Canvas.WIDTH * 0.1F, Canvas.Y + Canvas.HEIGHT * 0.4F, 0.2F);
        } else card.whole();
    }

    // ---------------------------------------------------------------- what was there before something was chosen

    private boolean wasDark, wasAutomatic, wasOpen;
    private Handset wasHandset = Handset.PRO_16;
    private @Nullable Finish wasShade;
    private @Nullable String wasWallpaper;
    /** Whether others may see the picture, and whether players can find this one. Only counts once it's answered. */
    private boolean listed = true;

    private void keeps() {
        Look look = phone.look();
        wasDark = look.dark;
        wasAutomatic = look.automatic;
        wasOpen = look.opened;
        wasHandset = look.handset;
        wasShade = look.shade;
        wasWallpaper = phone.settings.wallpaper();
    }

    /** Nothing was chosen after all. */
    private void later() {
        Look look = phone.look();
        switch (shown) {
            case LOOK -> {
                phone.dark(wasDark);
                look.automatic = wasAutomatic;
            }
            case MODEL -> {
                if (look.handset != wasHandset) phone.become(wasHandset);
                look.opened = wasOpen;
                look.shade = wasShade;
                phone.settings.changed();
            }
            case WALLPAPER -> phone.settings.wallpaper(wasWallpaper);
            case null, default -> {
            }
        }
        next();
    }

    private void messages(boolean on) {
        Look look = phone.look();
        look.invited = true;
        look.anywhere = on;
        if (on) {
            look.toldListed = true;
            look.listed = listed;
        }
        phone.settings.changed();
        phone.chats.meet();
        next();
    }

    private void siri(boolean on) {
        phone.siri.answered(on);
        next();
    }

    // ---------------------------------------------------------------- the finger

    private enum Hold {
        NONE, TAP,
        /** What's written on the wallpaper, on its way up. */
        COVER,
        /** The page that's open, on its way home or to the other ones. */
        CARD, CONTROLS, NOTICES,
        /** A row that goes to the side, and a list. */
        ROW, LIST,
        /** Something that doesn't do anything here. */
        NOTHING
    }

    private Hold hold = Hold.NONE;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private @Nullable Row row;
    /** How far "hello" and "welcome" have gone up, and whether they're on their way. */
    private final Pull up = new Pull(), controls = new Pull(), notices = new Pull();
    private boolean rises, falls;
    /** Since when nobody has touched it, and since when it's done. */
    private long calm, done;
    private final Card card = new Card();
    /** How much of the other open apps can be seen. */
    private float others;
    private final Page.Scroll list = new Page.Scroll();

    void down(Vector2f glass) {
        Vector2f at = place(shown).in(glass);
        start.set(at);
        last.set(at);
        hold = rises || done != 0 || slide.moves() ? Hold.NOTHING : Hold.TAP;
    }

    void drag(Vector2f glass) {
        Vector2f at = place(shown).in(glass);
        float right = at.x - start.x, down = at.y - start.y;
        if (hold == Hold.TAP && at.distance(start) > TAP) begin(right, down);
        switch (hold) {
            case COVER -> up.to(-down / Canvas.HEIGHT);
            case CARD -> card.follow(start.x, start.y, at.x, at.y, Math.max(0, -down));
            case CONTROLS -> controls.to((at.y - Canvas.Y) / Canvas.HEIGHT);
            case NOTICES -> notices.to((at.y - Canvas.Y) / Canvas.HEIGHT);
            case ROW -> row.by(last.x - at.x);
            case LIST -> list.by(last.y - at.y);
            default -> {
            }
        }
        last.set(at);
    }

    /** It isn't only a tap, so what is it? */
    private void begin(float right, float down) {
        boolean sideways = Math.abs(right) > Math.abs(down);
        hold = Hold.NOTHING;
        switch (shown) {
            case HELLO, WELCOME -> {
                if (down < 0 && !sideways) hold = Hold.COVER;
                falls &= hold != Hold.COVER;
            }
            case GO_HOME, SWITCH -> {
                if (start.y >= Canvas.END - 6 && down < 0) hold = Hold.CARD;
            }
            case CONTROLS, NOTICES -> {
                // As far from the top as it takes for a mouse, and the sides are where they always are.
                if (start.y < Canvas.TOP + 9 && down > 0 && start.x >= Canvas.MIDDLE + 11 == (shown == Setup.Step.CONTROLS)) hold = shown == Setup.Step.CONTROLS ? Hold.CONTROLS : Hold.NOTICES;
                if (hold != Hold.NOTHING) (hold == Hold.CONTROLS ? controls : notices).grab();
            }
            case MODEL -> {
                row = models.has(start) ? models : colors.has(start) ? colors : null;
                if (row != null && sideways) hold = Hold.ROW;
            }
            case WALLPAPER -> hold = Hold.LIST;
            case null, default -> {
            }
        }
    }

    /**
     * @param rests whether the finger had stopped before it went up
     * @return whether it never moved, so what's below it can be pressed
     */
    boolean up(Vector2f glass, Vector2f speed, boolean rests) {
        Vector2f at = place(shown).in(glass);
        Hold was = hold;
        hold = Hold.NONE;
        calm = now();
        float far = start.y - at.y;
        switch (was) {
            case COVER -> rises = far > Canvas.HEIGHT * 0.2F && speed.y < Pull.FLICK || far > 5 && speed.y < -Pull.FLICK;
            case CARD -> {
                // The same as everywhere else: one goes home, and resting on the way goes to the open apps.
                boolean goes = far > 5 && speed.y < Pull.FLICK, stops = rests && far > 12;
                if (goes && stops == (shown == Setup.Step.SWITCH)) done = now();
            }
            case CONTROLS, NOTICES -> {
                if ((was == Hold.CONTROLS ? controls : notices).let(speed.y)) done = now();
            }
            case ROW -> row.let(-speed.x);
            default -> {
            }
        }
        if (was == Hold.TAP && shown != null && shown.cover()) up.part = 0.05F;
        return was == Hold.TAP;
    }

    /** The finger is gone, and it didn't want anything. */
    void lost() {
        controls.held = notices.held = false;
        hold = Hold.NONE;
        calm = now();
    }

    void wheel(Vector2f glass, float down) {
        if (shown == null) return;
        Vector2f at = place(shown).in(glass);
        switch (shown) {
            case WALLPAPER -> list.by(down * 14);
            case MODEL -> (models.has(at) ? models : colors).by(down * 11);
            default -> {
            }
        }
    }

    // ---------------------------------------------------------------- where a page is

    /** Most phones have it on all of their glass. The outer screen of one that opens keeps the strip with its camera, and opened it's a card in the middle. */
    private record Place(float x, float y, float size, int width, float round, float near) {
        boolean whole() {
            return size == 1 && width == Canvas.WIDTH;
        }

        boolean card() {
            return size < 1;
        }

        Vector2f in(Vector2f at) {
            return new Vector2f(Canvas.X + (at.x - Canvas.X - x) / size, Canvas.Y + (at.y - Canvas.Y - y) / size);
        }
    }

    private Place place(Setup.@Nullable Step what) {
        if (what == null || what.cover() || what.lesson()) return new Place(0, 0, 1, Canvas.WIDTH, Canvas.ROUND, Canvas.NEAR);
        return switch (phone.look().front()) {
            case HOLE -> new Place(0, 0, 1, Canvas.WIDTH - Pane.RAIL, 0, Canvas.NEAR);
            case NOTHING -> {
                int width = 112;
                float size = 0.92F;
                yield new Place((Canvas.WIDTH - width * size) / 2, Canvas.HEIGHT * (1 - size) / 2, size, width, 9, 9);
            }
            default -> new Place(0, 0, 1, Canvas.WIDTH, Canvas.ROUND, Canvas.NEAR);
        };
    }

    /** Draws something there as if that was all of the glass. */
    private static void in(Canvas c, Place at, Consumer<Canvas> what) {
        if (at.whole()) {
            what.accept(c);
            return;
        }
        Paint.Shift was = c.paint.shift();
        float x = Canvas.X + at.x - Canvas.X * at.size, y = Canvas.Y + at.y - Canvas.Y * at.size;
        Canvas.narrow(at.width, at.round, at.near, () -> {
            Canvas on = new Canvas(c.paint, c.mouse == null ? null : at.in(c.mouse));
            c.paint.shift(new Paint.Shift(was.x() + x * was.size(), was.y() + y * was.size(), was.size() * at.size));
            what.accept(on);
            c.paint.shift(was);
            for (Canvas.Spot spot : on.spots) c.spots.add(new Canvas.Spot(x + spot.x() * at.size, y + spot.y() * at.size, spot.width() * at.size, spot.height() * at.size, spot.action()));
        });
    }

    /** Siri is always black. */
    private static boolean black(Setup.Step what) {
        return what == Setup.Step.SIRI || what == Setup.Step.VOICE;
    }

    private boolean night(Setup.Step what) {
        return black(what) || phone.look().dark;
    }

    /** Whether the clock at the top has to be black. */
    boolean pale() {
        Setup.Step now = shown;
        if (home) return Wallpaper.light(phone);
        if (now == null || now.cover() && up.part < 0.95F) return false;
        if (now.lesson()) return controls.part < 0.97F && notices.part < 0.5F && (card.size > 0.9F ? !phone.look().dark : Wallpaper.light(phone));
        // Next to a card there's the wallpaper.
        if (phone.look().front() == Handset.Front.NOTHING) return false;
        if (slides()) now = Setup.Step.values()[slide.depth() < 0.5F ? Math.min(now.ordinal(), before.ordinal()) : Math.max(now.ordinal(), before.ordinal())];
        return !now.cover() && !night(now);
    }

    /** Whether one page is pushing another one away. */
    private boolean slides() {
        return slide.moves() && before != null && !before.cover() && !before.lesson();
    }

    boolean paleBelow() {
        return shown != null && shown.lesson() && controls.part < 0.03F && notices.part < 0.03F && (card.isWhole() ? !phone.look().dark : Wallpaper.light(phone));
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        Setup.Step now = setup.step();
        if (now == null) return;
        if (now != shown) enter(now);
        if (!phone.again) move(now, seconds);
        now = setup.step();
        if (now == null) {
            // That was the last one.
            phone.scene(c);
            return;
        }
        if (now != shown) enter(now);
        if (now.cover()) cover(c, now, seconds);
        else if (now.lesson()) lesson(c, now, seconds);
        else page(c, now);
    }

    private void move(Setup.Step now, float seconds) {
        drawn = now();
        if (now.cover()) {
            if (hold != Hold.COVER) up.part = Phone.toward(up.part, rises ? 1 : 0, seconds * 11);
            falls &= up.part > 0 && !rises;
            if (rises && up.part == 1) {
                rises = false;
                up.part = 0;
                if (now == Setup.Step.WELCOME) setup.done();
                else go(setup.next(now));
                return;
            }
        }
        boolean deck = now == Setup.Step.SWITCH && done != 0, home = now == Setup.Step.GO_HOME && done != 0;
        if (hold != Hold.CARD) {
            card.held = false;
            if (deck) card.toward(Canvas.MIDDLE - Canvas.WIDTH * DECK / 2, Canvas.Y + Canvas.HEIGHT * (1 - DECK) / 2, DECK, seconds * 12);
            else if (home) {
                Home.Place icon = phone.home.place(App.SETTINGS);
                card.toward(icon.x(), icon.y(), icon.wide() / Canvas.WIDTH, seconds * 11);
            } else card.toward(Canvas.X, Canvas.Y, 1, seconds * 10);
        }
        others = Phone.toward(others, deck || now == Setup.Step.SWITCH && hold == Hold.CARD && start.y - last.y > 12 ? 1 : 0, seconds * 9);
        controls.go(now == Setup.Step.CONTROLS && done != 0, seconds * 14);
        notices.go(now == Setup.Step.NOTICES && done != 0, seconds * 14);
        models.move(seconds);
        colors.move(seconds);
        if (now.lesson() && done != 0 && now() - done > SHOWS) next();
    }

    /** What's always there, on top of it. */
    void above(Canvas c, float seconds) {
        Setup.Step now = setup.step();
        // It doesn't know what time it is before somebody has said hello.
        boolean still = now == Setup.Step.HELLO && up.part < 0.5F || notices.part > 0.5F;
        // The controls have their own, with two buttons where this is.
        if (controls.part <= 0.03F) phone.shade.status(c, still);
        // What goes on there can be seen, but not pressed.
        List<Canvas.Spot> mine = new ArrayList<>(c.spots);
        phone.island.draw(c, seconds, false, null);
        c.spots.clear();
        c.spots.addAll(mine);
        if (now != null && (now.cover() || now.lesson())) phone.shade.line(c, hold == Hold.CARD || hold == Hold.COVER);
    }

    // ---------------------------------------------------------------- hello and welcome

    private void cover(Canvas c, Setup.Step now, float seconds) {
        if (up.part > 0) {
            // What it comes down over, or what comes next.
            if (falls ? before == null : now == Setup.Step.WELCOME) phone.scene(c);
            else if (!falls || !before.lesson()) page(c, falls ? before : setup.next(now));
            else lesson(c, before, seconds);
            c.cover();
        }
        float far = up.part * Canvas.HEIGHT;
        c.paint.shift(new Paint.Shift(0, -far, 1));
        c.window(Canvas.Y + far, Canvas.BOTTOM, Canvas.ROUND);
        Wallpaper.draw(c, phone, Wallpaper.now(phone), Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
        // The words at the bottom are white on any wallpaper.
        c.fade(Canvas.X, Canvas.BOTTOM - 46, Canvas.WIDTH, 46, 0, 0, 0x59000000);
        float small = Math.min(Canvas.WIDTH * 0.7F, 84), y = Canvas.Y + Canvas.HEIGHT * 0.5F;
        long time = Math.max(0, now() - since - 350);
        if (now == Setup.Step.HELLO) {
            Hello one = HELLOS[(int) (time / WORD % HELLOS.length)];
            float at = time % WORD, goes = ease((at - WRITES - STAYS) / GOES);
            Handwriting word = Handwriting.of(one.word);
            write(c, word, y, small / Handwriting.of("hello").wide, goes, ease(at / WRITES));
            float shows = Math.clamp(Math.min((at - 500) / 500, (WORD - 400 - at) / 400), 0, 1);
            // It gets a little brighter and darker, like on a real one.
            shows *= 0.9F + 0.1F * (float) Math.cos(at / 1100);
            hint(c, phone.look().front() == Handset.Front.BUTTON ? one.key : one.swipe, shows);
        } else {
            Handwriting word = Handwriting.of("wElcomE");
            write(c, word, y - 4, Math.min(Canvas.WIDTH * 0.82F, 104) / word.wide, 0, ease(time / 2600F));
            float shows = Math.clamp((time - 1100) / 600F, 0, 1);
            if (shows > 0) {
                int white = Math.round(255 * shows) << 24 | 0xFFFFFF;
                c.boldCentered(Canvas.say("setup.welcome"), Canvas.MIDDLE, y + 9, 0.56F, white);
            }
            float wide = Math.min(Canvas.WIDTH - 2 * SIDE, 72), x = Canvas.MIDDLE - wide / 2, top = Canvas.BOTTOM - 21;
            boolean lit = c.lit(c.spot(x, top, wide, BUTTON, this::lift));
            c.glass(x, top, wide, BUTTON, BUTTON / 2, lit ? 0x70FFFFFF : 0x40FFFFFF);
            c.boldCentered(Canvas.say("setup.begin"), Canvas.MIDDLE, top + (BUTTON - 3.6F) / 2, 0.5F, Canvas.WHITE);
        }
        c.whole();
        c.paint.shift(Paint.Shift.NONE);
    }

    /** In glass, with room for its highest letters, the lowest ones and their shadow. */
    private void write(Canvas c, Handwriting word, float y, float small, float from, float to) {
        float up = small * 2.2F, high = small * 3;
        glass.draw(c, word.lines(Canvas.MIDDLE, Canvas.Y + up, small, from, to), Handwriting.THICK * small, y - up, high,
            on -> Wallpaper.draw(on, phone, Wallpaper.now(phone), Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE));
    }

    private static void hint(Canvas c, String text, float shows) {
        if (shows < 0.02F) return;
        float size = Math.min(0.46F, (Canvas.WIDTH - 8F) / c.boldWidth(text)), y = Canvas.BOTTOM - 13;
        // Soft enough to be no second line of words, and there on a bright wallpaper.
        for (int i = 0; i < 8; i++) {
            double way = i * Math.PI / 4;
            c.boldCentered(text, Canvas.MIDDLE + 0.3F * (float) Math.cos(way), y + 0.15F + 0.3F * (float) Math.sin(way), size, Math.round(0x0E * shows) << 24);
        }
        c.boldCentered(text, Canvas.MIDDLE, y, size, Math.round(255 * shows) << 24 | 0xFFFFFF);
    }

    private static float ease(float part) {
        part = Math.clamp(part, 0, 1);
        return part * part * (3 - 2 * part);
    }

    // ---------------------------------------------------------------- the pages

    private void page(Canvas c, Setup.Step now) {
        Place at = place(now);
        if (at.card()) {
            c.frost(Canvas.behind, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x26000000);
            float wide = at.width * at.size, high = Canvas.HEIGHT * at.size;
            for (int i = 4; i > 0; i--) c.box(Canvas.X + at.x - i * 0.7F, Canvas.Y + at.y - i * 0.7F + 1, wide + i * 1.4F, high + i * 1.4F, 9 + i * 0.7F, 0x0A000000);
        } else if (!at.whole()) {
            // The strip next to it is as if it went on there.
            int color = ground(now);
            if (slides()) color = Canvas.mix(color, ground(before), now.ordinal() > before.ordinal() ? 1 - slide.depth() : slide.depth());
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, color);
        }
        Setup.Step from = before;
        in(c, at, on -> {
            if (slides()) slide.draw(on, () -> inside(on, from), () -> inside(on, now));
            else inside(on, now);
        });
    }

    private int ground(Setup.Step what) {
        return night(what) ? Canvas.BLACK : Canvas.WHITE;
    }

    /** How far down the first thing on a page is. A card has no clock above it. */
    private float top() {
        return phone.look().front() == Handset.Front.NOTHING ? Canvas.Y + 3 : Canvas.TOP;
    }

    private void inside(Canvas c, Setup.Step what) {
        Canvas.always(night(what), () -> {
            c.back(ground(what));
            switch (what) {
                case LOOK -> look(c);
                case MODEL -> model(c);
                case WALLPAPER -> wallpaper(c);
                case MESSAGES -> messages(c);
                case SIRI -> siri(c);
                case VOICE -> voice(c);
                case TOUR -> tour(c);
                default -> {
                }
            }
        });
    }

    /** The round button that goes back, which every page has in the same place. */
    private void way(Canvas c) {
        float x = Canvas.X + 8.2F, y = top() + 5, round = 4.6F;
        boolean lit = c.lit(c.spot(x - 6, y - 6, 12, 12, this::back));
        if (!Canvas.isDark()) for (int i = 3; i > 0; i--) c.disc(x, y + 0.3F, round + i * 0.35F, 0x07000000);
        c.disc(x, y, round, Canvas.isDark() ? lit ? 0xFF48484A : 0xFF2A2A2C : lit ? 0xFFE9E9EC : Canvas.WHITE);
        c.rim(x - round, y - round, round * 2, round * 2, round, Canvas.isDark() ? 0.7F : 0.25F);
        c.mark(Canvas.Mark.BACK, x - 2.9F, y - 2.7F, 5.4F, Canvas.INK);
    }

    /** What it's about, and a few more words below that. Returns where they end. */
    private static float words(Canvas c, String title, String text, float y) {
        float room = Canvas.WIDTH - 2 * SIDE;
        for (var line : Letters.SEMIBOLD.wrap(title, room / TITLE)) {
            c.text(line, Canvas.X + SIDE, y, TITLE, Canvas.INK);
            y += LINE + 0.5F;
        }
        for (var line : c.wrap(text, TEXT, room)) {
            c.text(line, Canvas.X + SIDE, y, TEXT, Canvas.SOFT);
            y += LINE;
        }
        return y;
    }

    /** The blue button at the bottom, and the one below it that doesn't change anything. Returns where they start. */
    private float buttons(Canvas c, String yes, Runnable does, String no, Runnable doesNot) {
        float x = Canvas.X + SIDE, wide = Canvas.WIDTH - 2 * SIDE, low = Canvas.BOTTOM - 4.5F - BUTTON, high = low - BUTTON - 1.4F;
        c.button(yes, x, high, wide, BUTTON, Canvas.BLUE, does);
        boolean lit = c.lit(c.spot(x, low, wide, BUTTON, doesNot));
        if (!Canvas.isDark()) for (int i = 3; i > 0; i--) c.box(x - i * 0.35F, low - i * 0.35F + 0.3F, wide + i * 0.7F, BUTTON + i * 0.7F, BUTTON / 2 + i * 0.35F, 0x07000000);
        c.box(x, low, wide, BUTTON, BUTTON / 2, Canvas.isDark() ? lit ? 0xFF3E3E42 : 0xFF262629 : lit ? 0xFFEDEDF0 : Canvas.WHITE);
        c.boldCentered(c.boldFit(no, 0.52F, wide - 5), Canvas.MIDDLE, low + (BUTTON - 3.64F) / 2, 0.52F, Canvas.INK);
        return high;
    }

    private float buttons(Canvas c) {
        return buttons(c, Canvas.say("continue"), this::next, Canvas.say("setup.later"), this::later);
    }

    private static int plate(boolean lit) {
        return Canvas.isDark() ? lit ? 0xFF3A3A3C : 0xFF1C1C1E : lit ? 0xFFDEDEE3 : 0xFFF1F1F5;
    }

    // light or dark

    private void look(Canvas c) {
        way(c);
        float y = words(c, Canvas.say("setup.look"), Canvas.say("setup.look_info"), top() + 15), end = buttons(c);
        Look look = phone.look();
        float gap = 4, wide = Math.min((Canvas.WIDTH - 2 * SIDE - 2 * gap) / 3, 20), high = wide * 2.05F, all = 3 * wide + 2 * gap, top = (y + end - high - 15) / 2;
        for (int i = 0; i < 3; i++) {
            int which = i;
            float x = Canvas.MIDDLE - all / 2 + i * (wide + gap);
            boolean on = i == 2 ? look.automatic : !look.automatic && look.dark == (i == 1);
            boolean lit = c.lit(c.spot(x - gap / 2, top - 2, wide + gap, high + 17, () -> {
                phone.dark(which == 2 ? phone.look().dark : which == 1);
                phone.look().automatic = which == 2;
            }));
            small(c, x, top, wide, high, i);
            c.centered(Canvas.say(i == 0 ? "light" : i == 1 ? "dark" : "setup.auto"), x + wide / 2, top + high + 3, 0.42F, Canvas.INK);
            check(c, x + wide / 2, top + high + 11.5F, on, lit);
        }
    }

    private static void check(Canvas c, float x, float y, boolean on, boolean lit) {
        c.disc(x, y, 2.5F, on ? Canvas.BLUE : lit ? Canvas.SOFT : Canvas.FAINT);
        if (on) c.mark(Canvas.Mark.CHECK, x - 1.6F, y - 1.55F, 3.2F, Canvas.WHITE);
        else c.disc(x, y, 2.15F, Canvas.BACK);
    }

    /** A lock screen in the light, in the dark, or half of each. */
    private void small(Canvas c, float x, float y, float wide, float high, int how) {
        float round = wide * 0.17F, middle = x + wide / 2;
        String wall = Wallpaper.now(phone);
        Wallpaper.draw(c, phone, wall, x, y, wide, high, round, Canvas.WHITE);
        float from = how == 0 ? x + wide : how == 1 ? x : middle;
        if (from < x + wide) c.part(x, y, wide, high, round, from, y, x + wide, y + high, 0x80000000);
        c.boldCentered("9:41", middle, y + high * 0.13F, wide * 0.036F, 0xF2FFFFFF);
        for (int i = 0; i < 2; i++) {
            float in = wide * 0.07F, top = y + high * (0.62F + i * 0.125F), tall = high * 0.1F, width = wide - 2 * in;
            c.box(x + in, top, width, tall, tall * 0.4F, 0xB4FFFFFF);
            if (from < x + wide) c.part(x + in, top, width, tall, tall * 0.4F, from, top, x + wide, top + tall, 0xE62C2C30);
            c.box(x + in + tall * 0.24F, top + tall * 0.24F, tall * 0.52F, tall * 0.52F, tall * 0.14F, i == 0 ? Canvas.GREEN : Canvas.BLUE);
        }
        c.rim(x, y, wide, high, round, 0.5F);
    }

    // which phone it is

    /** Things next to each other, of which more can be seen by pulling at them. */
    private static final class Row {
        private final float step;
        private float at, speed, top, high, most;
        /** Whether it still has to go where the chosen one is. */
        boolean show = true;

        Row(float step) {
            this.step = step;
        }

        boolean has(Vector2f place) {
            return place.y >= top && place.y < top + high;
        }

        void by(float more) {
            at = Within.of(at + more, 0, most);
            speed = 0;
        }

        /** @param speed of what's under the finger, in pixels a millisecond */
        void let(float speed) {
            this.speed = Math.abs(speed) > 0.03F ? speed : 0;
        }

        void move(float seconds) {
            if (speed == 0) return;
            at = Within.of(at + speed * seconds * 1000, 0, most);
            speed = Phone.toward(speed, 0, seconds * 4);
        }

        void draw(Canvas c, float y, float high, int count, int chosen, Each each, IntConsumer pick) {
            top = y;
            this.high = high;
            float left = Canvas.X + SIDE - 2, room = Canvas.WIDTH - 2 * (SIDE - 2), long1 = count * step;
            most = Math.max(0, long1 - room);
            if (show) at = (chosen + 0.5F) * step - room / 2;
            show = false;
            at = Within.of(at, 0, most);
            float start = left - at + Math.max(0, (room - long1) / 2);
            for (int i = 0; i < count; i++) {
                int which = i;
                float x = start + i * step;
                if (x + step < Canvas.X || x > Canvas.RIGHT) continue;
                each.draw(i, x + step / 2, y + high / 2, c.lit(c.spot(x, y, step, high, () -> pick.accept(which))));
            }
        }
    }

    private interface Each {
        void draw(int i, float x, float y, boolean lit);
    }

    private final Row models = new Row(12), colors = new Row(10.4F);
    private final Turntable table = new Turntable();

    private void model(Canvas c) {
        float y = words(c, Canvas.say("setup.model"), Canvas.say("setup.model_info"), top() + 15) + 1, end = buttons(c);
        way(c);
        Look look = phone.look();
        Handset now = look.handset;
        float rows = end - 30, wide = Canvas.WIDTH - 6, high = rows - y - 11;
        if (!phone.again && !slide.moves() || table.view() == null) {
            float turn = (drawn % 14_000) / 14_000F, degrees = 360 * turn + 180 - 26 * MathHelper.sin(turn * MathHelper.TAU);
            table.draw(Math.round(wide * 12), Math.round(high * 12), degrees, SettingsPage.TILT, 0, Math.min(0.92F, SettingsPage.size(Model.of(now), phone.open(), wide, high) * 1.12F), Wear.of(look), phone.open(),
                look.flashlight, phone.mirror);
        }
        if (table.view() != null) c.image(table.view(), FilterMode.LINEAR, Canvas.X + 3, y, wide, high, 0, 0, 1, 1, 0);
        c.boldCentered(now.title, Canvas.MIDDLE, rows - 10, 0.5F, Canvas.INK);
        c.centered(look.finish().title, Canvas.MIDDLE, rows - 4.6F, 0.38F, Canvas.SOFT);
        int color = List.of(Finish.LIST).indexOf(look.finish()), model = List.of(Handset.LIST).indexOf(now);
        colors.draw(c, rows, 12, Finish.LIST.length, color, (i, x, at, lit) -> {
            Finish one = Finish.LIST[i];
            if (i == color || lit) {
                c.disc(x, at, 5, i == color ? Canvas.BLUE : Canvas.GRAY);
                c.disc(x, at, 4.35F, Canvas.BACK);
            }
            int back = 0xFF000000 | one.back, edge = 0xFF000000 | one.metal;
            c.fade(x - 3.7F, at - 3.7F, 7.4F, 7.4F, 3.7F, Canvas.mix(edge, Canvas.WHITE, 0.4F), Canvas.mix(edge, Canvas.BLACK, 0.12F), Canvas.mix(edge, Canvas.BLACK, 0.3F));
            c.fade(x - 3.1F, at - 3.1F, 6.2F, 6.2F, 3.1F, Canvas.mix(back, Canvas.WHITE, 0.22F), back, Canvas.mix(back, Canvas.BLACK, 0.12F));
        }, i -> {
            look.shade = Finish.LIST[i];
            phone.settings.changed();
        });
        models.draw(c, rows + 13, 15, Handset.LIST.length, model, (i, x, at, lit) -> {
            if (i == model || lit) c.box(x - 5.5F, at - 7.2F, 11, 14.4F, 3, i == model ? Canvas.BLUE : Canvas.GRAY);
            if (i == model) c.box(x - 4.9F, at - 6.6F, 9.8F, 13.2F, 2.4F, plate(false));
            Bezel.small(c, Handset.LIST[i], look.finish(), x, at, 11);
        }, i -> {
            if (Handset.LIST[i] != phone.look().handset) phone.become(Handset.LIST[i]);
        });
        // They go on beyond the edge.
        fades(c, rows, 29);
    }

    private static void fades(Canvas c, float y, float high) {
        for (int i = 0; i < 6; i++) {
            int color = Math.round(0xFF * (1 - i / 6F)) << 24 | Canvas.BACK & 0xFFFFFF;
            c.rect(Canvas.X + i * 0.7F, y, 0.72F, high, color);
            c.rect(Canvas.RIGHT - (i + 1) * 0.7F, y, 0.72F, high, color);
        }
    }

    // the wallpaper

    private void wallpaper(Canvas c) {
        float from = top() + 15 + 2 * LINE + 7, end = Canvas.BOTTOM - 4.5F - 2 * BUTTON - 3.4F, room = Canvas.WIDTH - 2 * SIDE;
        for (String line : new String[]{Canvas.say("setup.wallpaper"), Canvas.say("setup.wallpaper_info")}) from += Math.max(0, c.wrap(line, TEXT, room).size() - 1) * LINE;
        List<String> all = Wallpaper.GROUPS.stream().flatMap(group -> group.words().stream()).toList();
        int across = Canvas.WIDTH / 24;
        float gap = 3, wide = (room - (across - 1) * gap) / across, high = wide * Math.min(2.05F, Math.max(1.4F, (float) Canvas.HEIGHT / Canvas.WIDTH)), step = high + gap;
        list.fit((all.size() + across - 1) / across * step + 3, end - from);
        String now = Wallpaper.now(phone);
        c.clip(from - 2, end);
        for (int i = 0; i < all.size(); i++) {
            String one = all.get(i);
            float x = Canvas.X + SIDE + i % across * (wide + gap), y = from + i / across * step - list.at, round = wide * 0.17F;
            if (y > end || y + high < from - 2) continue;
            boolean on = one.equals(now), lit = c.lit(c.spot(x - gap / 2, y - gap / 2, wide + gap, step, () -> phone.settings.wallpaper(one)));
            if (on || lit) c.box(x - 1.3F, y - 1.3F, wide + 2.6F, high + 2.6F, round + 1.3F, on ? Canvas.BLUE : Canvas.GRAY);
            if (on || lit) c.box(x - 0.6F, y - 0.6F, wide + 1.2F, high + 1.2F, round + 0.6F, Canvas.BACK);
            Wallpaper.small(c, phone, one, x, y, wide, high, round, high * 0.13F, wide * 0.036F);
            if (on) check(c, x + wide - 3.6F, y + high - 3.6F, true, false);
        }
        c.clip();
        // It goes on below the words and the buttons.
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, from - 2 - Canvas.Y, Canvas.BACK);
        int none = Canvas.BACK & 0xFFFFFF;
        if (list.at < list.most - 0.5F) c.fade(Canvas.X, end - 8, Canvas.WIDTH, 8, 0, none, Canvas.BACK);
        if (list.at > 0.5F) c.fade(Canvas.X, from - 2, Canvas.WIDTH, 5, 0, Canvas.BACK, none);
        c.rect(Canvas.X, end, Canvas.WIDTH, Canvas.BOTTOM - end, Canvas.BACK);
        words(c, Canvas.say("setup.wallpaper"), Canvas.say("setup.wallpaper_info"), top() + 15);
        buttons(c);
        way(c);
    }

    // who it belongs to

    /** On a plate of its own, with a switch and a few more words. */
    private static float toggle(Canvas c, Canvas.Mark mark, String title, String text, boolean on, float y, Runnable action) {
        float x = Canvas.X + SIDE, wide = Canvas.WIDTH - 2 * SIDE;
        var lines = c.wrap(text, 0.34F, wide - 29);
        float high = Math.max(12, 9.4F + lines.size() * 3.8F);
        boolean lit = c.lit(c.spot(x, y, wide, high, action));
        c.box(x, y, wide, high, 4.6F, plate(lit));
        c.mark(mark, x + 3, y + high / 2 - 3, 6, Canvas.BLUE);
        c.bold(c.boldFit(title, 0.42F, wide - 29), x + 12, y + 3.4F, 0.42F, Canvas.INK);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), x + 12, y + 8 + i * 3.8F, 0.34F, Canvas.SOFT);
        c.toggle(x + wide - 14.6F, y + (high - 8) / 2, on);
        return y + high + 2;
    }

    // who can write

    private void messages(Canvas c) {
        way(c);
        Look look = phone.look();
        float y = top() + 11;
        c.mark(Canvas.Mark.CHAT, Canvas.MIDDLE - 8, y, 16, Canvas.BLUE);
        y = words(c, Canvas.say("message_anywhere"), "", y + 20) + 2;
        y = feature(c, Canvas.Mark.GLOBE, "anywhere_reach", "anywhere_reach_info", y);
        y = feature(c, Canvas.Mark.LOCK, "anywhere_private", "anywhere_private_info", y);
        toggle(c, Canvas.Mark.PEOPLE, Canvas.say("player_list"), Canvas.say("player_list_info"), listed, y, () -> listed = !listed);
        boolean on = look.anywhere;
        buttons(c, Canvas.say(on ? "continue" : "turn_on"), () -> messages(true), Canvas.say(on ? "setup.turn_off" : "not_now"), () -> messages(false));
    }

    private static float feature(Canvas c, Canvas.Mark mark, String title, String text, float y) {
        float x = Canvas.X + SIDE, room = Canvas.WIDTH - 2 * SIDE - 11.5F;
        c.mark(mark, x, y + 1, 7.6F, Canvas.BLUE);
        c.bold(Canvas.say(title), x + 11.5F, y, 0.42F, Canvas.INK);
        y += 4.9F;
        for (var line : c.wrap(Canvas.say(text), 0.4F, room)) {
            c.text(line, x + 11.5F, y, 0.4F, Canvas.SOFT);
            y += 4.4F;
        }
        return y + 2.8F;
    }

    // Siri

    private void siri(Canvas c) {
        boolean on = phone.look().meetsSiri && phone.look().siri;
        talks(c, Canvas.say("app.siri"), Canvas.say("siri.about"), Canvas.say("siri.privacy"));
        buttons(c, Canvas.say(on ? "continue" : "siri.turn_on"), () -> siri(true), Canvas.say(on ? "setup.turn_off" : "setup.later"), () -> siri(false));
        way(c);
    }

    private void voice(Canvas c) {
        talks(c, Canvas.say("kore.title"), Canvas.say("kore.download", phone.siri.kore.kit().megabytes()), "");
        buttons(c, Canvas.say("download"), () -> voice(true), Canvas.say("not_now"), () -> voice(false));
        way(c);
    }

    private void voice(boolean kore) {
        phone.siri.kore.choose(kore);
        next();
    }

    /** What's said about it goes up from the buttons, and its light has the rest. */
    private void talks(Canvas c, String title, String text, String small) {
        float room = Canvas.WIDTH - 2 * SIDE, y = Canvas.BOTTOM - 4.5F - 2 * BUTTON - 5;
        var lines = c.wrap(text, TEXT, room);
        var fine = small.isEmpty() ? List.<net.minecraft.text.OrderedText>of() : c.wrap(small, 0.31F, room);
        y -= fine.size() * 3.4F + (fine.isEmpty() ? 0 : 2) + lines.size() * LINE + LINE + 0.5F;
        float middle = (top() + 12 + y) / 2;
        phone.siri.orb(c, Canvas.MIDDLE, middle, Math.min(19, (y - top() - 14) / 2), 1);
        y = words(c, title, text, y) + 2;
        for (var line : fine) {
            c.text(line, Canvas.X + SIDE, y, 0.31F, Canvas.SOFT);
            y += 3.4F;
        }
    }

    // the button on its side

    // ---------------------------------------------------------------- what to do without buttons

    /** The phone's own one is for the page that opens over this. */
    private final Stills stills = new Stills();

    private void tour(Canvas c) {
        float end = Canvas.BOTTOM - 4.5F - 2 * BUTTON - 5, y = end - LINE - 2;
        for (String line : new String[]{Canvas.say("setup.tour"), Canvas.say("setup.tour_info")}) y -= (c.wrap(line, TITLE, Canvas.WIDTH - 2 * SIDE).size() - 1) * LINE;
        y -= 4;
        // The phone itself, which goes on below the words.
        Handset.Size body = phone.look().size();
        float glass = body.glass(), size = Math.min(0.66F, (Canvas.WIDTH - 2 * SIDE) / glass), wide = glass * size, high = Canvas.HEIGHT * size, x = Canvas.MIDDLE - wide / 2, top = top() + 12, edge = 1.7F;
        // One that lies there as a whole is in the middle of the room it has.
        float rest = y - 4 - edge - top - high;
        if (rest > 0) top += rest / 2;
        float round = body.round() * size;
        c.clip(Canvas.Y, y);
        int metal = 0xFF000000 | phone.look().finish().on(phone.look().handset).metal();
        c.box(x - edge - 0.7F, top - edge - 0.7F, wide + 2 * edge + 1.4F, high + 2 * edge + 1.4F, round + edge + 0.7F, Canvas.mix(metal, Canvas.isDark() ? Canvas.WHITE : Canvas.BLACK, 0.12F));
        c.box(x - edge, top - edge, wide + 2 * edge, high + 2 * edge, round + edge, Canvas.BLACK);
        GpuTextureView[] home = new GpuTextureView[1];
        // All of it, also when this page only has a part of the glass.
        Canvas.narrow(body.glass(), body.round(), body.near(), () -> home[0] = stills.live(this::small, c.paint.scale() * size));
        c.still(home[0], x, top, wide, high, high, round, Canvas.WHITE);
        c.clip();
        if (rest <= 0) c.fade(Canvas.X, y - 34, Canvas.WIDTH, 34.5F, 0, Canvas.BACK & 0xFFFFFF, Canvas.BACK);
        words(c, Canvas.say("setup.tour"), Canvas.say("setup.tour_info"), y + 1);
        buttons(c, Canvas.say("setup.start"), this::next, Canvas.say("skip"), () -> go(Setup.Step.WELCOME));
        way(c);
    }

    /** All of the home screen, with what's always at its top. */
    private void small(Canvas c) {
        phone.scene(c);
        home = true;
        phone.shade.status(c, false);
        home = false;
        switch (phone.look().front()) {
            case ISLAND -> c.box(Canvas.MIDDLE - Island.SMALL / 2, Canvas.Y + Island.UP, Island.SMALL, Island.HIGH, Island.HIGH / 2, Canvas.BLACK);
            case NOTCH -> Bezel.notch(c, phone.look().handset);
            case HOLE -> Bezel.hole(c);
            default -> {
            }
        }
    }

    /** Whether what's drawn right now is the home screen on a page, which has the wallpaper behind its clock. */
    private boolean home;

    /** How large a card is between the other ones. */
    private static final float DECK = 0.6F;

    private void lesson(Canvas c, Setup.Step now, float seconds) {
        boolean key = phone.look().front() == Handset.Front.BUTTON;
        if (card.isWhole()) explain(c, now, key);
        else {
            if (before == Setup.Step.TOUR && done == 0 && hold != Hold.CARD) page(c, before);
            else phone.scene(c);
            c.cover();
            float soft = Math.max(others, 0);
            if (soft > 0.02F) {
                c.frost(Canvas.behind, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Math.round(255 * soft) << 24 | 0xFFFFFF);
                c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x30 * soft) << 24);
            }
            neighbors(c);
            float high = Canvas.HEIGHT * card.size, shown = high, round = card.round();
            if (now == Setup.Step.GO_HOME && done != 0) {
                // On its way home it gets the shape of the icon it goes into, like every app.
                Home.Place icon = phone.home.place(App.SETTINGS);
                float least = icon.wide() / Canvas.WIDTH, part = Math.clamp((card.size - least) / (1 - least), 0, 1);
                shown = part < 0.01F ? 0 : icon.high() + (high - icon.high()) * Math.min(1, part * 2);
                round = icon.round() + (round - icon.round()) * Math.min(1, part * 2);
            }
            if (shown > 0) c.still(phone.stills.live(on -> explain(on, now, key), c.paint.scale()), card.x, card.y, Canvas.WIDTH * card.size, high, shown, round, Canvas.WHITE);
        }
        down(c, controls, () -> {
            c.frost(Canvas.behind, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x8C08080E);
            var was = Canvas.behind;
            Canvas.behind = null;
            phone.shade.controls.draw(c, seconds);
            Canvas.behind = was;
        });
        down(c, notices, () -> phone.front.draw(c, seconds, false));
        if (done != 0) {
            c.cover();
            worked(c, now);
        } else if (hold == Hold.NONE && card.isWhole()) gesture(c, now, key);
    }

    /** What comes from the top, with its lower edge where the finger is. */
    private static void down(Canvas c, Pull pull, Runnable what) {
        if (pull.part <= 0) return;
        c.cover();
        float up = (1 - pull.part) * Canvas.HEIGHT;
        c.paint.shift(new Paint.Shift(0, -up, 1));
        c.window(Canvas.Y + up, Canvas.BOTTOM, Canvas.ROUND);
        what.run();
        c.whole();
        c.paint.shift(Paint.Shift.NONE);
        c.cover();
    }

    /** What to do, on a page that's like an app. */
    private void explain(Canvas c, Setup.Step now, boolean key) {
        c.back(Canvas.isDark() ? 0xFF1C1C1E : Canvas.WHITE);
        String name = "setup." + now.name().toLowerCase(java.util.Locale.ROOT);
        boolean low = now == Setup.Step.GO_HOME || now == Setup.Step.SWITCH;
        String text = Canvas.say(name + (key && low ? "_key" : "_info"));
        float y = Canvas.Y + Canvas.HEIGHT * (low ? 0.3F : 0.47F), room = Math.min(Canvas.WIDTH - 2 * SIDE, 92);
        c.mark(switch (now) {
            case GO_HOME -> Canvas.Mark.HOUSE;
            case SWITCH -> Canvas.Mark.APPS;
            case CONTROLS -> Canvas.Mark.OPTIONS;
            default -> Canvas.Mark.BELL;
        }, Canvas.MIDDLE - 6.5F, y - 17, 13, Canvas.BLUE);
        c.boldCentered(c.boldFit(Canvas.say(name), 0.7F, Canvas.WIDTH - 10), Canvas.MIDDLE, y, 0.7F, Canvas.INK);
        y += 8.5F;
        for (var line : c.wrap(text, TEXT, room)) {
            c.centered(line, Canvas.MIDDLE, y, TEXT, Canvas.SOFT);
            y += LINE;
        }
        float wide = 24, high = 9.4F;
        boolean lit = c.lit(c.spot(Canvas.MIDDLE - wide / 2, y + 4, wide, high, this::next));
        c.box(Canvas.MIDDLE - wide / 2, y + 4, wide, high, high / 2, Canvas.isDark() ? lit ? 0xFF48484B : 0xFF313134 : lit ? 0xFFDEDEE3 : 0xFFEFEFF3);
        c.boldCentered(Canvas.say("skip"), Canvas.MIDDLE, y + 4 + (high - 3.3F) / 2, 0.47F, Canvas.INK);
    }

    /** Two other apps that are open, to the left of the one that's under the finger. */
    private void neighbors(Canvas c) {
        if (others < 0.02F) return;
        App[] apps = {App.PHOTOS, App.MESSAGES};
        float size = card.size, wide = Canvas.WIDTH * size, high = Canvas.HEIGHT * size, step = wide + 4;
        for (int i = apps.length; i > 0; i--) {
            float x = card.x - i * step - (1 - others) * step * 0.8F, y = card.y, icon = wide * 0.3F;
            if (x + wide < Canvas.X) continue;
            c.box(x, y, wide, high, card.round(), Canvas.isDark() ? 0xFF1C1C1E : Canvas.WHITE);
            c.icon(apps[i - 1], x + (wide - icon) / 2, y + (high - icon) / 2, icon);
        }
    }

    /** That was it. */
    private void worked(Canvas c, Setup.Step now) {
        float since = (now() - done) / 1000F - 0.35F;
        if (since < 0) return;
        // A little too large at first, and gone again right before the next one.
        float pop = Math.min(1, since / 0.22F), size = 8.5F * (float) (1 + 1.7F * Math.pow(pop - 1, 3) + 0.7F * Math.pow(pop - 1, 2)) * Math.clamp((SHOWS / 1000F - 0.4F - since) / 0.12F, 0, 1);
        if (size < 0.3F) return;
        float y = switch (now) {
            case GO_HOME, NOTICES -> Canvas.Y + Canvas.HEIGHT * 0.5F;
            case SWITCH -> Canvas.BOTTOM - 17;
            default -> Canvas.BOTTOM - 24;
        };
        for (int i = 3; i > 0; i--) c.disc(Canvas.MIDDLE, y + 0.6F, size + i * 0.7F, 0x10000000);
        c.disc(Canvas.MIDDLE, y, size, Canvas.BLUE);
        c.mark(Canvas.Mark.CHECK, Canvas.MIDDLE - size * 0.62F, y - size * 0.6F, size * 1.24F, Canvas.WHITE);
    }

    /** A finger that shows the way, again and again, for as long as nobody has put down their own. */
    private void gesture(Canvas c, Setup.Step now, boolean key) {
        long time = now() - calm - 500;
        if (time < 0) return;
        float at = time % 2600 / 1000F;
        if (key && (now == Setup.Step.GO_HOME || now == Setup.Step.SWITCH)) {
            press(c, at, now == Setup.Step.SWITCH);
            return;
        }
        float x = now == Setup.Step.CONTROLS ? Canvas.RIGHT - 11 : Canvas.MIDDLE, from, to, rests = now == Setup.Step.SWITCH ? 0.9F : 0;
        if (now == Setup.Step.GO_HOME) {
            from = Canvas.BOTTOM - 4;
            to = Canvas.BOTTOM - 58;
        } else if (now == Setup.Step.SWITCH) {
            from = Canvas.BOTTOM - 4;
            to = Canvas.BOTTOM - 52;
        } else {
            from = Canvas.Y + 5;
            to = Canvas.Y + 52;
        }
        float way = ease((at - 0.25F) / 0.75F), shows = Math.min(Math.min(1, at / 0.2F), Math.clamp((1.15F + rests - at) / 0.25F, 0, 1));
        if (shows <= 0.01F) return;
        float y = from + (to - from) * way, round = 4.6F - 0.5F * Math.min(1, at / 0.2F);
        int color = Canvas.isDark() ? 0xFFFFFF : 0x3A3A44;
        // Where it was a moment ago.
        float tail = y + (from - y) * (at > 1 ? Math.max(0, 1 - (at - 1) * 4) : 1) * 0.85F, top = Math.min(y, tail), high = Math.abs(tail - y);
        if (high > 1) {
            int strong = Math.round(0x3A * shows) << 24 | color;
            c.fade(x - round, top - round, 2 * round, high + 2 * round, round, tail > y ? strong : color, tail > y ? color : strong);
        }
        if (rests > 0 && at > 1.05F) {
            float ring = (at - 1.05F) % 0.6F / 0.6F;
            c.disc(x, y, round + 5 * ring, Math.round(0x40 * (1 - ring) * shows) << 24 | color);
        }
        c.disc(x, y, round + 0.5F, Math.round(0x50 * shows) << 24 | 0xFFFFFF);
        c.disc(x, y, round, Math.round(0x8C * shows) << 24 | color);
    }

    /** The same for the key below the glass. */
    private void press(Canvas c, float at, boolean twice) {
        for (Bezel.Piece piece : Bezel.pieces(phone.look().handset)) {
            if (piece.what() != Bezel.What.SQUARE_KEY && piece.what() != Bezel.What.TOUCH_KEY) continue;
            for (int i = 0; i < (twice ? 2 : 1); i++) {
                float part = (at - i * 0.35F) / 0.8F;
                if (part <= 0 || part >= 1) continue;
                float round = piece.size() / 2 * (0.7F + 0.75F * part);
                c.free(piece.x() - round, piece.y() - round, 2 * round, 2 * round, round, Math.round(0xE0 * (1 - part)) << 24 | Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.3F) & 0xFFFFFF);
            }
        }
    }
}
