package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One day: its week above, and everything on it on a line of 24 hours. */
final class CalendarDay {
    private static final float LETTERS = Head.UNDER + 0.6F, STRIP = LETTERS + 8.2F, DATE = STRIP + 6.4F, HOUR = 13, LEFT = Canvas.X + 12.5F, ROW = 6.6F, SIDE = Canvas.X + 3;
    private static float EACH;

    static {
        Canvas.fit(() -> EACH = (Canvas.WIDTH - 6) / 7F);
    }

    static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy"), CLOCK = DateTimeFormatter.ofPattern(Canvas.HALVES ? "h a" : "H:mm");
    /** Something that can be pressed, and where it is now. */
    private record Hit(Calendar.One one, float x, float y, float wide, float high) {
    }

    private record Seat(Calendar.One one, float from, float to, int column, int[] columns) {
    }

    private final Phone phone;
    final Page.Scroll scroll = new Page.Scroll();
    final Pager pager = new Pager(Canvas.WIDTH), weeks = new Pager(Canvas.WIDTH);
    private final List<Hit> hits = new ArrayList<>();
    /** Where the hours start, below what takes all day. */
    private float from = 60;

    CalendarDay(Phone phone) {
        this.phone = phone;
    }

    /** To now, or to the morning, or to the first thing on that day. */
    void open(LocalDate day) {
        float hour = 8;
        if (day.equals(LocalDate.now())) hour = LocalTime.now().toSecondOfDay() / 3600F;
        else for (Calendar.One one : phone.calendar.on(day)) if (!one.fills(day)) {
            hour = one.start().isBefore(day.atStartOfDay()) ? 0 : one.start().getHour();
            break;
        }
        scroll.most = 24 * HOUR;
        scroll.at = Math.max(0, hour * HOUR - 30);
        hits.clear();
    }

    // ---------------------------------------------------------------- the finger

    boolean strip(Vector2f at) {
        return at.y >= Head.UNDER && at.y < DATE - 1;
    }

    /** Which day of the week that's shown is there. */
    LocalDate day(Vector2f at, LocalDate day) {
        return Calendar.week(day).plusDays(Math.clamp((int) ((at.x - SIDE) / EACH), 0, 6));
    }

