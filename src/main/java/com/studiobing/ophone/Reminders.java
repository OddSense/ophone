package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.Language;
import net.minecraft.util.math.BlockPos;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * What the player wants to be reminded of, in lists of their own. They're the same in every world, like the phone itself. Only places and times in
 * Minecraft belong to the world that they were chosen in, so nothing tells about a village that's on another server.
 */
final class Reminders {
    /** How much it matters. */
    enum Weight {
        NONE, LOW, MEDIUM, HIGH;

        String title() {
            return Canvas.say(this == NONE ? "none" : "weight." + name().toLowerCase(Locale.ROOT));
        }

        /** One sign for each step, as in front of its name. */
        String signs() {
            return "!".repeat(ordinal());
        }
    }

    /** One of the lists that fill themselves. */
    enum Smart {
        TODAY(Canvas.Mark.CALENDAR, 0xFF0A84FF), SCHEDULED(Canvas.Mark.CLOCK, 0xFFFF3B30), ALL(Canvas.Mark.LAYERS, 0xFF5B626A), FLAGGED(Canvas.Mark.FLAG, 0xFFFF9500), DONE(Canvas.Mark.CHECK, 0xFF8E8E93);

        final Canvas.Mark mark;
        final int color;

        Smart(Canvas.Mark mark, int color) {
            this.mark = mark;
            this.color = color;
        }

        String title() {
            return Canvas.say(this == TODAY ? "today" : "reminders." + name().toLowerCase(Locale.ROOT));
        }
    }

    /** A list with a name, a color, and a symbol. */
    static final class Pile {
        String id = fresh(), name = "";
        int color = COLORS[1];
        Canvas.@Nullable Mark mark = Canvas.Mark.LIST;
        /** Whether what's done stays in it. */
        boolean all;
    }

    /** One of the smaller things that something is made of. */
    static final class Step {
        String title = "";
        boolean done;
    }

    /** A place that somebody has to come to, or to leave. */
    static final class Gate {
        /** The bed, wherever that is by then. Otherwise it's the place. */
        boolean home;
        Places.@Nullable Place place;
        boolean leaves;
        /** How close is there, in blocks. */
        int far = 25;
        /** Whether the player was there the last time anybody looked, or null before that. */
        @Nullable Boolean in;

        String name() {
            return home || place == null ? Canvas.say("bed_home") : place.name();
        }

        String title() {
            return Canvas.say(leaves ? "leaving" : "arriving", name());
        }

        boolean same(@Nullable Gate other) {
            return other != null && home == other.home && leaves == other.leaves && far == other.far && (home || Objects.equals(place, other.place));
        }

        Gate copy() {
            Gate gate = new Gate();
            gate.home = home;
            gate.place = place;
            gate.leaves = leaves;
            gate.far = far;
            gate.in = in;
            return gate;
        }
    }

    static final class Reminder {
        String id = fresh(), title = "", notes = "";
        /** The list that it's in. */
        String pile = "";
        /** In minutes, like events in the calendar, or 0 without a date. */
        long due;
        /** Whether it's at that time, and not just on that day. */
        boolean timed;
        /** When it's due in Minecraft, by the world's own time, or 0. */
        long tick;
        Calendar.Repeat repeat = Calendar.Repeat.NEVER;
        @Nullable Gate gate;
        /** Comes back the next time the player joins that world. */
        boolean next;
        /** The world that all of that is about, and what it's called. */
        @Nullable String world, worldName;
        boolean flagged;
        Weight weight = Weight.NONE;
        List<Step> steps = new ArrayList<>();
        /** In minutes: when it was done, when it was last told about, and when it wants to be told about once more. */
        long done, told, later;
        /** The world was joined after it was made, so it's time. */
        private transient boolean waits;

        Reminder copy() {
            Reminder copy = new Reminder();
            copy.take(this);
            copy.id = id;
            return copy;
        }

