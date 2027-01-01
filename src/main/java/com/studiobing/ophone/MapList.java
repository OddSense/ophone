package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** All places, everywhere somebody has looked lately, all guides, what's in one of them, and which ones a place belongs to. */
final class MapList extends MapPanel {
    enum Kind { PLACES, RECENTS, GUIDES, GUIDE, CHOOSE }

    private static final float ROW = 15.9F, PITCH = 18, THUMB = 11.8F, PILL = 8.6F;
    final Kind kind;
    final Guides.@Nullable Guide guide;

    MapList(MapsPage page, Kind kind, Guides.@Nullable Guide guide) {
        super(page);
        this.kind = kind;
        this.guide = guide;
    }

    @Override
    float[] stops() {
        return new float[]{MapSheet.FULL};
    }

    @Override
    void draw(Canvas c) {
        MapSheet s = sheet;
        float from = s.top + MapSheet.LIST, y = from + 0.4F - scroll.at;
        s.below(c, from - 1.5F);
        y = switch (kind) {
            case PLACES -> places(c, y);
            case RECENTS -> recents(c, y);
            case GUIDES, CHOOSE -> guides(c, y);
            case GUIDE -> guide(c, y);
        };
        scroll.fit(y - from + scroll.at + (kind == Kind.RECENTS ? 4 : PILL + 7), s.bottom - from);
        s.clip(c);
        s.title(c, switch (kind) {
            case PLACES -> Canvas.say("places");
            case RECENTS -> Canvas.say("recents");
            case GUIDES -> Canvas.say("maps.guides_title");
            case CHOOSE -> Canvas.say("maps.add_to_guide");
            case GUIDE -> guides().title(guide);
        }, kind == Kind.GUIDE ? page.count(guide.places.size()) : "", () -> sheet.close(this));
        below(c);
    }

    /** What can be added, and what can be done with a guide, in a capsule at the lower end. */
    private void below(Canvas c) {
        if (kind == Kind.RECENTS) return;
        MapSheet s = sheet;
        boolean own = kind == Kind.GUIDE && guide != guides().favorites();
        float each = 9.6F, wide = own ? 2 * each : PILL, x = s.left + s.wide / 2 - wide / 2, y = s.bottom - 5 - PILL, line = y + PILL / 2;
        int ground = MapSheet.ground();
        if (s.solid > 0.9F) c.fade(s.left, y - 5, s.wide, s.bottom - y + 5, 0, ground & 0xFFFFFF, Canvas.mix(ground, ground & 0xFFFFFF, 0.25F), ground);
        c.box(x - 0.5F, y + 0.1F, wide + 1, PILL + 0.8F, PILL / 2 + 0.4F, 0x14000000);
        c.box(x, y, wide, PILL, PILL / 2, Canvas.isDark() ? 0xFF39393C : Canvas.WHITE);
        c.rim(x, y, wide, PILL, PILL / 2, 0.8F);
        float plus = own ? x + each / 2 + 0.4F : x + wide / 2;
        boolean lit = s.tap(c, x, y - 1, own ? each : wide, PILL + 2, this::add);
        c.mark(Canvas.Mark.PLUS, plus - 2.1F, line - 2.1F, 4.2F, lit ? s.soft() : s.ink());
        if (own) s.dots(c, x + 1.5F * each - 0.4F, line, () -> page.options(guide, s.showX(x + wide), s.showY(y - 1)));
    }

    private void add() {
        switch (kind) {
            case PLACES -> page.search(MapSign.SAVED);
            case GUIDE -> page.choose(Canvas.say("maps.add_place"), place -> guides().add(guide, place));
            default -> page.create();
        }
    }

    /** One card for each of them. @param fixed what its symbol is if that isn't up to the place */
    private float place(Canvas c, Places.Place place, @Nullable MapSign fixed, float y) {
        MapSheet s = sheet;
        MapSign sign = fixed == null ? MapSign.of(phone, place) : fixed;
        float x = s.left + MapSheet.IN, wide = s.wide - 2 * MapSheet.IN, line = y + ROW / 2;
        if (y < s.bottom && y + ROW > s.top) {
            card(c, x, y, wide, () -> page.look(place));
            sign.disc(c, x + 1.9F + THUMB / 2, line, THUMB / 2 - 0.5F);
            s.words(c, fixed == null ? page.title(place) : Canvas.say(fixed == MapSign.HOME ? "maps.home" : "maps.work"), page.about(place), x + 16, line, wide - 27);
            s.dots(c, x + wide - 6, line, () -> page.options(place, kind, guide, s.showX(x + wide - 3), s.showY(line + 3)));
        }
        return y + PITCH;
    }

    private void card(Canvas c, float x, float y, float wide, Runnable action) {
        boolean lit = sheet.tap(c, x, y, wide - 11, ROW, action);
        int color = sheet.card();
        sheet.card(c, x, y, wide, ROW, 5.6F, lit ? Canvas.mix(color, Canvas.INK, 0.06F) : color);
    }

