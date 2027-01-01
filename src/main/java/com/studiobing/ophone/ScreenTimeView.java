package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/** Screen Time in Settings: how long everything was used, and pages of its own for its limits. The settings only pass on what the finger does. */
final class ScreenTimeView {
    private enum Part { MAIN, ACTIVITY, APP, DOWNTIME, LIMITS, CHOOSE, LIMIT, ALWAYS }

    /** Which of the two times is open below its row. */
    private enum Room { NONE, FROM, TO }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMMM d"), SHORT = DateTimeFormatter.ofPattern("MMM d");
    private static final int SHOWN = 6;
    private static final float CHART = 33, WHEELS = Wheels.HIGH + 2;
    private final Phone phone;
    private final ScreenTime screen;
    private final Consumer<Ask> ask;
    private final Deque<Part> way = new ArrayDeque<>(List.of(Part.MAIN));
    private final Map<Part, Page.Scroll> scrolls = new EnumMap<>(Part.class);
    private final Slide slide = new Slide();
    private Part before = Part.MAIN;
    private final Keypad keypad = new Keypad();
    /** Hours and minutes of a limit, and a time of the day. */
    private final Wheels span = new Wheels(), clock = new Wheels();
    private final Wheels.Column spanHours, spanMinutes, hours, minutes, half;
    private long drawn = Util.getMeasuringTimeMs();
    /** Whether the passcode has been said since somebody came here. */
    private boolean opened;

    /** What's looked at: a day, or the week that it's in, of everything or of one app. */
    private LocalDate day;
    private boolean week = true, kinds, all;
    private App shown = App.SETTINGS;
    /** The limit that's being made or changed, and the kinds whose apps show in the list. */
    private ScreenTime.Limit wanted = new ScreenTime.Limit();
    private final Set<App.Group> wide = EnumSet.noneOf(App.Group.class);
    private Room room = Room.NONE;
    private float froms, tos;

    ScreenTimeView(Phone phone, Consumer<Ask> ask) {
        this.phone = phone;
        this.ask = ask;
        screen = phone.screen;
        day = screen.date();
        for (Part part : Part.values()) scrolls.put(part, new Page.Scroll());
        spanHours = span.add(24, true, 1.05F, String::valueOf, Canvas.say("wheel.hours"));
        spanMinutes = span.add(60, true, 1.05F, String::valueOf, Canvas.say("wheel.minutes"));
        hours = Canvas.HALVES ? clock.add(12, true, 1, i -> String.valueOf(i == 0 ? 12 : i), "") : clock.add(24, true, 1, Clock::two, "");
        minutes = clock.add(60, true, 1, Clock::two, "");
        half = Canvas.HALVES ? clock.add(2, false, 1, i -> LocalTime.of(i * 12, 0).format(DateTimeFormatter.ofPattern("a")), "") : null;
    }

    // ---------------------------------------------------------------- getting around

    private Part part() {
        return way.peek();
    }

    /** Its first page. */
    void start() {
        way.clear();
        way.push(Part.MAIN);
        slide.stop();
        scrolls.get(Part.MAIN).at = 0;
        closed();
    }

    /** Nobody looks at it anymore, so the next one has to know the passcode again. */
    void closed() {
        keypad.gone();
        opened = false;
    }

    private void go(Part to) {
        before = part();
        way.push(to);
        scrolls.get(to).at = 0;
        room = Room.NONE;
        froms = tos = 0;
        slide.go(true);
    }

    /** Back to the last page that's something else. */
    private void leave(Part... out) {
        before = part();
        while (List.of(out).contains(part())) way.pop();
        slide.go(false);
    }

    boolean back() {
        if (keypad.close()) return true;
        if (way.size() < 2) return false;
        before = way.pop();
        slide.go(false);
        return true;
    }

    /** Does something that only somebody with the passcode may. */
    private void may(Runnable what) {
        if (!screen.coded() || opened) {
            what.run();
            return;
        }
        keypad.open(Canvas.say("screentime.enter"), screen.forgotten() ? Canvas.say("screentime.off_tomorrow") : "", () -> {
            screen.forget();
            keypad.hint(Canvas.say("screentime.off_tomorrow"));
        }, digits -> {
            if (!screen.opens(digits)) return false;
            opened = true;
            what.run();
            return true;
        });
    }

