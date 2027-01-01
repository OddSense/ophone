package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The glass over the map that everything in Maps is on. It floats a little above the edge, and goes with the finger or the wheel between a few heights: only
 * the search, about half of the glass, and all of it. On its way up to that it stops being glass. Its content is as wide as the sheet, so all of it gets
 * a little larger on the way. What's on it changes, but there's never a second one.
 */
final class MapSheet {
    /** As high as the search alone, as half of the glass, and up to the clock. */
    static final float LOW = 13.6F, MIDDLE = 68.9F, FULL = Canvas.HEIGHT - 11.2F;
    /** How far its content is from its sides, how high the search is, and where a list below a title starts. */
    static final float IN = 2.86F, BAR = 7.8F, LIST = 13.6F;
    /** How far it floats from the edges of the glass, at the lowest height and at the others. */
    private static final float EDGE = 1.86F, SIDE = 1.4F, UNDER = 1.5F;
    /** On glass that's as wide as two phones it stays beside the map, this wide. */
    private static final float BESIDE = 78, AWAY = 2;
    private static final float TAP = 2.5F, NOTCH = 14;
    private static final int WHEEL = 160;

    private enum Does { NOTHING, PULLS, SLIDES }

    /** A row that goes to the side. */
    static final class Rail {
        float at, most;
        /** How far it is from one thing to the next, if it stops at each of them. */
        float step;
        private float first, last, to = -1;

        void fit(float length, float room, float step) {
            most = Math.max(0, length - room);
            at = Within.of(at, 0, most);
            this.step = step;
        }

        private void go(float seconds) {
            if (to < 0) return;
            at = Phone.toward(at, Math.min(to, most), seconds * 14);
            if (at == Math.min(to, most)) to = -1;
        }

        /** Goes to the closest thing, or to the next one if it was thrown. @param right how fast, toward its end */
        private void let(float right) {
            if (step <= 0) return;
            float on = at / step;
            to = Within.of((float) (Math.abs(right) > Pull.FLICK ? right > 0 ? Math.ceil(on) : Math.floor(on) : Math.round(on)) * step, 0, most);
        }
    }

    private final MapsPage page;
    private final List<MapPanel> open = new ArrayList<>();
    private final List<Rail> rails = new ArrayList<>();
    private float high = MIDDLE;
    private boolean held;
    /** Where its content is, in its own measure: as wide as the glass, with the sheet's top as it is. */
    float left, wide, top, bottom;
    /** From 0, where it's glass, to 1. */
    float solid;
    /** How much smaller its content is right now than that, and around where. */
    private float size = 1, middle, side, under, round;

    MapSheet(MapsPage page) {
        this.page = page;
    }

    // ---------------------------------------------------------------- what's on it

    MapPanel panel() {
        return open.isEmpty() ? page.base() : open.getLast();
    }

    /** Whether there's something on it that was opened. */
    boolean deep() {
        return !open.isEmpty();
    }

    void show(MapPanel panel) {
        panel.scroll.at = 0;
        open.remove(panel);
        open.add(panel);
    }

    /** One step back. */
    void close(MapPanel panel) {
        if (open.remove(panel)) panel.closed();
    }

    void clear() {
        while (!open.isEmpty()) close(open.getLast());
    }

    // ---------------------------------------------------------------- where it is

    /** How high it is, from its top to the bottom of the glass. */
    float high() {
        return high;
    }

    /** How much of the glass it takes from the map, which never makes room for more than its middle height. */
    float takes() {
        return beside() ? 0 : Math.min(high, MIDDLE);
    }

    static boolean beside() {
        return Canvas.WIDTH > 130;
    }

    /** Where the map isn't covered from the side. */
    static float right() {
        return beside() ? Canvas.X + AWAY + BESIDE : Canvas.X;
    }