        /** Everything but which one it is. */
        void take(Reminder other) {
            title = other.title;
            notes = other.notes;
            pile = other.pile;
            due = other.due;
            timed = other.timed;
            tick = other.tick;
            repeat = other.repeat;
            gate = other.gate == null ? null : other.gate.copy();
            next = other.next;
            world = other.world;
            worldName = other.worldName;
            flagged = other.flagged;
            weight = other.weight;
            steps = new ArrayList<>();
            for (Step step : other.steps) {
                Step own = new Step();
                own.title = step.title;
                own.done = step.done;
                steps.add(own);
            }
            done = other.done;
            told = other.told;
            later = other.later;
        }

        LocalDate day() {
            return Calendar.time(due).toLocalDate();
        }

        /** Whether it should have been done by now. */
        boolean late(long now) {
            if (done > 0) return false;
            return due > 0 ? timed ? due < now : day().isBefore(Calendar.time(now).toLocalDate()) : told > 0;
        }

        /** Whether it's for today, or for some time before that. */
        boolean today(long now) {
            return done == 0 && (due > 0 ? !day().isAfter(Calendar.time(now).toLocalDate()) : told > 0);
        }

        /** Whether it's time for it, so it counts on the icon. */
        boolean ready(long now) {
            return today(now) && (due == 0 || !timed || due <= now);
        }
    }

    private static final class Saved {
        List<Pile> piles = new ArrayList<>();
        List<Reminder> all = new ArrayList<>();
        /** The bed that the player slept in last, by the world. */
        Map<String, Places.Place> beds = new HashMap<>();
    }

    /** Red, orange, yellow, green, light blue, blue, purple, pink, violet, brown, gray, and rose. */
    static final int[] COLORS = {0xFFFF3B30, 0xFFFF9500, 0xFFF2BE00, 0xFF34C759, 0xFF32ADE6, 0xFF0A84FF, 0xFF5E5CE6, 0xFFFF2D55, 0xFFBF5AF2, 0xFFA2845E, 0xFF6E7780, 0xFFD9A69F};
    static final Canvas.Mark[] MARKS = {Canvas.Mark.LIST, Canvas.Mark.CHECKLIST, Canvas.Mark.STAR, Canvas.Mark.HEART, Canvas.Mark.HOUSE, Canvas.Mark.BED, Canvas.Mark.SWORD, Canvas.Mark.PICKAXE,
        Canvas.Mark.TOOLS, Canvas.Mark.CHEST, Canvas.Mark.CUBE, Canvas.Mark.EGG, Canvas.Mark.PAW, Canvas.Mark.FISH, Canvas.Mark.LEAF, Canvas.Mark.FOOD, Canvas.Mark.BONFIRE, Canvas.Mark.PIN,
        Canvas.Mark.BOAT, Canvas.Mark.SHIELD, Canvas.Mark.FLASK, Canvas.Mark.BOOK, Canvas.Mark.CART, Canvas.Mark.GIFT, Canvas.Mark.CASH, Canvas.Mark.BULB, Canvas.Mark.NOTE, Canvas.Mark.GAME,
        Canvas.Mark.PEOPLE, Canvas.Mark.WARNING};
    /** Without a time it's in the morning. */
    private static final int MORNING = 9 * 60;
    private static final int DAY = 24_000, HOUR = 60, MOST_DONE = 300;
    /** How long after joining a world it says something, so nobody misses it while everything's still loading. */
    private static final int SETTLED = 4;
    /** How much farther than close enough somebody has to go, so standing on the line isn't coming and going all the time. */
    private static final int EDGE = 4;

    private final Phone phone;
    private final Path file;
    private final Saved saved;
    private @Nullable String world, worldName;
    /** The world's own time a moment ago, or -1. */
    private long time = -1;
    private int ticks, settles, ready;

    Reminders(Phone phone, Path file) {
        this.phone = phone;
        this.file = file;
        Saved read = Kept.read(file, Saved.class);
        saved = read == null ? new Saved() : read;
        saved.piles = saved.piles == null ? new ArrayList<>() : new ArrayList<>(saved.piles.stream().filter(pile -> pile != null && pile.id != null && pile.name != null).toList());
        saved.all = saved.all == null ? new ArrayList<>() : new ArrayList<>(saved.all.stream().filter(Objects::nonNull).toList());
        if (saved.beds == null) saved.beds = new HashMap<>();
        if (saved.piles.isEmpty()) {
            Pile first = new Pile();
            first.id = "reminders";
            // The phone's made before the game knows its texts, so its name comes later.
            first.name = "";
            saved.piles.add(first);
        }
        for (Pile pile : piles()) if (pile.mark == null) pile.mark = Canvas.Mark.LIST;
        for (Reminder one : saved.all) mend(one);
        count(now());
    }

