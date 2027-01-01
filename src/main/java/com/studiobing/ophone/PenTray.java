package com.studiobing.ophone;

/** The pens at the bottom of a board, with the one that's used farther out than the others. Pressing that one again shows how thick it can be. */
final class PenTray {
    enum Tool {PEN, MARKER, ERASER, HAND}

    private static final float[][] WIDTHS = {{0.35F, 0.6F, 1, 1.7F, 2.8F}, {2.5F, 4, 6, 8.5F, 12}, {2, 4, 7, 11, 16}};
    private static final float HIGH = 17, ABOVE = 3;

    Tool tool = Tool.PEN;
    private final int[] thick = {1, 2, 2}, colors = {0, 0xFFFFCC00};
    private final float[] out = new float[4];
    /** What's open above it: how thick, or which color. */
    private boolean widths, palette;
    private final Bloom lines = new Bloom(), paints = new Bloom();

    static float top() {
        return Canvas.END - HIGH - 2;
    }

    boolean isOpen() {
        return widths || palette;
    }

    boolean close() {
        boolean was = isOpen();
        widths = palette = false;
        return was;
    }

    int color() {
        return tool == Tool.MARKER ? colors[1] : colors[0];
    }

    /** On the glass, however large the board is. The eraser is this wide across. */
    float wide() {
        return tool == Tool.HAND ? 1 : WIDTHS[tool.ordinal()][thick[tool.ordinal()]];
    }

    private void take(Tool one) {
        palette = false;
        widths = tool == one && one != Tool.HAND && !widths;
        tool = one;
    }

    void draw(Canvas c, float seconds) {
        float wide = Math.min(Canvas.WIDTH - 8, 76), x = Canvas.MIDDLE - wide / 2, y = top(), step = (wide - 20) / 4, from = x + 5;
        c.spot(x, y, wide, HIGH, () -> {
        });
        c.glass(x, y, wide, HIGH, 7.5F, Canvas.bar(false));
        for (Tool one : Tool.values()) {
            int i = one.ordinal();
            out[i] = Phone.toward(out[i], one == tool ? 1 : 0, seconds * 14);
            float middle = from + step * (i + 0.5F);
            boolean lit = c.lit(c.spot(middle - step / 2, y, step, HIGH, () -> take(one)));
            if (one == Tool.HAND) {
                if (one == tool || lit) c.disc(middle, y + HIGH / 2, 4.6F, one == tool ? BoardDesk.tint() : Canvas.isDark() ? 0x30FFFFFF : 0x18000000);
                c.mark(Canvas.Mark.HAND, middle - 2.9F, y + HIGH / 2 - 2.9F, 5.8F, one == tool ? Canvas.WHITE : Canvas.INK);
                continue;
            }
            // Everything below the edge of the tray is still in it.
            c.clip(y - 2, y + HIGH - 0.4F);
            pen(c, one, middle, y + 5.6F - 3 * out[i] - (lit && one != tool ? 0.8F : 0), y + HIGH + 4);
            c.clip();
        }
        float ball = x + wide - 9, middle = y + HIGH / 2;
        boolean can = tool == Tool.PEN || tool == Tool.MARKER, lit = can && c.lit(c.spot(ball - 6, y, 12, HIGH, () -> {
            widths = false;
            palette = !palette;
        }));
        // All colors in a circle around the one that's used.
        int[] all = {0xFFFF453A, 0xFFFFD60A, 0xFF30D158, 0xFF32ADE6, 0xFFAF52DE, 0xFFFF453A};
        if (can) for (int i = 0; i < 5; i++) c.arc(ball, middle, lit ? 4.7F : 4.4F, 1.1F, i / 5F, (i + 1) / 5F, all[i], all[i + 1]);
        if (can) c.disc(ball, middle, 2.9F, BoardArt.color(color()));
        if (!can) close(tool == Tool.HAND);
        if (paints.go(palette)) BoardDesk.palette(c, paints, Bloom.Plate.disc(ball, middle, 9.4F), BoardDesk.INKS, color(), ball, y - ABOVE, true, color -> {
            colors[tool == Tool.MARKER ? 1 : 0] = color;
            palette = false;
        });
        if (lines.go(widths)) widths(c, from + step * (tool.ordinal() + 0.5F), y - ABOVE);
    }

