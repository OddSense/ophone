package com.studiobing.ophone;

import net.minecraft.text.OrderedText;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

/** All months of a year at once, and the other years above and below it. */
final class CalendarYear {
    private static final float SIDE = Canvas.X + 4, GAP = 3.8F, WEEK = 3.15F, ROW = 28.5F, TITLE = 13, HIGH = TITLE + 4 * ROW + 1, TOP = Head.UNDER + 1;
    private static float MONTH, DAY;

    static {
        Canvas.fit(() -> {
            MONTH = (Canvas.WIDTH - 8 - 2 * GAP) / 3;
            DAY = MONTH / 7;
        });
    }

    private static final int FIRST = 1900, LAST = 2199;
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("MMM");
    /** The numbers of the days, which are on it many hundred times. */
    private static final OrderedText[] NUMBERS = new OrderedText[32];
    private static final float[] WIDTHS = new float[32];
    /** The year at the top, and how much of it has gone up. */
    private float at = LocalDate.now().getYear();

    void to(int year) {
        at = year;
    }

    int year() {
        return Math.round(at);
    }

    void slide(float by) {
        at = Within.of(at + by / HIGH, FIRST, LAST);
    }

    /** The month that's there. */
    @Nullable YearMonth at(Vector2f where) {
        float years = at + (where.y - TOP) / HIGH, inside = (years - (float) Math.floor(years)) * HIGH - TITLE + 2;
        if (inside < 0 || where.y < TOP) return null;
        int row = Math.min(3, (int) (inside / ROW)), column = Math.clamp((int) ((where.x - SIDE + GAP / 2) / (MONTH + GAP)), 0, 2);
        return YearMonth.of((int) Math.floor(years), row * 3 + column + 1);
    }

    void draw(Canvas c, LocalDate today, Calendar calendar) {
        c.clip(Head.UNDER - 8, Canvas.BOTTOM);
        YearMonth over = c.mouse == null ? null : at(c.mouse);
        for (int year = (int) Math.floor(at); ; year++) {
            float y = TOP + (year - at) * HIGH;
            if (y > Canvas.BOTTOM) break;
            c.bold(String.valueOf(year), SIDE, y + 1.5F, 0.86F, year == today.getYear() ? Canvas.RED : Canvas.INK);
            c.rect(SIDE, y + TITLE - 2.6F, Canvas.RIGHT - SIDE, 0.25F, Canvas.LINE);
            for (int i = 0; i < 12; i++) {
                float top = y + TITLE + i / 3 * ROW;
                if (top > Canvas.BOTTOM || top + ROW < Canvas.TOP) continue;
                YearMonth month = YearMonth.of(year, i + 1);
                month(c, month, SIDE + i % 3 * (MONTH + GAP), top, today, month.equals(over));
            }
        }
        c.clip();
    }

    private static void month(Canvas c, YearMonth month, float x, float y, LocalDate today, boolean lit) {
        boolean now = month.equals(YearMonth.from(today));
        if (lit) c.box(x - 1.6F, y - 1.6F, MONTH + 3.2F, ROW - 1.4F, 3, Canvas.isDark() ? 0x17FFFFFF : 0x0D000000);
        c.bold(SHORT.format(month), x + 0.4F, y, 0.42F, now ? Canvas.RED : Canvas.INK);
        int first = Calendar.column(month.atDay(1).getDayOfWeek());
        float size = 0.185F;
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            int seat = first + day - 1;
            float middle = x + (seat % 7 + 0.5F) * DAY, line = y + 6.7F + seat / 7 * WEEK;
            boolean is = now && day == today.getDayOfMonth();
            if (is) c.disc(middle, line, 1.55F, Canvas.RED);
            if (NUMBERS[day] == null) {
                NUMBERS[day] = Letters.SEMIBOLD.of(String.valueOf(day));
                WIDTHS[day] = Letters.width(NUMBERS[day]);
            }
            c.text(NUMBERS[day], middle - WIDTHS[day] * size / 2, line - 3.5F * size, size, is ? Canvas.WHITE : Canvas.INK);
        }
    }
}
