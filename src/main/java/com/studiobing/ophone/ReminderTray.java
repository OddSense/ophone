package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The sheet with everything about a reminder. Nothing about it changes until that's confirmed. */
final class ReminderTray {
    private enum Part { MAIN, REPEAT, PLACE, WEIGHT, PILE, STEPS }

    /** What's open below its row. */
    private enum Room { NONE, DATE, TIME }

    private static final float TEXT = 0.42F, LINE = 4.7F, SMALL = 0.38F, KNOWN = 10;
    private static final int[] FAR = {10, 25, 50, 100};
    private final Phone phone;
    private final Reminders reminders;
    private final Tray tray = new Tray();
    private final Wheels wheels = new Wheels();
    private final Wheels.Column hours, minutes, half;
    private final DayGrid days = new DayGrid();
    private final Field title = new Field(200), notes = new Field(600), numbers = new Field(40), step = new Field(120);
    private final List<Field> fields = List.of(title, notes, numbers, step);
    private final Page.Scroll main = new Page.Scroll(), deep = new Page.Scroll();
    private final Slide slide = new Slide();
    private Part part = Part.MAIN, before = Part.MAIN;
    private Room room = Room.NONE;
    /** How far each of them is open. */
    private float dates, times;
    /** What's being changed, or null for a new one, and what it's going to be. */
    private Reminders.@Nullable Reminder of;
    private Reminders.Reminder wanted = new Reminders.Reminder();
    /** Which of the smaller things is being written, or -1. */
    private int writes = -1;

    ReminderTray(Phone phone) {
        this.phone = phone;
        reminders = phone.reminders;
        for (Field field : fields) field.accent = Canvas.BLUE;
        title.emoji = notes.emoji = step.emoji = true;
        hours = Canvas.HALVES ? wheels.add(12, true, 1, i -> String.valueOf(i == 0 ? 12 : i), "") : wheels.add(24, true, 1, Clock::two, "");
        minutes = wheels.add(60, true, 1, Clock::two, "");
        half = Canvas.HALVES ? wheels.add(2, false, 1, i -> LocalTime.of(i * 12, 0).format(DateTimeFormatter.ofPattern("a")), "") : null;
    }

    // ---------------------------------------------------------------- opening and closing

    /** @param one one that's in a list, or a new one that isn't yet */
    void open(Reminders.Reminder one) {
        of = one;
        wanted = one.copy();
        title.set(Emoji.show(one.title), false);
        notes.set(Emoji.show(one.notes), false);
        for (Field field : fields) field.focused = false;
        part = before = Part.MAIN;
        room = Room.NONE;
        dates = times = main.at = 0;
        slide.stop();
        tray.open();
    }

    /** Right at the place that it's about. */
    void place(Reminders.Reminder one) {
        open(one);
        locate();
        slide.stop();
    }

    /** Right at its day. */
    void date(Reminders.Reminder one) {
        open(one);
        if (wanted.due == 0) date(LocalDate.now());
        open(Room.DATE);
    }

    void rest() {
        tray.gone();
        still();
    }

    boolean shows() {
        return tray.shows();
    }

    private void still() {
        for (Field field : fields) field.focused = false;
        leaves();
    }

    private void close() {
        still();
        tray.close();
    }

    private void go(Part to) {
        still();
        before = part;
        part = to;
        deep.at = 0;
        slide.go(to != Part.MAIN);
    }

    boolean back() {
        if (!tray.isOpen()) return false;
        if (part != Part.MAIN) go(Part.MAIN);
        else close();
        return true;
    }

    private void keep() {
        leaves();
        wanted.title = title.real().strip();
        wanted.notes = notes.real().strip();
        wanted.steps.removeIf(one -> one.title.isBlank());
        if (of != null) reminders.change(of, wanted);
        close();
    }

    // ---------------------------------------------------------------- when

    private void open(Room to) {
        for (Field field : fields) field.focused = false;
        room = to == room ? Room.NONE : to;
        if (room == Room.DATE) days.show(wanted.due > 0 ? wanted.day() : LocalDate.now());
        if (room == Room.TIME) turn(minute(), true);
    }