    /** The file can be from another version or changed by hand. */
    private void mend(Reminder one) {
        if (one.id == null) one.id = fresh();
        if (one.title == null) one.title = "";
        if (one.notes == null) one.notes = "";
        if (one.repeat == null) one.repeat = Calendar.Repeat.NEVER;
        if (one.weight == null) one.weight = Weight.NONE;
        if (one.pile == null || pile(one.pile) == null) one.pile = saved.piles.getFirst().id;
        if (one.gate != null && !one.gate.home && (one.gate.place == null || one.gate.place.name() == null || one.gate.place.world() == null)) one.gate = null;
        one.steps = one.steps == null ? new ArrayList<>() : new ArrayList<>(one.steps.stream().filter(step -> step != null && step.title != null).toList());
    }

    private static String fresh() {
        return UUID.randomUUID().toString().substring(0, 13);
    }

    /** Right now, in minutes, as everything in here counts. */
    static long now() {
        return Calendar.minutes(LocalDateTime.now());
    }

    // ---------------------------------------------------------------- the lists

    List<Pile> piles() {
        Pile first = saved.piles.getFirst();
        if (first.name.isEmpty() && Language.getInstance().hasTranslation("ophone.app.reminders")) first.name = Canvas.say("app.reminders");
        return saved.piles;
    }

    @Nullable Pile pile(String id) {
        for (Pile pile : piles()) if (pile.id.equals(id)) return pile;
        return null;
    }

    /** The one that it's in, which is always there. */
    Pile of(Reminder one) {
        Pile pile = pile(one.pile);
        return pile == null ? saved.piles.getFirst() : pile;
    }

    /** A new one, or one that has changed. */
    void set(Pile pile) {
        if (!saved.piles.contains(pile)) saved.piles.add(pile);
        changed();
    }

    /** With everything in it. The last one stays, or there'd be nowhere to put anything. */
    void remove(Pile pile) {
        if (saved.piles.size() < 2 || !saved.piles.remove(pile)) return;
        for (Reminder one : saved.all) if (one.pile.equals(pile.id)) phone.notices.remove(App.REMINDERS, one.id);
        saved.all.removeIf(one -> one.pile.equals(pile.id));
        changed();
    }

    void move(Pile pile, int to) {
        if (!saved.piles.remove(pile)) return;
        saved.piles.add(Within.of(to, 0, saved.piles.size()), pile);
        changed();
    }

    private List<Reminder> some(Predicate<Reminder> which) {
        return saved.all.stream().filter(which).toList();
    }

    /** What's still to do in a list, in the order it was written down. */
    List<Reminder> in(Pile pile) {
        return some(one -> one.done == 0 && one.pile.equals(pile.id));
    }

    /** What's done in it, the last one first. */
    List<Reminder> done(Pile pile) {
        return some(one -> one.done > 0 && one.pile.equals(pile.id)).stream().sorted(Comparator.comparingLong((Reminder one) -> one.done).reversed()).toList();
    }

    List<Reminder> in(Smart smart) {
        long now = now();
        return switch (smart) {
            case TODAY -> sorted(one -> one.today(now));
            case SCHEDULED -> sorted(one -> one.done == 0 && (one.due > 0 || one.tick > 0));
            case ALL -> some(one -> one.done == 0);
            case FLAGGED -> some(one -> one.done == 0 && one.flagged);
            case DONE -> some(one -> one.done > 0).stream().sorted(Comparator.comparingLong((Reminder one) -> one.done).reversed()).toList();
        };
    }

