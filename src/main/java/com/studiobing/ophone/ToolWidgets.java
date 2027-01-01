package com.studiobing.ophone;

import net.minecraft.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** The widgets of Reminders, Screen Time, Find My, Wallet, and Shazam. */
final class ToolWidgets {
    private ToolWidgets() {
    }

    // ---------------------------------------------------------------- reminders

    /** What's to do today, or else all there is. It can be checked off right here. */
    static void reminders(Canvas c, Phone phone, Layout.Size size, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        List<Reminders.Line> all = phone.reminders.today();
        Reminders.Pile pile = phone.reminders.piles().getFirst();
        boolean today = !all.isEmpty();
        if (!today) all = phone.reminders.lines(pile);
        String title = today ? Canvas.say("today") : pile.name, count = String.valueOf(all.size());
        int color = today ? Canvas.BLUE : pile.color;
        boolean medium = size == Layout.Size.MEDIUM;
        float left = x + 3.2F, room = wide - 6.4F, at = y + 3.4F;
        Runnable open = () -> phone.open(App.REMINDERS, today ? "today" : pile.id);
        c.spot(x, y, wide, high, open);
        if (medium) {
            // The number has its own side, like in the app.
            c.bold(count, left, at, 0.86F, Canvas.INK);
            c.bold(c.boldFit(title, 0.4F, 17), left, y + high - 6.4F, 0.4F, color);
            left += 19;
            room -= 19;
        } else {
            c.bold(c.boldFit(title, 0.42F, room - 8), left, at + 0.4F, 0.42F, color);
            c.boldRight(count, x + wide - 3.4F, at - 0.6F, 0.56F, Canvas.INK);
            at += 6.2F;
        }
        if (all.isEmpty()) {
            c.text(c.fit(Canvas.say("widget.all_done"), 0.34F, room), left, medium ? y + high / 2 - 1.3F : at + 1, 0.34F, Canvas.SOFT);
            return;
        }
        boolean large = size == Layout.Size.LARGE;
        for (Reminders.Line one : all) {
            boolean two = !one.when().isEmpty() && size != Layout.Size.SMALL;
            float row = two ? 8 : large ? 6.6F : 5.4F;
            if (at + row > y + high - 0.8F) break;
            float middle = at + 2.4F;
            c.disc(left + 1.7F, middle, 1.75F, Canvas.mix(color, Canvas.CARD, 0.35F));
            c.disc(left + 1.7F, middle, 1.4F, Canvas.CARD);
            float text = size == Layout.Size.SMALL ? 0.31F : 0.35F, in = size == Layout.Size.SMALL ? 4.4F : 5;
            // On a small one it can come closer to the edge, or there'd be no more than a word.
            c.text(c.fit(one.title(), text, size == Layout.Size.SMALL ? room - 2.6F : room - 5), left + in, at + 2.35F - 3.5F * text, text, Canvas.INK);
            if (two) c.text(c.fit(one.when(), 0.28F, room - 5), left + 5, at + 4.6F, 0.28F, one.late() ? Canvas.RED : Canvas.SOFT);
            // Only the circle, or somebody who wants to open the app has done something without knowing.
            c.spot(left - 1.5F, at - 0.4F, 6, row, () -> phone.reminders.complete(one.id()));
            at += row;
        }
    }

    // ---------------------------------------------------------------- screen time

