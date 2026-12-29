package com.studiobing.ophone;

/** What the clock keeps showing in the island: the timer that ends first, an alarm that's been put off, and the stopwatch. */
final class ClockLives {
    private static final int ORANGE = 0xFFFF9F0A, DEEP = 0xFF573A0A, GRAY = 0xFF3A3A3C;

    private ClockLives() {
    }

    /** A number that changes all the time, so the island must not become wider and narrower with it. */
    private static float room(String text) {
        return Digits.width(Letters.SEMIBOLD, text) * 0.36F;
    }

    private static void number(Canvas c, String text, float right, float y) {
        Digits.right(c, Letters.SEMIBOLD, text, right, y + 0.85F, 0.36F, ORANGE);
    }

    /** What it is above its number, on the right, as Apple has it. */
    private static void large(Canvas c, String title, String number, float x, float y, float wide, float high) {
        float middle = y + high / 2 + 1.5F, right = x + wide - 5;
        c.right(c.fit(title, 0.38F, 34), right, middle - 5.6F, 0.38F, ORANGE);
        Digits.right(c, Letters.REGULAR, number, right, middle - 0.6F, 0.92F, ORANGE);
    }

    static final class Timers implements Island.Live {
        private final Phone phone;

        Timers(Phone phone) {
            this.phone = phone;
        }

        private Clock.Timer timer() {
            Clock.Timer first = null;
            for (Clock.Timer timer : phone.clock.timers()) if (first == null || first.paused() && !timer.paused()) first = timer;
            return first;
        }

        private String left() {
            Clock.Timer timer = timer();
            return timer == null ? "" : Clock.left(timer.left(System.currentTimeMillis()));
        }

        @Override
        public boolean on() {
            return !phone.clock.timers().isEmpty();
        }

        @Override
        public App app() {
            return App.CLOCK;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            c.mark(Canvas.Mark.TIMER, x, y, size, ORANGE);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            number(c, left(), right, y);
        }

        @Override
        public float room(Canvas c) {
            return ClockLives.room(left());
        }

        @Override
        public float high() {
            return 22;
        }

        @Override
        public void large(Canvas c, float x, float y, float wide, float high) {
            Clock.Timer timer = timer();
            if (timer == null) return;
            float middle = y + high / 2 + 1.5F;
            Island.button(c, timer.paused() ? Canvas.Mark.PLAY : Canvas.Mark.PAUSE, x + 9.5F, middle, 11, DEEP, ORANGE, () -> phone.clock.pause(timer, System.currentTimeMillis()));
            Island.button(c, Canvas.Mark.CROSS, x + 22, middle, 11, GRAY, Canvas.WHITE, () -> phone.clock.remove(timer));
            ClockLives.large(c, timer.label.isBlank() ? Canvas.say("control.timer") : timer.title(), left(), x, y, wide, high);
        }

        @Override
        public void tap(Phone phone) {
            phone.open(App.CLOCK, "timer");
        }
    }

    static final class Snooze implements Island.Live {
        private final Phone phone;

        Snooze(Phone phone) {
            this.phone = phone;
        }

        private String left() {
            Clock.Alarm alarm = phone.clock.snoozing();
            return alarm == null ? "" : Clock.left(Math.max(0, alarm.snoozed - System.currentTimeMillis()));
        }

        @Override
        public boolean on() {
            return phone.clock.snoozing() != null;
        }

        @Override
        public App app() {
            return App.CLOCK;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            c.mark(Canvas.Mark.ALARM, x, y, size, ORANGE);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            number(c, left(), right, y);
        }

        @Override
        public float room(Canvas c) {
            return ClockLives.room(left());
        }

        @Override
        public float high() {
            return 22;
        }

        @Override
        public void large(Canvas c, float x, float y, float wide, float high) {
            Clock.Alarm alarm = phone.clock.snoozing();
            if (alarm == null) return;
            Island.button(c, Canvas.Mark.CROSS, x + 9.5F, y + high / 2 + 1.5F, 11, GRAY, Canvas.WHITE, () -> phone.clock.awake(alarm));
            ClockLives.large(c, alarm.title(), left(), x, y, wide, high);
        }

        @Override
        public void tap(Phone phone) {
            phone.open(App.CLOCK, "alarm");
        }
    }

    static final class Watch implements Island.Live {
        private final Phone phone;

        Watch(Phone phone) {
            this.phone = phone;
        }

        private String time() {
            return Clock.length(phone.clock.watch(System.currentTimeMillis()));
        }

        @Override
        public boolean on() {
            return phone.clock.runs();
        }

        @Override
        public App app() {
            return App.CLOCK;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            c.mark(Canvas.Mark.STOPWATCH, x, y, size, ORANGE);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            number(c, time(), right, y);
        }

        @Override
        public float room(Canvas c) {
            return ClockLives.room(time());
        }

        @Override
        public float high() {
            return 22;
        }

        @Override
        public void large(Canvas c, float x, float y, float wide, float high) {
            Clock clock = phone.clock;
            float middle = y + high / 2 + 1.5F;
            Island.button(c, Canvas.Mark.STOP, x + 9.5F, middle, 11, DEEP, ORANGE, clock::watch);
            lap(c, x + 22, middle, clock);
            String title = clock.laps().isEmpty() ? Canvas.say("control.stopwatch") : Canvas.say("lap", clock.laps().size() + 1);
            ClockLives.large(c, title, time(), x, y, wide, high);
        }

        private static void lap(Canvas c, float x, float y, Clock clock) {
            boolean lit = c.lit(c.spot(x - 5.5F, y - 5.5F, 11, 11, clock::lap));
            c.disc(x, y, 5.5F, lit ? Canvas.mix(GRAY, Canvas.WHITE, 0.2F) : GRAY);
            c.boldCentered(Canvas.say("lap_button"), x, y - 1.25F, 0.36F, Canvas.WHITE);
        }

        @Override
        public void tap(Phone phone) {
            phone.open(App.CLOCK, "stopwatch");
        }
    }
}
