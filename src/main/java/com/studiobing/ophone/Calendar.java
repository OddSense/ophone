package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Everything in the Calendar app, the same in every world. Times are what a clock on the wall shows then, so an event at nine stays at nine wherever the
 * computer is.
 */
final class Calendar {
    enum Repeat {
        NEVER, DAILY, WEEKDAYS, WEEKLY, BIWEEKLY, MONTHLY, YEARLY;

        String title() {
            return Canvas.say("repeat." + name().toLowerCase(Locale.ROOT));
        }
    }

    static final class Event {
        String title = "", notes = "";
        boolean all;
        /** In minutes since 1970, as a clock on the wall shows them. One that takes all day counts from midnight to midnight, both included. */
        long from, to;
        Repeat repeat = Repeat.NEVER;
        /** How many minutes before it starts, or below 0 for not at all. */
        int alert = NONE;
        int color;
        /** Days on which it was left out, and the last one it may start on, or 0. Counted since 1970. */
        List<Long> without = new ArrayList<>();
        long until;

        Event copy() {
            Event copy = new Event();
            copy.take(this);
            return copy;
        }

        void take(Event other) {
            title = other.title;
            notes = other.notes;
            all = other.all;
            from = other.from;
            to = other.to;
            repeat = other.repeat;
            alert = other.alert;
            color = other.color;
            without = new ArrayList<>(other.without);
            until = other.until;
        }

        String name() {
            return title.isBlank() ? Canvas.say("new_event") : title.strip();
        }

        LocalDateTime start() {
            return time(from);
        }

        LocalDateTime end() {
            return time(to);
        }

        int ink() {
            return COLORS[Math.clamp(color, 0, COLORS.length - 1)];
        }
    }

    /** An event on one of the days that it repeats on. */
    record One(Event event, LocalDate day) {
        LocalDateTime start() {
            return day.atTime(event.start().toLocalTime());
        }

        LocalDateTime end() {
            return start().plusMinutes(event.to - event.from);
        }

        /** Whether it takes all of that day, also when it only goes on through it. */
        boolean fills(LocalDate on) {
            return event.all || !start().isAfter(on.atStartOfDay()) && !end().isBefore(on.plusDays(1).atStartOfDay());
        }

        LocalDate last() {
            LocalDateTime end = end();
            // One that ends at midnight isn't on the next day anymore.
            return !event.all && end.isAfter(start()) && end.toLocalTime().equals(LocalTime.MIDNIGHT) ? end.toLocalDate().minusDays(1) : end.toLocalDate();
        }
    }

    private static final class Saved {
        List<Event> events = new ArrayList<>();
        /** Until when alerts have been looked at, in milliseconds. */
        long looked;
        /** Shows the day in Minecraft on today's page. */
        boolean world = true;
        /** The month shows names, and not only dots with a list below. */
        boolean names;
        /** The color of the last new event, which the next one gets too. */
        int color = 4;
    }

    static final int NONE = -1;
    /** Red, orange, yellow, green, blue, purple, pink, and brown. */
    static final int[] COLORS = {0xFFFF453A, 0xFFFF9F0A, 0xFFF2BE00, 0xFF30C050, 0xFF1D9BF6, 0xFFAF6BE8, 0xFFFF5C8A, 0xFFA2845E};
    static final int[] ALERTS = {NONE, 0, 5, 10, 15, 30, 60, 120, 24 * 60, 48 * 60, 7 * 24 * 60};
    /** All day has no start, so its alert is in the morning. */
    private static final int MORNING = 9 * 60;
    private static final int DAY = 24 * 60, LATE = 15;

    private final Phone phone;
    private final Path file;
    private final Saved saved;
    private final Map<LocalDate, List<One>> days = new HashMap<>();
    private final Map<LocalDate, List<One[]>> weeks = new HashMap<>();
    private long ticks;

    Calendar(Phone phone, Path file) {
        this.phone = phone;
        this.file = file;
        Saved read = Kept.read(file, Saved.class);
        saved = read == null ? new Saved() : read;
        saved.events = saved.events == null ? new ArrayList<>() : new ArrayList<>(saved.events.stream().filter(Objects::nonNull).toList());
        for (Event event : saved.events) {
            if (event.title == null) event.title = "";
            if (event.notes == null) event.notes = "";
            if (event.repeat == null) event.repeat = Repeat.NEVER;
            event.without = event.without == null ? new ArrayList<>() : new ArrayList<>(event.without.stream().filter(Objects::nonNull).toList());
            event.to = Math.max(event.from, event.to);
        }
    }

    static long minutes(LocalDateTime time) {
        return Math.floorDiv(time.toEpochSecond(ZoneOffset.UTC), 60L);
    }

