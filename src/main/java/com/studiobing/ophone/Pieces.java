package com.studiobing.ophone;

import java.util.List;
import java.util.function.IntConsumer;

/** Small things that the clock, the calendar, and the calculator are made of: words on glass, a switch between a few choices, and small menus. */
final class Pieces {
    /** How high buttons at the top of a page are, and where their middle is. */
    static final float BUTTON = 9.4F, LINE = Canvas.TOP + 5.6F;

    private Pieces() {
    }

    static float wide(Canvas c, String text) {
        return Math.max(BUTTON, c.boldWidth(text) * 0.43F + 7.6F);
    }

    /** A word on glass, from there to the right. Returns how wide it is. */
    static float word(Canvas c, String text, float x, float middle, int color, Runnable action) {
        float wide = wide(c, text), size = 0.43F;
        boolean lit = c.lit(c.spot(x - 1, middle - BUTTON / 2 - 1, wide + 2, BUTTON + 2, action));
        c.glass(x, middle - BUTTON / 2, wide, BUTTON, BUTTON / 2, Canvas.bar(lit));
        c.boldCentered(text, x + wide / 2, middle - 3.5F * size + 0.1F, size, color);
        return wide;
    }

    /** The colored button that ends something with a yes. While there's nothing to say yes to, it's gray. */
    static void yes(Canvas c, float middleX, float middleY, boolean ready, int color, Runnable action) {
        if (!ready) {
            c.disc(middleX, middleY, BUTTON / 2, Canvas.FILL);
            c.mark(Canvas.Mark.CHECK, middleX - 2.7F, middleY - 2.7F, 5.4F, Canvas.FAINT);
            return;
        }
        boolean lit = c.lit(c.spot(middleX - BUTTON / 2 - 1, middleY - BUTTON / 2 - 1, BUTTON + 2, BUTTON + 2, action));
        c.disc(middleX, middleY, BUTTON / 2, lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
        c.rim(middleX - BUTTON / 2, middleY - BUTTON / 2, BUTTON, BUTTON, BUTTON / 2, 0.6F);
        c.mark(Canvas.Mark.CHECK, middleX - 2.7F, middleY - 2.7F, 5.4F, Canvas.WHITE);
    }

    /** A few choices next to each other, of which one is on. */
    static void choices(Canvas c, List<String> all, int on, float x, float y, float wide, IntConsumer action) {
        float high = 8.6F, each = (wide - 1) / all.size(), size = 0.4F;
        c.box(x, y, wide, high, high / 2, Canvas.isDark() ? 0x2EFFFFFF : 0x14000000);
        for (int i = 0; i < all.size(); i++) {
            int one = i;
            float left = x + 0.5F + i * each;
            boolean lit = c.lit(c.spot(left, y, each, high, () -> action.accept(one)));
            if (i == on) c.box(left, y + 0.5F, each, high - 1, high / 2 - 0.5F, Canvas.isDark() ? 0xFF6C6C71 : Canvas.WHITE);
            else if (lit) c.box(left, y + 0.5F, each, high - 1, high / 2 - 0.5F, 0x14808080);
            String text = c.boldFit(all.get(i), size, each - 3);
            if (i == on) c.boldCentered(text, left + each / 2, y + high / 2 - 3.5F * size, size, Canvas.INK);
            else c.centered(text, left + each / 2, y + high / 2 - 3.5F * size, size, Canvas.INK);
        }
    }

    /** A round button with a word, like the ones of the stopwatch. */
    static void round(Canvas c, String text, float middleX, float middleY, float radius, int color, int ink, Runnable action) {
        boolean lit = action != null && c.lit(c.spot(middleX - radius, middleY - radius, 2 * radius, 2 * radius, action));
        int fill = lit ? Canvas.mix(color, Canvas.INK, 0.14F) : color;
        c.disc(middleX, middleY, radius, fill);
        c.rim(middleX - radius, middleY - radius, 2 * radius, 2 * radius, radius, 0.5F);
        float size = Math.min(0.46F, (2 * radius - 3) / c.width(text));
        c.centered(text, middleX, middleY - 3.5F * size, size, ink);
    }

    /** The button in front of a row that wants to delete it. */
    static void minus(Canvas c, float middleX, float middleY, Runnable action) {
        c.spot(middleX - 5, middleY - 5, 10, 10, action);
        c.disc(middleX, middleY, 2.7F, Canvas.RED);
        c.box(middleX - 1.4F, middleY - 0.28F, 2.8F, 0.56F, 0.28F, Canvas.WHITE);
    }

    /** What's written in a field, in as many lines as it takes and with its caret, which goes where it's pressed. Returns how many lines there are. */
    static int area(Canvas c, Field field, float x, float y, float room, float size, float line, int least, Runnable focus) {
        List<int[]> lines = lines(field, room, size);
        org.joml.Vector2f mouse = c.mouse == null ? null : new org.joml.Vector2f(c.mouse);
        c.spot(x - 2, y - 2, room + 4, Math.max(least, lines.size()) * line + 3, () -> {
            focus.run();
            if (mouse == null) return;
            int[] one = lines.get(Within.of((int) ((mouse.y - y) / line), 0, lines.size() - 1));
            int at = one[0], end = Math.min(one[1], field.text.length());
            while (at < end) {
                int next = at + Character.charCount(field.text.codePointAt(at));
                if (mouse.x - x < (c.width(field.text.substring(one[0], at)) + c.width(field.text.substring(one[0], next))) / 2 * size) break;
                at = next;
            }
            field.put(at);
        });
        int caret = field.caret();
        for (int i = 0; i < lines.size(); i++) {
            int from = lines.get(i)[0], to = Math.min(lines.get(i)[1], field.text.length());
            String text = field.text.substring(from, to);
            if (field.all() && field.focused) c.box(x - 0.5F, y + i * line - 0.6F, c.width(text) * size + 1, line, 0.6F, Canvas.mix(Canvas.BLUE, Canvas.BLUE & 0xFFFFFF, 0.65F));
            c.text(text, x, y + i * line, size, Canvas.INK);
            boolean here = caret >= from && (i == lines.size() - 1 || caret < lines.get(i + 1)[0]);
            if (field.focused && !field.all() && here && net.minecraft.util.Util.getMeasuringTimeMs() / 500 % 2 == 0) c.rect(x + c.width(field.text.substring(from, Within.of(caret, from, to))) * size, y + i * line - 0.5F, 0.5F, 8 * size, Canvas.BLUE);
        }
        return lines.size();
    }

    static List<int[]> lines(Field field, float room, float size) {
        return Letters.REGULAR.rows(field.text, room / size);
    }

    /** One line of a menu. */
    record Choice(Canvas.Mark mark, String text, boolean on, int color, Runnable action) {
        Choice(Canvas.Mark mark, String text, boolean on, Runnable action) {
            this(mark, text, on, Canvas.INK, action);
        }
    }

    private static final float CHOICE = 11.4F;

    static float high(int choices) {
        return choices * CHOICE + 3;
    }

    /** A small menu of glass on top of everything else, by its top left corner, that comes out of a button. Next to it closes it. */
    static void menu(Canvas c, Bloom bloom, Bloom.Plate button, List<Choice> all, float x, float y, float wide, Runnable close) {
        bloom.draw(c, button, new Bloom.Plate(x, y, wide, high(all.size()), 6.4F), Canvas.sheet(), true, close, on -> choices(on, all, x, y, wide, close));
    }

    private static void choices(Canvas c, List<Choice> all, float x, float y, float wide, Runnable close) {
        float row = CHOICE;
        boolean checks = all.stream().anyMatch(Choice::on);
        for (int i = 0; i < all.size(); i++) {
            Choice one = all.get(i);
            float top = y + 1.5F + i * row, left = x + (checks ? 9.6F : 4);
            boolean lit = c.lit(c.spot(x, top, wide, row, () -> {
                close.run();
                one.action.run();
            }));
            if (lit) c.box(x + 1.5F, top + 0.4F, wide - 3, row - 0.8F, 4.6F, Canvas.isDark() ? 0x24FFFFFF : 0x12000000);
            if (one.on) c.mark(Canvas.Mark.CHECK, x + 3.6F, top + row / 2 - 2.2F, 4.4F, one.color);
            if (one.mark != null) c.mark(one.mark, left, top + row / 2 - 2.8F, 5.6F, one.color);
            float from = left + (one.mark == null ? 0 : 8), size = Math.min(0.43F, (x + wide - 3 - from) / c.width(one.text));
            c.text(one.text, from, top + row / 2 - 3.5F * size, size, one.color);
        }
    }
}
