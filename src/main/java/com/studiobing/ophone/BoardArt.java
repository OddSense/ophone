package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws what's on a board. That's never right on the glass but on an {@link Easel}, which only has to happen again once something has changed. So a long
 * drawing costs nothing while somebody just looks at it, everything ends exactly at the edge, and small previews and pictures to share are the same thing.
 */
final class BoardArt {
    /** The size of the picture is what cuts things off, so nothing else has to. */
    private static final Paint.Room ALL = new Paint.Room(-1e6F, -1e6F, 1e6F, 1e6F);
    /** From one dot to the next, in a board's own pixels. */
    static final float GRID = 5;
    static final int INK_LIGHT = 0xFF000000, INK_DARK = 0xFFFFFFFF;

    private final Photos photos;
    private final Boards boards;
    /** For how long a photo that isn't there yet is worth drawing everything again. */
    private static final int PATIENCE = 8000;
    private final Map<String, Long> asked = new HashMap<>();
    /** Whether a picture on it wasn't there yet, so it has to be drawn again. */
    boolean waits;

    BoardArt(Photos photos, Boards boards) {
        this.photos = photos;
        this.boards = boards;
    }

    /** How a board is looked at: what's at the top left, and how large everything is. */
    record View(float x, float y, float zoom) {
        float glassX(float boardX) {
            return Canvas.X + (boardX - x) * zoom;
        }

        float glassY(float boardY) {
            return Canvas.Y + (boardY - y) * zoom;
        }

        float boardX(float glassX) {
            return x + (glassX - Canvas.X) / zoom;
        }

        float boardY(float glassY) {
            return y + (glassY - Canvas.Y) / zoom;
        }

        /** Everything between these places in the middle of something this wide and high. */
        static View around(float[] all, float wide, float high, float margin, float most) {
            float zoom = Within.of(Math.min(wide / (all[2] - all[0] + 2 * margin), high / (all[3] - all[1] + 2 * margin)), 0.002F, most);
            return new View((all[0] + all[2]) / 2 - wide / 2 / zoom, (all[1] + all[3]) / 2 - high / 2 / zoom, zoom);
        }
    }

    static int paper() {
        return Canvas.isDark() ? 0xFF000000 : 0xFFFFFFFF;
    }

    /** 0 is whatever can be read on the paper. */
    static int color(int color) {
        return color != 0 ? color : Canvas.isDark() ? INK_DARK : INK_LIGHT;
    }

    /** @param high how high the picture is, on a glass that's as wide as always
     *  @param grid whether there are dots on the paper */
    void draw(Canvas c, List<Boards.Item> items, View view, float high, boolean grid) {
        waits = false;
        // Without this, whatever touches an edge would be as round as the glass there.
        c.window(-1e6F, 1e6F, 0);
        c.paint.box(Canvas.X, Canvas.Y, Canvas.WIDTH, high, new float[4], ALL, (x, y) -> paper(), null, null);
        if (grid) dots(c, view, high);
        float left = view.x - 2, top = view.y - 2, right = view.x + Canvas.WIDTH / view.zoom + 2, bottom = view.y + high / view.zoom + 2;
        for (Boards.Item item : items) if (item.right() >= left && item.left() <= right && item.bottom() >= top && item.top() <= bottom) item(c, item, view, left, top, right, bottom);
    }

    /** From far away there are only some of them, and the others come in softly on the way closer. */
    private static void dots(Canvas c, View view, float high) {
        float step = GRID * view.zoom;
        int every = 1;
        while (step * every < 3.6F) every *= 2;
        float far = step * every, new_ = every == 1 && far > 7.2F ? 1 : Within.of((far - 3.6F) / 1.8F, 0, 1), from = GRID * every;
        long firstX = (long) Math.floor(view.x / from), firstY = (long) Math.floor(view.y / from);
        int full = Canvas.isDark() ? 0x48 : 0x2C, rgb = Canvas.isDark() ? 0xFFFFFF : 0;
        float size = Math.min(0.5F, 0.34F + 0.06F * view.zoom);
        for (long iy = firstY; view.glassY(iy * from) < Canvas.Y + high + 1; iy++) for (long ix = firstX; view.glassX(ix * from) < Canvas.RIGHT + 1; ix++) {
            int strong = (ix & 1) == 0 && (iy & 1) == 0 ? full : Math.round(full * new_);
            if (strong < 3) continue;
            float x = view.glassX(ix * from), y = view.glassY(iy * from);
            c.paint.box(x - size / 2, y - size / 2, size, size, new float[]{size / 2, size / 2, size / 2, size / 2}, ALL, (px, py) -> strong << 24 | rgb, null, null);
        }
    }

