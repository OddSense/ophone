package com.studiobing.ophone;

import net.minecraft.util.Util;

import java.util.function.IntConsumer;

/** Pages next to each other, or below each other, that stay with the finger, like days and months. Whoever uses it knows which one is in the middle. */
final class Pager {
    /** How far a finger goes from one to the next. */
    private final float room;
    /** How far it is from there, in pages, and more is toward the next one. */
    private float part;
    private boolean held;
    private float last, speed;
    private long before;

    Pager(float room) {
        this.room = room;
    }

    boolean held() {
        return held;
    }

    void grab(float at) {
        held = true;
        last = at;
        speed = 0;
        before = Util.getMeasuringTimeMs();
    }

    void drag(float at) {
        if (!held) return;
        long now = Util.getMeasuringTimeMs();
        float by = last - at;
        if (now > before) {
            speed += (by / (now - before) - speed) * 0.5F;
            before = now;
        }
        part = Math.clamp(part + by / room, -1, 1);
        last = at;
    }

    /** @return how many pages further it is now */
    int let() {
        if (!held) return 0;
        held = false;
        boolean quick = Util.getMeasuringTimeMs() - before < 90 && Math.abs(speed) > Pull.FLICK;
        int by = quick ? speed > 0 ? part > 0 ? 1 : 0 : part < 0 ? -1 : 0 : part > 0.35F ? 1 : part < -0.35F ? -1 : 0;
        part -= by;
        return by;
    }

    /** Another one is in the middle now, and it comes in from its side. */
    void turn(int by) {
        part = -Integer.signum(by);
    }

    void go(float seconds) {
        if (!held) part = Phone.toward(part, 0, seconds * 13);
    }

    boolean moves() {
        return held || part != 0;
    }

    float part() {
        return part;
    }

    /** Next to each other, as wide as the glass. @param draw gets how many pages further each one is */
    void draw(Canvas c, IntConsumer draw) {
        for (int i = -1; i <= 1; i++) {
            float far = (i - part) * Canvas.WIDTH;
            if (Math.abs(far) >= Canvas.WIDTH - 0.01F) continue;
            if (far == 0) {
                draw.accept(i);
                continue;
            }
            Paint.Shift was = c.paint.shift();
            c.paint.shift(new Paint.Shift(was.x() + far * was.size(), was.y(), was.size()));
            c.aside(far);
            draw.accept(i);
            c.aside(0);
            c.paint.shift(was);
        }
    }
}
