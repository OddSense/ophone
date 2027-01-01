package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

/** The card of one place: what it is, where it is, and what can be done with it. Pulled down, only its name is left. */
final class MapPlace extends MapPanel {
    private static final float HIGH = 46.4F, BUTTON = 8.7F, PICTURE = 20.4F;
    /** How much of the picture there is, as it only comes once it's known what the place looks like. */
    private float pictured;
    private long last;

    MapPlace(MapsPage page) {
        super(page);
        stop = 1;
    }

    @Override
    float[] stops() {
        return new float[]{MapSheet.LOW + 1, MapSheet.fits(HIGH + (page.around.pictured() ? PICTURE : 0))};
    }

    @Override
    boolean closes() {
        return false;
    }

    @Override
    void closed() {
        page.dropped();
    }

    @Override
    void draw(Canvas c) {
        Places.Place place = page.picked();
        if (place == null) return;
        MapSheet s = sheet;
        boolean saved = MapSign.saved(phone, place) != null, here = place.world().equals(MapsPage.world());
        float middle = s.left + s.wide / 2, y = s.top, line = y + 6.3F;
        s.round(c, Canvas.Mark.SHARE, s.left + 6.3F, line, 3.5F, () -> page.share(place));
        s.round(c, Canvas.Mark.CROSS, s.left + s.wide - 6.3F, line, 3.5F, () -> sheet.close(this));
        String title = page.title(place), where = here ? place.at() : FindMyPage.dimension(place.world()) + "  " + place.at();
        float size = Math.min(0.4F, (s.wide - 24) / c.boldWidth(title)), small = Math.min(0.28F, (s.wide - 24) / c.width(where));
        if (size < 0.3F) {
            size = 0.3F;
            title = c.boldFit(title, size, s.wide - 24);
        }
        c.boldCentered(title, middle, y + 5 - 3.5F * size, size, s.ink());
        c.firmCentered(where, middle, y + 9.1F - 3.5F * small, small, s.soft());

        float from = y + 13.6F, gap = 1.1F, wide = (s.wide - 2 * MapSheet.IN - 2 * gap) / 3, x = s.left + MapSheet.IN;
        boolean home = MapHome.at(phone.places.guides.home(), place);
        button(c, saved ? Canvas.Mark.PENCIL : Canvas.Mark.PLUS, saved ? "rename" : "save", false, x, from, wide, () -> {
            if (saved) page.rename(place);
            else page.save(place);
        });
        button(c, Canvas.Mark.HOUSE, "maps.home", home, x + wide + gap, from, wide, () -> guides().home(home ? null : place));
        button(c, Canvas.Mark.COPY, "copy", false, x + 2 * (wide + gap), from, wide, () -> {
            MinecraftClient.getInstance().keyboard.setClipboard(Pin.of(place, phone.atlas).text());
            phone.island.tell(Canvas.Mark.COPY, Canvas.WHITE, Canvas.say("copied"));
        });

        facts(c, place, here, y + 27.4F);
        long now = System.nanoTime();
        pictured = Phone.toward(pictured, page.around.pictured() ? 1 : 0, Math.min((now - last) / 1e9F, 0.1F) * 8);
        last = now;
        if (page.around.pictured()) c.faint(pictured, () -> page.around.picture(c, s, x, y + 34.7F, s.wide - 2 * MapSheet.IN, PICTURE - 1.4F, 3.7F, page.dark()));

        // What's always within reach, at its lower edge.
        float bar = y + 39.4F + (page.around.pictured() ? PICTURE : 0), high = 7.8F, each = 9, left = s.left + MapSheet.IN;
        s.card(c, left, bar - high / 2, 3 * each, high, high / 2, Canvas.isDark() ? s.mixed(0x24E4F0FF, 0xFF39393C) : s.mixed(0x8CFFFFFF, Canvas.WHITE));
        c.rim(left, bar - high / 2, 3 * each, high, high / 2, 0.8F);
        boolean favorite = guides().favorites().has(place);
        small(c, Canvas.Mark.PLUS, false, left, bar, each, high, () -> page.list(MapList.Kind.CHOOSE, null));
        small(c, favorite ? Canvas.Mark.STAR : Canvas.Mark.STAR_OUT, favorite, left + each, bar, each, high, () -> page.favorite(place));
        float more = left + 2.5F * each;
        boolean lit = s.tap(c, more - each / 2, bar - high / 2, each, high, () -> page.options(place, null, null, s.showX(more), s.showY(bar - high / 2 - 1)));
        for (int i = -1; i <= 1; i++) c.disc(more + i * 1.3F, bar, 0.42F, lit ? s.soft() : s.ink());

        String time = page.time(place);
        if (time.isEmpty()) time = Canvas.say("directions");
        float text = 0.35F, long_ = c.boldWidth(time) * text, go = Math.max(19, long_ + 11), right = s.left + s.wide - MapSheet.IN;
        boolean on = s.tap(c, right - go, bar - high / 2, go, high, () -> page.go(place));
        c.box(right - go, bar - high / 2, go, high, high / 2, on ? 0xFF2F95FF : 0xFF0A7BF2);
        float start = right - go / 2 - (long_ + 4.8F) / 2;
        c.mark(Canvas.Mark.WALK, start, bar - 2.1F, 4.2F, Canvas.WHITE);
        c.bold(time, start + 4.8F, bar - 3.5F * text, text, Canvas.WHITE);
    }

