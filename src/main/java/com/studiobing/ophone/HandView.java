package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Arm;
import org.joml.Matrix3f;
import org.joml.Vector2f;

/** A small picture of the window with the phone in its place at the side, where a finger can put it somewhere else. */
final class HandView {
    private static final float ROUND = 4.4F;
    private final Phone phone;
    private float x, y = -999, wide, high;
    /** Where the finger was, and where the phone was then, in the window. */
    private final Vector2f from = new Vector2f(), start = new Vector2f();
    private boolean held;

    HandView(Phone phone) {
        this.phone = phone;
    }

    /** From 0 to 1, for the line with the knob. The usual size is right in its middle. */
    static float part(Look look) {
        float size = look.sideSize;
        return size < 1 ? (size - Look.SMALLEST) / (1 - Look.SMALLEST) / 2 : 0.5F + (size - 1) / (Look.LARGEST - 1) / 2;
    }

    static void size(Look look, float part) {
        // It's easy to get back to the middle.
        if (Math.abs(part - 0.5F) < 0.025F) part = 0.5F;
        look.sideSize = part < 0.5F ? Look.SMALLEST + part * 2 * (1 - Look.SMALLEST) : 1 + (part - 0.5F) * 2 * (Look.LARGEST - 1);
    }

    private static int width() {
        return Math.max(1, MinecraftClient.getInstance().getWindow().getFramebufferWidth());
    }

    private static int height() {
        return Math.max(1, MinecraftClient.getInstance().getWindow().getFramebufferHeight());
    }

    private static int side() {
        return MinecraftClient.getInstance().options.getMainArm().getValue() == Arm.RIGHT ? -1 : 1;
    }

    /** As the window is shaped. */
    float high(float wide) {
        return Within.of(wide * height() / width(), wide * 0.35F, wide * 0.8F);
    }

    void gone() {
        y = -999;
    }

    boolean has(Vector2f at) {
        return at.x > x && at.x < x + wide && at.y > y && at.y < y + high;
    }

    void down(Vector2f at) {
        if (!has(at)) return;
        held = true;
        from.set(at);
        Pose pose = Pose.hand(width(), height(), side(), phone.look(), false);
        start.set(pose.x(), pose.y());
    }

    void drag(Vector2f at) {
        if (!held) return;
        Look look = phone.look();
        float width = width(), height = height(), scale = width / wide;
        Pose usual = Pose.hand(width, height, side(), look.sideSize);
        // Only as far as it can go, or the finger would have to come all the way back first.
        look.sideX = -side() * (start.x + (at.x - from.x) * scale - usual.x()) / height;
        look.sideY = (start.y + (at.y - from.y) * scale - usual.y()) / height;
        Pose now = Pose.hand(width, height, side(), look, false);
        look.sideX = -side() * (now.x() - usual.x()) / height;
        look.sideY = (now.y() - usual.y()) / height;
        // Close to its usual place it goes back there.
        if (Math.abs(look.sideX) < 0.02F && Math.abs(look.sideY) < 0.02F) look.sideX = look.sideY = 0;
        phone.settings.changed();
    }

    void let() {
        held = false;
    }

    // ---------------------------------------------------------------- the picture

    void draw(Canvas c, float x, float y, float wide, float high) {
        this.x = x;
        this.y = y;
        this.wide = wide;
        this.high = high;
        float ground = y + high * 0.6F, right = x + wide, bottom = y + high, middle = x + wide / 2;
        c.fade(x, y, wide, high, ROUND, 0xFF78A7FF, 0xFFA9C8FF, 0xFFC6DAFF);
        c.part(x, y, wide, high, ROUND, x, ground - 4, x + wide * 0.36F, ground, 0xFF6E9F55);
        c.part(x, y, wide, high, ROUND, x + wide * 0.7F, ground - 6, right, ground, 0xFF679850);
        c.part(x, y, wide, high, ROUND, x, ground, right, bottom, 0xFF78AD5C);
        c.part(x, y, wide, high, ROUND, x, ground + high * 0.16F, right, bottom, 0xFF6FA354);

        float width = width(), height = height(), scale = wide / width;
        Pose pose = Pose.hand(width, height, side(), phone.look(), false);
        Matrix3f turn = pose.turn();
        arm(c, pose, turn, scale);
        body(c, pose, turn, scale, 0, 0xFF000000 | phone.look().finish().on(phone.look().handset).metal(), 11);
        body(c, pose, turn, scale, 2, 0xFF0B0B0E, 10);
        glass(c, pose, turn, scale);

        // What it could be in the way of.
        c.rect(middle - 1, y + high / 2 - 0.12F, 2, 0.24F, 0xD9FFFFFF);
        c.rect(middle - 0.12F, y + high / 2 - 1, 0.24F, 2, 0xD9FFFFFF);
        float slot = Math.max(1.1F, wide * 0.026F), bar = slot * 9;
        c.box(middle - bar / 2, bottom - slot - 0.5F, bar, slot, 0.3F, 0xA6101014);
        for (int i = 0; i < 9; i++) c.box(middle - bar / 2 + i * slot + 0.13F, bottom - slot - 0.37F, slot - 0.26F, slot - 0.26F, 0.2F, i == 0 ? 0x80FFFFFF : 0x33FFFFFF);
        if (held) c.rim(x, y, wide, high, ROUND, 0.9F);
    }

