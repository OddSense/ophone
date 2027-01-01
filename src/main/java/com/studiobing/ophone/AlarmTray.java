package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/** The sheet that adds an alarm or changes one. Nothing about the alarm changes until it's confirmed. */
final class AlarmTray {
    private enum Part { MAIN, REPEAT, SOUND }

    /** Times in Minecraft that everybody knows, as minutes of the day. */
    private static final String[] KNOWN = {"sunrise", "noon", "sunset", "night", "midnight"};
    static final int[] TIMES = {5 * 60 + 12, 12 * 60, 18 * 60 + 47, 19 * 60 + 11, 0};

    private final Clock clock;
    private final Tray tray = new Tray();
    final Wheels wheels = new Wheels();
    private final Wheels.Column hours, minutes, half;
    final Field label = new Field(30);
    private final Page.Scroll main = new Page.Scroll(), deep = new Page.Scroll();
    private final Slide slide = new Slide();
    private Part part = Part.MAIN, before = Part.MAIN;
    /** What's being changed, or null for a new one, and what it's going to be. */
    private Clock.@Nullable Alarm of;
    private Clock.Alarm wanted = new Clock.Alarm();

    AlarmTray(Clock clock) {
        this.clock = clock;
        label.accent = Canvas.ORANGE;
        hours = Canvas.HALVES ? wheels.add(12, true, 1, i -> String.valueOf(i == 0 ? 12 : i), "") : wheels.add(24, true, 1, Clock::two, "");
        minutes = wheels.add(60, true, 1, Clock::two, "");
        half = Canvas.HALVES ? wheels.add(2, false, 1, i -> LocalTime.of(i * 12, 0).format(java.time.format.DateTimeFormatter.ofPattern("a")), "") : null;
    }

    void open(Clock.@Nullable Alarm alarm) {
        of = alarm;
        wanted = alarm == null ? new Clock.Alarm() : alarm.copy();
        if (alarm == null) {
            // As an iPhone does, it starts with what time it is.
            LocalTime now = LocalTime.now();
            wanted.minute = now.getHour() * 60 + now.getMinute();
        }
        label.set(wanted.label, false);
        label.focused = false;
        part = before = Part.MAIN;
        slide.stop();
        main.at = 0;
        turn(wanted.minute, true);
        tray.open();
    }

    private void turn(int minute, boolean now) {
        int hour = minute / 60;
        int[] to = {Canvas.HALVES ? hour % 12 : hour, minute % 60, hour / 12};
        Wheels.Column[] all = {hours, minutes, half};
        for (int i = 0; i < 3; i++) {
            if (all[i] == null) continue;
            if (now) all[i].set(to[i]);
            else all[i].spin(to[i]);
        }
    }

    private int minute() {
        return (hours.value() + (half == null ? 0 : half.value() * 12)) * 60 + minutes.value();
    }

    void rest() {
        tray.gone();
        label.focused = false;
        clock.quiet();
    }

    boolean shows() {
        return tray.shows();
    }

    private void go(Part to) {
        before = part;
        part = to;
        deep.at = 0;
        label.focused = false;
        clock.quiet();
        slide.go(to != Part.MAIN);
    }

    boolean back() {
        if (!tray.isOpen()) return false;
        if (part != Part.MAIN) go(Part.MAIN);
        else close();
        return true;
    }

    private void close() {
        label.focused = false;
        tray.close();
    }

    private void keep() {
        wanted.minute = minute();
        wanted.label = label.text.strip();
        wanted.on = true;
        Clock.Alarm alarm = of == null ? new Clock.Alarm() : of;
        alarm.take(wanted);
        clock.set(alarm, System.currentTimeMillis());
        close();
    }

    // ---------------------------------------------------------------- the finger and the keys

    boolean touches(Vector2f at) {
        return tray.rests() && part == Part.MAIN && !slide.moves() && at.y > Tray.LIST && wheels.has(at);
    }

    Page.Scroll scroll() {
        return part == Part.MAIN ? main : deep;
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return tray.sheet(from, down, from.y > Tray.LIST && scroll().at > 0);
    }

    boolean typing() {
        return tray.isOpen() && label.focused;
    }

    boolean key(KeyInput input) {
        if (!typing()) return false;
        if (input.isEnter()) label.focused = false;
        else label.key(input);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        if (!tray.shows()) return;
        tray.draw(c, seconds, () -> {
            Part now = part, was = before;
            wheels.gone();
            slide.draw(c, () -> part(c, was, seconds), () -> part(c, now, seconds));
        });
        if (!tray.shows()) clock.quiet();
    }

