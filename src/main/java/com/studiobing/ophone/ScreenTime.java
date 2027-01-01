package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * How long the phone and its apps are used, and how long they may be. Only time in which somebody can really look at it counts: the phone is out and
 * unlocked, the game goes on, and its window is the one in front. All of it is about the player and not about a world, and it never leaves this computer.
 * Whatever keeps an app closed only ever shows another page for it, so nothing in there is lost.
 */
final class ScreenTime {
    static final int MINUTE = 60_000, HOUR = 60 * MINUTE, EVERY = 127;
    /** How many days it remembers, how many minutes before the end it tells, how many ticks go by between two looks at the limits, and what counts at most at once. */
    private static final int KEEP = 35, SOON = 5, OFTEN = 20, LONGEST = 1000;
    /** Somebody could need these right now, so nothing ever closes them. */
    private static final Set<App> FREE = EnumSet.of(App.CALLS, App.CLOCK, App.SETTINGS);

    /** What happened on a day: how long everything was used, in milliseconds by the hour, and how often the phone was picked up and heard from. */
    static final class Day {
        Map<String, Map<Integer, Integer>> apps = new HashMap<>();
        Map<Integer, Integer> game = new HashMap<>(), pickups = new HashMap<>();
        /** What was opened first after picking it up, and who has told something. */
        Map<String, Integer> first = new HashMap<>(), notices = new HashMap<>();
    }

    /** How long some apps, or everything of a kind, can be used together on a day. */
    static final class Limit {
        String id = UUID.randomUUID().toString();
        List<App> apps = new ArrayList<>();
        List<App.Group> groups = new ArrayList<>();
        int minutes = 60, days = EVERY;
        boolean on = true;

        Limit copy() {
            Limit copy = new Limit();
            copy.id = id;
            copy.apps = new ArrayList<>(apps);
            copy.groups = new ArrayList<>(groups);
            copy.minutes = minutes;
            copy.days = days;
            copy.on = on;
            return copy;
        }

        boolean empty() {
            return apps.isEmpty() && groups.isEmpty();
        }

        /** What it's for, the larger things first. */
        String title() {
            List<String> names = new ArrayList<>();
            for (App.Group group : groups) names.add(group.title());
            for (App app : apps) names.add(app.title());
            return String.join(", ", names);
        }
    }

    private static final class Saved {
        boolean on = true;
        /** By their dates. */
        Map<String, Day> days = new TreeMap<>();
        List<Limit> limits = new ArrayList<>();
        /** What's open during Downtime and isn't part of a limit for everything of its kind. */
        List<App> always = new ArrayList<>(List.of(App.MESSAGES, App.MAPS));
        /** Downtime by the clock, in minutes of the day, on the days when it starts. */
        boolean down;
        int from = 22 * 60, to = 7 * 60, downDays = EVERY;
        /** Until when it's on or off by hand. */
        long forced, skipped;
        /** Until when an app is open although it shouldn't be, and on which day its one more minute was. */
        Map<String, Long> ignored = new HashMap<>();
        Map<String, String> minutes = new HashMap<>();
        /** What the player already knows about, by the day. */
        Map<String, String> told = new HashMap<>();
        /** The passcode, only so far that it can be told whether another one is the same, and when it goes away because nobody knows it anymore. */
        @Nullable String salt, code;
        long forgotten;
    }

    /** An app and how much of it there was: in milliseconds, or how often for pickups and notifications. */
    record Use(App app, int much) {
    }

    /** The same for everything of a kind. */
    record Share(App.Group group, int millis) {
    }

    /** What keeps an app closed. @param limit null if it's Downtime */
    record Why(@Nullable Limit limit) {
    }

    /** How somebody goes on anyway. */
    enum Way { MINUTE, QUARTER, TODAY }