    /** The shape of the phone as it's turned, a little smaller for what's on it. */
    private void outline(Pose pose, Matrix3f turn, float scale, float in, float round, float[] xs, float[] ys) {
        int each = xs.length / 4;
        for (int i = 0; i < xs.length; i++) {
            int corner = i / each;
            double way = Math.PI / 2 * (corner + (i % each) / (each - 1.0) - 1);
            float px = corner == 0 || corner == 1 ? Pose.right() - in - round : Pose.LEFT + in + round, py = corner == 1 || corner == 2 ? Pose.bottom() - in - round : Pose.TOP + in + round;
            Vector2f at = pose.show(turn, px + (float) Math.cos(way) * round, py + (float) Math.sin(way) * round, 0);
            xs[i] = x + at.x * scale;
            ys[i] = Math.min(y + at.y * scale, y + high);
        }
    }

    private void body(Canvas c, Pose pose, Matrix3f turn, float scale, float in, int color, float round) {
        float[] xs = new float[28], ys = new float[28];
        outline(pose, turn, scale, in, round, xs, ys);
        c.shape(xs, ys, color);
    }

    private void glass(Canvas c, Pose pose, Matrix3f turn, float scale) {
        float[] xs = new float[28], ys = new float[28];
        outline(pose, turn, scale, 4, 9, xs, ys);
        c.shape(xs, ys, 0xFF3D4FB8, 0xFFC86A8E);
    }

    /** From the hand down to the lower edge, in the color of the sleeve. */
    private void arm(Canvas c, Pose pose, Matrix3f turn, float scale) {
        var client = MinecraftClient.getInstance();
        if (client.player == null) return;
        int side = side();
        Vector2f hand = pose.show(turn, side < 0 ? (Pose.WIDTH > Pose.HEIGHT ? Pose.MIDDLE_X : Pose.LEFT) + 17 : Pose.right() - 17, Pose.TOP + Pose.HEIGHT * 0.62F, -Pose.DEPTH);
        float across = 4.4F * 15 * pose.scale() * scale / 2, topX = x + hand.x * scale, topY = y + hand.y * scale, end = y + high, lean = side * 0.36F * (end - topY);
        if (topY >= end) return;
        // The shape ends at the picture's own edge.
        float left = Math.max(topX + lean - across, x), right = Math.min(topX + lean + across, x + wide);
        if (left >= right) return;
        int color = sleeve(client, side < 0);
        c.shape(new float[]{Math.max(x, topX - across), Math.min(x + wide, topX + across), right, left}, new float[]{topY, topY, end - ROUND * 0.12F, end - ROUND * 0.12F}, color);
    }

    private static int sleeve(MinecraftClient client, boolean left) {
        var texture = client.getTextureManager().getTexture(client.player.getSkin().body().texturePath());
        NativeImage image = texture instanceof NativeImageBackedTexture own ? own.getImage() : null;
        if (image == null || image.getWidth() != 64 || image.getHeight() != 64) return 0xFFB98A6C;
        int over = left ? image.getColorArgb(53, 58) : image.getColorArgb(45, 42), under = left ? image.getColorArgb(37, 58) : image.getColorArgb(45, 26);
        return 0xFF000000 | (over >>> 24 > 200 ? over : under);
    }
}
