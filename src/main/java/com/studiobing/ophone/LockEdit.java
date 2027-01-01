package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Changing the lock screen, as an iPhone does it: held, it gets smaller and is next to all the others, to choose one, make a new one, or push one up to
 * delete it. Customize makes it large again, and then everything that can be changed has a line around it.
 */
final class LockEdit {
    /** How large one is next to the others, how far down it starts, and how far it is to the next one. */
    private static final float SMALL = 0.7F, DOWN = 23.5F, GAP = 4.3F;
    private static final float SHEET = 86, LARGE = 27, LINE = 0.55F;
    /** Where the frame of the widgets is when they're at the bottom. */
    static final float LOW = Canvas.Y + 101.6F;
    /** The frame around the time. */
    private static final float TIME = Canvas.Y + 18.5F, TIME_HIGH = 20.75F;
    private static final int FRAME = 0x66E6E6FF, DARK = 0xF2242428;

    private enum Step {
        NONE, GALLERY, WHOLE, LINE, CLOCK, WIDGETS, LEFT, RIGHT, WALLPAPER, NEW;

        /** Whether it has a sheet that comes from below. */
        boolean asks() {
            return ordinal() > WHOLE.ordinal();
        }

        boolean small() {
            return this == GALLERY || this == NEW;
        }
    }

    private final Phone phone;
    private final LockScreen lock;
    private Step step = Step.NONE, last = Step.CLOCK;
    private final Pull sheet = new Pull();
    final Page.Scroll list = new Page.Scroll();
    private final ClockSheet clock;
    /** How far it's among the others, and how far everything on it can be changed. */
    private float zoom, open;
    /** How much there is of all that's not being changed right now, and how far down the widgets are. */
    private float shown, low = -1;
    private final Bloom menu = new Bloom();
    private boolean more;
    /** Which one is in the middle, between two of them on the way, and how far that's pushed up. */
    private float at, from, raised, fromRaised;
    private int aim;
    private boolean held, across, up;
    /** What it was like before, whether it's a new one, and whether it goes back to the others afterward. */
    private Poster before = new Poster();
    private boolean fresh, came;
    private @Nullable Ask ask;
    /** How far the wallpaper has moved, from -1 to 1. */
    float leanX, leanY;

    LockEdit(Phone phone, LockScreen lock) {
        this.phone = phone;
        this.lock = lock;
        clock = new ClockSheet(phone);
    }

    private Posters posters() {
        return lock.posters;
    }

    // ---------------------------------------------------------------- where it is

    boolean on() {
        return step != Step.NONE;
    }

    /** Whether it isn't as large as the glass. */
    boolean small() {
        return zoom > 0;
    }

    float opened() {
        return open;
    }

    /** How far down the widgets of the one that's in use are. */
    float low(Dial dial) {
        return low < 0 ? dial.low ? 1 : 0 : low;
    }

    /** Where the frame around the time ends. */
    private float timeTo() {
        return TIME + TIME_HIGH + LockScreen.taller(phone.look().dial);
    }

    void gallery() {
        posters().all();
        step = Step.GALLERY;
        at = aim = posters().at();
        raised = 0;
        up = more = false;
    }

    /** All of it, ready to be changed. */
    void whole() {
        change(false, false);
    }

    private void change(boolean came, boolean fresh) {
        this.came = came;
        this.fresh = fresh;
        before = posters().now().copy();
        more = false;
        step = Step.WHOLE;
    }

    void rest() {
        step = Step.NONE;
        zoom = open = sheet.part = 0;
        menu.hide();
        held = more = false;
        ask = null;
        low = -1;
        clock.rest();
    }

    private void done() {
        posters().all();
        at = aim = posters().at();
        raised = 0;
        up = more = false;
        step = came ? Step.GALLERY : Step.NONE;
    }

    private void cancel() {
        if (fresh) posters().remove(posters().at());
        else posters().wear(before);
        done();
    }

    /** One step back, or false if there's none. */
    boolean back() {
        if (ask != null) ask.close();
        else if (more) more = false;
        else if (step == Step.CLOCK && clock.back()) return true;
        else switch (step) {
            case NONE -> {
                return false;
            }
            case GALLERY -> use(posters().at());
            case NEW -> step = Step.GALLERY;
            case WHOLE -> done();
            default -> step = Step.WHOLE;
        }
        return true;
    }

    /** The one it's going to be from now on. */
    private void use(int which) {
        posters().use(which);
        aim = posters().at();
        up = false;
        step = Step.NONE;
    }

