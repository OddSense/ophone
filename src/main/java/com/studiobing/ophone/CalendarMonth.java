package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** The days of a month, with dots for what's on them, or its names. The months before and after it come in from above and below. */
final class CalendarMonth {
    static final float LETTERS = Head.TITLE + 9, TOP = LETTERS + 5;
    private static final float SIDE = Canvas.X + 2, ROW = 10.8F, NAME = 3.55F;
    private static float EACH;

    static {
        Canvas.fit(() -> EACH = (Canvas.WIDTH - 4) / 7F);
    }

    private final Calendar calendar;
    /** The one that's in the middle. */
    YearMonth month = YearMonth.now();
    final Pager pager = new Pager(5 * ROW);

    CalendarMonth(Calendar calendar) {
        this.calendar = calendar;
    }

    /** Comes in from its side if it isn't there yet. */
    void to(YearMonth other) {
        if (other.equals(month)) return;
        pager.turn(other.isAfter(month) ? 1 : -1);
        month = other;
    }

    private float row(YearMonth of) {
        return calendar.names() ? (Canvas.BOTTOM - 16 - TOP) / Calendar.rows(of) : ROW;
    }

    private float high(YearMonth of) {
        return row(of) * Calendar.rows(of);
    }

    /** Where it ends, which is on its way while another one comes in. */
    float end() {
        float part = pager.part(), other = high(part > 0 ? month.plusMonths(1) : month.minusMonths(1));
        return TOP + high(month) + (other - high(month)) * Math.abs(part);
    }

    @Nullable LocalDate at(Vector2f at) {
        if (at.y < TOP || at.y >= end() || pager.moves()) return null;
        int day = (int) ((at.y - TOP) / row(month)) * 7 + Math.clamp((int) ((at.x - SIDE) / EACH), 0, 6) - Calendar.column(month.atDay(1).getDayOfWeek()) + 1;
        return day < 1 || day > month.lengthOfMonth() ? null : month.atDay(day);
    }

    void draw(Canvas c, LocalDate chosen, LocalDate today, float seconds) {
        pager.go(seconds);
        for (DayOfWeek day : Calendar.week()) c.boldCentered(CalendarDay.letter(day), SIDE + (Calendar.column(day) + 0.5F) * EACH, LETTERS, 0.27F, day.getValue() > 5 ? Canvas.SOFT : Canvas.INK);
        float part = pager.part(), end = end();
        LocalDate over = c.mouse == null || pager.moves() ? null : at(c.mouse);
        if (part <= 0) month(c, month.minusMonths(1), -(1 + part) * high(month.minusMonths(1)), end, chosen, today, over);
        month(c, month, part > 0 ? -part * high(month) : -part * high(month.minusMonths(1)), end, chosen, today, over);
        if (part > 0) month(c, month.plusMonths(1), (1 - part) * high(month), end, chosen, today, over);
        c.clip();
    }

    private void month(Canvas c, YearMonth of, float down, float end, LocalDate chosen, LocalDate today, @Nullable LocalDate over) {
        float row = row(of), top = TOP + down;
        if (top >= end || top + high(of) <= TOP) return;
        c.clip(TOP, end);
        boolean names = calendar.names();
        int first = Calendar.column(of.atDay(1).getDayOfWeek()), length = of.lengthOfMonth(), rows = Calendar.rows(of);
        for (int i = 0; i < rows; i++) {
            float left = i == 0 ? SIDE + first * EACH : Canvas.X;
            c.rect(left, top + i * row, Canvas.RIGHT - left, 0.22F, Canvas.LINE);
        }
        for (int day = 1; day <= length; day++) {
            int seat = first + day - 1;
            float x = SIDE + seat % 7 * EACH, y = top + seat / 7 * row, middle = x + EACH / 2;
            if (y > end || y + row < TOP) continue;
            LocalDate date = of.atDay(day);
            boolean now = date.equals(today), on = names ? now : date.equals(chosen);
            if (date.equals(over) && !on) c.box(x + 0.4F, y + 0.6F, EACH - 0.8F, (names ? row : ROW) - 1, 2.6F, Canvas.isDark() ? 0x17FFFFFF : 0x0D000000);
            CalendarDay.number(c, date, middle, y + 4.7F, on, today, 0.52F, 3.8F);
            List<Calendar.One> all = names ? List.of() : calendar.on(date);
            if (!all.isEmpty()) dots(c, all, middle, y + 9.5F);
        }
        for (int i = 0; names && i < rows; i++) {
            float y = top + i * row;
            if (y <= end && y + row >= TOP) names(c, of, i, y + 9, y + row);
        }
    }

    private static void dots(Canvas c, List<Calendar.One> all, float middle, float y) {
        int count = Math.min(3, all.size());
        for (int i = 0; i < count; i++) c.disc(middle + (i - (count - 1) / 2F) * 1.9F, y, 0.62F, all.get(i).event().ink());
    }

    /** One bar for all the days in a row that something takes, and how many more there are where they don't all fit. */
    private void names(Canvas c, YearMonth of, int week, float y, float end) {
        LocalDate first = of.atDay(1).minusDays(Calendar.column(of.atDay(1).getDayOfWeek())).plusDays(week * 7L);
        List<Calendar.One[]> rows = calendar.rows(first);
        if (rows.isEmpty()) return;
        int fit = Math.max(1, (int) ((end - y) / NAME)), from = week == 0 ? Calendar.column(of.atDay(1).getDayOfWeek()) : 0;
        int to = Math.min(6, (int) ChronoUnit.DAYS.between(first, of.atEndOfMonth()));
        float size = 0.27F;
        for (int row = 0; row < Math.min(fit, rows.size()); row++) {
            Calendar.One[] ones = rows.get(row);
            for (int day = from; day <= to; day++) {
                Calendar.One one = ones[day];
                if (one == null || row == fit - 1 && more(rows, fit, day) > 1) continue;
                int start = day;
                while (day < to && one.equals(ones[day + 1]) && (row < fit - 1 || more(rows, fit, day + 1) < 2)) day++;
                bar(c, one.event(), SIDE + start * EACH + 0.25F, y + row * NAME, (day - start + 1) * EACH - 0.5F, size);
            }
        }
        if (rows.size() <= fit) return;
        for (int day = from; day <= to; day++) {
            int more = more(rows, fit, day);
            if (more > 1 || more == 1 && rows.get(fit - 1)[day] == null) c.boldCentered("+" + more, SIDE + (day + 0.5F) * EACH, y + (fit - 1) * NAME + 0.58F, size, Canvas.SOFT);
        }
    }

    /** How many are in the last row that fits and below it. */
    private static int more(List<Calendar.One[]> rows, int fit, int day) {
        int more = 0;
        for (int row = fit - 1; row < rows.size(); row++) if (rows.get(row)[day] != null) more++;
        return more;
    }

    private static void bar(Canvas c, Calendar.Event event, float x, float y, float wide, float size) {
        boolean dark = Canvas.isDark();
        c.box(x, y, wide, NAME - 0.5F, 1, Canvas.mix(event.ink(), Canvas.BACK, dark ? 0.68F : 0.78F));
        c.bold(cut(event.name(), size, wide - 0.9F), x + 0.55F, y + 0.58F, size, Canvas.mix(event.ink(), dark ? Canvas.WHITE : Canvas.BLACK, dark ? 0.55F : 0.45F));
    }

    /** Only the letters that fit, as dots would need the room of two of them. */
    private static String cut(String text, float size, float room) {
        return Canvas.fit(Letters.SEMIBOLD, text, size, room, "");
    }
}
