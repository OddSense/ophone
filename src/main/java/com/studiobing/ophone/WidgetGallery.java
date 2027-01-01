package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * Where widgets are chosen, like on an iPhone: a few to begin with, then every app that has some, and for each of those its widgets next to each other
 * in all of their sizes. They already show what they would on the home screen.
 */
final class WidgetGallery {
    private static final float ROW = 11, HEAD = 13, FLIP = 0.16F;
    /** The first ones, two small ones next to each other or one that's wider. */
    private static final Object[][] FIRST = {
        {Layout.Widget.WEATHER, Layout.Size.SMALL, Layout.Widget.UP_NEXT, Layout.Size.SMALL}, {Layout.Widget.BATTERIES, Layout.Size.MEDIUM},
        {Layout.Widget.PHOTOS, Layout.Size.SMALL, Layout.Widget.CITY, Layout.Size.SMALL}, {Layout.Widget.JUKEBOX, Layout.Size.MEDIUM}
    };

    /** A widget in one of its sizes. */
    record Choice(Layout.Widget widget, Layout.Size size) {
    }

    /** What's in the list once. */
    private record Group(String title, Layout.Widget first, List<Choice> all) {
    }

    private final Phone phone;
    private final BiConsumer<Layout.Widget, Layout.Size> add;
    private final Runnable close;
    final Field search = new Field(24);
    private final Page.Scroll list = new Page.Scroll();
    private final Slide slide = new Slide();
    private @Nullable Group open;
    /** The one that was open last, for its way out. */
    private @Nullable Group shown;
    /** Which of its widgets shows, and how far it is on the way there. */
    private int which;
    private float at, from;
    private boolean swipes;
    private final Vector2f start = new Vector2f();
    private long turned;

    WidgetGallery(Phone phone, BiConsumer<Layout.Widget, Layout.Size> add, Runnable close) {
        this.phone = phone;
        this.add = add;
        this.close = close;
    }

    void open() {
        search.set("", false);
        search.focused = false;
        list.at = 0;
        open = null;
        slide.stop();
    }

    /** One step back, or false if there's none. */
    boolean back() {
        if (search.focused) search.focused = false;
        else if (open != null) {
            slide.go(false);
            open = null;
        } else return false;
        return true;
    }

    // ---------------------------------------------------------------- what there is

    private List<Group> groups() {
        List<Group> all = new ArrayList<>();
        for (Layout.Widget one : Layout.Widget.values()) {
            if (!phone.has(one.app)) continue;
            Group group = all.stream().filter(other -> other.title.equals(one.title())).findFirst().orElse(null);
            if (group == null) all.add(group = new Group(one.title(), one, new ArrayList<>()));
            for (Layout.Size size : one.sizes) group.all.add(new Choice(one, size));
        }
        all.sort(Comparator.comparing(Group::title, String.CASE_INSENSITIVE_ORDER));
        String words = search.text.strip().toLowerCase(Locale.ROOT);
        if (!words.isEmpty()) all.removeIf(one -> !one.title.toLowerCase(Locale.ROOT).contains(words) && one.all.stream().noneMatch(choice -> Layout.Widget.name(choice.widget).toLowerCase(Locale.ROOT).contains(words)));
        return all;
    }

    private void show(Layout.Widget widget, Layout.Size size) {
        search.focused = false;
        for (Group one : groups()) {
            int is = one.all.indexOf(new Choice(widget, size));
            if (is >= 0) show(one, is);
        }
    }

    private void show(Group one, int first) {
        search.focused = false;
        slide.go(true);
        open = shown = one;
        at = which = first;
    }

    // ---------------------------------------------------------------- the finger

    void down(Vector2f point) {
        start.set(point);
        swipes = false;
        from = at;
    }

    void drag(Vector2f point) {
        if (open == null) return;
        if (!swipes && Math.abs(point.x - start.x) > 2.5F) swipes = true;
        if (!swipes) return;
        float to = from - (point.x - start.x) / Home.SHEET_WIDE, last = open.all.size() - 1;
        at = to < 0 ? to / 3 : to > last ? last + (to - last) / 3 : to;
    }

