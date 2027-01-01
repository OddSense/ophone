package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** What the sheet starts with: the search, places to go to, where somebody has looked lately, and the guides. At its lowest height only the search shows. */
final class MapHome extends MapPanel {
    /** How many places there are before the list of all of them is the better place to look. */
    private static final int PLACES = 12, CARDS = 4, ROWS = 3;
    private static final float ROW = 12.2F, NEXT = 1.46F, PEEK = 5, GUIDE = 40.8F;
    private final MapSheet.Rail places = new MapSheet.Rail(), recents = new MapSheet.Rail(), lists = new MapSheet.Rail();

    MapHome(MapsPage page) {
        super(page);
        stop = 1;
    }

    @Override
    float[] stops() {
        return new float[]{MapSheet.LOW, MapSheet.MIDDLE, MapSheet.FULL};
    }

    @Override
    boolean closes() {
        return false;
    }

    /** Only the search at first, and never more than half of it, so the map can be seen. */
    void lower() {
        stop = Math.min(stop, 1);
        scroll.at = 0;
    }

    @Override
    void draw(Canvas c) {
        MapSheet s = sheet;
        float y = s.top - scroll.at;
        if (s.high() > MapSheet.LOW + 2) {
            s.clip(c);
            y = places(c, y + 17.2F);
            if (!guides().recents().isEmpty()) y = recents(c, y);
            y = guides(c, y);
            scroll.fit(y - s.top + scroll.at, s.bottom - s.top);
            if (scroll.at > 0) {
                int ground = MapSheet.ground();
                c.fade(s.left, s.top + 7, s.wide, 6.4F, 0, ground, Canvas.mix(ground, ground & 0xFFFFFF, 0.15F), ground & 0xFFFFFF);
                c.box(s.left, s.top, s.wide, 7.1F, 8, ground);
            }
        }
        bar(c);
    }

    /** The search with the player's own picture next to it. */
    private void bar(Canvas c) {
        MapSheet s = sheet;
        // Alone, it's in the middle of the sheet.
        float up = 0.5F * Math.clamp(1 - (s.high() - MapSheet.LOW) / 12, 0, 1), y = s.top + MapSheet.IN - up, x = s.left + MapSheet.IN, wide = s.wide - 2 * MapSheet.IN - 1.34F - 8;
        boolean lit = s.tap(c, x, y, wide, MapSheet.BAR, () -> page.search(null));
        field(c, s, x, y, wide, lit, 1 - up * 2);
        int text = Canvas.isDark() ? s.mixed(0xFFA9C0D4, 0xFF8D8D92) : s.mixed(0xFF5F6E7C, 0xFF85858B);
        c.firm(Canvas.say("maps.hint"), x + 7.1F, y + MapSheet.BAR / 2 - 3.5F * 0.32F, 0.32F, text);
        float mic = x + wide - 4.5F, line = y + MapSheet.BAR / 2;
        boolean on = s.tap(c, mic - 4.5F, y, 9, MapSheet.BAR, page::dictate);
        MapSheet.mic(c, mic, line, on ? s.link() : Canvas.INK);

        float face = s.left + s.wide - MapSheet.IN - 4;
        boolean over = s.tap(c, face - 4.6F, line - 4.6F, 9.2F, 9.2F, () -> phone.open(App.CONTACTS, "me"));
        c.disc(face, line, 4, Canvas.isDark() ? 0x2ED8ECFF : 0x8CFFFFFF);
        c.rim(face - 4, line - 4, 8, 8, 4, 0.8F);
        phone.contacts.faces.portrait(c, phone.contacts.me(), face - 3.4F, line - 3.4F, 6.8F);
        if (over) c.disc(face, line, 3.4F, 0x26FFFFFF);
    }

