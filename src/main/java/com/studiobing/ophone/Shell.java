package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerModelPart;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.util.Arm;
import net.minecraft.util.Identifier;
import org.joml.Vector3f;

/** The phone as a thing: its metal frame, the keys on its sides, and the player's own hand around it. */
final class Shell {
    /** As round as the glass, which starts three pixels further in. */
    private static final float CORNER = Canvas.ROUND + 3;

    /** Whoever holds it, and how light it is around them. */
    record Holder(Identifier skin, boolean slim, boolean left, boolean sleeve, boolean visible, float light) {
        static Holder of(ClientPlayerEntity player, MinecraftClient client) {
            boolean left = client.options.getMainArm().getValue() == Arm.RIGHT;
            // The phone's own screen lights it a little, so it's never completely dark.
            float light = 0.42F + 0.58F * player.getEntityWorld().getLightLevel(player.getBlockPos()) / 15F;
            return new Holder(player.getSkin().body().texturePath(), player.getSkin().model() == PlayerSkinType.SLIM, left,
                client.options.isPlayerModelPartEnabled(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE), !player.isInvisible(), light);
        }
    }

    private Shell() {
    }

    private static int gray(float light) {
        int value = Math.clamp(Math.round(255 * light), 0, 255);
        return 0xFF000000 | value << 16 | value << 8 | value;
    }

    // ---------------------------------------------------------------- the phone

    /** The color of the metal, and where along the phone the light catches it, which moves when the player looks around. */
    private static int color = Look.Body.TITANIUM.color;
    private static float gleam;

    static void look(Look.Body body, float yaw, float pitch) {
        color = body.color;
        gleam = yaw * 1.5F + pitch * 1.2F;
    }

    /** How much of a bright streak is there, by how far it is from the top left. They come around again and again. */
    private static float streak(float along, float offset, float wide) {
        float far = Math.floorMod(Math.round((along - gleam - offset) * 16), 260 * 16) / 16F;
        far = Math.min(far, 260 - far) / wide;
        return (float) Math.exp(-far * far);
    }

    /** Polished metal in the light from the top left: soft light and shade everywhere, and streaks that wander along it. It's only colors on corners that are drawn anyway, so it costs nothing. */
    private static Paint.Shine metal(float bright, float light) {
        int color = Shell.color;
        return (outX, outY, x, y) -> {
            float along = y + x * 0.55F, shade = light * bright * (0.74F - 0.16F * outX - 0.24F * outY + 0.1F * (float) Math.sin((along - gleam) / 13));
            float white = Math.min(0.92F, (0.9F * streak(along, 40, 9) + 0.42F * streak(along, 78, 24) + 0.6F * streak(along, 172, 6)) * Math.min(1.1F, 0.35F + light * bright * 0.62F));
            return 0xFF000000 | part(color >> 16 & 255, shade, white) << 16 | part(color >> 8 & 255, shade, white) << 8 | part(color & 255, shade, white);
        };
    }

    private static int part(int color, float shade, float white) {
        float dark = Math.min(255, color * shade);
        return Math.round(dark + (255 - dark) * white);
    }

    /** What the glass reflects: two slanted stripes that wander over it, and hardly any of it right in front of the face. */
    static void glare(Paint paint, float close, float light) {
        float strong = (1 - 0.72F * close) * (0.5F + 0.5F * light);
        Paint.Room room = new Paint.Room(1.6F, 1.6F, Pose.WIDTH - 1.6F, Pose.HEIGHT - 1.6F);
        float[][] stripes = {{40, 34, 13}, {82, 12, 9}};
        for (float[] stripe : stripes) {
            float middle = Math.floorMod(Math.round((stripe[0] + gleam) * 16), 260 * 16) / 16F - 20;
            // Softer to its sides.
            for (int i = 0; i < 5; i++) {
                float half = stripe[1] * (1 - i * 0.18F) / 2;
                int alpha = Math.round(stripe[2] * strong / 5 * 1.6F);
                if (alpha > 0) paint.shape(new float[]{0, Pose.WIDTH, Pose.WIDTH, 0}, new float[]{middle - half, middle - half - 43, middle + half - 43, middle + half}, 100, room, alpha << 24 | 0xFFFFFF);
            }
        }
    }

