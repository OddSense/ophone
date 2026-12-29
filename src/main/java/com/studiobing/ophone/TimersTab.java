package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Timers that run, and what's needed to start another one. As long as none does, that's all of the page, and later it's a sheet. */
final class TimersTab extends ClockTab {
    private static final float ROW = 22.4F, KEY = 9;
    /** In minutes. */
    private static final int[] PRESETS = {1, 3, 5, 10, 15, 20, 30, 60};

    private final Swipe swipe = new Swipe(scroll);
    private final Wheels wheels = new Wheels();
    private final Wheels.Column hours, minutes, seconds;
    private final Field label = new Field(30);
    private final Page.Scroll list = new Page.Scroll();
    private final Tray tray = new Tray(), sounds = new Tray();
    private boolean edits;
    private float room;

    TimersTab(Phone phone) {
        super(phone);
        label.accent = Canvas.ORANGE;
        hours = wheels.add(24, true, 1.05F, String::valueOf, Canvas.say("wheel.hours"));
        minutes = wheels.add(60, true, 1, String::valueOf, Canvas.say("wheel.minutes"));
        seconds = wheels.add(60, true, 0.95F, String::valueOf, Canvas.say("wheel.seconds"));
        minutes.set(15);
    }

    private long length() {
        return ((hours.value() * 60L + minutes.value()) * 60 + seconds.value()) * 1000;
    }

    private void start() {
        if (length() == 0) return;
        clock.start(length(), label.text, clock.chime(), System.currentTimeMillis());
        label.set("", false);
        label.focused = false;
        scroll.at = 0;
        tray.close();
    }

    private void start(long length, String name, int chime) {
        clock.start(length, name, chime, System.currentTimeMillis());
        scroll.at = 0;
        tray.close();
    }

    @Override
    void rest() {
        edits = label.focused = false;
        swipe.rest();
        tray.gone();
        sounds.gone();
        clock.quiet();
    }

    @Override
    boolean back() {
        if (sounds.isOpen()) sounds.close();
        else if (tray.isOpen()) tray.close();
        else if (edits) edits = false;
        else return false;
        clock.quiet();
        label.focused = false;
        swipe.rest();
        return true;
    }

    // ---------------------------------------------------------------- the finger and the keys

    private boolean spins(Vector2f at) {
        return !sounds.shows() && (!tray.shows() && at.y > Head.UNDER && at.y < END || tray.rests()) && wheels.has(at);
    }

    @Override
    boolean touches(Vector2f at) {
        return spins(at) || !tray.shows() && !sounds.shows() && swipe.touches(at);
    }

    @Override
    void down(Vector2f at) {
        if (spins(at)) wheels.down(at);
        else swipe.down(at);
    }

    @Override
    void drag(Vector2f at) {
        if (wheels.held()) wheels.drag(at);
        else swipe.drag(at);
    }

    @Override
    void up(Vector2f at) {
        if (wheels.held()) wheels.up(at);
        else swipe.up(at);
    }