    /** What something's written into. @param there how much of it can be seen */
    static void field(Canvas c, MapSheet s, float x, float y, float wide, boolean lit, float there) {
        int fill = Canvas.isDark() ? s.mixed(0x2EB4E4F0, 0xFF3A3A3D) : s.mixed(0x73FFFFFF, 0xFFFFFFFF);
        if (lit) fill = Canvas.mix(fill, Canvas.INK, 0.08F);
        c.box(x, y, wide, MapSheet.BAR, MapSheet.BAR / 2, Math.round((fill >>> 24) * there) << 24 | fill & 0xFFFFFF);
        c.rim(x, y, wide, MapSheet.BAR, MapSheet.BAR / 2, 0.8F * there);
        c.mark(Canvas.Mark.SEARCH, x + 2.1F, y + MapSheet.BAR / 2 - 1.85F, 3.7F, Canvas.INK);
    }

    /** What's below it, with the way to all of them. */
    private void head(Canvas c, String key, float middle, Runnable more) {
        MapSheet s = sheet;
        String title = Canvas.say(key);
        float x = s.left + 3.7F, size = 0.345F, wide = c.boldWidth(title) * size;
        boolean lit = s.tap(c, s.left, middle - 4.4F, wide + 14, 8.8F, more);
        c.firmBold(title, x, middle - 3.5F * size, size, lit ? s.soft() : s.ink());
        float at = x + wide + 2.1F;
        int color = Canvas.isDark() ? s.mixed(0xFFA3B2C6, 0xFF98989F) : s.mixed(0xFF66727E, 0xFF85858B);
        c.path(new float[]{at, middle - 1.25F, at + 1.25F, middle, at, middle + 1.25F}, 0.42F, false, color);
    }

    private record One(MapSign sign, boolean there, String title, String under, Runnable action) {
    }

    private List<One> some() {
        List<One> all = new ArrayList<>();
        Places.Place home = guides().home(), work = guides().work(), death = Places.death();
        all.add(set(MapSign.WORK, "maps.work", work, () -> page.search(MapSign.WORK)));
        all.add(set(MapSign.HOME, "maps.home", home, () -> page.search(MapSign.HOME)));
        if (death != null) all.add(one(death));
        page.closest(phone.places.all()).stream().filter(place -> !at(home, place) && !at(work, place)).limit(PLACES).forEach(place -> all.add(one(place)));
        return all;
    }

    static boolean at(Places.@Nullable Place one, Places.Place other) {
        return one != null && Guides.same(one, other);
    }

    private One set(MapSign sign, String key, Places.@Nullable Place place, Runnable add) {
        return new One(sign, place != null, Canvas.say(key), place == null ? Canvas.say("add") : page.far(place), place == null ? add : () -> page.look(place));
    }

    private One one(Places.Place place) {
        return new One(MapSign.of(phone, place), true, place.name(), page.far(place), () -> page.look(place));
    }

    private float places(Canvas c, float middle) {
        MapSheet s = sheet;
        head(c, "places", middle, () -> page.list(MapList.Kind.PLACES, null));
        List<One> all = some();
        float pitch = 16.05F, radius = 7.3F, line = middle + 11.2F, x = s.left + MapSheet.IN + radius - places.at;
        s.rail(places, middle + 3, 24);
        places.fit((all.size() + 1) * pitch - pitch + 2 * radius, s.wide - 2 * MapSheet.IN, 0);
        for (One one : all) {
            if (x > s.left - pitch && x < s.left + s.wide + pitch) {
                boolean lit = s.tap(c, x - pitch / 2, line - radius, pitch, 2 * radius + 9, one.action);
                if (one.there) {
                    c.fade(x - radius, line - radius, 2 * radius, 2 * radius, radius, one.sign.above, one.sign.below);
                    float size = one.sign == MapSign.HOME ? 9.2F : 8.6F;
                    c.mark(one.sign.mark, x - size / 2, line - size / 2 - (one.sign == MapSign.HOME ? 0.25F : 0), size, Canvas.WHITE);
                    // Its doorway goes all the way down. This large it's a real door, a little higher and with a step below it.
                    if (one.sign == MapSign.HOME) {
                        c.box(x - 0.88F, line + 0.2F, 1.6F, 1.2F, 0.25F, Canvas.mix(one.sign.above, one.sign.below, 0.555F));
                        c.rect(x - 1, line + 2.72F, 1.85F, 0.56F, Canvas.WHITE);
                    }
                } else empty(c, one.sign.mark, x, line, radius, 8.6F);
                if (lit) c.disc(x, line, radius, 0x1AFFFFFF);
                under(c, x, line, one.title, one.under, one.there, pitch - 0.8F);
            }
            x += pitch;
        }
        boolean lit = s.tap(c, x - pitch / 2, line - radius, pitch, 2 * radius + 9, () -> page.search(MapSign.SAVED));
        empty(c, null, x, line, radius, 0);
        if (lit) c.disc(x, line, radius, 0x1AFFFFFF);
        under(c, x, line, Canvas.say("add"), "", true, pitch - 0.8F);
        return middle + 33.1F;
    }

