package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * What goes on in the Clock app also while nobody looks at it: alarms, timers, and the stopwatch. All of it is saved as the time when something starts
 * or ends, so it goes on while the game is closed. The same in every world, only alarms for the time in Minecraft look at the one the player is in.
 */
final class Clock {
    static final class Alarm {
        boolean on = true;
        /** Of the day, in the computer's time or the world's. */
        int minute = 7 * 60;
        /** For the time in Minecraft. */
        boolean world;
        /** A bit for each day it comes back on, from Monday on. In Minecraft there's only every day or none. */
        int days;
        String label = "";
        int chime;
        boolean snooze = true;
        /** When it rings next, and when it comes back after it was put off, or 0. */
        long next, snoozed;

        Alarm copy() {
            Alarm copy = new Alarm();
            copy.take(this);
            return copy;
        }

        void take(Alarm other) {
            on = other.on;
            minute = other.minute;
            world = other.world;
            days = other.days;
            label = other.label;
            chime = other.chime;
            snooze = other.snooze;
            next = other.next;
            snoozed = other.snoozed;
        }

        String title() {
            return label.isBlank() ? Canvas.say("control.alarm") : label.strip();
        }

        /** "Weekdays", or which days it comes back on, or nothing. */
        String repeats() {
            if (days == 0) return "";
            if (world || days == EVERY) return Canvas.say("every_day");
            if (days == WEEKDAYS) return Canvas.say("weekdays");
            if (days == WEEKENDS) return Canvas.say("weekends");
            List<String> names = new ArrayList<>();
            for (DayOfWeek day : Calendar.week()) if (has(day)) names.add(day.getDisplayName(Integer.bitCount(days) == 1 ? TextStyle.FULL : TextStyle.SHORT, Locale.getDefault()));
            return names.size() == 1 ? Canvas.say("every", names.getFirst()) : String.join(" ", names);
        }

        boolean has(DayOfWeek day) {
            return (days & 1 << day.ordinal()) != 0;
        }
    }

    static final class Timer {
        long length;
        /** When it's over, or 0 while it's paused, and what's left then. */
        long ends, left;
        String label = "";
        int chime;

        long left(long now) {
            return Math.max(0, ends == 0 ? left : ends - now);
        }

        boolean paused() {
            return ends == 0;
        }

        String title() {
            return label.isBlank() ? spoken(length) : label.strip();
        }
    }

    /** What a timer was, to start it again. */
    static final class Recent {
        long length;
        String label = "";
        int chime;
    }

    private static final class Saved {
        List<String> cities = new ArrayList<>(List.of(WORLD, "New York", "London", "Tokyo"));
        List<Alarm> alarms = new ArrayList<>();
        List<Timer> timers = new ArrayList<>();
        List<Recent> recents = new ArrayList<>();
        /** When the stopwatch was started, or 0, how long it ran before that, and how long each lap was. */
        long started, before;
        List<Long> laps = new ArrayList<>();
        int chime;
    }

    /** Something that rings: an alarm or a timer. */
    record Ring(@Nullable Alarm alarm, @Nullable Timer timer, long since) {
        String title() {
            return alarm != null ? alarm.title() : timer.label.isBlank() ? Canvas.say("control.timer") : timer.title();
        }

        int chime() {
            return alarm != null ? alarm.chime : timer.chime;
        }
    }

    /** In the list of cities, the world the player is in. */
    static final String WORLD = "#world";
    static final int EVERY = 0b1111111, WEEKDAYS = 0b0011111, WEEKENDS = 0b1100000;
    static final long SECOND = 1000, MINUTE = 60 * SECOND, SNOOZE = 9 * MINUTE;
    /** How long something rings before it gives up, and how late it may be and still ring. */
    private static final long RINGS = 90 * SECOND, LATE = MINUTE;
    private static final int MOST = 8, DAY = 24_000;

    private final Phone phone;
    private final Path file;
    private Saved saved;
    private final List<Ring> rings = new ArrayList<>();
    /** Whether somebody is hearing one they might choose. */
    private boolean tried;
    /** What time it was in the world a moment ago, or -1. */
    private long world = -1;