    private void go(int to) {
        aim = Within.of(to, 0, posters().all().size() - 1);
        up = false;
    }

    private void to(Step what) {
        if (step != what) list.at = 0;
        if (what == Step.CLOCK) clock.rest();
        more = false;
        step = what;
    }

    // ---------------------------------------------------------------- the finger

    void down(Vector2f at) {
        clock.down(at);
    }

    /** @return whether the finger moves them */
    boolean drag(Vector2f start, Vector2f now) {
        if (step == Step.CLOCK && ask == null) return clock.drag(start, now, timeTo());
        if (step != Step.GALLERY || ask != null) return false;
        float right = now.x - start.x, down = now.y - start.y;
        if (!held) {
            if (now.distance(start) < 2) return true;
            held = true;
            across = Math.abs(right) > Math.abs(down);
            from = at;
            fromRaised = raised;
        }
        int most = posters().all().size() - 1;
        if (across) {
            float to = from - right / next(1);
            at = to < 0 ? to * 0.3F : to > most ? most + (to - most) * 0.3F : to;
            // The one that was pushed up comes down again.
            raised = Math.max(0, fromRaised - Math.abs(right) / 12);
        } else if (most > 0) raised = Math.clamp(fromRaised - down / 30, 0, 1);
        return true;
    }

    boolean let(Vector2f speed) {
        if (clock.let(speed.x)) return true;
        if (!held) return false;
        held = false;
        if (across) {
            int was = Math.round(from), to = Math.round(at - Math.clamp(speed.x * 4, -1, 1));
            if (Math.abs(speed.x) > Pull.FLICK && to == was) to -= (int) Math.signum(speed.x);
            go(Within.of(to, was - 1, was + 1));
        } else up = Math.abs(speed.y) > Pull.FLICK ? speed.y < 0 && raised > 0 : raised > 0.5F;
        return true;
    }

    void wheel(Vector2f at, float down, float right) {
        if (step == Step.GALLERY) go(aim + (down > 0 ? 1 : -1));
        else if (step == Step.CLOCK) clock.wheel(at, Math.abs(down) > Math.abs(right) ? down : right);
        else list.by(down * 14);
    }

    private float top() {
        return last == Step.WALLPAPER || last == Step.NEW ? LARGE : last == Step.CLOCK ? ClockSheet.TOP : SHEET;
    }

    boolean onSheet(Vector2f at) {
        return step.asks() && at.y > top();
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (!onSheet(from) || down < 0 || from.y > top() + 11 && list.at > 0) return null;
        return Page.sheet(sheet, Canvas.BOTTOM - top(), stays -> {
            if (!stays) step = step == Step.NEW ? Step.GALLERY : Step.WHOLE;
        });
    }

    // ---------------------------------------------------------------- time

    private static float toward(float now, float to, float much) {
        now = Phone.toward(now, to, much);
        return Math.abs(now - to) < 0.004F ? to : now;
    }

    void move(Canvas c, float seconds) {
        if (phone.again) return;
        if (step.asks()) last = step;
        // Whoever chooses widgets has to see them.
        int down = phone.look().dial.low && step != Step.WIDGETS ? 1 : 0;
        low = low < 0 || step == Step.NONE || step.small() ? down : toward(low, down, seconds * 12);
        zoom = toward(zoom, step.small() ? 1 : 0, seconds * 11);
        open = toward(open, step == Step.NONE || step.small() ? 0 : 1, seconds * 12);
        sheet.go(step.asks(), seconds * 15);
        if (!held) {
            at = toward(at, aim, seconds * 13);
            raised = toward(raised, up ? 1 : 0, seconds * 14);
        }
        float x = c.mouse == null ? 0 : Math.clamp((c.mouse.x - Canvas.MIDDLE) / Canvas.WIDTH * 2, -1, 1), y = c.mouse == null ? 0 : Math.clamp((c.mouse.y - Canvas.Y - Canvas.HEIGHT / 2F) / Canvas.HEIGHT * 2, -1, 1);
        leanX = Phone.toward(leanX, x, seconds * 5);
        leanY = Phone.toward(leanY, y, seconds * 5);
    }

    // ---------------------------------------------------------------- all of them

    private float next(float zoom) {
        return Canvas.WIDTH * (1 - (1 - SMALL) * zoom) + GAP;
    }

    private static int clear(int color, float much) {
        return Math.round((color >>> 24) * Math.clamp(much, 0, 1)) << 24 | color & 0xFFFFFF;
    }

