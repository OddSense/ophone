package com.studiobing.ophone;

import org.joml.Vector2f;

import java.util.List;

/** The stopwatch, as a number and as one with hands to the right of it, with the laps below. */
final class WatchTab extends ClockTab {
    private static final float FACE = 48, KEYS = 90, KEY = 9, LAPS = 106, ROW = 9.6F, DIAL = 28;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    /** Which of both faces it is, and where it is on the way there. */
    private boolean hands;
    private float at;
    private boolean decided, sideways, held;
    private float turned;

    WatchTab(Phone phone) {
        super(phone);
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        return at.y > Canvas.TOP && at.y < END;
    }

    @Override
    void down(Vector2f at) {
        start.set(at);
        last.set(at);
        decided = false;
        held = true;
    }

    @Override
    void drag(Vector2f at) {
        if (!decided && at.distance(start) > 2) {
            decided = true;
            sideways = start.y < LAPS && Math.abs(at.x - start.x) > Math.abs(at.y - start.y);
        }
        if (!decided) return;
        if (sideways) this.at = Math.clamp(this.at - (at.x - last.x) / Canvas.WIDTH, 0, 1);
        else scroll.by(last.y - at.y);
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        held = false;
        if (!decided || !sideways) return;
        float far = at.x - start.x;
        if (Math.abs(far) > 9) hands = far < 0;
    }

    @Override
    void across(double right) {
        turned += (float) right;
        if (Math.abs(turned) < 1) return;
        hands = turned > 0;
        turned = 0;
    }

    @Override
    void rest() {
        held = false;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c, float seconds) {
        long now = System.currentTimeMillis(), time = clock.watch(now);
        if (!held || !sideways) at = Phone.toward(at, hands ? 1 : 0, seconds * 13);
        laps(c, now);
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, LAPS - Canvas.Y - 1, Canvas.BACK);
        if (at < 1) beside(c, -at * Canvas.WIDTH, () -> number(c, time));
        if (at > 0) beside(c, (1 - at) * Canvas.WIDTH, () -> dial(c, time, clock.lap(now)));

