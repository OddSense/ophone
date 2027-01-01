package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;

/** The photos on this phone, on a sheet from below, to choose some for a message. */
final class PhotoPicker {
    private static final float HIGH = 98, HEAD = 14, GAP = 0.8F;
    private static int ACROSS;
    private static final float TALL = 25;
    private static float WIDE;

    static {
        Canvas.fit(() -> {
            ACROSS = Canvas.columns(3);
            WIDE = (Canvas.WIDTH - (ACROSS - 1) * GAP) / ACROSS;
        });
    }

    private final Phone phone;
    private final Draft draft;
    private final Page.Scroll scroll = new Page.Scroll();
    private final Pull pull = new Pull();
    private boolean open;
    /** Whether it was closed with the cross, so nothing was meant to happen. */
    boolean dropped;

    PhotoPicker(Phone phone, Draft draft) {
        this.phone = phone;
        this.draft = draft;
    }

    void open() {
        phone.photos.refresh();
        scroll.at = 0;
        dropped = false;
        open = true;
    }

    boolean close() {
        boolean was = open;
        open = false;
        return was;
    }

    boolean isOpen() {
        return open;
    }

    void slide(float by) {
        scroll.by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        float top = Canvas.BOTTOM - HIGH;
        // Going down in the pictures first goes to the newest ones.
        if (from.y >= top + HEAD && (scroll.at > 0 || down < 0)) return null;
        return Page.sheet(pull, HIGH, still -> open = still);
    }

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        if (pull.part < 0.004F) return;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x59 * pull.part) << 24);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, this::close);
        float top = Canvas.BOTTOM - HIGH;
        c.lower((1 - pull.part) * HIGH, () -> {
            c.box(Canvas.X, top, Canvas.WIDTH, HIGH + 12, 8.5F, Canvas.isDark() ? 0xFF1C1C1E : Canvas.WHITE);
            c.spot(Canvas.X, top, Canvas.WIDTH, HIGH, () -> {
            });
            grid(c, top + HEAD);
            c.box(Canvas.MIDDLE - 5, top + 1.8F, 10, 1, 0.5F, Canvas.FAINT);
            c.boldCentered(Canvas.say("app.photos"), Canvas.MIDDLE, top + 5.6F, 0.48F, Canvas.INK);
            c.glassMark(Canvas.Mark.CROSS, Canvas.X + 8.5F, top + 7.5F, 9, () -> dropped = close());
            if (draft.photos.isEmpty()) return;
            boolean lit = c.lit(c.spot(Canvas.RIGHT - 14, top + 2, 11, 11, this::close));
            c.disc(Canvas.RIGHT - 8.5F, top + 7.5F, 4.5F, lit ? Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.2F) : Canvas.BLUE);
            c.mark(Canvas.Mark.CHECK, Canvas.RIGHT - 11.2F, top + 4.8F, 5.4F, Canvas.WHITE);
        });
    }

    private void grid(Canvas c, float from) {
        List<Path> all = phone.photos.all();
        int rows = (all.size() + ACROSS - 1) / ACROSS;
        scroll.fit(rows * (TALL + GAP) + Pose.HOME, Canvas.BOTTOM - from);
        c.clip(from, Canvas.BOTTOM);
        for (int i = 0; i < all.size(); i++) {
            float x = Canvas.X + i % ACROSS * (WIDE + GAP), y = from + i / ACROSS * (TALL + GAP) - scroll.at;
            if (y + TALL < from || y > Canvas.BOTTOM) continue;
            Path photo = all.get(i);
            int number = draft.photos.indexOf(photo);
            boolean lit = c.lit(c.spot(x, y, WIDE, TALL, () -> {
                if (!draft.photos.remove(photo)) draft.add(photo);
            }));
            Photos.Shown small = phone.photos.small(photo);
            c.rect(x, y, WIDE, TALL, Canvas.FILL);
            if (small != null) PhotosPage.picture(c, small, x, y, WIDE, TALL, 0);
            if (lit || number >= 0) c.rect(x, y, WIDE, TALL, number >= 0 ? 0x40FFFFFF : 0x26FFFFFF);
            if (VideoLink.is(photo)) c.mark(Canvas.Mark.VIDEO, x + 1.6F, y + TALL - 5.8F, 4.4F, Canvas.WHITE);
            if (number < 0) continue;
            c.disc(x + WIDE - 4, y + TALL - 4, 2.9F, Canvas.WHITE);
            c.disc(x + WIDE - 4, y + TALL - 4, 2.5F, Canvas.BLUE);
            c.boldCentered(String.valueOf(number + 1), x + WIDE - 4, y + TALL - 5.4F, 0.38F, Canvas.WHITE);
        }
        c.clip();
        if (all.isEmpty()) c.lines(Canvas.say("no_photos"), from + 32, 0.5F, Canvas.SOFT);
    }
}
