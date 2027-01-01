package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Two apps next to each other on a screen that's as wide as two. The one that was touched last is the phone's open app, like it always is, and this has the other one.
 * Touching that one makes them trade places in here, but not on the glass.
 */
final class Split {
    /** Between the two. */
    private static final float GAP = 1.6F;
    private static final int ACROSS = 4;
    private static final float ICON = 13.5F, FIRST = 26, ROW = 25;
    private final Phone phone;
    private @Nullable Page other;
    /** Nobody has said yet which one it is, so there's a list of them. */
    private boolean choosing;
    /** The side of the app that was touched last. */
    private boolean right;
    private final Page.Scroll scroll = new Page.Scroll();
    /** What's behind the glass on the other one. */
    final Frost under = new Frost();
    private final Popup menu = new Popup();
    /** How far the line between them has been pulled to the right, and since when they are there. */
    private float pull;
    private long since;

    Split(Phone phone) {
        this.phone = phone;
    }

    boolean on() {
        return other != null || choosing;
    }

    @Nullable Page other() {
        return other;
    }

    /** What's under the clock. */
    @Nullable Page last(Page page) {
        return !on() || right ? page : other;
    }

    // ---------------------------------------------------------------- where they are

    private static float width() {
        return (Canvas.WIDTH - GAP) / 2;
    }

    Pane pane(Page page) {
        return Pane.half(page == other ? !right : right);
    }

    /** Whether that's on the half of the other one, or of the list. */
    private boolean beyond(Vector2f at) {
        return on() && at.x >= Canvas.X && at.x < Canvas.RIGHT && at.x >= Canvas.MIDDLE != right;
    }

    /** Somebody touches the other one, so it's that app from now on. */
    void touch(Vector2f at) {
        if (other != null && beyond(at) && !divides(at)) swap();
    }

    /** For something that isn't a touch, like the mouse wheel. */
    void at(Vector2f at, Runnable what) {
        boolean there = other != null && beyond(at);
        if (there) swap();
        try {
            what.run();
        } finally {
            if (there && other != null) swap();
        }
    }

    private void swap() {
        Page was = phone.page();
        phone.trade(other);
        other = was;
        right = !right;
    }

    // ---------------------------------------------------------------- one more, and one less

    /** Whether an app can be next to another one. The camera needs all of the phone, and so does something to play that's wide. */
    static boolean fits(App app) {
        return app != App.CAMERA && (app.site == null || !app.site.game());
    }

    /** Whether there's a menu for it now. */
    boolean able() {
        Page page = phone.page();
        return page != null && phone.look().opened && !phone.hinge.moves() && fits(page.app);
    }

    void begin() {
        if (!able() || on()) return;
        choosing = true;
        right = false;
        scroll.at = pull = 0;
        since = Util.getMeasuringTimeMs();
    }

    private void choose(App app) {
        if (!choosing) return;
        choosing = false;
        other = phone.beside(app);
        since = Util.getMeasuringTimeMs();
        if (other != null) swap();
    }

    /** Only the one that was touched last stays. */
    void end() {
        choosing = false;
        menu.close();
        pull = 0;
        Page gone = other;
        other = null;
        if (gone != null) gone.closed();
    }

    /** The same as for the phone's open app: a limit was reached, or somebody goes on anyway. */
    void judge() {
        if (other == null || (phone.screen.why(other.app) != null) == other instanceof TimeUp) return;
        other.closed();
        other = phone.make(other.app);
        other.opened();
    }

    /** Something closed that app for good. */
    void ended(App app) {
        if (other != null && other.app == app) end();
    }

    /** Whatever can't be anymore isn't. */
    void check() {
        if (on() && (!able() || phone.shade.over == Shade.Over.APPS || other != null && !fits(other.app))) end();
        if (!phone.look().opened) menu.close();
    }

    // ---------------------------------------------------------------- the line between them

    boolean divides(Vector2f at) {
        return on() && !menu.isOpen() && Math.abs(at.x - Canvas.MIDDLE) < 2.2F && at.y > Canvas.TOP && at.y < Canvas.END;
    }

    void pull(float by) {
        pull = Math.clamp(by, -80, 80);
    }

    /** Far enough to one side, and the app there is gone. */
    void let() {
        float far = pull;
        pull = 0;
        if (Math.abs(far) < 34) return;
        boolean gone = far > 0;
        if (gone == right && other != null) swap();
        end();
    }

    // ---------------------------------------------------------------- the list

    /** Whether a finger there is on it. */
    boolean lists(Vector2f at) {
        return choosing && beyond(at);
    }

    void slide(float by) {
        scroll.by(by);
    }

    /** Everything that can be there: not the same app, and only one that's a website. */
    List<App> choices() {
        List<App> all = new ArrayList<>();
        Page page = phone.page();
        if (page == null) return all;
        for (App app : App.values()) if (app != page.app && phone.has(app) && fits(app) && (app.site == null || page.app.site == null)) all.add(app);
        all.sort((a, b) -> a.title().compareToIgnoreCase(b.title()));
        return all;
    }

