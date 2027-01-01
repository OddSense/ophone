package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;

/**
 * Look Around in Maps. The button with the binoculars is only there if somebody has been at the middle of the map. It opens a small window that goes along
 * with the map, and from there, or from the picture on a place's card, it fills the glass. All of them show the same camera, so there's always only one of
 * these at a time, and a window grows without anything in it jumping.
 */
final class AroundView {
    private static final float BUTTON = 8.7F, SIDE = 3.9F, GAP = 3, WIDE = 41, HIGH = 29, ROUND = 4.4F;
    /** How long the map has to stay where it is, and how far the camera has to be away from its middle before it goes there. */
    private static final long RESTS = 220_000_000L, ASKS = 200_000_000L;
    private static final double AWAY = 1.5;
    /** How near a place has to be for its name to be the one of where the camera is. */
    private static final double NAMED = 20;

    private final MapsPage page;
    final Around around;
    private final Bloom window = new Bloom(), whole = new Bloom();
    private boolean open, large;
    /** What the camera was sent to: a place that has a card, or wherever the middle of the map was. */
    private Places.@Nullable Place card, askedFor;
    private double sentX = Double.NaN, sentZ;
    private Bloom.Plate button = Bloom.Plate.disc(0, 0, BUTTON), small = button, source = button, now = button;
    private boolean fromCard, known, pictured;
    private float shown;
    private long asked, moved, last;

    AroundView(MapsPage page) {
        this.page = page;
        around = new Around(page.phone.grounds);
    }

    void close() {
        open = large = false;
        window.hide();
        whole.hide();
        card = null;
        sentX = Double.NaN;
        known = pictured = false;
        shown = 0;
        around.close();
    }

    /** One step back. */
    boolean back() {
        if (large) {
            if (fromCard) leave();
            else shrink();
        } else if (open) open = false;
        else return false;
        return true;
    }

    /** Whether it has all of the glass, or is just getting it. */
    boolean large() {
        return large;
    }

    /** How much of the glass it covers, from 0 to 1. */
    float covers() {
        return whole.shows() ? Math.clamp(whole.size(), 0, 1) : 0;
    }

    /** Whether the card of a place has a picture of it. */
    boolean pictured() {
        return pictured;
    }

    // ---------------------------------------------------------------- where the camera is

    /** Before anything is drawn. */
    void go(float seconds) {
        long time = System.nanoTime();
        Places.Place place = page.shown();
        // For a card that just came right away, so nothing on it moves anymore when somebody wants to press it.
        if (time - asked > ASKS || place != null && !place.equals(askedFor)) {
            asked = time;
            double[] middle = page.center();
            known = middle != null && around.knows(MapsPage.world(), middle[0], middle[1]);
            pictured = place != null && around.knows(place.world(), place.x(), place.z()) && !(place.equals(card) && around.lost());
            if (place == null || !around.waits(place.world(), place.x(), place.z())) askedFor = place;
        }
        if (place == null) pictured = false;
        if (!page.rests()) moved = time;
        if (!large && !whole.shows()) {
            if (pictured) {
                if (!place.equals(card)) {
                    card = place;
                    sentX = Double.NaN;
                    around.zoom = 1;
                    around.go(place.world(), place.x() + 0.5, place.z() + 0.5, null);
                }
            } else if (place == null && open) middle(time);
            else if (place == null && !window.shows() && (card != null || !Double.isNaN(sentX))) {
                // Nobody's looking anymore.
                card = null;
                sentX = Double.NaN;
                around.close();
            }
        }
        if (spin.lengthSquared() > 1e-6F && !grabbed) {
            around.turn(spin.x * seconds * 1000, spin.y * seconds * 1000, now.wide());
            spin.mul((float) Math.exp(-5.5F * seconds));
        }
        if (open || large || pictured || window.shows() || whole.shows()) around.move();
    }

    private void middle(long time) {
        double[] middle = page.center();
        if (middle == null) return;
        boolean first = Double.isNaN(sentX);
        // While the player walks along with the map it's enough to follow every now and then.
        if (!first && (Math.hypot(middle[0] - sentX, middle[1] - sentZ) < AWAY || time - moved < RESTS && time - last < 1_500_000_000L)) return;
        last = time;
        card = null;
        sentX = middle[0];
        sentZ = middle[1];
        around.go(MapsPage.world(), sentX, sentZ, first ? null : Float.valueOf(around.yaw));
    }