    Clock(Phone phone, Path file) {
        this.phone = phone;
        this.file = file;
        Saved read = Kept.read(file, Saved.class);
        saved = read == null ? new Saved() : mended(read);
        // The computer may be in another time zone now. Those that should have rung meanwhile are found by the first tick.
        long now = System.currentTimeMillis();
        for (Alarm alarm : saved.alarms) if (alarm.on && !alarm.world && alarm.next > now) alarm.next = next(alarm, now);
    }

    /** The file can be from another version or changed by hand. */
    private static Saved mended(Saved saved) {
        saved.cities = saved.cities == null ? new Saved().cities : new ArrayList<>(saved.cities.stream().filter(name -> name != null && (name.equals(WORLD) || Cities.of(name) != null)).distinct().toList());
        saved.alarms = kept(saved.alarms);
        saved.timers = kept(saved.timers);
        saved.recents = kept(saved.recents);
        saved.laps = kept(saved.laps);
        for (Alarm alarm : saved.alarms) {
            alarm.minute = Math.floorMod(alarm.minute, 24 * 60);
            alarm.days &= EVERY;
            if (alarm.label == null) alarm.label = "";
        }
        for (Timer timer : saved.timers) if (timer.label == null) timer.label = "";
        for (Recent recent : saved.recents) if (recent.label == null) recent.label = "";
        saved.timers.removeIf(timer -> timer.length <= 0);
        saved.recents.removeIf(recent -> recent.length <= 0);
        return saved;
    }

    private static <T> List<T> kept(@Nullable List<T> all) {
        return all == null ? new ArrayList<>() : new ArrayList<>(all.stream().filter(Objects::nonNull).toList());
    }

    private void save() {
        Saver.write(file, saved);
    }

    // ---------------------------------------------------------------- cities

    List<String> cities() {
        return saved.cities;
    }

    void add(String city) {
        if (saved.cities.contains(city)) return;
        if (city.equals(WORLD)) saved.cities.addFirst(city);
        else saved.cities.add(city);
        save();
    }

    void remove(String city) {
        saved.cities.remove(city);
        save();
    }

    void move(String city, int to) {
        if (!saved.cities.remove(city)) return;
        saved.cities.add(Within.of(to, 0, saved.cities.size()), city);
        save();
    }

    // ---------------------------------------------------------------- alarms

    /** By the time of day, the ones for Minecraft last. */
    List<Alarm> alarms() {
        return saved.alarms.stream().sorted(Comparator.comparing((Alarm alarm) -> alarm.world).thenComparing(alarm -> alarm.minute)).toList();
    }

    /** Also for one that has just been changed. */
    void set(Alarm alarm, long now) {
        if (!saved.alarms.contains(alarm)) saved.alarms.add(alarm);
        alarm.snoozed = 0;
        alarm.next = alarm.on && !alarm.world ? next(alarm, now) : 0;
        rings.removeIf(ring -> ring.alarm == alarm);
        save();
    }

    void remove(Alarm alarm) {
        saved.alarms.remove(alarm);
        rings.removeIf(ring -> ring.alarm == alarm);
        save();
    }

    void turn(Alarm alarm) {
        alarm.on = !alarm.on;
        set(alarm, System.currentTimeMillis());
    }