    private void code() {
        keypad.open(Canvas.say("screentime.new"), "", null, first -> {
            keypad.open(Canvas.say("screentime.again"), "", null, second -> {
                if (!second.equals(first)) {
                    keypad.hint(Canvas.say("screentime.no_match"));
                    return false;
                }
                screen.code(first);
                opened = true;
                return true;
            });
            return true;
        });
    }

    // ---------------------------------------------------------------- the finger and the keys

    private @Nullable Wheels wheels(Vector2f at) {
        if (keypad.isOpen() || slide.moves() || at.y < Canvas.LIST) return null;
        return span.has(at) ? span : clock.has(at) ? clock : null;
    }

    boolean touches(Vector2f at) {
        return wheels(at) != null;
    }

    void down(Vector2f at) {
        Wheels one = wheels(at);
        if (one != null) one.down(at);
    }

    void drag(Vector2f at) {
        span.drag(at);
        clock.drag(at);
    }

    void up(Vector2f at) {
        span.up(at);
        clock.up(at);
    }

    void wheel(Vector2f at, double down) {
        Wheels one = wheels(at);
        if (one != null) one.wheel(at, down);
        else slide((float) down * 14);
    }

    void slide(float by) {
        if (!keypad.isOpen()) scrolls.get(part()).by(by);
    }

    boolean typing() {
        return keypad.isOpen();
    }

    void type(String text) {
        keypad.type(text);
    }

    boolean key(KeyInput input) {
        return keypad.key(input);
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c) {
        long time = Util.getMeasuringTimeMs();
        float seconds = Math.min(0.1F, (time - drawn) / 1000F);
        drawn = time;
        froms = Phone.toward(froms, room == Room.FROM ? 1 : 0, seconds * 14);
        tos = Phone.toward(tos, room == Room.TO ? 1 : 0, seconds * 14);
        take();
        span.gone();
        clock.gone();
        Part now = part(), was = before;
        slide.draw(c, () -> draw(c, was, seconds), () -> draw(c, now, seconds));
        keypad.draw(c, seconds);
    }

    private void draw(Canvas c, Part part, float seconds) {
        c.grouped();
        Page.Scroll scroll = scrolls.get(part);
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        float start = Canvas.LIST + 3 - scroll.at;
        Rows r = new Rows(c, start);
        switch (part) {
            case MAIN -> main(r);
            case ACTIVITY -> activity(r);
            case APP -> app(r);
            case DOWNTIME -> downtime(r, seconds);
            case LIMITS -> limits(r);
            case CHOOSE -> choose(r);
            case LIMIT -> limit(r, seconds);
            case ALWAYS -> always(r);
        }
        scroll.fit(r.y - start + 8, Canvas.BOTTOM - Canvas.LIST - 3);
        c.clip();
        c.title(switch (part) {
            case MAIN -> Canvas.say("settings.screen_time");
            case ACTIVITY -> Canvas.say("screentime.activity");
            case APP -> shown.title();
            case DOWNTIME -> Canvas.say("downtime");
            case LIMITS -> Canvas.say("screentime.limits");
            case CHOOSE -> Canvas.say("screentime.choose");
            case LIMIT -> Canvas.say("time_limit");
            case ALWAYS -> Canvas.say("screentime.always");
        }, phone::back);
        if (part == Part.CHOOSE) Pieces.yes(c, Canvas.RIGHT - 8, Canvas.TOP + 5.6F, !wanted.empty(), Canvas.BLUE, () -> {
            if (way.contains(Part.LIMIT)) leave(Part.CHOOSE);
            else edit(wanted);
        });
        if (part == Part.LIMIT) Pieces.yes(c, Canvas.RIGHT - 8, Canvas.TOP + 5.6F, !wanted.empty() && wanted.days != 0, Canvas.BLUE, () -> {
            screen.set(wanted);
            leave(Part.LIMIT, Part.CHOOSE);
        });
    }

    // ---------------------------------------------------------------- its first page

