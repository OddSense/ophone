package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/** What's in the line above the clock of the lock screen: the date, and what comes after it. */
enum LockLine {
    DATE(null), WEATHER(null), EVENT(Canvas.Mark.CALENDAR), ALARM(Canvas.Mark.ALARM), BATTERY(Canvas.Mark.BATTERY), POSITION(Canvas.Mark.PIN), DAY(Canvas.Mark.CUBE);

    private static final DateTimeFormatter WHOLE = DateTimeFormatter.ofPattern("EEE MMM d"), SHORT = DateTimeFormatter.ofPattern("EEE d");
    private final Canvas.@Nullable Mark mark;

    LockLine(Canvas.@Nullable Mark mark) {
        this.mark = mark;
    }

    /** What comes after the date, or null for nothing, also if there's nothing to tell. */
    private @Nullable String after(Phone phone) {
        var player = MinecraftClient.getInstance().player;
        return switch (this) {
            case DATE -> null;
            case WEATHER -> phone.degrees(phone.weather.now().warm);
            case EVENT -> {
                String[] next = DayWidgets.soon(phone);
                yield next == null ? null : next[0];
            }
            case ALARM -> {
                Clock.Alarm next = phone.clock.soonest();
                yield next == null ? null : LocalTime.of(next.minute / 60, next.minute % 60).format(Canvas.TIME);
            }
            case BATTERY -> Math.round(phone.look().charge) + "%";
            case POSITION -> player == null ? null : player.getBlockX() + " " + player.getBlockZ();
            case DAY -> player == null ? null : Canvas.say("day", player.getEntityWorld().getTimeOfDay() / 24000 + 1);
        };
    }

    /** @param choice whether it's one to choose from, so it also tells what it would be with nothing to tell */
    void draw(Canvas c, Phone phone, float middle, float y, float size, int color, boolean choice) {
        String after = after(phone);
        if (after == null && choice && this != DATE) after = Canvas.say(this == EVENT ? "no_events" : this == ALARM ? "no_alarms" : "none");
        String date = (after == null ? WHOLE : SHORT).format(LocalDateTime.now());
        if (after == null) {
            write(c, date, middle - c.boldWidth(date) * size / 2, y, size, color);
            return;
        }
        float icon = 8.6F * size, gap = 2.6F * size, first = c.boldWidth(date) * size;
        String shown = c.boldFit(after, size, 50 - first - icon);
        float wide = first + gap + icon + gap * 0.7F + c.boldWidth(shown) * size, x = middle - wide / 2;
        write(c, date, x, y, size, color);
        x += first + gap;
        c.mark(mark == null ? LockWidgets.mark(phone.weather.now().sky) : mark, x, y - 0.8F * size, icon, color);
        write(c, shown, x + icon + gap * 0.7F, y, size, color);
    }

    /** With only as much shade as it takes to read it on something bright. */
    private static void write(Canvas c, String text, float x, float y, float size, int color) {
        c.bold(text, x, y + 0.18F, size, (color >>> 24) / 5 << 24);
        c.bold(text, x, y, size, color);
    }
}