    private void empty(Canvas c, String key, float y) {
        c.firmCentered(Canvas.say(key), sheet.left + sheet.wide / 2, y + 40, 0.4F, sheet.soft());
    }

    private float places(Canvas c, float y) {
        Places.Place home = guides().home(), work = guides().work(), death = Places.death();
        y = home == null ? unset(c, MapSign.HOME, "maps.home", y) : place(c, home, MapSign.HOME, y);
        y = work == null ? unset(c, MapSign.WORK, "maps.work", y) : place(c, work, MapSign.WORK, y);
        if (death != null) y = place(c, death, null, y);
        List<Places.Place> all = new ArrayList<>(page.closest(phone.places.all()));
        // The ones from other worlds come last, as there's no way to them from here.
        for (Places.Place one : phone.places.all()) if (!all.contains(one)) all.add(one);
        for (Places.Place one : all) if (!MapHome.at(home, one) && !MapHome.at(work, one)) y = place(c, one, null, y);
        return y;
    }

    private float unset(Canvas c, MapSign sign, String key, float y) {
        MapSheet s = sheet;
        float x = s.left + MapSheet.IN, wide = s.wide - 2 * MapSheet.IN, line = y + ROW / 2, middle = x + 1.9F + THUMB / 2;
        Runnable add = () -> page.search(sign);
        card(c, x, y, wide, add);
        s.tap(c, x + wide - 11, y, 11, ROW, add);
        c.disc(middle, line, THUMB / 2 - 0.5F, s.dim());
        c.mark(sign.mark, middle - 3, line - 3, 6, s.link());
        s.words(c, Canvas.say(key), "", x + 16, line - 2.05F, wide - 20);
        c.firm(Canvas.say("add"), x + 16, line + 0.95F, 0.3F, s.link());
        return y + PITCH;
    }

    private float recents(Canvas c, float y) {
        List<Places.Place> all = guides().recents();
        if (all.isEmpty()) {
            empty(c, "maps.no_recents", y);
            return y;
        }
        MapSheet s = sheet;
        float x = s.left + MapSheet.IN, wide = s.wide - 2 * MapSheet.IN, row = 12.2F;
        s.card(c, x, y, wide, all.size() * row, 5.5F, s.card());
        for (int i = 0; i < all.size(); i++) {
            Places.Place place = all.get(i);
            float at = y + i * row;
            s.row(c, MapSign.of(phone, place), page.title(place), page.about(place), x, at, wide, row, i == all.size() - 1, () -> page.look(place),
                () -> page.options(place, Kind.RECENTS, null, s.showX(x + wide - 2), s.showY(at + 9)));
        }
        y += all.size() * row + 2;
        boolean lit = s.tap(c, x, y, wide, 10, page::clear);
        s.card(c, x, y, wide, 10, 5, lit ? Canvas.mix(s.card(), Canvas.INK, 0.06F) : s.card());
        c.firmCentered(Canvas.say("maps.clear"), x + wide / 2, y + 5 - 3.5F * 0.34F, 0.34F, Canvas.RED);
        return y + 12;
    }

    private float guides(Canvas c, float y) {
        MapSheet s = sheet;
        Places.Place place = kind == Kind.CHOOSE ? page.picked() : null;
        float x = s.left + MapSheet.IN, wide = s.wide - 2 * MapSheet.IN;
        for (Guides.Guide one : guides().all()) {
            float line = y + ROW / 2;
            if (y < s.bottom && y + ROW > s.top) {
                card(c, x, y, wide, place == null ? () -> page.list(Kind.GUIDE, one) : () -> page.toggle(one, place));
                MapHome.cover(c, page, one, x + 1.9F, line - THUMB / 2, THUMB, THUMB, 2.3F, 0);
                s.words(c, guides().title(one), page.count(one.places.size()), x + 16, line, wide - 27);
                float right = x + wide - 6;
                if (place != null) {
                    boolean has = one.has(place);
                    s.tap(c, x + wide - 11, y, 11, ROW, () -> page.toggle(one, place));
                    if (has) c.disc(right, line, 2.4F, s.link());
                    else c.band(right - 2.4F, line - 2.4F, 4.8F, 4.8F, 2.4F, 0.3F, s.soft());
                    if (has) c.mark(Canvas.Mark.CHECK, right - 1.6F, line - 1.6F, 3.2F, Canvas.WHITE);
                } else if (one != guides().favorites()) s.dots(c, right, line, () -> page.options(one, s.showX(x + wide - 3), s.showY(line + 3)));
            }
            y += PITCH;
        }
        return y;
    }

    private float guide(Canvas c, float y) {
        if (guide.places.isEmpty()) empty(c, "no_places", y);
        for (Places.Place one : guide.places) y = place(c, one, null, y);
        return y;
    }
}
