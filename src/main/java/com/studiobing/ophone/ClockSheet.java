package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * Font &amp; Color: a piece of glass below the lock screen, with everything about its time. Nothing on it is only a choice that's applied later: whatever the
 * finger does is what the time up there looks like in that moment. Its two rows go on beyond the right edge, and its sliders work wherever they're touched.
 */
final class ClockSheet {
    /** Where it starts, how far it's from the sides of the glass, and how wide it is at most. */
    static final float TOP = Canvas.Y + 81.08F;
    private static final float SIDE = 1.45F, WIDEST = 104;
    private static final float TITLE = TOP + 6.6F, FONTS = TOP + 18.7F, THICK = TOP + 29.9F, LINE = TOP + 36.9F, COLORS = TOP + 44.9F, TONE = TOP + 55.7F, STYLE = TOP + 63.1F;
    private static final float FONT = 17.04F, COLOR = 10.2F, TRACK = 5.65F, GRID = TOP + 12.4F, CELL = 5.2F;
    private static final int SOFT = 0x40FFFFFF;
    /** White comes first, and the rest are the ones that can be read on most wallpapers. The very last one is for any other. */
    static final int[] ALL = {0xFFFFFFFF, 0xFFA3E2FA, 0xFFB9CEFA, 0xFFD9CBFA, 0xFFD89AF8, 0xFFE9ADC4, 0xFFFFB4A6, 0xFFFFCF9E, 0xFFFFE58F, 0xFFD3EDA0, 0xFFA9E5C4, 0xFF9AA0AA, 0xFF1C1C1E};
    /** What the twelve columns of the large choice are, from blue to green. */
    private static final int[] HUES = {196, 219, 253, 285, 338, 6, 20, 38, 46, 56, 68, 96};

    private enum Grip {
        NONE, FONTS, THICK, COLORS, TONE, GRID, HIGH
    }

    private final Phone phone;
    private final Page.Scroll fonts = new Page.Scroll(), colors = new Page.Scroll();
    private Grip grip = Grip.NONE;
    /** The row that still goes on by itself. */
    private Page.@Nullable Scroll glides;
    /** Where the row was when the finger came down, or how high the time was, and how fast a row goes on without the finger. */
    private float from, speed;
    /** Where the soft frames are on their way to the chosen one, and how large the white handle is that's being held. */
    private float font = -1, style = -1, held;
    private final Vector2f press = new Vector2f();
    private boolean any, numbers;
    private float anyPart;
    private final Bloom menu = new Bloom();

    ClockSheet(Phone phone) {
        this.phone = phone;
    }

    private Dial dial() {
        return phone.look().dial;
    }

    /** Everything's where it usually is when somebody opens it again. */
    void rest() {
        let(0);
        any = numbers = false;
        anyPart = 0;
        menu.hide();
        font = style = -1;
        glides = null;
    }

    /** One step back, or false if there's none. */
    boolean back() {
        if (!numbers && !any) return false;
        if (numbers) numbers = false;
        else any = false;
        return true;
    }

    // ---------------------------------------------------------------- where things are

    private static float wide() {
        return Math.min(Canvas.WIDTH, WIDEST);
    }

    /** The left side of the glass that's in use, which is in the middle of a wide one. */
    private static float left() {
        return Canvas.MIDDLE - wide() / 2;
    }

    private static float trackFrom() {
        return left() + 7.1F;
    }

    private static float trackTo() {
        return left() + wide() - 7.1F;
    }

    private static float gridFrom() {
        return Canvas.MIDDLE - HUES.length * CELL / 2;
    }

    private List<Figures.Cut> cuts() {
        return Arrays.stream(Figures.Cut.values()).filter(dial().script::has).toList();
    }

    private float fontAt(int i) {
        return left() + 14.34F + i * FONT - fonts.at;
    }

    private float colorAt(int i) {
        return left() + 10.5F + i * COLOR - colors.at;
    }

    // ---------------------------------------------------------------- the finger

    /** It has just come down, and nobody knows yet whether it goes somewhere. */
    void down(Vector2f at) {
        press.set(at);
    }

