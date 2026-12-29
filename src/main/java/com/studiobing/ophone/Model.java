package com.studiobing.ophone;

import java.util.ArrayList;
import java.util.List;

/**
 * The phone as a real thing: a frame with round edges, keys that stick out, and three lenses on a raised part of the back. It's all made of numbers when the
 * game starts, because a model from a file can't be this round. Right is x and up is y for whoever looks at the screen, and z comes toward them.
 */
final class Model {
    /** In the skin's pixels, which are a sixteenth of a block. A little larger than a real one, as everything in a player's hand is. */
    static final float WIDE = 3.3F, HIGH = 6.85F, DEEP = 0.46F;
    /** One of the pixels that the phone on the screen has. */
    private static final float DOT = WIDE / Pose.WIDTH;
    private static final float ROUND = (Canvas.ROUND + 3) * DOT, HALF = DEEP / 2, EDGE = 0.1F, GLASS = Pose.GLASS_X * DOT;

    /** What it's made of, which says how the light is on it. */
    enum Kind {
        METAL, LINE, BACK, PLATE, RING, BLACK, LENS, FLASH, SCREEN
    }

    /**
     * One corner after the other, four for each side.
     *
     * @param small only worth it from close up
     */
    record Side(Kind kind, boolean small, float[] x, float[] y, float[] z, float[] outX, float[] outY, float[] outZ, float[] u, float[] v) {
    }

    /** How much of the texture's width the screen has. */
    static final float SCREEN = 0.25F;
    /** Where the pictures are on it. It's twice as wide as it's high. */
    private static final float[] FRONT = {0, 0, SCREEN, 1}, REAR = {0.25F, 0, 0.5F, 1}, PLATE = {0.5F, 0, 0.75F, 0.5F}, LENS = {0.75F, 0, 1, 0.5F}, FLASH = {0.75F, 0.5F, 0.875F, 0.75F}, SENSOR = {0.875F, 0.5F, 1, 0.75F},
        WHITE = {0.6F, 0.8F, 0.65F, 0.9F};

    static final List<Side> SIDES = new ArrayList<>();

    /** A flat place that things stand on: where its middle is, and which ways are right, up, and out. */
    private record Place(float[] at, float[] right, float[] up, float[] out) {
        float[] point(float x, float y, float z) {
            float[] p = new float[3];
            for (int i = 0; i < 3; i++) p[i] = at[i] + right[i] * x + up[i] * y + out[i] * z;
            return p;
        }

        float[] way(float x, float y, float z) {
            float[] p = new float[3];
            float long_ = (float) Math.sqrt(x * x + y * y + z * z);
            for (int i = 0; i < 3; i++) p[i] = (right[i] * x + up[i] * y + out[i] * z) / long_;
            return p;
        }
    }

    /** All around something, and which way is out at each of its points. Counterclockwise for whoever looks at it. */
    private record Line(float[] x, float[] y, float[] outX, float[] outY, boolean[] marked) {
        static Line round(float wide, float high, float round, int steps, float... marks) {
            List<float[]> all = new ArrayList<>();
            for (int corner = 0; corner < 4; corner++) {
                float right = corner == 0 || corner == 3 ? 1 : -1, up = corner < 2 ? 1 : -1;
                for (int i = 0; i <= steps; i++) {
                    double turn = Math.PI / 2 * (corner + (double) i / steps);
                    float ox = (float) Math.cos(turn), oy = (float) Math.sin(turn);
                    all.add(new float[]{right * (wide / 2 - round) + ox * round, up * (high / 2 - round) + oy * round, ox, oy, 0});
                }
                // Down the left side and up the right one, with a mark at each of these heights.
                if (corner % 2 == 1) for (int i = 0; i < marks.length; i++) {
                    float y = corner == 1 ? marks[i] : -marks[i], half = 0.035F * (corner == 1 ? 1 : -1);
                    float side = corner == 1 ? -1 : 1;
                    all.add(new float[]{side * wide / 2, y + half, side, 0, 1});
                    all.add(new float[]{side * wide / 2, y - half, side, 0, 0});
                }
            }
            int count = all.size();
            Line line = new Line(new float[count], new float[count], new float[count], new float[count], new boolean[count]);
            for (int i = 0; i < count; i++) {
                float[] one = all.get(i);
                line.x[i] = one[0];
                line.y[i] = one[1];
                line.outX[i] = one[2];
                line.outY[i] = one[3];
                line.marked[i] = one[4] != 0;
            }
            return line;
        }

        int count() {
            return x.length;
        }
    }

    private Model() {
    }

