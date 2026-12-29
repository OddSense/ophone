package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;

import java.nio.file.Path;
import java.util.List;

/**
 * What's behind everything: one of the phone's own pictures, a color, the weather outside, or a photo. The settings keep it as a word, and for a photo
 * that's the name of its file, as it was before there was anything else.
 */
final class Wallpaper {
    static final String WEATHER = "weather:", ART = "art:", COLOR = "color:", USUAL = "evening";
    static final List<String> OWN = List.of(USUAL, "glass", "prism", "midnight", "aurora", "mountains", "ocean", "desert", "cherry", "nether", "theend", "deepdark");
    /** From the top to the bottom. */
    private static final int[][] COLORS = {{0xFF5B8DEF, 0xFF2A3F9D}, {0xFF43C6AC, 0xFF191654}, {0xFFFF9A6B, 0xFFD3365E}, {0xFFF7B2D0, 0xFFB46BC9}, {0xFFB8E986, 0xFF2F8F5B}, {0xFFFFD86F, 0xFFFC6262},
        {0xFF8E8E93, 0xFF3A3A3C}, {0xFF2C2C2E, 0xFF000000}, {0xFFF5F5F7, 0xFFC9CDD6}};
    static final int COLORED = COLORS.length;

    private Wallpaper() {
    }

    static String of(String own) {
        return ART + own;
    }

    static String of(int color) {
        return COLOR + color;
    }

    /** Whether it's a photo. */
    static boolean photo(String what) {
        return what != null && !what.startsWith(ART) && !what.startsWith(COLOR) && !what.startsWith(WEATHER);
    }

    /** What's to be seen, also when the photo is gone. */
    static String now(Phone phone) {
        String what = phone.settings.wallpaper();
        if (what == null) return of(USUAL);
        if (!photo(what)) return what;
        Path file = phone.photos.named(what);
        return file == null || !phone.photos.all().contains(file) ? of(USUAL) : what;
    }

    static String file(String own) {
        return own.equals(USUAL) ? Art.WALLPAPER : "wall/" + own;
    }

    /** Fills a place with the middle of it. The whole phone and a small one of it look the same. */
    static void draw(Canvas c, Phone phone, String what, float x, float y, float wide, float high, float round, int color) {
        if (what.startsWith(WEATHER)) {
            WeatherPage.sky(c, phone.weather.now(), x, y, wide, high, round);
            return;
        }
        if (what.startsWith(COLOR)) {
            int[] colors = COLORS[Math.clamp(number(what), 0, COLORED - 1)];
            c.fade(x, y, wide, high, round, colors[0] & 0xFFFFFF | color & 0xFF000000, colors[1] & 0xFFFFFF | color & 0xFF000000);
            return;
        }
        if (photo(what)) {
            Path file = phone.photos.named(what);
            Photos.Shown shown = file == null ? null : wide > 40 ? phone.photos.large(file) : phone.photos.small(file);
            if (shown != null) {
                PhotosPage.picture(c, shown, x, y, wide, high, round, color);
                return;
            }
            what = of(USUAL);
        }
        String own = what.substring(ART.length());
        float shape = wide / high * 936 / 432, u = Math.min(1, shape) / 2, v = Math.min(1, 1 / shape) / 2;
        c.image(Art.view(file(OWN.contains(own) ? own : USUAL)), FilterMode.LINEAR, x, y, wide, high, round, 0.5F - u, 0.5F - v, 0.5F + u, 0.5F + v, color);
    }

    private static int number(String what) {
        try {
            return Integer.parseInt(what.substring(COLOR.length()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String title(String what) {
        return what.startsWith(ART) ? Canvas.say("wall." + what.substring(ART.length())) : "";
    }
}
