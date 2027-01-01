package com.studiobing.ophone;

import java.util.List;

/** What's on the front of an iPhone other than the picture: the speaker, the camera, the key below it, the black part at the top, or the hole in the corner. */
final class Bezel {
    enum What {
        SPEAKER, CAMERA, SENSOR,
        /** The key with a square on it, and the later one with a ring that knows a finger. */
        SQUARE_KEY, TOUCH_KEY
    }

    /** Where its middle is, how large it is, and how wide if it isn't round. */
    record Piece(What what, float x, float y, float size, float wide) {
        Piece(What what, float x, float y, float size) {
            this(what, x, y, size, size);
        }
    }

    /** How high the black part is that hangs down into the picture. */
    static final float NOTCH = 5.9F;
    /** The hole of the outer screen: how far it is from the right side and the top, and how round. */
    static final float HOLE_X = 10.2F, HOLE_Y = 12.2F, HOLE = 4.1F;

    private Bezel() {
    }

    /** How wide it is. The first ones had a wide one. */
    static float notch(Handset what) {
        return what == Handset.TEN ? 40 : 30;
    }

    /** What's above and below the picture, on those that have room there. */
    static List<Piece> pieces(Handset what) {
        float middle = Pose.GLASS_X + what.size.glass() / 2F, top = what.size.top(), end = Pose.GLASS_Y + Pose.GLASS_HEIGHT, low = (end + top + what.size.high()) / 2F;
        return switch (what) {
            case ORIGINAL -> List.of(new Piece(What.SPEAKER, middle, top + 20, 3.4F, 22), new Piece(What.SQUARE_KEY, middle, low - 1, 24));
            case FOUR -> List.of(new Piece(What.SPEAKER, middle, top + 19.5F, 3.2F, 22), new Piece(What.CAMERA, middle - 20, top + 19.5F, 5.2F), new Piece(What.SENSOR, middle, top + 11, 3), new Piece(What.SQUARE_KEY, middle, low, 23));
            case FIVE_S -> List.of(new Piece(What.SPEAKER, middle, top + 18.4F, 2.7F, 17), new Piece(What.CAMERA, middle, top + 9.4F, 4.4F), new Piece(What.SENSOR, middle - 12.5F, top + 9.4F, 2.4F), new Piece(What.TOUCH_KEY, middle, low, 19));
            case FIVE_C -> List.of(new Piece(What.SPEAKER, middle, top + 18.4F, 2.7F, 17), new Piece(What.CAMERA, middle, top + 9.4F, 4.4F), new Piece(What.SENSOR, middle - 12.5F, top + 9.4F, 2.4F), new Piece(What.SQUARE_KEY, middle, low, 19));
            case SIX_S -> List.of(new Piece(What.SPEAKER, middle, top + 13.6F, 2.3F, 15.5F), new Piece(What.CAMERA, middle - 14, top + 13.6F, 4.2F), new Piece(What.SENSOR, middle, top + 6.8F, 2.2F), new Piece(What.TOUCH_KEY, middle, low, 16.6F));
            default -> List.of();
        };
    }

    /** @param front the color around the picture */
    static void draw(Canvas c, Handset what, int front, int metal, float light, Runnable home) {
        boolean pale = (front & 255) > 128;
        for (Piece piece : pieces(what)) {
            float r = piece.size / 2, x = piece.x, y = piece.y;
            switch (piece.what) {
                case SPEAKER -> {
                    c.free(x - piece.wide / 2 - 0.35F, y - r - 0.35F, piece.wide + 0.7F, piece.size + 0.7F, r + 0.35F, shade(pale ? 0xCFCFD2 : 0x26262A, light));
                    c.free(x - piece.wide / 2, y - r, piece.wide, piece.size, r, shade(pale ? 0x5E5E62 : 0x050506, light));
                    // A fine net.
                    for (float at = x - piece.wide / 2 + r; at < x + piece.wide / 2 - r + 0.01F; at += 0.9F) c.free(at - 0.16F, y - r * 0.55F, 0.32F, r * 1.1F, 0.16F, shade(pale ? 0x8A8A8E : 0x303035, light));
                }
                case CAMERA -> {
                    c.free(x - r, y - r, piece.size, piece.size, r, shade(pale ? 0xB9B9BD : 0x1D1D21, light));
                    c.free(x - r * 0.8F, y - r * 0.8F, r * 1.6F, r * 1.6F, r * 0.8F, 0xFF07070B);
                    c.free(x - r * 0.45F, y - r * 0.45F, r * 0.9F, r * 0.9F, r * 0.45F, 0xFF16234E);
                    c.free(x - r * 0.38F, y - r * 0.42F, r * 0.3F, r * 0.3F, r * 0.15F, 0xB0FFFFFF);
                }
                case SENSOR -> c.free(x - r, y - r, piece.size, piece.size, r, shade(pale ? 0x77777B : 0x17171A, light));
                case SQUARE_KEY, TOUCH_KEY -> key(c, piece, front, metal, light, home);
            }
        }
    }

