package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Bars on thin lines like in the iPhone's Screen Time, one for each hour of a day or each day of a week, made of parts with colors of their own. */
final class Bars {
    /** What the names at the right and below need. */
    private static final float SIDE = 8.6F, BELOW = 5, SMALL = 0.29F;
    /** Where the lines can end at the top, in minutes and in pieces. */
    private static final int[] MINUTES = {10, 30, 60, 120, 240, 360, 480, 720, 960, 1440}, PIECES = {4, 10, 20, 50, 100, 200, 500, 1000, 2000};

    /** @param all the parts of each bar from the bottom up, and the colors of the parts */
    record Data(int[][] all, int[] colors) {
        /** With one color. */
        static Data of(int count, java.util.function.IntUnaryOperator much, int color) {
            int[][] all = new int[count][];
            for (int i = 0; i < count; i++) all[i] = new int[]{much.applyAsInt(i)};
            return new Data(all, new int[]{color});
        }

        private int largest() {
            int most = 0;
            for (int[] bar : all) most = Math.max(most, sum(bar));
            return most;
        }

        private static int sum(int[] bar) {
            int sum = 0;
            for (int part : bar) sum += part;
            return sum;
        }
    }

    private Bars() {
    }

    /** How long something was. A line across shows how much that was on average, if there's one. */
    static void times(Canvas c, Data data, float x, float y, float wide, float high, String @Nullable [] days, int average, @Nullable IntConsumer press) {
        int most = data.largest(), top = MINUTES[MINUTES.length - 1];
        // An hour is never longer than that.
        if (days == null) top = 60;
        else for (int one : MINUTES) if ((long) one * ScreenTime.MINUTE >= most) {
            top = one;
            break;
        }
        draw(c, data, x, y, wide, high, days, average, (float) top * ScreenTime.MINUTE, top, minutes -> minutes == 0 ? "0" : ScreenTime.length((long) minutes * ScreenTime.MINUTE), press);
    }

    /** How often something was. */
    static void counts(Canvas c, Data data, float x, float y, float wide, float high, String @Nullable [] days, @Nullable IntConsumer press) {
        int most = data.largest(), top = PIECES[PIECES.length - 1];
        for (int one : PIECES) if (one >= most) {
            top = one;
            break;
        }
        draw(c, data, x, y, wide, high, days, 0, top, top, String::valueOf, press);
    }

    private static void draw(Canvas c, Data data, float x, float y, float wide, float high, String @Nullable [] days, int average, float full, int top, IntFunction<String> name, @Nullable IntConsumer press) {
        float room = wide - SIDE, tall = high - BELOW, end = y + tall, each = room / data.all.length;
        float usual = average > 0 ? end - Math.min(1, average / full) * tall : -1000;
        for (int i = 0; i < 3; i++) {
            float line = y + tall * i / 2;
            c.rect(x, line - 0.1F, room, 0.2F, Canvas.LINE);
            // Its place belongs to the average.
            if (Math.abs(line - usual) > 2.6F) c.text(name.apply(top - top * i / 2), x + room + 1.2F, line - 3.5F * SMALL, SMALL, Canvas.SOFT);
        }
        int lines = days == null ? 4 : 7;
        for (int i = 0; i <= lines; i++) c.rect(x + room * i / lines - 0.1F, y, 0.2F, tall + (i < lines ? BELOW - 0.8F : 0), Canvas.LINE);
        for (int i = 0; i < lines; i++) {
            String below = days == null ? Canvas.HOUR.format(java.time.LocalTime.of(i * 6, 0)).replace(":00", "") : days[i];
            c.text(below, x + room * i / lines + 0.9F, end + 1.2F, SMALL, Canvas.SOFT);
        }
        float thick = days == null ? each * 0.66F : each * 0.62F;
        for (int i = 0; i < data.all.length; i++) {
            int one = i;
            float left = x + i * each + (each - thick) / 2, from = end, sum = Data.sum(data.all[i]) / full * tall, round = Math.min(thick / 2, 0.9F);
            if (press != null && sum > 0) c.spot(x + i * each, y, each, high, () -> press.accept(one));
            if (sum <= 0) continue;
            sum = Within.of(sum, 0.5F, tall);
            // Only its top is round.
            for (int part = 0; part < data.all[i].length; part++) {
                float much = data.all[i][part] / full * tall;
                if (much <= 0) continue;
                float to = part == data.all[i].length - 1 || Data.sum(data.all[i]) == data.all[i][part] ? end - sum : Math.max(end - sum, from - much);
                c.part(left, end - sum, thick, sum + round, round, left, to, left + thick, from, data.colors[part]);
                from = to;
            }
        }
        if (average > 0) {
            for (float at = x; at < x + room; at += 1.9F) c.rect(at, usual - 0.17F, Math.min(1.1F, x + room - at), 0.34F, Canvas.GREEN);
            c.bold(Canvas.say("screentime.avg"), x + room + 1.2F, usual - 3.5F * SMALL, SMALL, Canvas.GREEN);
        }
    }
}
