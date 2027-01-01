package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/**
 * What a place is, which decides its symbol and its color everywhere: in lists, on buttons, and on the map, where it has its name next to it. In the dark
 * look the symbols are dark on a light color and in the light one the other way around, as a name has to be read on any kind of ground.
 */
enum MapSign {
    HOME(Canvas.Mark.HOUSE, 0xFF6FDDF9, 0xFF479EB9, 0xFF8BE0F8, 0xFF0C7E9C),
    WORK(Canvas.Mark.BRIEFCASE, 0xFFB59780, 0xFF7B5845, 0xFFDDB99B, 0xFF7A5038),
    FAVORITE(Canvas.Mark.STAR, 0xFFF7D24E, 0xFFE39B2C, 0xFFF3D06C, 0xFF9A6400),
    SAVED(Canvas.Mark.PIN, 0xFFFF6F93, 0xFFD82C56, 0xFFFF9DB5, 0xFFC21F4B),
    DEATH(Canvas.Mark.DEATH, 0xFF8C8C92, 0xFF56565C, 0xFFD2D2DA, 0xFF505058),
    HERE(Canvas.Mark.ARROW, 0xFF5EA2FF, 0xFF1F6FEB, 0xFF8DBDFF, 0xFF0A5FD6),
    /** Anywhere else. */
    DROPPED(Canvas.Mark.PIN, 0xFFFF6A60, 0xFFD92C22, 0xFFFF9A93, 0xFFC4231A);

    /** Around the symbols and names of the dark look. */
    private static final int EDGE = 0xFF1F2A3B;
    final Canvas.Mark mark;
    final int above, below;
    private final int light, deep;

    MapSign(Canvas.Mark mark, int above, int below, int light, int deep) {
        this.mark = mark;
        this.above = above;
        this.below = below;
        this.light = light;
        this.deep = deep;
    }

    static MapSign of(Phone phone, Places.Place place) {
        Guides guides = phone.places.guides;
        if (is(guides.home(), place)) return HOME;
        if (is(guides.work(), place)) return WORK;
        if (is(Places.death(), place)) return DEATH;
        if (guides.favorites().has(place)) return FAVORITE;
        return saved(phone, place) != null ? SAVED : DROPPED;
    }

    private static boolean is(Places.@Nullable Place one, Places.Place place) {
        return one != null && Guides.same(one, place);
    }

    /** The one the player has saved there, if there is one. */
    static Places.@Nullable Place saved(Phone phone, Places.Place place) {
        for (Places.Place one : phone.places.all()) if (one.equals(place)) return one;
        for (Places.Place one : phone.places.all()) if (Guides.same(one, place)) return one;
        return null;
    }

    /** In a list or on a button. */
    void disc(Canvas c, float x, float y, float radius) {
        c.fade(x - radius, y - radius, 2 * radius, 2 * radius, radius, above, below);
        float size = radius * 1.14F;
        c.mark(mark, x - size / 2, y - size / 2, size, Canvas.WHITE);
    }

    /** On the map, where it's small. */
    void dot(Canvas c, float x, float y, float radius) {
        boolean dark = Canvas.isDark();
        c.disc(x, y + 0.12F, radius + 0.3F, 0x26000000);
        c.disc(x, y, radius, dark ? EDGE : Canvas.WHITE);
        float inside = radius - 0.24F, size = inside * 1.3F;
        c.fade(x - inside, y - inside, 2 * inside, 2 * inside, inside, dark ? light : above, dark ? Canvas.mix(light, EDGE, 0.22F) : below);
        c.mark(mark, x - size / 2, y - size / 2, size, dark ? EDGE : Canvas.WHITE);
    }

    /** Its name, which can be read on anything. */
    void name(Canvas c, String name, float x, float y, float size) {
        int around = (Canvas.isDark() ? EDGE : Canvas.WHITE) & 0xFFFFFF;
        for (float far = 0.34F; far > 0.1F; far -= 0.17F) for (int i = 0; i < 8; i++) {
            double turn = Math.PI * i / 4;
            c.bold(name, x + (float) Math.sin(turn) * far, y + (float) Math.cos(turn) * far, size, 0x90000000 | around);
        }
        c.bold(name, x, y, size, Canvas.isDark() ? light : deep);
    }

    /** The one that's open: large, above its place, with a dot right on that. */
    void balloon(Canvas c, float x, float y, float part) {
        c.disc(x, y, 0.75F, Canvas.WHITE);
        c.disc(x, y, 0.5F, below);
        float radius = 3.9F * part, middle = y - 1.9F - radius;
        if (radius < 0.1F) return;
        c.disc(x, middle + 0.5F, radius + 0.7F, 0x22000000);
        c.shape(new float[]{x + radius * 0.42F, x, x - radius * 0.42F}, new float[]{middle + radius * 0.86F, middle + radius * 1.3F, middle + radius * 0.86F}, Canvas.WHITE);
        c.disc(x, middle, radius, Canvas.WHITE);
        disc(c, x, middle, radius * 0.9F);
    }
}