    private static void key(Canvas c, Piece piece, int front, int metal, float light, Runnable home) {
        boolean pale = (front & 255) > 128;
        float r = piece.size / 2, x = piece.x, y = piece.y;
        Canvas.Spot spot = new Canvas.Spot(x - r - 1, y - r - 1, piece.size + 2, piece.size + 2, home);
        c.spots.add(spot);
        boolean lit = c.lit(spot);
        // A shallow bowl: dark where the light comes from, and light on the other side.
        int dark = pale ? 0xD6D6D9 : 0x050506, bright = pale ? 0xFBFBFC : 0x2B2B30;
        if (lit) {
            dark = Canvas.mix(dark, 0xFFFFFF, pale ? 0.3F : 0.08F);
            bright = Canvas.mix(bright, pale ? 0xFFFFFF : 0x9A9AA0, 0.18F);
        }
        c.free(x - r, y - r, piece.size, piece.size, r, shade(pale ? 0xC4C4C8 : 0x222226, light), shade(pale ? 0xE9E9EC : 0x101012, light));
        if (piece.what == What.TOUCH_KEY) {
            // The ring that feels the finger, out of the same metal as the frame.
            c.free(x - r + 0.25F, y - r + 0.25F, piece.size - 0.5F, piece.size - 0.5F, r - 0.25F, shade(Canvas.mix(metal, 0xFFFFFF, 0.35F), light), shade(Canvas.mix(metal, 0, 0.25F), light));
            float in = r - 1.15F;
            c.free(x - in, y - in, in * 2, in * 2, in, shade(dark, light), shade(bright, light));
            return;
        }
        float in = r - 0.45F;
        c.free(x - in, y - in, in * 2, in * 2, in, shade(dark, light), shade(bright, light));
        float half = r * 0.37F, wide = r * 0.075F;
        int line = shade(pale ? 0x8E8E92 : 0x9D9DA2, light);
        c.free(x - half, y - half, half * 2, half * 2, half * 0.5F, line);
        c.free(x - half + wide, y - half + wide, (half - wide) * 2, (half - wide) * 2, half * 0.5F - wide, shade(Canvas.mix(dark, bright, 0.36F), light), shade(Canvas.mix(dark, bright, 0.64F), light));
    }

    private static int shade(int color, float light) {
        return 0xFF000000 | Math.min(255, Math.round((color >> 16 & 255) * light)) << 16 | Math.min(255, Math.round((color >> 8 & 255) * light)) << 8 | Math.min(255, Math.round((color & 255) * light));
    }

    /** All of a phone from the front, only this high: enough to tell which one it is. */
    static void small(Canvas c, Handset what, Finish finish, float middleX, float middleY, float high) {
        Finish.Coat coat = finish.on(what);
        Handset.Size size = what.size;
        float by = high / size.high(), wide = size.wide() * by, x = middleX - wide / 2, y = middleY - high / 2, edge = 0.34F, corner = size.corner() * by;
        int front = 0xFF000000 | coat.front();
        c.box(x, y, wide, high, corner, 0xFF000000 | Canvas.mix(coat.metal(), 0xFFFFFF, 0.12F));
        c.box(x + edge, y + edge, wide - 2 * edge, high - 2 * edge, corner - edge, front);
        float left = x + Math.max(-size.left() * by + (Pose.GLASS_X * by), edge + 0.2F), top = y + Math.max((Pose.GLASS_Y - size.top()) * by, edge + 0.2F), across = 2 * (middleX - left), down = Math.min(Pose.GLASS_HEIGHT * by, y + high - edge - 0.2F - top);
        c.fade(left, top, across, down, Math.max(0, size.round() * by - 0.1F), 0xFF2F6BE0, 0xFF6A5AE0, 0xFFD86AA8);
        switch (what.front) {
            case ISLAND -> c.box(middleX - 0.62F, top + 0.35F, 1.24F, 0.44F, 0.22F, Canvas.BLACK);
            case NOTCH -> c.box(middleX - (what == Handset.TEN ? 1.1F : 0.85F), top - 0.1F, what == Handset.TEN ? 2.2F : 1.7F, 0.55F, 0.25F, front);
            case HOLE -> c.disc(left + across - 0.62F, top + 0.72F, 0.3F, Canvas.BLACK);
            case BUTTON -> {
                float key = (top + down + y + high) / 2;
                c.disc(middleX, key, 0.52F, (coat.front() & 255) > 128 ? 0xFFC9C9CD : 0xFF3A3A3F);
                c.disc(middleX, key, 0.36F, front);
            }
            default -> {
            }
        }
    }

