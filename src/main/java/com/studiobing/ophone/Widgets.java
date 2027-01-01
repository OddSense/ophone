package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.OrderedText;

import java.util.List;

/**
 * What the widgets on the home screen look like. They're drawn for a narrow phone, and made larger on others. Whatever can be pressed on one is a
 * {@link Canvas#spot}, and the rest of it opens its app.
 */
final class Widgets {
    static final float ROUND = Home.WIDGET;
    static final int NIGHT = 0xFF1C1C1E;

    private Widgets() {
    }

    static void draw(Canvas c, Phone phone, Layout.Widget what, Layout.Size size, float x, float y, float wide, float high) {
        boolean small = size == Layout.Size.SMALL;
        switch (what) {
            case WEATHER -> weather(c, phone, size, x, y, wide, high);
            case MAPS -> map(c, phone, x, y, wide, high);
            case NOTES -> notes(c, phone, size, x, y, wide, high);
            case FITNESS -> FitnessPage.widget(c, phone, !small, x, y, wide, high, ROUND);
            case UP_NEXT -> DayWidgets.next(c, phone, size, x, y, wide, high);
            case MONTH -> DayWidgets.month(c, phone, x, y, wide, high);
            case CITY -> DayWidgets.city(c, phone, x, y, wide, high);
            case CITIES -> DayWidgets.cities(c, phone, x, y, wide, high);
            case PHOTOS -> PeopleWidgets.photo(c, phone, small, x, y, wide, high);
            case BATTERIES -> PeopleWidgets.batteries(c, phone, small, x, y, wide, high);
            case CONTACT -> PeopleWidgets.contact(c, phone, x, y, wide, high);
            case CONTACTS -> PeopleWidgets.contacts(c, phone, x, y, wide, high);
            case JUKEBOX -> SongWidgets.jukebox(c, phone, size, x, y, wide, high);
            case APPLEMUSIC, SPOTIFY, YTMUSIC -> SongWidgets.site(c, phone, what.app, small, x, y, wide, high);
            case TODAY -> AppWidgets.today(c, phone, size, x, y, wide, high);
            case SUGGESTIONS -> AppWidgets.suggestions(c, phone, x, y, wide, high);
            case GOOGLE -> AppWidgets.google(c, phone, small, x, y, wide, high);
            case YOUTUBE -> AppWidgets.youtube(c, phone, x, y, wide, high);
            case CHATGPT, CLAUDE -> AppWidgets.ask(c, what.app, small, x, y, wide, high);
            case REMINDERS -> ToolWidgets.reminders(c, phone, size, x, y, wide, high);
            case SCREEN_TIME -> ToolWidgets.time(c, phone, size, x, y, wide, high);
            case PEOPLE, PETS -> ToolWidgets.find(c, phone, what == Layout.Widget.PETS, small, x, y, wide, high);
            case TRADES -> ToolWidgets.wallet(c, phone, x, y, wide, high);
            case SHAZAM -> ToolWidgets.shazam(c, phone, small, x, y, wide, high);
        }
    }

    /** What most of them are on: white, or almost black at night. */
    static void card(Canvas c, float x, float y, float wide, float high) {
        c.box(x, y, wide, high, ROUND, Canvas.CARD);
        c.rim(x, y, wide, high, ROUND, Canvas.isDark() ? 0.6F : 0.3F);
    }

    /** When there's nothing to show yet. */
    static void nothing(Canvas c, Canvas.Mark mark, String key, float x, float y, float wide, float high) {
        c.mark(mark, x + wide / 2 - 4, y + high / 2 - 7, 8, Canvas.FAINT);
        c.centered(c.fit(Canvas.say(key), 0.33F, wide - 4), x + wide / 2, y + high / 2 + 3, 0.33F, Canvas.SOFT);
    }

