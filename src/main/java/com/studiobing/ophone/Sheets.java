package com.studiobing.ophone;

import java.util.List;

/** What comes up over a page: a sheet from below that stays with the finger, and a few choices of which one has to be made first. */
final class Sheets {
    /** How round their corners are. */
    private static final float ROUND = 9;

    /** One of several things to do. */
    record Choice(String text, int color, Runnable action) {
    }

    private Sheets() {
    }

    /** In the dark, what's closer is lighter, and so is everything on it. */
    static void raised(Runnable what) {
        if (!Canvas.isDark()) {
            what.run();
            return;
        }
        Canvas.GROUND = Canvas.BACK = 0xFF1C1C1E;
        Canvas.CARD = 0xFF2C2C2E;
        Canvas.FILL = 0xFF3A3A3C;
        Canvas.GRAY = 0xFF48484B;
        Canvas.LINE = 0xFF3D3D41;
        try {
            what.run();
        } finally {
            Canvas.dress(true);
        }
    }

    /**
     * A page of its own over the one that's open.
     *
     * @param part how much of it is there, from 0 to 1
     * @param top  where it ends up
     * @param away what a press next to it does
     */
    static void draw(Canvas c, float part, float top, Runnable away, Runnable what) {
        if (part <= 0) return;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round((Canvas.isDark() ? 0x8C : 0x40) * part) << 24);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, away);
        raised(() -> c.lower((1 - part) * (Canvas.BOTTOM - top), () -> {
            c.box(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, ROUND, Canvas.GROUND);
            c.spot(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, () -> {
            });
            what.run();
        }));
        // Nothing of it can be pressed where it isn't yet.
        if (part < 0.98F) c.cover();
    }

    private static final float ROW = 12.5F, SIDE = 4, NOTE = 0.35F;

    /** Glass at the bottom with everything there is to choose from, and a way to change one's mind. */
    static void choose(Canvas c, float part, String note, Runnable cancel, List<Choice> choices) {
        if (part <= 0) return;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * part) << 24);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, cancel);
        float x = Canvas.X + SIDE, wide = Canvas.WIDTH - 2 * SIDE;
        var lines = note.isEmpty() ? List.<net.minecraft.text.OrderedText>of() : c.wrap(note, NOTE, wide - 12);
        float head = lines.isEmpty() ? 0 : lines.size() * 4 + 6, high = head + choices.size() * ROW, all = high + 3 + ROW, top = Canvas.END - 2 - all;
        raised(() -> c.lower((1 - part) * (Canvas.BOTTOM - top), () -> {
            c.glass(x, top, wide, high, 7, Canvas.sheet());
            for (int i = 0; i < lines.size(); i++) c.centered(lines.get(i), Canvas.MIDDLE, top + 3.6F + i * 4, NOTE, Canvas.SOFT);
            for (int i = 0; i < choices.size(); i++) {
                Choice one = choices.get(i);
                float y = top + head + i * ROW;
                boolean lit = c.lit(c.spot(x, y, wide, ROW, one.action));
                if (lit) c.part(x, top, wide, high, 7, x, y, x + wide, y + ROW, Canvas.GRAY);
                if (y > top) c.rect(x, y - 0.12F, wide, 0.24F, Canvas.LINE);
                c.centered(c.fit(one.text, 0.5F, wide - 6), Canvas.MIDDLE, y + ROW / 2 - 1.75F, 0.5F, one.color);
            }
            float y = top + high + 3;
            boolean lit = c.lit(c.spot(x, y, wide, ROW, cancel));
            c.glass(x, y, wide, ROW, ROW / 2, lit ? Canvas.GRAY : Canvas.sheet());
            c.boldCentered(Canvas.say("cancel"), Canvas.MIDDLE, y + ROW / 2 - 1.75F, 0.5F, Canvas.BLUE);
        }));
        if (part < 0.98F) c.cover();
    }
}