    void drawGallery(Canvas c) {
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        List<Poster> all = List.copyOf(posters().all());
        float size = 1 - (1 - SMALL) * zoom, wide = Canvas.WIDTH * size, left = Canvas.MIDDLE - wide / 2;
        boolean uses = step == Step.GALLERY && ask == null;
        for (int i = 0; i < all.size(); i++) {
            float x = left + (i - at) * next(zoom), y = Canvas.Y + DOWN * zoom - (i == aim ? raised * 22 : 0);
            if (x > Canvas.RIGHT || x + wide < Canvas.X) continue;
            int which = i;
            if (uses) c.spot(x, y, wide, Canvas.HEIGHT * size, () -> {
                if (which == aim) use(which);
                else go(which);
            });
            card(c, all.get(i), i, x, y, size, uses && i == aim);
        }
        float shown = Math.clamp(zoom * 2 - 1, 0, 1);
        if (shown <= 0) return;
        Poster middle = all.get(Within.of(Math.round(at), 0, all.size() - 1));
        float far = 1 - 2 * Math.abs(at - Math.round(at));
        c.boldCentered(Wallpaper.kind(Wallpaper.of(phone, middle.wallpaper)).toUpperCase(java.util.Locale.getDefault()), Canvas.MIDDLE, Canvas.Y + 16.6F, 0.34F, clear(Canvas.WHITE, shown * far * (1 - raised * 2)));
        if (raised > 0.1F && all.size() > 1) {
            float y = Canvas.Y + 120, part = Math.clamp(raised * 1.4F - 0.4F, 0, 1);
            boolean lit = uses && up && c.lit(c.spot(Canvas.MIDDLE - 7, y - 7, 14, 14, () -> ask = Ask.sure(Canvas.say("lock_delete"), "", Canvas.say("delete"), () -> {
                posters().remove(aim);
                go(aim);
                at = Math.min(at, posters().all().size() - 1);
                raised = 0;
            })));
            c.disc(Canvas.MIDDLE, y, 5.6F * part, clear(lit ? 0xFFFF6961 : 0xFFFF3B30, part));
            c.mark(Canvas.Mark.TRASH, Canvas.MIDDLE - 2.9F * part, y - 2.9F * part, 5.8F * part, clear(Canvas.WHITE, part));
        }
        float dots = 3.2F, first = Canvas.MIDDLE - (all.size() - 1) * dots / 2;
        for (int i = 0; i < all.size() && all.size() > 1; i++) c.disc(first + i * dots, Canvas.Y + 137, 0.72F, clear(Canvas.WHITE, shown * (0.4F + 0.6F * Math.max(0, 1 - Math.abs(i - at)))));
        float y = Canvas.Y + 141;
        boolean lit = uses && c.lit(c.spot(Canvas.MIDDLE - 17, y, 34, 9, () -> {
            posters().use(aim);
            change(true, false);
        }));
        button(c, Canvas.MIDDLE - 17, y, 34, 9, lit, shown);
        c.boldCentered(Canvas.say("customize"), Canvas.MIDDLE, y + 3.2F, 0.37F, clear(Canvas.WHITE, shown));
        if (all.size() >= Posters.MOST) return;
        lit = uses && c.lit(c.spot(Canvas.MIDDLE + 20.4F, y, 9, 9, () -> to(Step.NEW)));
        button(c, Canvas.MIDDLE + 20.4F, y, 9, 9, lit, shown);
        c.mark(Canvas.Mark.PLUS, Canvas.MIDDLE + 24.9F - 2.6F, y + 1.9F, 5.2F, clear(Canvas.WHITE, shown));
    }

    private static void button(Canvas c, float x, float y, float wide, float high, boolean lit, float shown) {
        c.box(x, y, wide, high, high / 2, clear(lit ? 0xFF333335 : 0xFF19191A, shown));
        c.rim(x, y, wide, high, high / 2, 0.8F * shown);
    }

