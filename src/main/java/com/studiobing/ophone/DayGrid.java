package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** A month to choose a day from, for a row that opens up. It always has room for six weeks, so nothing below it moves from one month to the next. */
final class DayGrid {
    private static final float ROW = 7.5F, FIRST = 15.5F;
    static final float HIGH = FIRST + 6 * ROW + 0.5F;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy");
    private YearMonth month = YearMonth.now();

    void show(LocalDate day) {
        month = YearMonth.from(day);
    }

    void draw(Canvas c, float x, float y, float wide, @Nullable LocalDate on, LocalDate today, Consumer<LocalDate> choose) {
        float each = wide / 7, size = 0.42F;
        c.bold(MONTH.format(month), x + 2.6F, y + 3, 0.43F, Canvas.INK);
        arrow(c, Canvas.Mark.BACK, x + wide - 14, y + 4.5F, () -> month = month.minusMonths(1));
        arrow(c, Canvas.Mark.NEXT, x + wide - 4.5F, y + 4.5F, () -> month = month.plusMonths(1));
        List<DayOfWeek> week = Calendar.week();
        for (int i = 0; i < 7; i++) c.boldCentered(week.get(i).getDisplayName(TextStyle.NARROW, Locale.getDefault()), x + (i + 0.5F) * each, y + 10.4F, 0.31F, Canvas.SOFT);
        int first = Calendar.column(month.atDay(1).getDayOfWeek());
        for (int i = 1; i <= month.lengthOfMonth(); i++) {
            LocalDate day = month.atDay(i);
            int at = first + i - 1;
            float middle = x + (at % 7 + 0.5F) * each, line = y + FIRST + (at / 7 + 0.5F) * ROW;
            boolean lit = c.lit(c.spot(middle - each / 2, line - ROW / 2, each, ROW, () -> choose.accept(day))), chosen = day.equals(on), now = day.equals(today);
            if (chosen) c.disc(middle, line, 3.6F, now ? Canvas.BLUE : Canvas.mix(Canvas.CARD, Canvas.BLUE, 0.22F));
            else if (lit) c.disc(middle, line, 3.6F, Canvas.GRAY);
            int ink = chosen && now ? Canvas.WHITE : chosen || now ? Canvas.BLUE : Canvas.INK;
            if (chosen) c.boldCentered(String.valueOf(i), middle, line - 3.5F * size + 0.1F, size, ink);
            else c.centered(String.valueOf(i), middle, line - 3.5F * size + 0.1F, size, ink);
        }
    }

    private static void arrow(Canvas c, Canvas.Mark mark, float middle, float line, Runnable action) {
        boolean lit = c.lit(c.spot(middle - 4.5F, line - 4.5F, 9, 9, action));
        c.mark(mark, middle - 2.3F, line - 2.3F, 4.6F, lit ? Canvas.INK : Canvas.BLUE);
    }
}
