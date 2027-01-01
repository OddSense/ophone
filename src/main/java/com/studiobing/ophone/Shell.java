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

    /** Which one it is, what it looks like, and where along the phone the light catches it, which moves when the player looks around. */
    private static Handset what = Handset.PRO_16;
    private static Finish.Coat coat = Finish.TITANIUM.on(what);
    private static boolean open;
    private static float gleam;

    static void look(Handset what, Finish finish, boolean open, float yaw, float pitch) {
        Shell.what = what;
        coat = finish.on(what);
        Shell.open = open;
        gleam = yaw * 1.5F + pitch * 1.2F;
    }

    private static Handset.Size size() {
        return what.size(open);
    }

    /** How much of a bright streak is there, by how far it is from the top left. They come around again and again. */
    private static float streak(float along, float offset, float wide) {
        float far = Math.floorMod(Math.round((along - gleam - offset) * 16), 260 * 16) / 16F;
        far = Math.min(far, 260 - far) / wide;
        return (float) Math.exp(-far * far);
    }

    /** Polished metal in the light from the top left: soft light and shade everywhere, and streaks that wander along it. It's only colors on corners that are drawn anyway, so it costs nothing. */
    private static Paint.Shine metal(float bright, float light) {
        return metal(coat.metal(), bright, light);
    }

    private static Paint.Shine metal(int color, float bright, float light) {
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

    /** The corners of the body, this far inside of it. Where it opens, they aren't as round. */
    private static float[] round(float in) {
        float right = Math.max(0, size().corner() - in), left = Math.max(0, size().hinge() - in);
        return new float[]{left, right, right, left};
    }

    private static void box(Paint paint, float in, int color) {
        paint.box(Pose.LEFT + in, Pose.TOP + in, Pose.WIDTH - 2 * in, Pose.HEIGHT - 2 * in, round(in), Paint.Room.ALL, (x, y) -> color, null, null);
    }

    /**
     * One half of a phone on its way open or closed, without what's on its screen. It's flat here, as whoever draws it has turned the paper.
     *
     * @param left   where it starts, and {@code top}, {@code wide} and {@code high} for the rest of it
     * @param front  how far in front of the inner screen its own screen is, and how deep it is from there
     * @param hinged whether the hinge is on its right side and not on its left one, and {@code bend} how round its corners there are
     */
    static void half(Paint paint, float left, float top, float wide, float high, float front, float deep, boolean hinged, float bend, float light) {
        float back = front - deep, edge = Math.min(1.6F, deep * 0.24F);
        float[] corners = corners(hinged, bend, 0), inside = corners(hinged, bend, 0.6F);
        int behind = metal(0.62F, light).at(0, 0, 0, 0);
        paint.part(left, top, wide, high);
        paint.fringe(corners, back, metal(0.7F, light));
        paint.depth(back);
        paint.box(left + 0.6F, top + 0.6F, wide - 1.2F, high - 1.2F, inside, Paint.Room.ALL, (x, y) -> behind, null, null);
        paint.depth(front);
        paint.wall(corners, new float[]{front, front - 0.7F, front - edge, back + edge, back + 0.5F, back}, new Paint.Shine[]{metal(1.3F, light), metal(1.55F, light), metal(1.06F, light), metal(0.94F, light), metal(1.25F, light), metal(0.8F, light)});
        paint.box(left + 0.6F, top + 0.6F, wide - 1.2F, high - 1.2F, inside, Paint.Room.ALL, (x, y) -> 0xFF000000, null, null);
        // The line of metal around it. The screen that comes on top goes on over the hinge.
        paint.bands(corners, new float[]{0, 0.5F, 0.9F, 2.4F}, new Paint.Shine[]{metal(1.32F, light), metal(0.8F, light), (outX, outY, x, y) -> 0xFF000000});
    }

    private static float[] corners(boolean hinged, float bend, float in) {
        float out = Math.max(0, size().corner() - in), at = Math.max(0, bend - in);
        return hinged ? new float[]{out, at, at, out} : new float[]{at, out, out, at};
    }

    /** The keys of an open one, which are all on the half that stays where it is. */
    static void keys(Canvas c, float light) {
        for (Handset.Key key : what.keys(open)) key(c, key, light, () -> {
        });
    }

    /** Everything that's behind the glass. */
    static void body(Canvas c, Phone phone, float light) {
        Paint paint = c.paint;
        for (Handset.Key key : what.keys(open)) {
            Runnable does = switch (key.press()) {
                case MUTE -> phone::mute;
                case UP -> phone.up;
                case DOWN -> phone.down;
                case LOCK -> phone.side;
                case CAMERA -> null;
                case ACTION -> phone.action;
            };
            if (does != null) key(c, key, light, does);
        }
        int d = Pose.DEPTH, back = metal(0.62F, light).at(0, 0, 0, 0);
        // Everything that's drawn under something else ends a little further in. Several soft edges in the same place would make a hard one.
        float in = 0.6F;
        paint.fringe(round(0), -d, metal(0.7F, light));
        paint.depth(-d);
        box(paint, in, back);
        paint.depth(0);
        float edge = Math.min(1.6F, d * 0.24F);
        paint.wall(round(0), new float[]{0, -0.7F, -edge, -d + edge, -d + 0.5F, -d}, new Paint.Shine[]{metal(1.3F, light), metal(1.55F, light), metal(1.06F, light), metal(0.94F, light), metal(1.25F, light), metal(0.7F, light)});
        box(paint, in, 0xFF000000);
        if (what.front != Handset.Front.BUTTON) return;
        // What's around the picture is glass too, in black or white, and only a little darker at its edges.
        float rim = rim();
        int front = coat.front();
        paint.box(Pose.LEFT + rim, Pose.TOP + rim, Pose.WIDTH - 2 * rim, Pose.HEIGHT - 2 * rim, round(rim), Paint.Room.ALL, (x, y) -> shade(front, light), null, null);
        // The picture itself is behind it, and black where nothing's lit.
        c.free(Canvas.X - 0.35F, Canvas.Y - 0.35F, Canvas.WIDTH + 0.7F, Canvas.HEIGHT + 0.7F, 0, shade((front & 255) > 128 ? 0x2A2A2E : 0x000000, light));
        Bezel.draw(c, what, front, coat.metal(), light, phone::press);
    }

    /** How much of the frame can be seen from the front. */
    private static float rim() {
        return switch (what) {
            case ORIGINAL -> 4.6F;
            case FOUR -> 1.5F;
            case FIVE_S -> 1.7F;
            case FIVE_C -> 1.9F;
            case SIX_S -> 2.1F;
            default -> 0.9F;
        };
    }

    private static int shade(int color, float light) {
        float much = Math.min(1, 0.25F + light * 0.75F);
        return 0xFF000000 | Math.round((color >> 16 & 255) * much) << 16 | Math.round((color >> 8 & 255) * much) << 8 | Math.round((color & 255) * much);
    }

    private static void key(Canvas c, Handset.Key key, float light, Runnable action) {
        float from = key.from(), length = key.length(), wide = 1.3F;
        boolean top = key.edge() == Handset.Edge.TOP, left = key.edge() == Handset.Edge.LEFT;
        Canvas.Spot spot = top ? new Canvas.Spot(from - 1, Pose.TOP - 8, length + 2, 9, action) : new Canvas.Spot(left ? Pose.LEFT - 8 : Pose.right() - 1, from - 1, 9, length + 2, action);
        c.spots.add(spot);
        Paint paint = c.paint;
        float glow = light * (c.lit(spot) ? 1.6F : 1), deep = Pose.DEPTH, near = Math.min(2, deep * 0.25F), thick = Math.min(3.5F, deep * 0.44F);
        // Closed, the half with all of them is the lower one.
        if (what.folds() && !open) near += deep / 2;
        if (top) {
            int front = metal(1.2F, glow).at(0, -1, from + length / 2, Pose.TOP), side = metal(1, glow).at(0, -1, from + length / 2, Pose.TOP);
            paint.side(new Paint.Side(from + 0.5F, Pose.TOP - wide, -near - thick, length - 1, 0, 0, 0, 0, thick), side);
            paint.depth(-near);
            paint.box(from, Pose.TOP - wide, length, wide + 3, new float[]{0.8F, 0.8F, 0, 0}, Paint.Room.ALL, (px, py) -> front, null, null);
            paint.depth(0);
            return;
        }
        float out = left ? Pose.LEFT - wide : Pose.right() + wide, edge = left ? Pose.LEFT : Pose.right();
        int front = metal(1.2F, glow).at(left ? -1 : 1, 0, edge, from + length / 2), side = metal(1, glow).at(left ? -1 : 1, 0, edge, from + length / 2);
        // On the side that's turned to the player, the key is longer than what's in front of it.
        paint.side(left ? new Paint.Side(out, from + 0.5F, -near - thick, 0, 0, thick, 0, length - 1, 0) : new Paint.Side(out, from + 0.5F, -near, 0, 0, -thick, 0, length - 1, 0), side);
        paint.depth(-near);
        paint.box(left ? Pose.LEFT - wide : Pose.right() - 3, from, wide + 3, length, left ? new float[]{0.8F, 0, 0, 0.8F} : new float[]{0, 0.8F, 0.8F, 0}, Paint.Room.ALL, (px, py) -> front, null, null);
        paint.depth(0);
    }

    /** The frame on top of everything on the glass: a line of metal and the black around the picture. */
    static void frame(Paint paint, float light) {
        float[] corners = round(0);
        if (what.front == Handset.Front.BUTTON) {
            float rim = rim();
            // The first one had a wide ring of steel, as shiny as a mirror. The others only show how their edge is bent.
            if (what == Handset.ORIGINAL) paint.bands(corners, new float[]{0, rim * 0.2F, rim * 0.52F, rim * 0.84F, rim}, new Paint.Shine[]{metal(1.05F, light), metal(1.5F, light), metal(0.82F, light), metal(0.4F, light)});
            else paint.bands(corners, new float[]{0, rim * 0.55F, rim * 0.86F, rim}, new Paint.Shine[]{metal(what == Handset.FIVE_S ? 0.95F : 1.2F, light), metal(what == Handset.FIVE_S ? 1.6F : 0.95F, light), metal(0.45F, light)});
            return;
        }
        // The edge is round: brightest outside, and darker where the glass starts.
        paint.bands(corners, new float[]{0, 0.5F, 0.9F, 3.15F}, new Paint.Shine[]{metal(1.32F, light), metal(0.8F, light), (outX, outY, x, y) -> 0xFF000000});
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
        return by.left ? Pose.TOP + 46 : Pose.bottom() - 46;
    }

    private static void layer(Paint paint, Holder by, int wide, int u, int v, float bigger, float close, float turn, float below) {
        int out = by.left ? -1 : 1;
        // Down, out to the side, and toward the player, whose elbow is closer than the hand.
        Vector3f along = new Vector3f(out * 0.36F, 1, 0.42F).lerp(new Vector3f(-1, out * 0.36F, 0.42F), turn).normalize(), across = new Vector3f(along.y, -along.x, 0).normalize(), deep = new Vector3f(across).cross(along);
        float width = wide * PIXEL + bigger * 2, length = 12 * PIXEL + bigger * 2, depth = 4 * PIXEL + bigger * 2;
        // The front of the hand is flat against the back of the phone.
        // One that's open is held at the half that stays where it is.
        float from = Pose.WIDTH > Pose.HEIGHT ? Pose.MIDDLE_X : Pose.LEFT;
        Vector3f middle = new Vector3f(by.left ? from + 17 : Pose.right() - 17, Pose.TOP + Pose.HEIGHT * (0.568F + close * 0.21F), -Pose.DEPTH - 1).lerp(new Vector3f(Pose.LEFT + 30, across(by), -Pose.DEPTH - 1), turn);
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