    private static float smooth(float part) {
        float x = Math.clamp(part, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float mix(float from, float to, float part) {
        return from + (to - from) * part;
    }

    private void measure() {
        float low = Math.clamp((high - LOW) / (MIDDLE - LOW), 0, 1);
        solid = smooth((high - mix(MIDDLE, FULL, 0.3F)) / (FULL - MIDDLE) / 0.7F);
        top = Canvas.BOTTOM - high;
        if (beside()) {
            side = under = AWAY;
            left = Canvas.X + AWAY;
            wide = BESIDE;
            size = 1;
        } else {
            side = mix(mix(EDGE, SIDE, low), 0, solid);
            under = mix(mix(EDGE, UNDER, low), 0, solid);
            left = Canvas.X;
            wide = Canvas.WIDTH;
            size = (wide - 2 * side) / wide;
        }
        middle = left + wide / 2;
        bottom = top + (high - under) / size;
        round = Math.min(8, (high - under) / 2);
    }

    /** How high it has to be for content that's this high. */
    static float fits(float content) {
        return beside() ? content + AWAY : content * (Canvas.WIDTH - 2 * SIDE) / Canvas.WIDTH + UNDER;
    }

    // ---------------------------------------------------------------- the finger

    private Does does = Does.NOTHING;
    private final Vector2f start = new Vector2f();
    private float from;
    private @Nullable Rail rail;

    boolean has(Vector2f at) {
        float x = beside() ? left : left + side;
        return at.y >= top && at.x >= x && at.x < x + wide - (beside() ? 0 : 2 * side);
    }

    void down(Vector2f at) {
        does = Does.NOTHING;
        start.set(at);
        rail = null;
        for (Rail one : rails) if (at.y >= one.first && at.y < one.last) rail = one;
        if (rail != null) rail.to = -1;
    }

    void drag(Vector2f at) {
        float right = at.x - start.x, down = at.y - start.y;
        if (does == Does.NOTHING) {
            if (rail != null && rail.most > 0 && Math.abs(right) > TAP && Math.abs(right) > Math.abs(down)) {
                does = Does.SLIDES;
                from = rail.at;
            } else if (Math.abs(down) > TAP && Math.abs(down) >= Math.abs(right)) {
                does = Does.PULLS;
                from = high + panel().scroll.at;
                held = true;
            } else return;
            start.set(at);
            return;
        }
        if (does == Does.SLIDES) rail.at = Within.of(from - right, 0, rail.most);
        else pull(from - down);
    }

    /** @param speed of the finger, in the phone's pixels a millisecond */
    void up(Vector2f speed) {
        if (does == Does.SLIDES) rail.let(-speed.x);
        if (does == Does.PULLS) settle(-speed.y);
        does = Does.NOTHING;
    }

    /** Further up than it goes, its list moves. */
    private void pull(float to) {
        MapPanel panel = panel();
        float[] stops = panel.stops();
        float most = stops[stops.length - 1];
        panel.scroll.at = Within.of(to - most, 0, panel.scroll.most);
        high = Math.min(to, most);
        // It's harder to pull where there's nothing.
        if (!panel.closes() && high < stops[0]) high = stops[0] - (stops[0] - high) * 0.25F;
        high = Math.max(high, 4);
    }

    private void settle(float up) {
        held = false;
        MapPanel panel = panel();
        float[] stops = panel.stops();
        int to = 0;
        if (Math.abs(up) > Pull.FLICK) {
            if (up > 0) while (to < stops.length - 1 && stops[to] < high + 0.5F) to++;
            else for (int i = -1; i < stops.length && (i < 0 || stops[i] < high - 0.5F); i++) to = i;
        } else {
            for (int i = 1; i < stops.length; i++) if (Math.abs(stops[i] - high) < Math.abs(stops[to] - high)) to = i;
            if (high < stops[0] * 0.65F) to = -1;
        }
        if (to < 0 && panel.closes() && panel.scroll.at == 0) close(panel);
        else panel.stop = Math.max(0, to);
    }

    private long wheeled;
    private float turned;
    private boolean lists;

    /** @param down in notches */
    void wheel(Vector2f at, float down) {
        long now = Util.getMeasuringTimeMs();
        MapPanel panel = panel();
        float[] stops = panel.stops();
        boolean all = high >= stops[stops.length - 1] - 0.5F;
        if (now - wheeled > WHEEL) {
            turned = 0;
            // Whoever's in a list gets to its top first, and only takes the sheet along from there.
            lists = all && (panel.scroll.at > 0 || down > 0);
        }
        wheeled = now;
        if (lists) {
            panel.scroll.by(down * NOTCH);
            return;
        }
        turned += down * NOTCH;
        held = true;
        pull(high + panel.scroll.at + down * NOTCH);
    }

    void across(Vector2f at, float right) {
        for (Rail one : rails) if (at.y >= one.first && at.y < one.last) {
            one.to = -1;
            one.at = Within.of(one.at + right * NOTCH, 0, one.most);
        }
    }

    // ---------------------------------------------------------------- how it looks

    /** Before the map is drawn, as that makes room for it. */
    void go(float seconds) {
        if (held && does != Does.PULLS && Util.getMeasuringTimeMs() - wheeled > WHEEL) settle(Math.abs(turned) > 5 ? Math.signum(turned) : 0);
        MapPanel panel = panel();
        float[] stops = panel.stops();
        panel.stop = Within.of(panel.stop, 0, stops.length - 1);
        if (!held) high = Phone.toward(high, stops[panel.stop], seconds * 13);
        for (Rail one : rails) one.go(seconds);
        measure();
    }

    static int ground() {
        return Canvas.isDark() ? 0xFF1C1C1E : 0xFFF2F2F5;
    }

    void draw(Canvas c) {
        rails.clear();
        float x = beside() ? left : left + side, width = beside() ? wide : wide - 2 * side, tall = high - under;
        int glass = Canvas.isDark() ? 0xB84C5E74 : 0xB8F1F6FA;
        if (solid > 0.98F) c.box(x, top, width, tall, round, ground());
        else c.glass(x, top, width, tall, round, Canvas.mix(glass, ground(), solid));
        c.clip(top, top + tall);
        c.larger(middle, top, size, () -> {
            c.sides(left, left + wide);
            panel().draw(c);
            clip(c);
            // Where it can be pulled.
            c.box(left + wide / 2 - 5.4F, top + 0.85F, 10.8F, 0.7F, 0.35F, mixed(Canvas.isDark() ? 0x8CB4C6DC : 0x59506070, Canvas.isDark() ? 0xFF59595E : 0xFFBDBDC2));
        });
        c.clip();
        c.sides(Canvas.X, Canvas.RIGHT);
    }

    /** The part of its content that shows. */
    void clip(Canvas c) {
        c.clip(top, bottom);
    }

    /** All below this height. */
    void below(Canvas c, float from) {
        c.clip(Math.max(top, from), bottom);
    }

    /** One color on glass, and another one where it isn't glass anymore. */
    int mixed(int glass, int plain) {
        return Canvas.mix(glass, plain, solid);
    }

    int ink() {
        return Canvas.INK;
    }

    int soft() {
        return Canvas.isDark() ? mixed(0xFFC6D2E0, 0xFF98989F) : mixed(0xFF66727E, 0xFF85858B);
    }

    /** What can be pressed. */
    int link() {
        return Canvas.isDark() ? mixed(0xFF72D3FB, 0xFF3F8FF7) : 0xFF0A7AFF;
    }

    /** A button that's still empty. */
    int dim() {
        return Canvas.isDark() ? mixed(0x5C2E6796, 0xFF1C2937) : mixed(0x332E8CFF, 0xFFDDE9F8);
    }

    int card() {
        return Canvas.isDark() ? mixed(0x1FE4F0FF, 0xFF2C2C2E) : mixed(0xC8FFFFFF, 0xFFFFFFFF);
    }

    int line() {
        return Canvas.isDark() ? mixed(0x26FFFFFF, 0xFF404043) : 0x1F000000;
    }

    /** Something to press on it, wherever it's been moved to. @return whether the mouse is on it */
    boolean tap(Canvas c, float x, float y, float width, float height, Runnable action) {
        Canvas.Spot spot = c.spot(x, y, width, height, action);
        c.spots.removeLast();
        float from = Math.max(x, left), to = Math.min(x + width, left + wide);
        return page.tap(c, new Canvas.Spot(showX(from), showY(spot.y()), (to - from) * size, spot.height() * size, action));
    }

    /** Where something on it is on the glass. */
    float showX(float x) {
        return middle + (x - middle) * size;
    }

    float showY(float y) {
        return top + (y - top) * size;
    }

    /** A row between these heights that goes to the side. */
    void rail(Rail rail, float y, float height) {
        rail.first = showY(Math.max(y, top));
        rail.last = showY(Math.min(y + height, bottom));
        rails.add(rail);
    }

    /** A card, which is cut off by the round corners of the sheet where it goes over its edge. */
    void card(Canvas c, float x, float y, float width, float height, float corner, int color) {
        if (y + height <= bottom) {
            c.beyond(x, y, width, height, corner, color);
            return;
        }
        float bend = round / size, right = left + wide, edge = right - 2.6F, low = bottom - bend * 0.3F, bent = bottom - bend;
        // Only what's close to the side gets into all of the corner. Everywhere else it's as good as straight until shortly above the end.
        piece(c, left, edge, low, x, y, width, height, corner, color);
        piece(c, edge, right, bent, x, y, width, height, corner, color);
        c.part(left, top, wide, bottom - top, bend, Math.max(x, left), Math.max(y, low), Math.min(x + width, edge), bottom, color);
        if (x + width > edge) c.part(left, top, wide, bottom - top, bend, Math.max(x, edge), Math.max(y, bent), Math.min(x + width, right), bottom, color);
    }

    private void piece(Canvas c, float from, float to, float down, float x, float y, float width, float height, float corner, int color) {
        c.clip(top, down);
        c.sides(from, to);
        if (y < down) c.beyond(x, y, width, height, corner, color);
        c.sides(left, left + wide);
        clip(c);
    }

    /** The title of a list with the way out of it. */
    void title(Canvas c, String title, String more, Runnable away) {
        float y = top + 7.2F;
        // What moves below it fades away.
        int ground = ground();
        if (solid > 0.5F) c.fade(left, top + LIST - 1.6F, wide, 2.6F, 0, ground, ground & 0xFFFFFF);
        float size = 0.58F, room = wide - 20;
        c.firmBold(c.boldFit(title, size, room), left + 3.7F, y - (more.isEmpty() ? 3.5F : 5.5F) * size, size, ink());
        if (!more.isEmpty()) c.firm(more, left + 3.7F, y + 2.3F, 0.28F, soft());
        round(c, Canvas.Mark.CROSS, left + wide - 7.2F, y, 4, away);
    }

    /** A round button. */
    void round(Canvas c, Canvas.Mark mark, float x, float y, float radius, Runnable action) {
        boolean lit = tap(c, x - radius - 1, y - radius - 1, 2 * radius + 2, 2 * radius + 2, action);
        c.disc(x, y, radius, Canvas.isDark() ? lit ? 0x40FFFFFF : mixed(0x24E4F0FF, 0xFF39393C) : lit ? 0x24000000 : mixed(0x17203040, 0xFFFFFFFF));
        c.rim(x - radius, y - radius, 2 * radius, 2 * radius, radius, 0.7F);
        float size = radius * 1.12F;
        c.mark(mark, x - size / 2, y - size / 2, size, ink());
    }

    /** One place in a list. @param more opens what can be done with it, or null for nothing */
    void row(Canvas c, MapSign sign, String title, String under, float x, float y, float width, float height, boolean last, Runnable action, @Nullable Runnable more) {
        if (y > bottom || y + height < top) return;
        boolean lit = tap(c, x, y, width - (more == null ? 0 : 10), height, action);
        float line = y + height / 2, words = x + 10.8F, room = x + width - words - (more == null ? 3 : 10);
        if (lit) c.box(x + 0.8F, y + 0.6F, width - 1.6F, height - 1.2F, 3.6F, Canvas.isDark() ? 0x14FFFFFF : 0x0D000000);
        // One in the sheet's round corner ends there.
        float bend = round / size, deep = Math.clamp(line + 2.2F - bottom + bend, 0, bend), bent = bend - (float) Math.sqrt(bend * bend - deep * deep);
        c.sides(left + bent, left + wide - bent);
        sign.disc(c, x + 5.7F, line, 2.85F);
        c.sides(left, left + wide);
        words(c, title, under, words, line, room);
        if (more != null) dots(c, x + width - 5.4F, line, more);
        if (!last) c.rect(words, y + height - 0.1F, x + width - IN - words, 0.2F, line());
    }

    /** A microphone made of lines. */
    static void mic(Canvas c, float x, float y, int color) {
        c.band(x - 0.62F, y - 1.6F, 1.24F, 2.2F, 0.62F, 0.3F, color);
        float[] bow = new float[2 * 13];
        for (int i = 0; i < 13; i++) {
            double turn = Math.PI * (i - 0.6) / 10.8;
            bow[2 * i] = x - 1.14F * (float) Math.cos(turn);
            bow[2 * i + 1] = y - 0.05F + 1.14F * (float) Math.sin(turn);
        }
        c.path(bow, 0.3F, false, color);
        c.line(x, y + 1.1F, x, y + 1.72F, 0.3F, color);
        c.line(x - 0.66F, y + 1.72F, x + 0.66F, y + 1.72F, 0.3F, color);
    }

    void words(Canvas c, String title, String under, float x, float line, float room) {
        float size = 0.31F, small = 0.285F;
        c.firmBold(c.boldFit(title, size, room), x, line - (under.isEmpty() ? 3.5F * size : 3.15F), size, ink());
        if (!under.isEmpty()) c.firm(c.fit(under, small, room), x, line + 0.95F, small, soft());
    }

    void dots(Canvas c, float x, float y, Runnable action) {
        boolean lit = tap(c, x - 4.6F, y - 5, 9.2F, 10, action);
        for (int i = -1; i <= 1; i++) c.disc(x + i * 1.3F, y, 0.4F, lit ? soft() : ink());
    }
}