    static LocalDateTime time(long minutes) {
        return LocalDateTime.ofEpochSecond(minutes * 60, 0, ZoneOffset.UTC);
    }

    // ---------------------------------------------------------------- weeks and months

    static final DayOfWeek FIRST = WeekFields.of(Locale.getDefault()).getFirstDayOfWeek();

    /** The days of a week in the order that's usual where the computer is. */
    static List<DayOfWeek> week() {
        return Arrays.stream(DayOfWeek.values()).sorted(Comparator.comparing(Calendar::column)).toList();
    }

    /** Where a day is in its week, from 0. */
    static int column(DayOfWeek day) {
        return Math.floorMod(day.getValue() - FIRST.getValue(), 7);
    }

    /** The first day of the week that this one is in. */
    static LocalDate week(LocalDate day) {
        return day.minusDays(column(day.getDayOfWeek()));
    }

    static int rows(YearMonth month) {
        return (column(month.atDay(1).getDayOfWeek()) + month.lengthOfMonth() + 6) / 7;
    }

    // ---------------------------------------------------------------- what's on it

    boolean world() {
        return saved.world;
    }

    void world(boolean on) {
        saved.world = on;
        save();
    }

    boolean names() {
        return saved.names;
    }

    void names(boolean on) {
        saved.names = on;
        save();
    }

    int color() {
        return saved.color;
    }

    private void save() {
        Saver.write(file, saved);
    }

    private void changed() {
        forget();
        save();
    }

    void set(Event event) {
        if (!saved.events.contains(event)) {
            saved.events.add(event);
            saved.color = event.color;
        }
        changed();
    }

    void remove(Event event) {
        saved.events.remove(event);
        changed();
    }

    /** Only on that day, and it still comes on the others. */
    void skip(One one) {
        one.event.without.add(one.day.toEpochDay());
        changed();
    }

    /** From that day on. */
    void end(One one) {
        if (one.day.equals(one.event.start().toLocalDate())) remove(one.event);
        else {
            one.event.until = one.day.toEpochDay() - 1;
            changed();
        }
    }

    /** Whether one starts on that day. */
    static boolean starts(Event event, LocalDate day) {
        LocalDate first = event.start().toLocalDate();
        long after = ChronoUnit.DAYS.between(first, day);
        if (after < 0 || event.until != 0 && day.toEpochDay() > event.until || event.without.contains(day.toEpochDay())) return false;
        return switch (event.repeat) {
            case NEVER -> after == 0;
            case DAILY -> true;
            case WEEKDAYS -> after == 0 || day.getDayOfWeek().getValue() < 6;
            case WEEKLY -> after % 7 == 0;
            case BIWEEKLY -> after % 14 == 0;
            // The 31st only comes in months that have one, as on every phone.
            case MONTHLY -> day.getDayOfMonth() == first.getDayOfMonth();
            case YEARLY -> day.getDayOfMonth() == first.getDayOfMonth() && day.getMonth() == first.getMonth();
        };
    }

    private void forget() {
        days.clear();
        weeks.clear();
    }

