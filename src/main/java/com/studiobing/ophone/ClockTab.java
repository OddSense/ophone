package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/** One of the four parts of the Clock app. It gets everything that happens on the page while it shows. */
abstract class ClockTab {
    /** Above the bar with the tabs, where buttons still have to be free. */
    static final float END = ClockPage.BAR - 1;
    final Phone phone;
    final Clock clock;
    final Page.Scroll scroll = new Page.Scroll();

    ClockTab(Phone phone) {
        this.phone = phone;
        clock = phone.clock;
    }

    abstract void draw(Canvas c, float seconds);

    /** What's on top of the page and its tabs. */
    void above(Canvas c, float seconds) {
    }

    /** It's not to be seen anymore. */
    void rest() {
    }

    boolean back() {
        return false;
    }

    boolean touches(Vector2f at) {
        return false;
    }

    void down(Vector2f at) {
    }

    void drag(Vector2f at) {
    }

    void up(Vector2f at) {
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return null;
    }

    void wheel(Vector2f at, double down) {
        slide((float) down * 14);
    }

    void across(double right) {
    }

    void slide(float by) {
        scroll.by(by);
    }

    boolean typing() {
        return false;
    }

    void type(String text) {
    }

    boolean key(KeyInput input) {
        return false;
    }

    /** A list that goes on below the bar at the bottom. */
    final void fit(float length) {
        scroll.fit(length + Canvas.BOTTOM - END + 3, Canvas.BOTTOM - Canvas.TOP);
    }

    static void nothing(Canvas c, String key) {
        c.lines(Canvas.say(key), 82, 0.6F, Canvas.SOFT);
    }
}
