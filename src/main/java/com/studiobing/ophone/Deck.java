package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The apps that are open, as cards next to each other with the last one in front. They're pushed along, flicked up to close them, and tapped to go back in.
 * The one that's really open shows what it does right now, and every other one the last thing it has shown.
 */
final class Deck {
    private static final float SMALL = 0.61F, HIGH = Canvas.HEIGHT * SMALL, TOP = 36;
    private static float WIDE, STEP, FIRST, ROUND;

    static {
        Canvas.fit(() -> {
            WIDE = Canvas.WIDTH * SMALL;
            STEP = WIDE + 4;
            FIRST = Canvas.MIDDLE - WIDE / 2;
            ROUND = Math.max(4, Canvas.ROUND - 3);
        });
    }

    /** In the phone's pixels a second, and what one that's on its way out gains every second. */
    private static final float SLOWEST = 260, FASTEST = 1300, FASTER = 1100;

    private enum Way { NONE, ALONG, UP }

    /** One that's been closed and flies out over the top. */
    private static final class Gone {
        private final App app;
        private final Stills.@Nullable Still still;
        private final float x;
        private float y, speed;

        private Gone(App app, Stills.@Nullable Still still, float x, float y, float speed) {
            this.app = app;
            this.still = still;
            this.x = x;
            this.y = y;
            this.speed = speed;
        }
    }

    private final Phone phone;
    /** How far all of them have come in. */
    private float near;
    /** How much of their names shows, which only a list of them has. */
    private float named;
    /** Which one is in the middle, and which one will be. */
    private float middle, aim;
    /** Where in the row each one is, on its way to where it belongs. */
    private final Map<App, Float> places = new EnumMap<>(App.class);
    private final List<Gone> gone = new ArrayList<>();
    /** The last one has just been closed, so there's nothing left to stay for. */
    private boolean emptied;

    private Way way = Way.NONE;
    private boolean down;
    private @Nullable App touched;
    private final Vector2f from = new Vector2f();
    private float before, pulled;
    private long wheeled;

    Deck(Phone phone) {
        this.phone = phone;
    }

    private boolean list() {
        return phone.shade.over == Shade.Over.APPS;
    }

    /** Whether the open app is a card right now, or there's a list of them. */
    boolean shows() {
        return list() || (phone.page() != null ? !phone.card.isWhole() : !phone.leaves() && (near > 0 || !gone.isEmpty()));
    }

    void open() {
        middle = aim = pulled = 0;
        emptied = down = false;
        way = Way.NONE;
        touched = null;
        places.clear();
    }

    /** The list is about to go, and the open app starts from where its card is. */
    void leave() {
        Page page = phone.page();
        if (list() && page != null) {
            phone.card.x = at(page.app) + phone.card.x - FIRST;
            if (page.app == touched) phone.card.y -= pulled;
        }
        down = false;
        way = Way.NONE;
    }

    private int most() {
        return Math.max(0, phone.recents().size() - 1);
    }

    private float place(App app) {
        Float place = places.get(app);
        return place == null ? Math.max(0, phone.recents().indexOf(app)) : place;
    }

    /** Where on the glass its left edge is. */
    private float at(App app) {
        return FIRST - (place(app) - middle) * STEP;
    }

    // ---------------------------------------------------------------- the finger

    void grab(Vector2f at) {
        down = true;
        way = Way.NONE;
        touched = null;
        pulled = 0;
        before = aim;
        for (App app : phone.recents()) if (at.y > TOP - 10 && at.y < TOP + HIGH && at.x >= at(app) && at.x < at(app) + WIDE) touched = app;
        from.set(at);
    }

    void drag(Vector2f last, Vector2f at) {
        if (!down) return;
        if (way == Way.NONE) {
            if (at.distance(from) < 2) return;
            way = touched != null && from.y - at.y > Math.abs(at.x - from.x) ? Way.UP : Way.ALONG;
            // From here on, so nothing jumps by as much as that took.
            from.set(at);
            return;
        }
        if (way == Way.ALONG) {
            float by = (at.x - last.x) / STEP;
            // There's nothing more that way.
            if (middle < 0 && by < 0 || middle > most() && by > 0) by *= 0.35F;
            middle += by;
            return;
        }
        float up = from.y - at.y;
        // Down it only gives in a little.
        pulled = up >= 0 ? up : -7 * (1 - (float) Math.exp(up / 24));
    }

    /** @param speed of the finger, in the phone's pixels a millisecond */
    void let(Vector2f speed) {
        Way was = way;
        way = Way.NONE;
        down = false;
        if (was == Way.UP && touched != null && (speed.y < -Pull.FLICK && pulled > 3 || speed.y < Pull.FLICK && pulled > HIGH * 0.4F)) {
            dismiss(touched, -speed.y * 1000);
            return;
        }
        if (was != Way.ALONG) return;
        aim = Math.round(middle + Math.clamp(speed.x * 150 / STEP, -3, 3));
        // However short it was, a flick is to the next one.
        if (Math.abs(speed.x) > Pull.FLICK && aim == before) aim += Math.signum(speed.x);
        aim = Within.of(aim, 0, most());
    }

    void wheel(float by) {
        aim = middle = Within.of(middle + by * 0.5F, 0, most());
        wheeled = Util.getMeasuringTimeMs();
    }