    /** The first time after this one that it has to ring. */
    static long next(Alarm alarm, long after) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDateTime from = LocalDateTime.ofInstant(Instant.ofEpochMilli(after), zone);
        LocalTime time = LocalTime.of(alarm.minute / 60, alarm.minute % 60);
        for (int i = 0; i <= 8; i++) {
            LocalDateTime at = from.toLocalDate().plusDays(i).atTime(time);
            if (!at.isAfter(from) || alarm.days != 0 && !alarm.has(at.getDayOfWeek())) continue;
            return at.atZone(zone).toInstant().toEpochMilli();
        }
        return 0;
    }

    /** The one that rings next, and those for Minecraft only without any others. */
    @Nullable Alarm soonest() {
        return saved.alarms.stream().filter(alarm -> alarm.on).min(Comparator.comparing((Alarm alarm) -> alarm.world).thenComparing(alarm -> alarm.next).thenComparing(alarm -> alarm.minute)).orElse(null);
    }

    /** The one that's been put off and comes back first. */
    @Nullable Alarm snoozing() {
        Alarm first = null;
        for (Alarm alarm : saved.alarms) if (alarm.snoozed > 0 && (first == null || alarm.snoozed < first.snoozed)) first = alarm;
        return first;
    }

    void awake(Alarm alarm) {
        alarm.snoozed = 0;
        save();
    }

    // ---------------------------------------------------------------- timers

    /** The next one to end first. */
    List<Timer> timers() {
        return saved.timers;
    }

    List<Recent> recents() {
        return saved.recents;
    }

    /** The sound that was chosen last. */
    int chime() {
        return saved.chime;
    }

    void chime(int chime) {
        saved.chime = chime;
        save();
    }

    Timer start(long length, String label, int chime, long now) {
        Timer timer = new Timer();
        timer.length = length;
        timer.label = label.strip();
        timer.chime = chime;
        timer.ends = now + length;
        saved.timers.add(timer);
        order(now);
        saved.recents.removeIf(recent -> recent.length == length && recent.label.equals(timer.label));
        Recent recent = new Recent();
        recent.length = length;
        recent.label = timer.label;
        recent.chime = chime;
        saved.recents.addFirst(recent);
        while (saved.recents.size() > MOST) saved.recents.removeLast();
        save();
        return timer;
    }

    private void order(long now) {
        saved.timers.sort(Comparator.comparing(timer -> timer.left(now)));
    }

    void pause(Timer timer, long now) {
        if (timer.paused()) timer.ends = now + timer.left;
        else {
            timer.left = timer.left(now);
            timer.ends = 0;
        }
        order(now);
        save();
    }

    void remove(Timer timer) {
        saved.timers.remove(timer);
        save();
    }

    void remove(Recent recent) {
        saved.recents.remove(recent);
        save();
    }

    // ---------------------------------------------------------------- the stopwatch

    boolean runs() {
        return saved.started > 0;
    }

    long watch(long now) {
        return saved.before + (runs() ? Math.max(0, now - saved.started) : 0);
    }

    /** Starts it, or stops it. */
    void watch() {
        long now = System.currentTimeMillis();
        saved.before = watch(now);
        saved.started = runs() ? 0 : now;
        save();
    }

    /** How long each one was, the first one first. */
    List<Long> laps() {
        return saved.laps;
    }

    /** How long the one that's running is already. */
    long lap(long now) {
        long all = watch(now);
        for (long lap : saved.laps) all -= lap;
        return Math.max(0, all);
    }

    void lap() {
        saved.laps.add(lap(System.currentTimeMillis()));
        save();
    }

    void reset() {
        saved.started = saved.before = 0;
        saved.laps.clear();
        save();
    }

    // ---------------------------------------------------------------- ringing

    boolean rings() {
        return !rings.isEmpty();
    }

    @Nullable Ring ring() {
        return rings.isEmpty() ? null : rings.getFirst();
    }

    void stop() {
        if (!rings.isEmpty()) rings.removeFirst();
    }

    /** Nine more minutes, as always. */
    void snooze(long now) {
        Ring ring = ring();
        if (ring == null || ring.alarm == null) return;
        ring.alarm.snoozed = now + SNOOZE;
        stop();
        save();
    }

    /** The same timer once more. */
    void again(long now) {
        Ring ring = ring();
        if (ring == null || ring.timer == null) return;
        stop();
        start(ring.timer.length, ring.timer.label, ring.timer.chime, now);
    }

    /** The battery is empty. */
    void hush() {
        rings.clear();
    }

    private void ring(@Nullable Alarm alarm, @Nullable Timer timer, long now) {
        rings.removeIf(ring -> alarm != null && ring.alarm == alarm);
        rings.add(new Ring(alarm, timer, now));
        phone.rang();
    }

    private void missed(String title, String key, long when) {
        phone.notices.post(App.CLOCK, key + title + when, title, Canvas.say(key, clock(when)), () -> phone.open(App.CLOCK, key.equals("missed_alarm") ? "alarm" : "timer"));
    }

    private static String clock(long when) {
        return Canvas.HOUR.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(when), ZoneId.systemDefault()));
    }

    /** Lets somebody hear what they've chosen. */
    void hear(int chime) {
        tried = true;
        phone.tones.show(Chimes.of(chime));
    }

    void quiet() {
        tried = false;
    }

    void tick(MinecraftClient client) {
        tick(System.currentTimeMillis(), client.world == null ? -1 : client.world.getTimeOfDay());
    }

    /** @param world the time in Minecraft since the world began, or -1 */
    void tick(long now, long world) {
        boolean changed = false;
        for (Alarm alarm : List.copyOf(saved.alarms)) {
            if (alarm.snoozed > 0 && now >= alarm.snoozed) {
                long since = alarm.snoozed;
                alarm.snoozed = 0;
                changed = true;
                if (now - since < LATE) ring(alarm, null, now);
                else missed(alarm.title(), "missed_alarm", since);
            }
            if (!alarm.on || alarm.world || alarm.next == 0 || now < alarm.next) continue;
            long since = alarm.next;
            if (alarm.days == 0) alarm.on = false;
            alarm.next = alarm.on ? next(alarm, now) : 0;
            changed = true;
            if (now - since < LATE) ring(alarm, null, now);
            else missed(alarm.title(), "missed_alarm", since);
        }
        for (Timer timer : List.copyOf(saved.timers)) {
            if (timer.paused() || now < timer.ends) continue;
            saved.timers.remove(timer);
            changed = true;
            if (now - timer.ends < LATE) ring(null, timer, now);
            else missed(timer.title(), "missed_timer", timer.ends);
        }
        changed |= world(now, world);
        Ring ring = ring();
        if (ring != null) {
            tried = false;
            phone.tones.ring(Chimes.of(ring.chime()), Tones.SOON, true);
            if (now - ring.since > RINGS) {
                // Nobody's there, so it comes back later, or it's in the list of what's new.
                if (ring.alarm != null && ring.alarm.snooze) snooze(now);
                else {
                    stop();
                    missed(ring.title(), ring.alarm != null ? "missed_alarm" : "missed_timer", ring.since);
                }
            }
        } else if (tried) phone.tones.keep();
        if (changed) save();
    }

    /** Alarms for the time in Minecraft. It jumps when everybody sleeps, and what somebody has slept through for long doesn't ring anymore. */
    private boolean world(long now, long world) {
        long before = this.world;
        this.world = world;
        if (before < 0 || world <= before || world - before > DAY) return false;
        boolean changed = false;
        for (Alarm alarm : List.copyOf(saved.alarms)) {
            if (!alarm.on || !alarm.world) continue;
            long at = ticks(alarm.minute), next = (Math.floorDiv(before - at, (long) DAY) + 1) * DAY + at;
            if (next > world || world - next > DAY / 24) continue;
            if (alarm.days == 0) alarm.on = false;
            changed = true;
            ring(alarm, null, now);
        }
        return changed;
    }

    // ---------------------------------------------------------------- how times are written

    /** From a minute of the day, which starts at midnight, to the world's own time, which starts at six in the morning. */
    static int ticks(int minute) {
        return Math.floorMod(Math.round(minute * 1000 / 60F) - 6000, DAY);
    }

    static int minute(long ticks) {
        return (int) (Math.floorMod(ticks + 6000, (long) DAY) * 60 / 1000);
    }

    /** "1:05:09", or "5:09" when it's shorter than an hour. */
    static String length(long millis) {
        long seconds = millis / 1000, minutes = seconds / 60, hours = minutes / 60;
        return (hours > 0 ? hours + ":" + two(minutes % 60) : String.valueOf(minutes)) + ":" + two(seconds % 60);
    }

    /** What's left of a timer. The last second counts until it's really over. */
    static String left(long millis) {
        return length(millis + 999);
    }

    /** With hundredths, for the stopwatch. */
    static String exact(long millis) {
        long minutes = millis / MINUTE, hours = minutes / 60;
        return (hours > 0 ? hours + ":" : "") + two(minutes % 60) + ":" + two(millis / 1000 % 60) + "." + two(millis / 10 % 100);
    }

    static String two(long number) {
        return number < 10 ? "0" + number : String.valueOf(number);
    }

    /** "1 hr 30 min", as somebody would say it. */
    static String spoken(long millis) {
        long seconds = Math.round(millis / 1000.0), hours = seconds / 3600, minutes = seconds / 60 % 60;
        List<String> parts = new ArrayList<>();
        if (hours > 0) parts.add(Canvas.say("time.hours", hours));
        if (minutes > 0) parts.add(Canvas.say("time.minutes", minutes));
        if (seconds % 60 > 0) parts.add(Canvas.say("time.seconds", seconds % 60));
        return String.join(" ", parts);
    }
}
