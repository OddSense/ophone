package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;

/**
 * The level in the Measure app. A player's head only goes up and down, so that's what it shows: as if the phone lay with its side on whatever the player
 * looks along, like a roof or stairs. Straight down or up it lies on its back, where two circles meet. It turns green once it's level. A touch keeps the
 * slope that's there, and everything after that is measured from it.
 */
final class LevelTab {
    /** From how far down or up it counts as lying, and how long that takes to show. */
    private static final float LIES = 68;
    /** How large the number is, and the circles with theirs, which has room in what they share even if they're as far apart as they get. */
    private static final float SIZE = 3.3F, ROUND = 21, SMALL = 2.1F, APART = 8;
    private static final int GREEN = 0xFF30D158, RED = 0xFFFF453A;

    /** What it shows, on its way to where the player looks. */
    private float tilt = Float.NaN, flat;
    /** The slope that's kept, or not a number. */
    private float kept = Float.NaN;

    void open() {
        tilt = kept = Float.NaN;
    }

    void tap() {
        kept = Float.isNaN(kept) ? tilt : Float.NaN;
    }

    private boolean lies() {
        return Float.isNaN(kept) && Math.abs(tilt) > LIES;
    }

    /** What's written on it, in whole degrees. */
    int degrees() {
        return Math.round(Math.abs(lies() ? 90 - Math.abs(tilt) : Float.isNaN(kept) ? tilt : tilt - kept));
    }

    void draw(Canvas c, float seconds) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        float to = player == null ? 0 : player.getPitch(client.getRenderTickCounter().getTickProgress(false));
        boolean first = Float.isNaN(tilt);
        tilt = first ? to : tilt + (to - tilt) * (1 - (float) Math.exp(-seconds * 18));
        if (Math.abs(to - tilt) < 0.02F) tilt = to;
        flat = first ? lies() ? 1 : 0 : Phone.toward(flat, lies() ? 1 : 0, seconds * 14);
        boolean level = degrees() == 0;
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        if (flat > 0.5F) circles(c, level);
        else halves(c, level);
        // From one to the other it goes dark for a moment.
        float dark = 1 - Math.abs(2 * flat - 1);
        if (dark > 0.01F) c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(255 * dark) << 24);
        // The clock is white, and so can be what's behind it.
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.TOP - Canvas.Y + 5, 0, 0xB0000000, 0x80000000, 0);
    }

    /** Below the horizon it's light. The number stays upright, as seen from there, and always has the color of the other half. */
    private void halves(Canvas c, boolean level) {
        float x = Canvas.MIDDLE, y = Canvas.Y + Canvas.HEIGHT / 2F, angle = Float.isNaN(kept) ? tilt : tilt - kept;
        int color = level ? GREEN : Float.isNaN(kept) ? Canvas.WHITE : RED;
        double turn = Math.toRadians(angle);
        float cos = (float) Math.cos(turn) * 300, sin = (float) Math.sin(turn) * 300;
        Edges.glass(0, true).fill(c, new float[]{x - cos, y - sin, x + cos, y + sin, x + cos - sin, y + sin + cos, x - cos - sin, y - sin + cos}, color);
        String number = String.valueOf(degrees());
        Paint.Shift was = c.paint.shift();
        if (was.sin() == 0) c.paint.shift(new Paint.Shift(was.x(), was.y(), was.size(), x, y, (float) Math.cos(turn), (float) Math.sin(turn)));
        float top = y - 3.5F * SIZE;
        c.loose();
        c.clip(y - 60, y);
        number(c, number, x, top, SIZE, Canvas.WHITE);
        c.clip(y, y + 60);
        number(c, number, x, top, SIZE, Canvas.BLACK);
        c.clip();
        c.sides(Canvas.X, Canvas.RIGHT);
        c.paint.shift(was);
        // Where it was before.
        if (!Float.isNaN(kept) && !level) c.rect(Canvas.X, y - 0.15F, Canvas.WIDTH, 0.3F, 0x80FFFFFF);
    }

    /** The sign for degrees hangs on the side, so the number is in the middle. */
    private static void number(Canvas c, String number, float middle, float y, float size, int color) {
        float wide = Digits.width(Letters.REGULAR, number) * size;
        Digits.draw(c, Letters.REGULAR, number, middle - wide / 2, y, size, color);
        c.text("\u00B0", middle + wide / 2 + 0.18F * size, y, size, color);
    }

    /** In the circles both are in the middle together, or the sign would reach into the white. */
    private static void inside(Canvas c, String number, float middle, int color) {
        float sign = (0.18F + Letters.REGULAR.width("\u00B0")) * SMALL;
        number(c, number, middle - sign / 2, Canvas.Y + Canvas.HEIGHT / 2F - 3.5F * SMALL, SMALL, color);
    }

    /** Both are white, and black where they're on top of each other. */
    private void circles(Canvas c, boolean level) {
        float x = Canvas.MIDDLE, y = Canvas.Y + Canvas.HEIGHT / 2F, off = (90 - Math.abs(tilt)) / (90 - LIES) * APART, part = Math.signum(tilt) * off;
        if (level) {
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, GREEN);
            c.disc(x, y, ROUND, Canvas.WHITE);
            inside(c, "0", x, Canvas.BLACK);
            return;
        }
        c.disc(x, y - part, ROUND, Canvas.WHITE);
        c.disc(x, y + part, ROUND, Canvas.WHITE);
        // Where two circles meet: two arcs, from one tip to the other and back.
        float tip = (float) Math.sqrt(ROUND * ROUND - off * off);
        int steps = 72;
        float[] xs = new float[2 * steps], ys = new float[2 * steps];
        double reach = Math.asin(tip / ROUND);
        for (int i = 0; i < steps; i++) {
            double turn = -reach + 2 * reach * i / steps;
            xs[i] = x + (float) Math.sin(turn) * ROUND;
            ys[i] = y + off - (float) Math.cos(turn) * ROUND;
            xs[steps + i] = x - (float) Math.sin(turn) * ROUND;
            ys[steps + i] = y - off + (float) Math.cos(turn) * ROUND;
        }
        c.shape(xs, ys, Canvas.BLACK);
        inside(c, String.valueOf(degrees()), x, Canvas.WHITE);
    }
}