    void up() {
        if (open == null || !swipes) return;
        swipes = false;
        float far = at - from;
        turn(Math.abs(far) > FLIP ? far > 0 ? 1 : -1 : 0);
    }

    private void turn(int by) {
        if (open != null) which = Within.of(which + by, 0, open.all.size() - 1);
    }

    void wheel(double up, double sideways) {
        if (open == null) {
            list.by((float) -up * 14);
            return;
        }
        double to = Math.abs(sideways) > Math.abs(up) ? -sideways : -up;
        long now = Util.getMeasuringTimeMs();
        if (to == 0 || now - turned < 280) return;
        turned = now;
        turn(to > 0 ? 1 : -1);
    }

    void slide(float by) {
        if (open == null) list.by(by);
    }

    /** Whether the sheet goes down with a finger from there. */
    boolean lets(Vector2f from) {
        return from.y < Home.SHEET + HEAD || open == null && list.at <= 0;
    }

    void key(KeyInput input) {
        if (input.isEnter()) search.focused = false;
        else search.key(input);
        list.at = 0;
    }

    void type(String text) {
        search.type(text);
        list.at = 0;
    }

    // ---------------------------------------------------------------- drawing

    /** @param live whether it's the one that's open, and not on its way out */
    void draw(Canvas c, boolean live, float seconds) {
        float top = Home.SHEET, x = Home.SHEET_X, wide = Home.SHEET_WIDE;
        if (!swipes) at = Phone.toward(at, which, seconds * 13);
        c.box(x, top, wide, Canvas.BOTTOM - top + (x > Canvas.X ? 12 : 0), 9, 0xF21C1C1E);
        c.clip(top, Canvas.BOTTOM);
        Canvas.always(true, () -> {
            if (!slide.moves() || shown == null) {
                if (open == null) all(c, live);
                else one(c, open, live);
                return;
            }
            // One page comes in over the other, and nothing of them shows next to the sheet.
            float part = slide.depth(), right = wide * (1 - part);
            aside(c, -0.3F * wide * part, x, x + right, () -> all(c, false));
            aside(c, right, x + right, x + wide, () -> one(c, shown, false));
        });
        c.clip();
        c.box(Canvas.MIDDLE - 5, top + 1.6F, 10, 1, 0.5F, 0x66FFFFFF);
    }

