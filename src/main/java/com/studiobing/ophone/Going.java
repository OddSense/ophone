package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One kind of thing that goes on in the game, like everything that's cooking right now. They all look the same: what it is on the left, and the number
 * that matters on the right. Whoever knows about it only says that twenty times a second, and it's shown in the island and on the lock screen.
 */
final class Going implements Island.Live {
    /**
     * @param item   its picture, or null for the sign
     * @param sprite a picture of the game's own, which is also better than the sign
     * @param number what's on the right, as short as it gets, and the unit that only the opened one has room for
     * @param part   how far it is from 0 to 1, or less if nobody can say that
     */
    record Row(Canvas.Mark mark, int color, @Nullable ItemStack item, @Nullable Identifier sprite, String title, String text, String number, String unit, float part) {
        Row(Canvas.Mark mark, int color, String title, String text, String number, float part) {
            this(mark, color, null, null, title, text, number, "", part);
        }

        /** What it is, or its sign. */
        void picture(Canvas c, float x, float y, float size) {
            if (item != null) c.item(item, x - size * 0.05F, y - size * 0.05F, size * 1.1F);
            else if (sprite != null) c.image(MinecraftClient.getInstance().getTextureManager().getTexture(sprite).getGlTextureView(), FilterMode.NEAREST, x, y, size, size, 0, 0, 0, 1, 1);
            else c.mark(mark, x, y, size, color);
        }
    }

    /** How much room each of several gets, and one alone, with a line below it or without. */
    private static final float EACH = 9.6F, ALONE = 15, LINE = 5, CAMERA = 6;
    private static final int SOFT = 0xB3FFFFFF;

    final Goings.Kind kind;
    private final Goings all;
    /** Nothing goes on without any. */
    List<Row> rows = List.of();
    /** What happens when it's tapped. */
    @Nullable Runnable tap;

    Going(Goings all, Goings.Kind kind) {
        this.all = all;
        this.kind = kind;
    }

    @Override
    public boolean on() {
        return !rows.isEmpty() && all.shows(kind);
    }

    @Override
    public App app() {
        return kind.app;
    }

    /** What's in the world isn't in any app. */
    @Override
    public boolean seen(@Nullable Page page) {
        return false;
    }

    @Override
    public void lead(Canvas c, float x, float y, float size) {
        if (!rows.isEmpty()) rows.getFirst().picture(c, x, y, size);
    }

    @Override
    public void trail(Canvas c, float right, float y, float high) {
        if (rows.isEmpty()) return;
        Row row = rows.getFirst();
        if (!row.number.isEmpty()) Digits.right(c, Letters.SEMIBOLD, row.number, right, y + 0.85F, 0.36F, row.color);
        else if (row.part >= 0) ring(c, right - 2.1F, y + 2.1F, row);
        else c.mark(row.mark, right - 4, y + 0.1F, 4, row.color);
    }

    private static void ring(Canvas c, float x, float y, Row row) {
        c.ring(x, y, 1.9F, 0.75F, 1, row.color & 0xFFFFFF | 0x4D000000);
        c.ring(x, y, 1.9F, 0.75F, row.part, row.color);
    }

    @Override
    public float room(Canvas c) {
        return rows.isEmpty() || rows.getFirst().number.isEmpty() ? 4.2F : Digits.width(Letters.SEMIBOLD, rows.getFirst().number) * 0.36F + 0.4F;
    }

    /** Without anything around it. */
    float tall() {
        return rows.size() > 1 ? rows.size() * EACH + 1 : ALONE + (!rows.isEmpty() && rows.getFirst().part >= 0 ? LINE : 0);
    }

    @Override
    public float high() {
        return tall() + CAMERA + 1.5F;
    }

    @Override
    public void large(Canvas c, float x, float y, float wide, float high) {
        draw(c, x + 1.5F, y + CAMERA, wide - 3);
    }

    /** The same on the lock screen, where it stays for as long as it goes on. */
    void card(Canvas c, Phone phone, float x, float y, float wide) {
        boolean lit = c.lit(c.spot(x, y, wide, tall() + 2, () -> tap(phone)));
        c.glass(x, y, wide, tall() + 2, 6.5F, lit ? 0xB32A2A30 : 0x99161619);
        draw(c, x + 0.5F, y + 1, wide - 1);
    }

    private void draw(Canvas c, float x, float y, float wide) {
        if (rows.size() == 1) one(c, rows.getFirst(), x, y, wide);
        else for (int i = 0; i < rows.size(); i++) some(c, rows.get(i), x, y + 0.5F + i * EACH, wide);
    }

    private static void one(Canvas c, Row row, float x, float y, float wide) {
        float middle = y + ALONE / 2 + 0.2F, right = x + wide - 4.2F, text = x + 14.8F;
        row.picture(c, x + 3.4F, middle - 4.7F, 9.4F);
        float number = Digits.width(Letters.REGULAR, row.number) * 0.64F, unit = row.unit.isEmpty() ? 0 : c.width(row.unit) * 0.36F + 1;
        if (unit > 0) c.right(row.unit, right, middle - 0.35F, 0.36F, row.color);
        Digits.right(c, Letters.REGULAR, row.number, right - unit, middle - 2.25F, 0.64F, row.color);
        float room = right - unit - number - (number > 0 ? 2 : 0) - text;
        boolean under = !row.text.isEmpty();
        name(c, row.title, text, middle - (under ? 4.5F : 1.6F), 0.46F, 0.38F, room, Canvas.WHITE);
        if (under) c.text(c.fit(row.text, 0.37F, room), text, middle + 1.2F, 0.37F, SOFT);
        if (row.part >= 0) line(c, x + 4, y + ALONE + 0.7F, wide - 8, 1.7F, row);
    }

    /** A long one gets a little smaller before anything of it is cut off. */
    static void name(Canvas c, String name, float x, float y, float size, float least, float room, int color) {
        float fits = Math.max(least, Math.min(size, room / Math.max(1, c.boldWidth(name))));
        c.bold(c.boldFit(name, fits, room + 0.1F), x, y + (size - fits) * 3.4F, fits, color);
    }

    private static void some(Canvas c, Row row, float x, float y, float wide) {
        float middle = y + EACH / 2, right = x + wide - 4.2F, text = x + 13;
        row.picture(c, x + 3.6F, middle - 3.4F, 6.8F);
        Digits.right(c, Letters.SEMIBOLD, row.number, right, middle - 1.6F, 0.44F, row.color);
        float room = right - Digits.width(Letters.SEMIBOLD, row.number) * 0.44F - 2 - text;
        name(c, row.title, text, middle - 3.5F, 0.4F, 0.34F, room, Canvas.WHITE);
        if (row.part >= 0) line(c, text, middle + 1.7F, room, 1.1F, row);
        else c.text(c.fit(row.text, 0.33F, room), text, middle + 0.9F, 0.33F, SOFT);
    }

    private static void line(Canvas c, float x, float y, float wide, float high, Row row) {
        c.box(x, y, wide, high, high / 2, 0x3DFFFFFF);
        if (row.part > 0) c.box(x, y, Math.max(high, wide * Math.min(1, row.part)), high, high / 2, row.color);
    }

    @Override
    public void tap(Phone phone) {
        if (tap != null) tap.run();
        else phone.open(app());
    }
}
