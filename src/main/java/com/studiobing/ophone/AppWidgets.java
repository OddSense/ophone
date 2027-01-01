package com.studiobing.ophone;

import net.minecraft.text.OrderedText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The widgets that lead to other apps, or into one of the sites. */
final class AppWidgets {
    private AppWidgets() {
    }

    // ---------------------------------------------------------------- the App Store

    /** The first cards on the page of today. */
    static void today(Canvas c, Phone phone, Layout.Size size, float x, float y, float wide, float high) {
        List<App> all = StorePage.today(phone);
        if (all.isEmpty()) return;
        if (size == Layout.Size.LARGE) {
            float half = (high - 2) / 2;
            story(c, phone, all.getFirst(), false, x, y, wide, half);
            story(c, phone, all.get(Math.min(1, all.size() - 1)), false, x, y + half + 2, wide, half);
        } else story(c, phone, all.getFirst(), size == Layout.Size.SMALL, x, y, wide, high);
    }

    private static void story(Canvas c, Phone phone, App app, boolean small, float x, float y, float wide, float high) {
        c.fade(x, y, wide, high, Widgets.ROUND, StorePage.colors(app));
        float icon = small ? 10 : 15;
        c.icon(app, small ? x + 3.2F : x + wide - icon - 4, small ? y + 3.2F : y + (high - icon) / 2, icon);
        float room = small ? wide - 6 : wide - icon - 11;
        List<OrderedText> lines = Letters.BOLD.wrap(StorePage.about(app), room / (small ? 0.3F : 0.42F));
        int most = Math.min(small ? 2 : 3, lines.size());
        float each = small ? 3.6F : 5, at = small ? y + high - 2.8F - most * each : y + 8;
        c.bold(c.boldFit((small ? app.title() : app.group.title()).toUpperCase(Locale.ROOT), 0.24F, room), x + 3.2F, small ? at - 3 : y + 4, 0.24F, 0xBFFFFFFF);
        for (int i = 0; i < most; i++) c.text(lines.get(i), x + 3.2F, at + i * each, small ? 0.3F : 0.42F, Canvas.WHITE);
        if (!small) c.bold(c.boldFit(app.title(), 0.32F, room), x + 3.2F, y + high - 5.6F, 0.32F, 0xE6FFFFFF);
        c.rim(x, y, wide, high, Widgets.ROUND, 0.6F);
        c.spot(x, y, wide, high, () -> phone.open(App.STORE, StorePage.SHOW + app.id));
    }

    // ---------------------------------------------------------------- what's likely next

    /** Eight apps: the ones that were used last, and then those that most people use. */
    static void suggestions(Canvas c, Phone phone, float x, float y, float wide, float high) {
        List<App> all = new ArrayList<>(phone.recents());
        for (App app : new App[]{App.CAMERA, App.MESSAGES, App.MAPS, App.PHOTOS, App.NOTES, App.CALENDAR, App.CLOCK, App.CALLS, App.WEATHER}) if (!all.contains(app)) all.add(app);
        all.removeIf(app -> !phone.has(app));
        c.glass(x, y, wide, high, Widgets.ROUND, 0x40FFFFFF);
        float step = (wide - 4) / 4, size = 9;
        for (int i = 0; i < Math.min(8, all.size()); i++) {
            App app = all.get(i);
            float middle = x + 2 + step * (i % 4 + 0.5F), top = y + 2 + i / 4 * 13.1F;
            c.home(app, middle - size / 2, top, size);
            c.centered(c.fit(app.title(), 0.23F, step), middle, top + size + 0.9F, 0.23F, Canvas.WHITE);
            c.spot(middle - size / 2, top, size, size, () -> phone.open(app));
        }
    }

    // ---------------------------------------------------------------- the sites

    /** Something to search for, on Google or in the app. */
    private static void bar(Canvas c, App app, String key, float x, float y, float wide, Runnable action) {
        c.box(x, y, wide, 8.4F, 4.2F, Canvas.FILL);
        if (app == App.GOOGLE) c.icon(app, x + 1.4F, y + 1.4F, 5.6F);
        else c.mark(Canvas.Mark.SEARCH, x + 2.2F, y + 2, 4.4F, Canvas.SOFT);
        float size = Within.of((wide - 10) / Math.max(1, c.width(Canvas.say(key))), 0.3F, 0.38F);
        c.text(c.fit(Canvas.say(key), size, wide - 9), x + 8, y + 4.2F - 3.7F * size, size, Canvas.SOFT);
        c.spot(x, y, wide, 8.4F, action);
    }