    private void main(Rows r) {
        Canvas c = r.c;
        if (!screen.on()) {
            r.tall(44);
            c.mark(Canvas.Mark.HOURGLASS, Canvas.MIDDLE - 7, r.y + 6, 14, Canvas.PURPLE);
            float y = r.y + 25;
            for (var line : c.wrap(Canvas.say("screentime.about"), 0.4F, Rows.WIDE - 10)) {
                c.centered(line, Canvas.MIDDLE, y, 0.4F, Canvas.SOFT);
                y += 4.6F;
            }
            r.end();
            r.card(1).act(Canvas.say("screentime.turn_on"), Canvas.BLUE, () -> screen.on(true)).end();
            return;
        }
        LocalDate first = Calendar.week(screen.date());
        Integer more = screen.change(first);
        float high = 23 + CHART + room(more);
        r.tall(high + Rows.ROW);
        c.text(Canvas.say("screentime.average"), Rows.LEFT + 3.6F, r.y + 3.4F, 0.37F, Canvas.SOFT);
        c.bold(ScreenTime.length(screen.average(first)), Rows.LEFT + 3.6F, r.y + 8.4F, 0.86F, Canvas.INK);
        change(c, more, r.y + 17.6F);
        Bars.times(c, Bars.Data.of(7, i -> screen.time(first.plusDays(i), app -> true), Canvas.BLUE), Rows.LEFT + 3.6F, r.y + 20.5F + room(more), Rows.WIDE - 5, CHART, names(), screen.average(first), i -> activity(first.plusDays(i), false));
        r.y += high;
        c.rect(Rows.LEFT + 3.6F, r.y - 0.12F, Rows.WIDE - 3.6F, 0.24F, Canvas.LINE);
        r.more(null, 0, Canvas.say("screentime.see_all"), "", () -> activity(screen.date(), true)).end();

        String down = screen.down() != null ? Canvas.say("on") : screen.scheduled() ? Canvas.HOUR.format(LocalTime.MIN.plusMinutes(screen.from())) : Canvas.say("off");
        long count = screen.limits().stream().filter(one -> one.on).count();
        r.card(3).more(Canvas.Mark.MOON, 0xFF5E5CE6, Canvas.say("downtime"), down, () -> may(() -> go(Part.DOWNTIME)))
            .more(Canvas.Mark.HOURGLASS, 0xFFFF9500, Canvas.say("screentime.limits"), count == 0 ? "" : String.valueOf(count), () -> may(() -> go(Part.LIMITS)))
            .more(Canvas.Mark.CHECK, 0xFF34C759, Canvas.say("screentime.always"), "", () -> may(() -> go(Part.ALWAYS))).end();
        if (screen.coded()) r.card(2).act(Canvas.say("screentime.change_code"), Canvas.BLUE, () -> may(this::code))
            .act(Canvas.say("screentime.no_code"), Canvas.BLUE, () -> may(() -> screen.code(null))).end();
        else r.card(1).act(Canvas.say("screentime.lock"), Canvas.BLUE, this::code).end();
        r.card(1).act(Canvas.say("screentime.turn_off"), Canvas.RED, () -> may(() -> ask.accept(Ask.sure(Canvas.say("screentime.sure"), Canvas.say("screentime.sure_info"), Canvas.say("screentime.off"), () -> screen.on(false))))).end();
    }

    /** What that needs below the number. */
    private static float room(@Nullable Integer percent) {
        return percent == null ? 0 : 3.6F;
    }

    /** By how much it's more or less than in the week before. */
    private static void change(Canvas c, @Nullable Integer percent, float middle) {
        if (percent == null) return;
        String text = Canvas.say("screentime.change", Math.abs(percent));
        float size = 0.35F, x = Rows.LEFT + 3.6F;
        if (percent != 0) {
            c.disc(x + 1.9F, middle, 1.9F, Canvas.SOFT);
            c.mark(percent > 0 ? Canvas.Mark.UP : Canvas.Mark.DOWN, x + 0.5F, middle - 1.4F, 2.8F, Canvas.CARD);
            x += 5;
        }
        c.text(text, x, middle - 3.5F * size, size, Canvas.SOFT);
    }

    /** The first letters of the days, in the order of a calendar. */
    private static String[] names() {
        return Calendar.week().stream().map(day -> day.getDisplayName(TextStyle.NARROW, Locale.getDefault())).toArray(String[]::new);
    }

    // ---------------------------------------------------------------- what was used

    private void activity(LocalDate day, boolean week) {
        this.day = day;
        this.week = week;
        all = kinds = false;
        go(Part.ACTIVITY);
    }

    private List<LocalDate> days() {
        return week ? screen.week(Calendar.week(day)) : List.of(day);
    }