    /** @param frame how far down the frame of the time ends. @return whether what it does is about something on here */
    boolean drag(Vector2f start, Vector2f now, float frame) {
        float right = now.x - start.x, down = now.y - start.y;
        if (grip == Grip.NONE) {
            if (now.distance(start) < 0.6F) return true;
            grip = grabs(start, Math.abs(right) >= Math.abs(down), frame);
            from = grip == Grip.FONTS ? fonts.at : grip == Grip.COLORS ? colors.at : dial().high;
            glides = null;
        }
        switch (grip) {
            case NONE -> {
                return false;
            }
            case FONTS, COLORS -> {
                Page.Scroll row = grip == Grip.FONTS ? fonts : colors;
                row.at = Within.of(from - right, 0, row.most);
            }
            case THICK, TONE -> slide(now.x);
            case GRID -> pick(now.x, now.y);
            case HIGH -> {
                TimeGlass.moving = true;
                dial().high = Within.of(from + down / TimeGlass.HIGH, 1, Dial.HIGHEST);
            }
        }
        return true;
    }

    private Grip grabs(Vector2f at, boolean across, float frame) {
        if (numbers) return Grip.NONE;
        if (at.y < TOP) return dial().stretches() && at.x > Canvas.RIGHT - 13 && Math.abs(at.y - frame) < 6 ? Grip.HIGH : Grip.NONE;
        if (any) return at.y > GRID - 1 && at.y < GRID + 10 * CELL + 1 && Math.abs(at.x - Canvas.MIDDLE) < HUES.length * CELL / 2 + 1 ? Grip.GRID : Grip.NONE;
        if (Math.abs(at.y - THICK) < 4) return Grip.THICK;
        if (Math.abs(at.y - TONE) < 4) return Grip.TONE;
        if (across && Math.abs(at.y - FONTS) < 7) return Grip.FONTS;
        if (across && Math.abs(at.y - COLORS) < 5.5F) return Grip.COLORS;
        return Grip.NONE;
    }

    /** @param fast how fast the finger went to the right. @return whether it had something */
    boolean let(float fast) {
        Grip was = grip;
        grip = Grip.NONE;
        TimeGlass.moving = false;
        if (was == Grip.NONE) return false;
        if (was == Grip.FONTS || was == Grip.COLORS) {
            glides = was == Grip.FONTS ? fonts : colors;
            speed = -fast * 1000;
        }
        phone.settings.changed();
        return true;
    }

    void wheel(Vector2f at, float down) {
        glides = null;
        (at.y > LINE ? colors : fonts).by(down * 8);
    }

    private void slide(float x) {
        float part = Within.of((x - trackFrom() - 2.2F) / (trackTo() - trackFrom() - 4.4F), 0, 1);
        Dial dial = dial();
        if (grip == Grip.THICK) {
            TimeGlass.moving = true;
            dial.thick = part;
        } else if (dial.solid) dial.light = part;
        else dial.glass = part;
    }

    /** Right there, for a slider that's only tapped. */
    private void tap(Grip what) {
        grip = what;
        slide(press.x);
        let(0);
    }

    private void pick(float x, float y) {
        int column = Within.of((int) Math.floor((x - gridFrom()) / CELL), 0, HUES.length - 1), row = Within.of((int) Math.floor((y - GRID) / CELL), 0, 9);
        dial().color = grid(column, row);
        phone.settings.changed();
    }

    /** White to black at the top, and below that every color from dark to light. */
    private static int grid(int column, int row) {
        if (row == 0) return 0xFF000000 | Math.round(255 * (1 - column / 11F)) * 0x10101;
        float hue = HUES[column] / 360F, strong = row < 6 ? 1 : 1 - (row - 5) * 0.19F, bright = row < 6 ? 0.3F + (row - 1) * 0.175F : 1;
        return 0xFF000000 | java.awt.Color.HSBtoRGB(hue, strong, bright);
    }

    // ---------------------------------------------------------------- drawing

    /** @param uses whether any of it can be pressed right now */
    void draw(Canvas c, float seconds, boolean uses) {
        Dial dial = dial();
        anyPart = toward(anyPart, any ? 1 : 0, seconds * 16);
        held = toward(held, grip == Grip.THICK || grip == Grip.TONE ? 1 : 0, seconds * 18);
        if (glides != null) {
            glides.by(speed * seconds);
            speed *= (float) Math.exp(-seconds * 5);
            if (Math.abs(speed) < 2) glides = null;
        }
        float x = left() + SIDE, wide = wide() - 2 * SIDE, high = Canvas.BOTTOM - 1.25F - TOP, round = Math.max(7.5F, Canvas.ROUND - 1.5F);
        // On something almost white there has to be more in the glass, or nothing could be read on it.
        c.glass(x, TOP, wide, high, round, Wallpaper.light(phone) ? 0xD93A3B40 : 0xB3393A3F);
        c.spot(x, TOP, wide, high, () -> {
        });
        if (anyPart < 1) c.between(x, x + wide);
        if (anyPart < 0.5F) choices(c, dial, seconds, uses && !any && !numbers, 1 - 2 * anyPart);
        c.aside(0);
        if (anyPart > 0.5F) any(c, dial, uses && any, 2 * anyPart - 1);
        if (menu.go(uses && numbers)) numbers(c, dial);
    }

