package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.LongConsumer;

/** Asks when something should be sent, up to two weeks from now, like an iPhone does. */
final class LaterSheet {
    private static final float HIGH = 64;
    private static final int DAYS = 15;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE, MMM d"), HALF = DateTimeFormatter.ofPattern("a");

    private final Pull pull = new Pull();
    private final Wheels wheels = new Wheels();
    private final Wheels.Column days, hours, minutes;
    private final Wheels.@Nullable Column half;
    private LocalDate today = LocalDate.now();
    private LongConsumer then = at -> {
    };
    private boolean open;

    LaterSheet() {
        days = wheels.add(DAYS, false, 2.5F, i -> i == 0 ? Canvas.say("today") : i == 1 ? Canvas.say("tomorrow") : DAY.format(today.plusDays(i)), "");
        hours = Canvas.HALVES ? wheels.add(12, true, 1, i -> String.valueOf(i == 0 ? 12 : i), "") : wheels.add(24, true, 1, Clock::two, "");
        minutes = wheels.add(60, true, 1, Clock::two, "");
        half = Canvas.HALVES ? wheels.add(2, false, 1, i -> HALF.format(LocalTime.of(i * 12, 0)), "") : null;
    }

    /** @param due what it's set to right now, or 0 for a while from now */
    void open(long due, LongConsumer then) {
        this.then = then;
        today = LocalDate.now();
        LocalDateTime at = due == 0 ? LocalDateTime.now().plusHours(1).withMinute(0) : LocalDateTime.ofInstant(Instant.ofEpochMilli(due), ZoneId.systemDefault());
        days.set((int) Math.clamp(at.toLocalDate().toEpochDay() - today.toEpochDay(), 0, DAYS - 1));
        hours.set(half == null ? at.getHour() : at.getHour() % 12);
        minutes.set(at.getMinute());
        if (half != null) half.set(at.getHour() / 12);
        open = true;
    }

    private long time() {
        return today.plusDays(days.value()).atTime(hours.value() + (half == null ? 0 : 12 * half.value()), minutes.value()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    boolean close() {
        boolean was = open;
        open = false;
        wheels.gone();
        return was;
    }

    boolean isOpen() {
        return open;
    }

    /** The same as in Messages on an iPhone: "Tomorrow 9:00 AM". */
    static String words(long due) {
        LocalDateTime at = LocalDateTime.ofInstant(Instant.ofEpochMilli(due), ZoneId.systemDefault());
        long far = at.toLocalDate().toEpochDay() - LocalDate.now().toEpochDay();
        return (far <= 0 ? Canvas.say("today") : far == 1 ? Canvas.say("tomorrow") : DAY.format(at)) + " " + Canvas.HOUR.format(at);
    }

    Page.@Nullable Sheet sheet(Vector2f from) {
        return wheels.has(from) ? null : Page.sheet(pull, HIGH, still -> open = still);
    }

    boolean touches(Vector2f at) {
        return open && wheels.has(at);
    }

    void down(Vector2f at) {
        wheels.down(at);
    }

    void drag(Vector2f at) {
        wheels.drag(at);
    }

    void up(Vector2f at) {
        wheels.up(at);
    }

    void wheel(Vector2f at, double down) {
        if (wheels.has(at)) wheels.wheel(at, down);
    }

    private void done() {
        long at = time();
        if (at <= System.currentTimeMillis()) return;
        close();
        then.accept(at);
    }

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        if (pull.part < 0.004F) {
            wheels.gone();
            return;
        }
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x59 * pull.part) << 24);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.BOTTOM - HIGH - Canvas.Y, this::close);
        float top = Canvas.BOTTOM - HIGH;
        c.lower((1 - pull.part) * HIGH, () -> {
            c.box(Canvas.X, top, Canvas.WIDTH, HIGH + 12, 8.5F, Canvas.isDark() ? 0xFF1C1C1E : Canvas.WHITE);
            c.box(Canvas.MIDDLE - 5, top + 1.8F, 10, 1, 0.5F, Canvas.FAINT);
            c.boldCentered(Canvas.say("send_later"), Canvas.MIDDLE, top + 5.6F, 0.48F, Canvas.INK);
            c.glassMark(Canvas.Mark.CROSS, Canvas.X + 8.5F, top + 7.5F, 9, this::close);
            boolean can = time() > System.currentTimeMillis(), lit = c.lit(c.spot(Canvas.RIGHT - 14, top + 2, 11, 11, this::done));
            c.disc(Canvas.RIGHT - 8.5F, top + 7.5F, 4.5F, !can ? Canvas.GRAY : lit ? Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.2F) : Canvas.BLUE);
            c.mark(Canvas.Mark.CHECK, Canvas.RIGHT - 11.2F, top + 4.8F, 5.4F, can ? Canvas.WHITE : Canvas.SOFT);
            wheels.draw(c, Canvas.X + 3, top + 17, Canvas.WIDTH - 6, seconds);
        });
    }
}
