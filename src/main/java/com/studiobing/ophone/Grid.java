package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Photos next to each other up to the edges, the newest at the end. They can be larger or smaller, and several can be chosen by going over them. */
final class Grid {
    private static final float GAP = 0.45F;
    private static final int LONG = 340;
    private static final int[] SIZES = {5, 3, 1};

    /** What the finger does while photos are chosen. */
    private enum Going { NOWHERE, CHOOSING, SCROLLING }

    private final Phone phone;
    final Page.Scroll scroll = new Page.Scroll();
    /** Where the first ones start, and how much has to stay free at the end of them. */
    private final float from, room;
    /** How many are next to each other, on a narrow phone. */
    private int across = 3, before = 3;
    private float beforeAt;
    private long changed = -LONG;
    private List<Path> newest = List.of(), all = List.of();
    /** It stays at the newest ones until somebody looks for older ones. */
    private boolean end = true;
    /** The ones that are chosen, or null while a tap opens one. */
    @Nullable Set<Path> chosen;
    private Set<Path> base = Set.of();
    private Going going = Going.NOWHERE;
    private final Vector2f start = new Vector2f(), last = new Vector2f();

    Grid(Phone phone, float from, float room) {
        this.phone = phone;
        this.from = from;
        this.room = room;
    }

    /** All of them in the order they're shown. */
    List<Path> all() {
        return all;
    }

    void show(List<Path> photos) {
        if (photos == newest) return;
        newest = photos;
        all = photos.reversed();
        if (chosen != null) chosen.retainAll(new HashSet<>(photos));
    }

    // ---------------------------------------------------------------- where they are

    private static float cell(int size) {
        int across = Canvas.columns(size);
        return (Canvas.WIDTH - (across - 1) * GAP) / across;
    }

    private float length(int size) {
        int across = Canvas.columns(size);
        return (all.size() + across - 1) / across * (cell(size) + GAP);
    }

    private float x(int at, int size) {
        return Canvas.X + at % Canvas.columns(size) * (cell(size) + GAP);
    }

    private float y(int at, int size, float scrolled) {
        return from + at / Canvas.columns(size) * (cell(size) + GAP) - scrolled;
    }

    private float moved() {
        float part = Math.clamp((Util.getMeasuringTimeMs() - changed) / (float) LONG, 0, 1);
        return 1 - (1 - part) * (1 - part) * (1 - part);
    }

    /** Left, top and how large it is. */
    private float[] place(int at, float moved) {
        float x = x(at, across), y = y(at, across, scroll.at), size = cell(across);
        if (moved < 1) {
            x = x(at, before) + (x - x(at, before)) * moved;
            y = y(at, before, beforeAt) + (y - y(at, before, beforeAt)) * moved;
            size = cell(before) + (size - cell(before)) * moved;
        }
        return new float[]{x, y, size, size};
    }

    /** Where a photo is right now, or null when it can't be seen. */
    float @Nullable [] place(Path photo) {
        int at = all.indexOf(photo);
        if (at < 0) return null;
        float[] place = place(at, 1);
        return place[1] + place[3] < Canvas.TOP || place[1] > Canvas.BOTTOM ? null : place;
    }

    int at(Vector2f place) {
        float step = cell(across) + GAP;
        int row = (int) Math.floor((place.y - from + scroll.at) / step), columns = Canvas.columns(across), at = row * columns + Within.of((int) ((place.x - Canvas.X) / step), 0, columns - 1);
        return row < 0 || at >= all.size() ? -1 : at;
    }

    private int near(float y) {
        int row = Math.max(0, (int) Math.floor((y - from + scroll.at) / (cell(across) + GAP)));
        return Within.of(row * Canvas.columns(across), 0, Math.max(0, all.size() - 1));
    }

    @Nullable Path first() {
        return all.isEmpty() ? null : all.get(near(Canvas.LARGE));
    }

    @Nullable Path last() {
        return all.isEmpty() ? null : all.get(Math.min(all.size() - 1, near(Canvas.BOTTOM - room) + Canvas.columns(across) - 1));
    }

    /** Whether somebody's looking at the newest ones. */
    boolean atEnd() {
        return end;
    }

    // ---------------------------------------------------------------- moving them

    void slide(float by) {
        scroll.by(by);
        end = scroll.at >= scroll.most - 0.5F;
    }

    /** Brings one to where it can be seen. */
    void reveal(Path photo, boolean top) {
        int at = all.indexOf(photo);
        if (at < 0) return;
        fit();
        float y = y(at, across, scroll.at), size = cell(across), bottom = Canvas.BOTTOM - room;
        if (top) slide(y - Canvas.LARGE - 2);
        else if (y < Canvas.LARGE) slide(y - Canvas.LARGE - 2);
        else if (y + size > bottom) slide(y + size - bottom);
    }

    /** Larger ones, or more of them. What was in the middle stays there. */
    void resize(boolean larger, float around) {
        int now = 0;
        while (SIZES[now] != across) now++;
        int next = Within.of(now + (larger ? 1 : -1), 0, SIZES.length - 1);
        if (next == now || all.isEmpty() || Util.getMeasuringTimeMs() - changed < LONG) return;
        int at = near(around);
        float where = y(at, across, scroll.at);
        before = across;
        beforeAt = scroll.at;
        across = SIZES[next];
        changed = Util.getMeasuringTimeMs();
        fit();
        if (!end) scroll.by(y(at, across, scroll.at) - where);
    }

    private void fit() {
        scroll.fit(length(across) + room, Canvas.BOTTOM - from);
        if (end) scroll.at = scroll.most;
    }

