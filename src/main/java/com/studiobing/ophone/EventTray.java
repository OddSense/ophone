package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The sheet that adds an event or changes one. Nothing about the event changes until it's confirmed. */
final class EventTray {
    private enum Part { MAIN, REPEAT, ALERT }

    /** What the wheels are set to right now. */
    private enum Spin {
        NONE, FROM_DATE, FROM_TIME, TO_DATE, TO_TIME;

        boolean date() {
            return this == FROM_DATE || this == TO_DATE;
        }

        boolean from() {
            return this == FROM_DATE || this == FROM_TIME;
        }
    }

    private static final int FIRST = 1900, YEARS = 300;
    private static final float NOTES = 0.4F, LINE = 4.4F;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy");
    private static final String[] MONTHS = new String[12];

    static {
        for (int i = 0; i < 12; i++) MONTHS[i] = Month.of(i + 1).getDisplayName(TextStyle.FULL, Locale.getDefault());
    }

    private final Calendar calendar;
    /** Told about what was kept. */
    private final Consumer<Calendar.One> kept;
    private final Tray tray = new Tray();
    private final Wheels dates = new Wheels(), times = new Wheels();
    private final Wheels.Column month, day, year, hours, minutes, half;
    private final Field title = new Field(60), notes = new Field(240);
    private final Page.Scroll main = new Page.Scroll(), deep = new Page.Scroll();
    private final Slide slide = new Slide();
    private Part part = Part.MAIN, before = Part.MAIN;
    private Spin spin = Spin.NONE, shown = Spin.NONE;
    /** How far the wheels are open. */
    private float room;
    private boolean asks;
    private final Bloom bloom = new Bloom();
    /** What's being changed, or null for a new one, and what it's going to be. */
    private Calendar.@Nullable One of;
    private Calendar.Event wanted = new Calendar.Event();
    /** The notes on their lines, and where each starts. */
    private final List<String> lines = new ArrayList<>();
    private final List<Integer> starts = new ArrayList<>();
    private @Nullable String broken;
    /** What's written at the end comes into sight. */
    private boolean follow;

    EventTray(Calendar calendar, Consumer<Calendar.One> kept) {
        this.calendar = calendar;
        this.kept = kept;
        title.accent = notes.accent = Canvas.RED;
        month = dates.add(12, true, 1.5F, i -> MONTHS[i], "");
        day = dates.add(31, true, 0.6F, i -> String.valueOf(i + 1), "");
        year = dates.add(YEARS, false, 0.9F, i -> String.valueOf(FIRST + i), "");
        hours = Canvas.HALVES ? times.add(12, true, 1, i -> String.valueOf(i == 0 ? 12 : i), "") : times.add(24, true, 1, Clock::two, "");
        minutes = times.add(60, true, 1, Clock::two, "");
        half = Canvas.HALVES ? times.add(2, false, 1, i -> LocalTime.of(i * 12, 0).format(DateTimeFormatter.ofPattern("a")), "") : null;
    }

    // ---------------------------------------------------------------- opening and closing

    void add(LocalDateTime from) {
        Calendar.Event event = new Calendar.Event();
        event.from = Calendar.minutes(from);
        event.to = event.from + 60;
        event.color = calendar.color();
        open(null, event);
        title.focused = true;
    }

    void edit(Calendar.One one) {
        Calendar.Event event = one.event().copy();
        // From the day that was opened, not from the first one it was ever on.
        event.from = Calendar.minutes(one.start());
        event.to = Calendar.minutes(one.end());
        open(one, event);
    }

    private void open(Calendar.@Nullable One one, Calendar.Event event) {
        of = one;
        wanted = event;
        title.set(event.title, false);
        notes.set(event.notes, false);
        title.focused = notes.focused = asks = false;
        part = before = Part.MAIN;
        spin = shown = Spin.NONE;
        room = main.at = 0;
        slide.stop();
        tray.open();
    }

    void rest() {
        tray.gone();
        title.focused = notes.focused = asks = false;
    }

    boolean shows() {
        return tray.shows();
    }

    private void close() {
        title.focused = notes.focused = asks = false;
        tray.close();
    }

    private void go(Part to) {
        before = part;
        part = to;
        deep.at = 0;
        title.focused = notes.focused = false;
        slide.go(to != Part.MAIN);
    }

    boolean back() {
        if (!tray.isOpen()) return false;
        if (asks) asks = false;
        else if (part != Part.MAIN) go(Part.MAIN);
        else close();
        return true;
    }

