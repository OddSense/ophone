package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** The Calendar app: a year, a month in it, a day in that, and an event on it, each one step deeper. What it shows is kept in {@link Calendar}. */
final class CalendarPage extends Page {
    private enum Place { YEAR, MONTH, DAY, EVENT }

    private static final int HOLD = 480;

    /** What a finger is moving. */
    private enum Moves { NOTHING, MONTHS, DAYS, WEEKS, LIST, YEARS }

    private static final float BUTTON = Pieces.BUTTON, ROW = 12.4F, HEAD = 9.4F, TODAY = Canvas.BOTTOM - 11;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM"), WEEKDAY = DateTimeFormatter.ofPattern("EEEE, MMMM d"), FULL = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy"), SHORT = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");

    private final Calendar calendar;
    private final CalendarMonth months;
    private final CalendarDay days;
    private final CalendarYear years = new CalendarYear();
    private final EventTray editor;
    private final Slide slide = new Slide();
    private Place place = Place.MONTH, before = Place.MONTH, under = Place.MONTH;
    /** The day that's chosen. */
    private LocalDate day = LocalDate.now();
    private Calendar.@Nullable One shown;
    private boolean menu, deletes;
    private final Bloom bloom = new Bloom(), grows = new Bloom();
    private long drawn;

    /** Looking for events. */
    private final Tray finder = new Tray();
    private final Field words = new Field(40);
    private final Scroll found = new Scroll();
    private List<Calendar.One> all = List.of();
    private @Nullable String looked;

    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private Moves moves = Moves.NOTHING;
    private boolean down, went;
    private double rest;
    private long turned, since;

    CalendarPage(Phone phone) {
        super(phone, App.CALENDAR);
        calendar = phone.calendar;
        months = new CalendarMonth(calendar);
        days = new CalendarDay(phone);
        editor = new EventTray(calendar, this::kept);
        words.accent = Canvas.RED;
    }

    @Override
    void start(String how) {
        if (how.equals("new")) add();
    }

    // ---------------------------------------------------------------- getting around

    private void go(Place to) {
        if (to == place) return;
        before = place;
        slide.go(to.ordinal() > place.ordinal());
        place = to;
        menu = deletes = false;
        scroll.at = 0;
    }

    private void choose(LocalDate to) {
        if (!to.equals(day)) scroll.at = 0;
        day = to;
        months.to(YearMonth.from(to));
    }

    private void open(LocalDate to) {
        choose(to);
        days.open(to);
        go(Place.DAY);
    }

    /** One event, from wherever somebody is. */
    void show(Calendar.One one) {
        editor.rest();
        finder.gone();
        words.focused = false;
        if (place != Place.EVENT) under = place == Place.YEAR ? Place.MONTH : place;
        choose(one.day());
        days.open(day);
        shown = one;
        go(Place.EVENT);
    }

    private void kept(Calendar.One one) {
        choose(one.day());
        days.open(day);
        if (place == Place.EVENT) shown = one;
        if (place == Place.YEAR) go(Place.MONTH);
    }

    private void today() {
        LocalDate now = LocalDate.now();
        if (place == Place.DAY) {
            if (!day.equals(now)) days.pager.turn(now.isAfter(day) ? 1 : -1);
            days.open(now);
        }
        choose(now);
        years.to(now.getYear());
    }

    private void add() {
        LocalDateTime next = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1);
        editor.add(place == Place.YEAR ? next : day.atTime(day.equals(LocalDate.now()) && next.toLocalDate().isAfter(day) ? LocalTime.of(23, 0) : next.toLocalTime()));
    }

    private void find() {
        finder.open();
        words.set("", false);
        words.focused = true;
        looked = null;
        found.at = 0;
    }

    @Override
    boolean back() {
        if (editor.back()) return true;
        if (finder.isOpen()) {
            words.focused = false;
            finder.close();
        } else if (menu || deletes) menu = deletes = false;
        else switch (place) {
            case EVENT -> go(under);
            case DAY -> go(Place.MONTH);
            case MONTH -> up();
            // Out of the app, as there's nothing above it.
            case YEAR -> {
                return false;
            }
        }
        return true;
    }

    private void up() {
        years.to(months.month.getYear());
        go(Place.YEAR);
    }

    @Override
    void closed() {
        editor.rest();
        finder.gone();
        words.focused = false;
        menu = deletes = down = false;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        if (editor.shows()) return editor.touches(at);
        return !finder.shows() && !menu && !deletes && !slide.moves() && place != Place.EVENT && at.y >= Head.UNDER;
    }

    @Override
    void down(Vector2f at) {
        if (editor.shows()) {
            editor.down(at);
            return;
        }
        down = true;
        went = false;
        moves = Moves.NOTHING;
        since = Util.getMeasuringTimeMs();
        start.set(at);
        last.set(at);
    }

    @Override
    void drag(Vector2f at) {
        if (editor.shows()) editor.drag(at);
        if (!down) return;
        if (!went && at.distance(start) > 2.5F) {
            went = true;
            boolean across = Math.abs(at.x - start.x) > Math.abs(at.y - start.y);
            moves = switch (place) {
                case YEAR -> Moves.YEARS;
                case MONTH -> start.y < months.end() ? Moves.MONTHS : Moves.LIST;
                case DAY -> days.strip(start) ? across ? Moves.WEEKS : Moves.NOTHING : across ? Moves.DAYS : Moves.LIST;
                case EVENT -> Moves.NOTHING;
            };
            if (moves == Moves.MONTHS) months.pager.grab(last.y);
            if (moves == Moves.DAYS) days.pager.grab(last.x);
            if (moves == Moves.WEEKS) days.weeks.grab(last.x);
        }
        switch (moves) {
            case MONTHS -> months.pager.drag(at.y);
            case DAYS -> days.pager.drag(at.x);
            case WEEKS -> days.weeks.drag(at.x);
            case YEARS -> years.slide(last.y - at.y);
            case LIST -> list().by(last.y - at.y);
            case NOTHING -> {
            }
        }
        last.set(at);
    }

    /** Held still on a free hour, a new event starts there. */
    private void hold() {
        if (!down || went || place != Place.DAY || Util.getMeasuringTimeMs() - since < HOLD) return;
        LocalTime hour = days.hour(start);
        if (hour == null || days.one(start) != null) return;
        down = false;
        editor.add(day.atTime(hour));
    }

    private Scroll list() {
        return place == Place.DAY ? days.scroll : scroll;
    }

    @Override
    void up(Vector2f at) {
        if (editor.shows()) editor.up(at);
        if (!down) return;
        down = false;
        switch (moves) {
            case MONTHS -> month(months.pager.let());
            case DAYS -> day(days.pager.let());
            case WEEKS -> day(7 * days.weeks.let());
            default -> {
            }
        }
        if (!went) tap(at);
        moves = Moves.NOTHING;
    }

    /** Another month, where the first day is chosen, or today. */
    private void month(int by) {
        if (by == 0) return;
        months.month = months.month.plusMonths(by);
        LocalDate now = LocalDate.now();
        day = YearMonth.from(now).equals(months.month) ? now : months.month.atDay(1);
        scroll.at = 0;
    }

    private void day(int by) {
        if (by == 0) return;
        day = day.plusDays(by);
        months.month = YearMonth.from(day);
    }

    private void tap(Vector2f at) {
        switch (place) {
            case YEAR -> {
                YearMonth month = years.at(at);
                if (month == null) return;
                months.month = month;
                month(0);
                LocalDate now = LocalDate.now();
                day = YearMonth.from(now).equals(month) ? now : month.atDay(1);
                go(Place.MONTH);
            }
            case MONTH -> {
                LocalDate to = months.at(at);
                if (to == null) return;
                if (calendar.names() || to.equals(day)) open(to);
                else choose(to);
            }
            case DAY -> {
                if (days.strip(at)) {
                    choose(days.day(at, day));
                    return;
                }
                Calendar.One one = days.one(at);
                if (one != null) show(one);
            }
            case EVENT -> {
            }
        }
    }

    @Override
    void wheel(Vector2f at, double by) {
        if (editor.shows()) {
            if (!editor.wheel(at, by)) editor.slide((float) by * 14);
        } else if (place == Place.MONTH && !finder.shows() && !menu && at.y < (calendar.names() ? Canvas.BOTTOM : months.end())) turn(by);
        else slide((float) by * 14);
    }

    @Override
    void across(Vector2f at, double right) {
        if (editor.shows() || finder.shows() || menu || slide.moves() || place != Place.DAY && place != Place.MONTH) return;
        turn(right);
    }

    /** One further for each notch, and only one for one push on a trackpad. */
    private void turn(double by) {
        long now = Util.getMeasuringTimeMs();
        if (now - turned > 400) rest = 0;
        rest += by;
        if (Math.abs(rest) < 0.9 || now - turned < 160) return;
        turned = now;
        int one = rest > 0 ? 1 : -1;
        rest = 0;
        if (place == Place.MONTH) {
            month(one);
            months.pager.turn(one);
        } else {
            day(one);
            days.pager.turn(one);
        }
    }

    @Override
    void slide(float by) {
        if (editor.shows()) editor.slide(by);
        else if (finder.shows()) found.by(by);
        else if (place == Place.YEAR) years.slide(by);
        else list().by(by);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float by) {
        if (editor.shows()) return editor.sheet(from, by);
        return finder.sheet(from, by, from.y > Tray.LIST + 10 && found.at > 0);
    }

    // ---------------------------------------------------------------- the keys

    @Override
    boolean typing() {
        return editor.typing() || finder.isOpen() && words.focused;
    }

    @Override
    void type(String text) {
        if (editor.typing()) editor.type(text);
        else words.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (editor.typing()) return editor.key(input);
        if (!typing()) return false;
        if (input.isEnter()) words.focused = false;
        else words.key(input);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long time = Util.getMeasuringTimeMs();
        float seconds = Math.min((time - drawn) / 1000F, 0.1F);
        drawn = time;
        c.accent = Canvas.RED;
        hold();
        LocalDateTime now = LocalDateTime.now();
        Place at = place, was = before;
        slide.draw(c, () -> place(c, was, now, seconds), () -> place(c, at, now, seconds));
        editor.draw(c, seconds);
        finder(c, now, seconds);
    }

    private void place(Canvas c, Place which, LocalDateTime now, float seconds) {
        c.back();
        switch (which) {
            case YEAR -> year(c, now.toLocalDate());
            case MONTH -> month(c, now, seconds);
            case DAY -> day(c, now, seconds);
            case EVENT -> event(c, now);
        }
    }

    /** The way back, with the name of where it goes. */
    private static void back(Canvas c, String to, Runnable action) {
        float size = 0.43F, wide = c.boldWidth(to) * size + 11.4F, x = Canvas.X + 3.3F, y = Pieces.LINE - BUTTON / 2;
        boolean lit = c.lit(c.spot(x - 1, y - 1, wide + 2, BUTTON + 2, action));
        c.glass(x, y, wide, BUTTON, BUTTON / 2, Canvas.bar(lit));
        c.mark(Canvas.Mark.BACK, x + 2, Pieces.LINE - 2.5F, 5, Canvas.INK);
        c.bold(to, x + 7.6F, Pieces.LINE - 3.5F * size + 0.1F, size, Canvas.INK);
    }

    /** Two or three symbols on one piece of glass at the top right. */
    private void tools(Canvas c, boolean more) {
        int count = more ? 3 : 2;
        float each = 9.6F, wide = count * each + 0.8F, x = Canvas.RIGHT - 3.3F - wide, y = Pieces.LINE - BUTTON / 2;
        c.glass(x, y, wide, BUTTON, BUTTON / 2, Canvas.bar(false));
        x += 0.4F;
        if (more) {
            tool(c, calendar.names() ? Canvas.Mark.CALENDAR : Canvas.Mark.LIST, x, () -> menu = true);
            x += each;
        }
        tool(c, Canvas.Mark.SEARCH, x, this::find);
        tool(c, Canvas.Mark.PLUS, x + each, this::add);
    }

    private static void tool(Canvas c, Canvas.Mark mark, float x, Runnable action) {
        float each = 9.6F, y = Pieces.LINE - BUTTON / 2;
        if (c.lit(c.spot(x, y - 1, each, BUTTON + 2, action))) c.box(x, y + 0.4F, each, BUTTON - 0.8F, BUTTON / 2 - 0.4F, Canvas.isDark() ? 0x24FFFFFF : 0x12000000);
        c.mark(mark, x + each / 2 - 2.6F, Pieces.LINE - 2.6F, 5.2F, Canvas.INK);
    }

    private void now(Canvas c) {
        c.spot(Canvas.X, TODAY - BUTTON / 2 - 2, 4, BUTTON + 4, () -> {
        });
        Pieces.word(c, Canvas.say("today"), Canvas.X + 3.3F, TODAY, Canvas.INK, this::today);
    }

    private void year(Canvas c, LocalDate today) {
        years.draw(c, today, calendar);
        Head.over(c, Canvas.Y, Canvas.BACK);
        tools(c, false);
        now(c);
    }

    // ---------------------------------------------------------------- a month

    private void month(Canvas c, LocalDateTime now, float seconds) {
        LocalDate today = now.toLocalDate();
        // The one that most of can be seen names the page.
        YearMonth month = months.month.plusMonths(Math.round(months.pager.part()));
        String title = MONTH.format(month);
        float size = Math.min(0.8F, (Canvas.WIDTH - 8) / c.boldWidth(title));
        c.bold(title, Canvas.X + 4, Head.TITLE + (0.8F - size) * 3.5F, size, month.equals(YearMonth.from(today)) ? Canvas.RED : Canvas.INK);
        months.draw(c, day, today, seconds);
        if (!calendar.names()) agenda(c, today);
        back(c, String.valueOf(month.getYear()), this::up);
        tools(c, true);
        now(c);
        if (bloom.go(menu)) Pieces.menu(c, bloom, Bloom.Plate.disc(Canvas.RIGHT - 27.3F, Pieces.LINE, BUTTON), List.of(
            new Pieces.Choice(Canvas.Mark.LIST, Canvas.say("calendar.list"), !calendar.names(), () -> calendar.names(false)),
            new Pieces.Choice(Canvas.Mark.CALENDAR, Canvas.say("calendar.names"), calendar.names(), () -> calendar.names(true)),
            new Pieces.Choice(Canvas.Mark.MOON, Canvas.say("minecraft_days"), calendar.world(), () -> calendar.world(!calendar.world()))), Canvas.RIGHT - 52, Pieces.LINE + 6.5F, 48, () -> menu = false);
    }

    /** What's on the day that's chosen. */
    private void agenda(Canvas c, LocalDate today) {
        float from = months.end();
        c.rect(Canvas.X, from, Canvas.WIDTH, Canvas.BOTTOM - from, Canvas.BACK);
        c.rect(Canvas.X, from, Canvas.WIDTH, 0.25F, Canvas.LINE);
        List<Calendar.One> on = calendar.on(day);
        c.clip(from + 0.3F, Canvas.BOTTOM);
        float y = from - scroll.at;
        LocalDate that = day;
        boolean lit = c.lit(c.spot(Canvas.X, y + 0.5F, Canvas.WIDTH, HEAD - 1, () -> open(that)));
        c.bold(WEEKDAY.format(day), Canvas.X + 4, y + 3.2F, 0.43F, day.equals(today) ? Canvas.RED : Canvas.INK);
        c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - 8, y + 2.9F, 4, lit ? Canvas.INK : Canvas.FAINT);
        y += HEAD;
        for (Calendar.One one : on) y = row(c, one, day, y, "", () -> show(one));
        scroll.fit(y + scroll.at - from + 16, Canvas.BOTTOM - from);
        c.clip();
        if (on.isEmpty()) c.centered(Canvas.say("no_events"), Canvas.MIDDLE, Math.min(from + 24, Canvas.BOTTOM - 22), 0.5F, Canvas.SOFT);
        c.clip(from, Canvas.BOTTOM);
        Head.below(c, Canvas.BOTTOM - 16, Canvas.BACK);
        c.clip();
    }

    /** An event in a list: its color, its name, and when it is. Returns where the next one goes. */
    private static float row(Canvas c, Calendar.One one, LocalDate on, float y, String under, Runnable action) {
        if (y > Canvas.BOTTOM) return y + ROW;
        c.row(Canvas.X, y, Canvas.WIDTH, ROW, action);
        Calendar.Event event = one.event();
        c.rect(Canvas.X + 4, y, Canvas.WIDTH - 4, 0.22F, Canvas.LINE);
        c.box(Canvas.X + 4, y + 2, 0.9F, ROW - 3.8F, 0.45F, event.ink());
        boolean whole = one.fills(on);
        String from = whole ? Canvas.say("all_day") : Canvas.HOUR.format(one.start()), to = whole ? "" : Canvas.HOUR.format(one.end());
        float size = 0.37F, right = Canvas.RIGHT - 4, wide = Math.max(c.width(from), c.width(to)) * size, room = right - wide - 3 - (Canvas.X + 7.4F);
        String more = under.isEmpty() ? event.notes : under;
        float line = more.isEmpty() ? y + ROW / 2 - 1.5F : y + 2.6F;
        c.tight(event.name(), Canvas.X + 7.4F, line, 0.43F, room, Canvas.INK);
        if (!more.isEmpty()) c.text(c.fit(more, 0.36F, room), Canvas.X + 7.4F, y + 7.2F, 0.36F, Canvas.SOFT);
        c.right(from, right, whole ? y + ROW / 2 - 1.3F : y + 2.6F, size, Canvas.INK);
        if (!whole) c.right(to, right, y + 7.2F, size, Canvas.SOFT);
        return y + ROW;
    }

    // ---------------------------------------------------------------- a day

    private void day(Canvas c, LocalDateTime now, float seconds) {
        days.draw(c, day, now, seconds);
        back(c, MONTH.format(day), () -> go(Place.MONTH));
        tools(c, false);
        now(c);
    }

    // ---------------------------------------------------------------- an event

    private void event(Canvas c, LocalDateTime now) {
        Calendar.One one = shown;
        if (one == null) return;
        c.back(Canvas.GROUND);
        Calendar.Event event = one.event();
        c.clip(Head.UNDER, Canvas.BOTTOM);
        float y = Head.TITLE - scroll.at, x = Canvas.X + 4;
        c.box(x, y + 0.2F, 1.1F, 6, 0.55F, event.ink());
        for (var line : wrapped(event.name())) {
            c.text(line, x + 3.2F, y + 0.8F, 0.62F, Canvas.INK);
            y += 6.4F;
        }
        y += 2.2F;
        for (String line : when(one)) {
            c.text(c.fit(line, 0.4F, Canvas.WIDTH - 8), x, y, 0.4F, Canvas.INK);
            y += 5;
        }
        if (event.repeat != Calendar.Repeat.NEVER) {
            c.text(Canvas.say("repeats", event.repeat.title()), x, y, 0.4F, Canvas.SOFT);
            y += 5;
        }
        y += 2.4F;
        Rows r = new Rows(c, y);
        if (!event.all) hours(r, one);
        r.card(1).fact(Canvas.say("alert"), Calendar.alert(event.alert, event.all)).end();
        if (!event.notes.isEmpty()) {
            var lines = c.wrap(event.notes, 0.4F, Rows.WIDE - 7.2F);
            r.tall(lines.size() * 4.6F + 11);
            c.text(Canvas.say("notes"), Rows.LEFT + 3.6F, r.y + 3, 0.36F, Canvas.SOFT);
            for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), Rows.LEFT + 3.6F, r.y + 8 + i * 4.6F, 0.4F, Canvas.INK);
            r.end();
        }
        float at = r.y;
        r.card(1);
        if (c.lit(c.spot(Rows.LEFT, at, Rows.WIDE, Rows.ROW, () -> delete(one)))) c.box(Rows.LEFT, at, Rows.WIDE, Rows.ROW, Rows.ROUND, Canvas.GRAY);
        c.centered(Canvas.say("delete_event"), Canvas.MIDDLE, at + Rows.ROW / 2 - 1.4F, 0.42F, Canvas.RED);
        r.end();
        scroll.fit(r.y + scroll.at - Canvas.TOP + 6, Canvas.BOTTOM - Canvas.TOP);
        c.clip();
        Head.over(c, event.name(), scroll.at + 3, Canvas.GROUND);
        c.titleButton(Canvas.Mark.BACK, false, () -> go(under));
        String edit = Canvas.say("edit");
        Pieces.word(c, edit, Canvas.RIGHT - 3.3F - Pieces.wide(c, edit), Pieces.LINE, Canvas.INK, () -> editor.edit(one));
        if (grows.go(deletes)) Pieces.menu(c, grows, new Bloom.Plate(Canvas.MIDDLE - 14, at + Rows.ROW / 2 - BUTTON / 2, 28, BUTTON, BUTTON / 2), List.of(
            new Pieces.Choice(null, Canvas.say("only_this_event"), false, Canvas.RED, () -> deleted(() -> calendar.skip(one))),
            new Pieces.Choice(null, Canvas.say("all_future_events"), false, Canvas.RED, () -> deleted(() -> calendar.end(one)))), Canvas.MIDDLE - 23, Math.min(at - 28, Canvas.END - 30), 46, () -> deletes = false);
    }

    private static List<net.minecraft.text.OrderedText> wrapped(String name) {
        var lines = Letters.SEMIBOLD.wrap(name, (Canvas.WIDTH - 11.5F) / 0.62F);
        return lines.size() > 3 ? lines.subList(0, 3) : lines;
    }

    private void delete(Calendar.One one) {
        if (one.event().repeat != Calendar.Repeat.NEVER) deletes = true;
        else deleted(() -> calendar.remove(one.event()));
    }

    private void deleted(Runnable how) {
        how.run();
        go(under);
    }

    /** "Tuesday, Dec 29, 2026" and "3:00 PM to 4:00 PM", or from one day to another. */
    private static List<String> when(Calendar.One one) {
        LocalDateTime from = one.start(), to = one.end();
        boolean same = one.last().equals(one.day());
        if (one.event().all) return same ? List.of(FULL.format(from)) : List.of(Canvas.say("from_time", SHORT.format(from)), Canvas.say("to_time", SHORT.format(to)));
        if (same) return List.of(FULL.format(from), Canvas.say("from_to", Canvas.HOUR.format(from), Canvas.HOUR.format(to)));
        return List.of(Canvas.say("from_time", Canvas.say("at_time", SHORT.format(from), Canvas.HOUR.format(from))), Canvas.say("to_time", Canvas.say("at_time", SHORT.format(to), Canvas.HOUR.format(to))));
    }

    /** The hours around it, with everything else on that day in them. */
    private void hours(Rows r, Calendar.One one) {
        Canvas c = r.c;
        float hour = 9, high = 4 * hour + 3, y = r.y, left = Rows.LEFT + 12;
        int first = Math.clamp(one.start().getHour() - (one.start().getMinute() == 0 ? 1 : 0), 0, 20);
        r.tall(high);
        for (int i = 0; i <= 4; i++) {
            float line = y + 1.5F + i * hour;
            if (i > 0 && i < 4) {
                c.right(CalendarDay.CLOCK.format(LocalTime.of((first + i) % 24, 0)), left - 1.6F, line - 1, 0.29F, Canvas.SOFT);
                c.rect(left, line - 0.12F, Rows.RIGHT - left, 0.24F, Canvas.LINE);
            }
        }
        LocalDateTime zero = one.day().atTime(first, 0);
        float from = ChronoUnit.MINUTES.between(zero, one.start()) / 60F, to = Math.min(4, ChronoUnit.MINUTES.between(zero, one.end()) / 60F);
        float top = y + 1.5F + from * hour, end = Math.max(top + 5.4F, y + 1.5F + to * hour);
        CalendarDay.block(c, one, left + 0.4F, top + 0.2F, Rows.RIGHT - 2 - left, Math.min(end, y + high - 1) - top - 0.4F, one.event().name(), Canvas.HOUR.format(one.start()));
        r.end();
    }

    // ---------------------------------------------------------------- looking for one

    private void finder(Canvas c, LocalDateTime now, float seconds) {
        if (!finder.shows()) return;
        LocalDate today = now.toLocalDate();
        if (!words.text.equals(looked)) {
            looked = words.text;
            all = words.text.isBlank() ? List.of() : calendar.search(words.text, today);
            found.at = 0;
        }
        finder.draw(c, seconds, () -> {
            float from = Tray.LIST + 11, y = from - found.at, first = y;
            c.clip(from, Canvas.BOTTOM);
            for (Calendar.One one : all) y = row(c, one, one.day(), y, SHORT.format(one.day()), () -> show(one));
            found.fit(y - first + Pose.HOME + 2, Canvas.BOTTOM - from);
            c.clip();
            if (all.isEmpty() && !words.text.isBlank()) c.lines(Canvas.say("no_results"), 82, 0.55F, Canvas.SOFT);
            finder.bar(c, Canvas.say("search"), Canvas.Mark.CROSS, () -> {
                words.focused = false;
                finder.close();
            }, false, 0, null);
            c.rect(Canvas.X, Tray.LIST - 0.1F, Canvas.WIDTH, 11, Canvas.GROUND);
            float x = Canvas.X + 4, wide = Canvas.WIDTH - 8;
            c.spot(x, Tray.LIST - 0.5F, wide, 9.5F, () -> words.focused = true);
            c.box(x, Tray.LIST - 0.5F, wide, 9.5F, 4.75F, Canvas.FILL);
            c.mark(Canvas.Mark.SEARCH, x + 3, Tray.LIST + 1.7F, 5, Canvas.SOFT);
            words.draw(c, x + 6, Tray.LIST - 0.5F, wide - 8, 9.5F, Canvas.say("event_title"), 0);
        });
    }
}