    private static void round(Canvas c, Canvas.Mark mark, String key, float middle, float y, int color, Runnable action) {
        c.disc(middle, y + 4, 4, Canvas.FILL);
        c.mark(mark, middle - 2.3F, y + 1.7F, 4.6F, color);
        float size = Within.of(12.6F / Math.max(1, c.width(Canvas.say(key))), 0.19F, 0.24F);
        c.centered(c.fit(Canvas.say(key), size, 13), middle, y + 9, size, Canvas.SOFT);
        c.spot(middle - 6, y - 1, 12, 13, action);
    }

    static void google(Canvas c, Phone phone, boolean small, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        if (small) {
            c.icon(App.GOOGLE, x + wide / 2 - 5.5F, y + 3.4F, 11);
            bar(c, App.YOUTUBE, "search", x + 2.6F, y + high - 11.2F, wide - 5.2F, () -> phone.open(App.GOOGLE));
            return;
        }
        bar(c, App.GOOGLE, "search", x + 3, y + 3.4F, wide - 6, () -> phone.open(App.GOOGLE));
        float step = (wide - 6) / 4, at = y + 15.2F;
        String[] keys = {"widget.images", "widget.news", "widget.translate", "widget.shopping"}, pages = {"https://images.google.com/", "https://news.google.com/", "https://translate.google.com/", "https://shopping.google.com/"};
        Canvas.Mark[] marks = {Canvas.Mark.IMAGE, Canvas.Mark.NEWS, Canvas.Mark.GLOBE, Canvas.Mark.BAG};
        int[] colors = {0xFF4285F4, 0xFFEA4335, 0xFF34A853, 0xFFFBBC05};
        for (int i = 0; i < 4; i++) {
            String page = pages[i];
            round(c, marks[i], keys[i], x + 3 + step * (i + 0.5F), at, colors[i], () -> phone.browse(page));
        }
    }

    static void youtube(Canvas c, Phone phone, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        c.icon(App.YOUTUBE, x + 3, y + 3.4F, 8.4F);
        bar(c, App.YOUTUBE, "widget.search_youtube", x + 13.4F, y + 3.4F, wide - 16.4F, () -> go(phone, "https://m.youtube.com/results?search_query="));
        float step = (wide - 6) / 4, at = y + 15.2F;
        String[] keys = {"widget.home", "widget.shorts", "widget.subscriptions", "widget.you"}, pages = {"", "shorts", "feed/subscriptions", "feed/library"};
        Canvas.Mark[] marks = {Canvas.Mark.HOUSE, Canvas.Mark.FILM, Canvas.Mark.ALBUMS, Canvas.Mark.PERSON_CIRCLE};
        for (int i = 0; i < 4; i++) {
            String page = pages[i];
            round(c, marks[i], keys[i], x + 3 + step * (i + 0.5F), at, Canvas.INK, () -> go(phone, "https://m.youtube.com/" + page));
        }
    }

    private static void go(Phone phone, String page) {
        phone.open(App.YOUTUBE);
        phone.web.go(page);
    }

    /** One of the assistants, waiting for a question. */
    static void ask(Canvas c, App app, boolean small, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        c.icon(app, x + 3.2F, y + 3.2F, small ? 10 : 8.4F);
        if (small) {
            c.bold(c.boldFit(app.title(), 0.4F, wide - 6), x + 3.2F, y + high - 10.6F, 0.4F, Canvas.INK);
            c.text(c.fit(Canvas.say("widget.ask_anything"), 0.31F, wide - 6), x + 3.2F, y + high - 5.6F, 0.31F, Canvas.SOFT);
            return;
        }
        c.bold(app.title(), x + 13.6F, y + 5.6F, 0.44F, Canvas.INK);
        c.box(x + 3.2F, y + high - 12, wide - 6.4F, 8.8F, 4.4F, Canvas.FILL);
        c.text(Canvas.say("widget.ask", app.title()), x + 7, y + high - 8.9F, 0.38F, Canvas.SOFT);
    }
}