    /**
     * A wall around a line, in as many rings as there are steps, each as smooth as if it was round.
     *
     * @param steps how far in and how far out each ring is
     */
    private static void wall(Place place, Line line, Kind kind, boolean small, float[]... steps) {
        for (int s = 0; s + 1 < steps.length; s++) {
            for (int i = 0; i < line.count(); i++) {
                int j = (i + 1) % line.count();
                Side side = side(line.marked[i] ? Kind.LINE : kind, small);
                corner(side, 0, place, line, i, steps, s);
                corner(side, 1, place, line, j, steps, s);
                corner(side, 2, place, line, j, steps, s + 1);
                corner(side, 3, place, line, i, steps, s + 1);
            }
        }
    }

    private static void corner(Side side, int corner, Place place, Line line, int i, float[][] steps, int s) {
        // Between two rings the light is halfway between theirs.
        float tilt = 0, up = 0;
        for (int k = Math.max(0, s - 1); k <= Math.min(steps.length - 2, s); k++) {
            float in = steps[k + 1][0] - steps[k][0], rise = steps[k + 1][1] - steps[k][1], far = (float) Math.sqrt(in * in + rise * rise);
            tilt += rise / far;
            up += in / far;
        }
        put(side, corner, place, line.x[i] - line.outX[i] * steps[s][0], line.y[i] - line.outY[i] * steps[s][0], steps[s][1], line.outX[i] * tilt, line.outY[i] * tilt, up, WHITE, 0.5F, 0.5F);
    }

    /** What's inside a line, in strips from the top down. */
    private static void lid(Place place, Line line, float in, float z, Kind kind, boolean small, float[] picture, boolean mirrored, float wide, float high) {
        int count = line.count();
        // From the very top, both ways around until they meet.
        int right = 0, left = 0;
        for (int i = 0; i < count; i++) if (line.y[i] > line.y[right] + 1e-5F || line.y[i] > line.y[right] - 1e-5F && line.x[i] > line.x[right]) right = i;
        left = (right + 1) % count;
        for (int done = 2; done < count; ) {
            int nextRight = Math.floorMod(right - 1, count), nextLeft = (left + 1) % count;
            Side side = side(kind, small);
            boolean last = done + 1 >= count;
            int[] corners = {right, left, nextLeft, last ? nextLeft : nextRight};
            for (int k = 0; k < 4; k++) {
                float x = line.x[corners[k]] - line.outX[corners[k]] * in, y = line.y[corners[k]] - line.outY[corners[k]] * in;
                put(side, k, place, x, y, z, 0, 0, 1, picture, 0.5F + (mirrored ? -x : x) / wide, 0.5F - y / high);
            }
            right = nextRight;
            left = nextLeft;
            done += 2;
        }
    }

    private static Side side(Kind kind, boolean small) {
        Side side = new Side(kind, small, new float[4], new float[4], new float[4], new float[4], new float[4], new float[4], new float[4], new float[4]);
        SIDES.add(side);
        return side;
    }

    private static void put(Side side, int i, Place place, float x, float y, float z, float outX, float outY, float outZ, float[] picture, float u, float v) {
        float[] at = place.point(x, y, z), out = place.way(outX, outY, outZ);
        side.x[i] = at[0];
        side.y[i] = at[1];
        side.z[i] = at[2];
        side.outX[i] = out[0];
        side.outY[i] = out[1];
        side.outZ[i] = out[2];
        side.u[i] = picture[0] + (picture[2] - picture[0]) * u;
        side.v[i] = picture[1] + (picture[3] - picture[1]) * v;
    }

    private static float[] three(float x, float y, float z) {
        return new float[]{x, y, z};
    }

    /** Something round that stands on a place. */
    private static Line disc(float round, int steps) {
        return Line.round(2 * round, 2 * round, round, steps);
    }

