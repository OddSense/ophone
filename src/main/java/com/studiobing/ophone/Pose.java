package com.studiobing.ophone;

import org.joml.Matrix3f;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * Where the phone is and how it's turned. The phone is measured in its own pixels from its top left corner, with the glass at depth 0 and
 * everything behind it below that. The window is measured in real pixels.
 *
 * @param x     the middle of the phone in the window
 * @param scale how many of the window's pixels one of the phone's is wide
 * @param yaw   turned sideways, pitch: tipped back, roll: leaning, all in degrees
 */
record Pose(float x, float y, float scale, float yaw, float pitch, float roll) {
    static final int WIDTH = 78, HEIGHT = 162, DEPTH = 8;
    /** The glass on it. */
    static final int GLASS_X = 3, GLASS_Y = 3, GLASS_WIDTH = 72, GLASS_HEIGHT = 156;
    /** The clock and the battery at the top, and the line that goes home at the bottom. The rest of the glass is for the app. */
    static final int STATUS = 11, HOME = 5;
    /** How many pixels of a site there are for each of the phone's. */
    private static final float SHARPEST = 11.5F;
    /** How far away the eye is. Less makes the near side look bigger. */
    static final float EYE = 460;

    /** Below the window, on the way up. */
    static Pose away(float width, float height, int side) {
        return hand(width, height, side).below(height, side);
    }

    /** Held in the corner while playing. Side is -1 for the left hand and 1 for the right one. */
    static Pose hand(float width, float height, int side) {
        return hand(width, height, side, 1);
    }

    static Pose hand(float width, float height, int side, float size) {
        float scale = Math.min(height * 0.655F / HEIGHT, width * 0.3F / WIDTH) * size;
        // Leaves room for the hand on its side.
        float fromEdge = scale * (WIDTH / 2F + 60) + height * 0.02F;
        return new Pose(side < 0 ? fromEdge : width - fromEdge, height * 0.96F - scale * HEIGHT / 2, scale, side * -16, -11, side * -4.5F);
    }

    /** Turned on its left side in front of the face, for wide videos. */
    static Pose wide(float width, float height) {
        float scale = Math.min(width * 0.86F / HEIGHT, height * 0.86F / WIDTH);
        return new Pose(width / 2, height / 2, scale, 0, 0, -90);
    }

    /** The same in the hand. */
    static Pose handWide(float width, float height, int side) {
        return handWide(width, height, side, 1);
    }

    static Pose handWide(float width, float height, int side, float size) {
        float scale = Math.min(height * 0.74F / HEIGHT, width * 0.43F / HEIGHT) * size, fromEdge = scale * (HEIGHT / 2F + 8);
        return new Pose(side < 0 ? fromEdge : width - fromEdge, height * 0.9F - scale * WIDTH / 2, scale, side * -8, -6, -90 + side * -2);
    }

    /** Straight in front of the face. If it fits, one pixel of the site is exactly one of the window's, or two are, which is as sharp as it gets. */
    static Pose close(float width, float height) {
        float most = Math.min(height * 0.93F / HEIGHT, width * 0.9F / WIDTH), scale = most;
        for (float sharp : new float[]{SHARPEST, SHARPEST / 2}) {
            if (sharp > most || sharp < most * 0.84F) continue;
            scale = sharp;
            break;
        }
        // The glass has to start on a whole pixel for that.
        float left = Math.round(width / 2 - scale * WIDTH / 2 + scale * GLASS_X) - scale * GLASS_X, top = Math.round(height / 2 - scale * HEIGHT / 2 + scale * (GLASS_Y + STATUS)) - scale * (GLASS_Y + STATUS);
        return new Pose(left + scale * WIDTH / 2, top + scale * HEIGHT / 2, scale, 0, 0, 0);
    }

    /** The same at the side as somebody has set it. */
    static Pose hand(float width, float height, int side, Look look, boolean flat) {
        Pose usual = flat ? handWide(width, height, side, look.sideSize) : hand(width, height, side, look.sideSize);
        return usual.moved(look, width, height, side, flat);
    }

    /** Never over an edge of the window. On the other side of it, the phone is turned the other way. */
    private Pose moved(Look look, float width, float height, int side, boolean flat) {
        if (look.sideX == 0 && look.sideY == 0) return this;
        float half = scale * (flat ? HEIGHT : WIDTH) * 0.53F, tall = scale * (flat ? WIDTH : HEIGHT) * 0.515F;
        float toX = Math.clamp(x - side * look.sideX * height, Math.min(half, width / 2), Math.max(width - half, width / 2)), toY = Math.clamp(y + look.sideY * height, Math.min(tall, height / 2), Math.max(height - tall, height / 2));
        float edge = side < 0 ? x : width - x, now = side < 0 ? toX : width - toX, over = Math.clamp((now - edge) / Math.max(1, width - 2 * edge), 0, 1);
        return new Pose(toX, toY, scale, yaw * (1 - 2 * over), pitch, flat ? -90 + (roll + 90) * (1 - over) : roll * (1 - over));
    }

    /** Below the window from there. */
    Pose below(float height, int side) {
        return new Pose(x + side * height * 0.05F, height + scale * HEIGHT * 0.8F, scale, side * -34, -26, side * -20);
    }

    Pose to(Pose other, float part) {
        if (part <= 0) return this;
        if (part >= 1) return other;
        return new Pose(mix(x, other.x, part), mix(y, other.y, part), mix(scale, other.scale, part), mix(yaw, other.yaw, part), mix(pitch, other.pitch, part), mix(roll, other.roll, part));
    }

    Pose moved(float byX, float byY) {
        return new Pose(x + byX, y + byY, scale, yaw, pitch, roll);
    }

    private static float mix(float a, float b, float part) {
        return a + (b - a) * part;
    }

    Matrix3f turn() {
        return new Matrix3f().rotateZ((float) Math.toRadians(roll)).rotateY((float) Math.toRadians(yaw)).rotateX((float) Math.toRadians(pitch));
    }

    /** From a place on the phone to one in the window. */
    Vector2f show(Matrix3f turn, float px, float py, float pz) {
        Vector3f at = turn.transform(new Vector3f(px - WIDTH / 2F, py - HEIGHT / 2F, pz));
        float near = EYE / (EYE - at.z) * scale;
        return new Vector2f(x + at.x * near, y + at.y * near);
    }

    /** The other way around: what's under the mouse, on the front of the phone. */
    Vector2f under(double windowX, double windowY) {
        Matrix3f back = turn().transpose();
        Vector3f eye = back.transform(new Vector3f(0, 0, EYE));
        Vector3f ray = back.transform(new Vector3f((float) (windowX - x) / scale, (float) (windowY - y) / scale, -EYE));
        float far = -eye.z / ray.z;
        return new Vector2f(eye.x + ray.x * far + WIDTH / 2F, eye.y + ray.y * far + HEIGHT / 2F);
    }
}
