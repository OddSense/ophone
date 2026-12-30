package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * The flashlight in the island. Turned on, it comes out of there as a picture of its light: up and down is how strong it is, to the sides is how wide, and a
 * press turns it off and on again. Left alone, it goes back in.
 */
final class Torch implements Island.Live {
    private static final float WIDE = 43.8F, HIGH = 62, ROUND = 13;
    /** Where the light starts, from the top, and the flashlight itself below that. */
    private static final float LENS = 41.4F, TOP = 42.8F;
    /** The narrowest and the widest it's drawn, from its middle to its side, in degrees. */
    private static final float SLIM = 2.4F, BROAD = 44;
    /** How far the finger goes from one end to the other. */
    private static final float ACROSS = 26, UP = 17;
    private static final int LEFT_ALONE = 4500, OFF = 900;
    /** How many dots of the picture there are for each of the phone's. It's all soft, so few are enough. */
    private static final int DOTS = 3, ACROSS_DOTS = Math.round(WIDE * DOTS), DOWN_DOTS = Math.round(HIGH * DOTS);

    private final Phone phone;
    private final Slate slate = new Slate();
    private @Nullable NativeImage image;
    /** What the picture shows, and what it's on its way to. */
    private float drawnPower = -1, drawnWidth, drawnOn, power, width, on;
    private long used, last;
    private boolean held;

    Torch(Phone phone) {
        this.phone = phone;
    }

    /** It has just been turned on or off, and not by the camera. */
    void turned(boolean lit) {
        used = Util.getMeasuringTimeMs();
        if (lit) phone.island.show(this);
    }

    @Override
    public boolean on() {
        return phone.look().flashlight && !phone.look().lamp;
    }

    /** A moment longer, so it can be seen going out. */
    @Override
    public boolean stays() {
        long now = Util.getMeasuringTimeMs();
        return held || now - used < (on() ? LEFT_ALONE : OFF);
    }

    @Override
    public App app() {
        return App.SETTINGS;
    }

    @Override
    public boolean seen(@Nullable Page page) {
        return false;
    }

    @Override
    public void lead(Canvas c, float x, float y, float size) {
        c.glow(x + size / 2, y + size / 2, size * 0.95F, 0x4DB9B6FF);
        c.mark(Canvas.Mark.FLASHLIGHT, x, y, size, 0xFFDCDAFF);
    }

    @Override
    public void trail(Canvas c, float right, float y, float high) {
    }

    @Override
    public float room(Canvas c) {
        return 0;
    }

    @Override
    public float high() {
        return HIGH;
    }

    @Override
    public float wide() {
        return WIDE;
    }

    @Override
    public float round() {
        return ROUND;
    }

    @Override
    public boolean free() {
        return true;
    }

    /** From the small one it opens, and open it's the switch. */
    @Override
    public void tap(Phone phone) {
        if (phone.island.open(this)) phone.flashlight(!phone.look().flashlight);
        else {
            used = Util.getMeasuringTimeMs();
            phone.island.show(this);
        }
    }

    @Override
    public void drag(float byX, float byY) {
        Look look = phone.look();
        held = true;
        used = Util.getMeasuringTimeMs();
        // Somebody who makes it brighter wants it on.
        if (!look.flashlight && byY < 0) phone.flashlight(true);
        look.lightWidth = Math.clamp(look.lightWidth + byX / ACROSS, 0, 1);
        look.lightPower = Math.clamp(look.lightPower - byY / UP, 0, 1);
    }

    @Override
    public void let() {
        if (!held) return;
        held = false;
        used = Util.getMeasuringTimeMs();
        phone.settings.changed();
    }

    // ---------------------------------------------------------------- what it looks like