    // ---------------------------------------------------------------- choosing several

    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        going = Going.NOWHERE;
    }

    void drag(Vector2f at) {
        float right = Math.abs(at.x - start.x), down = Math.abs(at.y - start.y);
        if (going == Going.NOWHERE && Math.max(right, down) > 2.5F) {
            going = right > down && at(start) >= 0 ? Going.CHOOSING : Going.SCROLLING;
            base = new LinkedHashSet<>(chosen);
        }
        if (going == Going.SCROLLING) slide(last.y - at.y);
        if (going == Going.CHOOSING) {
            int from = at(start), to = at(at);
            if (to < 0) to = all.size() - 1;
            boolean on = !base.contains(all.get(from));
            chosen.clear();
            chosen.addAll(base);
            for (int i = Math.min(from, to); i <= Math.max(from, to); i++) if (on) chosen.add(all.get(i));
            else chosen.remove(all.get(i));
        }
        last.set(at);
    }

    void up(Vector2f at) {
        int on = at(at);
        if (going == Going.NOWHERE && on >= 0 && !chosen.remove(all.get(on))) chosen.add(all.get(on));
        going = Going.NOWHERE;
    }

    // ---------------------------------------------------------------- drawing

    /** @param hidden the one that's on its way out of here, or null */
    void draw(Canvas c, @Nullable Path hidden, boolean bin, Consumer<Path> open) {
        fit();
        float moved = moved(), step = cell(across) + GAP;
        int first = near(Canvas.Y), last = Math.min(all.size(), (int) (Math.ceil((Canvas.BOTTOM - from + scroll.at) / step) * Canvas.columns(across)));
        if (moved < 1) {
            float was = cell(before) + GAP;
            first = Math.min(first, Math.max(0, (int) ((Canvas.Y - from + beforeAt) / was) * Canvas.columns(before)));
            last = Math.max(last, Math.min(all.size(), (int) (Math.ceil((Canvas.BOTTOM - from + beforeAt) / was) * Canvas.columns(before))));
        }
        for (int i = first; i < last; i++) {
            float[] at = place(i, moved);
            if (at[1] + at[3] < Canvas.Y || at[1] > Canvas.BOTTOM || at[0] > Canvas.RIGHT) continue;
            one(c, all.get(i), at[0], at[1], at[2], hidden, bin, open);
        }
    }

    private void one(Canvas c, Path photo, float x, float y, float size, @Nullable Path hidden, boolean bin, Consumer<Path> open) {
        boolean lit = chosen == null ? c.lit(c.spot(x, y, size, size, () -> open.accept(photo))) : c.mouse != null && c.mouse.x >= x && c.mouse.x < x + size && c.mouse.y >= y && c.mouse.y < y + size;
        c.rect(x, y, size, size, Canvas.FILL);
        if (photo.equals(hidden)) return;
        Photos.Shown small = size > 40 ? phone.photos.large(photo) : null;
        if (small == null) small = phone.photos.small(photo);
        if (small != null) PhotosPage.picture(c, small, x, y, size, size, 0);
        float text = Math.min(0.36F, size / 50);
        Facts.Fact fact = phone.photos.facts.of(photo);
        boolean loved = fact.loved && !bin && size > 15;
        if (Photos.video(photo) || loved || bin) c.fade(x, y + size * 0.62F, size, size * 0.38F, 0, 0, 0x80000000);
        if (bin) {
            long left = Math.max(1, Photos.KEPT - java.util.concurrent.TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - fact.deleted));
            c.boldCentered(Canvas.say(left == 1 ? "one_day" : "some_days", left), x + size / 2, y + size - 9.6F * text, text, Canvas.WHITE);
        } else if (Photos.video(photo)) {
            int length = phone.photos.length(photo, true);
            // Next to the mark of a chosen one.
            float right = chosen != null && chosen.contains(photo) ? 2 * Math.min(2.6F, size / 6) + 1.9F : 1.3F;
            if (length > 0) c.boldRight(time(length / 1000.0, false), x + size - right, y + size - 9.6F * text, text, Canvas.WHITE);
        }
        if (loved) c.mark(Canvas.Mark.HEART, x + 1.1F, y + size - 4.4F, 3.4F, Canvas.WHITE);
        if (lit) c.rect(x, y, size, size, 0x2EFFFFFF);
        if (chosen == null || !chosen.contains(photo)) return;
        c.rect(x, y, size, size, 0x59FFFFFF);
        float round = Math.min(2.6F, size / 6), middle = x + size - round - 1, down = y + size - round - 1;
        c.disc(middle, down, round, Canvas.WHITE);
        c.disc(middle, down, round - 0.35F, 0xFF0A84FF);
        if (!(chosen instanceof LinkedHashSet<Path>)) {
            c.mark(Canvas.Mark.CHECK, middle - round * 0.62F, down - round * 0.62F, round * 1.24F, Canvas.WHITE);
            return;
        }
        // Where the order matters, it's a number.
        int number = 1;
        for (Path other : chosen) {
            if (other.equals(photo)) break;
            number++;
        }
        c.boldCentered(String.valueOf(number), middle, down - 3.5F * 0.3F * round / 2.6F, 0.3F * round / 2.6F, Canvas.WHITE);
    }

    /** As in 0:07, or with hundredths, as in 0:07.25. */
    static String time(double seconds, boolean exact) {
        int whole = (int) seconds;
        String time = whole >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", whole / 3600, whole / 60 % 60, whole % 60) : String.format(java.util.Locale.ROOT, "%d:%02d", whole / 60, whole % 60);
        return exact ? time + String.format(java.util.Locale.ROOT, ".%02d", (int) (seconds * 100) % 100) : time;
    }
}
