package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Along the very bottom from one open app to the next: the one that was used before comes in from the left, and the way back is to the right of it. The
 * order stays as it was until something in an app is touched, so several swipes after each other go further back instead of to and fro.
 */
final class Glide {
    /** Between two of them, and how much smaller they are on the way. */
    private static final float GAP = 5, SMALLER = 0.05F;
    /** How long the order stays without another swipe, in milliseconds, and how much of the glass is far enough without a flick. */
    private static final long KEEPS = 5000;
    private static final float ENOUGH = 0.33F, GIVES = 0.3F;
    private final Phone phone;
    private final List<App> order = new ArrayList<>();
    /** Which one of them is open, or -1 on the home screen. */
    private int now = -1;
    /** How far to the right the open one is from where it belongs, where it was when the finger came, and how much of the way they're smaller. */
    private float right, from, small;
    private boolean held;
    private long last;

    Glide(Phone phone) {
        this.phone = phone;
    }

    private static float step() {
        return Canvas.WIDTH + GAP;
    }

    boolean held() {
        return held;
    }

    /** Whether more than one can be seen, so nothing can be pressed yet. */
    boolean shows() {
        return held || right != 0 || small > 0;
    }

    /** Something in the app was used, so that's the last one from now on. */
    void used() {
        if (!shows()) order.clear();
    }

    private void sort() {
        Page page = phone.page();
        order.removeIf(app -> !phone.recents().contains(app));
        now = page == null ? -1 : order.indexOf(page.app);
        if (Util.getMeasuringTimeMs() - last < KEEPS && now >= 0) return;
        order.clear();
        order.addAll(phone.recents());
        now = page == null ? -1 : order.indexOf(page.app);
    }

    /** @return whether there's anything to go to */
    boolean grab(float along) {
        if (phone.split.on() || phone.hinge.moves() || phone.asked() || phone.shade.over != Shade.Over.NONE) return false;
        sort();
        if (order.isEmpty()) return false;
        held = true;
        from = right - along;
        return true;
    }

    /** @param along how far to the right the finger is from where it came down */
    void follow(float along) {
        right = from + along;
        // There's nothing more that way.
        if (right < 0 && now <= 0 || right > 0 && now >= order.size() - 1) right *= GIVES;
    }

    /** The finger goes up instead and takes only this one along. */
    void drop() {
        held = false;
        right = small = 0;
    }

    /** @param speed of the finger to the right */
    void let(float speed) {
        if (!held) return;
        held = false;
        int way = Math.abs(speed) > Pull.FLICK ? (int) Math.signum(speed) : Math.abs(right) > Canvas.WIDTH * ENOUGH ? (int) Math.signum(right) : 0;
        // A flick back to where it was only lets go.
        if (way * right > 0) go(way);
    }

    /** @param way 1 to the one that was used before, and -1 back to the one after it. @return whether there is one */
    boolean go(int way) {
        int to = now + way;
        if (way == 0 || to < 0 || to >= order.size()) return false;
        App app = order.get(to);
        phone.slideTo(app);
        last = Util.getMeasuringTimeMs();
        if (phone.page() == null || phone.page().app != app) return false;
        now = to;
        right -= way * step();
        return true;
    }

    /** The same without anything to see on the way, for a phone on its side, which turns back meanwhile. */
    void jump(int way) {
        sort();
        if (go(way)) drop();
    }

    void draw(Canvas c, float seconds) {
        if (!held) right = Phone.toward(right, 0, seconds * 13);
        if (Math.abs(right) < 0.15F && !held) right = 0;
        boolean home = phone.page() == null;
        small = Phone.toward(small, held || Math.abs(right) > 12 ? 1 : 0, seconds * 15);
        if (small < 0.01F) small = 0;
        if (home) {
            phone.home.draw(c);
            c.cover();
        } else {
            phone.home.behind(c);
            c.frost(phone.wall.soft(), Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x59000000);
        }
        for (int i = 0; i < order.size(); i++) {
            float x = Canvas.X + right + (now - i) * step();
            if (x < Canvas.RIGHT && x + Canvas.WIDTH > Canvas.X) card(c, order.get(i), i == now, x);
        }
    }

    private void card(Canvas c, App app, boolean open, float x) {
        float size = 1 - SMALLER * small, wide = Canvas.WIDTH * size, high = Canvas.HEIGHT * size, left = x + (Canvas.WIDTH - wide) / 2, top = Canvas.Y + (Canvas.HEIGHT - high) / 2;
        Page page = phone.page();
        Stills.@Nullable Still still = open ? null : phone.stills.of(app);
        if (open && page != null) c.still(phone.stills.live(on -> phone.show(on, page), c.paint.scale()), left, top, wide, high, Canvas.ROUND, Canvas.WHITE);
        else if (still != null) c.still(still.view, left, top, wide, high, Canvas.ROUND, Canvas.WHITE);
        else {
            c.fade(left, top, wide, high, Canvas.ROUND, 0xFF2C2C31, 0xFF1A1A1E);
            c.icon(app, left + wide / 2 - 14, top + high / 2 - 14, 28);
        }
    }
}
