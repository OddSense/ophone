package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.OrderedText;

import java.util.List;

/** What the widgets on the home screen look like, small ones and ones as wide as the screen. */
final class Widgets {
    private static final float ROUND = Home.WIDGET;

    private Widgets() {
    }

    static void draw(Canvas c, Phone phone, Layout.Widget what, boolean large, float x, float y, float wide, float high) {
        switch (what) {
            case WEATHER -> weather(c, phone, large, x, y, wide, high);
            case MAPS -> map(c, phone, x, y, wide, high);
            case NOTES -> notes(c, phone, x, y, wide, high);
            case FITNESS -> FitnessPage.widget(c, phone, large, x, y, wide, high, ROUND);
        }
    }

    /** What it's like outside, in the world. */
    private static void weather(Canvas c, Phone phone, boolean large, float x, float y, float wide, float high) {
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
            c.boldCentered(i == 0 ? Canvas.say("now_title") : WeatherPage.clock(hour.time(), false), middle, y + 17.6F, 0.27F, 0xCCFFFFFF);
            c.sky(hour.sky(), middle - 2.6F, y + 20.4F, 5.2F);
            c.boldCentered(phone.degrees(hour.warm()), middle, y + 26.8F, 0.32F, Canvas.WHITE);
        }
    }

    /** The world around the player. */
    private static void map(Canvas c, Phone phone, float x, float y, float wide, float high) {
        ClientPlayerEntity player = MinecraftClient.getInstance().player;
        MapsPage.map(c, phone.atlas, x, y, wide, high, ROUND, player == null ? 0 : player.getX(), player == null ? 0 : MapsPage.down(player), 0.5F);
        if (player != null) MapsPage.player(c, x + wide / 2, y + high / 2, player.getYaw());
        c.rim(x, y, wide, high, ROUND, 0.9F);
    }

    /** The first note of the list, on yellow and white paper like the app's icon. */
    private static void notes(Canvas c, Phone phone, float x, float y, float wide, float high) {
        c.box(x, y, wide, high, ROUND, 0xFFFFCC14);
        c.box(x, y + 8.5F, wide, high - 8.5F, ROUND, 0xFFFDFDFD);
        c.rect(x, y + 8.5F, wide, ROUND, 0xFFFDFDFD);
        c.bold(Canvas.say("app.notes"), x + 3.2F, y + 3, 0.38F, Canvas.WHITE);
        c.rim(x, y, wide, high, ROUND, 0.6F);
        List<Notes.Note> all = phone.notes.shown();
        if (all.isEmpty()) {
            c.centered(Canvas.say("no_notes"), x + wide / 2, y + 18.5F, 0.36F, 0xFF8E8E93);
            return;
        }
        Notes.Note note = all.getFirst();
        float size = 0.34F, line = 3.9F, at = y + 11.4F;
        c.bold(c.boldFit(note.title(), size, wide - 6), x + 3, at, size, 0xFF1C1C1E);
        at += line + 0.4F;
        for (OrderedText one : c.wrap(note.rest(), size, wide - 6)) {
            if (at + line > y + high - 1.5F) break;
            c.text(one, x + 3, at, size, 0xFF6C6C70);
            at += line;
        }
    }
}
