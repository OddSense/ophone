package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;

import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What's behind everything: one of the phone's own pictures, a color, the weather outside, or a photo. The settings keep it as a word, and for a photo
 * that's the name of its file, as it was before there was anything else.
 */
final class Wallpaper {
    static final String WEATHER = "weather:", ART = "art:", COLOR = "color:", USUAL = "reef";

    /** One of its own pictures, and what's behind the clock on it. */
    private record Own(String id, int behind) {
    }

    record Group(String title, List<Own> all) {
        /** As the settings keep them. */
        List<String> words() {
            return all.stream().map(one -> Wallpaper.of(one.id)).toList();
        }
    }

    static final List<Group> GROUPS = List.of(
        new Group("collection", List.of(new Own("reef", 0xFF09375A), new Own("flow", 0xFF0B40A6), new Own("azure", 0xFF225CB9), new Own("sunrise", 0xFF2F2B82), new Own("orbit", 0xFF061029),
            new Own("dawn", 0xFFA18DED), new Own("spectrum", 0xFF3B3362), new Own("graphite", 0xFF424449), new Own("curtain", 0xFF6756C8), new Own("glass", 0xFF1967D4),
            new Own("prism", 0xFFA895F3))),
        new Group("walls.glow", List.of(new Own("ember", 0xFF3C2112), new Own("deepblue", 0xFF131E32), new Own("silver", 0xFFDCDDDF), new Own("horizon", 0xFF030410), new Own("nebula", 0xFF442B43),
            new Own("midnight", 0xFF07070C))),
        new Group("walls.silk", List.of(new Own("bluesilk", 0xFF020512), new Own("firesilk", 0xFF070205), new Own("greensilk", 0xFF141229), new Own("violetsilk", 0xFF351A31), new Own("emeraldsilk", 0xFF030A07),
            new Own("pearl", 0xFFEDEEF4))),
        new Group("walls.minecraft", List.of(new Own("cherryriver", 0xFFE2C6F8), new Own("frozenriver", 0xFF427CB3), new Own("goldenforest", 0xFFCEDAEC), new Own("mountains", 0xFF5A8DC9), new Own("ocean", 0xFF2F92CC),
            new Own("desert", 0xFF7B3B81), new Own("cherry", 0xFFE67FA3), new Own("aurora", 0xFF1A1F4C), new Own("nether", 0xFF35090E), new Own("theend", 0xFF0F081D),
            new Own("deepdark", 0xFF03131B))),
        new Group("walls.blocks", List.of(new Own("bluesteps", 0xFF3061C0), new Own("sunsetsteps", 0xFFE97B74), new Own("jadesteps", 0xFF269D73), new Own("whitetiles", 0xFFD7D9E2))),
        new Group("walls.abstract", List.of(new Own("haze", 0xFF966CCD), new Own("seaglass", 0xFF2491B7), new Own("orchid", 0xFFAA81E9), new Own("meadow", 0xFFADDFCD), new Own("ripples", 0xFF1461A6),
            new Own("contours", 0xFF0D1A25), new Own("dots", 0xFF080C15), new Own("stripes", 0xFF468FCB))));
    private static final Map<String, Integer> BEHIND = GROUPS.stream().flatMap(group -> group.all.stream()).collect(Collectors.toMap(Own::id, Own::behind));
    static final Set<String> OWN = BEHIND.keySet();
    /** Almost white all over, so nothing white can be read on them. */
    private static final Set<String> LIGHT = Set.of("silver", "pearl", "whitetiles");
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

    /** What's to be seen, also when the photo is gone, or a picture that isn't on phones anymore. */
    static String now(Phone phone) {
        return of(phone, phone.settings.wallpaper());
    }

    /** The same for one that isn't in use. */
    static String of(Phone phone, @Nullable String what) {
        if (what == null) return of(USUAL);
        if (!photo(what)) return what.startsWith(ART) && !OWN.contains(what.substring(ART.length())) ? of(USUAL) : what;
        Path file = phone.photos.named(what);
        return file == null || !phone.photos.all().contains(file) ? of(USUAL) : what;
    }

    /** Whether the names of apps have to be black on it. */
    static boolean light(Phone phone) {
        return light(now(phone));
    }

    static boolean light(String what) {
        return what.startsWith(ART) && LIGHT.contains(what.substring(ART.length()));
    }

    /** One to choose, with a clock and the same shade behind that as on the lock screen. */
    static void small(Canvas c, Phone phone, String what, float x, float y, float wide, float high, float round, float down, float size) {
        draw(c, phone, what, x, y, wide, high, round, Canvas.WHITE);
        c.fade(x, y, wide, high, round, 0x4D000000, 0x1A000000, 0, 0);
        c.boldCentered(Canvas.TIME.format(LocalDateTime.now()), x + wide / 2, y + down, size, 0xF2FFFFFF);
    }

    /** Reads the large one that's in use ahead of time, so taking the phone out for the first time doesn't stop the game for a moment. */
    static void ahead(Phone phone) {
        String now = now(phone);
        if (now.startsWith(ART)) Walls.ahead(now.substring(ART.length()));
    }

    /** Fills a place with the middle of it. The whole phone and a small one of it look the same. */
    static void draw(Canvas c, Phone phone, String what, float x, float y, float wide, float high, float round, int color) {
        if (what.startsWith(WEATHER)) {
            WeatherPage.sky(c, phone.weather.now(), x, y, wide, high, round);
            return;
        }
        if (what.startsWith(COLOR)) {
            int[] colors = COLORS[Within.of(number(what), 0, COLORED - 1)];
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
        c.image(Walls.view(OWN.contains(own) ? own : USUAL, wide > 40), FilterMode.LINEAR, x, y, wide, high, round, 0.5F - u, 0.5F - v, 0.5F + u, 0.5F + v, color);
    }

    /** The color that white glass has on it, for a small one that isn't in use. */
    static int tint(Phone phone, String what) {
        return light(phone, what, 0.45F, 0.93F);
    }

    /** The color that the time has on it when nobody has chosen one: that of the wallpaper, only much lighter. */
    static int own(Phone phone, String what) {
        return light(phone, what, 0.55F, 1);
    }

    private static int light(Phone phone, String what, float strong, float bright) {
        int behind;
        if (what.startsWith(WEATHER)) behind = WeatherPage.colors(phone.weather.now())[0];
        else if (what.startsWith(COLOR)) behind = COLORS[Within.of(number(what), 0, COLORED - 1)][0];
        else if (what.startsWith(ART)) behind = BEHIND.getOrDefault(what.substring(ART.length()), BEHIND.get(USUAL));
        else return Canvas.WHITE;
        float[] parts = java.awt.Color.RGBtoHSB(behind >> 16 & 255, behind >> 8 & 255, behind & 255, null);
        return 0xFF000000 | java.awt.Color.HSBtoRGB(parts[0], Math.min(parts[1], 0.75F) * strong, bright);
    }

    private static int number(String what) {
        try {
            return Integer.parseInt(what.substring(COLOR.length()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** What kind it is. */
    static String kind(String what) {
        return Canvas.say(what.startsWith(WEATHER) ? "app.weather" : what.startsWith(COLOR) ? "wall.color" : what.startsWith(ART) ? "collection" : "wall.photo");
    }

    static String title(String what) {
        return what.startsWith(ART) ? Canvas.say("wall." + what.substring(ART.length())) : "";
    }
}