    static {
        Place front = new Place(three(0, 0, 0), three(1, 0, 0), three(0, 1, 0), three(0, 0, 1)), back = new Place(three(0, 0, 0), three(-1, 0, 0), three(0, 1, 0), three(0, 0, -1));
        // The frame, whose edges are round like the newer ones', and the lines for its antennas.
        float high = HIGH / 2 - 0.72F;
        Line around = Line.round(WIDE, HIGH, ROUND, 7, high, -high);
        wall(front, around, Kind.METAL, false, new float[]{EDGE, -HALF}, new float[]{0.03F, -HALF + 0.03F}, new float[]{0, -HALF + 0.11F}, new float[]{0, HALF - 0.11F}, new float[]{0.03F, HALF - 0.03F}, new float[]{EDGE - 0.02F, HALF});
        // Black around the picture, and the picture.
        wall(front, around, Kind.BLACK, false, new float[]{EDGE - 0.02F, HALF}, new float[]{GLASS, HALF + 0.004F});
        lid(front, Line.round(WIDE, HIGH, ROUND, 7), GLASS, HALF + 0.004F, Kind.SCREEN, false, FRONT, false, WIDE - 2 * GLASS, HIGH - 2 * GLASS);
        lid(back, Line.round(WIDE, HIGH, ROUND, 7), EDGE, HALF, Kind.BACK, false, REAR, false, WIDE, HIGH);

        // The part with the cameras is at the top left of the back.
        float plate = 1.62F, off = 0.17F, thick = 0.13F;
        Place on = new Place(back.point(-WIDE / 2 + off + plate / 2, HIGH / 2 - off - plate / 2, HALF), back.right, back.up, back.out);
        Line square = Line.round(plate, plate, 0.46F, 6);
        wall(on, square, Kind.PLATE, false, new float[]{0, 0}, new float[]{0, thick * 0.55F}, new float[]{0.02F, thick * 0.87F}, new float[]{0.07F, thick});
        lid(on, square, 0.07F, thick, Kind.PLATE, false, PLATE, false, plate, plate);
        Line ring = disc(0.325F, 5);
        for (float[] at : new float[][]{{-0.38F, 0.38F}, {-0.38F, -0.38F}, {0.38F, 0}}) {
            Place lens = new Place(on.point(at[0], at[1], thick), on.right, on.up, on.out);
            wall(lens, ring, Kind.RING, false, new float[]{0, 0}, new float[]{0, 0.12F}, new float[]{0.015F, 0.15F}, new float[]{0.04F, 0.16F});
            wall(lens, ring, Kind.BLACK, true, new float[]{0.04F, 0.16F}, new float[]{0.06F, 0.145F});
            lid(lens, ring, 0.05F, 0.147F, Kind.LENS, false, LENS, false, 0.55F, 0.55F);
        }
        Line small = disc(0.13F, 4);
        Place flash = new Place(on.point(0.42F, 0.52F, thick), on.right, on.up, on.out), sensor = new Place(on.point(0.42F, -0.52F, thick), on.right, on.up, on.out);
        wall(flash, small, Kind.RING, true, new float[]{0, 0}, new float[]{0.02F, 0.014F});
        lid(flash, small, 0.02F, 0.014F, Kind.FLASH, true, FLASH, false, 0.22F, 0.22F);
        wall(sensor, small, Kind.BLACK, true, new float[]{0, 0}, new float[]{0.02F, 0.012F});
        lid(sensor, small, 0.02F, 0.012F, Kind.LENS, true, SENSOR, false, 0.22F, 0.22F);
        Place hole = new Place(on.point(0.05F, 0.62F, thick), on.right, on.up, on.out);
        lid(hole, disc(0.035F, 2), 0, 0.004F, Kind.BLACK, true, WHITE, false, 1, 1);

        // The keys are where they are on the screen too: one above two on the left, a long one on the right, and the flat one for the camera under it.
        Place left = new Place(three(-WIDE / 2, 0, 0), three(0, 0, 1), three(0, 1, 0), three(-1, 0, 0)), right = new Place(three(WIDE / 2, 0, 0), three(0, 0, -1), three(0, 1, 0), three(1, 0, 0));
        for (float[] key : new float[][]{{-1, 30, 6, 0.05F}, {-1, 42, 13, 0.05F}, {-1, 58, 13, 0.05F}, {1, 46, 20, 0.05F}, {1, 100, 15, 0.012F}}) {
            Place side = key[0] < 0 ? left : right;
            float middle = HIGH / 2 - (key[1] + key[2] / 2) * DOT, out = key[3], in = Math.min(0.025F, out);
            Line line = Line.round(0.17F, key[2] * DOT, 0.08F, 3);
            Place at = new Place(side.point(0, middle, 0), side.right, side.up, side.out);
            wall(at, line, Kind.METAL, true, new float[]{0, 0}, new float[]{0, out - in}, new float[]{in, out});
            lid(at, line, in, out, Kind.METAL, true, WHITE, false, 100, 100);
        }

        // The port, a screw on each side of it, and the holes for the sound.
        Place bottom = new Place(three(0, -HIGH / 2, 0), three(1, 0, 0), three(0, 0, 1), three(0, -1, 0));
        lid(new Place(bottom.point(0, 0, 0.004F), bottom.right, bottom.up, bottom.out), Line.round(0.46F, 0.15F, 0.075F, 3), 0, 0, Kind.BLACK, true, WHITE, false, 100, 100);
        for (int way = -1; way <= 1; way += 2) for (int i = 0; i < 5; i++) {
            lid(new Place(bottom.point(way * (0.46F + i * 0.115F), 0, 0.004F), bottom.right, bottom.up, bottom.out), disc(0.036F, 2), 0, 0, Kind.BLACK, true, WHITE, false, 100, 100);
        }
    }
}