    private static float[] round(float radius) {
        return new float[]{radius, radius, radius, radius};
    }

    /** Everything that's behind the glass. */
    static void body(Canvas c, Phone phone, float light) {
        Paint paint = c.paint;
        key(c, true, 30, 6, light, phone::mute);
        key(c, true, 42, 13, light, phone.up);
        key(c, true, 58, 13, light, phone.down);
        key(c, false, 46, 20, light, phone::lock);
        int d = Pose.DEPTH, back = metal(0.62F, light).at(0, 0, 0, 0);
        // Everything that's drawn under something else ends a little further in. Several soft edges in the same place would make a hard one.
        float in = 0.6F;
        paint.fringe(CORNER, -d, metal(0.7F, light));
        paint.depth(-d);
        paint.box(in, in, Pose.WIDTH - 2 * in, Pose.HEIGHT - 2 * in, round(CORNER - in), Paint.Room.ALL, (x, y) -> back, null, null);
        paint.depth(0);
        paint.wall(CORNER, new float[]{0, -0.7F, -1.6F, -d + 1.6F, -d + 0.5F, -d}, new Paint.Shine[]{metal(1.3F, light), metal(1.55F, light), metal(1.06F, light), metal(0.94F, light), metal(1.25F, light), metal(0.7F, light)});
        paint.box(in, in, Pose.WIDTH - 2 * in, Pose.HEIGHT - 2 * in, round(CORNER - in), Paint.Room.ALL, (x, y) -> 0xFF000000, null, null);
    }

    private static void key(Canvas c, boolean left, float y, float height, float light, Runnable action) {
        Canvas.Spot spot = new Canvas.Spot(left ? -8 : Pose.WIDTH - 1, y - 1, 9, height + 2, action);
        c.spots.add(spot);
        Paint paint = c.paint;
        float glow = light * (c.lit(spot) ? 1.6F : 1), wide = 1.3F, out = left ? -wide : Pose.WIDTH + wide;
        int front = metal(1.2F, glow).at(left ? -1 : 1, 0, left ? 0 : Pose.WIDTH, y + height / 2), side = metal(1, glow).at(left ? -1 : 1, 0, left ? 0 : Pose.WIDTH, y + height / 2);
        // On the side that's turned to the player, the key is longer than what's in front of it.
        paint.side(left ? new Paint.Side(out, y + 0.5F, -5.5F, 0, 0, 3.5F, 0, height - 1, 0) : new Paint.Side(out, y + 0.5F, -2, 0, 0, -3.5F, 0, height - 1, 0), side);
        paint.depth(-2);
        paint.box(left ? -wide : Pose.WIDTH - 3, y, wide + 3, height, left ? new float[]{0.8F, 0, 0, 0.8F} : new float[]{0, 0.8F, 0.8F, 0}, Paint.Room.ALL, (px, py) -> front, null, null);
        paint.depth(0);
    }

    /** The frame on top of everything on the glass: a line of metal and the black around the picture. */
    static void frame(Paint paint, float light) {
        // The edge is round: brightest outside, and darker where the glass starts.
        paint.bands(CORNER, new float[]{0, 0.5F, 0.9F, 3.15F}, new Paint.Shine[]{metal(1.32F, light), metal(0.8F, light), (outX, outY, x, y) -> 0xFF000000});
    }

    // ---------------------------------------------------------------- the hand

    /** How many of the phone's pixels one of the skin's is, which is as big as the game shows the other arm. */
    private static final float PIXEL = 15;