    private void expand(Bloom.Plate from, boolean fromCard) {
        source = from;
        this.fromCard = fromCard;
        large = true;
        spin.set(0, 0);
    }

    /** Back into the window it came from. The map goes along to where the camera is now. */
    private void shrink() {
        large = false;
        around.zoom = 1;
        Vector3f feet = around.feet();
        if (feet == null || fromCard || Math.hypot(feet.x - sentX, feet.z - sentZ) < AWAY) return;
        sentX = feet.x;
        sentZ = feet.z;
        page.center(feet.x, feet.z);
    }

    private void leave() {
        if (!fromCard) {
            shrink();
            open = false;
            window.hide();
            source = button;
            return;
        }
        large = false;
        // The picture on the card is always the one of the place.
        card = null;
    }

    // ---------------------------------------------------------------- the finger

    private boolean grabbed;
    private final Vector2f spin = new Vector2f();

    private static boolean in(Bloom.Plate on, Vector2f at) {
        return at.x >= on.x() && at.x < on.x() + on.wide() && at.y >= on.y() && at.y < on.y() + on.high();
    }

    boolean has(Vector2f at) {
        return large || window.ready() && in(small, at) && !page.sheet.has(at);
    }

    /** @return whether the finger has to do with this */
    boolean down(Vector2f at) {
        grabbed = has(at);
        if (grabbed) spin.set(0, 0);
        return grabbed;
    }

    void drag(float right, float down) {
        around.turn(right, down, now.wide());
    }

    /** @param speed in the phone's pixels a millisecond, or null if it was only a click */
    void up(Vector2f at, @Nullable Vector2f speed) {
        grabbed = false;
        if (speed != null) spin.set(speed);
        else if (large) {
            Vector3f ground = around.aim(at, now);
            if (ground != null) around.walk(ground);
        }
    }

    void wheel(double down) {
        around.closer((float) Math.pow(1.15, -down));
    }

    // ---------------------------------------------------------------- on the map

    /** The button, or the window that it opens, above the sheet. */
    void map(Canvas c, float seconds, float dark) {
        MapSheet sheet = page.sheet;
        float left = MapSheet.right() + SIDE, bottom = MapSheet.beside() ? Canvas.BOTTOM - SIDE : Canvas.BOTTOM - sheet.takes() - GAP;
        button = new Bloom.Plate(left, bottom - BUTTON, BUTTON, BUTTON, BUTTON / 2);
        small = new Bloom.Plate(left, bottom - HIGH, WIDE, HIGH, ROUND);
        // A place that has a picture on its card doesn't need another one next to it.
        boolean room = (sheet.solid <= 0.9F || MapSheet.beside()) && page.shown() == null;
        shown = Phone.toward(shown, known && room && !open ? 1 : 0, seconds * 9);
        boolean grows = window.go(open && room);
        if (!fromCard && whole.shows()) {
            // On its way back it goes to where the window is now.
            if (open) source = small;
            return;
        }
        if (shown > 0 && !grows) {
            float size = 0.7F + 0.3F * shown;
            c.larger(left + BUTTON / 2, bottom - BUTTON / 2, size, () -> c.faint(shown, () -> {
                boolean lit = page.tap(c, new Canvas.Spot(left - 1, bottom - BUTTON - 1, BUTTON + 2, BUTTON + 2, () -> open = true));
                c.glass(button.x(), button.y(), BUTTON, BUTTON, BUTTON / 2, MapsPage.glass(lit));
                c.mark(Canvas.Mark.BINOCULARS, left + BUTTON / 2 - 2.25F, bottom - BUTTON / 2 - 2.25F, 4.5F, Canvas.INK);
            }));
        }
        if (!grows) return;
        now = button.to(small, window.size());
        float seen = window.part(0, 0.25F);
        if (!Canvas.bare) for (float soft = 0.5F; soft < 3; soft += 0.6F) c.box(now.x() - soft, now.y() - soft + 0.6F, now.wide() + 2 * soft, now.high() + 2 * soft, now.round() + soft, Math.round(0x0B * seen) << 24);
        around.draw(c, now, dark, Math.round(255 * seen) << 24 | 0xFFFFFF);
        c.rim(now.x(), now.y(), now.wide(), now.high(), now.round(), 1);
        float written = window.part(0.6F, 1);
        if (written == 0) return;
        if (window.ready()) page.tap(c, new Canvas.Spot(small.x(), small.y(), small.wide(), small.high(), () -> expand(small, false)));
        c.faint(written, () -> {
            if (around.lost()) nowhere(c, now);
            dot(c, Canvas.Mark.CROSS, now.x() + 4.2F, now.y() + 4.2F, () -> open = false);
            dot(c, Canvas.Mark.EXPAND, now.x() + now.wide() - 4.2F, now.y() + 4.2F, () -> expand(small, false));
        });
    }

