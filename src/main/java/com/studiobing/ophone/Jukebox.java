package com.studiobing.ophone;

import com.studiobing.ophone.Music.Album;
import com.studiobing.ophone.Music.Song;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * What the app with the game's songs is made of: a jukebox out of wood, with discs that stand in slots like in the game's own one, tubes of light, cards with
 * the songs on them, and keys that go down. The colors are its own and never change, as a jukebox doesn't know whether a phone is set to dark.
 */
final class Jukebox {
    static final int CREAM = 0xFFFFF1D8, FADED = 0xB8FFF1D8, LAMP = 0xFF6BF046;
    private static final int[] WOOD = {0xFF7C4C33, 0xFF5C3724, 0xFF3C2417};
    /** A board in front of the rest, the light on its upper edge, and the dark in slots and behind windows. */
    static final int BOARD = 0xFF93603F, EDGE = 0xFFB27A53, LOW = 0xFF2C190F, DARK = 0xFF170C07;
    static final int INK = 0xFF3A2216, PALE = 0xFF8C6B52;
    /** The side of a key that shows while it's up. */
    private static final int SIDE = 0xFFB98E66;
    private static final int WAX = 0xFF5F606B;

    private Jukebox() {
    }

    /** Fills the glass. */
    static void wood(Canvas c) {
        c.ground = WOOD[1];
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, WOOD);
    }

    /** What color the wood has at a height. */
    private static int at(float y) {
        float part = (y - Canvas.Y) / Canvas.HEIGHT * (WOOD.length - 1);
        int from = Math.min((int) part, WOOD.length - 2);
        return Canvas.mix(WOOD[from], WOOD[from + 1], part - from);
    }

    /** Only the part of it between two heights, on a page with more of the same next to it. */
    static void wood(Canvas c, float from, float to) {
        c.ground = WOOD[1];
        float middle = Canvas.Y + Canvas.HEIGHT / 2F;
        c.fade(Canvas.X, from, Canvas.WIDTH + 1, middle + 1 - from, 0, at(from), at(middle + 1));
        c.fade(Canvas.X, middle, Canvas.WIDTH + 1, to - middle, 0, at(middle), at(to));
    }

    /** A list goes away under what's above it. */
    static void under(Canvas c, float y, float high, float more) {
        c.fade(Canvas.X, y, Canvas.WIDTH + more, high, 0, at(y), at(y) & 0xFFFFFF);
    }

    /** From one side of the glass to the other. @param more where it goes on next to the page, it's this much longer, so it has no soft edge there */
    static void board(Canvas c, float y, float high, int color, float more) {
        c.rect(Canvas.X, y, Canvas.WIDTH + more, high, color);
        c.rect(Canvas.X, y, Canvas.WIDTH + more, 0.5F, Canvas.mix(color, EDGE, 0.75F));
        c.fade(Canvas.X, y + high, Canvas.WIDTH + more, 2.4F, 0, 0x4D000000, 0x00000000);
    }

    // ---------------------------------------------------------------- discs

    /**
     * What a disc looks like.
     *
     * @param cover  the picture in its middle, or null for one of the game's own discs
     * @param wax    what it's made of
     * @param first  the color in its middle, which takes turns with {@code second}
     * @param pieces how many pieces those are
     */
    record Vinyl(@Nullable String cover, int wax, int first, int second, int pieces) {
        Vinyl(int first, int second, int pieces) {
            this(null, WAX, first, second, pieces);
        }

        /** The color of the light around it: strong and bright, whatever it's from. */
        int light() {
            return bright(first);
        }
    }

    /** As they are in the game, by their colors there. */
    private static final Map<String, Vinyl> DISCS = Map.ofEntries(
        Map.entry("13", new Vinyl(0xFFFFD800, 0xFFFFFFFF, 2)), Map.entry("cat", new Vinyl(0xFF4CFF00, 0xFF2FB400, 4)), Map.entry("blocks", new Vinyl(0xFFE2543B, 0xFFF07A5C, 4)),
        Map.entry("chirp", new Vinyl(0xFFFF1A1D, 0xFFA00003, 4)), Map.entry("far", new Vinyl(0xFFB6FF00, 0xFF00E082, 4)), Map.entry("mall", new Vinyl(0xFF9A75FF, 0xFF5A1BFF, 4)),
        Map.entry("mellohi", new Vinyl(0xFFB200FF, 0xFFFFFFFF, 4)), Map.entry("stal", new Vinyl(0xFF0C0C0E, 0xFF26262A, 4)), Map.entry("strad", new Vinyl(0xFFFFFFFF, 0xFFE2E2E6, 4)),
        Map.entry("ward", new Vinyl(0xFF8EC600, 0xFF006B57, 2)), Map.entry("11", new Vinyl(0xFF5A5A60, 0xFF3A3A40, 2)), Map.entry("wait", new Vinyl(0xFF81A9E2, 0xFF4874B3, 4)),
        Map.entry("otherside", new Vinyl(0xFF31A2F2, 0xFF5FC546, 2)), Map.entry("5", new Vinyl(null, 0xFF4D6C78, 0xFF29DFEB, 0xFF05625D, 4)),
        Map.entry("pigstep", new Vinyl(null, 0xFFB45252, 0xFFFDF55F, 0xFFF9B122, 4)), Map.entry("relic", new Vinyl(null, 0xFFB0694F, 0xFF88E6FF, 0xFF31AEFE, 4)),
        Map.entry("creator", new Vinyl(null, 0xFF7ED9B0, 0xFFF6C86D, 0xFFFFDD99, 4)), Map.entry("creator_music_box", new Vinyl(null, 0xFFEE8C6A, 0xFFF6C86D, 0xFFFFF7D2, 4)),
        Map.entry("precipice", new Vinyl(null, 0xFFA3A59F, 0xFFCE8D83, 0xFF6EC59F, 2)), Map.entry("lava_chicken", new Vinyl(0xFFDE1D1D, 0xFFFFFFF9, 2)),
        Map.entry("tears", new Vinyl(null, 0xFFFFFFFF, 0xFF9FC3C3, 0xFFB5DBDB, 4)));

    /** The one on the app's icon. */
    static Vinyl green() {
        return DISCS.get("cat");
    }

    static Vinyl of(Album album) {
        return new Vinyl(album.cover(), WAX, album.above(), album.below(), 0);
    }

    static Vinyl of(Song song) {
        Vinyl own = song.path().startsWith("records/") ? DISCS.get(song.path().substring(8)) : null;
        return own == null ? of(song.album()) : own;
    }

    /** The same color as a light. Something gray is a warm white one. */
    static int bright(int color) {
        float[] parts = java.awt.Color.RGBtoHSB(color >> 16 & 255, color >> 8 & 255, color & 255, null);
        return parts[1] < 0.09F ? 0xFFFFE9C4 : java.awt.Color.HSBtoRGB(parts[0], Math.clamp(parts[1], 0.55F, 0.86F), 1);
    }

    /** @param turn how far around it is, in whole turns */
    static void disc(Canvas c, Vinyl look, float x, float y, float radius, float turn) {
        c.art("disc", x - radius, y - radius, radius * 2, radius * 2, radius, look.wax);
        float label = radius * (look.cover == null ? 0.42F : 0.52F);
        if (look.cover != null) c.turned(look.cover, x, y, label, turn);
        else {
            c.disc(x, y, label, look.first);
            int steps = Math.max(3, 24 / look.pieces);
            float[] xs = new float[steps + 2], ys = new float[steps + 2];
            for (int piece = 0; piece < look.pieces; piece += 2) {
                xs[0] = x;
                ys[0] = y;
                for (int i = 0; i <= steps; i++) {
                    double at = Math.PI * 2 * (turn + (piece + (double) i / steps) / look.pieces);
                    xs[i + 1] = x + (float) Math.sin(at) * label;
                    ys[i + 1] = y - (float) Math.cos(at) * label;
                }
                c.shape(xs, ys, look.second);
            }
        }
        c.disc(x, y, Math.max(0.35F, radius * 0.085F), DARK);
    }

    /** Where a disc goes in, on the upper edge of a board. */
    static void slot(Canvas c, float middle, float y, float wide) {
        c.box(middle - wide / 2, y - 0.7F, wide, 1.7F, 0.85F, DARK);
    }

    // ---------------------------------------------------------------- light

    /** Around a window, whose glass is dark. @param power from 0, when it's off, to 1 */
    static void window(Canvas c, float x, float y, float width, float height, float round, int light, float power) {
        halo(x, y, width, height, round, light, power, (a, b, w, h, r, color) -> c.box(a, b, w, h, r, color));
        c.fade(x, y, width, height, round, 0xFF2A170E, DARK);
    }

    /** The same with a round top, as the large one on a jukebox. */
    static void arch(Canvas c, float x, float y, float width, float height, int light, float power) {
        halo(x, y, width, height, width / 2, light, power, (a, b, w, h, r, color) -> c.arch(a, b, w, h, color, color));
        c.arch(x, y, width, height, 0xFF2A170E, DARK);
    }

    private interface Shape {
        void draw(float x, float y, float width, float height, float round, int color);
    }

    private static void halo(float x, float y, float width, float height, float round, int light, float power, Shape shape) {
        shine(5.2F, light, power, (far, color) -> around(x, y, width, height, round, 2 + far, color, shape));
        around(x, y, width, height, round, 2.2F, LOW, shape);
        around(x, y, width, height, round, 1.6F, Canvas.mix(Canvas.mix(light, LOW, 0.62F), light, power), shape);
        around(x, y, width, height, round, 0.45F, LOW, shape);
    }

    /** Light that gets weaker further out, in steps that are too small to see. */
    private static void shine(float far, int light, float power, java.util.function.BiConsumer<Float, Integer> draw) {
        int steps = 16, strong = Math.round(9 * power);
        if (strong > 0) for (int i = steps; i > 0; i--) draw.accept(far * (float) Math.pow((double) i / steps, 1.5), strong << 24 | light & 0xFFFFFF);
    }

    private static void around(float x, float y, float width, float height, float round, float far, int color, Shape shape) {
        shape.draw(x - far, y - far, width + 2 * far, height + 2 * far, round + far, color);
    }

    /** A thin one that lies there on its own. */
    static void tube(Canvas c, float x, float y, float wide, int light) {
        if (wide < 2) return;
        shine(3.2F, light, 0.8F, (far, color) -> c.box(x - far, y - 0.5F - far, wide + 2 * far, 1 + 2 * far, 0.5F + far, color));
        c.box(x, y - 0.5F, wide, 1, 0.5F, light);
    }

    /** How much of something there is, as light in a groove. */
    static void groove(Canvas c, float x, float y, float wide, float part, int light, boolean held) {
        // There's always a little of it, so one sees what to pull.
        float high = held ? 2.8F : 1.9F, full = high + (wide - high) * Math.clamp(part, 0, 1);
        c.box(x, y - high / 2, wide, high, high / 2, DARK);
        shine(2.2F, light, 0.8F, (far, color) -> c.box(x - far, y - high / 2 - far, full + 2 * far, high + 2 * far, high / 2 + far, color));
        c.box(x, y - high / 2, full, high, high / 2, light);
    }

    /** The slats of a loudspeaker, of which as many are lit as it's loud. */
    static void grille(Canvas c, float x, float y, float wide, float high, float part, int light) {
        int count = Math.round(wide / 2.6F);
        float step = (wide - 1.3F) / (count - 1);
        for (int i = 0; i < count; i++) {
            boolean on = (i + 0.5F) / count < part;
            if (on) c.box(x + i * step - 0.5F, y - high / 2 - 0.5F, 2.3F, high + 1, 1.15F, 0x26000000 | light & 0xFFFFFF);
            c.box(x + i * step, y - high / 2, 1.3F, high, 0.65F, on ? light : DARK);
        }
    }

    /** Notes that come out of a round window while it plays, in the colors they have in the game. */
    static void notes(Canvas c, float middle, float wide, float from, float to, float power) {
        if (power < 0.02F) return;
        double time = Util.getMeasuringTimeMs() / 1000.0;
        int count = 4;
        for (int i = 0; i < count; i++) {
            double at = time / 3.4 + (double) i / count;
            long which = (long) Math.floor(at) * count + i;
            float part = (float) (at - Math.floor(at)), some = (which * 7919 % 97 + 97) % 97 / 97F;
            float size = 5 + 2 * some, y = from + (to - from) * part, far = wide * (0.22F + 0.2F * some) + (float) Math.sin(part * 9 + some * 6) * 1.4F;
            // The window gets narrower at its top.
            float round = wide / 2 - size * 0.75F, above = Math.max(0, to - 7 + wide / 2 - y);
            float x = middle + ((which & 1) == 0 ? -1 : 1) * Math.min(far, (float) Math.sqrt(Math.max(0, round * round - above * above)));
            float seen = Math.clamp(Math.min(part * 6, (1 - part) * 3), 0, 1) * power;
            int color = 0;
            for (int j = 0; j < 3; j++) color = color << 8 | Math.round(255 * Math.clamp((float) Math.sin((some + j / 3F) * Math.PI * 2) * 0.65F + 0.35F, 0, 1));
            c.mark(Canvas.Mark.NOTE, x - size / 2, y - size / 2, size, Math.round(255 * seen) << 24 | Canvas.mix(color, 0xFFFFFF, 0.22F) & 0xFFFFFF);
        }
    }

    // ---------------------------------------------------------------- cards and keys

    static void card(Canvas c, float x, float y, float width, float height, boolean lit) {
        c.box(x, y + 0.5F, width, height, 1.7F, 0x40000000);
        c.box(x, y, width, height, 1.7F, lit ? 0xFFFFF9EC : 0xFFF9E8CB);
    }

    /** The letter of a disc and the number of a song on it, which is what one picks on a jukebox. */
    static void code(Canvas c, String code, float x, float y, float width, float height, int color) {
        c.box(x, y, width, height, 1.1F, color);
        float size = Math.min(0.42F, (width - 1.6F) / Math.max(1, c.boldWidth(code)));
        c.boldCentered(code, x + width / 2, y + (height - 7 * size) / 2, size, CREAM);
    }

    /** Dark enough for the letters on it, and still the color of the disc. */
    static int tab(Album album) {
        return Canvas.mix(bright(album.above()), DARK, 0.55F) | 0xFF000000;
    }

    /** A round key with a symbol. It goes down under the finger. */
    static void push(Canvas c, Canvas.Mark mark, float x, float y, float radius, Runnable action) {
        boolean lit = c.lit(c.spot(x - radius - 1, y - radius - 1, 2 * radius + 2, 2 * radius + 2, action));
        float down = lit ? radius * 0.1F : 0, deep = radius * 0.17F;
        c.disc(x, y + deep * 1.7F, radius, 0x47000000);
        c.disc(x, y + deep, radius, SIDE);
        c.disc(x, y + down, radius, CREAM);
        c.mark(mark, x - radius * 0.56F, y - radius * 0.56F + down, radius * 1.12F, INK);
    }

    /** A square one, which stays down and has a light in it while it's on. Whatever is on it moves with it. */
    static void key(Canvas c, float x, float y, float width, float height, boolean on, Runnable action, Face face) {
        boolean lit = c.lit(c.spot(x - 0.8F, y - 0.8F, width + 1.6F, height + 1.6F, action));
        float deep = 1.1F, down = on ? deep : lit ? 0.5F : 0;
        if (on) shine(3.4F, LAMP, 0.9F, (far, color) -> c.box(x - far, y + deep - far, width + 2 * far, height - deep + 2 * far, 2.2F + far, color));
        else c.box(x, y + deep + 0.6F, width, height - deep, 2.2F, 0x47000000);
        if (!on) c.box(x, y + deep, width, height - deep, 2.2F, SIDE);
        c.box(x, y + down, width, height - deep, 2.2F, on ? LAMP : CREAM);
        face.draw(x, y + down, height - deep);
    }

    interface Face {
        void draw(float x, float y, float high);
    }
}