    @Override
    public void large(Canvas c, float x, float y, float wide, float high) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - last) / 1000F, 0.1F), middle = x + wide / 2;
        boolean fresh = now - last > 400;
        last = now;
        Look look = phone.look();
        boolean lit = look.flashlight;
        if (c.mouse != null && c.mouse.x > x && c.mouse.x < x + wide && c.mouse.y > y && c.mouse.y < y + high && lit) used = now;
        power = fresh ? look.lightPower : Phone.toward(power, look.lightPower, seconds * 30);
        width = fresh ? look.lightWidth : Phone.toward(width, look.lightWidth, seconds * 30);
        on = fresh && lit ? 1 : Phone.toward(on, lit ? 1 : 0, seconds * 14);
        // It comes with the island, which is still on its way.
        float shown = Math.clamp((high / HIGH - 0.72F) / 0.24F, 0, 1), top = y + high - HIGH;
        if (shown <= 0) return;
        paint();
        if (slate.view() != null) c.image(slate.view(), FilterMode.LINEAR, x, y, wide, high, Math.min(ROUND, high / 2), 0, 0, 1, 1, Math.round(255 * shown) << 24 | 0xFFFFFF);

        float half = SLIM + (BROAD - SLIM) * width, back = back(half), far = 27.6F - 0.163F * half, away = 5 + (far - 5) * power, slim = 1 - width, right = half * (0.86F + 0.14F * slim);
        float from = top + LENS + back;
        int dots = tone(0x7E7E86, 0.95F * shown * on), line = tone(Canvas.mix(0xFFB9BAC6, Canvas.WHITE, held ? 0.7F : 0.15F), (0.72F + 0.2F * (1 - power)) * shown * on);
        // As far as it can get.
        if (far - away > 0.7F) {
            float turn = (float) Math.toDegrees(1.28F / (far + back));
            for (float at = -half; at <= right + 0.01F; at += turn) dot(c, middle, from, far + back, at, 0.17F, dots);
        }
        float radius = away + back;
        c.arc(middle, from, radius, 0.36F, -half / 360, right / 360, line, line);
        for (float end : new float[]{-half, right}) dot(c, middle, from, radius, end, 0.18F, line);
        // A small sun, which goes on where the line ends.
        float sun = right + Math.min(62, (float) Math.toDegrees(3.75F / radius)), sunX = middle + (float) Math.sin(Math.toRadians(sun)) * radius, sunY = from - (float) Math.cos(Math.toRadians(sun)) * radius;
        int rays = tone(held ? 0xFFC9C9D2 : 0xFF92929C, shown * on);
        c.arc(sunX, sunY, 0.68F, 0.17F, 0, 1, rays, rays);
        for (int i = 0; i < 8; i++) dot(c, sunX, sunY, 1.45F, sun + i * 45, 0.14F, rays);
        // Off, there's only a flat line left.
        if (on < 1) c.box(middle - 3.6F, top + 37.9F, 7.2F, 0.36F, 0.18F, tone(0x34343C, shown * (1 - on)));

        lamp(c, middle, top + TOP, tone(Canvas.mix(0xFF2E2F38, Canvas.mix(0xFFA6A6C6, 0xFFFDFBFF, Math.min(1, power * 1.2F)), on), shown), tone(Canvas.mix(0xFF2A2B33, Canvas.mix(0xFF9698B4, 0xFFDAD6FF, Math.min(1, power * 1.2F)), on), shown));
    }

    private static int tone(int color, float strong) {
        return Math.round(255 * Math.clamp(strong, 0, 1)) << 24 | color & 0xFFFFFF;
    }

    private static void dot(Canvas c, float x, float y, float radius, float degrees, float size, int color) {
        double turn = Math.toRadians(degrees);
        c.disc(x + (float) Math.sin(turn) * radius, y - (float) Math.cos(turn) * radius, size, color);
    }

    /** The flashlight itself: its head with the glass, and the handle below. */
    private static void lamp(Canvas c, float middle, float y, int above, int below) {
        float head = 2.55F, neck = 1.52F;
        // One shape each, or what's half clear would be twice as strong where they meet.
        c.shape(new float[]{middle - head, middle - head + 0.14F, middle - head + 0.62F, middle + head - 0.62F, middle + head - 0.14F, middle + head, middle + head, middle - head},
            new float[]{y + 0.62F, y + 0.2F, y, y, y + 0.2F, y + 0.62F, y + 1.2F, y + 1.2F}, above);
        int part = 12;
        for (int side = 0; side < part; side++) {
            float t = (float) side / part, u = (float) (side + 1) / part;
            c.shape(new float[]{middle - cone(t, head, neck), middle + cone(t, head, neck), middle + cone(u, head, neck), middle - cone(u, head, neck)},
                new float[]{y + 1.8F + t * 3.3F, y + 1.8F + t * 3.3F, y + 1.83F + u * 3.3F, y + 1.83F + u * 3.3F}, above);
        }
        c.shape(new float[]{middle - neck, middle + neck, middle + neck, middle + neck - 0.2F, middle + neck - 0.7F, middle - neck + 0.7F, middle - neck + 0.2F, middle - neck},
            new float[]{y + 5.08F, y + 5.08F, y + 10.6F, y + 11.1F, y + 11.3F, y + 11.3F, y + 11.1F, y + 10.6F}, above, below);
    }

    /** From the head to the handle in a soft bend. */
    private static float cone(float part, float head, float neck) {
        float t = Math.clamp((part - 0.18F) / 0.82F, 0, 1);
        return head + (neck - head) * t * t * (3 - 2 * t);
    }

    /** How far behind its glass the light seems to come from. The narrower it is, the farther. */
    private static float back(float half) {
        return Math.max(0, 0.95F * (float) (1 / Math.tan(Math.toRadians(half)) - 1.035));
    }

    /** The light itself, only when it isn't the same anymore. */
    private void paint() {
        if (Math.abs(power - drawnPower) + Math.abs(width - drawnWidth) + Math.abs(on - drawnOn) < 0.002F && slate.view() != null) return;
        drawnPower = power;
        drawnWidth = width;
        drawnOn = on;
        if (image == null) image = new NativeImage(ACROSS_DOTS, DOWN_DOTS, false);
        light(image, power, SLIM + (BROAD - SLIM) * width, on);
        slate.put(image);
    }

    /** Measured from the real one: a white middle, sides that fall apart into colors, and what the air around it catches. */
    static void light(NativeImage image, float power, float half, float on) {
        int wide = image.getWidth(), high = image.getHeight();
        double t = Math.tan(Math.toRadians(half)), back = back(half), slim = 1 - (half - SLIM) / (BROAD - SLIM);
        double strong = (0.6 + 0.26 * power) * (1 + slim * (-0.02 + 0.85 * power * power)), reach = 13 + 5.5 * slim, bend = 1.6 + 0.55 * slim * power;
        double spread = t * (1.04 - 0.2 * slim * (1 - Math.abs(2 * slim - 1))), glass = 1.1 + slim * (-0.15 + 0.7 * power);
        double[] tint = {0.87, 0.9, 1}, side = {1.2, 1.09, 0.97}, cool = {0.97, 0.96, 1.03};
        for (int py = 0; py < high; py++) {
            double y = (py + 0.5) * HIGH / high, up = LENS - y, above = Math.max(up, 0), apart = Math.min(1, above / 8), open = 1 - Math.exp(-above / 1.3);
            double edge = (above + back) * spread + glass * open + 0.3, body = Math.max(0, Math.abs(y - TOP - 5.6) - 5);
            for (int px = 0; px < (wide + 1) / 2; px++) {
                double x = WIDE / 2 - (px + 0.5) * WIDE / wide, q = x / edge, away = Math.max(0, Math.hypot(x, above + back) - back);
                double beam = up < -2 ? 0 : strong * Math.exp(-Math.pow(away / reach, bend)) / (1 + Math.exp(-(up - 0.45 + 0.1 * x * x) / 0.3)) * (0.62 + 0.38 * Math.exp(-q * q / 0.52));
                double round = 1 + x * x / 90.25 + (up + 1.5) * (up + 1.5) / 96, air = (0.15 + 0.17 * power) / (round * Math.sqrt(round)) + (0.05 + 0.05 * power) * Math.exp(-x * x / 289 - (up + 2) * (up + 2) / 441);
                // Right around the flashlight it's brighter.
                air += (0.1 + 0.34 * power) * Math.exp(-Math.hypot(Math.max(0, x - 1.5), body) / 1.25);
                int color = 0xFF000000;
                // A little noise keeps the dark from having steps.
                double noise = ((px * 73 ^ py * 151) * 31 % 17) / 17.0 - 0.5;
                for (int k = 0; k < 3; k++) {
                    double dip = k == 0 ? 0.42 * Math.exp(-(q - 0.9) * (q - 0.9) / 0.04) : k == 1 ? 0.17 * Math.exp(-(q - 0.84) * (q - 0.84) / 0.0324) : 0;
                    double at = q / (1 + (side[k] - 1) * apart), cut = at * at * at;
                    double value = beam <= 0.001 ? 0 : beam * tint[k] * (1 - apart * dip) * Math.exp(-cut * cut);
                    color |= (int) Math.clamp(Math.round((value + air * cool[k]) * on * 255 + noise), 0, 255) << 16 - 8 * k;
                }
                image.setColorArgb(px, py, color);
                image.setColorArgb(wide - 1 - px, py, color);
            }
        }
    }
}