    private final Phone phone;
    private final Path file;
    private Saved saved = new Saved();
    /** What time it is. Tests have their own. */
    Supplier<LocalDateTime> time = LocalDateTime::now;
    /** Everything that's closed right now, for the home screen. */
    private Set<App> closed = EnumSet.noneOf(App.class);
    private long ticked = Util.getMeasuringTimeMs();
    private int ticks;
    /** Whether the phone was out before, whether nothing has been opened since then, and whether there's something to save. */
    private boolean out, fresh, dirty;

    ScreenTime(Phone phone, Path file) {
        this.phone = phone;
        this.file = file;
        Saved before = Kept.read(file, Saved.class);
        if (before != null) saved = before;
        mend();
    }

    // ---------------------------------------------------------------- the file

    /** It can be from another version or changed by hand. */
    private void mend() {
        Saved usual = new Saved();
        saved.days = new TreeMap<>(saved.days == null ? Map.of() : saved.days);
        saved.days.entrySet().removeIf(one -> one.getValue() == null || date(one.getKey()) == null);
        for (Day day : saved.days.values()) {
            day.apps = day.apps == null ? new HashMap<>() : new HashMap<>(day.apps);
            day.apps.values().removeIf(Objects::isNull);
            day.apps.replaceAll((app, hours) -> mended(hours, HOUR));
            day.game = mended(day.game, HOUR);
            day.pickups = mended(day.pickups, Integer.MAX_VALUE);
            day.first = mended(day.first, Integer.MAX_VALUE);
            day.notices = mended(day.notices, Integer.MAX_VALUE);
        }
        saved.limits = saved.limits == null ? new ArrayList<>() : new ArrayList<>(saved.limits);
        saved.limits.removeIf(Objects::isNull);
        for (Limit limit : saved.limits) {
            if (limit.id == null) limit.id = UUID.randomUUID().toString();
            limit.apps = known(limit.apps);
            limit.groups = known(limit.groups);
            limit.minutes = Within.of(limit.minutes, 1, 24 * 60);
            limit.days &= EVERY;
        }
        saved.limits.removeIf(Limit::empty);
        saved.always = saved.always == null ? usual.always : known(saved.always);
        saved.from = Within.of(saved.from, 0, 24 * 60 - 1);
        saved.to = Within.of(saved.to, 0, 24 * 60 - 1);
        saved.downDays &= EVERY;
        saved.ignored = mended(saved.ignored);
        saved.minutes = mended(saved.minutes);
        saved.told = mended(saved.told);
        if (saved.salt == null || saved.code == null) saved.salt = saved.code = null;
    }

    private static <K, V> Map<K, V> mended(@Nullable Map<K, V> map) {
        Map<K, V> good = new HashMap<>();
        if (map != null) map.forEach((key, value) -> {
            if (key != null && value != null) good.put(key, value);
        });
        return good;
    }

    private static <K> Map<K, Integer> mended(@Nullable Map<K, Integer> map, int most) {
        Map<K, Integer> good = mended(map);
        good.replaceAll((key, value) -> Within.of(value, 0, most));
        return good;
    }

    private static <T> List<T> known(@Nullable List<T> all) {
        return all == null ? new ArrayList<>() : new ArrayList<>(all.stream().filter(Objects::nonNull).distinct().toList());
    }

    private static @Nullable LocalDate date(String day) {
        try {
            return LocalDate.parse(day);
        } catch (DateTimeException e) {
            return null;
        }
    }

    void save() {
        if (dirty) Saver.write(file, saved);
        dirty = false;
    }

    /** Somebody has changed something about it. */
    void changed() {
        dirty = true;
        save();
        judge();
    }

    // ---------------------------------------------------------------- counting

    void enter(@Nullable Path world) {
        out = false;
        save();
    }