    private void button(Canvas c, Canvas.Mark mark, String key, boolean on, float x, float y, float wide, Runnable action) {
        boolean lit = sheet.tap(c, x, y, wide, BUTTON, action);
        int blue = sheet.link(), fill = on ? blue : Canvas.isDark() ? sheet.mixed(0x4D3A78B4, 0xFF1F2F42) : 0x1F0A7AFF;
        c.box(x, y, wide, BUTTON, 2.7F, lit ? Canvas.mix(fill, blue, 0.18F) : fill);
        int ink = on ? Canvas.isDark() ? 0xFF10202E : Canvas.WHITE : blue;
        c.mark(mark, x + wide / 2 - 1.8F, y + 1.1F, 3.6F, ink);
        c.boldCentered(c.boldFit(Canvas.say(key), 0.26F, wide - 2), x + wide / 2, y + 6.5F - 3.5F * 0.26F, 0.26F, ink);
    }

    private void small(Canvas c, Canvas.Mark mark, boolean on, float x, float y, float wide, float high, Runnable action) {
        boolean lit = sheet.tap(c, x, y - high / 2, wide, high, action);
        c.mark(mark, x + wide / 2 - 1.9F, y - 1.9F, 3.8F, on ? 0xFFFFCC33 : lit ? sheet.soft() : sheet.ink());
    }

    /** Numbers about it next to each other, each with what it means above. */
    private void facts(Canvas c, Places.Place place, boolean here, float y) {
        MapSheet s = sheet;
        var player = MinecraftClient.getInstance().player;
        Integer high = place.y() != null ? place.y() : here ? phone.atlas.top(place.x(), place.z()) : null;
        if (high != null && place.y() == null) high++;
        String[][] all = {
            {"distance", player == null || !here ? "-" : page.far(place)},
            {"maps.direction", player == null || !here ? "-" : way(place, player.getX(), player.getZ())},
            {"maps.height", high == null ? "-" : "Y " + high},
        };
        float[] middles = {0.24F, 0.55F, 0.8F};
        for (int i = 0; i < all.length; i++) {
            float x = s.left + s.wide * middles[i];
            c.boldCentered(Canvas.say(all[i][0]), x, y - 3.5F * 0.25F, 0.25F, s.soft());
            c.boldCentered(c.boldFit(all[i][1], 0.33F, s.wide * 0.32F), x, y + 3.4F - 3.5F * 0.33F, 0.33F, s.ink());
        }
    }

    private static String way(Places.Place place, double x, double z) {
        double turn = Math.toDegrees(Math.atan2(x - place.x() - 0.5, place.z() + 0.5 - z));
        return Canvas.say("way." + Math.floorMod(Math.round(turn / 45), 8));
    }
}
