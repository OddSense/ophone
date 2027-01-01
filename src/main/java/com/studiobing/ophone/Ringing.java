package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;

/** An alarm or a timer that has just gone off: all of the lock screen, or the island while the phone's in use. */
final class Ringing implements Island.Live {
    static final int ORANGE = 0xFFFF9F0A;
    private static final int GRAY = 0xFF3A3A3C;
    private final Phone phone;

    Ringing(Phone phone) {
        this.phone = phone;
    }

    @Override
    public boolean on() {
        return phone.clock.rings();
    }

    @Override
    public App app() {
        return App.CLOCK;
    }

    /** It has to be stopped, wherever somebody is. */
    @Override
    public boolean seen(@Nullable Page page) {
        return false;
    }

    private Clock.Ring ring() {
        return phone.clock.ring();
    }

    static Canvas.Mark mark(Clock.Ring ring) {
        return ring.alarm() != null ? Canvas.Mark.ALARM : Canvas.Mark.TIMER;
    }

    @Override
    public void lead(Canvas c, float x, float y, float size) {
        c.mark(mark(ring()), x, y, size, ORANGE);
    }

    @Override
    public void trail(Canvas c, float right, float y, float high) {
        c.boldRight(time(ring()), right, y + 0.85F, 0.36F, ORANGE);
    }

    @Override
    public float room(Canvas c) {
        return c.boldWidth(time(ring())) * 0.36F;
    }

    private static String time(Clock.Ring ring) {
        return ring.alarm() != null ? Canvas.TIME.format(LocalDateTime.now()) : "0:00";
    }

    @Override
    public float high() {
        return 20;
    }

    @Override
    public void large(Canvas c, float x, float y, float wide, float high) {
        Clock.Ring ring = ring();
        if (ring == null) return;
        Clock clock = phone.clock;
        boolean again = ring.alarm() == null, two = again || ring.alarm().snooze;
        float middle = y + high / 2 + 1.5F, right = x + wide - 9;
        c.mark(mark(ring), x + 4, middle - 4, 8, ORANGE);
        c.bold(c.boldFit(ring.title(), 0.46F, two ? 25 : 37), x + 14.5F, middle - 4.1F, 0.46F, Canvas.WHITE);
        c.text(under(ring), x + 14.5F, middle + 1.4F, 0.36F, 0xFF9A9AA2);
        Island.button(c, Canvas.Mark.CROSS, right, middle, 10, GRAY, Canvas.WHITE, clock::stop);
        if (two) Island.button(c, again ? Canvas.Mark.RELOAD : Canvas.Mark.BED, right - 12, middle, 10, ORANGE, Canvas.WHITE, () -> later(ring));
    }

    static String under(Clock.Ring ring) {
        if (ring.alarm() == null) return Clock.spoken(ring.timer().length);
        return ring.alarm().world ? Canvas.say("minecraft") : Canvas.HOUR.format(LocalDateTime.now());
    }

    private void later(Clock.Ring ring) {
        if (ring.alarm() == null) phone.clock.again(System.currentTimeMillis());
        else phone.clock.snooze(System.currentTimeMillis());
    }

    @Override
    public void tap(Phone phone) {
        phone.open(App.CLOCK, ring() != null && ring().alarm() == null ? "timer" : "alarm");
    }

    /** On top of the locked phone. */
    void whole(Canvas c) {
        Clock.Ring ring = ring();
        if (ring == null) return;
        c.cover();
        // Nothing else of the lock screen is there while it rings.
        phone.home.wallpaper(c);
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0x99000000, 0x73000000, 0xB3000000);
        LocalDateTime now = LocalDateTime.now();
        boolean alarm = ring.alarm() != null;
        c.mark(mark(ring), Canvas.MIDDLE - 5.5F, 29, 11, Canvas.WHITE);
        String title = ring.title(), time = alarm ? alarm(ring.alarm(), now) : Clock.spoken(ring.timer().length);
        float size = Math.min(2.1F, (Canvas.WIDTH - 10) / Letters.LIGHT.width(time));
        c.centered(Letters.LIGHT.of(time), Canvas.MIDDLE, 57 - 3.5F * size, size, Canvas.WHITE);
        c.boldCentered(c.boldFit(title, 0.62F, Canvas.WIDTH - 12), Canvas.MIDDLE, 69, 0.62F, Canvas.WHITE);
        boolean two = !alarm || ring.alarm().snooze;
        float wide = Math.min(Canvas.WIDTH - 14, Canvas.TABS), high = 17, y = Canvas.END - 9 - high;
        pill(c, Canvas.say("stop"), y, wide, high, two ? 0x4DFFFFFF : ORANGE, phone.clock::stop);
        if (two) pill(c, Canvas.say(alarm ? "snooze" : "repeat"), y - high - 4, wide, high, ORANGE, () -> later(ring));
    }

    /** In Minecraft it's another time. */
    private static String alarm(Clock.Alarm alarm, LocalDateTime now) {
        return alarm.world ? Canvas.TIME.format(java.time.LocalTime.of(alarm.minute / 60, alarm.minute % 60)) : Canvas.TIME.format(now);
    }

    private static void pill(Canvas c, String text, float y, float wide, float high, int color, Runnable action) {
        float x = Canvas.MIDDLE - wide / 2;
        boolean lit = c.lit(c.spot(x, y, wide, high, action));
        c.box(x, y, wide, high, high / 2, lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
        c.rim(x, y, wide, high, high / 2, 0.6F);
        c.boldCentered(text, Canvas.MIDDLE, y + high / 2 - 3.5F * 0.62F, 0.62F, Canvas.WHITE);
    }
}