    Calendar.@Nullable One one(Vector2f at) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (at.x >= hit.x && at.x < hit.x + hit.wide && at.y >= hit.y && at.y < hit.y + hit.high) return hit.one;
        }
        return null;
    }

    /** The full hour there, or null above the hours. */
    @Nullable LocalTime hour(Vector2f at) {
        if (at.y < from || at.y > Canvas.END) return null;
        return LocalTime.of(Math.clamp((int) ((at.y - from - 3 + scroll.at) / HOUR), 0, 23), 0);
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, LocalDate day, LocalDateTime now, float seconds) {
        pager.go(seconds);
        weeks.go(seconds);
        hits.clear();
        boolean world = phone.calendar.world() && day.equals(now.toLocalDate()) && MinecraftClient.getInstance().world != null;
        float under = DATE + (world ? 11 : 6.5F);
        List<Calendar.One> whole = phone.calendar.on(day).stream().filter(one -> one.fills(day)).toList();
        from = under + (whole.isEmpty() ? 0 : Math.min(3, whole.size()) * (ROW + 0.7F) + 1.6F);
        scroll.fit(24 * HOUR + 6 + 14, Canvas.BOTTOM - from);
        c.clip(from, Canvas.BOTTOM);
        pager.draw(c, by -> hours(c, day.plusDays(by), now, by == 0));
        c.clip();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, from - Canvas.Y, Canvas.BACK);
        c.rect(Canvas.X, from - 0.12F, Canvas.WIDTH, 0.25F, Canvas.LINE);
        whole(c, whole, day, under);
        c.clip(Head.UNDER, DATE);
        weeks.draw(c, by -> week(c, day.plusWeeks(by), now.toLocalDate()));
        c.clip();
        String text = LONG.format(day);
        float size = Math.min(0.42F, (Canvas.WIDTH - 8) / c.boldWidth(text));
        c.boldCentered(text, Canvas.MIDDLE, DATE + 1, size, Canvas.INK);
        if (world) world(c);
    }

    private void week(Canvas c, LocalDate day, LocalDate today) {
        LocalDate first = Calendar.week(day);
        for (int i = 0; i < 7; i++) {
            LocalDate one = first.plusDays(i);
            float middle = SIDE + (i + 0.5F) * EACH;
            c.boldCentered(letter(one.getDayOfWeek()), middle, LETTERS, 0.27F, i == Calendar.column(java.time.DayOfWeek.SATURDAY) || i == Calendar.column(java.time.DayOfWeek.SUNDAY) ? Canvas.SOFT : Canvas.INK);
            number(c, one, middle, STRIP, one.equals(day), today, 0.54F, 4.2F);
        }
    }

    static String letter(java.time.DayOfWeek day) {
        return day.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault());
    }

    /** The number of a day: on a circle when it's chosen, and red when it's today. */
    static void number(Canvas c, LocalDate day, float middleX, float middleY, boolean chosen, LocalDate today, float size, float radius) {
        boolean now = day.equals(today), weekend = day.getDayOfWeek().getValue() > 5;
        if (chosen) c.disc(middleX, middleY, radius, now ? Canvas.RED : Canvas.INK);
        String text = String.valueOf(day.getDayOfMonth());
        int color = chosen ? now ? Canvas.WHITE : Canvas.BACK : now ? Canvas.RED : weekend ? Canvas.SOFT : Canvas.INK;
        if (chosen) c.boldCentered(text, middleX, middleY - 3.5F * size, size, color);
        else c.centered(text, middleX, middleY - 3.5F * size, size, color);
    }

    /** Which day it is in Minecraft, and what the moon looks like tonight. */
    private void world(Canvas c) {
        Weather w = phone.weather.now();
        String text = Canvas.say("day", Math.floorDiv(w.time, (long) Weather.DAY) + 1);
        boolean moon = w.place == Weather.Place.SKY;
        if (moon) text += ", " + Canvas.say("moon_" + w.moon());
        float size = 0.35F, wide = c.width(text) * size + (moon ? 5 : 0), x = Canvas.MIDDLE - wide / 2, y = DATE + 6.2F;
        if (moon) c.moon(x + 1.5F, y + 1.2F, 1.5F, w.moon());
        c.text(text, x + (moon ? 5 : 0), y, size, Canvas.SOFT);
    }

    private void whole(Canvas c, List<Calendar.One> whole, LocalDate day, float y) {
        for (int i = 0; i < Math.min(3, whole.size()); i++) {
            Calendar.One one = whole.get(i);
            float x = LEFT, wide = Canvas.RIGHT - 3 - LEFT, top = y + 0.4F + i * (ROW + 0.7F);
            if (i == 0) c.right(Canvas.say("all_day_short"), LEFT - 1.8F, top + 2.2F, 0.28F, Canvas.SOFT);
            boolean more = i == 2 && whole.size() > 3;
            block(c, one, x, top, wide, ROW, more ? Canvas.say("more_events", whole.size() - 2) : one.event().name(), "");
            if (!more) hits.add(new Hit(one, x, top, wide, ROW));
        }
    }

    /** What an event looks like: soft in its color, with a strong line at its start. */
    static void block(Canvas c, Calendar.One one, float x, float y, float wide, float high, String title, String more) {
        int color = one.event().ink();
        boolean dark = Canvas.isDark(), lit = c.mouse != null && c.mouse.x >= x && c.mouse.x < x + wide && c.mouse.y >= y && c.mouse.y < y + high;
        c.box(x, y, wide, high, Math.min(1.9F, high / 2), Canvas.mix(color, Canvas.BACK, dark ? lit ? 0.6F : 0.7F : lit ? 0.7F : 0.8F));
        c.box(x + 0.9F, y + 1, 0.8F, high - 2, 0.4F, color);
        int ink = Canvas.mix(color, dark ? Canvas.WHITE : Canvas.BLACK, dark ? 0.55F : 0.45F);
        float size = Math.min(0.38F, (high - 1) / 9), room = wide - 4;
        if (room < 3) return;
        float line = high < 9 ? y + high / 2 - 3.5F * size : y + 1.9F;
        c.bold(c.boldFit(title, size, room), x + 2.9F, line, size, ink);
        if (!more.isEmpty() && high >= 10) c.text(c.fit(more, 0.32F, room), x + 2.9F, line + 4.3F, 0.32F, ink);
    }

    private void hours(Canvas c, LocalDate day, LocalDateTime now, boolean middle) {
        float top = from + 3 - scroll.at, right = Canvas.RIGHT - 3;
        boolean today = day.equals(now.toLocalDate());
        float line = top + now.toLocalTime().toSecondOfDay() / 3600F * HOUR;
        for (int i = 0; i <= 24; i++) {
            float y = top + i * HOUR;
            if (y < from - 3 || y > Canvas.BOTTOM + 3) continue;
            // The time that it is needs the room.
            if (!today || Math.abs(y - line) > 3.4F) c.right(CLOCK.format(LocalTime.of(i % 24, 0)), LEFT - 1.8F, y - 1.05F, 0.3F, Canvas.SOFT);
            c.rect(LEFT, y - 0.12F, Canvas.RIGHT - LEFT, 0.24F, Canvas.LINE);
        }
        for (Seat seat : seats(phone.calendar.on(day).stream().filter(one -> !one.fills(day)).toList(), day)) {
            float each = (right - LEFT) / seat.columns[0], x = LEFT + seat.column * each, y = top + seat.from * HOUR, high = Math.max(5.4F, (seat.to - seat.from) * HOUR - 0.5F);
            if (y > Canvas.BOTTOM || y + high < from) continue;
            block(c, seat.one, x + 0.2F, y, each - 0.6F, high, seat.one.event().name(), Canvas.HOUR.format(seat.one.start()));
            if (middle) hits.add(new Hit(seat.one, x, Math.max(y, from), each, y + high - Math.max(y, from)));
        }
        if (!today) return;
        String time = Canvas.TIME.format(now);
        float wide = c.boldWidth(time) * 0.31F + 2.6F;
        c.box(LEFT - 1.2F - wide, line - 2, wide, 4, 2, Canvas.RED);
        c.boldCentered(time, LEFT - 1.2F - wide / 2, line - 1.05F, 0.31F, Canvas.WHITE);
        c.rect(LEFT - 1.2F, line - 0.2F, Canvas.RIGHT - LEFT + 1.2F, 0.4F, Canvas.RED);
    }

    /** Those at the same time get a column each. */
    private static List<Seat> seats(List<Calendar.One> all, LocalDate day) {
        List<Seat> seats = new ArrayList<>();
        List<Float> ends = new ArrayList<>();
        float last = -1;
        int[] columns = {0};
        LocalDateTime midnight = day.atStartOfDay();
        for (Calendar.One one : all) {
            float from = Math.max(0, ChronoUnit.MINUTES.between(midnight, one.start()) / 60F), to = Math.min(24, ChronoUnit.MINUTES.between(midnight, one.end()) / 60F);
            // As high as it's drawn at least.
            to = Math.max(to, from + 0.42F);
            if (from >= last) {
                ends.clear();
                columns = new int[]{0};
            }
            int column = 0;
            while (column < ends.size() && ends.get(column) > from) column++;
            if (column == ends.size()) ends.add(to);
            else ends.set(column, to);
            columns[0] = Math.max(columns[0], ends.size());
            last = Math.max(last, to);
            seats.add(new Seat(one, from, to, column, columns));
        }
        return seats;
    }
}