    /** One of them, with its own round corners. */
    private void card(Canvas c, Poster what, int which, float x, float y, float size, boolean uses) {
        Paint.Shift was = c.paint.shift();
        var wall = Canvas.wall;
        var shine = Canvas.shine;
        boolean now = which == posters().at();
        // Only the glass on the one that's in use knows what's behind it.
        if (!now) Canvas.wall = Canvas.shine = null;
        c.paint.shift(new Paint.Shift(was.x() + (x - Canvas.X * size) * was.size(), was.y() + (y - Canvas.Y * size) * was.size(), was.size() * size));
        c.between(Canvas.X + (Canvas.X - x) / size, Canvas.X + (Canvas.RIGHT - x) / size);
        try {
            Poster shows = now ? posters().now() : what;
            lock.face(c, shows, Wallpaper.of(phone, what.wallpaper), 0, shows.dial.low ? 1 : 0, zoom < 0.5F ? 1 : 0, false);
            if (Canvas.NEAR == Canvas.ROUND) c.band(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.ROUND, 0.5F, clear(0x40FFFFFF, zoom));
            float shown = Math.clamp(zoom * 2 - 1, 0, 1), wide = 23, high = 8, top = Canvas.Y + 139;
            if (shown > 0) {
                float left = Canvas.MIDDLE - wide / 2;
                boolean lit = uses && c.lit(c.spot(x + (left - Canvas.X) * size, y + (top - Canvas.Y) * size - 1, wide * size, high * size + 2, () -> posters().focus(which, !what.focus)));
                c.box(left, top, wide, high, high / 2, clear(what.focus ? 0xF2FFFFFF : lit ? 0x99505058 : 0x99303036, shown));
                c.rim(left, top, wide, high, high / 2, 0.7F * shown);
                int ink = clear(what.focus ? 0xFF1C1C1E : Canvas.WHITE, shown);
                String text = Canvas.say("control.focus");
                float words = c.boldWidth(text) * 0.4F, start = Canvas.MIDDLE - (words + 5) / 2;
                c.mark(what.focus ? Canvas.Mark.MOON : Canvas.Mark.LINK, start, top + 2.1F, 3.8F, ink);
                c.bold(text, start + 5, top + 2.65F, 0.4F, ink);
            }
        } finally {
            c.aside(0);
            c.paint.shift(was);
            Canvas.wall = wall;
            Canvas.shine = shine;
        }
    }

    // ---------------------------------------------------------------- one of them

    void draw(Canvas c, float seconds) {
        if (open > 0) frames(c);
        if (sheet.part > 0) c.lower((1 - sheet.part) * (Canvas.BOTTOM - top()), () -> panel(c, seconds));
        if (ask == null) return;
        ask.draw(c, seconds);
        if (ask.gone()) ask = null;
    }

    private void frames(Canvas c) {
        Look look = phone.look();
        c.cover();
        boolean whole = step == Step.WHOLE, uses = step != Step.NONE && !step.small() && ask == null;
        // Next to whatever is in the glass up there.
        Handset.Front front = look.front();
        float corner = front == Handset.Front.NOTCH ? 8.4F : 13.2F, hole = lock.stacked() ? 2 * Bezel.HOLE_X - 3 : 0;
        // Around the time there's nothing else while it's being changed.
        shown = last == Step.CLOCK ? open * (1 - sheet.part) : open;
        pill(c, "cancel", Canvas.X + corner, uses, this::cancel);
        pill(c, "done", Canvas.RIGHT - Math.max(corner, hole + 7), uses, this::done);
        frame(c, Canvas.Y + 11.6F, 6, 3, hole, Step.LINE, uses);
        time(c, look.dial, uses);
        float widgets = widgets(look.dial), middle = widgets + 7.9F;
        frame(c, widgets, 15.8F, 4.2F, 0, Step.WIDGETS, uses);
        if (look.widgets.isEmpty()) {
            String text = Canvas.say("add_widgets");
            float wide = c.boldWidth(text) * 0.37F, x = Canvas.MIDDLE - (wide + 4.6F) / 2;
            c.mark(Canvas.Mark.PLUS, x, middle - 1.8F, 3.6F, clear(Canvas.WHITE, shown));
            c.bold(text, x + 4.6F, middle - 1.3F, 0.37F, clear(Canvas.WHITE, shown));
        } else if (step == Step.WIDGETS) {
            float x = Canvas.MIDDLE - LockWidget.spots(look.widgets) * LockWidgets.SPOT / 2;
            for (LockWidget one : List.copyOf(look.widgets)) {
                minus(c, x + 1.6F, middle - 5.6F, true, () -> {
                    look.widgets.remove(one);
                    phone.settings.changed();
                });
                x += one.spots() * LockWidgets.SPOT;
            }
        }
        for (Step side : new Step[]{Step.LEFT, Step.RIGHT}) key(c, look, side, uses);
        if (!whole && !more && sheet.part > 0.9F) return;

        // What it's behind, and what that does.
        float y = Canvas.Y + 119.6F, line = y + 4.5F, right = Canvas.RIGHT - (lock.stacked() ? 18 : 0);
        c.spot(Canvas.X + 6.4F, y - 1.5F, 12, 12, () -> to(Step.WALLPAPER));
        Wallpaper.draw(c, phone, Wallpaper.now(phone), Canvas.X + 7.9F, y, 9, 9, 1.8F, clear(Canvas.WHITE, shown));
        c.band(Canvas.X + 7.9F, y, 9, 9, 1.8F, 0.4F, clear(0x99FFFFFF, shown));
        c.spot(right - 24, line - 5, 9, 10, () -> {
            look.deep = !look.deep;
            phone.settings.changed();
        });
        hexagon(c, right - 19.5F, line, look.deep);
        c.spot(right - 15, line - 5, 10, 10, () -> more = !more);
        c.disc(right - 10.6F, line, 2.4F, clear(Canvas.WHITE, shown));
        for (int i = -1; i <= 1; i++) c.disc(right - 10.6F + i * 1.15F, line, 0.38F, clear(0xFF1C1C1E, shown));
        if (menu.go(more)) menu(c, look, right - 8, line - 5);
    }

