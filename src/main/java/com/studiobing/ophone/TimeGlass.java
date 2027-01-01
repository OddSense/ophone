package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * The time on the lock screen, out of the digits in {@link Figures}. Each of them is a small picture of its own that's made the first time it's needed, so a
 * new minute never needs more than one or two, and it's forgotten once nobody has looked at it for a while.
 */
final class TimeGlass {
    /** How high a digit is on the lock screen, and how far down it starts there. */
    static final float HIGH = 15.55F, FROM = 24.1F;
    private static final int MANY = 40, KEPT = 400;

    private record Key(Figures.Cut cut, Figures.Script script, int which, int thick, int high, boolean rough) {
    }

    private static final class Made {
        private final GpuTexture picture;
        private final GpuTextureView view;
        private final Figures.Form form;
        /** How large the picture is, where a digit is 1 high, and where it starts to the right of the digit and above its line. */
        private final float wide, high, left, top;
        private long used;

        private Made(Key key) {
            int fine = key.rough ? Figures.ROUGH : Figures.FINE;
            form = Figures.form(key.cut, key.script, key.which, key.thick / 400F, key.high / 200F);
            Figures.Field field = Figures.field(key.cut, form, key.which, fine);
            wide = (float) field.wide() / fine;
            high = (float) field.high() / fine;
            left = field.left();
            top = field.top();
            var device = RenderSystem.getDevice();
            picture = device.createTexture("oPhone digit", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, field.wide(), field.high(), 1, 1);
            try (NativeImage image = new NativeImage(field.wide(), field.high(), false)) {
                int[] all = Figures.picture(field, fine);
                for (int y = 0; y < field.high(); y++) for (int x = 0; x < field.wide(); x++) image.setColorArgb(x, y, all[y * field.wide() + x]);
                device.createCommandEncoder().writeToTexture(picture, image, 0, 0, 0, 0, field.wide(), field.high(), 0, 0);
            }
            view = device.createTextureView(picture);
        }
    }

    private static final Map<Key, Made> made = new HashMap<>();
    /** Whether the finger is changing its shape right now. Then there's a new one in every moment, and it only has to be good enough for that. */
    static boolean moving;

    private TimeGlass() {
    }

    private static Made of(Dial dial, int which, boolean rough) {
        Key key = new Key(dial.cut, dial.script, which, Math.round(dial.thick * 400), Math.round(dial.tall() * 200), rough);
        long now = Util.getMeasuringTimeMs();
        Made one = made.get(key);
        if (one == null) {
            // Not those that have just been drawn, as the graphics chip gets to them only later.
            if (made.size() > MANY) made.values().removeIf(old -> {
                if (now - old.used < KEPT) return false;
                old.view.close();
                old.picture.close();
                return true;
            });
            made.put(key, one = new Made(key));
        }
        one.used = now;
        return one;
    }

    /** What time it is now, in its own digits. */
    static String now() {
        return Canvas.TIME.format(LocalDateTime.now());
    }

    /**
     * @param text  only digits and colons
     * @param y     of the upper edge of its digits, and {@code size} how high they are when they aren't any higher than usual
     * @param most  how wide it can be, or it's smaller
     * @param own   the color that goes with the wallpaper
     * @param on    where that is, if it's the one that's in use, or null
     */
    static void draw(Canvas c, Dial dial, String text, float middle, float y, float size, float most, int own, float @Nullable [] on) {
        write(c, dial, text, middle, y, size, most, dial.shown(own), on);
    }

    /** A few digits in one color that can also be see-through, for something to choose. */
    static void faint(Canvas c, Dial dial, String text, float middle, float y, float size, float much) {
        draw(c, dial, text, middle, y, size, 1000, Math.round(255 * much) << 24 | dial.shown(0) & 0xFFFFFF, null);
    }

    private static void write(Canvas c, Dial dial, String text, float middle, float y, float size, float most, int color, float @Nullable [] on) {
        int count = text.length();
        boolean rough = moving || size * c.paint.scale() < Figures.ROUGH * 1.3F;
        Made[] all = new Made[count];
        float wide = 0;
        for (int i = 0; i < count; i++) {
            char one = text.charAt(i);
            all[i] = of(dial, one == ':' ? 10 : Within.of(one - '0', 0, 9), rough);
            wide += all[i].form.wide();
        }
        // The room before the first one and after the last one isn't there for anybody.
        float from = all[0].form.left(), to = all[count - 1].form.wide() - all[count - 1].form.right();
        wide -= from + to;
        if (wide * size > most) {
            float less = most / wide;
            y += (size - less) * dial.tall() / 2;
            size = less;
        }
        float x = middle - wide * size / 2 - from * size, line = y + dial.tall() * size;
        for (Made one : all) {
            c.digit(one.view, rough, x + one.left * size, line - one.top * size, one.wide * size, one.high * size, color, dial.solid, on);
            x += one.form.wide() * size;
        }
    }
}