    private static void nowhere(Canvas c, Bloom.Plate on) {
        c.boldCentered(Canvas.say("maps.no_look"), on.x() + on.wide() / 2, on.y() + on.high() / 2 - 3.5F * 0.3F, 0.3F, Canvas.WHITE);
    }

    /** A small round button on a picture. */
    private void dot(Canvas c, Canvas.Mark mark, float x, float y, Runnable action) {
        boolean lit = page.tap(c, new Canvas.Spot(x - 3.6F, y - 3.6F, 7.2F, 7.2F, action));
        c.disc(x, y, 2.5F, lit ? 0xA0000000 : 0x70000000);
        c.mark(mark, x - 1.45F, y - 1.45F, 2.9F, Canvas.WHITE);
    }

    /** Where the camera is on the map and which way it looks, as long as there's a window. */
    void marker(Canvas c, float x, float y) {
        float size = page.shown() == null ? window.part(0.1F, 1) : 0;
        if (size == 0) return;
        c.larger(x, y, size, () -> {
            c.turned(Art.BEAM, x, y, 8.6F, (around.yaw + 180) / 360);
            for (float soft = 0.75F; soft > 0.1F; soft -= 0.25F) c.disc(x, y + 0.1F, 2.9F + soft, 0x12000000);
            c.disc(x, y, 2.9F, Canvas.WHITE);
            c.disc(x, y, 2.4F, 0xFF12A5B5);
            c.mark(Canvas.Mark.BINOCULARS, x - 1.5F, y - 1.5F, 3, Canvas.WHITE);
        });
    }

    // ---------------------------------------------------------------- on a place's card

    /** In the measure of the sheet, which can be a little smaller than the glass. */
    void picture(Canvas c, MapSheet sheet, float x, float y, float wide, float high, float round, float dark) {
        boolean lit = sheet.tap(c, x, y, wide, high, () -> expand(new Bloom.Plate(sheet.showX(x), sheet.showY(y), sheet.showX(x + wide) - sheet.showX(x), sheet.showY(y + high) - sheet.showY(y), round), true));
        if (fromCard && whole.shows()) {
            c.box(x, y, wide, high, round, sheet.card());
            return;
        }
        Bloom.Plate on = new Bloom.Plate(x, y, wide, high, round);
        around.draw(c, on, dark, Canvas.WHITE);
        c.fade(x, y + high - 9, wide, 9, 0, 0x00000000, 0x59000000);
        if (lit) c.box(x, y, wide, high, round, 0x1FFFFFFF);
        c.rim(x, y, wide, high, round, 0.7F);
        c.mark(Canvas.Mark.BINOCULARS, x + 2.4F, y + high - 5.5F, 3.5F, Canvas.WHITE);
        c.firmBold(Canvas.say("maps.look"), x + 7, y + high - 3.75F - 3.5F * 0.29F, 0.29F, Canvas.WHITE);
    }

    // ---------------------------------------------------------------- all of the glass