    private void pill(Canvas c, String key, float middle, boolean uses, Runnable action) {
        float wide = phone.look().front() == Handset.Front.NOTCH ? 12 : 14, high = 6, y = Canvas.Y + 2.9F;
        boolean lit = uses && c.lit(c.spot(middle - wide / 2 - 1, y - 1.4F, wide + 2, high + 2.4F, action));
        c.box(middle - wide / 2, y, wide, high, high / 2, clear(lit ? 0x73C8C8DC : 0x33B4B4C8, shown));
        c.rim(middle - wide / 2, y, wide, high, high / 2, 0.9F * shown);
        c.boldCentered(Canvas.say(key), middle, y + 1.85F, 0.33F, clear(Canvas.WHITE, shown));
    }

    private void frame(Canvas c, float y, float high, float round, float in, Step what, boolean uses) {
        float x = Canvas.X + 3.8F + in, wide = Canvas.WIDTH - 7.6F - 2 * in;
        boolean lit = uses && c.lit(c.spot(x, y, wide, high, () -> to(what)));
        if (lit || step == what) c.box(x, y, wide, high, round, clear(0x1FFFFFFF, shown));
        c.band(x, y, wide, high, round, LINE, clear(step == what ? 0xD9FFFFFF : FRAME, shown));
    }

    /** Where the frame around the widgets is. */
    private float widgets(Dial dial) {
        float above = Canvas.Y + 40.4F + LockScreen.taller(dial);
        return above + (LOW - above) * low(dial);
    }

    /** The frame around the time, which has a corner to pull on if it can be made higher. */
    private void time(Canvas c, Dial dial, boolean uses) {
        float x = Canvas.X + 3.77F, wide = Canvas.WIDTH - 7.54F, high = timeTo() - TIME, round = 3.3F;
        boolean lit = uses && step != Step.CLOCK && c.lit(c.spot(x, TIME, wide, high, () -> to(Step.CLOCK)));
        if (lit) c.box(x, TIME, wide, high, round, clear(0x1FFFFFFF, open));
        // It has a little of the wallpaper's color, like the glass in it.
        int own = Canvas.mix(Wallpaper.own(phone, Wallpaper.now(phone)), 0xFFFFFFFF, 0.25F);
        c.band(x, TIME, wide, high, round, LINE, clear(own & 0xFFFFFF | 0x75000000, open));
        float much = last == Step.CLOCK ? open * sheet.part : 0;
        if (!dial.stretches() || much <= 0) return;
        float right = x + wide - LINE / 2, bottom = TIME + high - LINE / 2, r = round;
        int steps = 8;
        float[] at = new float[2 * (steps + 3)];
        at[0] = right;
        at[1] = bottom - r - 1.9F;
        for (int i = 0; i <= steps; i++) {
            double turn = Math.PI / 2 * i / steps;
            at[2 + 2 * i] = right - r + r * (float) Math.cos(turn);
            at[3 + 2 * i] = bottom - r + r * (float) Math.sin(turn);
        }
        at[2 * steps + 4] = right - r - 1.9F;
        at[2 * steps + 5] = bottom;
        c.path(at, 1.15F, false, clear(Canvas.WHITE, much));
    }

    private void minus(Canvas c, float x, float y, boolean uses, Runnable action) {
        boolean lit = uses && c.lit(c.spot(x - 3.6F, y - 3.6F, 7.2F, 7.2F, action));
        c.disc(x, y, 2.3F, clear(lit ? 0xFFC6C6CA : 0xF29A9A9E, shown));
        c.box(x - 1.15F, y - 0.18F, 2.3F, 0.36F, 0.18F, clear(0xFF1C1C1E, shown));
    }