    // ---------------------------------------------------------------- on the picture

    /** The black part at the top, with its small speaker and the cameras, on top of whatever's there. */
    static void notch(Canvas c, Handset what) {
        float wide = notch(what), left = Canvas.MIDDLE - wide / 2, right = left + wide, ear = 1.25F, round = what == Handset.TEN ? 3.8F : 3.4F;
        // Where it meets the edge, the corners are round the other way.
        int steps = 9;
        float[] lefts = new float[steps + 1], rights = new float[steps + 1], ys = new float[steps + 1];
        for (int i = 0; i <= steps; i++) {
            float down = ear * i / steps, out = ear - (float) Math.sqrt(ear * ear - (ear - down) * (ear - down));
            lefts[i] = left - out;
            rights[i] = right + out;
            ys[i] = Canvas.Y + down;
        }
        c.paint.rows(lefts, rights, ys, Paint.Room.ALL, Canvas.BLACK);
        c.free(left, Canvas.Y - round, wide, NOTCH + round, round, Canvas.BLACK);
        boolean ten = what == Handset.TEN;
        // The later one has its speaker in the edge above.
        float y = ten ? Canvas.Y + 2.5F : Canvas.Y - 0.75F, half = ten ? 4.6F : 5.2F;
        c.free(Canvas.MIDDLE - half, y - 0.42F, half * 2, 0.84F, 0.42F, 0xFF1D1D21);
        float lens = ten ? Canvas.MIDDLE + 9.2F : Canvas.MIDDLE - 9.6F, middle = Canvas.Y + (ten ? 2.6F : 2.9F);
        eye(c, lens, middle, ten ? 1.35F : 1.5F);
        c.free((ten ? Canvas.MIDDLE - 13.4F : Canvas.MIDDLE + 9.6F) - 1.1F, middle - 1.1F, 2.2F, 2.2F, 1.1F, 0xFF100B12);
        if (ten) c.free(Canvas.MIDDLE + 13.6F - 0.8F, middle - 0.8F, 1.6F, 1.6F, 0.8F, 0xFF0E0C12);
    }

    /** The camera in the corner of the outer screen. */
    static void hole(Canvas c) {
        float x = Canvas.RIGHT - HOLE_X, y = Canvas.Y + HOLE_Y;
        c.free(x - HOLE, y - HOLE, HOLE * 2, HOLE * 2, HOLE, Canvas.BLACK);
        eye(c, x, y, 2.05F);
    }

    /** A small lens in something black. */
    static void eye(Canvas c, float x, float y, float r) {
        c.free(x - r, y - r, r * 2, r * 2, r, 0xFF15161B);
        c.free(x - r * 0.78F, y - r * 0.78F, r * 1.56F, r * 1.56F, r * 0.78F, 0xFF05060B, 0xFF10152C);
        c.free(x - r * 0.55F, y - r * 0.55F, r * 1.1F, r * 1.1F, r * 0.55F, 0xFF0B1030, 0xFF25418C);
        c.free(x - r * 0.2F, y - r * 0.18F, r * 0.4F, r * 0.4F, r * 0.2F, 0xFF030308);
        c.free(x - r * 0.42F, y - r * 0.46F, r * 0.24F, r * 0.24F, r * 0.12F, 0xD0FFFFFF);
    }
}
