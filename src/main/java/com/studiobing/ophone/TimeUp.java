package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** What there is instead of an app whose time is up. The app itself waits behind it just as it was left, and comes back once somebody ignores the limit. */
final class TimeUp extends Page {
    private final Popup menu = new Popup();
    private final Keypad keypad = new Keypad();
    private ScreenTime.Why why;
    /** What the app should do as soon as it's open. */
    @Nullable String how;
    private long drawn = Util.getMeasuringTimeMs();

    TimeUp(Phone phone, App app, ScreenTime.Why why) {
        super(phone, app);
        this.why = why;
    }

    @Override
    void start(String how) {
        this.how = how;
    }

    @Override
    void closed() {
        menu.close();
        keypad.gone();
    }

    @Override
    boolean back() {
        return keypad.close() || menu.close();
    }

    @Override
    boolean narrow() {
        return true;
    }

    @Override
    boolean typing() {
        return keypad.isOpen();
    }

    @Override
    void type(String text) {
        keypad.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        return keypad.key(input);
    }

    private void ignore(ScreenTime.Way way) {
        ScreenTime screen = phone.screen;
        // The one minute is there to save what somebody was doing, so it's for everybody.
        if (way == ScreenTime.Way.MINUTE || !screen.coded()) screen.ignore(app, way);
        else keypad.open(Canvas.say("screentime.enter"), "", null, digits -> {
            if (!screen.opens(digits)) return false;
            screen.ignore(app, way);
            return true;
        });
    }

    private void ignore() {
        List<Popup.Choice> all = new ArrayList<>();
        if (phone.screen.spare(app)) all.add(new Popup.Choice(Canvas.Mark.TIMER, "screentime.minute", () -> ignore(ScreenTime.Way.MINUTE)));
        all.add(new Popup.Choice(Canvas.Mark.BELL, "screentime.quarter", () -> ignore(ScreenTime.Way.QUARTER)));
        all.add(new Popup.Choice(Canvas.Mark.HOURGLASS, why.limit() == null ? "screentime.ignore_down" : "screentime.today", () -> ignore(ScreenTime.Way.TODAY)));
        menu.open(Canvas.MIDDLE - 30, Canvas.END - 13, true, all);
    }

    /** Why it's closed, and until when. */
    private String text() {
        if (why.limit() == null) {
            var end = phone.screen.down();
            return end == null ? "" : Canvas.say("screentime.until", app.title(), Canvas.HOUR.format(end));
        }
        return Canvas.say("screentime.reached", why.limit().title(), ScreenTime.length((long) why.limit().minutes * ScreenTime.MINUTE));
    }

    @Override
    void draw(Canvas c) {
        long time = Util.getMeasuringTimeMs();
        float seconds = Math.min(0.1F, (time - drawn) / 1000F);
        drawn = time;
        ScreenTime.Why now = phone.screen.why(app);
        if (now != null) why = now;
        c.back();
        float y = Canvas.Y + 47;
        c.mark(Canvas.Mark.HOURGLASS, Canvas.MIDDLE - 9.5F, y, 19, Canvas.SOFT);
        c.boldCentered(Canvas.say(why.limit() == null ? "downtime" : "time_limit"), Canvas.MIDDLE, y + 24, 0.74F, Canvas.INK);
        y += 33;
        for (var line : c.wrap(text(), 0.43F, 60)) {
            c.centered(line, Canvas.MIDDLE, y, 0.43F, Canvas.SOFT);
            y += 5;
        }
        c.button(Canvas.say("ok"), Canvas.END - 28, Canvas.BLUE, phone::home);
        c.link(Canvas.say(why.limit() == null ? "screentime.ignore_down" : "screentime.ignore"), Canvas.END - 9.5F, this::ignore);
        menu.draw(c, seconds, true);
        keypad.draw(c, seconds);
    }
}