    private static void aside(Canvas c, float far, float from, float to, Runnable what) {
        if (to <= from) return;
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + far * was.size(), was.y(), was.size()));
        c.sides(from - far, to - far);
        what.run();
        c.sides(Canvas.X, Canvas.RIGHT);
        c.paint.shift(was);
    }

    /** What's on a widget is only a picture in here. */
    private void widget(Canvas c, Choice one, float x, float y, float wide, float high) {
        boolean dark = phone.look().dark;
        int before = c.spots.size();
        Canvas.always(dark, () -> Home.widget(c, phone, one.widget, one.size, x, y, wide, high));
        while (c.spots.size() > before) c.spots.removeLast();
    }

    private void all(Canvas c, boolean live) {
        float top = Home.SHEET, x = Home.SHEET_X, wide = Home.SHEET_WIDE, from = top + HEAD, right = x + wide;
        // Next to the widgets isn't outside.
        if (live) c.spot(x, top, wide, Canvas.BOTTOM - top, () -> search.focused = false);
        List<Group> groups = groups();
        boolean looks = search.focused || !search.text.isBlank();
        c.clip(from, Canvas.BOTTOM);
        float y = from + 2 - list.at, begin = y;
        if (!looks) for (Object[] row : FIRST) y = row(c, row, y, live);
        else y += 1;
        for (Group one : groups) {
            if (y < Canvas.BOTTOM && y + ROW > from) {
                boolean lit = live && c.lit(c.spot(x, Math.max(from, y), wide, ROW, () -> show(one, 0)));
                if (lit) c.rect(x, y, wide, ROW, 0x14FFFFFF);
                icon(c, one.first, x + 5, y + 1.7F, 7.6F);
                c.text(c.fit(one.title, 0.45F, wide - 26), x + 16, y + 3.9F, 0.45F, Canvas.WHITE);
                c.mark(Canvas.Mark.NEXT, right - 8.6F, y + 3.6F, 3.8F, 0xFF6A6A70);
                c.rect(x + 16, y + ROW - 0.12F, wide - 21, 0.24F, 0xFF38383B);
            }
            y += ROW;
        }
        if (groups.isEmpty()) c.centered(Canvas.say("no_results"), Canvas.MIDDLE, from + 24, 0.46F, 0xFF98989F);
        list.fit(y - begin + 6 + Pose.HOME, Canvas.BOTTOM - from);
        c.clip(top, Canvas.BOTTOM);
        float high = 7.6F, room = wide - 20;
        if (live) c.spot(x + 5, top + 3.6F, room, high, () -> search.focused = true);
        search.draw(c, x + 5, top + 3.9F, room, high, "", 0xFF3A3A3D);
        if (search.text.isEmpty() && !search.focused) {
            c.mark(Canvas.Mark.SEARCH, x + 8, top + 5.7F, 4, 0xFF98989F);
            c.text(Canvas.say("search_widgets"), x + 13, top + 6.2F, 0.42F, 0xFF98989F);
        }
        boolean lit = live && c.lit(c.spot(right - 14, top, 14, HEAD, close));
        c.disc(right - 8.2F, top + 7.7F, 3.6F, lit ? 0xFF5A5A5F : 0xFF3A3A3C);
        c.mark(Canvas.Mark.CROSS, right - 10.5F, top + 5.4F, 4.6F, 0xFFD8D8DE);
    }

    /** As wide as on the home screen, so two small ones are where two small ones would be. */
    private float row(Canvas c, Object[] row, float y, boolean live) {
        float[] whole = Home.room(Layout.Size.MEDIUM);
        float left = Canvas.MIDDLE - whole[0] / 2, high = whole[1];
        for (int i = 0; i < row.length; i += 2) {
            Choice one = new Choice((Layout.Widget) row[i], (Layout.Size) row[i + 1]);
            float wide = Home.room(one.size)[0], x = i == 0 ? left : left + whole[0] - wide;
            if (y > Canvas.BOTTOM || y + high + 6 < Home.SHEET + HEAD) continue;
            boolean lit = live && c.lit(c.spot(x, y, wide, high, () -> show(one.widget, one.size)));
            widget(c, one, x, y, wide, high);
            if (lit) c.box(x, y, wide, high, Home.WIDGET * Home.BIG, 0x26FFFFFF);
            c.centered(c.fit(one.widget.title(), Home.LABEL * Home.BIG, wide + 2), x + wide / 2, y + high + 1.6F * Home.BIG, Home.LABEL * Home.BIG, Canvas.WHITE);
        }
        return y + high + 6.8F * Home.BIG;
    }

    /** The widgets of one app. */
    private void one(Canvas c, Group group, boolean live) {
        float top = Home.SHEET, x = Home.SHEET_X, wide = Home.SHEET_WIDE;
        // A finger on the widgets turns the page, and one up here takes the sheet down.
        if (live) c.spot(x, top, wide, HEAD, () -> {
        });
        boolean lit = live && c.lit(c.spot(x, top + 1, 13, HEAD - 1, this::back));
        c.mark(Canvas.Mark.BACK, x + 4.4F, top + 5, 5, lit ? Canvas.WHITE : 0xFFC8C8CE);
        float size = 0.46F, title = c.boldWidth(group.title) * size, middle = Canvas.MIDDLE - (title + 7.4F) / 2;
        icon(c, group.first, middle, top + 4.6F, 5.8F);
        c.bold(group.title, middle + 7.4F, top + 6, size, Canvas.WHITE);
        int now = Within.of(Math.round(at), 0, group.all.size() - 1);
        Choice one = group.all.get(now);
        // The words belong to a widget, and change with it.
        float away = Math.abs(at - now), show = Within.of(1 - away * 2.4F, 0, 1);
        int ink = Math.round(255 * show) << 24;
        if (show > 0.05F) {
            c.boldCentered(c.boldFit(Layout.Widget.name(one.widget), 0.66F, wide - 12), Canvas.MIDDLE, top + 16.5F, 0.66F, ink | 0xFFFFFF);
            c.centered(c.fit(Canvas.say("widget." + one.widget.name().toLowerCase(Locale.ROOT) + ".about"), 0.4F, wide - 10), Canvas.MIDDLE, top + 24, 0.4F, ink | 0xA8A8AE);
        }
        float bottom = Canvas.BOTTOM - 17, area = top + 28.5F, center = (area + bottom - 6) / 2;
        for (int i = Math.max(0, (int) Math.floor(at)); i <= Math.min(group.all.size() - 1, (int) Math.ceil(at)); i++) {
            Choice other = group.all.get(i);
            float[] room = Home.room(other.size);
            float right = (i - at) * wide, fits = Math.min(1, (bottom - 6 - area) / room[1]), left = Canvas.MIDDLE - room[0] / 2, y = center - room[1] / 2;
            Paint.Shift was = c.paint.shift();
            c.paint.shift(new Paint.Shift(was.x() + was.size() * (right + Canvas.MIDDLE * (1 - fits)), was.y() + was.size() * center * (1 - fits), was.size() * fits));
            widget(c, other, left, y, room[0], room[1]);
            c.paint.shift(was);
        }
        int count = group.all.size();
        if (count > 1) for (int i = 0; i < count; i++) c.disc(Canvas.MIDDLE + (i - (count - 1) / 2F) * 3, bottom - 2, 0.75F, i == now ? Canvas.WHITE : 0x59FFFFFF);
        float button = Math.min(wide - 14, 58);
        boolean over = live && c.lit(c.spot(Canvas.MIDDLE - button / 2, bottom + 0.5F, button, 11, () -> add.accept(group.all.get(which).widget, group.all.get(which).size)));
        c.box(Canvas.MIDDLE - button / 2, bottom + 0.5F, button, 11, 5.5F, over ? 0xFF3D9BFF : Canvas.BLUE);
        c.mark(Canvas.Mark.PLUS, Canvas.MIDDLE - c.boldWidth(Canvas.say("add_widget")) * 0.23F - 4.4F, bottom + 3.7F, 4.6F, Canvas.WHITE);
        c.boldCentered(Canvas.say("add_widget"), Canvas.MIDDLE + 2.4F, bottom + 4.3F, 0.46F, Canvas.WHITE);
    }

    /** Some of them don't belong to an app, so they have a small picture of their own. */
    private static void icon(Canvas c, Layout.Widget first, float x, float y, float size) {
        if (first == Layout.Widget.BATTERIES) {
            c.fade(x, y, size, size, size * Canvas.BEND, 0xFF4BE072, 0xFF22B44C);
            c.mark(Canvas.Mark.BATTERY, x + size * 0.16F, y + size * 0.16F, size * 0.68F, Canvas.WHITE);
        } else if (first == Layout.Widget.SUGGESTIONS) {
            c.fade(x, y, size, size, size * Canvas.BEND, 0xFF3A3A42, 0xFF0E0E12);
            c.mark(Canvas.Mark.SIRI, x + size * 0.12F, y + size * 0.12F, size * 0.76F, Canvas.WHITE);
        } else if (first == Layout.Widget.SCREEN_TIME) {
            c.fade(x, y, size, size, size * Canvas.BEND, 0xFF7D7AFF, 0xFF4B48D6);
            c.mark(Canvas.Mark.HOURGLASS, x + size * 0.17F, y + size * 0.17F, size * 0.66F, Canvas.WHITE);
        } else c.icon(first.app, x, y, size);
    }
}