    /** How long the phone was used today, when that was, and with what. */
    static void time(Canvas c, Phone phone, Layout.Size size, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        c.spot(x, y, wide, high, () -> phone.open(App.SETTINGS, "screentime"));
        ScreenTime screen = phone.screen;
        List<ScreenTime.Use> top = screen.top(size == Layout.Size.SMALL ? 3 : size == Layout.Size.MEDIUM ? 3 : 6);
        String total = ScreenTime.length(screen.total());
        float left = x + 3.2F;
        if (size == Layout.Size.SMALL) {
            c.text(c.fit(Canvas.say("widget.screen_time"), 0.3F, wide - 6), left, y + 3.2F, 0.3F, Canvas.SOFT);
            float large = Within.of((wide - 6.4F) / Math.max(1, c.boldWidth(total)), 0.4F, 0.74F);
            c.bold(total, left, y + 6.8F, large, Canvas.INK);
            hours(c, screen, left, y + 14, wide - 6.4F, high - 23.4F);
            for (int i = 0; i < top.size(); i++) c.icon(top.get(i).app(), left + i * 6.4F, y + high - 7.6F, 5.2F);
            return;
        }
        boolean large = size == Layout.Size.LARGE;
        float half = large ? wide - 6.4F : wide * 0.5F - 3.6F, bars = large ? 15 : high - 18.6F;
        c.text(Canvas.say("widget.screen_time"), left, y + 3.2F, 0.31F, Canvas.SOFT);
        c.bold(total, left, y + 6.8F, 0.74F, Canvas.INK);
        hours(c, screen, left, y + 14, half, bars);
        // Which part of the day that was.
        for (int i = 0; i < 4; i += large ? 1 : 2) c.text(Canvas.say("widget.hour." + i), left + half * i / 4, y + 14.6F + bars, 0.22F, Canvas.SOFT);
        float from = large ? left : x + wide * 0.5F + 2.4F, at = large ? y + 20.4F + bars : y + 3, room = large ? wide - 6.4F : wide * 0.5F - 5.6F, row = large ? 7.4F : (high - 5) / 3;
        if (top.isEmpty()) c.text(c.fit(Canvas.say("widget.no_use"), 0.33F, room), from, large ? at + 2 : y + high / 2 - 1.3F, 0.33F, Canvas.SOFT);
        int most = top.isEmpty() ? 1 : Math.max(1, top.getFirst().much());
        for (ScreenTime.Use one : top) {
            if (at + row > y + high + 0.5F) break;
            float middle = at + row / 2;
            c.icon(one.app(), from, middle - 2.9F, 5.8F);
            String length = ScreenTime.length(one.much());
            float text = from + 7.4F, wideLength = c.width(length) * 0.29F;
            c.bold(c.boldFit(one.app().title(), 0.32F, large ? room - 9 - wideLength : room - 7.4F), text, large ? middle - 2.7F : middle - 2.9F, 0.32F, Canvas.INK);
            if (large) {
                c.right(length, from + room, middle - 2.6F, 0.29F, Canvas.SOFT);
                float bar = room - 7.4F;
                c.box(text, middle + 1.2F, bar, 1, 0.5F, Canvas.FILL);
                c.box(text, middle + 1.2F, Math.max(1, bar * one.much() / most), 1, 0.5F, Canvas.BLUE);
            } else c.text(length, text, middle + 0.5F, 0.29F, Canvas.SOFT);
            at += row;
        }
    }

    /** A bar for every hour, as high as the part of it that the phone was used. */
    private static void hours(Canvas c, ScreenTime screen, float x, float y, float wide, float high) {
        int[] all = screen.hours();
        float each = wide / all.length;
        for (int i = 0; i <= 2; i++) c.rect(x, y + high * i / 2 - 0.1F, wide, 0.2F, Canvas.LINE);
        for (int i = 0; i < all.length; i++) {
            float tall = high * Math.min(1, all[i] / 3_600_000F);
            if (all[i] > 0) c.box(x + each * i + each * 0.15F, y + high - Math.max(0.6F, tall), each * 0.7F, Math.max(0.6F, tall), each * 0.2F, Canvas.BLUE);
        }
    }

    // ---------------------------------------------------------------- find my

    /** Somebody or something to find. */
    private record Where(String title, String under, double x, double z, @Nullable Toward way, long seen, boolean now, Face face, String how) {
    }

    private interface Face {
        void draw(float x, float y, float size);
    }

    /** Who shares with this player, those who are close first. */
    private static List<Where> friends(@Nullable Canvas c, Phone phone) {
        List<Where> all = new ArrayList<>();
        for (FindMy.Friend one : phone.findmy.friends()) {
            if (!one.theirs) continue;
            Places.Place place = phone.findmy.place(one);
            double[] at = phone.findmy.at(one);
            Toward way = place == null || !here(place.world()) ? null : Toward.of(at[0], at[1], at[2]);
            all.add(new Where(one.title(), way == null ? place == null ? "" : FindMyPage.dimension(place.world()) : way.blocks(), at[0], at[2], way, one.seen, phone.findmy.live(one), (x, y, size) -> Contacts.face(c, one.name, x, y, size), "friend:" + one.uuid));
        }
        return sorted(all);
    }