    /** One of the two buttons at the bottom, or the empty place where one could be. */
    private void key(Canvas c, Look look, Step side, boolean uses) {
        boolean right = side == Step.RIGHT, none = right ? look.noRight : look.noLeft;
        float x = lock.keyX(right), y = lock.keyY(right) + LockScreen.KEY / 2, r = LockScreen.KEY / 2;
        boolean lit = uses && c.lit(c.spot(x - 8, y - 7, 16, 14, () -> to(side)));
        c.band(x - r - 1.35F, y - r - 1.35F, 2 * r + 2.7F, 2 * r + 2.7F, r + 1.35F, LINE, clear(step == side ? 0xD9FFFFFF : 0x4DFFFFFF, shown));
        if (none) {
            c.disc(x, y, r, clear(lit ? 0x40FFFFFF : 0x1FFFFFFF, shown));
            c.mark(Canvas.Mark.PLUS, x - 2.6F, y - 2.6F, 5.2F, clear(Canvas.WHITE, shown));
            return;
        }
        minus(c, x - r + 0.9F, y - r + 0.9F, uses, () -> {
            if (right) look.noRight = true;
            else look.noLeft = true;
            if (step == side) step = Step.WHOLE;
            phone.settings.changed();
        });
    }

    /** A picture with six corners, as it's called something with space in it. Full, once it's on. */
    private void hexagon(Canvas c, float x, float y, boolean on) {
        float r = 2.7F;
        float[] xs = new float[6], ys = new float[6];
        for (int i = 0; i < 6; i++) {
            xs[i] = x + r * (float) Math.sin(i * Math.PI / 3);
            ys[i] = y - r * (float) Math.cos(i * Math.PI / 3);
        }
        int white = clear(Canvas.WHITE, shown), ink = clear(on ? 0xFF1C1C1E : Canvas.WHITE, shown);
        if (on) c.shape(xs, ys, white);
        for (int i = 0; i < 6 && shown > 0.98F; i++) c.line(xs[i], ys[i], xs[(i + 1) % 6], ys[(i + 1) % 6], 0.42F, white);
        c.disc(x - 0.75F, y - 0.75F, 0.52F, ink);
        c.shape(new float[]{x - 1.9F, x - 0.7F, x + 0.3F, x - 0.2F, x - 1.9F}, new float[]{y + 0.95F, y + 0.1F, y + 0.8F, y + 1.75F, y + 1.1F}, ink);
        c.shape(new float[]{x - 0.3F, x + 1, x + 1.9F, x + 1.9F, x, x - 0.6F}, new float[]{y + 1.2F, y - 0.2F, y + 0.4F, y + 1.1F, y + 2.15F, y + 1.6F}, ink);
    }

    private void menu(Canvas c, Look look, float right, float bottom) {
        boolean deletes = posters().all().size() > 1;
        float wide = 47, row = 10, high = row * (deletes ? 2 : 1), x = right - wide + 2, y = bottom - high;
        menu.draw(c, Bloom.Plate.disc(right - 2.6F, bottom + 5, 4.8F), new Bloom.Plate(x, y, wide, high, 4.4F), 0xF72A2A2E, false, () -> more = false, on -> rows(on, look, deletes, x, y, wide, row));
    }

    private void rows(Canvas c, Look look, boolean deletes, float x, float y, float wide, float row) {
        c.spot(x, y, wide, row, () -> {
            look.blur = !look.blur;
            phone.settings.changed();
        });
        c.text(Canvas.say("blur_home"), x + 7.4F, y + 3.6F, 0.42F, Canvas.WHITE);
        if (look.blur) c.mark(Canvas.Mark.CHECK, x + 2.2F, y + 3, 4, Canvas.WHITE);
        if (!deletes) return;
        c.box(x, y + row, wide, 0.2F, 0, 0x33FFFFFF);
        c.spot(x, y + row, wide, row, () -> {
            more = false;
            ask = Ask.sure(Canvas.say("lock_delete"), "", Canvas.say("delete"), () -> {
                posters().remove(posters().at());
                done();
            });
        });
        c.mark(Canvas.Mark.TRASH, x + 2.2F, y + row + 3, 4, 0xFFFF453A);
        c.text(Canvas.say("delete"), x + 7.4F, y + row + 3.6F, 0.42F, 0xFFFF453A);
    }

    // ---------------------------------------------------------------- what there is to choose from

