package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import org.jspecify.annotations.Nullable;

/**
 * Which way something is from where the player looks, and the arrow that shows it. It's the same one for a pet that's lost, a friend, and somebody who
 * calls for help, so it always means the same.
 *
 * @param turn how far to the right of where the player looks, in degrees, or to the left with less than 0
 * @param far  in blocks, also up and down
 * @param up   how much higher it is
 */
record Toward(float turn, double far, double up) {
    /** That close to the middle it's ahead, and that close to the player it's here. */
    static final float AHEAD = 16, BEHIND = 145;
    static final double HERE = 3;

    /** Null without a player. */
    static @Nullable Toward of(double x, double y, double z) {
        var player = MinecraftClient.getInstance().player;
        if (player == null) return null;
        double byX = x - player.getX(), byY = y - player.getY(), byZ = z - player.getZ();
        float way = (float) Math.toDegrees(Math.atan2(-byX, byZ));
        return new Toward(MathHelper.wrapDegrees(way - player.getYaw()), Math.sqrt(byX * byX + byY * byY + byZ * byZ), byY);
    }

    boolean here() {
        return far < HERE;
    }

    /** Right above or below, where no arrow on the ground helps. */
    private boolean steep() {
        return Math.abs(up) > 4 && Math.abs(up) > far * 0.86;
    }

    boolean ahead() {
        return !steep() && Math.abs(turn) < AHEAD;
    }

    String words() {
        return Canvas.say(here() ? "find.here" : steep() ? up > 0 ? "find.above" : "find.below" : ahead() ? "find.ahead" : Math.abs(turn) > BEHIND ? "find.behind" : turn > 0 ? "find.right" : "find.left");
    }

    String blocks() {
        return blocks(far);
    }

    static String blocks(double far) {
        long many = Math.round(far);
        return Canvas.say(many == 1 ? "find.block" : "blocks", many);
    }

    /** @param turn 0 is up */
    static void arrow(Canvas c, float x, float y, float size, float turn, int color) {
        float along = (float) Math.sin(Math.toRadians(turn)), up = (float) -Math.cos(Math.toRadians(turn)), half = size * 0.44F, wide = size * 0.17F;
        float tipX = x + along * half, tipY = y + up * half;
        round(c, x - along * half, y - up * half, tipX, tipY, wide, color);
        for (int side = -1; side <= 1; side += 2) {
            float back = size * 0.36F;
            round(c, tipX - along * back - up * back * side, tipY - up * back + along * back * side, tipX, tipY, wide, color);
        }
    }

    private static void round(Canvas c, float x1, float y1, float x2, float y2, float wide, int color) {
        c.line(x1, y1, x2, y2, wide, color);
        c.disc(x1, y1, wide / 2, color);
        c.disc(x2, y2, wide / 2, color);
    }
}
