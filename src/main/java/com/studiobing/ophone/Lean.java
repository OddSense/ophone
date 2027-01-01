package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** What the cursor is on grows softly and leans toward it, as if it was pulled, and swings back once it's let go. Used for everything that opens an app. */
final class Lean {
    /** How much an app grows, and a widget, which is large enough already. */
    private static final float APP = 0.14F, WIDGET = 0.035F;
    /** How much of the way to the cursor it goes, and how far at most. */
    private static final float PULL = 0.24F, FARTHEST = 1.8F;
    /** How strong the spring is, and what slows it down. It goes a little too far once. */
    private static final float SPRING = 300, SLOWS = 24;

    /** How large it is and where, and how fast each of those changes. */
    private final Map<Object, float[]> all = new HashMap<>();
    private float seconds;

    void tick(float seconds) {
        this.seconds = seconds;
    }

    /**
     * Where something is drawn.
     *
     * @param key   what it is
     * @param small whether it's an app and no widget
     * @param at    the cursor, or null if it isn't on it
     * @param shift where it would be drawn otherwise, around its middle
     */
    Paint.Shift of(Object key, float middleX, float middleY, boolean small, @Nullable Vector2f at, Paint.Shift shift) {
        float[] now = all.get(key);
        if (now == null) {
            if (at == null) return shift;
            all.put(key, now = new float[6]);
        }
        float[] to = {at == null ? 0 : 1, 0, 0};
        if (at != null) {
            float x = (at.x - middleX) * PULL, y = (at.y - middleY) * PULL, far = (float) Math.hypot(x, y), less = far > FARTHEST ? FARTHEST / far : 1;
            to[1] = x * less * (small ? 1 : 0.4F);
            to[2] = y * less * (small ? 1 : 0.4F);
        }
        boolean still = at == null;
        // In small steps, so it's the same with any number of pictures a second.
        int steps = Math.max(1, (int) Math.ceil(seconds * 240));
        float step = seconds / steps;
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < steps; j++) {
                now[i + 3] += ((to[i] - now[i]) * SPRING - now[i + 3] * SLOWS) * step;
                now[i] += now[i + 3] * step;
            }
            still &= Math.abs(now[i]) < 0.002F && Math.abs(now[i + 3]) < 0.02F;
        }
        if (still) {
            all.remove(key);
            return shift;
        }
        float size = 1 + now[0] * (small ? APP : WIDGET);
        // Around its own middle, with whatever else happens to it.
        return new Paint.Shift(shift.x() + (middleX * (1 - size) + now[1]) * shift.size(), shift.y() + (middleY * (1 - size) + now[2]) * shift.size(), shift.size() * size, shift.middleX(), shift.middleY(), shift.cos(), shift.sin());
    }
}