    private static float toward(float now, float to, float much) {
        now = Phone.toward(now, to, much);
        return Math.abs(now - to) < 0.01F ? to : now;
    }

    private static int clear(int color, float much) {
        return much >= 1 ? color : Math.round((color >>> 24) * much) << 24 | color & 0xFFFFFF;
    }

    private static void title(Canvas c, String key, float much) {
        float size = 0.295F;
        c.boldCentered(Canvas.say(key), Canvas.MIDDLE, TITLE - 3.5F * size, size, clear(Canvas.WHITE, much));
    }

    private void choices(Canvas c, Dial dial, float seconds, boolean uses, float much) {
        float left = left(), right = left + wide();
        globe(c, left + 7.96F, TITLE, 1.885F, clear(uses && c.lit(c.spot(left + 3, TITLE - 5, 10, 10, () -> numbers = true)) ? 0xBFFFFFFF : Canvas.WHITE, much));
        title(c, "font_color", much);
        place(c, dial, right - 6.8F, uses, much);

        // The fonts, which are all equally thick here.
        List<Figures.Cut> cuts = cuts();
        fonts.fit(28.68F + (cuts.size() - 1) * FONT, wide());
        int now = Math.max(0, cuts.indexOf(dial.cut));
        font = font < 0 ? now : toward(font, now, seconds * 16);
        c.band(fontAt(0) + font * FONT - 6.78F, FONTS - 5.47F, 13.55F, 10.94F, 2.9F, 0.49F, clear(SOFT, much));
        for (int i = 0; i < cuts.size(); i++) {
            Figures.Cut one = cuts.get(i);
            float middle = fontAt(i);
            if (middle + FONT / 2 < left || middle - FONT / 2 > right) continue;
            if (uses) c.spot(middle - FONT / 2, FONTS - 7, FONT, 14, () -> {
                dial.cut = one;
                phone.settings.changed();
            });
            Dial shows = new Dial();
            shows.cut = one;
            shows.script = dial.script;
            shows.thick = one.at(one == Figures.Cut.TALL ? 500 : 640);
            shows.solid = true;
            // Through the color, as something solid is never see-through.
            shows.color = Canvas.WHITE;
            TimeGlass.faint(c, shows, "12", middle, FONTS - 3.2F, 6.4F, much);
        }

        float from = trackFrom(), to = trackTo();
        if (uses) c.spot(from - 2, THICK - 4, to - from + 4, 8, () -> tap(Grip.THICK));
        wedge(c, from, to, THICK, clear(0x30FFFFFF, much));
        knob(c, from, to, dial.thick, THICK, grip == Grip.THICK ? held : 0, much);
        c.box(left + 5.5F, LINE - 0.085F, wide() - 11.1F, 0.17F, 0, clear(0x1FFFFFFF, much));

        colors(c, dial, uses, much);

        int color = dial.color == null ? Canvas.WHITE : dial.color;
        if (uses) c.spot(from - 2, TONE - 4, to - from + 4, 8, () -> tap(Grip.TONE));
        c.across(from, TONE - 0.5F, to - from, 1, 0.5F, clear(color & 0xFFFFFF | 0x5C000000, much), clear(color, much));
        knob(c, from, to, dial.solid ? dial.light : dial.glass, TONE, grip == Grip.TONE ? held : 0, much);

        float half = wide() / 2 - 13.7F, pill = 21.9F;
        style = style < 0 ? dial.solid ? 1 : 0 : toward(style, dial.solid ? 1 : 0, seconds * 16);
        c.box(Canvas.MIDDLE - 22.3F + 22.7F * style, STYLE, pill, 6.93F, 3.465F, clear(0x24FFFFFF, much));
        for (int i = 0; i < 2 && half > 0; i++) {
            boolean solid = i == 1;
            float middle = Canvas.MIDDLE - 11.35F + 22.7F * i, size = 0.245F;
            boolean lit = uses && c.lit(c.spot(middle - 11, STYLE - 0.6F, 22, 8.2F, () -> {
                dial.solid = solid;
                phone.settings.changed();
            }));
            c.boldCentered(Canvas.say(solid ? "time_solid" : "time_glass"), middle, STYLE + 3.465F - 3.5F * size, size, clear(Canvas.mix(lit ? 0xCCFFFFFF : 0x80FFFFFF, Canvas.WHITE, solid ? style : 1 - style), much));
        }
    }

