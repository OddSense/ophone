package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/** Chooses what a sticker is made of, before it's one: a large one, and below it a small one of every kind. */
final class StickerMaker implements AutoCloseable {
    /** What was chosen last, which is what the next one starts with. */
    static Craft usual = Craft.OUTLINE;
    private static final float TRAY = Canvas.BOTTOM - 33, CELL = 12.6F;

    private final Phone phone;
    private final Cut cut;
    private final Consumer<NativeImage> done;
    private final Map<Craft, Slate> looks = new EnumMap<>(Craft.class);
    private final Map<Craft, NativeImage> made = new EnumMap<>(Craft.class);
    private final Pull shown = new Pull(), other = new Pull();
    private Craft craft = usual;
    private @Nullable Craft before;
    private boolean closes, closed;
    private final long since = Util.getMeasuringTimeMs();

    /** @param cut stays whoever's it was, and has to be there as long as this is */
    StickerMaker(Phone phone, Cut cut, Consumer<NativeImage> done) {
        this.phone = phone;
        this.cut = cut;
        this.done = done;
        // The chosen one first, as that's what somebody looks at.
        make(craft);
        for (Craft one : Craft.values()) if (one != craft) make(one);
    }

    private void make(Craft one) {
        phone.stickers.run(() -> {
            NativeImage image = one.make(cut);
            MinecraftClient.getInstance().execute(() -> {
                if (closed) {
                    image.close();
                    return;
                }
                made.put(one, image);
                Slate slate = new Slate();
                slate.put(image);
                looks.put(one, slate);
            });
        });
    }

    boolean gone() {
        return closes && shown.part < 0.02F;
    }

    void leave() {
        closes = true;
    }

    private void take() {
        NativeImage image = made.remove(craft);
        if (image == null || closes) return;
        usual = craft;
        closes = true;
        done.accept(image);
    }

    void draw(Canvas c, float seconds) {
        shown.go(!closes, seconds * 14);
        other.go(true, seconds * 12);
        float part = shown.part;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0xFF * part) << 24 | (Canvas.isDark() ? 0x101014 : 0xE9E9EE));
        if (part > 0.5F) {
            c.titleButton(Canvas.Mark.CROSS, false, this::leave);
            c.titleButton(Canvas.Mark.CHECK, true, this::take);
            c.boldCentered(Canvas.say("add_sticker"), Canvas.MIDDLE, Canvas.TOP + 3.8F, 0.46F, Canvas.INK);
        }
        float top = Canvas.TOP + 15, high = TRAY - 9 - top, wide = Canvas.WIDTH - 20;
        // It floats a little, like something that isn't stuck anywhere yet.
        float time = (Util.getMeasuringTimeMs() - since) / 1000F, sway = (float) Math.sin(time * 1.3F) * 0.5F, size = 0.86F + 0.14F * part;
        if (before != null && other.part < 0.98F) sticker(c, before, Canvas.MIDDLE, top + high / 2 + sway, wide * size, high * size, part * (1 - other.part));
        sticker(c, craft, Canvas.MIDDLE, top + high / 2 + sway, wide * size, high * size, part * (before == null ? 1 : Math.min(1, other.part * 1.6F)));
        c.lower((1 - part) * 50, () -> tray(c));
    }

    private void tray(Canvas c) {
        Craft[] all = Craft.values();
        float wide = Math.min(Canvas.WIDTH - 6, all.length * CELL + 4), cell = (wide - 4) / all.length, x = Canvas.MIDDLE - wide / 2, high = 24;
        c.glass(x, TRAY, wide, high, 7, Canvas.sheet());
        for (int i = 0; i < all.length; i++) {
            Craft one = all[i];
            float left = x + 2 + i * cell, middle = left + cell / 2;
            boolean lit = c.lit(c.spot(left, TRAY, cell, high, () -> {
                if (craft == one || closes) return;
                before = craft;
                craft = one;
                other.part = 0;
            }));
            if (one == craft || lit) c.box(left + 0.5F, TRAY + 1.8F, cell - 1, high - 3.6F, 4.4F, one == craft ? Canvas.FILL : Canvas.GRAY);
            sticker(c, one, middle, TRAY + 9.4F, cell - 3.4F, 12, 1);
            String title = one.title();
            float size = Math.min(0.27F, (cell - 1.2F) / c.boldWidth(title));
            c.boldCentered(title, middle, TRAY + 17.4F, size, one == craft ? Canvas.BLUE : Canvas.INK);
        }
    }

    /** As large as it fits into that, around a middle. */
    private void sticker(Canvas c, Craft one, float x, float y, float wide, float high, float part) {
        Slate slate = looks.get(one);
        if (slate == null || slate.view() == null || part < 0.02F) return;
        float shape = slate.shape(), w = Math.min(wide, high * shape), h = w / shape;
        c.image(slate.view(), FilterMode.LINEAR, x - w / 2, y - h / 2, w, h, 0, 0, 0, 1, 1, Math.round(255 * part) << 24 | 0xFFFFFF);
    }

    /** One that nobody has to choose anything for. */
    static void plain(Phone phone, Cut cut, Consumer<NativeImage> done) {
        Craft how = usual;
        phone.stickers.run(() -> {
            NativeImage image = how.make(cut);
            MinecraftClient.getInstance().execute(() -> done.accept(image));
        });
    }

    @Override
    public void close() {
        closed = true;
        looks.values().forEach(Slate::close);
        looks.clear();
        made.values().forEach(NativeImage::close);
        made.clear();
    }
}
