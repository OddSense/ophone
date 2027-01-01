package com.studiobing.ophone;

import org.joml.Vector2f;

/** A line with a knob that follows the finger without steps. */
final class Slider {
    private float x, y = -100, wide = 1, from;
    private boolean held;

    void draw(Canvas c, float x, float y, float wide, float part, int color) {
        this.x = x;
        this.y = y;
        this.wide = wide;
        float at = x + wide * part;
        c.box(x, y - 0.65F, wide, 1.3F, 0.65F, Canvas.GRAY);
        if (part > 0.01F) c.box(x, y - 0.65F, wide * part, 1.3F, 0.65F, color);
        // A wide knob, as they are since everything's made of glass.
        c.box(at - 3.4F, y - 2F, 6.8F, 4.6F, 2.3F, 0x26000000);
        c.box(at - 3.45F, y - 2.35F, 6.9F, 4.7F, 2.35F, 0x1A000000);
        c.box(at - 3.3F, y - 2.2F, 6.6F, 4.4F, 2.2F, Canvas.WHITE);
    }

    /** It wasn't drawn this time. */
    void gone() {
        y = -100;
    }

    boolean has(Vector2f at) {
        return Math.abs(at.y - y) < 5 && at.x > x - 5 && at.x < x + wide + 5;
    }

    boolean held() {
        return held;
    }

    /** @return where the finger has put it, from 0 to 1. The knob doesn't jump when it's taken a little next to its middle. */
    float grab(Vector2f at, float part) {
        held = true;
        float off = at.x - (x + wide * part);
        from = Math.abs(off) < 4 ? off : 0;
        return to(at);
    }

    float to(Vector2f at) {
        return Math.clamp((at.x - from - x) / wide, 0, 1);
    }

    void let() {
        held = false;
    }
}
