package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;

/**
 * Makes one picture of the map: every block with its own texture and the light on it. There are no lines between them, not even where one stands higher than
 * the next, as the soft shadow there says that already. Takes along what it needs from the piece, as that can change while this is at work in the background.
 */
final class Painter {
    /** How bright a corner is with none, one, two, or three blocks around it. */
    private static final float[] DEEP = {1, 0.86F, 0.74F, 0.63F};
    /** A little stronger than the blocks are, like the paint on a model. */
    private static final float STRONG = 1.22F;
    private final Looks looks;
    private final Coast coast;
    private final Face[] faces;
    private final int left, top, size, wide, pixels, across;
    /** One more place on each side, as the water goes on there. */
    private final short[] shown;
    private final byte[] kinds, corners;

    final NativeImage day;
    @Nullable NativeImage glow;

    /**
     * @param left where it starts in the piece, and how many places each side of it has
     * @param wide how many pixels each side of the picture has
     */
    Painter(Atlas atlas, Atlas.Region region, Coast coast, int left, int top, int size, int wide) {
        looks = atlas.blocks;
        faces = region.faces;
        this.coast = coast;
        this.left = left;
        this.top = top;
        this.size = size;
        this.wide = wide;
        pixels = wide / size;
        across = size + 2;
        shown = new short[across * across];
        kinds = new byte[across * across];
        corners = new byte[across * across];
        for (int v = -1; v <= size; v++) {
            for (int x = -1; x <= size; x++) {
                int px = left + x, pv = top + v, to = (v + 1) * across + x + 1;
                Atlas.Region of = (px | pv) >= 0 && px < Atlas.SIZE && pv < Atlas.SIZE ? region : atlas.beside(region, px, pv);
                if (of == null) continue;
                int at = (pv & Atlas.SIZE - 1) * Atlas.SIZE + (px & Atlas.SIZE - 1);
                shown[to] = of.looks[at];
                kinds[to] = of.kinds[at];
                corners[to] = of.corners[at];
            }
        }
        day = new NativeImage(wide, wide, false);
    }

    void paint() {
        coast.find();
        boolean inside = coast.inside(left, top, size);
        for (int v = 0; v < size; v++) for (int x = 0; x < size; x++) place(x, v, inside);
    }

    private void place(int x, int v, boolean inside) {
        int at = (v + 1) * across + x + 1, kind = kinds[at], startX = x * pixels, startV = v * pixels;
        if ((kind & Atlas.KNOWN) == 0) {
            // The color of the paper below, so nothing dark comes in when it's made smaller.
            day.fillRect(startX, startV, pixels, pixels, 0x00FFFFFF);
            return;
        }
        Face face = faces[shown[at] & 0xFFFF];
        int level = pixels >= 16 ? 0 : pixels == 8 ? 1 : pixels == 4 ? 2 : 3, own = Looks.FINE >> level;
        int[] picture = looks.picture(face)[level];
        float light = face.plain() != null && (kind & Atlas.SIDE) != 0 ? 0.8F : 1.06F, red = light * 1.02F, blue = light * 0.98F;
        if ((kind & Atlas.SHADOW) != 0) {
            // Only the sky's own light gets there.
            red *= 0.58F;
            light *= 0.66F;
            blue *= 0.8F;
        }
        int deep = corners[at];
        float a = DEEP[deep & 3], b = DEEP[deep >> 2 & 3], c = DEEP[deep >> 4 & 3], d = DEEP[deep >> 6 & 3];
        boolean even = (deep & 255) == 0;
        int lit = kind >> 4 & 15;
        if (lit > 1 && glow == null) glow = new NativeImage(wide, wide, true);
        float shines = lit / 15F;
        for (int j = 0; j < pixels; j++) {
            float py = (j + 0.5F) / pixels;
            for (int i = 0; i < pixels; i++) {
                float there = inside ? 1 : coast.there(left + x + (i + 0.5F) / pixels, top + v + py);
                int color = picture[j * own / pixels * own + i * own / pixels], land = 0xFFFFFF;
                if (there > 0) {
                    float much = 1;
                    if (!even) {
                        float px = (i + 0.5F) / pixels, first = a + (b - a) * px, second = c + (d - c) * px;
                        much = first + (second - first) * py;
                    }
                    float gray = ((color >> 16 & 255) * 0.3F + (color >> 8 & 255) * 0.59F + (color & 255) * 0.11F) * (1 - STRONG);
                    land = part(color >> 16, gray, red * much) << 16 | part(color >> 8, gray, light * much) << 8 | part(color, gray, blue * much);
                    if (lit > 1) glow.setColorArgb(startX + i, startV + j, Math.round(255 * shines * (0.35F + 0.65F * shines) * there) << 24
                        | part(color >> 16, 0, 1.12F / STRONG) << 16 | part(color >> 8, 0, 0.98F / STRONG) << 8 | part(color, 0, 0.72F / STRONG));
                }
                day.setColorArgb(startX + i, startV + j, Math.round(255 * there) << 24 | land);
            }
        }
    }

    private static int part(int color, float gray, float light) {
        return Math.clamp(Math.round(((color & 255) * STRONG + gray) * light), 0, 255);
    }
}