    /** The rows of a week with the names of what's on it. One that takes a few days stays in the same row on all of them. */
    List<One[]> rows(LocalDate first) {
        List<One[]> rows = weeks.get(first);
        if (rows != null) return rows;
        rows = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate day = first.plusDays(i);
            for (One one : on(day)) {
                if (i > 0 && one.day().isBefore(day)) continue;
                int last = (int) Math.min(6, ChronoUnit.DAYS.between(first, one.last()));
                One[] free = null;
                for (One[] row : rows) {
                    if (free == null && Arrays.stream(row, i, Math.max(i, last) + 1).allMatch(Objects::isNull)) free = row;
                }
                if (free == null) rows.add(free = new One[7]);
                Arrays.fill(free, i, Math.max(i, last) + 1, one);
            }
        }
        weeks.put(first, rows);
        return rows;
    }

    /** Everything on a day, what takes all of it first, and then by when it starts. */
    List<One> on(LocalDate day) {
        // Years of looking around would take memory for nothing.
        if (days.size() > 1500) forget();
        return days.computeIfAbsent(day, this::find);
    }

    private List<One> find(LocalDate day) {
        List<One> found = new ArrayList<>();
        for (Event event : saved.events) {
            long longest = (event.to - event.from) / DAY + 1;
            if (event.start().toLocalDate().isAfter(day)) continue;
            // One that takes a few days may have started earlier.
            for (long back = Math.min(longest, 400); back >= 0; back--) {
                LocalDate start = day.minusDays(back);
                if (!starts(event, start)) continue;
                One one = new One(event, start);
                if (!one.last().isBefore(day)) found.add(one);
            }
        }
        found.sort(Comparator.comparing((One one) -> !one.fills(day)).thenComparing(One::start).thenComparing(one -> one.event.name()));
        return List.copyOf(found);
    }

    /** The next time each event that fits comes, and those that are over after them. */
    List<One> search(String words, LocalDate today) {
        String[] all = Cities.plain(words).strip().split("\\s+");
        List<One> found = new ArrayList<>();
        for (Event event : saved.events) {
            String text = Cities.plain(event.name() + " " + event.notes);
            if (!Arrays.stream(all).allMatch(text::contains)) continue;
            One next = next(event, today);
            found.add(next != null ? next : new One(event, event.start().toLocalDate()));
        }
        found.sort(Comparator.comparing((One one) -> one.last().isBefore(today)).thenComparing(One::start));
        return found;
    }

    /** From that day on, or null if it's over. */
    static @Nullable One next(Event event, LocalDate from) {
        LocalDate first = event.start().toLocalDate(), day = first.isAfter(from) ? first : from;
        if (event.repeat == Repeat.NEVER) {
            One one = new One(event, first);
            return one.last().isBefore(from) ? null : one;
        }
        for (int i = 0; i < 366 * 5 && (event.until == 0 || day.toEpochDay() <= event.until); i++, day = day.plusDays(1)) if (starts(event, day)) return new One(event, day);
        return null;
    }

    // ---------------------------------------------------------------- alerts

    void tick() {
        // Once a second is enough for something that comes to the minute.
        if (ticks++ % 20 == 0) tick(System.currentTimeMillis());
    }

    void tick(long now) {
        long before = saved.looked;
        // Everything that's new starts with now, and a file from the future doesn't keep it quiet forever.
        if (before == 0 || before > now) before = now - 1000;
        if (now / 60_000 == before / 60_000 && saved.looked != 0) return;
        LocalDateTime from = LocalDateTime.ofInstant(Instant.ofEpochMilli(before), ZoneId.systemDefault()), to = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault());
        long first = minutes(from), last = minutes(to);
        saved.looked = now;
        boolean told = false;
        for (Event event : List.copyOf(saved.events)) {
            if (event.alert < 0) continue;
            int ahead = event.alert - (event.all ? MORNING : 0);
            // Every day it could start on so that its alert is right now, which is one unless the phone was off for longer.
            LocalDate day = time(first + ahead).toLocalDate(), end = time(last + ahead).toLocalDate();
            if (ChronoUnit.DAYS.between(day, end) > 60) day = end.minusDays(60);
            for (; !day.isAfter(end); day = day.plusDays(1)) {
                if (!starts(event, day)) continue;
                One one = new One(event, day);
                long at = minutes(one.start()) - ahead;
                if (at <= first || at > last) continue;
                // Nobody needs to know about what's been over for a while.
                if (last - at > LATE && (event.all ? one.last().isBefore(to.toLocalDate()) : one.end().isBefore(to))) continue;
                tell(one, to);
                told = true;
            }
        }
        // It only matters for the next start of the game, so once in a while is enough.
        if (told || before / 600_000 != now / 600_000) save();
    }

    private void tell(One one, LocalDateTime now) {
        phone.notices.post(App.CALENDAR, one.event.name() + one.day, one.event.name(), when(one, now), () -> {
            phone.open(App.CALENDAR);
            if (phone.page() instanceof CalendarPage page) page.show(one);
        });
    }

    private static final DateTimeFormatter FAR = DateTimeFormatter.ofPattern("EEEE, MMMM d");

    /** "Today at 3:00 PM", or the day if it's another one. */
    static String when(One one, LocalDateTime now) {
        long days = ChronoUnit.DAYS.between(now.toLocalDate(), one.day);
        String day = days == 0 ? Canvas.say("today") : days == 1 ? Canvas.say("tomorrow") : FAR.format(one.day);
        return one.event.all ? day : Canvas.say("at_time", day, Canvas.HOUR.format(one.start()));
    }

    static String alert(int minutes, boolean all) {
        if (minutes < 0) return Canvas.say("none");
        if (all) return Canvas.say(minutes == 0 ? "alert.day" : minutes == DAY ? "alert.day_before" : minutes == 2 * DAY ? "alert.days_before" : "alert.week_before");
        if (minutes == 0) return Canvas.say("alert.start");
        if (minutes < 60) return Canvas.say("alert.minutes", minutes);
        if (minutes < DAY) return Canvas.say(minutes == 60 ? "alert.hour" : "alert.hours", minutes / 60);
        return Canvas.say(minutes == DAY ? "alert.day_early" : minutes == 2 * DAY ? "alert.days_early" : "alert.week_early");
    }
}
