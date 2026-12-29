package com.studiobing.ophone;

/** What can be stuck onto a message, drawn from a few simple shapes in the colors of an iPhone. */
final class Taps {
    private static final int[] COLORS = {0xFFFF4F7B, 0xFFF7B731, 0xFFF7B731, 0xFF2FAEF5, 0xFFFF8A2B, 0xFF9A6BF2};
    /** A thumb: the hand below is a box, and it can't be one shape because that would have dents. */
    private static final float[] LOWER_X = {-0.22F, -0.04F, 0.17F, 0.14F, -0.2F}, LOWER_Y = {0.02F, -0.24F, -0.2F, 0.16F, 0.2F};
    private static final float[] UPPER_X = {-0.05F, 0.02F, 0.05F, 0.1F, 0.16F, 0.2F, 0.19F, 0.13F}, UPPER_Y = {-0.2F, -0.42F, -0.47F, -0.49F, -0.46F, -0.38F, -0.27F, 0.02F};

    private Taps() {
    }

    static int color(Chats.Tap tap) {
        return COLORS[tap.ordinal()];
    }

    static void draw(Canvas c, Chats.Tap tap, float x, float y, float size, int color) {
        switch (tap) {
            case HEART -> c.mark(Canvas.Mark.HEART, x - size * 0.54F, y - size * 0.52F, size * 1.08F, color);
            case UP -> thumb(c, x, y, size, 1, color);
            case DOWN -> thumb(c, x, y, size, -1, color);
            case HAHA -> {
                float words = size * 0.078F;
                c.boldCentered("HA", x - size * 0.06F, y - size * 0.53F, words, color);
                c.boldCentered("HA", x + size * 0.06F, y - size * 0.02F, words, color);
            }
            case WOW -> c.boldCentered("!!", x, y - size * 0.51F, size * 0.145F, color);
            case WHAT -> c.boldCentered("?", x, y - size * 0.51F, size * 0.145F, color);
        }
    }

    /** @param up 1, or -1 for the other way around */
    private static void thumb(Canvas c, float x, float y, float size, int up, int color) {
        float top = up > 0 ? -0.09F : -0.41F;
        c.box(x - 0.47F * size, y + (up > 0 ? -0.05F : -0.4F) * size, 0.19F * size, 0.45F * size, 0.06F * size, color);
        c.box(x - 0.21F * size, y + top * size, 0.66F * size, 0.5F * size, 0.17F * size, color);
        part(c, LOWER_X, LOWER_Y, x, y, size, up, color);
        part(c, UPPER_X, UPPER_Y, x, y, size, up, color);
    }

    private static void part(Canvas c, float[] fromX, float[] fromY, float x, float y, float size, int up, int color) {
        int count = fromX.length;
        float[] xs = new float[count], ys = new float[count];
        for (int i = 0; i < count; i++) {
            // Upside down, the same corners would go around the other way.
            int at = up > 0 ? i : count - 1 - i;
            xs[i] = x + fromX[at] * size;
            ys[i] = y + fromY[at] * size * up;
        }
        c.shape(xs, ys, color);
    }

    /** One that's on a message, in a small bubble of its own. */
    static void badge(Canvas c, Chats.Tap tap, float x, float y, boolean mine, boolean left) {
        int back = mine ? Canvas.BLUE : Canvas.isDark() ? 0xFF3A3A3E : 0xFFE4E4E8;
        float side = left ? -1 : 1;
        c.disc(x + side * 2.9F, y + 2.7F, 1.35F, Canvas.BACK);
        c.disc(x, y, 3.9F, Canvas.BACK);
        c.disc(x + side * 2.5F, y + 2.3F, 0.95F, back);
        c.disc(x + side * 3.9F, y + 3.9F, 0.45F, back);
        c.disc(x, y, 3.4F, back);
        draw(c, tap, x, y, 3.7F, mine && tap != Chats.Tap.HEART ? Canvas.WHITE : color(tap));
    }
}