    private void dismiss(App app, float speed) {
        Page page = phone.page();
        float x = at(app), y = TOP - pulled;
        // It doesn't show anything by itself anymore after this.
        if (page != null && page.app == app) phone.stills.take(app, phone::scene);
        gone.add(new Gone(app, phone.stills.release(app), x, y, Within.of(speed, SLOWEST, FASTEST)));
        phone.end(app);
        places.remove(app);
        touched = null;
        pulled = 0;
        aim = Within.of(Math.round(middle), 0, most());
        emptied = phone.recents().isEmpty();
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        boolean list = list();
        Card card = phone.card;
        Page page = phone.page();
        List<App> all = phone.recents();
        if (near == 0) {
            places.clear();
            if (!list) middle = aim = 0;
        }
        named = Phone.toward(named, list ? 1 : 0, seconds * 13);
        near = Phone.toward(near, list || card.held && phone.stopped ? 1 : 0, seconds * 13);
        card.toward(list ? FIRST : Canvas.X, list ? TOP : Canvas.Y, list ? SMALL : 1, seconds * 14);
        move(list, all, seconds);

        if (page == null && near < 1) {
            phone.home.draw(c);
            if (list) c.cover();
        } else phone.home.behind(c);
        behind(c, page == null ? near : 1);
        if (list) c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, phone::home);
        if (list && all.isEmpty() && !emptied) c.lines(Canvas.say("no_apps"), 78, 0.5F, Canvas.WHITE);

        for (int i = all.size() - 1; i >= 0; i--) {
            App app = all.get(i);
            boolean open = page != null && page.app == app;
            float x = at(app), y = TOP - (app == touched ? pulled : 0);
            if (open) {
                // In the list it moves with the others, and otherwise it's where the finger or the way back has it.
                x = card.x + (list ? x - FIRST : 0);
                y = card.y - (list && app == touched ? pulled : 0);
                if (x < Canvas.RIGHT && x + Canvas.WIDTH * card.size > Canvas.X) live(c, x, y, card);
            } else if (near > 0 && x < Canvas.RIGHT && x + WIDE > Canvas.X) card(c, app, phone.stills.of(app), x, y, near);
            else continue;
            label(c, app, x, y, near * named);
            float left = x, top = y;
            if (list) c.spot(x, y, WIDE, HIGH, () -> phone.enlarge(app, left, top, SMALL));
        }
        fly(c, seconds);
        if (emptied && list && gone.stream().allMatch(one -> one.y + HIGH / 2 < Canvas.Y)) phone.home();
    }

    /** What's left of the others while the app in the middle is on its way to its icon. */
    void fade(Canvas c, float seconds, App leaving) {
        if (near == 0) return;
        near = Phone.toward(near, 0, seconds * 16);
        named = Phone.toward(named, 0, seconds * 16);
        behind(c, near);
        for (App app : phone.recents()) if (app != leaving && at(app) < Canvas.RIGHT && at(app) + WIDE > Canvas.X) {
            card(c, app, phone.stills.of(app), at(app), TOP, near);
            label(c, app, at(app), TOP, near * named);
        }
    }

    private void behind(Canvas c, float much) {
        c.frost(phone.wall.soft(), Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Math.round(255 * near) << 24 | 0xFFFFFF);
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x59 * much) << 24);
    }

    private void move(boolean list, List<App> all, float seconds) {
        if (Util.getMeasuringTimeMs() - wheeled > 160) aim = Within.of(Math.round(aim), 0, most());
        if (!down) {
            middle = Phone.toward(middle, aim, seconds * 11);
            pulled = Phone.toward(pulled, 0, seconds * 13);
        }
        // Whatever comes to the front after a tap only does that where nobody sees it.
        if (list || places.isEmpty()) for (int i = 0; i < all.size(); i++) places.merge(all.get(i), (float) i, (was, to) -> Phone.toward(was, to, seconds * 11));
    }

    private void fly(Canvas c, float seconds) {
        for (Gone one : List.copyOf(gone)) {
            one.speed += FASTER * seconds;
            one.y -= one.speed * seconds;
            if (one.y + HIGH < Canvas.Y) {
                gone.remove(one);
                phone.stills.drop(one.still);
                continue;
            }
            card(c, one.app, one.still, one.x, one.y, 1);
            label(c, one.app, one.x, one.y, 1);
        }
    }

    private void card(Canvas c, App app, Stills.@Nullable Still still, float x, float y, float much) {
        int strong = Math.round(255 * much) << 24;
        if (still != null) c.still(still.view, x, y, WIDE, HIGH, ROUND, strong | 0xFFFFFF);
        else {
            c.fade(x, y, WIDE, HIGH, ROUND, strong | 0x2C2C31, strong | 0x1A1A1E);
            c.icon(app, x + WIDE / 2F - 14, y + HIGH / 2F - 14, 28, much);
        }
        c.rim(x, y, WIDE, HIGH, ROUND, 0.4F * much);
    }

    /** Whose card it is. Only the one in the middle has its name next to the icon. */
    private void label(Canvas c, App app, float x, float y, float much) {
        if (much == 0) return;
        c.icon(app, x + 1.6F, y - 8.4F, 6.4F, much);
        float name = much * Math.clamp(1.3F - Math.abs(place(app) - middle) * 2, 0, 1);
        if (name > 0.02F) c.bold(c.boldFit(app.title(), 0.42F, WIDE - 12), x + 9.8F, y - 6.7F, 0.42F, Math.round(255 * name) << 24 | 0xFFFFFF);
    }

    /** What the app shows right now, but nothing in it can be pressed. */
    private void live(Canvas c, float x, float y, Card card) {
        c.still(phone.stills.live(on -> phone.show(on, phone.page()), c.paint.scale()), x, y, Canvas.WIDTH * card.size, Canvas.HEIGHT * card.size, card.round(), Canvas.WHITE);
    }
}