    void tick(MinecraftClient client) {
        long real = Util.getMeasuringTimeMs();
        int since = (int) Within.of(real - ticked, 0, LONGEST);
        ticked = real;
        boolean goes = client.world != null && !client.isPaused() && client.isWindowFocused();
        // With another menu in front of it nobody looks at the phone.
        boolean seen = client.currentScreen == null || client.currentScreen instanceof PhoneScreen || phone.beside.front();
        tick(goes ? since : 0, goes && seen);
    }

    /** @param millis how long the game has gone on since the last time, and whether the phone can be seen */
    void tick(int millis, boolean seen) {
        if (saved.on) {
            if (millis > 0) more(today().game, hour(), millis);
            if (phone.out() && !out) picked();
            Page page = phone.page(), other = phone.split.other();
            if (millis > 0 && seen && phone.out() && !phone.locked() && !phone.battery.dead()) {
                if (page != null) look(page.app, millis);
                if (page != null && other != null) look(other.app, millis);
            }
        }
        out = phone.out();
        if (ticks++ % OFTEN == 0) judge();
        if (ticks % (60 * OFTEN) == 0) save();
    }

    /** What day it is. */
    LocalDate date() {
        return time.get().toLocalDate();
    }

    private int hour() {
        return time.get().getHour();
    }

    private <K> void more(Map<K, Integer> to, K key, int by) {
        to.merge(key, by, Integer::sum);
        dirty = true;
    }

    /** Somebody has taken the phone out. */
    void picked() {
        fresh = true;
        more(today().pickups, hour(), 1);
    }

    void look(App app, int millis) {
        if (fresh) more(today().first, app.id, 1);
        fresh = false;
        // The page that says that it's closed isn't the app.
        if (why(app) == null) more(today().apps.computeIfAbsent(app.id, one -> new HashMap<>()), hour(), millis);
    }

    /** Something has told the player about something. */
    void heard(App app) {
        if (saved.on) more(today().notices, app.id, 1);
    }

    /** What's kept about today, which starts empty. */
    private Day today() {
        LocalDate today = date();
        Day day = saved.days.get(today.toString());
        if (day != null) return day;
        // The first thing of a new day: nobody has been told anything yet, and what's very old isn't kept.
        saved.told.clear();
        saved.minutes.clear();
        saved.days.keySet().removeIf(one -> one.compareTo(today.minusDays(KEEP).toString()) < 0);
        saved.days.put(today.toString(), day = new Day());
        return day;
    }

    // ---------------------------------------------------------------- how long it was

    private static final Day NOTHING = new Day();

    private Day day(LocalDate day) {
        return saved.days.getOrDefault(day.toString(), NOTHING);
    }

    /** The days of a week that have been there already. */
    List<LocalDate> week(LocalDate first) {
        LocalDate today = date();
        return first.datesUntil(first.plusDays(7)).filter(day -> !day.isAfter(today)).toList();
    }

    /** The first day it knows anything about. */
    LocalDate since() {
        LocalDate today = date(), first = saved.days.isEmpty() ? today : date(((TreeMap<String, Day>) saved.days).firstKey());
        return first == null || first.isAfter(today) ? today : first;
    }

    private static int sum(@Nullable Map<Integer, Integer> hours) {
        return hours == null ? 0 : hours.values().stream().mapToInt(Integer::intValue).sum();
    }

    int time(LocalDate day, App app) {
        return sum(day(day).apps.get(app.id));
    }

    int time(LocalDate day, Predicate<App> which) {
        int sum = 0;
        for (App app : App.values()) if (which.test(app)) sum += time(day, app);
        return sum;
    }

    int time(LocalDate day, int hour, Predicate<App> which) {
        int sum = 0;
        for (App app : App.values()) if (which.test(app)) sum += day(day).apps.getOrDefault(app.id, Map.of()).getOrDefault(hour, 0);
        return sum;
    }

    /** How long Minecraft was played, with the phone or without it. */
    int played(LocalDate day) {
        return sum(day(day).game);
    }

    int played(LocalDate day, int hour) {
        return day(day).game.getOrDefault(hour, 0);
    }