    /** One that waits for a place. */
    private void empty(Canvas c, Canvas.@Nullable Mark mark, float x, float y, float radius, float size) {
        c.disc(x, y, radius, sheet.dim());
        int color = sheet.link();
        if (mark != null) c.mark(mark, x - size / 2, y - size / 2, size, color);
        else {
            c.box(x - 3.1F, y - 0.5F, 6.2F, 1, 0.5F, color);
            c.box(x - 0.5F, y - 3.1F, 1, 6.2F, 0.5F, color);
        }
    }

    private void under(Canvas c, float x, float line, String title, String under, boolean there, float room) {
        float size = 0.25F;
        c.firmCentered(c.fit(title, size, room), x, line + 10.2F - 3.5F * size, size, sheet.ink());
        if (!under.isEmpty()) c.firmCentered(c.fit(under, size, room), x, line + 13 - 3.5F * size, size, there ? sheet.soft() : sheet.link());
    }

    private float recents(Canvas c, float middle) {
        MapSheet s = sheet;
        head(c, "recents", middle, () -> page.list(MapList.Kind.RECENTS, null));
        List<Places.Place> all = guides().recents();
        int cards = Math.min(CARDS, (all.size() + ROWS - 1) / ROWS), rows = Math.min(ROWS, all.size());
        float wide = s.wide - 2 * MapSheet.IN - (cards > 1 ? PEEK - MapSheet.IN + NEXT : 0), high = rows * ROW, y = middle + 4, x = s.left + MapSheet.IN - recents.at;
        s.rail(recents, y, high);
        recents.fit(cards * (wide + NEXT) - NEXT, s.wide - 2 * MapSheet.IN, wide + NEXT);
        for (int card = 0; card < cards; card++, x += wide + NEXT) {
            if (x > s.left + s.wide || x + wide < s.left) continue;
            s.card(c, x, y, wide, high, 5.5F, s.card());
            for (int i = 0; i < ROWS && card * ROWS + i < all.size(); i++) {
                Places.Place place = all.get(card * ROWS + i);
                float at = y + i * ROW, left = x;
                boolean last = i == ROWS - 1 || card * ROWS + i == all.size() - 1;
                s.row(c, MapSign.of(phone, place), page.title(place), page.about(place), x, at, wide, ROW, last, () -> page.look(place),
                    () -> page.options(place, MapList.Kind.RECENTS, null, s.showX(left + wide - 2), s.showY(at + 3)));
            }
        }
        return y + high + 7.5F;
    }