    /**
     * The arm that comes up from below behind the phone, as big as the game shows the other one.
     *
     * @param close 0 at the side and 1 in front of the face, where only a little of the hand is in the way
     * @param turn  0 upright and 1 with the phone on its left side, where the arm still comes from below and not from where the phone's bottom went
     * @param below how far the lower edge of the window is from the middle of the phone, in the phone's pixels, which the arm always has to reach
     */
    static void arm(Paint paint, Holder by, float close, float turn, float below) {
        int wide = by.slim ? 3 : 4;
        layer(paint, by, wide, by.left ? 32 : 40, by.left ? 48 : 16, 0, close, turn, below);
        if (by.sleeve) layer(paint, by, wide, by.left ? 48 : 40, by.left ? 48 : 32, PIXEL / 4, close, turn, below);
    }

    /** Where the hand is along the turned phone, from its top. */
    private static float across(Holder by) {
        return by.left ? 46 : Pose.HEIGHT - 46;
    }

    private static void layer(Paint paint, Holder by, int wide, int u, int v, float bigger, float close, float turn, float below) {
        int out = by.left ? -1 : 1;
        // Down, out to the side, and toward the player, whose elbow is closer than the hand.
        Vector3f along = new Vector3f(out * 0.36F, 1, 0.42F).lerp(new Vector3f(-1, out * 0.36F, 0.42F), turn).normalize(), across = new Vector3f(along.y, -along.x, 0).normalize(), deep = new Vector3f(across).cross(along);
        float width = wide * PIXEL + bigger * 2, length = 12 * PIXEL + bigger * 2, depth = 4 * PIXEL + bigger * 2;
        // The front of the hand is flat against the back of the phone.
        Vector3f middle = new Vector3f(by.left ? 17 : Pose.WIDTH - 17, 92 + close * 34, -Pose.DEPTH - 1).lerp(new Vector3f(30, across(by), -Pose.DEPTH - 1), turn);
        Vector3f back = new Vector3f(deep).mul(deep.z > 0 ? -depth : depth);
        Vector3f corner = new Vector3f(middle).sub(new Vector3f(across).mul(width / 2)).sub(new Vector3f(along).mul(bigger)).sub(new Vector3f(back).mul(bigger / depth));
        Vector3f right = new Vector3f(across).mul(width), down = new Vector3f(along).mul(length);
        // The hand is at the top here and at the bottom on the skin, so everything's upside down.
        Vector3f behind = new Vector3f(corner).add(back);
        float more = (below - 10) * 1.28F + 15 - length;
        if (more > 0) {
            // It's held up higher than an arm is long, so the shoulder goes on.
            Vector3f on = new Vector3f(corner).add(down), farther = new Vector3f(along).mul(more), last = new Vector3f(on).add(back);
            skin(paint, by, on, right, farther, u + 4, v + 4, wide, 1, by.light * 0.95F);
            skin(paint, by, new Vector3f(on).add(right), back, farther, u, v + 4, 4, 1, by.light * 0.72F);
            skin(paint, by, last, new Vector3f(back).negate(), farther, u + 4 + wide, v + 4, 4, 1, by.light * 0.72F);
        }
        skin(paint, by, corner, right, down, u + 4, v + 4, wide, 12, by.light * 0.95F);
        skin(paint, by, new Vector3f(corner).add(right), back, down, u, v + 4, 4, 12, by.light * 0.72F);
        skin(paint, by, behind, new Vector3f(back).negate(), down, u + 4 + wide, v + 4, 4, 12, by.light * 0.72F);
        skin(paint, by, behind, right, new Vector3f(back).negate(), u + 4 + wide, v, wide, 4, by.light);
    }

    private static void skin(Paint paint, Holder by, Vector3f at, Vector3f right, Vector3f down, float u, float v, float width, float height, float light) {
        Paint.Side side = new Paint.Side(at.x, at.y, at.z, right.x, right.y, right.z, down.x, down.y, down.z);
        if (paint.seen(side)) paint.image(by.skin, 64, 64, side, u + width, v + height, -width, -height, gray(light));
    }
}