    /** Which minute of the day it's at right now. */
    private int minute() {
        if (wanted.tick > 0) return Reminders.minute(wanted.tick);
        LocalTime at = Calendar.time(wanted.due).toLocalTime();
        return at.getHour() * 60 + at.getMinute();
    }

    private void turn(int minute, boolean now) {
        int hour = minute / 60;
        int[] to = {Canvas.HALVES ? hour % 12 : hour, minute % 60, hour / 12};
        Wheels.Column[] all = {hours, minutes, half};
        for (int i = 0; i < 3; i++) {
            if (all[i] == null) continue;
            if (now) all[i].set(to[i]);
            else all[i].spin(to[i]);
        }
    }

    /** Takes what the wheels say. */
    private void take() {
        if (room != Room.TIME) return;
        int minute = (hours.value() + (half == null ? 0 : half.value() * 12)) * 60 + minutes.value();
        if (minute == minute()) return;
        if (wanted.tick > 0) wanted.tick = reminders.next(minute);
        else wanted.due = Calendar.minutes(wanted.day().atTime(minute / 60, minute % 60));
    }

    private void date(LocalDate day) {
        LocalTime at = wanted.timed ? Calendar.time(wanted.due).toLocalTime() : LocalTime.MIDNIGHT;
        wanted.due = Calendar.minutes(day.atTime(at));
        minecraft(false);
    }

    private void dated() {
        if (wanted.due > 0) {
            wanted.due = 0;
            wanted.timed = false;
            wanted.repeat = Calendar.Repeat.NEVER;
            room = Room.NONE;
        } else {
            date(LocalDate.now());
            if (room != Room.DATE) open(Room.DATE);
        }
    }

