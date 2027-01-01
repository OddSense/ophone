package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * One list of reminders: the circle checks one off, pressing its words changes them right there, and pushing it aside shows what else can be done with it.
 * What's checked off stays for a moment, so nobody loses something to a wrong press.
 */
final class ReminderList {
    private static final float TEXT = 0.43F, SMALL = 0.36F, LINE = 4.7F, LOW = 4, SIDE = 4, REVEAL = 39, HEADER = 10, BAR = Canvas.END - 14, PILL = 11;
    /** How long something that's checked off is still there, and how long it takes to go. */
    private static final int STAYS = 1500, GOES = 260, SHINES = 1700;

    /** One line of the list, with how high it is. */
    private record Row(@Nullable String head, int color, Reminders.@Nullable Reminder one, Reminders.@Nullable Step step) {
    }

    private record Placed(Row row, float y, float high) {
    }

    private final Phone phone;
    private final Reminders reminders;
    private final ReminderTray tray;
    final Page.Scroll scroll = new Page.Scroll();
    /** What it shows: a list, one that fills itself, or whatever has these words in it. */
    Reminders.@Nullable Pile pile;
    Reminders.@Nullable Smart smart;
    @Nullable String words;

    private final List<Placed> placed = new ArrayList<>();
    /** What was checked off a moment ago, and since when. */
    private final Map<Reminders.Reminder, Long> leaving = new IdentityHashMap<>();
    /** How full a circle is by now. */
    private final Map<Object, Float> full = new IdentityHashMap<>();

    private Reminders.@Nullable Reminder edits;
    private final Field title = new Field(200), note = new Field(600);
    private final Popup menu = new Popup();
    private boolean follow;

    private Reminders.@Nullable Reminder pushed, shines;
    private float slid;
    private long since;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean down, across, along;

    ReminderList(Phone phone, ReminderTray tray) {
        this.phone = phone;
        this.tray = tray;
        reminders = phone.reminders;
        title.emoji = note.emoji = true;
    }

    // ---------------------------------------------------------------- what's in it

    void show(Reminders.@Nullable Pile pile, Reminders.@Nullable Smart smart) {
        rest();
        this.pile = pile;
        this.smart = smart;
        scroll.at = 0;
    }

    int color() {
        return pile != null ? pile.color : smart == null ? Canvas.BLUE : smart == Reminders.Smart.ALL ? Canvas.isDark() ? 0xFFA9B0B8 : smart.color : smart.color;
    }

    private String name() {
        return pile != null ? pile.name : smart == null ? "" : smart.title();
    }

    /** Whether something new can be written down here. */
    private boolean adds() {
        return words == null && smart != Reminders.Smart.DONE;
    }

    /** How much of its bottom something else covers, which stays free of the one that somebody came for. */
    float covered;

    /** One that's in there comes into sight, and shines for a moment. */
    void find(Reminders.Reminder one) {
        shines = one;
        since = Util.getMeasuringTimeMs();
    }