    /** What it's like outside, in the world. */
    private static void weather(Canvas c, Phone phone, Layout.Size how, float x, float y, float wide, float high) {
        boolean large = how != Layout.Size.SMALL;
        Weather w = phone.weather.now();
        WeatherPage.sky(c, w, x, y, wide, high, ROUND);
        c.rim(x, y, wide, high, ROUND, 0.6F);
        c.bold(c.boldFit(w.title, 0.38F, (large ? wide / 2 : wide) - 6), x + 3, y + 3.2F, 0.38F, Canvas.WHITE);
        c.text(Letters.LIGHT.of(phone.degrees(w.warm)), x + 2.8F, y + 6.8F, large ? 1 : 1.08F, Canvas.WHITE);
        String range = w.days.isEmpty() ? "" : Canvas.say("high_low", phone.degrees(w.high), phone.degrees(w.low));
        boolean sky = w.place == Weather.Place.SKY;
        if (!large) {
            if (sky) c.sky(w.sky, x + 1.8F, y + high - 14.2F, 5.6F);
            c.bold(c.boldFit(w.how, 0.32F, wide - 5), x + 3, y + high - 8.4F, 0.32F, Canvas.WHITE);
            c.bold(c.boldFit(range, 0.3F, wide - 5), x + 3, y + high - 4.8F, 0.3F, 0xE6FFFFFF);
            return;
        }
        float right = x + wide - 3.2F;
        if (sky) c.sky(w.sky, right - 6, y + 2, 6.5F);
        c.boldRight(c.boldFit(w.how, 0.34F, wide / 2), right, y + 9.2F, 0.34F, Canvas.WHITE);
        c.boldRight(range, right, y + 12.8F, 0.31F, 0xE6FFFFFF);
        int count = Math.min(6, w.hours.size());
        float each = (wide - 4) / Math.max(1, count);
        for (int i = 0; i < count; i++) {
            Weather.Hour hour = w.hours.get(i);
            float middle = x + 2 + each * (i + 0.5F);
            c.boldCentered(i == 0 ? Canvas.say("now_title") : WeatherPage.clock(hour.time(), false), middle, y + 16.4F, 0.27F, 0xCCFFFFFF);
            c.sky(hour.sky(), middle - 2.6F, y + 18.8F, 5.2F);
            c.boldCentered(phone.degrees(hour.warm()), middle, y + 24.4F, 0.32F, Canvas.WHITE);
        }
        if (how == Layout.Size.LARGE) WeatherPage.days(c, phone, w, x + 3, y + 30, wide - 6, high - 31.5F);
    }

    /** The world around the player. */
    private static void map(Canvas c, Phone phone, float x, float y, float wide, float high) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        MapsPage.map(c, phone.atlas, x, y, wide, high, ROUND, player == null ? 0 : player.getX(), player == null ? 0 : MapsPage.down(player), 0.5F);
        if (player != null) MapsPage.player(c, x + wide / 2, y + high / 2, player.getYaw());
        c.rim(x, y, wide, high, ROUND, 0.9F);
    }

    /** The first note of the list, on yellow and white paper like the app's icon. The large one has more of them. */
    private static void notes(Canvas c, Phone phone, Layout.Size how, float x, float y, float wide, float high) {
        c.box(x, y, wide, high, ROUND, 0xFFFFCC14);
        c.box(x, y + 8.5F, wide, high - 8.5F, ROUND, Canvas.CARD);
        c.rect(x, y + 8.5F, wide, ROUND, Canvas.CARD);
        c.bold(Canvas.say("app.notes"), x + 3.2F, y + 3, 0.38F, Canvas.WHITE);
        c.rim(x, y, wide, high, ROUND, 0.6F);
        List<Notes.Note> all = phone.notes.shown();
        if (all.isEmpty()) {
            c.centered(Canvas.say("no_notes"), x + wide / 2, y + 7 + (high - 7) / 2, 0.36F, Canvas.SOFT);
            return;
        }
        float size = 0.34F, line = 3.9F, at = y + 11.4F;
        if (how == Layout.Size.LARGE) {
            c.boldRight(String.valueOf(all.size()), x + wide - 3.2F, y + 3, 0.38F, Canvas.WHITE);
            for (int i = 0; i < Math.min(5, all.size()); i++, at += 10.4F) {
                Notes.Note note = all.get(i);
                if (i > 0) c.rect(x + 3, at - 2.1F, wide - 3, 0.22F, Canvas.FILL);
                c.bold(c.boldFit(note.title(), 0.38F, wide - 6), x + 3, at, 0.38F, Canvas.INK);
                String when = Canvas.when(note.changed);
                c.text(when, x + 3, at + 4.2F, 0.31F, Canvas.INK);
                float next = x + 5 + c.width(when) * 0.31F;
                c.text(c.fit(note.rest().replace('\n', ' '), 0.31F, x + wide - 3 - next), next, at + 4.2F, 0.31F, Canvas.SOFT);
            }
            return;
        }
        Notes.Note note = all.getFirst();
        c.bold(c.boldFit(note.title(), size, wide - 6), x + 3, at, size, Canvas.INK);
        at += line + 0.4F;
        for (OrderedText one : c.wrap(note.rest(), size, wide - 6)) {
            if (at + line > y + high - 1.5F) break;
            c.text(one, x + 3, at, size, Canvas.SOFT);
            at += line;
        }
    }
}