    private void colors(Canvas c, Dial dial, boolean uses, float much) {
        int count = ALL.length + 2;
        boolean other = dial.color != null && Arrays.stream(ALL).noneMatch(one -> one == dial.color);
        colors.fit(21 + (count - 1) * COLOR, wide());
        for (int i = 0; i < count; i++) {
            float middle = colorAt(i);
            if (middle + COLOR / 2 < left() || middle - COLOR / 2 > left() + wide()) continue;
            boolean own = i == 0, last = i == count - 1, on = own ? dial.color == null : last ? other : dial.color != null && dial.color == ALL[i - 1];
            Integer color = own || last ? null : ALL[i - 1];
            if (uses) c.spot(middle - COLOR / 2, COLORS - 5.1F, COLOR, COLOR, () -> {
                if (last) any = true;
                else dial.color = color;
                phone.settings.changed();
            });
            if (on) c.band(middle - 3.85F, COLORS - 3.85F, 7.7F, 7.7F, 3.85F, 0.55F, clear(Canvas.WHITE, much));
            float r = 2.915F;
            if (own) {
                int above = Canvas.mix(Wallpaper.own(phone, Wallpaper.now(phone)), 0xFF3F78AE, 0.68F);
                c.fade(middle - r, COLORS - r, 2 * r, 2 * r, r, clear(above, much), clear(0xFF8D9982, much));
                c.band(middle - r, COLORS - r, 2 * r, 2 * r, r, 0.38F, clear(0x33000000, much));
            } else if (last) {
                // All of them around one that's been picked.
                int parts = 24;
                for (int k = 0; k < parts; k++) c.arc(middle, COLORS, 1.96F, 1.91F, (float) k / parts, (k + 1.03F) / parts, clear(hue((float) k / parts), much), clear(hue((k + 1F) / parts), much));
                c.disc(middle, COLORS, 1.3F, clear(other ? dial.color : Canvas.WHITE, much));
            } else c.disc(middle, COLORS, r, clear(color, much));
            if (color != null && color == 0xFF1C1C1E) c.band(middle - r, COLORS - r, 2 * r, 2 * r, r, 0.2F, clear(0x59FFFFFF, much));
        }
    }

    private static int hue(float turn) {
        return 0xFF000000 | java.awt.Color.HSBtoRGB(turn, 0.78F, 1);
    }

    /** Thin on the left and thick on the right, like what it does. */
    private static void wedge(Canvas c, float from, float to, float y, int color) {
        float thin = 0.3F, thick = 1.215F;
        int steps = 10;
        float[] xs = new float[2 * steps + 2], ys = new float[2 * steps + 2];
        for (int i = 0; i <= steps; i++) {
            double turn = Math.PI * i / steps;
            xs[i] = to - thick + thick * (float) Math.sin(turn);
            ys[i] = y - thick * (float) Math.cos(turn);
            xs[steps + 1 + i] = from + thin - thin * (float) Math.sin(turn);
            ys[steps + 1 + i] = y + thin * (float) Math.cos(turn);
        }
        c.shape(xs, ys, color);
    }

    /** The white handle of a slider, which gets a little larger under the finger. */
    private static void knob(Canvas c, float from, float to, float part, float y, float held, float much) {
        float wide = 6.4F + held, high = 4.07F + held * 0.7F, x = from + 2.2F + (to - from - 4.4F) * part - wide / 2;
        c.box(x - 0.25F, y - high / 2 - 0.05F, wide + 0.5F, high + 0.5F, high / 2, clear(0x1F000000, much));
        c.box(x, y - high / 2, wide, high, high / 2, clear(Canvas.WHITE, much));
    }

    private static void globe(Canvas c, float x, float y, float r, int color) {
        float line = 0.22F, in = r - line / 2;
        c.band(x - r, y - r, 2 * r, 2 * r, r, line, color);
        c.line(x, y - in, x, y + in, line, color);
        c.line(x - in, y, x + in, y, line, color);
        int steps = 24;
        float[] oval = new float[2 * steps];
        for (int i = 0; i < steps; i++) {
            oval[2 * i] = x + in * 0.5F * (float) Math.sin(2 * Math.PI * i / steps);
            oval[2 * i + 1] = y - in * (float) Math.cos(2 * Math.PI * i / steps);
        }
        c.path(oval, line, true, color);
        for (int side = -1; side <= 1; side += 2) {
            float[] bow = new float[2 * 9];
            for (int i = 0; i < 9; i++) {
                float part = i / 4F - 1;
                bow[2 * i] = x + part * in * 0.8F;
                bow[2 * i + 1] = y + side * in * (0.6F - 0.17F * (1 - part * part));
            }
            c.path(bow, line, false, color);
        }
    }

