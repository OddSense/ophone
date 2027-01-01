package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The controls that come down from the top right, on the softened picture of whatever was open. Everything sits on a grid that's four wide, and can be
 * moved, resized, removed, and added, like on an iPhone.
 */
final class Controls {
    /** Measured on a real one: how large a control is, how far apart they are, and where the first one starts. */
    static final float UNIT = 12.55F, GAP = 2.76F, STEP = UNIT + GAP, TOP = Canvas.Y + 23.7F;
    static float LEFT;

    static {
        Canvas.fit(() -> LEFT = Canvas.MIDDLE - (4 * UNIT + 3 * GAP) / 2);
    }

    private static final int GLASS = 0x4DB4B4C8, LIT = 0x73C8C8DC;
    private static final int HOLD = 450;
    private final Phone phone;
    private final Page.Scroll scroll = new Page.Scroll();
    private boolean editing;
    /** The list of everything that can be added. */
    private boolean adding;
    private final Pull sheet = new Pull();
    private final Page.Scroll list = new Page.Scroll();
    /** How one is drawn on its way to its place: also how large, how far it's lifted, and how much of it is there. */
    private static final class Drawn {
        private float x, y, wide, high, lift, there = 1;
    }

    private final Map<Look.Tile, Drawn> drawn = new IdentityHashMap<>();
    /** Taken away, and still getting smaller. */
    private final Map<Look.Tile, Drawn> gone = new IdentityHashMap<>();
    /** How much it looks like it can be changed. */
    private float edits;
    /** The one that has just been added gets a look first. */
    private boolean reveals;

    private Look.@Nullable Tile held, touched, pulled;
    private float grabX, grabY;
    private final Vector2f finger = new Vector2f(), start = new Vector2f();
    private long since, swapped;
    /** Whether holding it has just started this, so letting go doesn't mean anything. */
    private boolean began;
    private boolean down, moved, slides;
    /** How far the sliders show, which follows what they're set to. */
    private float loud, bright = 1;

    Controls(Phone phone) {
        this.phone = phone;
    }

    // ---------------------------------------------------------------- where everything is

    private record Seat(Look.Tile tile, float x, float y) {
        float wide() {
            return tile.wide * STEP - GAP;
        }

        float high() {
            return tile.high * STEP - GAP;
        }

        boolean has(Vector2f at) {
            return has(at, 0);
        }

        /** @param more how far next to it still counts */
        boolean has(Vector2f at, float more) {
            return at.x >= x - more && at.x < x + wide() + more && at.y >= y - more && at.y < y + high() + more;
        }

        /** The corner it's pulled at to make it larger. */
        boolean corner(Vector2f at) {
            return tile.what.sizes().length > 1 && at.x >= x + wide() - 4.5F && at.x < x + wide() + 2.5F && at.y >= y + high() - 4.5F && at.y < y + high() + 2.5F;
        }
    }

    /** One after the other, each in the first place it fits. Gaps are filled by the next one that's small enough. */
    static List<int[]> places(List<Look.Tile> tiles) {
        List<int[]> places = new ArrayList<>();
        List<boolean[]> rows = new ArrayList<>();
        for (Look.Tile tile : tiles) {
            search:
            for (int y = 0; ; y++) {
                while (rows.size() < y + tile.high) rows.add(new boolean[4]);
                for (int x = 0; x + tile.wide <= 4; x++) {
                    boolean free = true;
                    for (int i = 0; i < tile.wide * tile.high && free; i++) free = !rows.get(y + i / tile.wide)[x + i % tile.wide];
                    if (!free) continue;
                    for (int i = 0; i < tile.wide * tile.high; i++) rows.get(y + i / tile.wide)[x + i % tile.wide] = true;
                    places.add(new int[]{x, y});
                    break search;
                }
            }
        }
        return places;
    }

    private List<Seat> seats() {
        List<Look.Tile> tiles = phone.look().controls;
        List<int[]> places = places(tiles);
        List<Seat> seats = new ArrayList<>();
        for (int i = 0; i < tiles.size(); i++) seats.add(new Seat(tiles.get(i), LEFT + places.get(i)[0] * STEP, TOP + places.get(i)[1] * STEP - scroll.at));
        return seats;
    }