    /** The closest friend, for the lock screen. */
    record Close(String title, String under, @Nullable Toward way) {
    }

    static @Nullable Close closest(Phone phone) {
        // Nothing's drawn, so there's no need for something to draw on.
        List<Where> all = friends(null, phone);
        return all.isEmpty() ? null : new Close(all.getFirst().title, all.getFirst().under, all.getFirst().way);
    }

    private static List<Where> pets(Canvas c, Phone phone) {
        List<Where> all = new ArrayList<>();
        for (Pets.Pet one : phone.findmy.pets.all()) {
            if (one.dead) continue;
            Toward way = one.carried() || !here(one.world) ? null : Toward.of(one.nowX(), one.nowY(), one.nowZ());
            all.add(new Where(one.title(), one.carried() ? Canvas.say("find.shoulder") : way == null ? FindMyPage.dimension(one.world) : way.blocks(), one.nowX(), one.nowZ(), way, one.seen, one.here(), (x, y, size) -> PetFaces.draw(c, one, x, y, size), "pet:" + one.uuid));
        }
        return sorted(all);
    }

    private static List<Where> sorted(List<Where> all) {
        all.sort(Comparator.comparing((Where one) -> one.way == null).thenComparing(one -> one.way == null ? -one.seen : one.way.far()));
        return all;
    }

    private static boolean here(String map) {
        var world = net.minecraft.client.MinecraftClient.getInstance().world;
        return world != null && Atlas.name(world).equals(map);
    }

    /** The closest one on the map, and on a wide one the next ones beside it. */
    static void find(Canvas c, Phone phone, boolean pets, boolean small, float x, float y, float wide, float high) {
        List<Where> all = pets ? pets(c, phone) : friends(c, phone);
        if (all.isEmpty()) {
            Widgets.card(c, x, y, wide, high);
            Widgets.nothing(c, pets ? Canvas.Mark.PAW : Canvas.Mark.PEOPLE, pets ? "find.no_pets" : "widget.nobody", x, y, wide, high);
            c.spot(x, y, wide, high, () -> phone.open(App.FINDMY, pets ? "pets" : "people"));
            return;
        }
        Where first = all.getFirst();
        if (!small) Widgets.card(c, x, y, wide, high);
        float map = small ? wide : wide * 0.47F;
        // Somebody in another world is on no map that could be shown here.
        if (first.way != null) MapsPage.map(c, phone.atlas, x, y, map, high, Widgets.ROUND, first.x, first.z, 0.6F);
        else c.fade(x, y, map, high, Widgets.ROUND, 0xFF5AC46A, 0xFF1F8F4D);
        float face = 11, middle = x + map / 2, top = y + (small ? 5 : 6);
        c.disc(middle, top + face / 2, face / 2 + 1, Canvas.WHITE);
        first.face.draw(middle - face / 2, top, face);
        c.fade(x, y + high - 14, map, 14, Widgets.ROUND, 0x00000000, 0x99000000);
        c.bold(c.boldFit(first.title, 0.38F, map - 6), x + 3.2F, y + high - 9, 0.38F, Canvas.WHITE);
        c.text(c.fit(first.under, 0.31F, map - 6), x + 3.2F, y + high - 5, 0.31F, 0xE6FFFFFF);
        if (small) c.rim(x, y, wide, high, Widgets.ROUND, 0.9F);
        c.spot(x, y, map, high, () -> phone.open(App.FINDMY, first.how));
        if (small) return;
        float left = x + map + 2.6F, room = wide - map - 5.4F, row = (high - 3) / 3;
        if (all.size() == 1) c.centered(c.fit(Canvas.say(pets ? "widget.no_more_pets" : "widget.no_more_people"), 0.31F, room), left + room / 2, y + high / 2 - 1.2F, 0.31F, Canvas.SOFT);
        for (int i = 1; i < Math.min(4, all.size()); i++) {
            Where one = all.get(i);
            float at = y + 1.5F + (i - 1) * row;
            one.face.draw(left, at + row / 2 - 3.3F, 6.6F);
            c.bold(c.boldFit(one.title, 0.33F, room - 8.4F), left + 8.4F, at + row / 2 - 2.9F, 0.33F, Canvas.INK);
            c.text(c.fit(one.under, 0.28F, room - 8.4F), left + 8.4F, at + row / 2 + 0.6F, 0.28F, Canvas.SOFT);
            c.spot(left - 1, at, room + 2, row, () -> phone.open(App.FINDMY, one.how));
        }
    }