    private void list(Canvas c) {
        c.back(Canvas.GROUND);
        List<App> all = choices();
        float step = (Canvas.WIDTH - 10F) / ACROSS;
        int rows = (all.size() + ACROSS - 1) / ACROSS;
        scroll.fit(FIRST + rows * ROW + Pose.HOME - Canvas.TOP, Canvas.HEIGHT - Pose.STATUS);
        c.clip(Canvas.LIST + 4, Canvas.BOTTOM);
        for (int i = 0; i < all.size(); i++) {
            App app = all.get(i);
            float x = Canvas.X + 5 + (i % ACROSS + 0.5F) * step, y = Canvas.TOP + FIRST - 6 + i / ACROSS * ROW - scroll.at;
            if (y > Canvas.BOTTOM || y + ROW < Canvas.LIST) continue;
            c.icon(app, x - ICON / 2, y, ICON);
            c.centered(c.fit(app.title(), 0.36F, step - 1), x, y + ICON + 1.6F, 0.36F, Canvas.INK);
            c.spot(x - step / 2, y - 1, step, ROW - 2, () -> choose(app));
        }
        c.clip();
        c.boldCentered(Canvas.say("choose_app"), Canvas.MIDDLE, Canvas.TOP + 6, 0.52F, Canvas.INK);
    }

    // ---------------------------------------------------------------- what it looks like

    void draw(Canvas c, Page page) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        if (other != null) half(c, Pane.half(!right), other);
        else half(c, Pane.half(!right), null);
        // Spots that come later are found first.
        half(c, Pane.half(right), page);
        c.rect(Canvas.MIDDLE - GAP / 2, Canvas.Y, GAP, Canvas.HEIGHT, Canvas.BLACK);
        float line = Canvas.MIDDLE + pull;
        if (pull != 0) {
            // What's about to go gets dark.
            int dark = Math.round(190 * Math.min(1, Math.abs(pull) / 40)) << 24;
            float from = pull > 0 ? line : Canvas.X;
            c.rect(from, Canvas.Y, pull > 0 ? Canvas.RIGHT - line : line - Canvas.X, Canvas.HEIGHT, dark);
            c.rect(line - GAP / 2, Canvas.Y, GAP, Canvas.HEIGHT, Canvas.BLACK);
        }
        c.box(line - 0.5F, Canvas.Y + Canvas.HEIGHT / 2F - 7, 1, 14, 0.5F, pull != 0 || c.mouse != null && divides(c.mouse) ? 0xFFFFFFFF : 0xFF8E8E93);
    }

    private void half(Canvas c, Pane pane, @Nullable Page page) {
        Paint.Shift was = c.paint.shift();
        pane.in(() -> {
            Canvas on = new Canvas(c.paint, c.mouse == null ? null : new Vector2f(c.mouse).sub(pane.x(), 0));
            c.paint.shift(new Paint.Shift(was.x() + pane.x() * was.size(), was.y(), was.size()));
            try {
                if (page == null) list(on);
                else page.show(on);
            } finally {
                c.paint.shift(was);
            }
            for (Canvas.Spot spot : on.spots) c.spots.add(spot.moved(pane.x()));
        });
    }

    /** The three dots above an app, and what they open. */
    void dots(Canvas c, float seconds) {
        if (!able()) return;
        Page page = phone.page();
        if (!on()) dots(c, Canvas.MIDDLE, page);
        else {
            float half = Canvas.WIDTH / 4F;
            dots(c, right ? Canvas.MIDDLE + half : Canvas.MIDDLE - half, page);
            if (other != null) dots(c, right ? Canvas.MIDDLE - half : Canvas.MIDDLE + half, other);
        }
        if (menu.shows()) phone.shade.over(() -> menu.draw(c, seconds, true));
    }

    private void dots(Canvas c, float x, Page of) {
        boolean lit = c.lit(c.spot(x - 7, Canvas.Y, 14, Pose.STATUS - 1, () -> {
            if (of == other) swap();
            menu(x);
        }));
        int color = of.pale() ? lit ? 0xE0000000 : 0x80000000 : lit ? Canvas.WHITE : 0x99FFFFFF;
        for (int i = -1; i <= 1; i++) c.disc(x + i * 2.5F, Canvas.Y + 4.2F, 0.72F, color);
    }

    private void menu(float x) {
        List<Popup.Choice> all = new ArrayList<>();
        if (!on()) all.add(new Popup.Choice(Canvas.Mark.SPLIT, "split_view", this::begin));
        else {
            all.add(new Popup.Choice(Canvas.Mark.EXPAND, "full_screen", this::end));
            all.add(new Popup.Choice(Canvas.Mark.REPEAT, "swap_sides", () -> right = !right));
            if (other != null) all.add(new Popup.Choice(Canvas.Mark.CROSS, "close", () -> {
                swap();
                end();
            }));
        }
        menu.open(x - 18, Canvas.Y + Pose.STATUS, false, all);
    }

    /** Whether its menu is open, which has to go first. */
    boolean asks() {
        return menu.isOpen();
    }

    boolean back() {
        if (menu.close()) return true;
        if (!choosing) return false;
        end();
        return true;
    }
}