    // ---------------------------------------------------------------- the finger

    boolean editing() {
        return editing;
    }

    /** The panel is new or gone. */
    void rest() {
        editing = adding = down = slides = began = reveals = false;
        held = touched = pulled = null;
        edits = 0;
        gone.clear();
        drawn.clear();
        scroll.at = 0;
    }

    /** @return whether the finger is on something that moves, so nothing else gets it */
    boolean down(Vector2f at) {
        start.set(at);
        finger.set(at);
        since = Util.getMeasuringTimeMs();
        down = true;
        moved = slides = began = reveals = false;
        touched = pulled = null;
        if (adding) return false;
        List<Seat> all = seats();
        if (editing) {
            // A little next to one still means that one.
            for (Seat seat : all) if (seat.has(at, GAP / 2)) touched = seat.tile;
            for (Seat seat : all) if (seat.corner(at)) pulled = touched = seat.tile;
            return touched != null;
        }
        for (Seat seat : all) if (seat.has(at)) touched = seat.tile;
        slides = touched != null && (touched.what == Control.VOLUME || touched.what == Control.BRIGHTNESS);
        return slides;
    }

    /** Whether one's under the finger since it has been held, and goes wherever that goes. */
    boolean holds() {
        return began;
    }

    void drag(Vector2f at) {
        float up = finger.y - at.y;
        finger.set(at);
        if (adding) {
            list.by(up);
            return;
        }
        if (at.distance(start) > 2) moved = true;
        if (pulled != null) {
            if (moved) resize();
        } else if (editing && held == null && touched != null && moved) lift();
        if (slides && !editing) slide(up);
    }

    /** @return whether that's all it was, so it isn't a tap on anything */
    boolean up(Vector2f at) {
        boolean used = began;
        if (pulled != null && !moved) next(pulled);
        if (held != null || pulled != null) phone.settings.changed();
        held = touched = pulled = null;
        down = slides = began = false;
        return used;
    }

    /** What it's held at stays under the finger. */
    private void lift() {
        for (Seat seat : seats()) if (seat.tile == touched) {
            held = touched;
            grabX = Within.of(finger.x - seat.x, 0, seat.wide());
            grabY = Within.of(finger.y - seat.y, 0, seat.high());
        }
    }

    private static void next(Look.Tile tile) {
        int[][] sizes = tile.what.sizes();
        int next = 0;
        for (int i = 0; i < sizes.length; i++) if (sizes[i][0] == tile.wide && sizes[i][1] == tile.high) next = (i + 1) % sizes.length;
        tile.wide = sizes[next][0];
        tile.high = sizes[next][1];
    }

    /** Whichever size is the closest to where the corner has been pulled. */
    private void resize() {
        for (Seat seat : seats()) {
            if (seat.tile != pulled) continue;
            float wide = finger.x - seat.x, high = finger.y - seat.y, least = Float.MAX_VALUE;
            int[] best = null;
            for (int[] size : pulled.what.sizes()) {
                // The one it has already is a little closer, so it doesn't go back and forth in between.
                float far = Math.abs(size[0] * STEP - GAP - wide) + Math.abs(size[1] * STEP - GAP - high) - (size[0] == pulled.wide && size[1] == pulled.high ? 2 : 0);
                if (far >= least) continue;
                least = far;
                best = size;
            }
            if (best == null) return;
            pulled.wide = best[0];
            pulled.high = best[1];
            return;
        }
    }

    /** By as much as the finger moves, so nothing jumps when it comes down somewhere else. */
    private void slide(float up) {
        float by = up / (2 * STEP - GAP);
        if (touched.what == Control.VOLUME) phone.settings.volume(phone.settings.volume() + by);
        else {
            phone.look().brightness = Math.clamp(phone.look().brightness + by, 0, 1);
            phone.settings.changed();
        }
    }