    /** By when it is. What has no time is before the others on its day, and what's for Minecraft comes last. */
    private List<Reminder> sorted(Predicate<Reminder> which) {
        return some(which).stream().sorted(Comparator.comparing((Reminder one) -> one.due == 0).thenComparing(one -> one.due > 0 ? one.day().toEpochDay() : 0)
            .thenComparing(one -> one.timed).thenComparing(one -> one.due > 0 ? one.due : one.tick)).toList();
    }

    int count(Smart smart) {
        return in(smart).size();
    }

    /** Whatever has all of these words in it, what's done last. */
    List<Reminder> search(String words) {
        String[] all = Cities.plain(words).strip().split("\\s+");
        return some(one -> {
            String text = Cities.plain(one.title + " " + one.notes + " " + String.join(" ", one.steps.stream().map(step -> step.title).toList()));
            for (String word : all) if (!text.contains(word)) return false;
            return true;
        }).stream().sorted(Comparator.comparing(one -> one.done > 0)).toList();
    }

    // ---------------------------------------------------------------- one of them

    boolean has(Reminder one) {
        return saved.all.contains(one);
    }

    /** A new one, or one that has changed. What's already over when it's written down isn't news to anybody. */
    void set(Reminder one) {
        long now = now();
        if (pile(one.pile) == null) one.pile = saved.piles.getFirst().id;
        if (!saved.all.contains(one)) saved.all.add(one);
        one.told = one.due > 0 && at(one) <= now ? now : 0;
        one.waits = false;
        if (one.gate != null) one.gate.in = null;
        phone.notices.remove(App.REMINDERS, one.id);
        changed();
    }

    /** It's like the other one from now on. As long as that's about the same time and place, it goes on as if nothing had happened. */
    void change(Reminder one, Reminder to) {
        boolean same = saved.all.contains(one) && one.due == to.due && one.timed == to.timed && one.tick == to.tick && one.next == to.next && Objects.equals(one.world, to.world)
            && (one.gate == null ? to.gate == null : one.gate.same(to.gate));
        long told = one.told, later = one.later;
        Boolean in = one.gate == null ? null : one.gate.in;
        one.take(to);
        if (!same) {
            set(one);
            return;
        }
        one.told = told;
        one.later = later;
        if (one.gate != null) one.gate.in = in;
        changed();
    }

    /** After something that has nothing to do with when it is, like its flag. */
    void changed() {
        count(now());
        Saver.write(file, saved);
    }

    void remove(Reminder one) {
        saved.all.remove(one);
        phone.notices.remove(App.REMINDERS, one.id);
        changed();
    }

    /** Nothing that's done is left. */
    void clear(List<Reminder> which) {
        saved.all.removeAll(which);
        changed();
    }

    /** Done. One that repeats is there again for the next time, and this time stays with everything else that's done. */
    void complete(Reminder one) {
        if (one.done > 0) return;
        long now = now();
        phone.notices.remove(App.REMINDERS, one.id);
        if (one.repeat != Calendar.Repeat.NEVER && (one.due > 0 || one.tick > 0)) {
            Reminder was = one.copy();
            was.id = fresh();
            was.repeat = Calendar.Repeat.NEVER;
            was.done = now;
            saved.all.add(was);
            if (one.tick > 0) one.tick = here(one) && time >= one.tick ? next(minute(one.tick)) : one.tick + DAY;
            else one.due = after(one, now);
            one.told = one.later = 0;
            for (Step step : one.steps) step.done = false;
        } else {
            one.done = now;
            one.later = 0;
        }
        List<Reminder> done = in(Smart.DONE);
        if (done.size() > MOST_DONE) saved.all.removeAll(done.subList(MOST_DONE, done.size()));
        changed();
    }

    /** It isn't done after all. */
    void again(Reminder one) {
        one.done = 0;
        one.told = one.due > 0 && at(one) <= now() ? now() : 0;
        changed();
    }

    /** Tells about it once more, that many minutes from now. */
    void later(Reminder one, int minutes) {
        one.later = now() + minutes;
        phone.notices.remove(App.REMINDERS, one.id);
        changed();
    }