    private void close(boolean both) {
        palette = false;
        if (both) widths = false;
    }

    private void widths(Canvas c, float middle, float bottom) {
        float[] all = WIDTHS[tool.ordinal()];
        float one = 9.5F, high = 10, wide = all.length * one + 3, x = Within.of(middle - wide / 2, Canvas.X + 3, Canvas.RIGHT - 3 - wide), y = bottom - high;
        lines.draw(c, Bloom.Plate.disc(middle, top() + HIGH / 2, 7), new Bloom.Plate(x, y, wide, high, high / 2), Canvas.sheet(), true, null, on -> lines(on, all, x, y, one, high));
    }

    private void lines(Canvas c, float[] all, float x, float y, float one, float high) {
        for (int i = 0; i < all.length; i++) {
            int which = i;
            float at = x + 1.5F + one * (i + 0.5F), size = tool == Tool.PEN ? 0.8F + i * 0.95F : 1.6F + i * 1.1F;
            boolean on = thick[tool.ordinal()] == i, lit = c.lit(c.spot(at - one / 2, y, one, high, () -> {
                thick[tool.ordinal()] = which;
                widths = false;
            }));
            if (on || lit) c.disc(at, y + high / 2, 4.2F, on ? BoardDesk.tint() : Canvas.isDark() ? 0x30FFFFFF : 0x18000000);
            c.disc(at, y + high / 2, size / 2, on ? Canvas.WHITE : Canvas.INK);
        }
    }

    /** From its tip down to where it's gone behind the edge. */
    private void pen(Canvas c, Tool one, float middle, float top, float bottom) {
        int color = one == Tool.ERASER ? 0 : BoardArt.color(colors[one == Tool.MARKER ? 1 : 0]), light = 0xFFF4F4F7, shade = 0xFFC9C9D0;
        float half = 3.1F;
        switch (one) {
            case PEN -> {
                float neck = top + 5;
                c.shape(new float[]{middle - 0.5F, middle + 0.5F, middle + half, middle - half}, new float[]{top + 0.8F, top + 0.8F, neck, neck}, 0xFF9A9AA2, 0xFF6E6E76);
                c.shape(new float[]{middle - 0.35F, middle + 0.35F, middle + 0.95F, middle - 0.95F}, new float[]{top, top, top + 1.7F, top + 1.7F}, color == Canvas.WHITE ? light : color);
                c.across(middle - half, neck, 2 * half, bottom - neck, 0, 0xFF48484E, 0xFF1D1D20);
                c.rect(middle - half, neck + 1.6F, 2 * half, 1.7F, color == Canvas.BLACK ? 0xFF000000 : color);
            }
            case MARKER -> {
                float neck = top + 4.4F;
                c.shape(new float[]{middle - 1.1F, middle + 1.1F, middle + 1.3F, middle - 1.3F}, new float[]{top + 1.1F, top, top + 2.8F, top + 2.8F}, color);
                c.shape(new float[]{middle - 1.8F, middle + 1.8F, middle + half, middle - half}, new float[]{top + 2.6F, top + 2.6F, neck, neck}, 0xFFE6E6EA, shade);
                c.across(middle - half, neck, 2 * half, bottom - neck, 0, light, shade);
                c.rect(middle - half, neck + 2, 2 * half, 2, color);
            }
            default -> {
                float neck = top + 4.6F;
                c.fade(middle - 2.7F, top + 0.4F, 5.4F, 7, 2, 0xFFFFB3BE, 0xFFF08A9B);
                c.across(middle - half, neck, 2 * half, bottom - neck, 0, light, shade);
                c.rect(middle - half, neck + 1, 2 * half, 0.5F, 0x30000000);
                c.rect(middle - half, neck + 2.1F, 2 * half, 0.5F, 0x30000000);
            }
        }
    }
}