    private float guides(Canvas c, float middle) {
        MapSheet s = sheet;
        head(c, "maps.guides", middle, () -> page.list(MapList.Kind.GUIDES, null));
        List<Guides.Guide> all = new ArrayList<>(guides().all());
        float wide = Math.min(32, (s.wide - MapSheet.IN - NEXT - PEEK - NEXT) / 2), y = middle + 4, x = s.left + MapSheet.IN - lists.at;
        s.rail(lists, y, GUIDE);
        lists.fit(all.size() * (wide + NEXT) - NEXT, s.wide - 2 * MapSheet.IN, wide + NEXT);
        for (Guides.Guide guide : all) {
            if (x < s.left + s.wide && x + wide > s.left) guide(c, guide, x, y, wide);
            x += wide + NEXT;
        }
        return y + GUIDE + 5;
    }

    private void guide(Canvas c, Guides.Guide guide, float x, float y, float wide) {
        MapSheet s = sheet;
        boolean lit = s.tap(c, x, y, wide, GUIDE, () -> page.list(MapList.Kind.GUIDE, guide));
        int card = Canvas.isDark() ? 0xFF2C2C2E : 0xFFFFFFFF;
        s.card(c, x, y, wide, GUIDE, 5.5F, card);
        // Its picture ends softly above the name, and the sheet's own edge cuts it off below.
        c.clip(Math.max(s.top, y), Math.min(s.bottom, y + 31));
        cover(c, page, guide, x, y, wide, GUIDE, 5.5F, card);
        s.clip(c);
        if (lit) c.box(x, y, wide, GUIDE, 5.5F, Canvas.isDark() ? 0x0FFFFFFF : 0x0A000000);
        c.firmBold(c.boldFit(guides().title(guide), 0.33F, wide - 5), x + 3, y + 33 - 3.5F * 0.33F, 0.33F, s.ink());
        c.firm(page.count(guide.places.size()), x + 3, y + 36.8F - 3.5F * 0.3F, 0.3F, s.soft());
        if (guide == guides().favorites()) return;
        float dots = x + wide - 4.6F, line = y + 4.6F;
        boolean on = s.tap(c, dots - 4, line - 4, 8, 8, () -> page.options(guide, s.showX(dots + 2), s.showY(line + 3)));
        c.disc(dots, line, 2.5F, on ? 0xB0303034 : 0x80303034);
        for (int i = -1; i <= 1; i++) c.disc(dots + i * 1.05F, line, 0.32F, Canvas.WHITE);
    }

    /** What's on a guide: a star for Favorites, and the map around the first place of every other one, or a needle as long as there's none. */
    static void cover(Canvas c, MapsPage page, Guides.Guide guide, float x, float y, float wide, float high, float corner, int card) {
        boolean star = guide == page.phone.places.guides.favorites(), dark = Canvas.isDark();
        float picture = Math.min(high, high > wide ? high * 0.76F : high);
        if (!star && !guide.places.isEmpty()) {
            Places.Place first = guide.places.getFirst();
            Glimpse.draw(c, page.phone.atlas, Pin.of(first, page.phone.atlas), x, y, wide, high, corner, 0.7F, picture * 0.5F);
            MapSign.of(page.phone, first).dot(c, x + wide / 2, y + picture * 0.5F, high > wide ? 2.6F : 1.9F);
            if (high > wide) c.fade(x, y + picture * 0.62F, wide, picture * 0.38F + 0.1F, 0, card & 0xFFFFFF, card);
            return;
        }
        int above = star ? dark ? 0xFF2D2C2A : 0xFFFFF1CF : dark ? 0xFF2A2C2F : 0xFFE4EEFA, below = star ? dark ? 0xFF484544 : 0xFFFFE3A6 : dark ? 0xFF43474D : 0xFFCADDF3;
        if (high > wide) {
            c.fade(x, y, wide, high, corner, above, Canvas.mix(above, below, 0.55F), below, card, card);
        } else c.fade(x, y, wide, high, corner, above, below);
        float size = (high > wide ? 23.9F : high * 0.92F) * (star ? 1 : 0.92F), middle = high > wide ? 15.9F : high / 2;
        c.art(star ? Art.STAR : Art.NEEDLE, x + wide / 2 - size / 2, y + middle - size / 2, size, size, 0, Canvas.WHITE);
    }
}