    /** Where the widgets go: right below the time, or down to the two buttons. */
    private void place(Canvas c, Dial dial, float middle, boolean uses, float much) {
        boolean lit = uses && c.lit(c.spot(middle - 5, TITLE - 5, 10, 10, () -> {
            dial.low = !dial.low;
            phone.settings.changed();
        }));
        int color = clear(lit ? Canvas.WHITE : 0xFFBDC2DF, much);
        float x = middle - 1.885F, top = TITLE - 1.75F;
        c.band(x, dial.low ? top + 2.45F : top, 3.77F, 1, 0.5F, 0.25F, color);
        c.box(x, dial.low ? top : top + 1.6F, 3.77F, 1.85F, 0.5F, color);
    }

    /** Every color there is. */
    private void any(Canvas c, Dial dial, boolean uses, float much) {
        title(c, "colors", much);
        float right = left() + wide() - 7.4F;
        boolean lit = uses && c.lit(c.spot(right - 5, TITLE - 5, 10, 10, () -> any = false));
        c.disc(right, TITLE, 2.5F, clear(lit ? 0x59FFFFFF : 0x29FFFFFF, much));
        c.mark(Canvas.Mark.CROSS, right - 1.5F, TITLE - 1.5F, 3, clear(0xE6FFFFFF, much));
        float x = gridFrom(), high = 10 * CELL, wide = HUES.length * CELL;
        if (uses) c.spot(x, GRID, wide, high, () -> pick(press.x, press.y));
        int chosen = -1;
        for (int row = 0; row < 10; row++) for (int column = 0; column < HUES.length; column++) {
            int color = grid(column, row);
            // One piece with round corners, out of many.
            c.part(x, GRID, wide, high, 2, x + column * CELL, GRID + row * CELL, x + (column + 1) * CELL, GRID + (row + 1) * CELL, clear(color, much));
            if (dial.color != null && color == dial.color) chosen = row * HUES.length + column;
        }
        if (chosen >= 0) c.band(x + chosen % HUES.length * CELL - 0.3F, GRID + chosen / HUES.length * CELL - 0.3F, CELL + 0.6F, CELL + 0.6F, 0.9F, 0.6F, clear(Canvas.WHITE, much));
    }

    /** What the digits are, in a small menu that comes out of the globe. */
    private void numbers(Canvas c, Dial dial) {
        float x = left() + 4.6F, y = TITLE + 3.4F, wide = 42, row = 8.6F;
        menu.draw(c, Bloom.Plate.disc(left() + 7.96F, TITLE, 4.8F), new Bloom.Plate(x, y, wide, row * Figures.Script.values().length, 4.4F), 0xE0303136, false, () -> numbers = false, on -> scripts(on, dial, x, y, wide, row));
    }

    private void scripts(Canvas c, Dial dial, float x, float y, float wide, float row) {
        Figures.Script[] all = Figures.Script.values();
        for (int i = 0; i < all.length; i++) {
            Figures.Script one = all[i];
            float top = y + i * row;
            if (c.lit(c.spot(x, top, wide, row, () -> {
                dial.script = one;
                if (!one.has(dial.cut)) dial.cut = Figures.Cut.REGULAR;
                fonts.at = 0;
                font = -1;
                numbers = false;
                phone.settings.changed();
            }))) c.box(x, top, wide, row, i == 0 || i == all.length - 1 ? 4.4F : 0, 0x14FFFFFF);
            if (i > 0) c.box(x + 7, top, wide - 7, 0.17F, 0, 0x26FFFFFF);
            if (one == dial.script) c.mark(Canvas.Mark.CHECK, x + 2.1F, top + row / 2 - 1.8F, 3.6F, Canvas.WHITE);
            c.text(Canvas.say("numerals." + one.name().toLowerCase(java.util.Locale.ROOT)), x + 7, top + row / 2 - 1.26F, 0.36F, Canvas.WHITE);
            Dial shows = new Dial();
            shows.script = one;
            shows.solid = true;
            shows.color = Canvas.WHITE;
            shows.thick = 0.5F;
            TimeGlass.faint(c, shows, "123", x + wide - 6.4F, top + row / 2 - 1.35F, 2.7F, 1);
        }
    }
}