    int pickups(LocalDate day) {
        return sum(day(day).pickups);
    }

    int pickups(LocalDate day, int hour) {
        return day(day).pickups.getOrDefault(hour, 0);
    }

    /** What was opened first after picking up the phone, and how often. */
    List<Use> first(List<LocalDate> days) {
        return ranked(days, (day, app) -> day(day).first.getOrDefault(app.id, 0));
    }

    /** Who has told something, and how often. */
    List<Use> notices(List<LocalDate> days) {
        return ranked(days, (day, app) -> day(day).notices.getOrDefault(app.id, 0));
    }

    /** What was used, the most of it first. */
    List<Use> most(List<LocalDate> days) {
        return ranked(days, this::time);
    }

    private static List<Use> ranked(List<LocalDate> days, java.util.function.ToIntBiFunction<LocalDate, App> much) {
        List<Use> all = new ArrayList<>();
        for (App app : App.values()) {
            int sum = days.stream().mapToInt(day -> much.applyAsInt(day, app)).sum();
            if (sum > 0) all.add(new Use(app, sum));
        }
        all.sort(Comparator.comparingInt(Use::much).reversed());
        return all;
    }

    /** The kinds of what was used, the most of it first. */
    List<Share> groups(List<LocalDate> days) {
        List<Share> all = new ArrayList<>();
        for (App.Group group : App.Group.values()) {
            int sum = days.stream().mapToInt(day -> time(day, app -> app.group == group)).sum();
            if (sum > 0) all.add(new Share(group, sum));
        }
        all.sort(Comparator.comparingInt(Share::millis).reversed());
        return all;
    }

    /** How much of it there was on each day of a week, not counting the days before it started and the ones that are still to come. */
    int average(LocalDate week, java.util.function.ToIntFunction<LocalDate> much) {
        LocalDate since = since();
        return (int) week(week).stream().filter(day -> !day.isBefore(since)).mapToInt(much).average().orElse(0);
    }

    int average(LocalDate week) {
        return average(week, day -> time(day, app -> true));
    }

    /** By how many percent that's more or less than in the week before, or null if there was nothing. */
    @Nullable Integer change(LocalDate week) {
        int before = average(week.minusDays(7));
        return before == 0 ? null : Math.round((average(week) - before) * 100F / before);
    }

    // ---------------------------------------------------------------- for widgets

    /** How long the phone was used today, in milliseconds. */
    int total() {
        return time(date(), app -> true);
    }

    /** The same for each hour of today. */
    int[] hours() {
        LocalDate today = date();
        int[] all = new int[24];
        for (int hour = 0; hour < 24; hour++) all[hour] = time(today, hour, app -> true);
        return all;
    }

    /** What was used the most today. */
    List<Use> top(int count) {
        return most(List.of(date())).stream().limit(count).toList();
    }

    /** Like "1h 12m". */
    static String length(long millis) {
        long minutes = millis / MINUTE;
        if (minutes == 0) return Canvas.say(millis >= 1000 ? "span.seconds" : "span.minutes", millis / 1000);
        if (minutes < 60) return Canvas.say("span.minutes", minutes);
        return minutes % 60 == 0 ? Canvas.say("span.hours", minutes / 60) : Canvas.say("span.both", minutes / 60, minutes % 60);
    }

    // ---------------------------------------------------------------- limits

    boolean on() {
        return saved.on;
    }

    void on(boolean on) {
        saved.on = on;
        changed();
    }

    List<Limit> limits() {
        return saved.limits;
    }

    /** Adds it, or puts it in the place of the one from before. */
    void set(Limit limit) {
        int at = 0;
        while (at < saved.limits.size() && !saved.limits.get(at).id.equals(limit.id)) at++;
        if (at < saved.limits.size()) saved.limits.set(at, limit);
        else saved.limits.add(limit);
        // It starts anew, also for somebody who has ignored the one from before.
        saved.told.remove(limit.id);
        for (App app : App.values()) if (about(limit, app)) saved.ignored.remove(app.id);
        changed();
    }

