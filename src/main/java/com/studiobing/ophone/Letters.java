package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextDrawable;
import net.minecraft.client.font.TextHandler;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The phone's own font. The game turns letters into pictures of one size, so there are a few sizes of each, and the phone draws with the one that's
 * just large enough for the window. Capital letters are 7 high, like the ones of the game's font.
 */
enum Letters {
    LIGHT, REGULAR, SEMIBOLD, BOLD,
    /** Only digits, for the clock on the lock screen. */
    ROUND, SERIF, TALL, SLAB;

    /** What the clock can be written in. */
    static final Letters[] CLOCKS = {SEMIBOLD, LIGHT, ROUND, SERIF, TALL, SLAB};

    /** On its own, as each of the letters above needs it before anything else in here is ready. */
    private static final class Sizes {
        private static final int[] ALL = {2, 3, 4, 6, 8, 12, 20, 32};
    }

    /** The one everything's measured with. */
    private static final int MEASURE = 4;
    private final Style[] styles = styles(name().toLowerCase(Locale.ROOT));

    private static Style[] styles(String name) {
        Style[] styles = new Style[Sizes.ALL.length];
        for (int i = 0; i < Sizes.ALL.length; i++) styles[i] = Style.EMPTY.withFont(new StyleSpriteSource.Font(OPhone.id(name + "_" + Sizes.ALL[i])));
        return styles;
    }

    OrderedText of(String text) {
        return Text.literal(Emoji.show(text)).setStyle(styles[MEASURE]).asOrderedText();
    }

    private static TextHandler ruler() {
        return MinecraftClient.getInstance().textRenderer.getTextHandler();
    }

    /** Of one letter. */
    static float width(Style style, int letter) {
        return ruler().getWidth(OrderedText.styled(letter, style));
    }

    static float width(OrderedText text) {
        return ruler().getWidth(text);
    }

    float width(String text) {
        return width(of(text));
    }

    /** What can be seen of it: left, top, right, and bottom. Letters have some room around them, and not the same on each side. */
    static float[] ink(OrderedText text) {
        float[] ink = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        MinecraftClient.getInstance().textRenderer.prepare(text, 0, 0, -1, false, false, 0).draw(new TextRenderer.GlyphDrawer() {
            @Override
            public void drawGlyph(TextDrawable.DrawnGlyphRect letter) {
                ink[0] = Math.min(ink[0], letter.getEffectiveMinX());
                ink[1] = Math.min(ink[1], letter.getEffectiveMinY());
                ink[2] = Math.max(ink[2], letter.getEffectiveMaxX());
                ink[3] = Math.max(ink[3], letter.getEffectiveMaxY());
            }

            @Override
            public void drawRectangle(TextDrawable rectangle) {
            }
        });
        return ink;
    }

    List<OrderedText> wrap(String text, float room) {
        return MinecraftClient.getInstance().textRenderer.wrapLines(Text.literal(Emoji.show(text)).setStyle(styles[MEASURE]), Math.max(1, (int) room));
    }

    /** Where each line of a text starts and ends when it only has so much room. There's always one. */
    List<int[]> rows(String text, float room) {
        List<int[]> rows = new ArrayList<>();
        String shown = Emoji.show(text);
        ruler().wrapLines(shown, Math.max(1, (int) room), styles[MEASURE], true, (style, from, to) -> rows.add(new int[]{from, to}));
        if (!shown.equals(text)) {
            int[] places = Emoji.places(text);
            for (int[] row : rows) for (int i = 0; i < 2; i++) row[i] = places[row[i]];
        }
        if (rows.isEmpty()) rows.add(new int[]{0, 0});
        return rows;
    }

    String cut(String text, float room) {
        return ruler().trimToWidth(Emoji.show(text), Math.max(0, (int) room), styles[MEASURE]);
    }

    /** @param pixels how many of the window's one of the font's is wide */
    static OrderedText sized(OrderedText text, float pixels) {
        int size = 0;
        while (size < Sizes.ALL.length - 1 && Sizes.ALL[size] < pixels * 0.95F) size++;
        if (size == MEASURE) return text;
        int to = size;
        return visitor -> text.accept((at, style, letter) -> {
            for (Letters one : values()) if (style.equals(one.styles[MEASURE])) return visitor.accept(at, one.styles[to], letter);
            return visitor.accept(at, style, letter);
        });
    }
}