    void wheel(Vector2f at, float up) {
        if (adding) {
            list.by(-up * 14);
            return;
        }
        for (Seat seat : seats()) {
            if (!seat.has(at) || seat.tile.what != Control.VOLUME && seat.tile.what != Control.BRIGHTNESS) continue;
            touched = seat.tile;
            slide(up * 2);
            touched = null;
            return;
        }
        if (scroll.most > 0) scroll.by(-up * 14);
        else phone.settings.volume(phone.settings.volume() + up * Settings.STEP);
    }

    boolean slides() {
        return adding || scroll.most > 0;
    }

    void slideBy(float by) {
        if (adding) list.by(by);
        else scroll.by(by);
    }

    /** One step back, or false if there's none. */
    boolean back() {
        if (adding) adding = false;
        else if (editing) editing = false;
        else return false;
        return true;
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        long now = Util.getMeasuringTimeMs();
        if (down && !moved && !editing && !adding && !slides && now - since > HOLD) {
            editing = began = true;
            if (touched != null) lift();
        }
        loud = Phone.toward(loud, phone.settings.muted() ? 0 : phone.settings.volume(), seconds * 22);
        bright = Phone.toward(bright, phone.look().brightness, seconds * 22);
        edits = Phone.toward(edits, editing ? 1 : 0, seconds * 12);
        sheet.go(adding, seconds * 15);
        if (held != null) {
            // At the upper and the lower end everything moves on below it.
            if (scroll.most > 0) scroll.by((finger.y > Canvas.END - 12 ? 55 : finger.y < TOP + 6 ? -55 : 0) * seconds);
            reorder(now);
        }

        top(c);
        List<Seat> all = seats();
        float length = 0;
        for (Seat seat : all) length = Math.max(length, seat.y + seat.high() + scroll.at - TOP);
        scroll.fit(length + (editing ? 20 : 6), Canvas.END - TOP);
        if (reveals) {
            scroll.by((scroll.most - scroll.at) * Math.min(1, seconds * 10));
            if (scroll.most - scroll.at < 0.2F) reveals = false;
        }
        c.clip(TOP - 3, Canvas.BOTTOM);
        for (var one : List.copyOf(gone.entrySet())) {
            Drawn at = one.getValue();
            at.there = Phone.toward(at.there, 0, seconds * 18);
            if (at.there < 0.05F) gone.remove(one.getKey());
            else put(c, one.getKey(), at, now);
        }
        for (Seat seat : all) {
            Drawn at = drawn.get(seat.tile);
            if (at == null) {
                drawn.put(seat.tile, at = new Drawn());
                at.x = seat.x;
                at.y = seat.y + scroll.at;
                at.wide = seat.wide();
                at.high = seat.high();
                at.there = reveals ? 0 : 1;
            }
            at.there = Phone.toward(at.there, 1, seconds * 14);
            at.lift = Phone.toward(at.lift, seat.tile == held ? 1 : 0, seconds * 16);
            float wide = seat.wide(), high = seat.high();
            if (seat.tile == pulled && moved) {
                // It gives in a little on the way to the next size.
                wide += Math.clamp((finger.x - seat.x - wide) * 0.3F, -5, 5);
                if (seat.tile.what != Control.MUSIC) high += Math.clamp((finger.y - seat.y - high) * 0.12F, -1.5F, 1.5F);
            }
            at.wide = Phone.toward(at.wide, wide, seconds * 18);
            at.high = Phone.toward(at.high, high, seconds * 18);
            if (seat.tile == held) continue;
            at.x = Phone.toward(at.x, seat.x, seconds * 14);
            at.y = Phone.toward(at.y, seat.y + scroll.at, seconds * 14);
            // One that's still on its way down is above the others.
            if (at.lift < 0.02F) put(c, seat.tile, at, now);
        }
        for (Seat seat : all) if (seat.tile != held && drawn.get(seat.tile).lift >= 0.02F) put(c, seat.tile, drawn.get(seat.tile), now);
        c.clip();
        if (held != null) {
            Drawn at = drawn.get(held);
            at.x = finger.x - grabX;
            at.y = finger.y - grabY + scroll.at;
            put(c, held, at, now);
        }
        if (editing && held == null && !adding) {
            String text = Canvas.say("add_control");
            float wide = c.boldWidth(text) * 0.4F + 15, x = Canvas.MIDDLE - wide / 2, y = Canvas.BOTTOM - 15;
            boolean lit = c.lit(c.spot(x, y, wide, 9, () -> adding = true));
            c.glass(x, y, wide, 9, 4.5F, lit ? LIT : GLASS);
            c.mark(Canvas.Mark.PLUS, x + 3, y + 2.2F, 4.6F, Canvas.WHITE);
            c.bold(text, x + 9.5F, y + 3.1F, 0.4F, Canvas.WHITE);
        }
        if (sheet.part > 0) gallery(c);
    }