    /** The next day it's on, which is never one that's over. */
    static long after(Reminder one, long now) {
        Calendar.Event event = new Calendar.Event();
        event.from = event.to = one.due;
        event.repeat = one.repeat;
        LocalDate day = one.day().plusDays(1), today = Calendar.time(now).toLocalDate();
        Calendar.One next = Calendar.next(event, day.isBefore(today) ? today : day);
        if (next != null && one.timed && Calendar.minutes(next.start()) <= now) next = Calendar.next(event, next.day().plusDays(1));
        return next == null ? one.due + 24 * HOUR : Calendar.minutes(next.start());
    }

    // ---------------------------------------------------------------- the world

    @Nullable String world() {
        return world;
    }

    @Nullable String worldName() {
        return worldName;
    }

    /** Whether it's about the world that the player's in. */
    boolean here(Reminder one) {
        return world != null && world.equals(one.world);
    }

    /** From now on it's about the world that the player's in. */
    void bind(Reminder one) {
        one.world = world;
        one.worldName = worldName;
    }

    /** Where the player slept last in this world, or null if nobody knows. */
    Places.@Nullable Place bed() {
        return world == null ? null : saved.beds.get(world);
    }

    /** The next time that it's that late in Minecraft. */
    long next(int minute) {
        long at = Clock.ticks(minute), now = Math.max(0, time);
        return (Math.floorDiv(now - at, (long) DAY) + 1) * DAY + at;
    }

    void enter(@Nullable Path world) {
        this.world = world == null ? null : world.getFileName().toString();
        worldName = world == null ? null : Facts.home();
        time = -1;
        settles = SETTLED;
        for (Reminder one : saved.all) one.waits = one.next && one.done == 0 && one.told == 0 && here(one);
    }

    void tick(MinecraftClient client) {
        // Once a second is enough for something that comes to the minute.
        if (ticks++ % 20 != 0 || client.world == null || client.player == null || phone.battery.dead()) return;
        bed(client, client.player);
        tick(now(), client.world.getTimeOfDay(), Atlas.name(client.world), client.player.getX(), client.player.getZ());
    }

    /** Remembers where they slept. In a world on this computer the game knows, also from before the phone was there. */
    private void bed(MinecraftClient client, ClientPlayerEntity player) {
        if (world == null) return;
        BlockPos at = player.isSleeping() ? player.getSleepingPosition().orElse(null) : null;
        String map = Atlas.name(client.world);
        if (at == null && client.getServer() != null) {
            var there = client.getServer().getPlayerManager().getPlayer(player.getUuid());
            var bed = there == null || there.getRespawn() == null ? null : there.getRespawn().respawnData().globalPos();
            if (bed != null) {
                at = bed.pos();
                map = bed.dimension().getValue().toString();
            }
        }
        if (at != null) bed(new Places.Place(Canvas.say("bed_home"), map, at.getX(), at.getZ(), at.getY()));
    }

    void bed(Places.Place at) {
        if (world == null || at.equals(saved.beds.put(world, at))) return;
        changed();
    }

    // ---------------------------------------------------------------- telling about them

    /**
     * @param now  in minutes
     * @param time the world's own
     * @param map  which dimension the player is in
     */
    void tick(long now, long time, String map, double x, double z) {
        this.time = time;
        boolean settled = settles == 0 || --settles == 0, changed = false;
        for (Reminder one : List.copyOf(saved.all)) {
            if (one.done > 0) continue;
            boolean tells = false;
            if (one.later > 0 && one.later <= now) {
                one.later = 0;
                tells = true;
            }
            if (one.due > 0 && one.told == 0 && at(one) <= now) tells = true;
            if (here(one)) {
                if (one.tick > 0 && one.told == 0) {
                    // Somebody has changed the time, so it's the next one that's as late as that.
                    if (one.tick - time > 2 * DAY) {
                        one.tick = next(minute(one.tick));
                        changed = true;
                    } else if (one.tick <= time) tells = true;
                }
                if (one.waits && settled) {
                    one.waits = false;
                    tells = true;
                }
                if (one.gate != null) {
                    boolean in = in(one.gate, map, x, z), known = one.gate.in != null;
                    if (!known || in != one.gate.in) {
                        // Being there already when it's written down isn't coming there.
                        if (known && in != one.gate.leaves) tells = true;
                        one.gate.in = in;
                        changed = true;
                    }
                }
            }
            if (!tells) continue;
            one.told = now;
            changed = true;
            tell(one, now);
        }
        if (changed) changed();
        count(now);
    }

