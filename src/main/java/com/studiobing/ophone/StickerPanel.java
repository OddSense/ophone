package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** The player's stickers on a sheet from below. One that's pressed goes into the message, and one that's held comes off and can be put on any of the others. */
final class StickerPanel {
    private static final float HIGH = 92, HEAD = 14, CARRIED = 17;
    private static final int HOLD = 260;
    private static int ACROSS;
    private static float EACH;

    static {
        Canvas.fit(() -> {
            ACROSS = Canvas.columns(4);
            EACH = (Canvas.WIDTH - 5) / ACROSS;
        });
    }

    private final Phone phone;
    /** One was pressed, or let go somewhere. */
    private final Consumer<Path> taken;
    private final BiConsumer<Path, Vector2f> put;
    private final Page.Scroll scroll = new Page.Scroll();
    private final Pull pull = new Pull();
    private final Popup popup = new Popup();
    private boolean open;

    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean down, moves, left;
    private long since;
    private @Nullable Path touched, carried;

    StickerPanel(Phone phone, Consumer<Path> taken, BiConsumer<Path, Vector2f> put) {
        this.phone = phone;
        this.taken = taken;
        this.put = put;
    }

    void open() {
        scroll.at = 0;
        open = true;
    }

    boolean close() {
        boolean was = open;
        open = down = false;
        carried = null;
        popup.close();
        return was;
    }

    boolean isOpen() {
        return open;
    }

    /** Whether the finger has one on it. */
    boolean carries() {
        return carried != null;
    }

    void slide(float by) {
        if (!popup.isOpen()) scroll.by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float by) {
        if (carried != null || popup.isOpen() || from.y >= Canvas.BOTTOM - HIGH + HEAD && (scroll.at > 0 || by < 0)) return null;
        return Page.sheet(pull, HIGH, still -> open = still);
    }

    // ---------------------------------------------------------------- the finger

    boolean touches(Vector2f at) {
        return carried != null || open && !popup.isOpen() && at.y >= Canvas.BOTTOM - HIGH + HEAD && one(at) != null;
    }

    private @Nullable Path one(Vector2f at) {
        float y = at.y - (Canvas.BOTTOM - HIGH + HEAD) + scroll.at, x = at.x - Canvas.X - 2.5F;
        if (x < 0 || x >= ACROSS * EACH || y < 0) return null;
        int number = (int) (y / EACH) * ACROSS + (int) (x / EACH);
        List<Path> all = phone.stickers.all();
        return number < all.size() ? all.get(number) : null;
    }

    void down(Vector2f at) {
        down = true;
        moves = left = false;
        start.set(at);
        last.set(at);
        since = Util.getMeasuringTimeMs();
        touched = one(at);
    }

    void drag(Vector2f at) {
        if (!down) return;
        if (carried != null) {
            // It's only on its way to somewhere once it has left its place.
            if (!left && at.distance(start) > 6) {
                left = true;
                open = false;
            }
        } else if (!moves && at.distance(start) > 2.5F) moves = true;
        if (moves) scroll.by(last.y - at.y);
        last.set(at);
    }

    void up(Vector2f at) {
        if (!down) return;
        down = false;
        Path one = carried;
        carried = null;
        if (one != null && left) put.accept(one, new Vector2f(at));
        else if (one != null) popup.open(at.x, at.y - 4, true, List.of(new Popup.Choice(Canvas.Mark.PLUS, "add", () -> take(one)), new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> phone.stickers.remove(one))));
        else if (!moves && touched != null) take(touched);
        touched = null;
    }

    private void take(Path one) {
        close();
        taken.accept(one);
    }

    // ---------------------------------------------------------------- how it looks

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        if (down && !moves && carried == null && touched != null && Util.getMeasuringTimeMs() - since > HOLD) carried = touched;
        if (pull.part >= 0.004F) sheet(c, seconds);
        if (carried == null) return;
        Photos.Shown seen = phone.stickers.shown(carried);
        if (seen == null) return;
        float grown = Math.min(1, (Util.getMeasuringTimeMs() - since - HOLD) / 140F), size = CARRIED * (0.9F + 0.16F * grown);
        c.glow(last.x + 0.6F, last.y + 1.4F, size * 0.72F, 0x40000000);
        Bubbles.stick(c, seen, last.x, last.y, size, 0);
    }

    private void sheet(Canvas c, float seconds) {
        if (open) {
            c.cover();
            c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.BOTTOM - HIGH - Canvas.Y, this::close);
        }
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x59 * pull.part) << 24);
        float top = Canvas.BOTTOM - HIGH;
        c.lower((1 - pull.part) * HIGH, () -> {
            c.box(Canvas.X, top, Canvas.WIDTH, HIGH + 12, 8.5F, Canvas.isDark() ? 0xFF1C1C1E : Canvas.WHITE);
            grid(c, top + HEAD);
            c.box(Canvas.MIDDLE - 5, top + 1.8F, 10, 1, 0.5F, Canvas.FAINT);
            c.boldCentered(Canvas.say("stickers"), Canvas.MIDDLE, top + 5.6F, 0.48F, Canvas.INK);
            c.glassMark(Canvas.Mark.CROSS, Canvas.X + 8.5F, top + 7.5F, 9, this::close);
            c.glassMark(Canvas.Mark.PLUS, Canvas.RIGHT - 8.5F, top + 7.5F, 9, this::more);
        });
        popup.draw(c, seconds, true);
    }

    /** They're lifted out of photos. */
    private void more() {
        close();
        phone.open(App.PHOTOS);
    }

    private void grid(Canvas c, float from) {
        List<Path> all = phone.stickers.all();
        scroll.fit((all.size() + ACROSS - 1) / ACROSS * EACH + Pose.HOME, Canvas.BOTTOM - from);
        c.clip(from, Canvas.BOTTOM);
        for (int i = 0; i < all.size(); i++) {
            float x = Canvas.X + 2.5F + i % ACROSS * EACH, y = from + i / ACROSS * EACH - scroll.at;
            if (y + EACH < from || y > Canvas.BOTTOM) continue;
            Path one = all.get(i);
            if (one.equals(carried)) continue;
            Photos.Shown seen = phone.stickers.shown(one);
            if (c.mouse != null && !down && !popup.isOpen() && c.mouse.x >= x && c.mouse.x < x + EACH && c.mouse.y >= Math.max(from, y) && c.mouse.y < y + EACH) c.box(x + 0.4F, y + 0.4F, EACH - 0.8F, EACH - 0.8F, 3, Canvas.FILL);
            if (seen != null) Bubbles.stick(c, seen, x + EACH / 2, y + EACH / 2, EACH - 3, 0);
        }
        c.clip();
        if (!all.isEmpty()) return;
        c.centered(Canvas.say("no_stickers"), Canvas.MIDDLE, from + 22, 0.5F, Canvas.SOFT);
        c.centered(Canvas.say("no_stickers_info"), Canvas.MIDDLE, from + 29, 0.4F, Canvas.SOFT);
        c.link(Canvas.say("open_photos"), from + 38, this::more);
    }
}