    /** One of them with everything that's on it, a little turned and larger or smaller around its middle. */
    private void put(Canvas c, Look.Tile tile, Drawn at, long now) {
        float y = at.y - scroll.at;
        if (y > Canvas.BOTTOM || y + at.high < TOP - 3 && tile != held) return;
        float turn = edits * (1 - at.lift) * (float) Math.sin(now / 45.0 + System.identityHashCode(tile) % 60) * 0.012F / Math.max(1, tile.wide), size = (1 + 0.08F * at.lift) * at.there;
        float middleX = at.x + at.wide / 2, middleY = y + at.high / 2;
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + middleX * (1 - size) * was.size(), was.y() + middleY * (1 - size) * was.size(), size * was.size(), middleX, middleY, (float) Math.cos(turn), (float) Math.sin(turn)));
        tile(c, tile, at.x, y, at.wide, at.high);
        if (edits > 0.02F) handles(c, tile, at, y, edits * (1 - at.lift));
        c.paint.shift(was);
    }

    /** What's held goes to the place in the row that's the closest to where it is now, wherever the others have to go for that. */
    private void reorder(long now) {
        if (now - swapped < 90) return;
        List<Look.Tile> tiles = phone.look().controls;
        int from = tiles.indexOf(held), best = from;
        if (from < 0) return;
        List<Look.Tile> rest = new ArrayList<>(tiles);
        rest.remove(from);
        float x = finger.x - grabX, y = finger.y - grabY + scroll.at, least = far(tiles, from, x, y);
        // It has to be worth it, or it would go back and forth between two of them.
        float most = least - 3;
        for (int i = 0; i <= rest.size(); i++) {
            if (i == from) continue;
            List<Look.Tile> other = new ArrayList<>(rest);
            other.add(i, held);
            float far = far(other, i, x, y);
            if (far > most || far > least + 0.1F || Math.abs(far - least) <= 0.1F && Math.abs(i - from) >= Math.abs(best - from)) continue;
            least = far;
            best = i;
        }
        if (best == from) return;
        tiles.remove(from);
        tiles.add(best, held);
        swapped = now;
    }

    /** How far one of them would be from there. */
    private static float far(List<Look.Tile> tiles, int which, float x, float y) {
        int[] place = places(tiles).get(which);
        return (float) Math.hypot(LEFT + place[0] * STEP - x, TOP + place[1] * STEP - y);
    }

    private void top(Canvas c) {
        float y = Canvas.Y + 6.7F;
        corner(c, editing ? Canvas.Mark.CHECK : Canvas.Mark.PLUS, Canvas.X + 9.4F, y, () -> editing = !editing);
        if (!editing) corner(c, Canvas.Mark.POWER, Canvas.RIGHT - (phone.look().front() == Handset.Front.HOLE ? Pane.RAIL + 6 : 9.4F), y, phone::lock);
        // What's else at the top moves down here, with more room for it.
        Look look = phone.look();
        float line = Canvas.Y + 17, x = LEFT + 1;
        if (look.airplane) {
            c.mark(Canvas.Mark.AIRPLANE, x, line, 3.6F, Canvas.WHITE);
            x += 5;
        } else {
            Shade.bars(c, x, line + 0.6F, look.cellular ? 4 : 0);
            c.bold(Canvas.say("carrier"), x + 7, line + 0.6F, 0.36F, Canvas.WHITE);
            x += 8.4F + c.boldWidth(Canvas.say("carrier")) * 0.36F;
        }
        if (look.wifi && !look.airplane) c.mark(Canvas.Mark.WIFI, x, line, 3.6F, Canvas.WHITE);
        float right = LEFT + 4 * STEP - GAP - 1;
        phone.shade.battery(c, right - 6.1F, line + 0.5F, true);
        right -= 7.6F;
        String much = Math.round(look.charge) + "%";
        c.boldRight(much, right, line + 0.6F, 0.36F, Canvas.WHITE);
        right -= c.boldWidth(much) * 0.36F + 1.4F;
        if (look.upright) {
            c.mark(Canvas.Mark.ROTATION, right - 3.6F, line, 3.6F, Canvas.WHITE);
            right -= 4.8F;
        }
        if (phone.settings.quiet()) c.mark(Canvas.Mark.MOON, right - 3.4F, line + 0.1F, 3.4F, Canvas.WHITE);
    }

    private static void corner(Canvas c, Canvas.Mark mark, float x, float y, Runnable action) {
        boolean lit = c.lit(c.spot(x - 4.5F, y - 4.5F, 9, 9, action));
        c.disc(x, y, 2.75F, lit ? 0x80FFFFFF : 0x4DFFFFFF);
        c.mark(mark, x - 1.7F, y - 1.7F, 3.4F, Canvas.WHITE);
    }

    private void handles(Canvas c, Look.Tile tile, Drawn at, float y, float much) {
        float x = at.x;
        if (held == null && !adding && editing && drawn.get(tile) == at) c.spot(x - 2.5F, y - 2.5F, 6.5F, 6.5F, () -> {
            phone.look().controls.remove(tile);
            gone.put(tile, drawn.remove(tile));
            phone.settings.changed();
        });
        int strong = Math.round(255 * much);
        c.disc(x + 1, y + 1, 2.2F, strong * 0xF2 / 255 << 24 | 0xD5D5DB);
        c.box(x - 0.1F, y + 0.75F, 2.2F, 0.5F, 0.25F, strong << 24 | 0x1C1C1E);
        if (tile.what.sizes().length < 2) return;
        // The corner to pull at.
        float right = x + at.wide, below = y + at.high, r = Math.min(4, at.high / 3), wide = tile == pulled ? 1.4F : 1;
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 2 * i / 6, b = Math.PI / 2 * (i + 1) / 6;
            c.line(right - r + (float) Math.sin(a) * r, below - r + (float) Math.cos(a) * r, right - r + (float) Math.sin(b) * r, below - r + (float) Math.cos(b) * r, wide, strong * 0xF2 / 255 << 24 | 0xFFFFFF);
        }
    }

    // ---------------------------------------------------------------- one control

    private void tile(Canvas c, Look.Tile tile, float x, float y, float wide, float high) {
        boolean uses = !editing && !adding;
        switch (tile.what) {
            case CONNECTIONS -> connections(c, x, y, wide, uses);
            case MUSIC -> music(c, x, y, wide, high, uses);
            case VOLUME -> slider(c, x, y, wide, high, loud, phone.settings.muted() || phone.settings.volume() == 0 ? Canvas.Mark.MUTED : Canvas.Mark.SOUND, 0xFF8E8E93);
            case BRIGHTNESS -> slider(c, x, y, wide, high, bright, Canvas.Mark.SUN, 0xFFFFC400);
            default -> key(c, phone, tile.what, x, y, wide, high, uses);
        }
    }

    /** A round one, or a longer one with its name. White while it's on, with its symbol in color. */
    static void key(Canvas c, Phone phone, Control what, float x, float y, float wide, float high, boolean uses) {
        boolean on = Boolean.TRUE.equals(what.on(phone)), lit = uses && c.lit(c.spot(x, y, wide, high, () -> what.press(phone)));
        boolean longer = wide > high * 1.3F, filled = on && !longer;
        c.glass(x, y, wide, high, high / 2, filled ? lit ? 0xFFE2E2E8 : 0xFAFFFFFF : lit ? LIT : GLASS);
        float size = high * 0.46F, middle = longer ? x + high / 2 : x + wide / 2, line = y + high / 2;
        if (longer) c.disc(middle, line, high * 0.31F, on ? what.color() == 0xFF1C1C1E ? Canvas.WHITE : what.color() : 0x40FFFFFF);
        float mark = longer ? size * 0.78F : size;
        int counting = what == Control.RECORD ? phone.films.counting() : 0;
        if (counting > 0) c.boldCentered(String.valueOf(counting), middle, line - 3.5F * high * 0.055F, high * 0.055F, Canvas.WHITE);
        else c.mark(what.mark, middle - mark / 2, line - mark / 2, mark, filled ? what.color() : Canvas.WHITE);
        if (!longer) return;
        float text = x + high * 0.93F, room = wide - high * 0.93F - 2;
        Boolean state = what.on(phone);
        String title = c.boldFit(what.title(), 0.36F, room);
        c.bold(title, text, line - (state == null || what == Control.FOCUS && !on ? 1.3F : 2.9F), 0.36F, Canvas.WHITE);
        if (state != null && (what != Control.FOCUS || on)) c.text(Canvas.say(state ? "on" : "off"), text, line + 0.7F, 0.31F, 0xB3FFFFFF);
    }

    private void connections(Canvas c, float x, float y, float wide, boolean uses) {
        Look look = phone.look();
        c.glass(x, y, wide, wide, 7.4F, GLASS);
        float size = 10.1F, in = 2.6F, right = x + wide - in - size, below = y + wide - in - size;
        circle(c, Canvas.Mark.AIRPLANE, x + in, y + in, size, look.airplane, 0xFFFF9500, uses, () -> look.airplane = !look.airplane);
        circle(c, Canvas.Mark.AIRDROP, right, y + in, size, look.airdrop, 0xFF2F8BFF, uses, () -> look.airdrop = !look.airdrop);
        circle(c, Canvas.Mark.WIFI, x + in, below, size, look.wifi && !look.airplane, 0xFF2F8BFF, uses, () -> look.wifi = !look.wifi);
        float small = 4.6F, far = size - small;
        circle(c, Canvas.Mark.CELLULAR, right, below, small, look.cellular && !look.airplane, 0xFF45C95E, uses, () -> look.cellular = !look.cellular);
        circle(c, Canvas.Mark.BLUETOOTH, right + far, below, small, look.bluetooth, 0xFF2F8BFF, uses, () -> look.bluetooth = !look.bluetooth);
        circle(c, Canvas.Mark.LINK, right, below + far, small, false, 0xFF45C95E, false, () -> {
        });
        circle(c, Canvas.Mark.GLOBE, right + far, below + far, small, false, 0xFF2F8BFF, false, () -> {
        });
    }

    private void circle(Canvas c, Canvas.Mark mark, float x, float y, float size, boolean on, int color, boolean uses, Runnable action) {
        boolean lit = uses && c.lit(c.spot(x, y, size, size, () -> {
            action.run();
            phone.settings.changed();
        }));
        int fill = on ? color : 0x33FFFFFF;
        c.disc(x + size / 2, y + size / 2, size / 2, lit ? Canvas.mix(fill, Canvas.WHITE, 0.18F) : fill);
        c.mark(mark, x + size * 0.25F, y + size * 0.25F, size * 0.5F, on || uses ? Canvas.WHITE : 0x66FFFFFF);
    }

    private void music(Canvas c, float x, float y, float wide, float high, boolean uses) {
        Player music = phone.player();
        String song = music.title();
        if (uses) c.spot(x, y, wide, high, () -> music.open(phone));
        c.glass(x, y, wide, high, 7.4F, GLASS);
        float cover = 9.6F, in = 2.6F, room = wide - 2 * in;
        if (song == null) {
            c.box(x + in, y + in, cover, cover, 2, 0x33FFFFFF);
            c.mark(Canvas.Mark.NOTE, x + in + 2.4F, y + in + 2.4F, 4.8F, 0x99FFFFFF);
        } else {
            music.cover(c, x + in, y + in, cover, 2);
            MusicPage.wave(c, x + wide - in - 5, y + in + 1, 4.4F, 0xE6FFFFFF, music.playing());
        }
        c.bold(c.boldFit(song == null ? Canvas.say("not_playing") : song, 0.36F, room), x + in + 0.2F, y + 13.6F, 0.36F, Canvas.WHITE);
        if (song != null) c.text(c.fit(music.artist(), 0.32F, room), x + in + 0.2F, y + 17.1F, 0.32F, 0x99FFFFFF);
        float middle = x + wide / 2, line = y + 23.2F, far = Math.min(8.4F, wide / 3);
        small(c, Canvas.Mark.REWIND, middle - far, line, 5, uses, music.rewinds() ? music::rewind : null);
        small(c, music.playing() ? Canvas.Mark.PAUSE : Canvas.Mark.PLAY, middle, line, 5.6F, uses, music::toggle);
        small(c, Canvas.Mark.SKIP, middle + far, line, 5, uses, music.skips() ? music::skip : null);
    }

    private static void small(Canvas c, Canvas.Mark mark, float x, float y, float size, boolean uses, @Nullable Runnable action) {
        boolean lit = uses && action != null && c.lit(c.spot(x - 4, y - 3.4F, 8, 6.8F, action));
        if (lit) c.disc(x, y, 3.6F, 0x33FFFFFF);
        c.mark(mark, x - size / 2, y - size / 2, size, action == null ? 0x59FFFFFF : Canvas.WHITE);
    }

    private static void slider(Canvas c, float x, float y, float wide, float high, float part, Canvas.Mark mark, int color) {
        float round = wide / 2, full = high * part;
        c.glass(x, y, wide, high, round, GLASS);
        if (full > 0.02F) c.part(x, y, wide, high, round, x, y + high - full, x + wide, y + high, 0xFAFFFFFF);
        float size = 5.6F, line = y + high - 7.4F;
        c.mark(mark, x + (wide - size) / 2, line - size / 2, size, full > 7.4F ? color : Canvas.WHITE);
    }

    // ---------------------------------------------------------------- adding one

    private void gallery(Canvas c) {
        float top = Canvas.Y + 22;
        boolean open = adding;
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> adding = false);
        c.lower((1 - sheet.part) * (Canvas.BOTTOM - top), () -> {
            c.box(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, 9, 0xF2242428);
            c.spot(Canvas.X, top, Canvas.WIDTH, Canvas.BOTTOM - top, () -> {
            });
            c.box(Canvas.MIDDLE - 5, top + 1.6F, 10, 1, 0.5F, 0x66FFFFFF);
            c.boldCentered(Canvas.say("add_control"), Canvas.MIDDLE, top + 5, 0.52F, Canvas.WHITE);
            float from = top + 13, wide = (Canvas.WIDTH - 8) / 4F, row = 21.5F;
            Control[] all = Control.values();
            list.fit((all.length + 3) / 4 * row + 6, Canvas.BOTTOM - from);
            c.clip(from, Canvas.BOTTOM);
            for (int i = 0; i < all.length; i++) {
                Control one = all[i];
                float x = Canvas.X + 4 + i % 4 * wide, y = from + i / 4 * row - list.at, size = 11;
                if (y > Canvas.BOTTOM || y + row < from) continue;
                boolean lit = open && c.lit(c.spot(x, y, wide, row, () -> {
                    phone.look().controls.add(Look.Tile.of(one));
                    phone.settings.changed();
                    adding = false;
                    reveals = true;
                }));
                c.disc(x + wide / 2, y + 1 + size / 2, size / 2, lit ? 0x66FFFFFF : 0x33FFFFFF);
                c.mark(one.mark, x + wide / 2 - 2.6F, y + 1 + size / 2 - 2.6F, 5.2F, Canvas.WHITE);
                c.under(one.title(), x + wide / 2, y + 13.6F, 0.27F, wide - 0.8F, 0xE6FFFFFF);
            }
            c.clip();
        });
    }
}
