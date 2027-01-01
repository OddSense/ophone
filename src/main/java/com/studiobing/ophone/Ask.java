package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/** A question in the middle of the glass that has to be answered first, sometimes with a line to write in. */
final class Ask {
    private static final float WIDE = 54, SIDE = 5;
    private final String title, text, yes;
    private final boolean red;
    private final Consumer<String> then;
    /** For a name, or null. */
    final @Nullable Field field;
    private final Bloom bloom = new Bloom();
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
        return !open && !bloom.shows();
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
        if (!bloom.go(open)) return;
        var lines = text.isEmpty() ? List.<OrderedText>of() : c.wrap(text, 0.38F, WIDE - 2 * SIDE);
        float high = 11 + lines.size() * 4.2F + (field == null ? 0 : 13) + 16, x = Canvas.MIDDLE - WIDE / 2, y = (field == null ? 78 : 66) - high / 2;
        bloom.alert(c, new Bloom.Plate(x, y, WIDE, high, 7.5F), Canvas.sheet(), 0x59, field == null ? this::close : null, on -> inside(on, lines, x, y, high));
    }

    private void inside(Canvas c, List<OrderedText> lines, float x, float y, float high) {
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
    }

    private static void choice(Canvas c, String text, float x, float y, float wide, int color, int ink, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, 10, action));
        c.box(x, y, wide, 10, 5, lit ? Canvas.mix(color, Canvas.INK, 0.12F) : color);
        c.boldCentered(c.boldFit(text, 0.42F, wide - 4), x + wide / 2, y + 5 - 3.5F * 0.42F, 0.42F, ink);
    }
}