    private boolean in(Gate gate, String map, double x, double z) {
        Places.Place there = gate.home ? bed() : gate.place;
        return there != null && there.world().equals(map) && there.far(x, z) <= gate.far + (Boolean.TRUE.equals(gate.in) ? EDGE : 0);
    }

    /** When it tells about itself, for one with a date. */
    private static long at(Reminder one) {
        return one.timed ? one.due : Calendar.minutes(one.day().atStartOfDay()) + MORNING;
    }

    private void tell(Reminder one, long now) {
        String when = one.notes.isBlank() ? when(one, now) : one.notes.replace('\n', ' ');
        phone.notices.post(App.REMINDERS, one.id, one.title, when.isEmpty() ? of(one).name : when, () -> {
            phone.open(App.REMINDERS);
            if (phone.page() instanceof RemindersPage page) page.show(one);
        });
    }

    // ---------------------------------------------------------------- for everybody else

    private void count(long now) {
        ready = (int) saved.all.stream().filter(one -> one.ready(now)).count();
    }

    /** How many it's time for, for the icon. */
    int unread() {
        return ready;
    }

    /**
     * One line for a widget.
     *
     * @param when  nothing if it's just for today
     * @param color of its list
     * @param late  whether it should be red
     */
    record Line(String id, String title, String when, int color, boolean late) {
    }

    /** What's to do today, the first ones first, for a widget. */
    List<Line> today() {
        long now = now();
        return in(Smart.TODAY).stream().map(one -> new Line(one.id, one.title, one.due > 0 && one.timed || one.late(now) ? when(one, now) : "", of(one).color, one.late(now))).toList();
    }

    /** What's to do in a list, for a widget about it. */
    List<Line> lines(Pile pile) {
        long now = now();
        return in(pile).stream().map(one -> new Line(one.id, one.title, when(one, now), pile.color, one.late(now))).toList();
    }

    /** From a widget, where it's checked off right away. */
    void complete(String id) {
        for (Reminder one : List.copyOf(saved.all)) if (one.id.equals(id)) complete(one);
    }

    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEEE"), NEAR = DateTimeFormatter.ofPattern("EEE, MMM d"), FAR = DateTimeFormatter.ofPattern("MMM d, yyyy");

    /** "Today", "Friday", or "Jan 5, 2027". */
    static String day(LocalDate day, LocalDate today) {
        long far = ChronoUnit.DAYS.between(today, day);
        if (far == 0) return Canvas.say("today");
        if (Math.abs(far) == 1) return Canvas.say(far > 0 ? "tomorrow" : "yesterday");
        if (far > 0 && far < 7) return WEEKDAY.format(day);
        return (day.getYear() == today.getYear() ? NEAR : FAR).format(day);
    }

    /** When or where it comes back, or nothing. */
    String when(Reminder one, long now) {
        List<String> parts = new ArrayList<>();
        if (one.due > 0) {
            String day = day(one.day(), Calendar.time(now).toLocalDate());
            parts.add(one.timed ? Canvas.say("at_time", day, Canvas.HOUR.format(Calendar.time(one.due))) : day);
        }
        if (one.tick > 0) parts.add(Canvas.say("in_minecraft", clock(one.tick)));
        if (one.gate != null) parts.add(one.gate.title());
        if (one.next) parts.add(Canvas.say("next_time"));
        if (one.world != null && !here(one) && one.worldName != null) parts.add(one.worldName);
        return String.join(", ", parts);
    }

    /** Which minute of the day in Minecraft that is, which starts at midnight. */
    static int minute(long tick) {
        return Math.round(Math.floorMod(tick + 6000, (long) DAY) * 60 / 1000F) % (24 * HOUR);
    }

    static String clock(long tick) {
        int minute = minute(tick);
        return Canvas.HOUR.format(LocalTime.of(minute / 60, minute % 60));
    }
}