    private void item(Canvas c, Boards.Item item, View view, float left, float top, float right, float bottom) {
        float zoom = view.zoom, x = view.glassX(item.x), y = view.glassY(item.y), wide = item.wide * zoom, high = item.high * zoom;
        switch (item.kind) {
            case NOTE -> {
                // Its lower corners come off the paper a little, so its shadow is there and nowhere else.
                float soft = Math.min(2.6F, 1.5F * zoom);
                for (int i = 5; i > 0; i--) c.box(x + soft * 0.25F - soft * i * 0.1F, y + high * 0.3F, wide - soft * 0.5F + soft * i * 0.2F, high * 0.7F + soft * i * 0.28F, soft * i * 0.3F, 0x0B000000);
                int paper = item.color == 0 ? 0xFFFFD84F : item.color;
                c.fade(x, y, wide, high, 0, Canvas.mix(paper, 0xFFFFFFFF, 0.1F), paper);
                words(c, item, x, y, zoom, 0xFF101010);
            }
            case SHAPE -> {
                if (item.line()) line(c, item, x, y, wide, high, zoom);
                else {
                    float[] at = moved(item.outline(), x, y, zoom);
                    c.paint.mesh(at, item.fill(), ALL, color(item.color));
                    words(c, item, x, y, zoom, Canvas.on(color(item.color)) == Canvas.BLACK ? 0xFF101010 : Canvas.WHITE);
                }
            }
            case TEXT -> words(c, item, x, y, zoom, color(item.color));
            case PHOTO -> {
                Photos.Shown photo = item.photo == null ? null : wide * c.paint.scale() < 150 ? photos.small(boards.photo(item.photo)) : photos.large(boards.photo(item.photo));
                float round = Math.min(1.4F * zoom, Math.min(wide, high) / 4);
                if (photo == null) {
                    // One whose file is gone or broken never comes.
                    waits |= Util.getMeasuringTimeMs() - asked.computeIfAbsent(String.valueOf(item.photo), name -> Util.getMeasuringTimeMs()) < PATIENCE;
                    c.box(x, y, wide, high, round, Canvas.FILL);
                } else PhotosPage.picture(c, photo, x, y, wide, high, round);
            }
            case INK -> {
                float grown = item.grown() * zoom, over = 1 / item.grown();
                for (Ink one : item.ink) {
                    // From far away, nobody can see the difference.
                    float[] way = grown * c.paint.scale() < 2.5F ? one.places() : one.smooth();
                    if (one.right() < (left - item.x) * over || one.left() > (right - item.x) * over || one.bottom() < (top - item.y) * over || one.top() > (bottom - item.y) * over) continue;
                    stroke(c.paint, moved(way, x, y, grown), one.wide * grown, one.marker, one.color, ALL);
                }
            }
        }
    }

    /** The marker is like a real one: what's below it can be seen, and its ends are cut off. */
    static void stroke(Paint paint, float[] at, float wide, boolean marker, int color, Paint.Room room) {
        paint.path(at, wide, false, !marker, room, marker ? color(color) & 0xFFFFFF | 0x70000000 : color(color));
    }

    private static float[] moved(float[] at, float x, float y, float zoom) {
        float[] moved = new float[at.length];
        for (int i = 0; i + 1 < at.length; i += 2) {
            moved[i] = x + at[i] * zoom;
            moved[i + 1] = y + at[i + 1] * zoom;
        }
        return moved;
    }

    private static void line(Canvas c, Boards.Item item, float x, float y, float wide, float high, float zoom) {
        float far = (float) Math.hypot(wide, high), thick = 0.8F * zoom;
        int color = color(item.color);
        if (far < 0.01F) return;
        float dx = wide / far, dy = high / far;
        if (item.form == Form.LINE) {
            c.paint.path(new float[]{x, y, x + wide, y + high}, thick, false, true, ALL, color);
            return;
        }
        float tip = Math.min(3.6F * zoom, far * 0.6F), half = tip * 0.42F, endX = x + wide, endY = y + high, backX = endX - dx * tip, backY = endY - dy * tip;
        c.paint.path(new float[]{x, y, endX - dx * tip * 0.6F, endY - dy * tip * 0.6F}, thick, false, true, ALL, color);
        c.paint.mesh(new float[]{endX, endY, backX - dy * half, backY + dx * half, backX + dy * half, backY - dx * half}, new int[]{0, 1, 2}, ALL, color);
    }

    private static void words(Canvas c, Boards.Item item, float x, float y, float zoom, int color) {
        if (item.text.isEmpty()) return;
        Words words = item.words();
        float size = words.size() * zoom;
        // From far away nobody could read them, and gray lines are just as good.
        if (size * c.paint.scale() * 7 < 2) return;
        for (int i = 0; i < words.rows().size(); i++) {
            String row = words.says(i).stripTrailing();
            float at = y + (words.y() + i * Words.LINE * words.size() + 1.4F * words.size()) * zoom;
            if (!row.isEmpty()) c.paint.text(words.letters().of(row), x + words.left(i) * zoom, at, size, color, ALL);
        }
    }

    // ---------------------------------------------------------------- pictures of all of it

    /** Around everything, or a sheet of paper if there's nothing. */
    static float[] all(Boards.Board board) {
        float[] all = board.bounds();
        return all == null ? new float[]{0, 0, Canvas.WIDTH, Canvas.WIDTH * 0.8F} : all;
    }

    /** All of a board, however large it is. */
    void whole(Easel to, Boards.Board board, float margin, float most) {
        float high = Easel.high(to.width, to.height);
        View view = View.around(all(board), Canvas.WIDTH, high, margin, most);
        to.draw(c -> draw(c, board.items(), view, high, !board.plain));
    }

    /** How large a picture to share has to be: left, wide and high in pixels. */
    static int[] size(Boards.@Nullable Board board, float margin) {
        float[] all = all(board);
        float wide = all[2] - all[0] + 2 * margin, high = all[3] - all[1] + 2 * margin, sharp = Math.min(12, 2400 / Math.max(wide, high));
        // Nobody could see anything on a strip.
        return new int[]{Within.of(Math.round(wide * sharp), 480, 2400), Within.of(Math.round(high * sharp), 480, 2400)};
    }
}
