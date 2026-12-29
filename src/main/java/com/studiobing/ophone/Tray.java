package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/** A sheet that comes up from below over a page to add or change something, and goes back down with the finger. */
final class Tray {
    /** Where it ends at the top, and where its list starts below the buttons. */
    static final float TOP = Canvas.TOP + 1.5F, LINE = TOP + 8.2F, LIST = TOP + 15.5F;
    final Pull pull = new Pull();
    private boolean open;

    void open() {
        open = true;
    }

    void close() {
        open = false;
    }

    /** Right away, without the way down. */
    void gone() {
        open = false;
        pull.held = false;
        pull.to(0);
    }

    boolean isOpen() {
        return open;
    }

    boolean shows() {
        return open || pull.part > 0;
    }

    /** Whether it's there and not on its way. */
    boolean rests() {
        return open && pull.part > 0.98F && !pull.held;
    }

    /** @param list what's in it at this place can still go up, so the finger moves that first */
    Page.@Nullable Sheet sheet(Vector2f from, float down, boolean list) {
        if (!open || down < 0 || from.y < TOP || list) return null;
        return Page.sheet(pull, Canvas.BOTTOM - TOP, stays -> open = stays);
    }

    /** On top of the page. What's in it is drawn as if it was all the way up. */
    void draw(Canvas c, float seconds, Runnable what) {
        pull.go(open, seconds * 13);
        float part = pull.part;
        if (part == 0) return;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round((Canvas.isDark() ? 0x80 : 0x38) * part) << 24);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, TOP - Canvas.Y, this::close);
        lifted(() -> c.lower((1 - part) * (Canvas.BOTTOM - TOP), () -> {
            c.box(Canvas.X, TOP, Canvas.WIDTH, Canvas.BOTTOM - TOP, 8.5F, Canvas.GROUND);
            c.rim(Canvas.X, TOP, Canvas.WIDTH, Canvas.BOTTOM - TOP, 8.5F, 0.35F);
            what.run();
        }));
        // Nothing of it can be pressed where it isn't yet.
        if (part < 0.98F) c.cover();
    }

    /** What's closer is lighter in the dark, or a sheet couldn't be told from the page. */
    private static void lifted(Runnable what) {
        if (!Canvas.isDark()) {
            what.run();
            return;
        }
        int ground = Canvas.GROUND, card = Canvas.CARD, fill = Canvas.FILL, gray = Canvas.GRAY, line = Canvas.LINE;
        Canvas.GROUND = 0xFF1C1C1E;
        Canvas.CARD = 0xFF2C2C2E;
        Canvas.FILL = 0xFF3A3A3C;
        Canvas.GRAY = 0xFF48484A;
        Canvas.LINE = 0xFF3F3F43;
        try {
            what.run();
        } finally {
            Canvas.GROUND = ground;
            Canvas.CARD = card;
            Canvas.FILL = fill;
            Canvas.GRAY = gray;
            Canvas.LINE = line;
        }
    }

    /** The bar at its top: what it is, a way out, and the button that keeps it, if there's something to keep. */
    void bar(Canvas c, String title, Canvas.@Nullable Mark out, @Nullable Runnable leave, boolean ready, int color, @Nullable Runnable keep) {
        // What's scrolled under it can't be seen anymore.
        c.part(Canvas.X, TOP, Canvas.WIDTH, Canvas.BOTTOM - TOP, 8.5F, Canvas.X, TOP, Canvas.RIGHT, LIST - 3, Canvas.GROUND);
        c.fade(Canvas.X, LIST - 3.1F, Canvas.WIDTH, 3.5F, 0, Canvas.GROUND, Canvas.GROUND & 0xFFFFFF);
        float size = 0.5F;
        c.boldCentered(c.boldFit(title, size, Canvas.WIDTH - 30), Canvas.MIDDLE, LINE - 3.5F * size, size, Canvas.INK);
        if (out != null) c.glassMark(out, Canvas.X + 9, LINE, Pieces.BUTTON, leave == null ? this::close : leave);
        if (keep != null) Pieces.yes(c, Canvas.RIGHT - 9, LINE, ready, color, keep);
    }
}