    /** The day or the week, with a way to the ones before and after. */
    private void period(Rows r) {
        Canvas c = r.c;
        Pieces.choices(c, List.of(Canvas.say("screentime.week"), Canvas.say("screentime.day")), week ? 0 : 1, Rows.LEFT, r.y, Rows.WIDE, i -> week = i == 0);
        r.y += 12.4F;
        LocalDate today = screen.date(), first = Calendar.week(day), now = Calendar.week(today);
        String text = !week ? day.equals(today) ? Canvas.say("screentime.today_date", DAY.format(day)) : day.equals(today.minusDays(1)) ? Canvas.say("screentime.yesterday_date", DAY.format(day)) : DateTimeFormatter.ofPattern("EEEE, MMMM d").format(day)
            : first.equals(now) ? Canvas.say("screentime.this_week") : first.equals(now.minusWeeks(1)) ? Canvas.say("screentime.last_week") : Canvas.say("screentime.span", SHORT.format(first), SHORT.format(first.plusDays(6)));
        float room = Rows.WIDE - 16, size = Within.of(room / c.boldWidth(text), 0.34F, 0.43F);
        c.boldCentered(c.boldFit(text, size, room), Canvas.MIDDLE, r.y + 2.1F - 3.5F * size, size, Canvas.INK);
        LocalDate back = week ? first.minusDays(1) : day.minusDays(1), on = week ? first.plusDays(7) : day.plusDays(1);
        arrow(c, Canvas.Mark.BACK, Rows.LEFT + 4, r.y + 2.1F, !back.isBefore(screen.since()), () -> day = back);
        // The same day of the next week, but none that's still to come.
        arrow(c, Canvas.Mark.NEXT, Rows.RIGHT - 4, r.y + 2.1F, !on.isAfter(today), () -> day = on);
        r.y += 7.6F;
    }

    private static void arrow(Canvas c, Canvas.Mark mark, float x, float y, boolean on, Runnable action) {
        boolean lit = on && c.lit(c.spot(x - 5, y - 5, 10, 10, action));
        c.mark(mark, x - 2.3F, y - 2.3F, 4.6F, !on ? Canvas.FAINT : lit ? Canvas.INK : Canvas.BLUE);
    }

    /** What a chart is about, with how much it is, and by how much that has changed. */
    private float headed(Rows r, String title, String much, @Nullable Integer change) {
        Canvas c = r.c;
        c.text(title, Rows.LEFT + 3.6F, r.y + 3.4F, 0.37F, Canvas.SOFT);
        c.bold(much, Rows.LEFT + 3.6F, r.y + 7.9F, 0.72F, Canvas.INK);
        change(c, change, r.y + 16.2F);
        return r.y + 18.4F + room(change);
    }

    private Bars.Data bars(ToIntFunction<LocalDate> days, java.util.function.IntUnaryOperator hours, int color) {
        LocalDate first = Calendar.week(day);
        return week ? Bars.Data.of(7, i -> days.applyAsInt(first.plusDays(i)), color) : Bars.Data.of(24, hours, color);
    }

    private void press(int bar) {
        LocalDate to = Calendar.week(day).plusDays(bar);
        if (!week || to.isAfter(screen.date())) return;
        day = to;
        week = false;
    }

    private void activity(Rows r) {
        Canvas c = r.c;
        period(r);
        List<LocalDate> days = days();
        LocalDate first = Calendar.week(day);

        // In the colors of the three kinds that were used the most, and gray for the rest.
        List<ScreenTime.Share> groups = screen.groups(days);
        int[] colors = {Canvas.BLUE, Canvas.TEAL, Canvas.ORANGE, Canvas.isDark() ? 0xFF6C6C71 : 0xFFAEAEB2};
        List<Predicate<App>> parts = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            App.Group group = i < groups.size() ? groups.get(i).group() : null;
            parts.add(app -> app.group == group);
        }
        parts.add(app -> groups.stream().limit(3).noneMatch(one -> one.group() == app.group));
        int[][] bars = new int[week ? 7 : 24][4];
        for (int i = 0; i < bars.length; i++) for (int j = 0; j < 4; j++) bars[i][j] = week ? screen.time(first.plusDays(i), parts.get(j)) : screen.time(day, i, parts.get(j));
        int sum = days.stream().mapToInt(one -> screen.time(one, app -> true)).sum();
        Integer more = week ? screen.change(first) : null;
        r.tall(21 + CHART + room(more) + (groups.isEmpty() ? 0 : 10));
        float y = headed(r, Canvas.say(week ? "screentime.average" : "settings.screen_time"), ScreenTime.length(week ? screen.average(first) : sum), more);
        Bars.times(c, new Bars.Data(bars, colors), Rows.LEFT + 3.6F, y, Rows.WIDE - 5, CHART, week ? names() : null, week ? screen.average(first) : 0, week ? this::press : null);
        float each = (Rows.WIDE - 7) / 3;
        for (int i = 0; i < Math.min(3, groups.size()); i++) {
            float x = Rows.LEFT + 3.6F + i * each;
            String kind = groups.get(i).group().title();
            float size = Within.of((each - 1) / c.width(kind), 0.26F, 0.33F);
            c.text(c.fit(kind, size, each - 1), x, y + CHART + 2 + (0.33F - size) * 5, size, colors[i]);
            c.text(ScreenTime.length(groups.get(i).millis()), x, y + CHART + 5.9F, 0.35F, Canvas.INK);
        }
        r.end();