    private void panel(Canvas c, float seconds) {
        Look look = phone.look();
        float top = top(), from = top + 12, x = Canvas.X + 4, wide = Canvas.WIDTH - 8;
        boolean uses = step == last;
        c.cover();
        if (uses && last != Step.WIDGETS) c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, this::back);
        else if (uses) frames0(c, look);
        if (last == Step.CLOCK) {
            // The corner to pull on isn't a place to leave.
            if (uses && look.dial.stretches()) c.spot(Canvas.RIGHT - 13, timeTo() - 6, 13, 9, () -> {
            });
            clock.draw(c, seconds, uses);
            return;
        }
        c.box(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, 9, DARK);
        c.spot(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, () -> {
        });
        c.box(Canvas.MIDDLE - 5, top + 1.6F, 10, 1, 0.5F, 0x66FFFFFF);
        c.boldCentered(Canvas.say(switch (last) {
            case LINE -> "date";
            case WIDGETS -> "widgets";
            case WALLPAPER -> "wallpaper";
            case NEW -> "add_wallpaper";
            default -> "quick_button";
        }), Canvas.MIDDLE, top + 4.6F, 0.48F, Canvas.WHITE);
        switch (last) {
            case LINE -> lines(c, look, x, from, wide, uses);
            case WIDGETS -> {
                List<LockWidget> small = Arrays.stream(LockWidget.values()).filter(one -> !one.wide).toList(), large = Arrays.stream(LockWidget.values()).filter(one -> one.wide).toList();
                float lower = (small.size() + 3) / 4 * 21 + 1.5F;
                list.fit(lower + (large.size() + 1) / 2 * 21 + 5, Canvas.BOTTOM - from);
                c.clip(from - 1, Canvas.BOTTOM);
                widgets(c, look, small, 4, x, from - list.at, wide, uses);
                widgets(c, look, large, 2, x, from + lower - list.at, wide, uses);
                c.clip();
            }
            case WALLPAPER, NEW -> wallpapers(c, x, from, wide, uses);
            default -> keys(c, look, x, from, wide, uses);
        }
    }

    /** While widgets are chosen, those that are there can still be taken away, and everything else goes back. */
    private void frames0(Canvas c, Look look) {
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, this::back);
        float x = Canvas.MIDDLE - LockWidget.spots(look.widgets) * LockWidgets.SPOT / 2, y = widgets(look.dial);
        for (LockWidget one : List.copyOf(look.widgets)) {
            float wide = one.spots() * LockWidgets.SPOT;
            c.spot(x, y, wide, 15.8F, () -> {
                look.widgets.remove(one);
                phone.settings.changed();
            });
            x += wide;
        }
    }

    private void lines(Canvas c, Look look, float x, float from, float wide, boolean uses) {
        LockLine[] all = LockLine.values();
        float row = 11.5F;
        list.fit(all.length * row + 6, Canvas.BOTTOM - from);
        c.clip(from - 1, Canvas.BOTTOM);
        for (int i = 0; i < all.length; i++) {
            LockLine one = all[i];
            float y = from + i * row - list.at;
            if (y > Canvas.BOTTOM || y + row < from) continue;
            boolean lit = uses && c.lit(c.spot(x, y, wide, row, () -> {
                look.line = one;
                phone.settings.changed();
            }));
            c.box(x + 0.6F, y, wide - 1.2F, row - 1.4F, 3.6F, one == look.line ? 0x59FFFFFF : lit ? 0x33FFFFFF : 0x1AFFFFFF);
            if (one == look.line) c.rim(x + 0.6F, y, wide - 1.2F, row - 1.4F, 3.6F, 1.2F);
            one.draw(c, phone, Canvas.MIDDLE, y + 3.6F, 0.4F, Canvas.WHITE, true);
        }
        c.clip();
    }

    /** Widgets to choose from. Those that don't fit anymore are only a shadow of themselves. */
    private void widgets(Canvas c, Look look, List<LockWidget> all, int across, float x, float from, float wide, boolean uses) {
        float each = wide / across;
        for (int i = 0; i < all.size(); i++) {
            LockWidget one = all.get(i);
            boolean on = look.widgets.contains(one), fits = on || one.fits(look.widgets);
            float left = x + i % across * each, y = from + i / across * 21;
            if (y > Canvas.BOTTOM || y + 21 < SHEET + 11) continue;
            boolean lit = uses && fits && c.lit(c.spot(left, y, each, 20, () -> {
                if (!look.widgets.remove(one)) look.widgets.add(one);
                phone.settings.changed();
            }));
            c.box(left + 0.7F, y, each - 1.4F, 13, 3.6F, on ? 0x59FFFFFF : lit ? 0x33FFFFFF : 0x1AFFFFFF);
            if (on) c.rim(left + 0.7F, y, each - 1.4F, 13, 3.6F, 1.2F);
            LockWidgets.draw(c, phone, one, left + each / 2, y + 1.9F, fits ? Canvas.WHITE : 0x73FFFFFF);
            c.centered(c.fit(one.title(), 0.28F, each), left + each / 2, y + 14.6F, 0.28F, fits ? 0xE6FFFFFF : 0x73FFFFFF);
        }
    }

    private void keys(Canvas c, Look look, float x, float from, float wide, boolean uses) {
        List<Control> all = Arrays.stream(Control.values()).filter(Control::key).toList();
        float each = wide / 5, row = 17;
        boolean left = last == Step.LEFT;
        Control now = left ? look.noLeft ? null : look.left : look.noRight ? null : look.right;
        list.fit((all.size() + 4) / 5 * row + 5, Canvas.BOTTOM - from);
        c.clip(from - 1, Canvas.BOTTOM);
        for (int i = 0; i < all.size(); i++) {
            Control one = all.get(i);
            float at = x + i % 5 * each, y = from + i / 5 * row - list.at;
            if (y > Canvas.BOTTOM || y + row < from) continue;
            boolean lit = uses && c.lit(c.spot(at, y, each, row, () -> {
                if (left) look.left = one;
                else look.right = one;
                if (left) look.noLeft = false;
                else look.noRight = false;
                phone.settings.changed();
            }));
            c.disc(at + each / 2, y + 5, 4.6F, one == now ? 0xE6FFFFFF : lit ? 0x59FFFFFF : 0x26FFFFFF);
            c.mark(one.mark, at + each / 2 - 2.3F, y + 2.7F, 4.6F, one == now ? 0xFF1C1C1E : Canvas.WHITE);
            c.under(one.title(), at + each / 2, y + 10.6F, 0.25F, each - 0.6F, 0xE6FFFFFF);
        }
        c.clip();
    }

    // ---------------------------------------------------------------- wallpapers

    private void wallpapers(Canvas c, float x, float from, float wide, boolean uses) {
        List<String> photos = new ArrayList<>(), colors = new ArrayList<>();
        for (Path photo : phone.photos.pictures()) if (photos.size() < 12) photos.add(photo.getFileName().toString());
        for (int i = 0; i < Wallpaper.COLORED; i++) colors.add(Wallpaper.of(i));
        c.clip(from - 1, Canvas.BOTTOM);
        float y = from - list.at, start = y;
        if (!photos.isEmpty()) y = shelf(c, "app.photos", photos, x, y, wide, from, uses);
        y = shelf(c, "app.weather", List.of(Wallpaper.WEATHER), x, y, wide, from, uses);
        for (Wallpaper.Group group : Wallpaper.GROUPS) y = shelf(c, group.title(), group.words(), x, y, wide, from, uses);
        y = shelf(c, "colors", colors, x, y, wide, from, uses);
        list.fit(y - start + 5, Canvas.BOTTOM - from);
        c.clip();
    }

    private float shelf(Canvas c, String title, List<String> all, float x, float y, float wide, float from, boolean uses) {
        int across = Canvas.columns(4);
        float each = (wide + 1.6F) / across, one = each - 1.6F, high = one * Canvas.HEIGHT / 72, row = high + 1.8F;
        c.bold(Canvas.say(title), x + 0.8F, y + 0.6F, 0.42F, 0xE6FFFFFF);
        y += 6;
        String now = last == Step.WALLPAPER ? Wallpaper.now(phone) : "";
        for (int i = 0; i < all.size(); i++) {
            String what = all.get(i);
            float left = x + i % across * each, top = y + i / across * row;
            if (top > Canvas.BOTTOM || top + row < from) continue;
            boolean lit = uses && c.lit(c.spot(left, top, one, high, () -> choose(what)));
            Wallpaper.small(c, phone, what, left, top, one, high, 3, 4.4F, 0.44F);
            if (what.equals(now)) c.band(left, top, one, high, 3, 0.7F, Canvas.BLUE);
            else c.rim(left, top, one, high, 3, 0.7F);
            if (lit) c.box(left, top, one, high, 3, 0x26FFFFFF);
        }
        return y + (all.size() + across - 1) / across * row + 3;
    }

    private void choose(String what) {
        if (last == Step.WALLPAPER) {
            phone.settings.wallpaper(what);
            phone.settings.changed();
            step = Step.WHOLE;
            return;
        }
        int next = posters().add(what);
        if (next < 0) return;
        at = aim = next;
        change(true, true);
    }
}