    void remove(Limit limit) {
        saved.limits.removeIf(one -> one.id.equals(limit.id));
        changed();
    }

    /** Whether there can be a limit for it at all. */
    static boolean limits(App app) {
        return !FREE.contains(app);
    }

    private boolean about(Limit limit, App app) {
        return limits(app) && (limit.apps.contains(app) || limit.groups.contains(app.group) && !saved.always.contains(app));
    }

    /** What's left of it today, in milliseconds. */
    int left(Limit limit) {
        return limit.minutes * MINUTE - time(date(), app -> about(limit, app));
    }

    private static boolean has(int days, LocalDate day) {
        return (days >> day.getDayOfWeek().ordinal() & 1) != 0;
    }

    /** Whether it counts today. */
    private boolean counts(Limit limit) {
        return limit.on && has(limit.days, date());
    }

    /** What keeps an app closed right now, or null if it's open. */
    @Nullable Why why(App app) {
        if (!saved.on || !limits(app) || app == App.MESSAGES && phone.calls.busy()) return null;
        long now = millis(time.get());
        if (saved.ignored.getOrDefault(app.id, 0L) <= now) for (Limit limit : saved.limits) if (counts(limit) && about(limit, app) && left(limit) <= 0) return new Why(limit);
        return !saved.always.contains(app) && down() != null && saved.ignored.getOrDefault(DOWN + app.id, 0L) <= now ? new Why(null) : null;
    }

    private static final String DOWN = "downtime.";

    /** The same for everybody who asks all the time. It's at most a second late. */
    boolean closed(App app) {
        return closed.contains(app);
    }

    /** Whether there's still one more minute for it today. */
    boolean spare(App app) {
        return !date().toString().equals(saved.minutes.get(app.id));
    }

    void ignore(App app, Way way) {
        Why why = why(app);
        if (why == null) return;
        LocalDateTime now = time.get(), end = why.limit == null ? down() : null, until = switch (way) {
            case MINUTE -> now.plusMinutes(1);
            case QUARTER -> now.plusMinutes(15);
            case TODAY -> end != null ? end : now.toLocalDate().plusDays(1).atStartOfDay();
        };
        if (way == Way.MINUTE) saved.minutes.put(app.id, now.toLocalDate().toString());
        saved.ignored.put(why.limit == null ? DOWN + app.id : app.id, millis(until));
        changed();
    }

    private static long millis(LocalDateTime time) {
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static LocalDateTime time(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault());
    }

    // ---------------------------------------------------------------- Downtime

    boolean always(App app) {
        return !limits(app) || saved.always.contains(app);
    }

    void always(App app, boolean on) {
        saved.always.remove(app);
        if (on) saved.always.add(app);
        changed();
    }

    /** Whether it comes by the clock. */
    boolean scheduled() {
        return saved.down;
    }

    int from() {
        return saved.from;
    }

    int to() {
        return saved.to;
    }

    int downDays() {
        return saved.downDays;
    }

    void schedule(boolean on, int from, int to, int days) {
        saved.down = on;
        saved.from = from;
        saved.to = to;
        saved.downDays = days;
        saved.skipped = 0;
        changed();
    }

    /** Until when there's Downtime right now, or null if there's none. */
    @Nullable LocalDateTime down() {
        LocalDateTime now = time.get();
        long millis = millis(now);
        if (saved.forced > millis) return time(saved.forced);
        if (!saved.down || saved.skipped > millis) return null;
        // It can have started yesterday.
        for (LocalDate day : List.of(now.toLocalDate(), now.toLocalDate().minusDays(1))) {
            LocalDateTime from = day.atStartOfDay().plusMinutes(saved.from), to = day.plusDays(saved.to <= saved.from ? 1 : 0).atStartOfDay().plusMinutes(saved.to);
            if (has(saved.downDays, day) && !now.isBefore(from) && now.isBefore(to)) return to;
        }
        return null;
    }

