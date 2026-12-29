package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** The list of alarms. Pressing one, or the plus, brings up the sheet to change it. */
final class AlarmsTab extends ClockTab {
    private static final float ROW = 22.4F;
    private static final DateTimeFormatter HALF = DateTimeFormatter.ofPattern("a");
    private final Swipe swipe = new Swipe(scroll);
    private final AlarmTray editor;
    private boolean edits;
    private float room;

    AlarmsTab(Phone phone) {
        super(phone);
        editor = new AlarmTray(clock);
    }

    @Override
    void rest() {
        edits = false;
        swipe.rest();
        editor.rest();
    }

    @Override
    boolean back() {
        if (editor.back()) return true;
        if (!edits) return false;
        edits = false;
        swipe.rest();
        return true;
    }

    @Override
    boolean touches(Vector2f at) {
        return editor.shows() ? editor.touches(at) : swipe.touches(at);
    }

    @Override
    void down(Vector2f at) {
        if (editor.shows()) editor.wheels.down(at);
        else swipe.down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (editor.shows()) editor.wheels.drag(at);
        else swipe.drag(at);
    }

    @Override
    void up(Vector2f at) {
        if (editor.shows()) editor.wheels.up(at);
        else swipe.up(at);
    }

    @Override
    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return editor.sheet(from, down);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (editor.touches(at)) editor.wheels.wheel(at, down);
        else super.wheel(at, down);
    }

    @Override
    void slide(float by) {
        (editor.shows() ? editor.scroll() : scroll).by(by);
    }

    @Override
    boolean typing() {
        return editor.typing();
    }

    @Override
    void type(String text) {
        editor.label.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        return editor.key(input);
    }

    // ---------------------------------------------------------------- the list

    @Override
    void draw(Canvas c, float seconds) {
        room = Phone.toward(room, edits ? 1 : 0, seconds * 16);
        List<Clock.Alarm> all = clock.alarms();
        if (all.isEmpty()) edits = false;
        float y = Head.LIST - scroll.at;
        c.clip(Head.UNDER, Canvas.BOTTOM);
        swipe.begin(Head.UNDER, END);
        Head.large(c, Canvas.say("clock.alarms"), scroll.at);
        if (!all.isEmpty()) c.rect(Canvas.X + 4, y, Canvas.WIDTH - 4, 0.25F, Canvas.LINE);
        for (Clock.Alarm alarm : all) {
            float top = y;
            swipe.row(c, alarm, top, ROW, () -> editor.open(alarm), () -> clock.remove(alarm), () -> row(c, alarm, top));
            y += ROW;
        }
        fit(y + scroll.at - Canvas.TOP);
        c.clip();
        if (all.isEmpty()) nothing(c, "no_alarms");
        Head.over(c, Canvas.say("clock.alarms"), scroll.at, Canvas.BACK);
        if (!all.isEmpty()) Pieces.word(c, Canvas.say(edits ? "done" : "edit"), Canvas.X + 3.3F, Pieces.LINE, edits ? Canvas.ORANGE : Canvas.INK, () -> {
            edits = !edits;
            swipe.rest();
        });
        c.titleButton(Canvas.Mark.PLUS, true, () -> editor.open(null));
    }

    private void row(Canvas c, Clock.Alarm alarm, float y) {
        float left = Canvas.X + 4 + room * 8.5F, large = 1.42F, small = 0.72F, base = y + 14.2F;
        if (room > 0.02F) Pieces.minus(c, Canvas.X - 5 + room * 12, y + ROW / 2, () -> swipe.show(alarm));
        int ink = alarm.on || alarm.snoozed > 0 ? Canvas.INK : Canvas.SOFT;
        LocalTime at = LocalTime.of(alarm.minute / 60, alarm.minute % 60);
        String time = Canvas.TIME.format(at);
        c.text(Letters.LIGHT.of(time), left, base - 7 * large, large, ink);
        if (Canvas.HALVES) c.text(HALF.format(at), left + Letters.LIGHT.width(time) * large + 1.2F, base - 7 * small, small, ink);
        String under = alarm.title(), repeats = alarm.repeats();
        if (alarm.world) under += ", " + Canvas.say("minecraft");
        if (!repeats.isEmpty()) under += ", " + repeats;
        c.text(c.fit(under, 0.38F, Canvas.RIGHT - 4 - left), left, y + 16.8F, 0.38F, ink);
        if (room < 0.5F) {
            c.spot(Canvas.RIGHT - 18, y + 2, 18, 14, () -> clock.turn(alarm));
            c.toggle(Canvas.RIGHT - 16.6F, y + 6.4F, alarm.on);
        } else c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - 8, y + ROW / 2 - 2, 4, Canvas.FAINT);
        c.rect(Canvas.X + 4, y + ROW - 0.12F, Canvas.WIDTH - 4, 0.25F, Canvas.LINE);
    }

    @Override
    void above(Canvas c, float seconds) {
        editor.draw(c, seconds);
    }
}
