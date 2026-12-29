package com.studiobing.ophone;

/**
 * The top of a page like in the iPhone's own apps: buttons of glass, and the large title below them. It goes up with what's below it, and comes back
 * small between the buttons.
 */
final class Head {
    /** Where the buttons end, where the large title is, and what comes after it. */
    static final float UNDER = Canvas.TOP + 11.4F, TITLE = Canvas.TOP + 13.2F, LIST = Canvas.TOP + 23.5F;

    private Head() {
    }

    /** Part of the list, so it's drawn with it. */
    static void large(Canvas c, String text, float scrolled) {
        float size = Math.min(0.8F, (Canvas.WIDTH - 8) / c.boldWidth(text));
        c.bold(text, Canvas.X + 4, TITLE - scrolled + (0.8F - size) * 3.5F, size, Canvas.INK);
    }

    /** What's under the buttons fades out there, so it's drawn after the list and before them. */
    static void over(Canvas c, String text, float scrolled, int ground) {
        over(c, Canvas.Y, ground);
        float part = Math.clamp((scrolled - 6.5F) / 3, 0, 1), size = 0.5F;
        if (part > 0.02F) c.boldCentered(c.boldFit(text, size, 36), Canvas.MIDDLE, Pieces.LINE - 3.5F * size, size, Canvas.mix(Canvas.INK & 0xFFFFFF, Canvas.INK, part));
    }

    static void over(Canvas c, float from, int ground) {
        c.rect(Canvas.X, from, Canvas.WIDTH, UNDER - 5 - from, ground);
        c.fade(Canvas.X, UNDER - 5.1F, Canvas.WIDTH, 8, 0, ground, Canvas.mix(ground, ground & 0xFFFFFF, 0.25F), ground & 0xFFFFFF);
    }

    /** The same at the bottom, for what's under a bar that floats there. */
    static void below(Canvas c, float from, int ground) {
        c.fade(Canvas.X, from, Canvas.WIDTH, Canvas.BOTTOM - from, 0, ground & 0xFFFFFF, Canvas.mix(ground, ground & 0xFFFFFF, 0.3F), ground, ground);
    }
}