    private void keep() {
        wanted.title = title.text.strip();
        wanted.notes = notes.text.strip();
        if (of != null && of.event().repeat != Calendar.Repeat.NEVER) {
            asks = true;
            return;
        }
        Calendar.Event event = of == null ? new Calendar.Event() : of.event();
        event.take(wanted);
        done(event);
    }

    private void done(Calendar.Event event) {
        calendar.set(event);
        close();
        kept.accept(new Calendar.One(event, event.start().toLocalDate()));
    }

    /** The others stay as they are. */
    private void once() {
        calendar.skip(of);
        Calendar.Event event = wanted.copy();
        event.repeat = Calendar.Repeat.NEVER;
        event.without.clear();
        event.until = 0;
        done(event);
    }

    /** What was before that day stays as it was. */
    private void onward() {
        Calendar.Event event = of.event();
        if (of.day().equals(event.start().toLocalDate())) event.take(wanted);
        else {
            calendar.end(of);
            event = wanted.copy();
        }
        done(event);
    }

    // ---------------------------------------------------------------- the wheels

    private void spin(Spin to) {
        title.focused = notes.focused = false;
        if (to == spin) {
            spin = Spin.NONE;
            return;
        }
        // The other wheels are gone right away, so only one moves at a time.
        if (spin != Spin.NONE && to.from() != spin.from()) room = 0;
        spin = shown = to;
        LocalDateTime time = to.from() ? wanted.start() : wanted.end();
        month.set(time.getMonthValue() - 1);
        day.set(time.getDayOfMonth() - 1);
        year.set(time.getYear() - FIRST);
        hours.set(Canvas.HALVES ? time.getHour() % 12 : time.getHour());
        minutes.set(time.getMinute());
        if (half != null) half.set(time.getHour() / 12);
    }

    private void take() {
        if (spin == Spin.NONE) return;
        LocalDateTime was = spin.from() ? wanted.start() : wanted.end(), to;
        if (spin.date()) {
            YearMonth in = YearMonth.of(FIRST + year.value(), month.value() + 1);
            // No month is longer than it is.
            if (!dates.held() && day.value() >= in.lengthOfMonth()) day.spin(in.lengthOfMonth() - 1);
            to = in.atDay(Math.min(day.value() + 1, in.lengthOfMonth())).atTime(was.toLocalTime());
        } else to = was.toLocalDate().atTime(hours.value() + (half == null ? 0 : half.value() * 12), minutes.value());
        long time = Calendar.minutes(to);
        if (spin.from()) {
            // The end comes along.
            wanted.to += time - wanted.from;
            wanted.from = time;
        } else wanted.to = time;
    }

    private void all() {
        wanted.all = !wanted.all;
        if (spin != Spin.NONE && !spin.date()) spin = Spin.NONE;
        LocalDate from = wanted.start().toLocalDate(), to = wanted.end().toLocalDate();
        if (wanted.all) {
            wanted.from = Calendar.minutes(from.atStartOfDay());
            wanted.to = Calendar.minutes(to.atStartOfDay());
        } else {
            LocalTime hour = LocalTime.of(Math.min(22, LocalTime.now().getHour() + 1), 0);
            wanted.from = Calendar.minutes(from.atTime(hour));
            wanted.to = Calendar.minutes(to.atTime(hour)) + 60;
        }
        if (wanted.alert != Calendar.NONE) wanted.alert = wanted.all ? 0 : 15;
    }

    // ---------------------------------------------------------------- the finger and the keys

    private @Nullable Wheels wheels(Vector2f at) {
        if (!tray.rests() || part != Part.MAIN || slide.moves() || asks || at.y < Tray.LIST) return null;
        return dates.has(at) ? dates : times.has(at) ? times : null;
    }

    private @Nullable Wheels held;

    boolean touches(Vector2f at) {
        return wheels(at) != null;
    }

    void down(Vector2f at) {
        held = wheels(at);
        if (held != null) held.down(at);
    }

    void drag(Vector2f at) {
        if (held != null) held.drag(at);
    }

    void up(Vector2f at) {
        if (held != null) held.up(at);
        held = null;
    }

    /** @return whether it was for the wheels */
    boolean wheel(Vector2f at, double down) {
        Wheels wheels = wheels(at);
        if (wheels != null) wheels.wheel(at, down);
        return wheels != null;
    }

    void slide(float by) {
        (part == Part.MAIN ? main : deep).by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return tray.sheet(from, down, from.y > Tray.LIST && (part == Part.MAIN ? main : deep).at > 0);
    }