    @Override
    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return sounds.shows() ? sounds.sheet(from, down, false) : tray.sheet(from, down, from.y > Tray.LIST && list.at > 0);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (spins(at)) wheels.wheel(at, down);
        else super.wheel(at, down);
    }

    @Override
    void slide(float by) {
        if (!sounds.shows()) (tray.shows() ? list : scroll).by(by);
    }

    @Override
    boolean typing() {
        return label.focused && !sounds.shows();
    }

    @Override
    void type(String text) {
        label.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (!typing()) return false;
        if (input.isEnter()) label.focused = false;
        else label.key(input);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c, float passed) {
        List<Clock.Timer> timers = clock.timers();
        List<Clock.Recent> recents = clock.recents();
        if (timers.isEmpty() && recents.isEmpty()) edits = false;
        room = Phone.toward(room, edits ? 1 : 0, passed * 16);
        long now = System.currentTimeMillis();
        wheels.gone();
        float y = Head.LIST - scroll.at;
        c.clip(Head.UNDER, Canvas.BOTTOM);
        swipe.begin(Head.UNDER, END);
        Head.large(c, Canvas.say("clock.timers"), scroll.at);
        if (timers.isEmpty()) y = setter(c, y, passed);
        else {
            c.rect(Canvas.X + 4, y, Canvas.WIDTH - 4, 0.25F, Canvas.LINE);
            for (Clock.Timer timer : List.copyOf(timers)) {
                float top = y;
                swipe.row(c, timer, top, ROW, null, () -> clock.remove(timer), () -> running(c, timer, now, top));
                y += ROW;
            }
            y += 5;
        }
        if (!recents.isEmpty()) {
            c.bold(Canvas.say("recents"), Canvas.X + 4, y + 1, 0.56F, Canvas.INK);
            y += 8.5F;
            c.rect(Canvas.X + 4, y, Canvas.WIDTH - 4, 0.25F, Canvas.LINE);
            for (Clock.Recent recent : List.copyOf(recents)) {
                float top = y;
                swipe.row(c, recent, top, ROW, null, () -> clock.remove(recent), () -> recent(c, recent, top));
                y += ROW;
            }
        }
        fit(y + scroll.at - Canvas.TOP);
        c.clip();
        Head.over(c, Canvas.say("clock.timers"), scroll.at, Canvas.BACK);
        if (!timers.isEmpty() || !recents.isEmpty()) Pieces.word(c, Canvas.say(edits ? "done" : "edit"), Canvas.X + 3.3F, Pieces.LINE, edits ? Canvas.ORANGE : Canvas.INK, () -> {
            edits = !edits;
            swipe.rest();
        });
        if (!timers.isEmpty()) c.titleButton(Canvas.Mark.PLUS, true, () -> {
            list.at = 0;
            tray.open();
        });
    }

    /** The wheels, both buttons, and what else can be said about a timer. */
    private float setter(Canvas c, float y, float passed) {
        wheels.draw(c, Canvas.X + 4, y, Canvas.WIDTH - 8, passed);
        y += Wheels.HIGH + 3 + KEY;
        int gray = Canvas.isDark() ? 0xFF2C2C2E : 0xFFE9E9EB;
        boolean sheet = tray.shows(), ready = length() > 0;
        Pieces.round(c, Canvas.say("cancel"), Canvas.X + 5 + KEY, y, KEY, gray, sheet ? Canvas.INK : Canvas.FAINT, sheet ? tray::close : null);
        int green = ready ? Canvas.GREEN : Canvas.FAINT;
        Pieces.round(c, Canvas.say("start"), Canvas.RIGHT - 5 - KEY, y, KEY, ready ? WatchTab.tint(green) : gray, green, ready ? this::start : null);
        Rows r = new Rows(c, y + KEY + 4);
        // A page has no gray ground, so in the light look its card is gray itself.
        int card = Canvas.CARD;
        if (!sheet && !Canvas.isDark()) Canvas.CARD = 0xFFF2F2F7;
        r.card(2);
        Canvas.CARD = card;
        c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, () -> label.focused = true);
        label.beside(c, Rows.RIGHT - 3.6F, r.y + Rows.ROW / 2 - 1.4F, 38, 0.4F, Canvas.say("control.timer"));
        r.fact(Canvas.say("label"), "").more(null, 0, Canvas.say("when_done"), Chimes.title(clock.chime()), () -> {
            label.focused = false;
            sounds.open();
        }).end();
        y = r.y + 1;
        c.bold(Canvas.say("presets"), Canvas.X + 4, y, 0.5F, Canvas.INK);
        y += 7;
        float gap = 2, wide = (Rows.WIDE - 3 * gap) / 4, high = 11;
        for (int i = 0; i < PRESETS.length; i++) {
            long length = PRESETS[i] * Clock.MINUTE;
            float x = Rows.LEFT + i % 4 * (wide + gap), top = y + i / 4 * (high + gap);
            boolean lit = c.lit(c.spot(x, top, wide, high, () -> start(length, "", clock.chime())));
            c.box(x, top, wide, high, high / 2, lit ? Canvas.GRAY : sheet ? Canvas.CARD : Canvas.FILL);
            c.centered(Clock.spoken(length), x + wide / 2, top + high / 2 - 1.4F, 0.4F, Canvas.ORANGE);
        }
        return y + 2 * (high + gap) + 4;
    }

    private void lead(Canvas c, Object what, float y) {
        if (room > 0.02F) Pieces.minus(c, Canvas.X - 5 + room * 12, y + ROW / 2, () -> swipe.show(what));
    }

    private void running(Canvas c, Clock.Timer timer, long now, float y) {
        lead(c, timer, y);
        float left = Canvas.X + 4 + room * 8.5F, middle = y + ROW / 2, right = Canvas.RIGHT - 11.5F;
        long rest = timer.left(now);
        String time = Clock.left(rest);
        float size = Math.min(1.42F, 44 / Digits.width(Letters.LIGHT, time));
        int ink = timer.paused() ? Canvas.SOFT : Canvas.INK;
        Digits.draw(c, Letters.LIGHT, time, left, y + 14.2F - 7 * size, size, ink);
        c.text(c.fit(timer.title(), 0.38F, 44), left, y + 16.8F, 0.38F, ink);
        part(c, right, middle, 7, 0.95F, (float) rest / timer.length);
        c.spot(right - 8.5F, middle - 8.5F, 17, 17, () -> clock.pause(timer, System.currentTimeMillis()));
        c.mark(timer.paused() ? Canvas.Mark.PLAY : Canvas.Mark.PAUSE, right - 2.9F, middle - 2.9F, 5.8F, Canvas.ORANGE);
        c.rect(Canvas.X + 4, y + ROW - 0.12F, Canvas.WIDTH - 4, 0.25F, Canvas.LINE);
    }

    /** What's left of it as part of a circle, without steps. */
    private static void part(Canvas c, float x, float y, float radius, float wide, float part) {
        int count = 48;
        for (int i = 0; i < count; i++) arc(c, x, y, radius, (float) i / count, (i + 1.1F) / count, wide, Canvas.isDark() ? 0xFF2C2C2E : 0xFFE9E9EB);
        for (int i = 0; i < count; i++) {
            float from = Math.max(1 - part, (float) i / count), to = (i + 1F) / count;
            if (to > from) arc(c, x, y, radius, from, Math.min(1, to + 0.002F), wide, Canvas.ORANGE);
        }
    }

    private static void arc(Canvas c, float x, float y, float radius, float from, float to, float wide, int color) {
        double a = Math.PI * 2 * from, b = Math.PI * 2 * to;
        c.line(x + (float) Math.sin(a) * radius, y - (float) Math.cos(a) * radius, x + (float) Math.sin(b) * radius, y - (float) Math.cos(b) * radius, wide, color);
    }

    private void recent(Canvas c, Clock.Recent recent, float y) {
        lead(c, recent, y);
        float left = Canvas.X + 4 + room * 8.5F, right = Canvas.RIGHT - 11.5F, middle = y + ROW / 2, size = 1.42F;
        String time = Clock.length(recent.length);
        size = Math.min(size, 44 / Letters.LIGHT.width(time));
        c.text(Letters.LIGHT.of(time), left, y + 14.2F - 7 * size, size, Canvas.INK);
        c.text(c.fit(recent.label.isBlank() ? Clock.spoken(recent.length) : recent.label, 0.38F, 44), left, y + 16.8F, 0.38F, Canvas.SOFT);
        boolean lit = c.lit(c.spot(right - 8.5F, middle - 8.5F, 17, 17, () -> start(recent.length, recent.label, recent.chime)));
        c.disc(right, middle, 7, lit ? Canvas.mix(WatchTab.tint(Canvas.GREEN), Canvas.GREEN, 0.2F) : WatchTab.tint(Canvas.GREEN));
        c.mark(Canvas.Mark.PLAY, right - 2.9F, middle - 2.9F, 5.8F, Canvas.GREEN);
        c.rect(Canvas.X + 4, y + ROW - 0.12F, Canvas.WIDTH - 4, 0.25F, Canvas.LINE);
    }

    @Override
    void above(Canvas c, float passed) {
        if (tray.shows()) tray.draw(c, passed, () -> {
            c.clip(Tray.LIST - 1, Canvas.BOTTOM);
            float start = Tray.LIST + 1 - list.at, end = setter(c, start, passed);
            list.fit(end - start + 3, Canvas.BOTTOM - Tray.LIST);
            c.clip();
            tray.bar(c, Canvas.say("new_timer"), Canvas.Mark.CROSS, null, false, 0, null);
        });
        if (!sounds.shows()) return;
        sounds.draw(c, passed, () -> {
            Rows r = new Rows(c, Tray.LIST + 1);
            AlarmTray.sounds(r, clock.chime(), chime -> {
                clock.chime(chime);
                clock.hear(chime);
            });
            sounds.bar(c, Canvas.say("when_done"), Canvas.Mark.CROSS, () -> {
                sounds.close();
                clock.quiet();
            }, false, 0, null);
        });
    }
}