    private void part(Canvas c, Part which, float seconds) {
        c.box(Canvas.X, Tray.TOP, Canvas.WIDTH, Canvas.BOTTOM - Tray.TOP, 8.5F, Canvas.GROUND);
        Page.Scroll scroll = which == Part.MAIN ? main : deep;
        c.clip(Tray.LIST - 1, Canvas.BOTTOM);
        float start = Tray.LIST + 1 - scroll.at;
        Rows r = new Rows(c, start);
        switch (which) {
            case MAIN -> main(r, seconds);
            case REPEAT -> {
                r.card(7);
                for (DayOfWeek day : Calendar.week()) {
                    int bit = 1 << day.ordinal();
                    r.check(Canvas.say("every", day.getDisplayName(TextStyle.FULL, Locale.getDefault())), wanted.has(day), () -> wanted.days ^= bit);
                }
                r.end();
            }
            case SOUND -> sounds(r, wanted.chime, chime -> {
                wanted.chime = chime;
                clock.hear(chime);
            });
        }
        scroll.fit(r.y - start + 5, Canvas.BOTTOM - Tray.LIST);
        c.clip();
        switch (which) {
            case MAIN -> tray.bar(c, Canvas.say(of == null ? "add_alarm" : "edit_alarm"), Canvas.Mark.CROSS, this::close, true, Canvas.ORANGE, this::keep);
            case REPEAT -> tray.bar(c, Canvas.say("repeat"), Canvas.Mark.BACK, () -> go(Part.MAIN), false, 0, null);
            case SOUND -> tray.bar(c, Canvas.say("sound"), Canvas.Mark.BACK, () -> go(Part.MAIN), false, 0, null);
        }
    }

    static void sounds(Rows r, int on, java.util.function.IntConsumer choose) {
        r.card(Chimes.COUNT);
        for (int i = 0; i < Chimes.COUNT; i++) {
            int one = i;
            r.check(Chimes.title(i), i == on, () -> choose.accept(one));
        }
        r.end();
    }

    private void main(Rows r, float seconds) {
        Canvas c = r.c;
        Pieces.choices(c, List.of(Canvas.say("real_time"), Canvas.say("minecraft")), wanted.world ? 1 : 0, Rows.LEFT, r.y, Rows.WIDE, which -> {
            if (wanted.world == (which == 1)) return;
            wanted.world = which == 1;
            wanted.days = 0;
            if (wanted.world) turn(TIMES[0], false);
        });
        r.y += 11;
        wheels.draw(c, Rows.LEFT + 4, r.y, Rows.WIDE - 8, seconds);
        r.y += Wheels.HIGH + 2;
        if (wanted.world) {
            known(c, Rows.LEFT, r.y, Rows.WIDE, minute(), Canvas.ORANGE, Canvas.CARD, time -> turn(time, false));
            r.y += 11.5F;
        }
        r.card(4);
        if (wanted.world) r.toggle(null, 0, Canvas.say("every_day"), wanted.days != 0, () -> wanted.days = wanted.days == 0 ? Clock.EVERY : 0);
        else {
            String repeats = wanted.repeats();
            r.more(null, 0, Canvas.say("repeat"), repeats.isEmpty() ? Canvas.say("never") : repeats, () -> go(Part.REPEAT));
        }
        c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, () -> label.focused = true);
        label.beside(c, Rows.RIGHT - 3.6F, r.y + Rows.ROW / 2 - 1.4F, 38, 0.4F, Canvas.say("control.alarm"));
        r.fact(Canvas.say("label"), "").more(null, 0, Canvas.say("sound"), Chimes.title(wanted.chime), () -> go(Part.SOUND))
            .toggle(null, 0, Canvas.say("snooze"), wanted.snooze, () -> wanted.snooze = !wanted.snooze).end();
        if (of == null) return;
        Clock.Alarm alarm = of;
        r.card(1);
        boolean lit = c.lit(c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, () -> {
            clock.remove(alarm);
            close();
        }));
        if (lit) c.box(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, Rows.ROUND, Canvas.GRAY);
        c.centered(Canvas.say("delete_alarm"), Canvas.MIDDLE, r.y + Rows.ROW / 2 - 1.4F, 0.42F, Canvas.RED);
        r.end();
    }

    /** Buttons for the times that everybody knows. */
    static void known(Canvas c, float x, float y, float wide, int on, int color, int back, java.util.function.IntConsumer choose) {
        float gap = 1.4F, size = Math.min(0.33F, wide * 0.0051F), all = 0, spare;
        for (String key : KNOWN) all += c.width(Canvas.say(key)) * size;
        spare = (wide - all - gap * (KNOWN.length - 1)) / KNOWN.length;
        for (int i = 0; i < KNOWN.length; i++) {
            int time = TIMES[i];
            String text = Canvas.say(KNOWN[i]);
            float each = c.width(text) * size + spare;
            boolean chosen = on == time, lit = c.lit(c.spot(x, y, each, 7.5F, () -> choose.accept(time)));
            c.box(x, y, each, 7.5F, 3.75F, chosen ? color : lit ? Canvas.GRAY : back);
            if (chosen) c.boldCentered(text, x + each / 2, y + 3.75F - 3.5F * size, size * 0.97F, Canvas.WHITE);
            else c.centered(text, x + each / 2, y + 3.75F - 3.5F * size, size, Canvas.INK);
            x += each + gap;
        }
    }
}