    // ---------------------------------------------------------------- wallet

    /** Who somebody has traded with lately, and what they got. */
    static void wallet(Canvas c, Phone phone, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        c.spot(x, y, wide, high, () -> phone.open(App.WALLET));
        List<Trades.Receipt> all = phone.trades.past();
        if (all.isEmpty()) {
            Widgets.nothing(c, Canvas.Mark.TRADE, "widget.no_trades", x, y, wide, high);
            return;
        }
        c.bold(Canvas.say("latest_trades"), x + 3.2F, y + 3.2F, 0.35F, Canvas.SOFT);
        float row = (high - 9) / 2;
        for (int i = 0; i < Math.min(2, all.size()); i++) {
            Trades.Receipt one = all.get(i);
            float at = y + 7.6F + i * row;
            if (i > 0) c.rect(x + 12, at, wide - 12, 0.2F, Canvas.LINE);
            Contacts.face(c, one.with, x + 3, at + row / 2 - 3.6F, 7.2F);
            List<ItemStack> got = phone.trades.items(one.got);
            float items = Math.min(4, got.size()) * 6.2F;
            for (int j = 0; j < Math.min(4, got.size()); j++) c.item(got.get(j), x + wide - 2.6F - items + j * 6.2F, at + row / 2 - 2.8F, 5.6F);
            c.bold(c.boldFit(Contacts.name(one.with), 0.35F, wide - 16 - items), x + 12, at + row / 2 - 3.1F, 0.35F, Canvas.INK);
            c.text(Canvas.when(one.time), x + 12, at + row / 2 + 0.7F, 0.28F, Canvas.SOFT);
        }
    }

    // ---------------------------------------------------------------- shazam

    static void shazam(Canvas c, Phone phone, boolean small, float x, float y, float wide, float high) {
        c.fade(x, y, wide, high, Widgets.ROUND, 0xFF2EA8FF, 0xFF0A5BE0);
        c.rim(x, y, wide, high, Widgets.ROUND, 0.6F);
        List<Shazam.Found> all = phone.shazam.all();
        float side = small ? wide : wide * 0.42F, middle = x + side / 2, size = 14;
        c.disc(middle, y + high / 2 - 3, size / 2 + 1.6F, 0x26FFFFFF);
        c.icon(App.SHAZAM, middle - size / 2 + 1.5F, y + high / 2 - 3 - size / 2 + 1.5F, size - 3);
        String tap = Canvas.say("widget.tap_shazam");
        float text = Within.of((side - 4) / Math.max(1, c.boldWidth(tap)), 0.22F, 0.35F);
        c.boldCentered(c.boldFit(tap, text, side - 3.5F), middle, y + high - 5.4F - 3.5F * text, text, Canvas.WHITE);
        c.spot(x, y, side, high, () -> phone.open(App.SHAZAM, "listen"));
        if (small) return;
        float left = x + side + 1, room = wide - side - 4.4F, row = 7.2F;
        c.bold(Canvas.say("widget.shazam_last"), left, y + 2.8F, 0.3F, 0xB3FFFFFF);
        if (all.isEmpty()) c.text(c.fit(Canvas.say("widget.shazam_none"), 0.33F, room), left, y + 9, 0.33F, Canvas.WHITE);
        for (int i = 0; i < Math.min(3, all.size()); i++) {
            Shazam.Found one = all.get(i);
            float at = y + 6.6F + i * row;
            c.bold(c.boldFit(one.name, 0.34F, room), left, at, 0.34F, Canvas.WHITE);
            c.text(c.fit(one.music() && one.artist != null ? one.artist : one.doing, 0.28F, room), left, at + 3.5F, 0.28F, 0xCCFFFFFF);
        }
        c.spot(left - 1, y, wide - side, high, () -> phone.open(App.SHAZAM));
    }
}