    private void timed() {
        if (wanted.timed || wanted.tick > 0) {
            if (wanted.timed) wanted.due = Calendar.minutes(wanted.day().atStartOfDay());
            wanted.timed = false;
            minecraft(false);
            if (room == Room.TIME) room = Room.NONE;
            return;
        }
        LocalDateTime next = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1);
        LocalDate day = wanted.due > 0 ? wanted.day() : next.toLocalDate();
        wanted.due = Calendar.minutes(day.atTime(next.toLocalTime()));
        wanted.timed = true;
        if (room != Room.TIME) open(Room.TIME);
    }

    /** Whether the time is the one in Minecraft. There it's always the next time that it's that late, so there's no date for it. */
    private void minecraft(boolean on) {
        if (on == wanted.tick > 0) return;
        if (wanted.repeat != Calendar.Repeat.NEVER) wanted.repeat = Calendar.Repeat.NEVER;
        if (on) {
            wanted.due = 0;
            wanted.timed = false;
            wanted.tick = reminders.next(AlarmTray.TIMES[0]);
            reminders.bind(wanted);
        } else {
            wanted.tick = 0;
            free();
        }
    }

    /** It isn't about that world anymore, unless something else about it still is. */
    private void free() {
        if (wanted.tick == 0 && wanted.gate == null && !wanted.next) wanted.world = wanted.worldName = null;
    }

    // ---------------------------------------------------------------- where

    private void locate() {
        go(Part.PLACE);
        numbers.set(wanted.gate != null && wanted.gate.place != null && wanted.gate.place.name().equals(Canvas.say("dropped_pin")) ? wanted.gate.place.at() : "", false);
    }

    private void place(Places.@Nullable Place place) {
        if (wanted.gate == null) wanted.gate = new Reminders.Gate();
        wanted.gate.home = place == null;
        wanted.gate.place = place;
        reminders.bind(wanted);
    }

    /** Where the player is right now, or null outside of any world. */
    static Places.@Nullable Place current() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return null;
        var at = client.player.getBlockPos();
        return new Places.Place(Canvas.say("this_place"), Atlas.name(client.world), at.getX(), at.getZ(), at.getY());
    }

    // ---------------------------------------------------------------- the finger and the keys

    boolean touches(Vector2f at) {
        return tray.rests() && part == Part.MAIN && !slide.moves() && at.y > Tray.LIST && wheels.has(at);
    }

    void down(Vector2f at) {
        wheels.down(at);
    }

    void drag(Vector2f at) {
        wheels.drag(at);
    }

    void up(Vector2f at) {
        wheels.up(at);
    }

    void wheel(Vector2f at, double down) {
        if (touches(at)) wheels.wheel(at, down);
        else slide((float) down * 14);
    }

    private Page.Scroll scroll() {
        return part == Part.MAIN ? main : deep;
    }

    void slide(float by) {
        scroll().by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return tray.sheet(from, down, from.y > Tray.LIST && scroll().at > 0);
    }

    private @Nullable Field field() {
        if (!tray.isOpen()) return null;
        for (Field field : fields) if (field.focused) return field;
        return null;
    }

    boolean typing() {
        return field() != null;
    }

    void type(String text) {
        Field field = field();
        if (field == null) return;
        field.type(text);
        typed(field);
    }

    /** As soon as it's a place, that's the one. */
    private void typed(Field field) {
        if (field != numbers) return;
        Places.Place current = current(), typed = Places.typed(numbers.text, current == null ? Pin.OVERWORLD : current.world());
        if (typed != null) place(typed);
    }

    boolean key(KeyInput input) {
        Field field = field();
        if (field == null) return false;
        if (!input.isEnter()) {
            field.key(input);
            typed(field);
        } else if (field == step && !step.text.isBlank()) write(wanted.steps.size());
        else {
            field.focused = false;
            leaves();
        }
        return true;
    }

    private void write(Field field) {
        for (Field one : fields) one.focused = false;
        field.focused = true;
        room = Room.NONE;
    }

    /** One of the smaller things, or a new one after the last. */
    private void write(int which) {
        leaves();
        if (which >= wanted.steps.size()) wanted.steps.add(new Reminders.Step());
        writes = Math.min(which, wanted.steps.size() - 1);
        step.set(Emoji.show(wanted.steps.get(writes).title), false);
        write(step);
    }

    private void leaves() {
        if (writes >= 0 && writes < wanted.steps.size()) {
            wanted.steps.get(writes).title = step.real().strip();
            if (wanted.steps.get(writes).title.isEmpty()) wanted.steps.remove(writes);
        }
        writes = -1;
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        if (!tray.shows()) return;
        take();
        dates = Phone.toward(dates, room == Room.DATE ? 1 : 0, seconds * 14);
        times = Phone.toward(times, room == Room.TIME ? 1 : 0, seconds * 14);
        tray.draw(c, seconds, () -> {
            Part now = part, was = before;
            wheels.gone();
            slide.draw(c, () -> part(c, was, seconds), () -> part(c, now, seconds));
        });
    }

    private void part(Canvas c, Part which, float seconds) {
        c.box(Canvas.X, Tray.TOP, Canvas.WIDTH, Canvas.BOTTOM - Tray.TOP, 8.5F, Canvas.GROUND);
        Page.Scroll scroll = which == Part.MAIN ? main : deep;
        c.clip(Tray.LIST - 1, Canvas.BOTTOM);
        float start = Tray.LIST + 1 - scroll.at;
        Rows r = new Rows(c, start);
        switch (which) {
            case MAIN -> main(r, seconds);
            case REPEAT -> {
                r.card(Calendar.Repeat.values().length);
                for (Calendar.Repeat one : Calendar.Repeat.values()) r.check(one.title(), one == wanted.repeat, () -> {
                    wanted.repeat = one;
                    go(Part.MAIN);
                });
                r.end();
            }
            case PLACE -> place(r);
            case WEIGHT -> {
                r.card(Reminders.Weight.values().length);
                for (Reminders.Weight one : Reminders.Weight.values()) r.check(one.title(), one == wanted.weight, () -> {
                    wanted.weight = one;
                    go(Part.MAIN);
                });
                r.end();
            }
            case PILE -> piles(r);
            case STEPS -> steps(r);
        }
        scroll.fit(r.y - start + 5, Canvas.BOTTOM - Tray.LIST);
        c.clip();
        if (which == Part.MAIN) tray.bar(c, Canvas.say(of != null && reminders.has(of) ? "details" : "new_reminder"), Canvas.Mark.CROSS, this::close, !title.text.isBlank(), Canvas.BLUE, this::keep);
        else tray.bar(c, Canvas.say(switch (which) {
            case REPEAT -> "repeat";
            case PLACE -> "location";
            case WEIGHT -> "priority";
            case PILE -> "list";
            default -> "subtasks";
        }), Canvas.Mark.BACK, () -> go(Part.MAIN), false, 0, null);
    }

    private void main(Rows r, float seconds) {
        Canvas c = r.c;
        words(r);

        float grid = dates * DayGrid.HIGH, known = wanted.tick > 0 ? KNOWN : 0, clock = times * (Wheels.HIGH + 2 + (reminders.world() == null ? 0 : 11) + known);
        LocalDate today = LocalDate.now();
        r.tall(2 * Rows.ROW + grid + clock);
        way(r, Canvas.Mark.CALENDAR, 0xFFFF3B30, Canvas.say("date"), wanted.due > 0 ? Reminders.day(wanted.day(), today) : "", wanted.due > 0, () -> open(Room.DATE), this::dated);
        if (grid > 0.1F) {
            opens(c, r.y, grid, () -> days.draw(c, Rows.LEFT + 1.5F, r.y, Rows.WIDE - 3, wanted.due > 0 ? wanted.day() : null, today, this::date));
            r.y += grid;
        }
        c.rect(Rows.LEFT + 12.8F, r.y - 0.12F, Rows.WIDE - 12.8F, 0.24F, Canvas.LINE);
        String at = wanted.tick > 0 ? Canvas.say("in_minecraft", Reminders.clock(wanted.tick)) : wanted.timed ? Canvas.HOUR.format(Calendar.time(wanted.due)) : "";
        way(r, Canvas.Mark.CLOCK, 0xFF0A84FF, Canvas.say("time"), at, !at.isEmpty(), () -> open(Room.TIME), this::timed);
        if (clock > 0.1F) opens(c, r.y, clock, () -> clock(r, seconds));
        r.end();

        if (wanted.due > 0) r.card(1).more(Canvas.Mark.REPEAT, 0xFF8E8E93, Canvas.say("repeat"), wanted.repeat.title(), () -> go(Part.REPEAT)).end();
        else if (wanted.tick > 0) r.card(1).toggle(Canvas.Mark.REPEAT, 0xFF8E8E93, Canvas.say("every_day"), wanted.repeat != Calendar.Repeat.NEVER,
            () -> wanted.repeat = wanted.repeat == Calendar.Repeat.NEVER ? Calendar.Repeat.DAILY : Calendar.Repeat.NEVER).end();

        if (reminders.world() != null) {
            r.card(2);
            way(r, Canvas.Mark.ARROW, 0xFF0A84FF, Canvas.say("location"), wanted.gate == null ? "" : wanted.gate.title(), wanted.gate != null, this::locate, () -> {
                if (wanted.gate == null) {
                    locate();
                    return;
                }
                wanted.gate = null;
                free();
            });
            c.rect(Rows.LEFT + 12.8F, r.y - 0.12F, Rows.WIDE - 12.8F, 0.24F, Canvas.LINE);
            r.toggle(Canvas.Mark.CUBE, 0xFF34C759, Canvas.say("next_time"), wanted.next, () -> {
                wanted.next = !wanted.next;
                if (wanted.next) reminders.bind(wanted);
                else free();
            }).end();
        }

        r.card(3).toggle(Canvas.Mark.FLAG, 0xFFFF9500, Canvas.say("flag"), wanted.flagged, () -> wanted.flagged = !wanted.flagged)
            .more(Canvas.Mark.WARNING, 0xFFFF3B30, Canvas.say("priority"), wanted.weight.title(), () -> go(Part.WEIGHT));
        Reminders.Pile pile = reminders.of(wanted);
        r.more(pile.mark, pile.color, Canvas.say("list"), pile.name, () -> go(Part.PILE)).end();
        r.card(1).more(Canvas.Mark.CHECKLIST, 0xFF5E5CE6, Canvas.say("subtasks"), wanted.steps.isEmpty() ? "" : String.valueOf(wanted.steps.size()), () -> go(Part.STEPS)).end();
    }

    /** What's in a row that's open so far. Until all of it is there, no finger can be on it. */
    private void opens(Canvas c, float y, float high, Runnable what) {
        c.clip(Math.max(Tray.LIST - 1, y), y + high);
        what.run();
        if (Math.min(dates == 0 ? 1 : dates, times == 0 ? 1 : times) < 0.98F) wheels.gone();
        c.clip(Tray.LIST - 1, Canvas.BOTTOM);
    }

    /** Its name and its notes on one card. */
    private void words(Rows r) {
        Canvas c = r.c;
        float inside = Rows.WIDE - 7.2F, x = Rows.LEFT + 3.6F;
        float first = Pieces.lines(title, inside, TEXT).size() * LINE + 6, second = Math.max(2, Pieces.lines(notes, inside, SMALL).size()) * LINE + 5.2F;
        r.tall(first + second);
        c.spot(Rows.LEFT, r.y, Rows.WIDE, first, () -> write(title));
        c.spot(Rows.LEFT, r.y + first, Rows.WIDE, second, () -> write(notes));
        if (title.text.isEmpty() && !title.focused) c.text(Canvas.say("title"), x, r.y + 3.7F, TEXT, Canvas.SOFT);
        Pieces.area(c, title, x, r.y + 3.7F, inside, TEXT, LINE, 1, () -> write(title));
        c.rect(x, r.y + first, Rows.WIDE - 3.6F, 0.24F, Canvas.LINE);
        if (notes.text.isEmpty() && !notes.focused) c.text(Canvas.say("notes"), x, r.y + first + 3.2F, SMALL, Canvas.SOFT);
        Pieces.area(c, notes, x, r.y + first + 3.2F, inside, SMALL, LINE, 2, () -> write(notes));
        r.end();
    }

    /** A row with a switch that says below its name what it's set to. Pressing that opens it. */
    private void way(Rows r, Canvas.Mark mark, int color, String text, String value, boolean on, Runnable opens, Runnable turns) {
        Canvas c = r.c;
        float x = Rows.LEFT + 12.8F, y = r.y, size = 7.6F, line = y + (Rows.ROW - size) / 2;
        boolean lit = c.lit(c.spot(Rows.LEFT, y, Rows.WIDE - 17, Rows.ROW, on ? opens : turns));
        c.box(Rows.LEFT + 2.6F, line, size, size, size * 0.26F, lit ? Canvas.mix(color, Canvas.WHITE, 0.15F) : color);
        c.mark(mark, Rows.LEFT + 2.6F + size * 0.18F, line + size * 0.18F, size * 0.64F, Canvas.WHITE);
        if (value.isEmpty()) c.text(text, x, y + (Rows.ROW - 7 * TEXT) / 2 + 0.1F, TEXT, Canvas.INK);
        else {
            c.text(text, x, y + 2.1F, TEXT, Canvas.INK);
            c.text(c.fit(value, 0.34F, Rows.RIGHT - 16 - x), x, y + 6.8F, 0.34F, Canvas.BLUE);
        }
        c.spot(Rows.RIGHT - 17, y, 17, Rows.ROW, turns);
        c.toggle(Rows.RIGHT - 14.4F, y + (Rows.ROW - 8) / 2, on);
        r.y += Rows.ROW;
    }

    private void clock(Rows r, float seconds) {
        Canvas c = r.c;
        float y = r.y + 0.5F;
        if (reminders.world() != null) {
            Pieces.choices(c, List.of(Canvas.say("real_time"), Canvas.say("minecraft")), wanted.tick > 0 ? 1 : 0, Rows.LEFT + 3, y + 0.6F, Rows.WIDE - 6, which -> {
                minecraft(which == 1);
                if (which == 0 && !wanted.timed) {
                    room = Room.NONE;
                    timed();
                }
                turn(minute(), false);
            });
            y += 11;
        }
        wheels.draw(c, Rows.LEFT + 3, y, Rows.WIDE - 6, seconds);
        if (wanted.tick > 0) AlarmTray.known(c, Rows.LEFT + 3, y + Wheels.HIGH + 1.4F, Rows.WIDE - 6, Reminders.minute(wanted.tick), Canvas.BLUE, Canvas.mix(Canvas.CARD, Canvas.INK, 0.07F), minute -> turn(minute, false));
    }

    // ---------------------------------------------------------------- the pages behind it

    private void place(Rows r) {
        Canvas c = r.c;
        Reminders.Gate gate = wanted.gate;
        Pieces.choices(c, List.of(Canvas.say("when_arriving"), Canvas.say("when_leaving")), gate != null && gate.leaves ? 1 : 0, Rows.LEFT, r.y, Rows.WIDE, which -> {
            if (wanted.gate == null) return;
            wanted.gate.leaves = which == 1;
        });
        r.y += 12;
        List<Places.Place> all = new ArrayList<>();
        Places.Place here = current(), bed = reminders.bed(), death = Places.death(), on = gate == null || gate.home ? null : gate.place;
        // One that isn't saved anywhere else is still the one that was chosen.
        if (on != null && !phone.places.all().contains(on) && !on.equals(death) && !on.name().equals(Canvas.say("dropped_pin"))) all.add(on);
        all.addAll(phone.places.all());
        r.card(2);
        spot(r, Canvas.Mark.HOUSE, 0xFF32ADE6, Canvas.say("bed_home"), bed == null ? Canvas.say("no_bed") : bed.at(), gate != null && gate.home, bed == null ? null : () -> place((Places.Place) null));
        spot(r, Canvas.Mark.LOCATE, 0xFF0A84FF, Canvas.say("this_place"), here == null ? "" : here.at(), false, here == null ? null : () -> place(new Places.Place(here.at(), here.world(), here.x(), here.z(), here.y())));
        r.end();
        if (death != null) all.add(death);
        if (!all.isEmpty()) {
            r.head(Canvas.say("places")).card(all.size());
            for (Places.Place one : all) spot(r, one.equals(death) ? Canvas.Mark.DEATH : Canvas.Mark.PIN, one.equals(death) ? 0xFF8E8E93 : 0xFFFF3B30, one.name(), one.at(), one.equals(on), () -> place(one));
            r.end();
        }
        r.card(1);
        c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, () -> write(numbers));
        numbers.beside(c, Rows.RIGHT - 3.6F, r.y + Rows.ROW / 2 - 1.4F, 34, 0.4F, "120, -340");
        r.fact(Canvas.say("coordinates"), "").end();
        if (gate == null) return;
        r.head(Canvas.say("distance_blocks"));
        int which = 0;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < FAR.length; i++) {
            names.add(String.valueOf(FAR[i]));
            if (FAR[i] == gate.far) which = i;
        }
        Pieces.choices(c, names, which, Rows.LEFT, r.y, Rows.WIDE, i -> gate.far = FAR[i]);
        r.y += 12;
    }

    /** A place to choose, or one that can't be yet. */
    private void spot(Rows r, Canvas.Mark mark, int color, String name, String under, boolean on, @Nullable Runnable choose) {
        Canvas c = r.c;
        float x = Rows.LEFT + 12.8F, y = r.y, size = 7.6F, room = Rows.RIGHT - x - 9;
        if (choose != null) {
            boolean lit = c.lit(c.spot(Rows.LEFT, y, Rows.WIDE, Rows.ROW, choose));
            if (lit) c.box(Rows.LEFT + 1, y + 0.6F, Rows.WIDE - 2, Rows.ROW - 1.2F, 4.4F, Canvas.GRAY);
        }
        c.disc(Rows.LEFT + 6.4F, y + Rows.ROW / 2, size / 2, choose == null ? Canvas.FAINT : color);
        c.mark(mark, Rows.LEFT + 6.4F - 2.4F, y + Rows.ROW / 2 - 2.4F, 4.8F, Canvas.WHITE);
        c.text(c.fit(name, TEXT, room), x, y + (under.isEmpty() ? 4.4F : 2.1F), TEXT, choose == null ? Canvas.SOFT : Canvas.INK);
        if (!under.isEmpty()) c.text(c.fit(under, 0.34F, room), x, y + 6.8F, 0.34F, Canvas.SOFT);
        if (on) c.mark(Canvas.Mark.CHECK, Rows.RIGHT - 8, y + (Rows.ROW - 5) / 2, 5, Canvas.BLUE);
        r.y += Rows.ROW;
    }

    private void piles(Rows r) {
        Canvas c = r.c;
        List<Reminders.Pile> all = reminders.piles();
        r.card(all.size());
        for (Reminders.Pile pile : all) {
            float y = r.y;
            boolean lit = c.lit(c.spot(Rows.LEFT, y, Rows.WIDE, Rows.ROW, () -> {
                wanted.pile = pile.id;
                go(Part.MAIN);
            }));
            if (lit) c.box(Rows.LEFT + 1, y + 0.6F, Rows.WIDE - 2, Rows.ROW - 1.2F, 4.4F, Canvas.GRAY);
            PileTray.sign(c, pile, Rows.LEFT + 6.4F, y + Rows.ROW / 2, 3.8F);
            c.text(c.fit(pile.name, TEXT, Rows.WIDE - 23), Rows.LEFT + 12.8F, y + (Rows.ROW - 7 * TEXT) / 2 + 0.1F, TEXT, Canvas.INK);
            if (pile == reminders.of(wanted)) c.mark(Canvas.Mark.CHECK, Rows.RIGHT - 8, y + (Rows.ROW - 5) / 2, 5, Canvas.BLUE);
            r.y += Rows.ROW;
            if (pile != all.getLast()) c.rect(Rows.LEFT + 12.8F, r.y - 0.12F, Rows.WIDE - 12.8F, 0.24F, Canvas.LINE);
        }
        r.end();
    }

    private void steps(Rows r) {
        Canvas c = r.c;
        int color = reminders.of(wanted).color;
        r.card(wanted.steps.size() + 1);
        for (int i = 0; i < wanted.steps.size(); i++) {
            int one = i;
            Reminders.Step step = wanted.steps.get(i);
            float y = r.y, line = y + Rows.ROW / 2, x = Rows.LEFT + 11.4F;
            c.spot(Rows.LEFT, y, Rows.WIDE, Rows.ROW, () -> write(one));
            ReminderList.circle(c, Rows.LEFT + 6, line, 2.7F, step.done ? 1 : 0, color);
            c.spot(Rows.LEFT, y, 11, Rows.ROW, () -> step.done = !step.done);
            if (i == writes) this.step.beside(c, Math.min(Rows.RIGHT - 10, x + c.width(this.step.text) * TEXT + 0.2F), y + (Rows.ROW - 7 * TEXT) / 2 + 0.1F, Rows.RIGHT - 11 - x, TEXT, "");
            else c.text(c.fit(step.title, TEXT, Rows.RIGHT - 11 - x), x, y + (Rows.ROW - 7 * TEXT) / 2 + 0.1F, TEXT, step.done ? Canvas.SOFT : Canvas.INK);
            Pieces.minus(c, Rows.RIGHT - 6, line, () -> {
                leaves();
                this.step.focused = false;
                if (one < wanted.steps.size()) wanted.steps.remove(one);
            });
            r.y += Rows.ROW;
            c.rect(x, r.y - 0.12F, Rows.RIGHT - x, 0.24F, Canvas.LINE);
        }
        r.act(Canvas.say("add_subtask"), Canvas.BLUE, () -> write(wanted.steps.size())).end();
    }
}