        used(r, groups, days);

        int played = days.stream().mapToInt(screen::played).sum();
        r.tall(20 + CHART);
        y = headed(r, Canvas.say(week ? "screentime.played_average" : "screentime.played"), ScreenTime.length(week ? screen.average(first, screen::played) : played), null);
        Bars.times(c, bars(screen::played, i -> screen.played(day, i), Canvas.GREEN), Rows.LEFT + 3.6F, y, Rows.WIDE - 5, CHART, week ? names() : null, 0, week ? this::press : null);
        r.end();

        List<ScreenTime.Use> starts = screen.first(days), news = screen.notices(days);
        counted(r, "screentime.pickups", days.stream().mapToInt(screen::pickups).sum(), bars(screen::pickups, i -> screen.pickups(day, i), Canvas.TEAL), "screentime.first", starts);
        if (!news.isEmpty()) {
            r.head(Canvas.say("settings.notices")).card(Math.min(SHOWN, news.size()));
            for (ScreenTime.Use one : news.stream().limit(SHOWN).toList()) counts(r, one);
            r.end();
        }
    }

    /** The apps, or their kinds, with bars that show how much of it each of them was. */
    private void used(Rows r, List<ScreenTime.Share> groups, List<LocalDate> days) {
        List<ScreenTime.Use> apps = screen.most(days);
        if (apps.isEmpty()) return;
        Canvas c = r.c;
        String other = Canvas.say(kinds ? "screentime.show_apps" : "screentime.show_kinds");
        float size = 0.36F, wide = c.width(other) * size;
        c.link(other, Rows.RIGHT - 3.4F - wide, r.y + 1.1F, size, Canvas.BLUE, () -> kinds = !kinds);
        r.head(Canvas.say("screentime.most"));
        int count = kinds ? groups.size() : all ? apps.size() : Math.min(SHOWN, apps.size());
        boolean more = !kinds && !all && apps.size() > SHOWN;
        r.card(count + (more ? 1 : 0));
        for (int i = 0; i < count; i++) {
            if (kinds) use(r, null, groups.get(i).group().title(), groups.get(i).millis(), groups.getFirst().millis());
            else use(r, apps.get(i).app(), apps.get(i).app().title(), apps.get(i).much(), apps.getFirst().much());
            if (i < count - 1 || more) c.rect(Rows.LEFT + (kinds ? 3.6F : 12.8F), r.y - 0.12F, Rows.WIDE - (kinds ? 3.6F : 12.8F), 0.24F, Canvas.LINE);
        }
        if (more) r.act(Canvas.say("screentime.more"), Canvas.BLUE, () -> all = true);
        r.end();
    }

    private void use(Rows r, @Nullable App app, String title, int millis, int most) {
        Canvas c = r.c;
        float x = Rows.LEFT + (app == null ? 3.6F : 12.8F), room = Rows.RIGHT - x - 9;
        if (app != null) {
            c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, () -> {
                shown = app;
                go(Part.APP);
            });
            c.icon(app, Rows.LEFT + 2.6F, r.y + 2, 7.6F);
            c.mark(Canvas.Mark.NEXT, Rows.RIGHT - 5.8F, r.y + 3.8F, 4, Canvas.FAINT);
        }
        c.text(c.fit(title, 0.41F, room), x, r.y + 2.2F, 0.41F, Canvas.INK);
        String much = ScreenTime.length(millis);
        float wide = Math.max(1.2F, (room - c.width(much) * 0.33F - 1.6F) * millis / most);
        c.box(x, r.y + 7.3F, wide, 1.2F, 0.6F, Canvas.isDark() ? 0xFF6C6C71 : 0xFFAEAEB2);
        c.text(much, x + wide + 1.6F, r.y + 6.8F, 0.33F, Canvas.SOFT);
        r.skip();
    }

    /** How often something was, and the apps that belong to that. */
    private void counted(Rows r, String title, int sum, Bars.Data bars, String below, List<ScreenTime.Use> apps) {
        r.tall(20 + CHART);
        float y = headed(r, Canvas.say(title), String.valueOf(sum), null);
        Bars.counts(r.c, bars, Rows.LEFT + 3.6F, y, Rows.WIDE - 5, CHART, week ? names() : null, week ? this::press : null);
        r.end();
        if (apps.isEmpty()) return;
        List<ScreenTime.Use> some = apps.stream().limit(4).toList();
        r.head(Canvas.say(below)).card(some.size());
        for (ScreenTime.Use one : some) counts(r, one);
        r.end();
    }

    private void counts(Rows r, ScreenTime.Use one) {
        r.app(one.app(), String.valueOf(one.much()), () -> {
            shown = one.app();
            go(Part.APP);
        });
    }

    private void app(Rows r) {
        Canvas c = r.c;
        period(r);
        List<LocalDate> days = days();
        LocalDate first = Calendar.week(day);
        ToIntFunction<LocalDate> much = one -> screen.time(one, shown);
        r.tall(20 + CHART);
        float y = headed(r, Canvas.say(week ? "screentime.average" : "settings.screen_time"), ScreenTime.length(week ? screen.average(first, much) : much.applyAsInt(day)), null);
        Bars.times(c, bars(much, i -> screen.time(day, i, app -> app == shown), Canvas.BLUE), Rows.LEFT + 3.6F, y, Rows.WIDE - 5, CHART, week ? names() : null, week ? screen.average(first, much) : 0, week ? this::press : null);
        r.end();
        int news = screen.notices(days).stream().filter(one -> one.app() == shown).mapToInt(ScreenTime.Use::much).sum();
        r.card(2).fact(Canvas.say("screentime.kind"), shown.group.title()).fact(Canvas.say("settings.notices"), String.valueOf(news)).end();
        if (!ScreenTime.limits(shown)) return;
        List<ScreenTime.Limit> limits = screen.limits().stream().filter(one -> one.apps.contains(shown) || one.groups.contains(shown.group)).toList();
        r.card(limits.size() + 1);
        for (ScreenTime.Limit one : limits) limited(r, one);
        r.act(Canvas.say("screentime.add"), Canvas.BLUE, () -> may(() -> {
            ScreenTime.Limit limit = new ScreenTime.Limit();
            limit.apps.add(shown);
            edit(limit);
        })).end();
    }

    // ---------------------------------------------------------------- limits

    private void limited(Rows r, ScreenTime.Limit one) {
        r.more(null, 0, one.title(), one.on ? ScreenTime.length((long) one.minutes * ScreenTime.MINUTE) : Canvas.say("off"), () -> may(() -> edit(one.copy())));
    }

    private void limits(Rows r) {
        if (!screen.limits().isEmpty()) {
            r.card(screen.limits().size());
            for (ScreenTime.Limit one : screen.limits()) limited(r, one);
            r.end();
        }
        r.card(1).act(Canvas.say("screentime.add"), Canvas.BLUE, () -> {
            wanted = new ScreenTime.Limit();
            wide.clear();
            go(Part.CHOOSE);
        }).end();
    }

    private void edit(ScreenTime.Limit limit) {
        wanted = limit;
        turn(limit.minutes);
        go(Part.LIMIT);
    }

    private boolean known() {
        return screen.limits().stream().anyMatch(one -> one.id.equals(wanted.id));
    }

    private void limit(Rows r, float seconds) {
        r.card(1).more(null, 0, Canvas.say("screentime.apps"), wanted.title(), () -> {
            wide.clear();
            go(Part.CHOOSE);
        }).end();
        spin(r, seconds);
        week(r, wanted.days, days -> wanted.days = days);
        if (!known()) return;
        r.card(1).toggle(null, 0, Canvas.say("time_limit"), wanted.on, () -> wanted.on = !wanted.on).end();
        r.card(1).act(Canvas.say("screentime.delete"), Canvas.RED, () -> {
            screen.remove(wanted);
            leave(Part.LIMIT, Part.CHOOSE);
        }).end();
    }

    /** The wheels for how long something may be used. */
    private void spin(Rows r, float seconds) {
        r.tall(Wheels.HIGH + 3);
        span.draw(r.c, Rows.LEFT + 2, r.y + 1.5F, Rows.WIDE - 4, seconds);
        r.end();
    }

    private void turn(int minutes) {
        spanHours.set(minutes / 60);
        spanMinutes.set(minutes % 60);
    }

    /** On which days something counts, each as a round button. */
    private void week(Rows r, int days, java.util.function.IntConsumer to) {
        Canvas c = r.c;
        r.head(Canvas.say("screentime.days")).tall(14);
        float each = (Rows.WIDE - 4) / 7;
        List<DayOfWeek> all = Calendar.week();
        for (int i = 0; i < 7; i++) {
            int bit = 1 << all.get(i).ordinal();
            float x = Rows.LEFT + 2 + (i + 0.5F) * each;
            boolean on = (days & bit) != 0, lit = c.lit(c.spot(x - each / 2, r.y, each, 14, () -> to.accept(days ^ bit)));
            c.disc(x, r.y + 7, 3.9F, on ? Canvas.BLUE : lit ? Canvas.GRAY : Canvas.FILL);
            c.boldCentered(all.get(i).getDisplayName(TextStyle.NARROW, Locale.getDefault()), x, r.y + 5.6F, 0.4F, on ? Canvas.WHITE : Canvas.INK);
        }
        r.end();
    }

    /** Everything that can have one: whole kinds, and below them their apps. */
    private void choose(Rows r) {
        Canvas c = r.c;
        for (App.Group group : App.Group.values()) {
            List<App> apps = new ArrayList<>();
            for (App app : App.values()) if (app.group == group && ScreenTime.limits(app) && phone.has(app)) apps.add(app);
            if (apps.isEmpty()) continue;
            boolean open = wide.contains(group), whole = wanted.groups.contains(group);
            r.card(1 + (open ? apps.size() : 0));
            tick(r, whole, () -> {
                if (!wanted.groups.remove(group)) {
                    wanted.groups.add(group);
                    // They're all part of it now.
                    wanted.apps.removeIf(app -> app.group == group);
                }
            });
            c.text(group.title(), Rows.LEFT + 11.4F, r.y + 4.4F, 0.42F, Canvas.INK);
            long some = wanted.apps.stream().filter(app -> app.group == group).count();
            c.right(whole ? Canvas.say("screentime.all") : some > 0 ? String.valueOf(some) : "", Rows.RIGHT - 9.4F, r.y + 4.5F, 0.38F, Canvas.SOFT);
            c.spot(Rows.RIGHT - 24, r.y, 24, Rows.ROW, () -> {
                if (!wide.remove(group)) wide.add(group);
            });
            c.mark(open ? Canvas.Mark.UP : Canvas.Mark.DOWN, Rows.RIGHT - 7.4F, r.y + 3.8F, 4, Canvas.FAINT);
            r.skip();
            if (open) for (App app : apps) {
                c.rect(Rows.LEFT + 11.4F, r.y - 0.12F, Rows.WIDE - 11.4F, 0.24F, Canvas.LINE);
                tick(r, whole || wanted.apps.contains(app), () -> {
                    if (wanted.groups.remove(group)) {
                        wanted.apps.addAll(apps);
                        wanted.apps.remove(app);
                    } else if (!wanted.apps.remove(app)) wanted.apps.add(app);
                });
                c.icon(app, Rows.LEFT + 11.4F, r.y + 2, 7.6F);
                c.text(c.fit(app.title(), 0.42F, Rows.WIDE - 26), Rows.LEFT + 21.4F, r.y + 4.4F, 0.42F, Canvas.INK);
                r.skip();
            }
            r.end();
            r.gap(-2);
        }
    }

    /** The circle in front of a row, which is checked by all of it. */
    private static void tick(Rows r, boolean on, Runnable action) {
        r.c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, action);
        r.c.mark(on ? Canvas.Mark.CHECKED : Canvas.Mark.CIRCLE, Rows.LEFT + 3, r.y + 3, 5.6F, on ? Canvas.BLUE : Canvas.FAINT);
    }

    // ---------------------------------------------------------------- Downtime, and what's open then

    private void downtime(Rows r, float seconds) {
        Canvas c = r.c;
        boolean down = screen.down() != null, on = screen.scheduled();
        r.card(1).act(Canvas.say(down ? "screentime.down_off" : "screentime.down_on"), Canvas.BLUE, () -> screen.down(!down)).end();
        r.gap(-4).foot(Canvas.say("screentime.down_info")).gap(3);
        float from = froms * WHEELS, to = tos * WHEELS;
        r.tall(Rows.ROW + (on ? 2 * Rows.ROW + from + to : 0));
        r.toggle(null, 0, Canvas.say("screentime.scheduled"), on, () -> {
            room = Room.NONE;
            screen.schedule(!on, screen.from(), screen.to(), screen.downDays());
        });
        if (on) {
            time(r, "screentime.from", screen.from(), Room.FROM, from, seconds);
            c.rect(Rows.LEFT + 3.6F, r.y - 0.12F, Rows.WIDE - 3.6F, 0.24F, Canvas.LINE);
            time(r, "screentime.to", screen.to(), Room.TO, to, seconds);
        }
        r.end();
        if (on) week(r, screen.downDays(), days -> screen.schedule(true, screen.from(), screen.to(), days));
    }

    /** A time that opens its wheels below it. */
    private void time(Rows r, String key, int minute, Room which, float high, float seconds) {
        Canvas c = r.c;
        String text = Canvas.HOUR.format(LocalTime.MIN.plusMinutes(minute));
        c.text(Canvas.say(key), Rows.LEFT + 3.6F, r.y + 4.4F, 0.42F, Canvas.INK);
        float wide = c.width(text) * 0.42F + 5;
        c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, () -> {
            room = room == which ? Room.NONE : which;
            if (room == Room.NONE) return;
            hours.set(Canvas.HALVES ? minute / 60 % 12 : minute / 60);
            minutes.set(minute % 60);
            if (half != null) half.set(minute / 60 / 12);
        });
        c.box(Rows.RIGHT - 2.6F - wide, r.y + 2.1F, wide, 7.4F, 3.7F, Canvas.FILL);
        c.text(text, Rows.RIGHT - 0.1F - wide, r.y + 4.4F, 0.42F, room == which ? Canvas.BLUE : Canvas.INK);
        r.skip();
        if (high > WHEELS * 0.98F) clock.draw(c, Rows.LEFT + 2, r.y, Rows.WIDE - 4, seconds);
        r.y += high;
    }

    /** Takes what the wheels say, once they're where they should be. */
    private void take() {
        if (slide.moves()) return;
        int length = Math.max(1, spanHours.value() * 60 + spanMinutes.value());
        if (part() == Part.LIMIT) wanted.minutes = length;
        else if (part() == Part.DOWNTIME && room != Room.NONE && !clock.held()) {
            int minute = (hours.value() + (half == null ? 0 : half.value() * 12)) * 60 + minutes.value();
            int from = room == Room.FROM ? minute : screen.from(), to = room == Room.TO ? minute : screen.to();
            if (from != screen.from() || to != screen.to()) screen.schedule(true, from, to, screen.downDays());
        }
    }

    private void always(Rows r) {
        Canvas c = r.c;
        List<App> open = new ArrayList<>(), others = new ArrayList<>();
        for (App app : App.values()) if (phone.has(app) && app != App.SETTINGS) (screen.always(app) ? open : others).add(app);
        for (List<App> all : List.of(open, others)) {
            if (all.isEmpty()) continue;
            all.sort(java.util.Comparator.comparing(App::title));
            r.head(Canvas.say(all == open ? "screentime.allowed" : "screentime.choose")).card(all.size());
            for (App app : all) {
                allow(r, app, all == open);
                if (app != all.getLast()) c.rect(Rows.LEFT + 21.4F, r.y - 0.12F, Rows.WIDE - 21.4F, 0.24F, Canvas.LINE);
            }
            r.end();
        }
    }

    /** With the button that puts it into the other list. Some are always in the first one. */
    private void allow(Rows r, App app, boolean on) {
        Canvas c = r.c;
        float middle = r.y + Rows.ROW / 2;
        if (ScreenTime.limits(app)) {
            c.spot(Rows.LEFT, r.y, 12, Rows.ROW, () -> screen.always(app, !on));
            c.disc(Rows.LEFT + 6, middle, 2.7F, on ? Canvas.RED : Canvas.GREEN);
            c.box(Rows.LEFT + 4.6F, middle - 0.28F, 2.8F, 0.56F, 0.28F, Canvas.WHITE);
            if (!on) c.box(Rows.LEFT + 5.72F, middle - 1.4F, 0.56F, 2.8F, 0.28F, Canvas.WHITE);
        }
        c.icon(app, Rows.LEFT + 11.4F, r.y + 2, 7.6F);
        c.text(c.fit(app.title(), 0.42F, Rows.WIDE - 24), Rows.LEFT + 21.4F, r.y + 4.4F, 0.42F, Canvas.INK);
        r.skip();
    }
}