    private List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        LocalDate today = LocalDate.now();
        if (words != null) for (Reminders.Reminder one : reminders.search(words)) add(rows, one);
        else if (pile != null) {
            for (Reminders.Reminder one : reminders.in(pile)) add(rows, one);
            if (pile.all) for (Reminders.Reminder one : reminders.done(pile)) add(rows, one);
        } else if (smart == Reminders.Smart.ALL) {
            List<Reminders.Reminder> all = reminders.in(smart);
            for (Reminders.Pile pile : reminders.piles()) {
                List<Reminders.Reminder> in = all.stream().filter(one -> reminders.of(one) == pile).toList();
                if (in.isEmpty() && !(edits != null && !reminders.has(edits) && reminders.of(edits) == pile)) continue;
                rows.add(new Row(pile.name, pile.color, null, null));
                for (Reminders.Reminder one : in) add(rows, one);
                if (edits != null && !reminders.has(edits) && reminders.of(edits) == pile) add(rows, edits);
            }
            return rows;
        } else if (smart != null) {
            String before = "";
            for (Reminders.Reminder one : reminders.in(smart)) {
                String head = switch (smart) {
                    case SCHEDULED -> one.due > 0 ? Reminders.day(one.day(), today) : Canvas.say("minecraft");
                    case DONE -> NotesPage.group(one.done * 60_000 - java.time.ZoneOffset.systemDefault().getRules().getOffset(java.time.LocalDateTime.now()).getTotalSeconds() * 1000L, today);
                    default -> "";
                };
                if (!head.equals(before)) rows.add(new Row(head, Canvas.INK, null, null));
                before = head;
                add(rows, one);
            }
        }
        if (edits != null && !reminders.has(edits)) add(rows, edits);
        return rows;
    }

    private static void add(List<Row> rows, Reminders.Reminder one) {
        rows.add(new Row(null, 0, one, null));
        for (Reminders.Step step : one.steps) rows.add(new Row(null, 0, one, step));
    }

    // ---------------------------------------------------------------- writing

    /** A new one after the last. */
    void write() {
        keep();
        Reminders.Reminder one = new Reminders.Reminder();
        one.pile = pile != null ? pile.id : reminders.piles().getFirst().id;
        if (smart == Reminders.Smart.TODAY || smart == Reminders.Smart.SCHEDULED) one.due = Calendar.minutes(LocalDate.now().atStartOfDay());
        one.flagged = smart == Reminders.Smart.FLAGGED;
        edit(one);
        follow = true;
    }

    private void edit(Reminders.Reminder one) {
        keep();
        edits = one;
        title.set(Emoji.show(one.title), false);
        note.set(Emoji.show(one.notes), false);
        title.focused = true;
        note.focused = false;
        title.accent = note.accent = reminders.of(one).color;
    }

    /** What's written so far is what it says. A new one without a name was never there. @return whether it's in the list now */
    private boolean keep() {
        Reminders.Reminder one = edits;
        edits = null;
        title.focused = note.focused = false;
        menu.close();
        if (one == null) return false;
        String name = title.real().strip();
        one.notes = note.real().strip();
        if (name.isEmpty() && !reminders.has(one)) return false;
        if (!name.isEmpty()) one.title = name;
        if (reminders.has(one)) reminders.changed();
        else reminders.set(one);
        return true;
    }

    boolean writes() {
        return edits != null;
    }

    boolean typing() {
        return edits != null && (title.focused || note.focused);
    }

    private Field field() {
        return note.focused ? note : title;
    }

    void type(String text) {
        field().type(text);
        follow = true;
    }

    void key(KeyInput input) {
        follow = true;
        if (!input.isEnter()) {
            field().key(input);
            return;
        }
        boolean more = title.focused && !title.text.isBlank() && edits != null && !reminders.has(edits);
        keep();
        // Whoever writes a list goes on with the next one.
        if (more) write();
    }

    /** Everything about it, on its own sheet. */
    private void details(Reminders.Reminder one, java.util.function.Consumer<Reminders.Reminder> open) {
        if (one == edits && !keep()) return;
        open.accept(one);
    }

    /** It's about something else from now on, so it can tell about itself again. */
    private void change(java.util.function.Consumer<Reminders.Reminder> how) {
        Reminders.Reminder one = edits;
        if (one == null) return;
        how.accept(one);
        if (reminders.has(one)) reminders.set(one);
    }

    private void day(LocalDate day) {
        change(one -> {
            one.due = Calendar.minutes(day.atTime(one.timed ? Calendar.time(one.due).toLocalTime() : java.time.LocalTime.MIDNIGHT));
            one.tick = 0;
        });
    }

    private void gate(boolean home, boolean leaves, Places.@Nullable Place place) {
        change(one -> {
            Reminders.Gate gate = new Reminders.Gate();
            gate.home = home;
            gate.leaves = leaves;
            gate.place = place;
            one.gate = gate;
            reminders.bind(one);
        });
    }

    // ---------------------------------------------------------------- checking off

    void check(Reminders.Reminder one) {
        if (one == edits) keep();
        if (!reminders.has(one)) return;
        if (one.done > 0) reminders.again(one);
        else if (leaving.remove(one) == null) {
            if (stays(one)) reminders.complete(one);
            else leaving.put(one, Util.getMeasuringTimeMs());
        }
    }

    /** Whether what's done is still to be seen here. */
    private boolean stays(Reminders.Reminder one) {
        return words != null || pile != null && pile.all && one.repeat == Calendar.Repeat.NEVER;
    }

    /** What was checked off is really done now. */
    private void settle(boolean all) {
        long now = Util.getMeasuringTimeMs();
        for (Map.Entry<Reminders.Reminder, Long> one : List.copyOf(leaving.entrySet())) {
            if (!all && now - one.getValue() < STAYS + GOES) continue;
            leaving.remove(one.getKey());
            full.remove(one.getKey());
            reminders.complete(one.getKey());
        }
    }

    /** How much room it still has. */
    private float room(Reminders.Reminder one) {
        Long since = leaving.get(one);
        return since == null ? 1 : 1 - Within.of((Util.getMeasuringTimeMs() - since - STAYS) / (float) GOES, 0, 1);
    }

    void rest() {
        keep();
        settle(true);
        pushed = null;
        down = false;
        full.clear();
    }

    boolean back() {
        if (menu.close()) return true;
        if (edits != null) keep();
        else if (pushed != null) pushed = null;
        else return false;
        return true;
    }

    // ---------------------------------------------------------------- the finger

    boolean touches(Vector2f at) {
        return !menu.isOpen() && at.y >= Head.UNDER && at.y < (edits != null || words != null ? BAR : Canvas.BOTTOM);
    }

    private @Nullable Placed at(Vector2f at) {
        for (Placed one : placed) if (at.y >= one.y && at.y < one.y + one.high) return one;
        return null;
    }

    void down(Vector2f at) {
        down = true;
        across = along = false;
        start.set(at);
        last.set(at);
    }

    void drag(Vector2f at) {
        if (!down) return;
        if (!across && !along && at.distance(start) > 2.5F) {
            Placed on = at(start);
            if (on != null && on.row.one != null && on.row.one != edits && Math.abs(at.x - start.x) > Math.abs(at.y - start.y)) {
                across = true;
                if (pushed != on.row.one) slid = 0;
                pushed = on.row.one;
            } else along = true;
        }
        if (across) slid = Within.of(slid + at.x - last.x, -Canvas.WIDTH, 0);
        else if (along) scroll.by(last.y - at.y);
        last.set(at);
    }

    void up(Vector2f at) {
        if (!down) return;
        down = false;
        if (across) {
            // All the way is the same as pressing the last one.
            if (slid < -Canvas.WIDTH * 0.72F && pushed != null) remove(pushed);
            else if (slid > -REVEAL / 3) pushed = null;
            else slid = -REVEAL;
            return;
        }
        if (along) return;
        Placed on = at(at);
        if (pushed != null) {
            Reminders.Reminder one = pushed;
            pushed = null;
            if (on == null || on.row.one != one || at.x < Canvas.RIGHT - REVEAL) return;
            int which = Within.of((int) ((at.x - Canvas.RIGHT + REVEAL) / (REVEAL / 3)), 0, 2);
            if (which == 0) tray.open(one);
            else if (which == 1) {
                one.flagged = !one.flagged;
                reminders.changed();
            } else remove(one);
            return;
        }
        if (on != null && on.row.one != null) {
            if (words != null || on.row.step != null) details(on.row.one, tray::open);
            else edit(on.row.one);
        } else if (edits != null) keep();
        else if (adds() && on == null) write();
    }

    private void remove(Reminders.Reminder one) {
        pushed = null;
        leaving.remove(one);
        reminders.remove(one);
    }

    // ---------------------------------------------------------------- drawing

    /** A circle to check off, which fills up from its middle. */
    static void circle(Canvas c, float middleX, float middleY, float radius, float full, int color) {
        c.mark(Canvas.Mark.CIRCLE, middleX - radius, middleY - radius, 2 * radius, full > 0.02F ? Canvas.mix(Canvas.FAINT, color, Math.min(1, full * 2)) : Canvas.FAINT);
        if (full > 0.02F) c.disc(middleX, middleY, radius * 0.58F * full, color);
    }

    private float full(Object what, boolean on, float seconds) {
        float now = full.containsKey(what) ? Phone.toward(full.get(what), on ? 1 : 0, seconds * 18) : on ? 1 : 0;
        full.put(what, now);
        return now;
    }

    /** @param from where its first line goes, before it's scrolled. @param top what's above that covers it */
    void draw(Canvas c, float from, float top, float seconds) {
        settle(false);
        if (shines != null && Util.getMeasuringTimeMs() - since > SHINES) shines = null;
        placed.clear();
        List<Row> rows = rows();
        c.clip(top, Canvas.BOTTOM);
        float y = from - scroll.at;
        if (words == null) {
            float size = Math.min(0.8F, (Canvas.WIDTH - 8) / Math.max(1, c.boldWidth(name())));
            c.bold(name(), Canvas.X + SIDE, Head.TITLE - scroll.at + (0.8F - size) * 3.5F, size, color());
        }
        if (smart == Reminders.Smart.DONE && !rows.isEmpty()) {
            String count = Canvas.say("completed_count", reminders.count(smart));
            c.text(count, Canvas.X + SIDE, y + 0.6F, 0.38F, Canvas.SOFT);
            c.link(Canvas.say("clear"), Canvas.X + SIDE + c.width(count) * 0.38F + 3.5F, y + 0.6F, 0.38F, Canvas.BLUE, () -> clears = true);
            y += 6;
        }
        float caret = -1;
        for (Row row : rows) {
            float high;
            if (row.head != null) {
                high = HEADER;
                if (y < Canvas.BOTTOM && y + high > top) c.bold(c.boldFit(row.head, 0.52F, Canvas.WIDTH - 8), Canvas.X + SIDE, y + 3.8F, 0.52F, row.color);
            } else high = row.step != null ? step(c, row, y, top, seconds) : one(c, row.one, y, top, seconds);
            placed.add(new Placed(row, y, high));
            if (row.one != null && row.step == null && (row.one == edits || row.one == shines)) caret = y + scroll.at + (row.one == edits ? high : high / 2);
            y += high;
        }
        // The one that's being written, or that somebody came for, is always in sight.
        scroll.fit(y + scroll.at - top + 20 + covered, Canvas.BOTTOM - top);
        if (caret >= 0 && (follow || shines != null && Util.getMeasuringTimeMs() - since < 100)) scroll.at = Within.of(scroll.at, caret - BAR + 4 + covered, Math.max(caret - BAR + 4 + covered, caret - from - 2));
        scroll.fit(y + scroll.at - top + 20 + covered, Canvas.BOTTOM - top);
        follow = false;
        c.clip();
        if (rows.isEmpty()) c.lines(Canvas.say(words != null ? "no_results" : "no_reminders"), 84, 0.52F, Canvas.SOFT);
    }

    /** Whether somebody wants to get rid of everything that's done. */
    boolean clears;

    /** What's on top of the list: buttons, and what goes with writing. */
    void over(Canvas c, float seconds) {
        if (edits != null) tools(c);
        else if (adds()) {
            float x = Canvas.RIGHT - SIDE - PILL;
            boolean lit = c.lit(c.spot(x - 1, BAR - 0.5F, PILL + 2, PILL + 2, this::write));
            c.glass(x, BAR + 0.5F, PILL, PILL, PILL / 2, Canvas.bar(lit));
            c.mark(Canvas.Mark.PLUS, x + PILL / 2 - 3.2F, BAR + 0.5F + PILL / 2 - 3.2F, 6.4F, color());
        }
        menu.draw(c, seconds, true);
    }

    /** Day, place, and flag for the one that's being written, without leaving it. */
    private void tools(Canvas c) {
        Reminders.Reminder one = edits;
        float each = 13, wide = 3 * each, x = Canvas.MIDDLE - wide / 2, y = BAR + 0.5F;
        c.glass(x, y, wide, PILL, PILL / 2, Canvas.bar(false));
        LocalDate today = LocalDate.now(), weekend = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
        tool(c, Canvas.Mark.CALENDAR, x, each, one.due > 0 || one.tick > 0 ? Canvas.BLUE : Canvas.INK, () -> menu.open(x + 2, y - 2, true, List.of(
            new Popup.Choice(Canvas.Mark.CALENDAR, "today", () -> day(today)),
            new Popup.Choice(Canvas.Mark.SUN, "tomorrow", () -> day(today.plusDays(1))),
            new Popup.Choice(Canvas.Mark.BED, "this_weekend", () -> day(weekend)),
            new Popup.Choice(Canvas.Mark.CLOCK, "date_time", () -> details(one, tray::date)))));
        List<Popup.Choice> places = new ArrayList<>();
        Places.Place here = ReminderTray.current();
        if (reminders.bed() != null) places.add(new Popup.Choice(Canvas.Mark.HOUSE, "arriving_home", () -> gate(true, false, null)));
        if (here != null) places.add(new Popup.Choice(Canvas.Mark.EXIT, "leaving_here", () -> gate(false, true, new Places.Place(here.at(), here.world(), here.x(), here.z(), here.y()))));
        if (reminders.world() != null) {
            places.add(new Popup.Choice(Canvas.Mark.CUBE, "next_time", () -> change(on -> {
                on.next = true;
                reminders.bind(on);
            })));
            places.add(new Popup.Choice(Canvas.Mark.PIN, "location", () -> details(one, tray::place)));
        }
        tool(c, Canvas.Mark.ARROW, x + each, each, places.isEmpty() ? Canvas.FAINT : one.gate != null || one.next ? Canvas.BLUE : Canvas.INK, () -> menu.open(x + each, y - 2, true, places));
        tool(c, Canvas.Mark.FLAG, x + 2 * each, each, one.flagged ? Canvas.ORANGE : Canvas.INK, () -> one.flagged = !one.flagged);
    }

    private static void tool(Canvas c, Canvas.Mark mark, float x, float wide, int color, Runnable action) {
        float y = BAR + 0.5F;
        boolean lit = c.lit(c.spot(x, y - 1, wide, PILL + 2, action));
        if (lit) c.box(x + 0.6F, y + 0.6F, wide - 1.2F, PILL - 1.2F, PILL / 2 - 0.6F, Canvas.isDark() ? 0x24FFFFFF : 0x12000000);
        c.mark(mark, x + wide / 2 - 2.9F, y + PILL / 2 - 2.9F, 5.8F, color);
    }

    /** What's behind one that's pushed aside: everything about it, its flag, and a way to get rid of it. */
    private void behind(Canvas c, Reminders.Reminder one, float y, float high) {
        float part = Within.of(-slid / REVEAL, 0, 1), radius = 5.2F * (0.6F + 0.4F * part), step = REVEAL / 3, line = y + high / 2;
        Canvas.Mark[] marks = {Canvas.Mark.INFO, Canvas.Mark.FLAG, Canvas.Mark.TRASH};
        int[] colors = {0xFF8E8E93, Canvas.ORANGE, Canvas.RED};
        if (slid < -REVEAL - 4) {
            // It goes away with the finger.
            float wide = -slid - 3;
            c.box(Canvas.RIGHT - 2 - wide, line - 5.2F, wide, 10.4F, 5.2F, Canvas.RED);
            c.mark(Canvas.Mark.TRASH, Canvas.RIGHT - 2 - wide + 3, line - 2.8F, 5.6F, Canvas.WHITE);
            return;
        }
        for (int i = 0; i < 3; i++) {
            float middle = Canvas.RIGHT - (2.5F - i) * step * part - 1;
            c.disc(middle, line, radius, colors[i]);
            c.mark(marks[i], middle - radius * 0.54F, line - radius * 0.54F, radius * 1.08F, Canvas.WHITE);
        }
    }

    private float one(Canvas c, Reminders.Reminder one, float y, float top, float seconds) {
        boolean writing = one == edits, checked = one.done > 0 || leaving.containsKey(one);
        long now = Reminders.now();
        Reminders.Pile in = reminders.of(one);
        float x = Canvas.X + SIDE + 8.4F, room = Canvas.RIGHT - SIDE - x - (writing ? 9 : one.flagged ? 7 : 0);
        String signs = one.weight.signs(), all = (signs.isEmpty() ? "" : signs + " ") + one.title, when = reminders.when(one, now);
        List<int[]> lines = Letters.REGULAR.rows(all, room / TEXT);
        List<net.minecraft.text.OrderedText> more = one.notes.isBlank() || writing ? List.of() : c.wrap(one.notes.strip().replace('\n', ' '), SMALL, room);
        int notes = Math.min(2, more.size());
        boolean named = pile == null && smart != Reminders.Smart.ALL;
        float high = 5.4F + (writing ? Pieces.lines(title, room, TEXT).size() * LINE + Pieces.lines(note, room, SMALL).size() * LOW + 0.6F : lines.size() * LINE + notes * LOW) + (when.isEmpty() && !named ? 0 : LOW);
        high *= room(one);
        if (y > Canvas.BOTTOM || y + high < top) return high;
        float part = room(one);
        c.clip(Math.max(top, y), Math.min(Canvas.BOTTOM, y + high));
        if (one == shines) c.rect(Canvas.X, y, Canvas.WIDTH, high, Canvas.mix(in.color & 0xFFFFFF, in.color, 0.2F * Math.min(1, (SHINES - (Util.getMeasuringTimeMs() - since)) / 500F)));
        if (one == pushed && slid < -1) behind(c, one, y, high);
        float by = one == pushed ? slid : 0;
        Paint.Shift was = c.paint.shift();
        if (by != 0) {
            c.paint.shift(new Paint.Shift(was.x() + by * was.size(), was.y(), was.size()));
            c.aside(by);
        }
        float line = y + 3.1F;
        circle(c, Canvas.X + SIDE + 3, line + 1.5F, 3, full(one, checked, seconds), in.color);
        if (by == 0) c.spot(Canvas.X, y, SIDE + 7.6F, Math.max(9, high), () -> check(one));
        if (writing) {
            if (title.text.isEmpty() && !title.focused) c.text(Canvas.say("new_reminder"), x, line, TEXT, Canvas.FAINT);
            line += LINE * Pieces.area(c, title, x, line, room, TEXT, LINE, 1, () -> {
                title.focused = true;
                note.focused = false;
            });
            if (note.text.isEmpty() && !note.focused) c.text(Canvas.say("add_note"), x, line + 0.6F, SMALL, Canvas.FAINT);
            line += 0.6F + LOW * Pieces.area(c, note, x, line + 0.6F, room, SMALL, LOW, 1, () -> {
                note.focused = true;
                title.focused = false;
            });
            boolean lit = c.lit(c.spot(Canvas.RIGHT - SIDE - 8, y, 12, 11, () -> details(one, tray::open)));
            c.mark(Canvas.Mark.INFO, Canvas.RIGHT - SIDE - 6, y + 1.8F, 6, lit ? Canvas.INK : Canvas.BLUE);
        } else {
            for (int i = 0; i < lines.size(); i++) {
                String text = all.substring(lines.get(i)[0], lines.get(i)[1]);
                float at = x;
                if (i == 0 && !signs.isEmpty() && text.startsWith(signs)) {
                    c.text(signs, at, line, TEXT, checked ? Canvas.SOFT : in.color);
                    at += c.width(signs + " ") * TEXT;
                    text = text.substring(Math.min(text.length(), signs.length() + 1));
                }
                c.text(text, at, line, TEXT, checked ? Canvas.SOFT : Canvas.INK);
                line += LINE;
            }
            for (int i = 0; i < notes; i++) {
                c.text(i == 1 && more.size() > 2 ? Letters.REGULAR.of(c.fit(Canvas.plain(more.get(1)) + Canvas.plain(more.get(2)), SMALL, room)) : more.get(i), x, line, SMALL, Canvas.SOFT);
                line += LOW;
            }
            if (one.flagged) c.mark(Canvas.Mark.FLAG, Canvas.RIGHT - SIDE - 5, y + 2, 5, Canvas.ORANGE);
        }
        float at = x;
        if (named) {
            String name = c.fit(in.name, SMALL, room * (when.isEmpty() ? 1 : 0.45F)) + (when.isEmpty() ? "" : ", ");
            c.text(name, at, line, SMALL, Canvas.SOFT);
            at += c.width(name) * SMALL;
        }
        if (!when.isEmpty()) {
            boolean repeats = one.repeat != Calendar.Repeat.NEVER;
            int ink = !checked && one.late(now) ? Canvas.RED : Canvas.SOFT;
            float space = x + room - at - (repeats ? 4 : 0);
            String text = c.fit(when, SMALL, space);
            c.text(text, at, line, SMALL, ink);
            if (repeats) c.mark(Canvas.Mark.REPEAT, at + c.width(text) * SMALL + 1.1F, line - 0.2F, 3, ink);
        }
        if (part == 1) c.rect(x, y + high - 0.12F, Canvas.RIGHT - x, 0.22F, Canvas.LINE);
        if (by != 0) {
            c.aside(0);
            c.paint.shift(was);
        }
        c.clip(top, Canvas.BOTTOM);
        return high;
    }

    /** One of the smaller things, a little farther in. */
    private float step(Canvas c, Row row, float y, float top, float seconds) {
        Reminders.Reminder one = row.one;
        Reminders.Step step = row.step;
        float high = 9.6F * room(one), x = Canvas.X + SIDE + 16.4F;
        if (y > Canvas.BOTTOM || y + high < top) return high;
        boolean checked = step.done || one.done > 0 || leaving.containsKey(one);
        c.clip(Math.max(top, y), Math.min(Canvas.BOTTOM, y + high));
        circle(c, Canvas.X + SIDE + 11.4F, y + 4.6F, 2.5F, full(step, checked, seconds), reminders.of(one).color);
        c.spot(Canvas.X + SIDE + 6, y, 10, high, () -> {
            step.done = !step.done;
            reminders.changed();
        });
        c.text(c.fit(step.title, 0.4F, Canvas.RIGHT - SIDE - x), x, y + 3.2F, 0.4F, checked ? Canvas.SOFT : Canvas.INK);
        c.rect(x, y + high - 0.12F, Canvas.RIGHT - x, 0.22F, Canvas.LINE);
        c.clip(top, Canvas.BOTTOM);
        return high;
    }
}