    /** Over everything else of the page. */
    void whole(Canvas c, float seconds, float dark) {
        if (!whole.go(large)) return;
        page.cover();
        float size = Math.clamp(whole.size(), 0, 1), seen = whole.part(0.55F, 1);
        Bloom.Plate glass = new Bloom.Plate(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, size == 1 ? 0 : Canvas.ROUND);
        now = size == 1 ? glass : source.to(glass, size);
        around.draw(c, now, dark, Canvas.WHITE);
        if (seen == 0) return;
        c.faint(seen, () -> {
            if (around.lost()) nowhere(c, now);
            aim(c);
            c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Pose.STATUS + 16, 0, 0x66000000, 0x40000000, 0x00000000);
            float line = Canvas.TOP + 5.8F;
            if (!fromCard) round(c, Canvas.Mark.CONTRACT, Canvas.X + SIDE + BUTTON / 2, line, this::shrink);
            round(c, Canvas.Mark.CROSS, Canvas.RIGHT - SIDE - BUTTON / 2, line, this::leave);
            about(c);
        });
    }

    private void round(Canvas c, Canvas.Mark mark, float x, float y, Runnable action) {
        boolean lit = page.tap(c, new Canvas.Spot(x - BUTTON / 2 - 1, y - BUTTON / 2 - 1, BUTTON + 2, BUTTON + 2, action));
        c.glass(x - BUTTON / 2, y - BUTTON / 2, BUTTON, BUTTON, BUTTON / 2, MapsPage.glass(lit));
        c.mark(mark, x - 2.1F, y - 2.1F, 4.2F, Canvas.INK);
    }

    /** A ring on the ground that the mouse is on, which is where a click goes to. */
    private void aim(Canvas c) {
        if (Canvas.bare || c.mouse == null || grabbed || !large || page.over(c.mouse)) return;
        Vector3f ground = around.aim(c.mouse, now);
        if (ground == null) return;
        int count = 28;
        float[] line = new float[2 * count];
        for (int i = 0; i < count; i++) {
            double turn = 2 * Math.PI * i / count;
            Vector2f at = around.show(new Vector3f(ground.x + 0.42F * (float) Math.cos(turn), ground.y + 0.03F, ground.z + 0.42F * (float) Math.sin(turn)), now);
            if (at == null) return;
            line[2 * i] = at.x;
            line[2 * i + 1] = at.y;
        }
        int[] fill = new int[3 * (count - 2)];
        for (int i = 0; i < count - 2; i++) {
            fill[3 * i + 1] = i + 1;
            fill[3 * i + 2] = i + 2;
        }
        c.mesh(line, fill, 0x47FFFFFF);
        c.path(line, 0.42F, true, 0xF0FFFFFF);
    }

    /** Where this is, and how long ago somebody saw it. */
    private void about(Canvas c) {
        Vector3f feet = around.feet();
        if (feet == null) return;
        float wide = Math.min(Canvas.WIDTH - 2 * SIDE, 74), high = 12.6F, x = Canvas.MIDDLE - wide / 2, y = Canvas.END - 1.5F - high, line = y + high / 2;
        c.glass(x, y, wide, high, high / 2, MapsPage.glass(false));
        int px = (int) Math.floor(feet.x), pz = (int) Math.floor(feet.z);
        String title = fromCard && page.shown() != null && page.shown().far(feet.x, feet.z) < NAMED ? page.title(page.shown()) : page.named(around.world(), feet.x, feet.z, NAMED);
        if (title == null) title = Canvas.say("maps.look");
        String way = Canvas.say("way." + Math.floorMod(Math.round(around.yaw / 45), 8)), seen = seen();
        float size = 0.35F, under = 0.275F, room = wide - 16;
        c.firmBold(c.boldFit(title, size, room), x + 5.4F, line - 3.5F, size, Canvas.INK);
        c.firm(c.fit(px + ", " + pz + (seen.isEmpty() ? "" : "  " + seen), under, room), x + 5.4F, line + 1, under, Canvas.isDark() ? 0xFFC6D2E0 : 0xFF56626E);
        c.boldCentered(way, x + wide - 7.4F, line - 3.5F * 0.42F, 0.42F, Canvas.INK);
    }

    private String seen() {
        if (around.rough()) return Canvas.say("maps.seen_above");
        int seen = around.seen();
        if (seen == 0) return "";
        var day = Instant.ofEpochSecond(seen * 60L).atZone(ZoneId.systemDefault()).toLocalDate();
        var today = java.time.LocalDate.now();
        return Canvas.say("maps.seen", !day.isBefore(today) ? Canvas.say("today") : day.equals(today.minusDays(1)) ? Canvas.say("yesterday") : Shelf.date(day));
    }
}