    private @Nullable Field field() {
        return !tray.isOpen() ? null : title.focused ? title : notes.focused ? notes : null;
    }

    boolean typing() {
        return field() != null;
    }

    void type(String text) {
        Field field = field();
        if (field != null) field.type(text);
        follow = field == notes;
    }

    boolean key(KeyInput input) {
        Field field = field();
        if (field == null) return false;
        if (input.isEnter()) field.focused = false;
        else field.key(input);
        follow = field == notes;
        return true;
    }

    private void write(Field field) {
        title.focused = notes.focused = false;
        field.focused = true;
        follow = field == notes;
        spin = Spin.NONE;
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        if (!tray.shows()) return;
        take();
        room = Phone.toward(room, spin == Spin.NONE ? 0 : 1, seconds * 14);
        tray.draw(c, seconds, () -> {
            Part now = part, was = before;
            dates.gone();
            times.gone();
            slide.draw(c, () -> part(c, was, seconds), () -> part(c, now, seconds));
            if (bloom.go(asks)) Pieces.menu(c, bloom, Bloom.Plate.disc(Canvas.RIGHT - 9, Tray.LINE, Pieces.BUTTON), List.of(new Pieces.Choice(null, Canvas.say("only_this_event"), false, this::once), new Pieces.Choice(null, Canvas.say("all_future_events"), false, this::onward)), Canvas.RIGHT - 50, Tray.LINE + 6, 46, () -> asks = false);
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
                    wanted.until = 0;
                    go(Part.MAIN);
                });
                r.end();
            }
            case ALERT -> {
                List<Integer> all = new ArrayList<>();
                for (int minutes : Calendar.ALERTS) if (!wanted.all || minutes <= 0 || minutes >= 24 * 60) all.add(minutes);
                r.card(all.size());
                for (int minutes : all) r.check(Calendar.alert(minutes, wanted.all), minutes == wanted.alert, () -> {
                    wanted.alert = minutes;
                    go(Part.MAIN);
                });
                r.end();
            }
        }
        scroll.fit(r.y - start + 5, Canvas.BOTTOM - Tray.LIST);
        if (follow && which == Part.MAIN) main.at = main.most;
        follow = false;
        c.clip();
        switch (which) {
            case MAIN -> tray.bar(c, Canvas.say(of == null ? "new_event" : "edit_event"), Canvas.Mark.CROSS, this::close, wanted.to >= wanted.from && !title.text.isBlank(), Canvas.RED, this::keep);
            case REPEAT -> tray.bar(c, Canvas.say("repeat"), Canvas.Mark.BACK, () -> go(Part.MAIN), false, 0, null);
            case ALERT -> tray.bar(c, Canvas.say("alert"), Canvas.Mark.BACK, () -> go(Part.MAIN), false, 0, null);
        }
    }

    private void main(Rows r, float seconds) {
        Canvas c = r.c;
        r.card(1);
        c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, () -> write(title));
        title.draw(c, Rows.LEFT - 0.4F, r.y, Rows.WIDE, Rows.ROW, Canvas.say("event_title"), 0);
        r.end();

        float wheel = room * (Wheels.HIGH + 2);
        r.tall(3 * Rows.ROW + wheel);
        r.toggle(null, 0, Canvas.say("all_day"), wanted.all, this::all);
        time(r, Canvas.say("starts"), wanted.start(), Spin.FROM_DATE, Spin.FROM_TIME, seconds, true);
        time(r, Canvas.say("ends"), wanted.end(), Spin.TO_DATE, Spin.TO_TIME, seconds, wanted.to >= wanted.from);
        r.end();

        r.card(2).more(null, 0, Canvas.say("repeat"), wanted.repeat.title(), () -> go(Part.REPEAT))
            .more(null, 0, Canvas.say("alert"), Calendar.alert(wanted.alert, wanted.all), () -> go(Part.ALERT)).end();

        r.card(1);
        float each = (Rows.WIDE - 4) / Calendar.COLORS.length;
        for (int i = 0; i < Calendar.COLORS.length; i++) {
            int one = i;
            float middle = Rows.LEFT + 2 + (i + 0.5F) * each, line = r.y + Rows.ROW / 2;
            boolean lit = c.lit(c.spot(middle - each / 2, r.y, each, Rows.ROW, () -> wanted.color = one));
            if (i == wanted.color) {
                c.disc(middle, line, 3.7F, Calendar.COLORS[i]);
                c.disc(middle, line, 3.1F, Canvas.CARD);
            }
            c.disc(middle, line, i == wanted.color ? 2.4F : 2.8F, lit ? Canvas.mix(Calendar.COLORS[i], Canvas.WHITE, 0.2F) : Calendar.COLORS[i]);
        }
        r.end();
        notes(r);
    }

    private void time(Rows r, String name, LocalDateTime time, Spin date, Spin clock, float seconds, boolean fits) {
        Canvas c = r.c;
        c.text(name, Rows.LEFT + 3.6F, r.y + Rows.ROW / 2 - 1.4F, 0.42F, Canvas.INK);
        float right = Rows.RIGHT - 2.4F;
        if (!wanted.all) right = chip(c, Canvas.HOUR.format(time), right, r.y, clock, fits) - 1.2F;
        chip(c, DATE.format(time), right, r.y, date, fits);
        r.y += Rows.ROW;
        if (room > 0.01F && (shown == date || shown == clock)) {
            float high = room * (Wheels.HIGH + 2);
            c.clip(Math.max(Tray.LIST - 1, r.y), r.y + high);
            // Until they're all there, no finger can be on them.
            Wheels wheels = shown.date() ? dates : times;
            wheels.draw(c, Rows.LEFT + 2, r.y + 0.5F, Rows.WIDE - 4, seconds);
            if (room < 0.98F) wheels.gone();
            c.clip(Tray.LIST - 1, Canvas.BOTTOM);
            r.y += high;
        }
        if (date == Spin.FROM_DATE) c.rect(Rows.LEFT + 3.6F, r.y - 0.12F, Rows.WIDE - 3.6F, 0.24F, Canvas.LINE);
    }

    /** Returns where it starts. */
    private float chip(Canvas c, String text, float right, float y, Spin which, boolean fits) {
        float size = 0.37F, wide = c.width(text) * size + 4, high = 7.4F, top = y + (Rows.ROW - high) / 2;
        boolean lit = c.lit(c.spot(right - wide, y + 0.5F, wide, Rows.ROW - 1, () -> spin(which)));
        c.box(right - wide, top, wide, high, high / 2, lit ? Canvas.GRAY : Canvas.isDark() ? 0x24FFFFFF : 0x12000000);
        int color = !fits || spin == which ? Canvas.RED : Canvas.INK;
        c.text(text, right - wide + 2, top + high / 2 - 3.5F * size, size, color);
        // It can't end before it starts.
        if (!fits) c.rect(right - wide + 2, top + high / 2 - 0.05F, wide - 4, 0.3F, Canvas.RED);
        return right - wide;
    }

    // ---------------------------------------------------------------- the notes

    private void notes(Rows r) {
        Canvas c = r.c;
        if (!notes.text.equals(broken)) lay(c);
        float high = Math.max(4, lines.size() + 0.5F) * LINE + 5, x = Rows.LEFT + 3.6F;
        r.tall(high);
        c.spot(Rows.LEFT, r.y, Rows.WIDE, high, () -> write(notes));
        float y = r.y + 3;
        if (notes.text.isEmpty() && !notes.focused) c.text(Canvas.say("notes"), x, y, NOTES, Canvas.SOFT);
        boolean on = notes.focused, blink = on && !notes.all() && Util.getMeasuringTimeMs() / 500 % 2 == 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            float top = y + i * LINE;
            if (on && notes.all()) c.rect(x, top - 0.8F, c.width(line) * NOTES, LINE, Canvas.RED & 0xFFFFFF | 0x59000000);
            c.text(line, x, top, NOTES, Canvas.INK);
            int in = notes.caret() - starts.get(i);
            boolean last = i == lines.size() - 1;
            if (blink && in >= 0 && (last || notes.caret() < starts.get(i + 1))) c.rect(x + c.width(line.substring(0, Math.min(in, line.length()))) * NOTES, top - 0.6F, 0.5F, 3.8F, Canvas.RED);
        }
        r.end();
    }

    private void lay(Canvas c) {
        String text = broken = notes.text;
        lines.clear();
        starts.clear();
        float space = (Rows.WIDE - 7.5F) / NOTES;
        int from = 0;
        while (from < text.length()) {
            int to = from, gap = -1;
            while (to < text.length() && c.width(text.substring(from, to + 1)) <= space) if (text.charAt(to++) == ' ') gap = to;
            // Between words if there's one that ends there, and otherwise in the middle of one.
            if (to < text.length() && gap > from) to = gap;
            to = Math.max(to, from + 1);
            lines.add(text.substring(from, to));
            starts.add(from);
            from = to;
        }
        if (lines.isEmpty()) {
            lines.add("");
            starts.add(0);
        }
    }
}
