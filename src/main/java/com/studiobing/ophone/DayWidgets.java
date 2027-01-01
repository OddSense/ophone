package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The widgets of the calendar and the clock. */
final class DayWidgets {
    /** How far ahead it looks for the next events. */
    private static final int AHEAD = 14;
    private static final int RED = 0xFFFF3B30, HAND = 0xFFFF9F0A;

    private DayWidgets() {
    }

    // ---------------------------------------------------------------- the calendar

    /** An event on a day that it's on. */
    private record Next(LocalDate day, Calendar.One one) {
    }

    /** What's still to come, today and on the days after. */
    private static List<Next> coming(Phone phone, LocalDateTime now, int most) {
        List<Next> all = new ArrayList<>();
        for (int i = 0; i < AHEAD && all.size() < most; i++) {
            LocalDate day = now.toLocalDate().plusDays(i);
            for (Calendar.One one : phone.calendar.on(day)) {
                if (all.size() < most && (one.fills(day) || one.end().isAfter(now))) all.add(new Next(day, one));
            }
        }
        return all;
    }

    /** The day, and what's next. */
    static void next(Canvas c, Phone phone, Layout.Size size, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        c.bold(today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault()).toUpperCase(Locale.ROOT), x + 3.2F, y + 3.2F, 0.27F, RED);
        c.text(Letters.LIGHT.of(String.valueOf(today.getDayOfMonth())), x + 3, y + 5.6F, 0.9F, Canvas.INK);
        List<Next> all = coming(phone, now, size == Layout.Size.LARGE ? 7 : size == Layout.Size.MEDIUM ? 5 : 2);
        float row = 6.6F;
        if (size == Layout.Size.SMALL) {
            // Only what's today, as there's no room for saying which day it is.
            List<Next> mine = all.stream().filter(one -> one.day.equals(today)).toList();
            if (mine.isEmpty()) free(c, x + 3.2F, y + high, wide - 6);
            for (int i = 0; i < mine.size(); i++) event(c, phone, mine.get(i), x + 3.2F, y + high - 1.7F - (mine.size() - i) * row, wide - 5.2F);
            return;
        }
        if (size == Layout.Size.MEDIUM) {
            float half = x + wide * 0.47F, left = wide * 0.47F - 4.2F;
            List<Next> mine = all.stream().filter(one -> one.day.equals(today)).limit(2).toList(), later = all.subList(mine.size(), all.size());
            if (mine.isEmpty()) free(c, x + 3.2F, y + high, left);
            for (int i = 0; i < mine.size(); i++) event(c, phone, mine.get(i), x + 3.2F, y + high - 1.7F - (mine.size() - i) * row, left);
            list(c, phone, later, today, half, y + 3.2F, x + wide - 2.5F - half, y + high - 1);
            return;
        }
        if (all.isEmpty() || !all.getFirst().day.equals(today)) c.right(Canvas.say("no_events_today"), x + wide - 3.2F, y + 10, 0.33F, Canvas.SOFT);
        c.rect(x + 3.2F, y + 15.6F, wide - 6.4F, 0.22F, Canvas.LINE);
        list(c, phone, all, today, x + 3.2F, y + 18, wide - 6.4F, y + high - 1);
    }

    /** When the next event starts, or which day it's on. */
    static String first(Phone phone) {
        List<Next> all = coming(phone, LocalDateTime.now(), 1);
        if (all.isEmpty()) return "-";
        Next next = all.getFirst();
        boolean today = next.day.equals(LocalDate.now());
        if (today && !next.one.fills(next.day)) return next.one.start().format(Canvas.TIME);
        return today ? Canvas.say("today") : next.day.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault());
    }

    /** What it is and when, or null if there's nothing for the next two weeks. */
    static String @Nullable [] soon(Phone phone) {
        List<Next> all = coming(phone, LocalDateTime.now(), 1);
        if (all.isEmpty()) return null;
        Next next = all.getFirst();
        LocalDate today = LocalDate.now();
        boolean fills = next.one.fills(next.day);
        String day = next.day.equals(today.plusDays(1)) ? Canvas.say("tomorrow") : next.day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault());
        return new String[]{next.one.event().name(), !next.day.equals(today) ? day : fills ? Canvas.say("today") : Canvas.HOUR.format(next.one.start())};
    }

    /** Like "Thu 31". */
    static String today() {
        LocalDate today = LocalDate.now();
        return today.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + today.getDayOfMonth();
    }

    private static void free(Canvas c, float x, float bottom, float room) {
        List<net.minecraft.text.OrderedText> lines = c.wrap(Canvas.say("no_events_today"), 0.33F, room);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), x, bottom - 2.6F - (lines.size() - i) * 3.7F, 0.33F, Canvas.SOFT);
    }

    /** Events below each other, with the name of the day above the first one of it. */
    private static void list(Canvas c, Phone phone, List<Next> all, LocalDate last, float x, float y, float room, float end) {
        LocalDate today = LocalDate.now();
        float start = y;
        for (Next one : all) {
            boolean other = !one.day.equals(last);
            if (y + (other ? 10 : 6.4F) > end) return;
            if (other) {
                if (y > start) y += 1;
                String name = one.day.equals(today.plusDays(1)) ? Canvas.say("tomorrow") : one.day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.getDefault());
                c.bold(name.toUpperCase(Locale.ROOT), x, y, 0.24F, Canvas.SOFT);
                y += 3.4F;
                last = one.day;
            }
            event(c, phone, one, x, y, room);
            y += 7;
        }
    }

    private static void event(Canvas c, Phone phone, Next next, float x, float y, float room) {
        Calendar.One one = next.one;
        int ink = one.event().ink();
        c.box(x, y, room, 6.2F, 1.2F, ink & 0xFFFFFF | (Canvas.isDark() ? 0x40000000 : 0x26000000));
        c.box(x, y, 0.8F, 6.2F, 0.4F, ink);
        c.bold(c.boldFit(one.event().name(), 0.29F, room - 2.6F), x + 1.7F, y + 0.8F, 0.29F, Canvas.INK);
        String when = one.fills(next.day) ? Canvas.say("all_day") : Canvas.HOUR.format(one.start());
        c.text(c.fit(when, 0.25F, room - 2.6F), x + 1.7F, y + 3.6F, 0.25F, Canvas.SOFT);
        c.spot(x, y, room, 6.2F, () -> {
            phone.open(App.CALENDAR);
            if (phone.page() instanceof CalendarPage page) page.show(one);
        });
    }

    /** All of this month. */
    static void month(Canvas c, Phone phone, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        LocalDate today = LocalDate.now(), first = Calendar.week(today.withDayOfMonth(1));
        YearMonth month = YearMonth.from(today);
        c.bold(month.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).toUpperCase(Locale.ROOT), x + 3.2F, y + 2.8F, 0.27F, RED);
        int rows = Calendar.rows(month), at = 0;
        float left = x + 1.9F, step = (wide - 3.8F) / 7, top = y + 9.8F, line = (y + high - 2.3F - top) / rows;
        for (DayOfWeek day : Calendar.week()) {
            c.boldCentered(day.getDisplayName(TextStyle.NARROW, Locale.getDefault()), left + step * (at++ + 0.5F), y + 6.4F, 0.21F, Canvas.SOFT);
        }
        for (int i = 0; i < rows * 7; i++) {
            LocalDate day = first.plusDays(i);
            if (day.getMonth() != today.getMonth()) continue;
            float middle = left + step * (i % 7 + 0.5F), centerY = top + line * (i / 7 + 0.5F);
            boolean now = day.equals(today), weekend = day.getDayOfWeek().getValue() > 5;
            if (now) c.disc(middle, centerY, Math.min(step, line + 0.5F) / 2, RED);
            c.boldCentered(String.valueOf(day.getDayOfMonth()), middle, centerY - 0.95F, 0.25F, now ? Canvas.WHITE : weekend ? Canvas.SOFT : Canvas.INK);
        }
    }

    // ---------------------------------------------------------------- the clock

    /** What time it is somewhere. Null for the world while there's none. */
    static @Nullable LocalTime time(String city, ZonedDateTime now) {
        if (!city.equals(Clock.WORLD)) {
            Cities.City known = Cities.of(city);
            return known == null ? null : now.withZoneSameInstant(known.zone()).toLocalTime();
        }
        var game = MinecraftClient.getInstance().world;
        if (game == null) return null;
        // Between its minutes the hand goes on, as they're less than a second long.
        double minutes = (Math.floorMod(game.getTimeOfDay(), 24_000L) * 0.06 + 6 * 60) % (24 * 60);
        return LocalTime.ofSecondOfDay(Math.min(86_399, (long) (minutes * 60)));
    }

    private static List<String> shown(Phone phone, ZonedDateTime now) {
        return phone.clock.cities().stream().filter(city -> time(city, now) != null).toList();
    }

    /** The first one that's somewhere else, where it's another time. */
    static @Nullable String elsewhere(Phone phone) {
        ZonedDateTime now = ZonedDateTime.now();
        for (String city : shown(phone, now)) if (!city.equals(Clock.WORLD) && !Cities.of(city).zone().getRules().getOffset(now.toInstant()).equals(now.getOffset())) return city;
        return null;
    }

    /** The first three letters, like on a ticket. */
    static String brief(String city) {
        String[] words = city.split(" ");
        if (words.length > 1) return (words[0].substring(0, 1) + words[1].charAt(0)).toUpperCase(Locale.ROOT);
        String letters = city.replaceAll("[^\\p{L}]", "");
        return letters.substring(0, Math.min(3, letters.length())).toUpperCase(Locale.ROOT);
    }

    private static String name(String city) {
        return city.equals(Clock.WORLD) ? Canvas.say("minecraft") : city;
    }

    /** "+8HRS", or which day it is in the game. */
    private static String away(String city, ZonedDateTime now) {
        if (city.equals(Clock.WORLD)) return Canvas.say("day", Math.floorDiv(MinecraftClient.getInstance().world.getTimeOfDay(), 24_000L) + 1);
        String all = CitiesTab.away(now, now.withZoneSameInstant(Cities.of(city).zone()));
        return all.substring(all.indexOf(", ") + 2);
    }

    /** The first one of the list, on a face that fills it. */
    static void city(Canvas c, Phone phone, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        ZonedDateTime now = ZonedDateTime.now();
        List<String> all = shown(phone, now);
        String city = all.isEmpty() ? null : all.getFirst();
        LocalTime time = city == null ? now.toLocalTime() : time(city, now);
        float middleX = x + wide / 2, middleY = y + high / 2, radius = Math.min(wide, high) / 2 - 1.7F;
        boolean night = night(time);
        int ink = night ? Canvas.WHITE : Canvas.BLACK, soft = night ? 0xFFA5A5AB : 0xFF6C6C70;
        c.disc(middleX, middleY, radius, face(night));
        for (int i = 0; i < 12; i++) {
            double turn = Math.PI * 2 * (i + 1) / 12;
            c.boldCentered(String.valueOf(i + 1), middleX + (float) Math.sin(turn) * radius * 0.81F, middleY - (float) Math.cos(turn) * radius * 0.81F - 1.25F, 0.33F, ink);
        }
        if (city != null) {
            c.boldCentered(c.boldFit(name(city), 0.24F, radius * 1.05F), middleX, middleY - radius * 0.47F, 0.24F, soft);
            c.centered(away(city, now), middleX, middleY + radius * 0.33F, 0.22F, soft);
        }
        hands(c, time, middleX, middleY, radius, ink, city != null && city.equals(Clock.WORLD) ? -1 : now.getSecond() + now.getNano() / 1e9F);
    }

    /** Four of them, with their names below. */
    static void cities(Canvas c, Phone phone, float x, float y, float wide, float high) {
        Widgets.card(c, x, y, wide, high);
        ZonedDateTime now = ZonedDateTime.now();
        List<String> all = shown(phone, now);
        if (all.isEmpty()) {
            Widgets.nothing(c, Canvas.Mark.GLOBE, "no_cities", x, y, wide, high);
            return;
        }
        int count = Math.min(4, all.size());
        float step = (wide - 3) / count, radius = Math.min(6.3F, step / 2 - 0.7F);
        for (int i = 0; i < count; i++) {
            String city = all.get(i);
            LocalTime time = time(city, now);
            float middleX = x + 1.5F + step * (i + 0.5F), middleY = y + 9.6F;
            boolean night = night(time);
            int ink = night ? Canvas.WHITE : Canvas.BLACK;
            c.disc(middleX, middleY, radius, face(night));
            for (int hour = 0; hour < 12; hour++) {
                double turn = Math.PI * 2 * hour / 12;
                float sin = (float) Math.sin(turn), cos = (float) Math.cos(turn), from = hour % 3 == 0 ? 0.76F : 0.84F;
                c.line(middleX + sin * radius * from, middleY - cos * radius * from, middleX + sin * radius * 0.92F, middleY - cos * radius * 0.92F, 0.32F, ink & 0xFFFFFF | 0x99000000);
            }
            hands(c, time, middleX, middleY, radius, ink, city.equals(Clock.WORLD) ? -1 : now.getSecond() + now.getNano() / 1e9F);
            // A long one gets a little smaller before it's cut off.
            float size = Within.of((step - 1.8F) / Math.max(1, c.boldWidth(name(city))), 0.24F, 0.3F);
            c.boldCentered(c.boldFit(name(city), size, step - 0.4F), middleX, y + 18, size, Canvas.INK);
            c.centered(Canvas.HOUR.format(time), middleX, y + 21.4F, 0.26F, Canvas.SOFT);
            c.centered(away(city, now), middleX, y + 24.4F, 0.24F, Canvas.SOFT);
        }
    }

    private static boolean night(LocalTime time) {
        return time.getHour() < 6 || time.getHour() >= 18;
    }

    private static int face(boolean night) {
        // It has to stand out from what it's on, whatever that is.
        return night ? Canvas.isDark() ? 0xFF000000 : 0xFF1C1C1E : Canvas.isDark() ? Canvas.WHITE : 0xFFF2F2F7;
    }

    /** @param seconds or below 0 without a hand for them */
    private static void hands(Canvas c, LocalTime time, float x, float y, float radius, int ink, float seconds) {
        float minutes = time.getMinute() + time.getSecond() / 60F, hours = time.getHour() % 12 + minutes / 60, thick = radius * 0.095F;
        for (float[] one : new float[][]{{hours / 12, 0.5F}, {minutes / 60, 0.8F}}) {
            c.hand(x, y, one[0], radius * 0.2F, radius * 0.038F, ink);
            float sin = (float) Math.sin(Math.PI * 2 * one[0]), cos = (float) Math.cos(Math.PI * 2 * one[0]);
            c.line(x + sin * radius * 0.17F, y - cos * radius * 0.17F, x + sin * radius * one[1], y - cos * radius * one[1], thick, ink);
        }
        c.disc(x, y, radius * 0.07F, ink);
        if (seconds < 0) return;
        c.hand(x, y, seconds / 60 + 0.5F, radius * 0.14F, radius * 0.04F, HAND);
        c.hand(x, y, seconds / 60, radius * 0.88F, radius * 0.04F, HAND);
        c.disc(x, y, radius * 0.045F, HAND);
    }
}