    /** On until tomorrow, or off until it starts the next time. */
    void down(boolean on) {
        LocalDateTime now = time.get();
        saved.forced = saved.skipped = 0;
        LocalDateTime end = down();
        if (on) saved.forced = millis(now.toLocalDate().plusDays(1).atStartOfDay());
        else if (end != null) saved.skipped = millis(end);
        changed();
    }

    // ---------------------------------------------------------------- telling, and closing

    /** Tells what has to be told, and closes and opens what has to be. */
    void judge() {
        if (saved.forgotten > 0 && millis(time.get()) >= saved.forgotten) {
            code(null);
            post(Canvas.say("settings.screen_time"), Canvas.say("screentime.code_off"));
        }
        if (saved.on) warn();
        Set<App> now = EnumSet.noneOf(App.class);
        for (App app : App.values()) if (why(app) != null) now.add(app);
        closed = now;
        phone.judge();
        // What still plays belongs to an app too.
        if (now.contains(phone.player().app()) && phone.player().playing()) phone.still();
        if (now.contains(App.MEMOS)) phone.memos.player.pause();
        if (now.contains(App.CUBIT) && phone.watching() != null) phone.tune(null);
    }

    private void warn() {
        LocalDateTime now = time.get();
        LocalDate today = now.toLocalDate();
        Page page = phone.page(), other = phone.split.other();
        for (Page one : new Page[]{page, other}) {
            if (one == null || !phone.out() || phone.locked() || saved.ignored.getOrDefault(one.app.id, 0L) > millis(now)) continue;
            for (Limit limit : saved.limits) if (counts(limit) && about(limit, one.app) && limit.minutes > SOON && soon(left(limit)) && tell(limit.id)) post(one.app.title(), Canvas.say("screentime.left", SOON));
        }
        LocalDateTime start = today.atStartOfDay().plusMinutes(saved.from);
        if (saved.down && has(saved.downDays, today) && down() == null && now.isBefore(start) && !now.isBefore(start.minusMinutes(SOON)) && tell(DOWN)) post(Canvas.say("downtime"), Canvas.say("screentime.starts", SOON));
    }

    private static boolean soon(int left) {
        return left > 0 && left <= SOON * MINUTE;
    }

    /** Whether nobody has told that today, and then it's told. */
    private boolean tell(String what) {
        dirty = true;
        today();
        String day = date().toString();
        return !day.equals(saved.told.put(what, day));
    }

    private void post(String title, String text) {
        phone.notices.post(App.SETTINGS, "screentime", title, text, () -> phone.open(App.SETTINGS, "screentime"));
    }

    // ---------------------------------------------------------------- the passcode

    boolean coded() {
        return saved.code != null;
    }

    /** Whether that's the one. Knowing it also takes back that somebody had forgotten it. */
    boolean opens(String digits) {
        if (saved.code == null || saved.salt == null) return true;
        if (!saved.code.equals(hidden(saved.salt, digits))) return false;
        if (saved.forgotten > 0) dirty = true;
        saved.forgotten = 0;
        return true;
    }

    /** A new one, or none anymore. */
    void code(@Nullable String digits) {
        saved.salt = digits == null ? null : UUID.randomUUID().toString();
        saved.code = digits == null ? null : hidden(saved.salt, digits);
        saved.forgotten = 0;
        dirty = true;
        save();
    }

    /** It goes away a day from now, so whoever has forgotten it isn't locked out, and whoever is only impatient still has to wait. */
    void forget() {
        if (saved.forgotten == 0) saved.forgotten = millis(time.get().plusDays(1));
        dirty = true;
        save();
    }

    boolean forgotten() {
        return saved.forgotten > 0;
    }

    private static String hidden(String salt, String digits) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((salt + digits).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
