package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/** A question in the middle of the glass that has to be answered first, sometimes with a line to write in. */
final class Ask {
    private static final float WIDE = 54, SIDE = 5;
    private final String title, text, yes;
    private final boolean red;
    private final Consumer<String> then;
    /** For a name, or null. */
    final @Nullable Field field;
    private final Pull pull = new Pull();
    private boolean open = true;

    private Ask(String title, String text, String yes, boolean red, @Nullable Field field, Consumer<String> then) {
        this.title = title;
        this.text = text;
        this.yes = yes;
        this.red = red;
        this.field = field;
        this.then = then;
    }

    /** Whether something should really happen. */
    static Ask sure(String title, String text, String yes, Runnable then) {
        return new Ask(title, text, yes, true, null, words -> then.run());
    }

    static Ask name(String title, String before, String yes, Consumer<String> then) {
        Field field = new Field(30);
        field.set(before, true);
        field.focused = true;
        return new Ask(title, "", yes, false, field, then);
    }

    void close() {
        open = false;
        if (field != null) field.focused = false;
    }

    /** Whether there's nothing of it left. */
    boolean gone() {
        return !open && pull.part < 0.02F;
    }

    boolean typing() {
        return open && field != null;
    }

    void type(String more) {
        if (field != null) field.type(more);
    }

    void key(KeyInput input) {
        if (input.isEnter()) answer();
        else if (field != null) field.key(input);
    }

    private void answer() {
        String words = field == null ? "" : field.text.strip();
        if (field != null && words.isEmpty()) return;
        close();
        then.accept(words);
    }

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 18);
        float part = pull.part;
        if (part < 0.02F) return;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x59 * part) << 24);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> {
            if (field == null) close();
        });
        var lines = text.isEmpty() ? java.util.List.<net.minecraft.text.OrderedText>of() : c.wrap(text, 0.38F, WIDE - 2 * SIDE);
        float high = 11 + lines.size() * 4.2F + (field == null ? 0 : 13) + 16, x = Canvas.MIDDLE - WIDE / 2, y = (field == null ? 78 : 66) - high / 2, size = 1.12F - 0.12F * part;
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + Canvas.MIDDLE * (1 - size), was.y() + (y + high / 2) * (1 - size), size));
        c.glass(x, y, WIDE, high, 7.5F, Canvas.sheet());
        // A press between the buttons isn't one next to it.
        c.spot(x, y, WIDE, high, () -> {
        });
        float at = y + 5;
        c.bold(c.boldFit(title, 0.46F, WIDE - 2 * SIDE), x + SIDE, at, 0.46F, Canvas.INK);
        at += 6;
        for (var line : lines) {
            c.text(line, x + SIDE, at, 0.38F, Canvas.SOFT);
            at += 4.2F;
        }
        if (field != null) {
            field.draw(c, x + SIDE - 1, at + 1, WIDE - 2 * SIDE + 2, 9.6F, "", Canvas.FILL);
            at += 13;
        }
        float wide = (WIDE - 2 * 4 - 2.4F) / 2;
        choice(c, Canvas.say("cancel"), x + 4, y + high - 14, wide, Canvas.FILL, Canvas.INK, this::close);
        choice(c, yes, x + 6.4F + wide, y + high - 14, wide, red ? Canvas.FILL : Canvas.BLUE, red ? Canvas.RED : Canvas.WHITE, this::answer);
        c.paint.shift(was);
    }

    private static void choice(Canvas c, String text, float x, float y, float wide, int color, int ink, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, 10, action));
        c.box(x, y, wide, 10, 5, lit ? Canvas.mix(color, Canvas.INK, 0.12F) : color);
        c.boldCentered(c.boldFit(text, 0.42F, wide - 4), x + wide / 2, y + 5 - 3.5F * 0.42F, 0.42F, ink);
    }
}