        boolean runs = clock.runs(), fresh = time == 0;
        int gray = Canvas.isDark() ? 0xFF2C2C2E : 0xFFE9E9EB;
        Pieces.round(c, Canvas.say(runs || fresh ? "lap_button" : "reset"), Canvas.X + 4 + KEY, KEYS, KEY, gray, fresh ? Canvas.FAINT : Canvas.INK, fresh ? null : runs ? clock::lap : clock::reset);
        Pieces.round(c, Canvas.say(runs ? "stop" : "start"), Canvas.RIGHT - 4 - KEY, KEYS, KEY, tint(runs ? Canvas.RED : Canvas.GREEN), runs ? Canvas.RED : Canvas.GREEN, clock::watch);
        for (int i = 0; i < 2; i++) {
            boolean other = i == 1;
            c.spot(Canvas.MIDDLE - 4 + i * 4, KEYS - 3, 4, 6, () -> hands = other);
            c.disc(Canvas.MIDDLE - 1.7F + i * 3.4F, KEYS, 0.75F, Canvas.mix(Canvas.FAINT, Canvas.INK, i == 1 ? at : 1 - at));
        }
    }

    /** The quiet version of a color, for buttons that have words in the strong one. */
    static int tint(int color) {
        return Canvas.mix(color, Canvas.BACK, Canvas.isDark() ? 0.78F : 0.82F);
    }

    private static void beside(Canvas c, float far, Runnable what) {
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + far * was.size(), was.y(), was.size()));
        c.aside(far);
        what.run();
        c.aside(0);
        c.paint.shift(was);
    }

    private static void number(Canvas c, long time) {
        String text = Clock.exact(time);
        float size = Math.min(1.72F, (Canvas.WIDTH - 9) / Digits.width(Letters.LIGHT, text));
        Digits.centered(c, Letters.LIGHT, text, Canvas.MIDDLE, FACE - 3.5F * size, size, Canvas.INK);
    }

    private static void dial(Canvas c, long time, long lap) {
        float x = Canvas.MIDDLE, y = FACE;
        for (int i = 0; i < 120; i++) {
            boolean five = i % 10 == 0, whole = i % 2 == 0;
            tick(c, x, y, i / 120F, DIAL, five ? 3 : whole ? 2.2F : 1.4F, five ? 0.42F : 0.26F, five ? Canvas.INK : Canvas.SOFT);
        }
        for (int i = 1; i <= 12; i++) {
            double turn = Math.PI * i / 6;
            c.centered(String.valueOf(i * 5), x + (float) Math.sin(turn) * 21.3F, y - (float) Math.cos(turn) * 21.3F - 1.9F, 0.54F, Canvas.INK);
        }
        // The small one is for the minutes.
        float small = y - 9.5F;
        for (int i = 0; i < 30; i++) tick(c, x, small, i / 30F, 6.2F, i % 5 == 0 ? 1.4F : 0.8F, 0.22F, i % 5 == 0 ? Canvas.INK : Canvas.SOFT);
        for (int i = 1; i <= 3; i++) {
            double turn = Math.PI * 2 * i / 3;
            c.centered(String.valueOf(i * 10), x + (float) Math.sin(turn) * 3.5F, small - (float) Math.cos(turn) * 3.5F - 0.75F, 0.21F, Canvas.INK);
        }
        c.hand(x, small, time / 60_000F / 30 % 1, 5.2F, 0.4F, Canvas.ORANGE);
        c.disc(x, small, 0.55F, Canvas.ORANGE);
        Digits.centered(c, Letters.REGULAR, Clock.exact(time), x, y + 9, 0.5F, Canvas.INK);
        // The blue one starts again with each lap.
        if (lap != time) hand(c, x, y, lap, Canvas.BLUE);
        hand(c, x, y, time, Canvas.ORANGE);
        c.disc(x, y, 1.05F, Canvas.ORANGE);
        c.disc(x, y, 0.5F, Canvas.BACK);
    }

    private static void hand(Canvas c, float x, float y, long time, int color) {
        float turn = time % 60_000 / 60_000F;
        c.hand(x, y, turn, DIAL - 0.5F, 0.42F, color);
        c.hand(x, y, turn + 0.5F, 5.5F, 0.42F, color);
    }

    static void tick(Canvas c, float x, float y, float turn, float radius, float length, float wide, int color) {
        double angle = Math.PI * 2 * turn;
        float sin = (float) Math.sin(angle), cos = (float) Math.cos(angle);
        c.line(x + sin * (radius - length), y - cos * (radius - length), x + sin * radius, y - cos * radius, wide, color);
    }

    private void laps(Canvas c, long now) {
        List<Long> laps = clock.laps();
        if (clock.watch(now) == 0) {
            scroll.at = 0;
            return;
        }
        long least = Long.MAX_VALUE, most = Long.MIN_VALUE;
        for (long lap : laps) {
            least = Math.min(least, lap);
            most = Math.max(most, lap);
        }
        int count = laps.size() + 1;
        scroll.fit(count * ROW + Canvas.BOTTOM - END, Canvas.BOTTOM - LAPS);
        c.clip(LAPS, Canvas.BOTTOM);
        c.rect(Canvas.X + 4, LAPS - scroll.at, Canvas.WIDTH - 8, 0.25F, Canvas.LINE);
        for (int i = 0; i < count; i++) {
            float y = LAPS + i * ROW - scroll.at;
            if (y > Canvas.BOTTOM || y + ROW < LAPS) continue;
            int lap = count - i;
            long time = i == 0 ? clock.lap(now) : laps.get(lap - 1);
            // Only once there's something to compare.
            int color = i == 0 || laps.size() < 2 ? Canvas.INK : time == least ? Canvas.GREEN : time == most ? Canvas.RED : Canvas.INK;
            c.text(Canvas.say("lap", lap), Canvas.X + 4, y + ROW / 2 - 1.55F, 0.44F, color);
            Digits.right(c, Letters.REGULAR, Clock.exact(time), Canvas.RIGHT - 4, y + ROW / 2 - 1.55F, 0.44F, color);
            c.rect(Canvas.X + 4, y + ROW - 0.12F, Canvas.WIDTH - 8, 0.25F, Canvas.LINE);
        }
        c.clip();
    }
}
