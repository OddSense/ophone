package com.studiobing.ophone;

/** The open app as a card: under the finger on the way up from the bottom, in the list of open apps, and on its way back to filling the glass. */
final class Card {
    float x, y, size;
    boolean held;

    Card() {
        whole();
    }

    void whole() {
        set(Canvas.X, Canvas.Y, 1);
        held = false;
    }

    boolean isWhole() {
        return size == 1 && !held;
    }

    void set(float x, float y, float size) {
        this.x = x;
        this.y = y;
        this.size = size;
    }

    /** Gets smaller the farther it goes, and what the finger came down on stays under it. */
    void follow(float startX, float startY, float atX, float atY, float far) {
        held = true;
        float left = 1 - Math.clamp(far / 120, 0, 1);
        size = 0.4F + 0.6F * left * left;
        x = atX - (startX - Canvas.X) * size;
        y = atY - (startY - Canvas.Y) * size;
    }

    void toward(float toX, float toY, float toSize, float speed) {
        if (held) return;
        x = Phone.toward(x, toX, speed);
        y = Phone.toward(y, toY, speed);
        size = Phone.toward(size, toSize, speed);
        // The last bit can't be seen, and the app can be used again.
        if (Math.abs(size - toSize) < 0.004F && Math.abs(x - toX) < 0.3F && Math.abs(y - toY) < 0.3F) set(toX, toY, toSize);
    }

    /** How round it is on the glass. On one with square corners it stays square. */
    float round() {
        return Math.max(0, Canvas.ROUND - 3 * Math.min(1, (1 - size) / 0.39F));
    }
}
