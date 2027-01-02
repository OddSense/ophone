package com.studiobing.ophone;

import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The phone as a real thing, for each iPhone as it really is: how its frame is bent, what's on its front, where the cameras are, and every key and hole. It's all
 * made of numbers when it's needed for the first time, because a model from a file can't be this round. Right is x and up is y for whoever looks at the screen,
 * and z comes toward them.
 */
final class Model {
    /** How many of the skin's pixels a millimeter is, which are a sixteenth of a block. A little larger than on a real one, as everything in a player's hand is. */
    private static final float MM = 6.85F / 149.6F, THICKER = 1.2F;
    /** How far the round edge of a new one goes in. */
    private static final float EDGE = 0.1F;

    /** What it's made of, which says how the light is on it, and where its color comes from. */
    enum Kind {
        METAL, LINE, BACK, PLATE, RING, BLACK, LENS, FLASH, SCREEN,
        /** Around the picture of the ones with a key below it. */
        FRONT,
        /** The mark on the back, and a part of the back with a color of its own. */
        MARK, OTHER,
        /** Polished steel. */
        CHROME,
        /** The part that belongs to the screen on the outside of one that opens, while the other one is the inner screen. */
        COVER
    }

    /**
     * One corner after the other, four for each side.
     *
     * @param small only worth it from close up
     * @param moves whether it's on the half that opens
     */
    record Side(Kind kind, boolean small, boolean moves, float[] x, float[] y, float[] z, float[] outX, float[] outY, float[] outZ, float[] u, float[] v) {
    }

    /** How much of the texture's width the screen has. */
    static final float SCREEN = 0.25F;
    /** Where the pictures are on it. It's twice as wide as it's high. */
    private static final float[] FRONT = {0, 0, SCREEN, 1}, REAR = {0.25F, 0, 0.5F, 1}, PLATE = {0.5F, 0, 0.75F, 0.5F}, LENS = {0.75F, 0, 1, 0.5F}, FLASH = {0.75F, 0.5F, 0.875F, 0.75F}, SENSOR = {0.875F, 0.5F, 1, 0.75F},
        WHITE = {0.6F, 0.8F, 0.65F, 0.9F};
    /** How wide the picture for the screen is for its height, for the phones of others, whose real one nobody knows. */
    private static final float PICTURE = 72F / 156;

    final Handset what;
    /** How large it is, closed and open. */
    final float wide, high, deep, openWide;
    /** Around what the half turns that opens, and how far its back is behind the middle, or 0. */
    final float hinge, back;
    final List<Side> sides = new ArrayList<>();
    private boolean moves;
    /** How the frame bends from the back to the front, which is what the keys stand on. */
    private float[][] bent = {};

    private static final Map<Handset, Model> ALL = new EnumMap<>(Handset.class);

    static Model of(Handset what) {
        return ALL.computeIfAbsent(what, Model::new);
    }

    /** @param open from 0 to 1 */
    float wide(float open) {
        return wide + (openWide - wide) * open;
    }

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

        /** The same one somewhere else on it. */
        Place on(float x, float y, float z) {
            return new Place(point(x, y, z), right, up, out);
        }
    }

    /** All around something, and which way is out at each of its points. Counterclockwise for whoever looks at it. */
    private record Line(float[] x, float[] y, float[] outX, float[] outY, boolean[] marked) {
        static Line round(float wide, float high, float round, int steps, float... marks) {
            return round(wide, high, round, round, steps, marks);
        }

        /** @param left how round the corners on the left are */
        static Line round(float wide, float high, float round, float left, int steps, float... marks) {
            List<float[]> all = new ArrayList<>();
            for (int corner = 0; corner < 4; corner++) {
                float right = corner == 0 || corner == 3 ? 1 : -1, up = corner < 2 ? 1 : -1, r = right > 0 ? round : left;
                for (int i = 0; i <= steps; i++) {
                    double turn = Math.PI / 2 * (corner + (double) i / steps);
                    float ox = (float) Math.cos(turn), oy = (float) Math.sin(turn);
                    all.add(new float[]{right * (wide / 2 - r) + ox * r, up * (high / 2 - r) + oy * r, ox, oy, 0});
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

    /**
     * A wall around a line, in as many rings as there are steps, each as smooth as if it was round.
     *
     * @param steps how far in and how far out each ring is
     */
    private void wall(Place place, Line line, Kind kind, boolean small, float[]... steps) {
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
    private void lid(Place place, Line line, float in, float z, Kind kind, boolean small, float[] picture, float wide, float high) {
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
                put(side, k, place, x, y, z, 0, 0, 1, picture, 0.5F + x / wide, 0.5F - y / high);
            }
            right = nextRight;
            left = nextLeft;
            done += 2;
        }
    }

    /** A lid in one color. */
    private void lid(Place place, Line line, float in, float z, Kind kind, boolean small) {
        lid(place, line, in, z, kind, small, WHITE, 100, 100);
    }

    private Side side(Kind kind, boolean small) {
        Side side = new Side(kind, small, moves, new float[4], new float[4], new float[4], new float[4], new float[4], new float[4], new float[4], new float[4]);
        sides.add(side);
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

    private static float[] at(float in, float z) {
        return new float[]{in, z};
    }

    // ---------------------------------------------------------------- all of them

    private Model(Handset what) {
        this.what = what;
        // The first one of all is what it always was here, and everything else is as large next to it as it really is.
        wide = what == Handset.PRO_16 ? 3.3F : what.wide * MM;
        high = what.high * MM;
        deep = what == Handset.PRO_16 ? 0.46F : what.deep * MM * THICKER;
        if (what.folds()) {
            openWide = OPEN * MM;
            back = THIN / 2 * MM * THICKER;
            hinge = halves();
        } else {
            openWide = wide;
            hinge = back = 0;
            Place front = new Place(three(0, 0, 0), three(1, 0, 0), three(0, 1, 0), three(0, 0, 1)), back = new Place(three(0, 0, 0), three(-1, 0, 0), three(0, 1, 0), three(0, 0, -1));
            if (what.front == Handset.Front.BUTTON) old(front, back);
            else modern(front, back);
            keys(wide, high, deep, what.keys, 0);
            port(0, 0, what.front == Handset.Front.BUTTON);
        }
    }

    /** From one of the pixels of the phone on the screen to the skin's. */
    private float dot() {
        return high / what.size.high();
    }

    private void modern(Place front, Place back) {
        float half = deep / 2, line = high / 2 - 0.72F, dot = dot(), round = what.size.corner() * dot;
        Line around = Line.round(wide, high, round, 7, line, -line);
        // The edges were round until the 11 and are again since the 15. In between and on the X's glass they're different.
        float[][] frame = what == Handset.THIRTEEN ? new float[][]{at(EDGE * 0.7F, -half), at(0.02F, -half + 0.01F), at(0, -half + 0.03F), at(0, half - 0.03F), at(0.02F, half - 0.01F), at(EDGE * 0.6F, half)}
            : what == Handset.TEN ? new float[][]{at(0.17F, -half), at(0.07F, -half + 0.05F), at(0.02F, -half + 0.12F), at(0, 0), at(0.02F, half - 0.12F), at(0.07F, half - 0.04F), at(EDGE, half)}
            : new float[][]{at(EDGE, -half), at(0.03F, -half + 0.03F), at(0, -half + 0.11F), at(0, half - 0.11F), at(0.03F, half - 0.03F), at(EDGE - 0.02F, half)};
        if (what == Handset.AIR) {
            // It's so thin that it's round all the way.
            frame = new float[][]{at(EDGE, -half), at(0.04F, -half + 0.02F), at(0, -half * 0.35F), at(0, half * 0.35F), at(0.04F, half - 0.02F), at(EDGE - 0.02F, half)};
        }
        bent = frame;
        wall(front, around, what == Handset.TEN || what == Handset.AIR ? Kind.CHROME : Kind.METAL, false, frame);
        // Black around the picture, and the picture.
        float in = frame[frame.length - 1][0], glass = (Pose.GLASS_X - what.size.left()) * dot;
        wall(front, around, Kind.BLACK, false, at(in, half), at(glass, half + 0.004F));
        screen(front, 0, 0, what.size.glass() * dot, Pose.GLASS_HEIGHT * dot, what.size.round() * dot, half + 0.004F, Kind.SCREEN);
        if (what.front == Handset.Front.NOTCH) notch(front, half + 0.006F, dot);

        Line plain = Line.round(wide, high, round, 7);
        if (what == Handset.PRO_16) {
            lid(back, plain, EDGE, half, Kind.BACK, false, REAR, wide, high);
            float plate = 1.62F, off = 0.17F, thick = 0.13F;
            Place on = back.on(-wide / 2 + off + plate / 2, high / 2 - off - plate / 2, half);
            plate(on, plate, plate, 0.46F, thick, PLATE);
            for (float[] at : new float[][]{{-0.38F, 0.38F}, {-0.38F, -0.38F}, {0.38F, 0}}) lens(on.on(at[0], at[1], thick), 0.325F, 0.16F);
            flash(on.on(0.42F, 0.52F, thick), 0.13F);
            sensor(on.on(0.42F, -0.52F, thick), 0.13F);
            hole(on.on(0.05F, 0.62F, thick), 0.035F);
            return;
        }
        lid(back, plain, frame[0][0], half, Kind.BACK, false);
        mark(back.on(0, what == Handset.PRO_17 ? -high * 0.06F : 0, half));
        float left = -wide / 2, top = high / 2;
        switch (what) {
            case TEN -> {
                // One above the other, with the flash in between.
                Place on = back.on(left + 11.6F * MM, top - 17.9F * MM, half);
                float thick = 1.3F * MM;
                plate(on, 11.6F * MM, 25.2F * MM, 5.8F * MM, thick, WHITE);
                lens(on.on(0, 7 * MM, thick), 4.9F * MM, 0.02F);
                lens(on.on(0, -7 * MM, thick), 4.9F * MM, 0.02F);
                flash(on.on(0, 0.4F * MM, thick), 1.5F * MM);
                hole(on.on(0, -1.9F * MM, thick), 0.5F * MM);
            }
            case THIRTEEN -> {
                // The two are at an angle on this one only.
                Place on = back.on(left + 17.6F * MM, top - 17.6F * MM, half);
                float thick = 1.2F * MM, far = 6.2F * MM;
                plate(on, 28.4F * MM, 28.4F * MM, 7.4F * MM, thick, WHITE);
                lens(on.on(-far, far, thick), 6.1F * MM, 1.7F * MM);
                lens(on.on(far, -far, thick), 6.1F * MM, 1.7F * MM);
                flash(on.on(6.4F * MM, 6.4F * MM, thick), 2.6F * MM);
                hole(on.on(-6.4F * MM, -6.4F * MM, thick), 0.7F * MM);
            }
            case SEVENTEEN -> {
                Place on = back.on(left + 13.2F * MM, top - 20.6F * MM, half);
                float thick = 1.7F * MM;
                plate(on, 15.4F * MM, 31.6F * MM, 7.7F * MM, thick, WHITE);
                lens(on.on(0, 8 * MM, thick), 6.4F * MM, 1.5F * MM);
                lens(on.on(0, -8 * MM, thick), 6.4F * MM, 1.5F * MM);
                flash(back.on(left + 27.8F * MM, top - 20.6F * MM, half), 2.6F * MM);
                hole(back.on(left + 21.7F * MM, top - 20.6F * MM, half), 0.7F * MM);
            }
            case PRO_17 -> {
                // From side to side, out of the same piece as the frame, and a window of glass below it.
                float across = wide - 3.2F * MM, tall = 38.5F * MM, thick = 2.6F * MM;
                Place on = back.on(0, top - 1.6F * MM - tall / 2, half);
                wall(on, Line.round(across, tall, 12.4F * MM, 6), Kind.OTHER, false, at(0, 0), at(0.9F * MM, thick * 0.72F), at(1.5F * MM, thick * 0.95F), at(2.6F * MM, thick));
                lid(on, Line.round(across, tall, 12.4F * MM, 6), 2.6F * MM, thick, Kind.OTHER, false);
                float x = -across / 2, first = x + 11.6F * MM, second = x + 27.4F * MM;
                lens(on.on(first, 9.1F * MM, thick), 7.3F * MM, 1.7F * MM);
                lens(on.on(first, -9.1F * MM, thick), 7.3F * MM, 1.7F * MM);
                lens(on.on(second, 0, thick), 7.3F * MM, 1.7F * MM);
                flash(on.on(-x - 9.6F * MM, 9.8F * MM, thick), 3.3F * MM);
                hole(on.on(-x - 9.6F * MM, 0, thick), 0.7F * MM);
                sensor(on.on(-x - 9.6F * MM, -9.8F * MM, thick), 3.3F * MM);
                Line pane = Line.round(wide - 11.2F * MM, 96 * MM, 7 * MM, 6);
                lid(back.on(0, -high / 2 + 5.4F * MM + 48 * MM, half), pane, 0, 0.004F, Kind.PLATE, false);
            }
            case AIR -> {
                float across = wide - 5.4F * MM, tall = 19.4F * MM, thick = 3.6F * MM;
                Place on = back.on(0, top - 3.4F * MM - tall / 2, half);
                Line bar = Line.round(across, tall, tall / 2, 8);
                wall(on, bar, Kind.PLATE, false, at(0, 0), at(0.5F * MM, thick * 0.62F), at(1.2F * MM, thick * 0.9F), at(2.4F * MM, thick));
                lid(on, bar, 2.4F * MM, thick, Kind.PLATE, false);
                lens(on.on(-across / 2 + 10.4F * MM, 0, thick), 7.4F * MM, 1.5F * MM);
                hole(on.on(across / 2 - 17.6F * MM, 0, thick), 0.7F * MM);
                flash(on.on(across / 2 - 10.4F * MM, 0, thick), 2.9F * MM);
            }
            default -> throw new IllegalStateException(what + " has no back");
        }
    }

    /** The ones with a key below the picture. */
    private void old(Place front, Place back) {
        float half = deep / 2, dot = dot(), round = what.size.corner() * dot, line = high / 2 - (what == Handset.SIX_S ? 9.5F : 11.2F) * MM, left = -wide / 2, top = high / 2;
        Kind metal = what == Handset.ORIGINAL || what == Handset.FOUR ? Kind.CHROME : Kind.METAL;
        Line around = what == Handset.ORIGINAL || what == Handset.FIVE_C ? Line.round(wide, high, round, 8) : Line.round(wide, high, round, 8, line, -line);
        float[][] frame = switch (what) {
            // A thin back that bends up to a wide ring of polished steel.
            case ORIGINAL -> new float[][]{at(0.2F, -half), at(0.09F, -half + 0.05F), at(0.025F, -half + 0.16F), at(0, -half + 0.3F), at(0, half - 0.1F), at(0.02F, half - 0.03F), at(0.06F, half), at(0.12F, half - 0.012F)};
            // Two panes of glass with a flat band between them that sticks out a little.
            case FOUR -> new float[][]{at(0.03F, -half), at(0.03F, -half + 0.07F), at(0, -half + 0.075F), at(0, half - 0.075F), at(0.03F, half - 0.07F), at(0.03F, half)};
            case FIVE_S -> new float[][]{at(0.05F, -half), at(0, -half + 0.045F), at(0, half - 0.045F), at(0.05F, half)};
            case FIVE_C -> new float[][]{at(0.17F, -half), at(0.08F, -half + 0.035F), at(0.025F, -half + 0.1F), at(0, -half + 0.2F), at(0, half - 0.03F), at(0.035F, half)};
            default -> new float[][]{at(0.16F, -half), at(0.075F, -half + 0.03F), at(0.02F, -half + 0.09F), at(0, 0), at(0.02F, half - 0.09F), at(0.06F, half - 0.035F), at(0.1F, half)};
        };
        bent = frame;
        if (what == Handset.FOUR) {
            // The edges of the glass, which are black or white, and then the steel.
            wall(front, around, Kind.BACK, false, frame[0], frame[1]);
            wall(front, around, metal, false, frame[1], frame[2], frame[3], frame[4]);
            wall(front, around, Kind.FRONT, false, frame[4], frame[5]);
        } else if (what == Handset.ORIGINAL) {
            wall(front, around, Kind.BACK, false, frame[0], frame[1], frame[2], frame[3]);
            wall(front, around, metal, false, frame[3], frame[4], frame[5], frame[6], frame[7]);
        } else wall(front, around, metal, false, frame);
        float in = frame[frame.length - 1][0], z = frame[frame.length - 1][1];
        Line plain = Line.round(wide, high, round, 8);
        lid(front, plain, in, z, Kind.FRONT, false);
        // The glass isn't always in the middle.
        float below = (Pose.GLASS_Y + Pose.GLASS_HEIGHT / 2F - what.size.top() - what.size.high() / 2F) * dot;
        screen(front, 0, -below, what.size.glass() * dot, Pose.GLASS_HEIGHT * dot, 0, z + 0.004F, Kind.SCREEN);
        for (Bezel.Piece piece : Bezel.pieces(what)) {
            float x = (piece.x() - what.size.left() - what.size.wide() / 2F) * dot, y = -(piece.y() - what.size.top() - what.size.high() / 2F) * dot, r = piece.size() * dot;
            Place there = front.on(x, y, z + 0.003F);
            switch (piece.what()) {
                case SPEAKER -> lid(there, Line.round(piece.wide() * dot, r, r / 2, 4), 0, 0, Kind.BLACK, true);
                case CAMERA -> lid(there, disc(r / 2, 4), 0, 0, Kind.LENS, true, SENSOR, r, r);
                case SENSOR -> lid(there, disc(r / 2, 3), 0, 0, Kind.BLACK, true);
                case SQUARE_KEY -> {
                    Line key = disc(r / 2, 8);
                    wall(there, key, Kind.FRONT, false, at(0, 0), at(0.02F, 0.004F), at(0.05F, -0.002F));
                    lid(there, key, 0.05F, -0.002F, Kind.FRONT, false);
                    // Only the outline of a square with round corners.
                    Line square = Line.round(r * 0.36F, r * 0.36F, r * 0.09F, 3);
                    wall(there, square, Kind.LINE, true, at(-0.012F, 0.0045F), at(0.012F, 0.005F));
                }
                case TOUCH_KEY -> {
                    Line key = disc(r / 2, 8);
                    wall(there, key, Kind.METAL, false, at(0, 0), at(0.006F, 0.006F), at(0.028F, 0.006F), at(0.034F, 0.001F));
                    lid(there, key, 0.034F, 0.001F, Kind.FRONT, false);
                }
            }
        }

        lid(back, plain, frame[0][0], half, what == Handset.FIVE_S || what == Handset.SIX_S || what == Handset.ORIGINAL ? Kind.BACK : Kind.PLATE, false);
        mark(back.on(0, high * (what == Handset.ORIGINAL ? 0.12F : 0.14F), half));
        switch (what) {
            case ORIGINAL -> {
                // The lowest part is black plastic, so the signal gets through.
                strip(back, plain, frame[0][0], -high / 2, -high / 2 + 26.4F * MM, half + 0.003F, Kind.BLACK);
                Place on = back.on(left + 9.4F * MM, top - 9.6F * MM, half);
                ring(on, 3.4F * MM);
                lens(on, 2.3F * MM, 0.01F);
            }
            case FOUR -> {
                Place on = back.on(left + 9.6F * MM, top - 8.9F * MM, half);
                lens(on, 3.6F * MM, 0.012F);
                flash(back.on(left + 17.4F * MM, top - 8.9F * MM, half), 1.7F * MM);
                hole(back.on(left + 14 * MM, top - 8.9F * MM, half), 0.4F * MM);
            }
            case FIVE_S -> {
                // Glass at both ends in the color of the front.
                strip(back, plain, frame[0][0], high / 2 - 14.6F * MM, high / 2, half + 0.003F, Kind.FRONT);
                strip(back, plain, frame[0][0], -high / 2, -high / 2 + 9.8F * MM, half + 0.003F, Kind.FRONT);
                float up = top - 7.8F * MM;
                lens(back.on(left + 8.6F * MM, up, half), 3.8F * MM, 0.012F);
                hole(back.on(left + 14.2F * MM, up, half), 0.5F * MM);
                // Two lights in one pill, a white one and an orange one.
                pill(back.on(left + 18.4F * MM, up, half + 0.004F), 3 * MM, 6.2F * MM);
            }
            case FIVE_C -> {
                float up = top - 8.6F * MM;
                lens(back.on(left + 9.2F * MM, up, half), 3.9F * MM, 0.012F);
                hole(back.on(left + 14.9F * MM, up, half), 0.5F * MM);
                flash(back.on(left + 19 * MM, up, half), 1.9F * MM);
            }
            default -> {
                // Two lines of plastic from side to side.
                for (int way = -1; way <= 1; way += 2) {
                    float y = way * (high / 2 - 10.2F * MM);
                    strip(back, plain, frame[0][0], y - 0.8F * MM, y + 0.8F * MM, half + 0.003F, Kind.LINE);
                }
                float up = top - 7.4F * MM;
                ring(back.on(left + 9.6F * MM, up, half), 4.6F * MM);
                lens(back.on(left + 9.6F * MM, up, half), 4.1F * MM, 0.8F * MM);
                hole(back.on(left + 16.2F * MM, up, half), 0.5F * MM);
                flash(back.on(left + 21.2F * MM, up, half), 2.3F * MM);
            }
        }
    }

    // ---------------------------------------------------------------- the one that opens

    /** In millimeters: how wide it is when it's open, how thin, and how much room there is between the halves when it's closed. */
    private static final float OPEN = 164.6F, THIN = 5.2F, BETWEEN = 0.9F;

    /**
     * Both halves as they are when it's open, with the hinge in the middle.
     *
     * @return how far in front of the middle of the phone the hinge turns
     */
    private float halves() {
        float w = OPEN / 2 * MM, thin = THIN * MM * THICKER, half = thin / 2, round = 15.4F * MM, line = high / 2 - 0.9F;
        for (int which = 0; which < 2; which++) {
            // The one on the right stays, and has the cameras.
            boolean left = which == 1;
            moves = left;
            float middle = left ? -w / 2 : w / 2;
            Place front = new Place(three(middle, 0, 0), three(1, 0, 0), three(0, 1, 0), three(0, 0, 1)), back = new Place(three(middle, 0, 0), three(-1, 0, 0), three(0, 1, 0), three(0, 0, -1));
            float sharp = 0.02F;
            Line around = Line.round(w, high, left ? sharp : round, left ? round : sharp, 7, line, -line);
            bent = new float[][]{at(0.05F, -half), at(0.015F, -half + 0.02F), at(0, -half + 0.05F), at(0, half - 0.05F), at(0.015F, half - 0.02F), at(0.05F, half)};
            wall(front, around, Kind.METAL, false, bent);
            // Half of the inner screen, which goes on over the hinge without a gap.
            float edge = 3.35F * MM, across = w - edge, tall = high - 2 * edge, r = 12.4F * MM;
            wall(front, around, Kind.BLACK, false, at(0.05F, half), at(0.09F, half + 0.002F));
            lid(front, around, 0.09F, half + 0.002F, Kind.BLACK, false);
            Line glass = Line.round(across, tall, left ? 0.001F : r, left ? r : 0.001F, 7);
            inner(front.on(left ? edge / 2 : -edge / 2, 0, 0), glass, half + 0.005F, across, tall, left);
            // Seen from behind, right and left are the other way around.
            Line behind = Line.round(w, high, left ? round : sharp, left ? sharp : round, 7);
            if (left) {
                // The outer screen.
                lid(back, behind, 0.05F, half, Kind.BLACK, false);
                float cw = 77.7F * MM, ch = 112.6F * MM;
                screen(back.on(w / 2 - 2.6F * MM - cw / 2, 0, 0), 0, 0, cw, ch, 7.6F * MM, half + 0.004F, Kind.COVER);
            } else {
                lid(back, behind, 0.05F, half, Kind.BACK, false);
                mark(back.on(0, 0, half));
                float across2 = 57 * MM, tall2 = 23.4F * MM, thick = 2.2F * MM;
                Place on = back.on(-w / 2 + 3.6F * MM + across2 / 2, high / 2 - 3.6F * MM - tall2 / 2, half);
                plate(on, across2, tall2, tall2 / 2, thick, WHITE);
                lens(on.on(-across2 / 2 + 11.8F * MM, 0, thick), 8.2F * MM, 1.7F * MM);
                lens(on.on(-across2 / 2 + 29.6F * MM, 0, thick), 8.2F * MM, 1.7F * MM);
                pill(on.on(across2 / 2 - 10 * MM, 4.4F * MM, thick + 0.004F), 4.6F * MM, 2.2F * MM);
                hole(on.on(across2 / 2 - 10 * MM, -1.2F * MM, thick), 0.6F * MM);
            }
        }
        moves = false;
        keys(OPEN * MM, high, thin, what.keys(true), 0);
        port(OPEN / 4 * MM, 0, false);
        return half + BETWEEN / 2 * MM * THICKER;
    }

    /** One half of the inner screen's picture. */
    private void inner(Place place, Line glass, float z, float across, float tall, boolean left) {
        // A picture of the phone's own has both halves next to each other. The one for all others is on each of them once.
        int from = sides.size();
        lid(place, glass, 0, z, Kind.SCREEN, false, new float[]{0, 0, 1, 1}, across, tall);
        for (Side side : sides.subList(from, sides.size())) for (int i = 0; i < 4; i++) {
            side.u[i] = left ? side.u[i] / 2 : 0.5F + side.u[i] / 2;
        }
    }

    // ---------------------------------------------------------------- pieces

    /** A picture that's lit from behind, from 0 to 1 in both directions, see {@link #others}. */
    private void screen(Place place, float x, float y, float wide, float high, float round, float z, Kind kind) {
        lid(place.on(x, y, 0), Line.round(wide, high, Math.max(0.002F, round), 7), 0, z, kind, false, new float[]{0, 0, 1, 1}, wide, high);
    }

    /** Turns a place on the half that opens, and the way that's out there. @param closed how far it's closed, from 0 to 1 */
    void fold(Vector3f at, Vector3f out, boolean moves, float closed, float cos, float sin) {
        if (moves) {
            float x = at.x, z = at.z - hinge, right = out.x, near = out.z;
            at.x = x * cos + z * sin;
            at.z = hinge - x * sin + z * cos;
            out.x = right * cos + near * sin;
            out.z = near * cos - right * sin;
        }
        shift(at, closed);
    }

    /** What's in the middle of the whole phone stays there. */
    void shift(Vector3f at, float closed) {
        at.x -= closed * (openWide / 4 - bulge(closed) / 2);
        at.z -= closed * hinge;
    }

    /** How far the hinge sticks out. */
    float bulge(float closed) {
        return closed * (wide - openWide / 2);
    }

    /** Where in the texture the picture is that all others have on their screen: the top of it on wide ones, so nothing is stretched. */
    float[] others(Side side, int corner) {
        float u = side.u[corner], v = side.v[corner];
        if (side.kind == Kind.SCREEN && what.folds()) u = u * 2 % 1.0001F;
        int glass = side.kind == Kind.SCREEN && what.folds() ? what.open.glass() / 2 : what.size.glass();
        return new float[]{FRONT[0] + (FRONT[2] - FRONT[0]) * u, v * Math.min(1, PICTURE * Pose.GLASS_HEIGHT / glass)};
    }

    private void plate(Place on, float wide, float high, float round, float thick, float[] picture) {
        Line line = Line.round(wide, high, round, 6);
        wall(on, line, Kind.PLATE, false, at(0, 0), at(0, thick * 0.55F), at(0.02F, thick * 0.87F), at(0.07F, thick));
        if (picture == WHITE) lid(on, line, 0.07F, thick, Kind.PLATE, false);
        else lid(on, line, 0.07F, thick, Kind.PLATE, false, picture, wide, high);
    }

    /** @param high how far its ring sticks out */
    private void lens(Place on, float round, float high) {
        Line ring = disc(round, 5);
        float edge = Math.min(0.04F, round * 0.16F), low = Math.min(0.013F, high / 2);
        wall(on, ring, Kind.RING, false, at(0, 0), at(0, high * 0.75F), at(edge * 0.4F, high * 0.94F), at(edge, high));
        wall(on, ring, Kind.BLACK, true, at(edge, high), at(edge * 1.5F, high - low));
        lid(on, ring, edge * 1.25F, high - low + 0.003F, Kind.LENS, false, LENS, 2 * (round - edge * 1.25F), 2 * (round - edge * 1.25F));
    }

    private void flash(Place on, float round) {
        Line small = disc(round, 4);
        wall(on, small, Kind.RING, true, at(0, 0), at(0.02F, 0.014F));
        lid(on, small, 0.02F, 0.014F, Kind.FLASH, true, FLASH, 2 * round - 0.04F, 2 * round - 0.04F);
    }

    /** A flash that's longer than it's wide, or the other way around. */
    private void pill(Place on, float wide, float high) {
        lid(on, Line.round(wide, high, Math.min(wide, high) / 2, 4), 0, 0, Kind.FLASH, true, FLASH, wide, high);
    }

    private void sensor(Place on, float round) {
        Line small = disc(round, 4);
        wall(on, small, Kind.BLACK, true, at(0, 0), at(0.02F, 0.012F));
        lid(on, small, 0.02F, 0.012F, Kind.LENS, true, SENSOR, 2 * round - 0.04F, 2 * round - 0.04F);
    }

    private void hole(Place on, float round) {
        lid(on, disc(round, 2), 0, 0.004F, Kind.BLACK, true);
    }

    /** Polished, around a camera. */
    private void ring(Place on, float round) {
        wall(on, disc(round, 5), Kind.CHROME, true, at(0, 0), at(0.004F, 0.012F), at(0.03F, 0.012F));
    }

    /** The o in the middle of the back. */
    private void mark(Place on) {
        wall(on, disc(6.2F * MM, 9), Kind.MARK, false, at(0, 0.004F), at(2.4F * MM, 0.0045F));
    }

    /** What's between two heights of something that's round at its corners. */
    private void strip(Place place, Line line, float in, float from, float to, float z, Kind kind) {
        // As many heights as there are corners in it, and how far it goes to the right at each.
        float[] ys = java.util.stream.IntStream.range(0, line.count()).mapToObj(i -> line.y[i] - line.outY[i] * in).filter(y -> y > from + 1e-3F && y < to - 1e-3F).sorted().distinct()
            .collect(java.util.stream.Collectors.collectingAndThen(java.util.stream.Collectors.toList(), list -> {
                float[] all = new float[list.size() + 2];
                all[0] = Math.max(from, -high / 2 + in);
                for (int i = 0; i < list.size(); i++) all[i + 1] = list.get(i);
                all[all.length - 1] = Math.min(to, high / 2 - in);
                return all;
            }));
        for (int i = 0; i + 1 < ys.length; i++) {
            if (ys[i + 1] - ys[i] < 1e-4F) continue;
            float low = across(line, in, ys[i]), up = across(line, in, ys[i + 1]);
            Side side = side(kind, false);
            float[][] corners = {{up, ys[i + 1]}, {-up, ys[i + 1]}, {-low, ys[i]}, {low, ys[i]}};
            for (int k = 0; k < 4; k++) put(side, k, place, corners[k][0], corners[k][1], z, 0, 0, 1, WHITE, 0.5F, 0.5F);
        }
    }

    /** How far to the right it goes at a height. */
    private static float across(Line line, float in, float y) {
        float most = 0;
        for (int i = 0; i < line.count(); i++) {
            int j = (i + 1) % line.count();
            float x1 = line.x[i] - line.outX[i] * in, y1 = line.y[i] - line.outY[i] * in, x2 = line.x[j] - line.outX[j] * in, y2 = line.y[j] - line.outY[j] * in;
            if (y < Math.min(y1, y2) - 1e-4F || y > Math.max(y1, y2) + 1e-4F) continue;
            most = Math.max(most, Math.abs(y2 - y1) < 1e-5F ? Math.max(x1, x2) : x1 + (x2 - x1) * Math.clamp((y - y1) / (y2 - y1), 0, 1));
        }
        return most;
    }

    /** The black part at the top of the picture. */
    private void notch(Place front, float z, float dot) {
        float across = Bezel.notch(what) * dot, tall = Bezel.NOTCH * dot, top = (Pose.GLASS_HEIGHT / 2F) * dot;
        lid(front.on(0, top - tall / 2, 0), Line.round(across, tall, 3 * dot, 5), 0, z, Kind.BLACK, false);
        // Its upper corners aren't round, and it goes on into the black above it.
        lid(front.on(0, top - tall / 4 + dot / 2, 0), Line.round(across, tall / 2 + dot, 0.002F, 1), 0, z, Kind.BLACK, false);
    }

    /** The keys are where they are on the screen too. */
    private void keys(float wide, float high, float deep, Handset.Key[] keys, float middle) {
        Place left = new Place(three(middle - wide / 2, 0, 0), three(0, 0, 1), three(0, 1, 0), three(-1, 0, 0)), right = new Place(three(middle + wide / 2, 0, 0), three(0, 0, -1), three(0, 1, 0), three(1, 0, 0)),
            top = new Place(three(middle, high / 2, 0), three(0, 0, -1), three(1, 0, 0), three(0, 1, 0));
        float dot = dot(), thick = Math.min(0.17F, deep * 0.42F), z = flat(thick), sunk = Math.max(bent(z - thick / 2), bent(z + thick / 2)) + 0.02F;
        for (Handset.Key key : keys) {
            Place side = key.edge() == Handset.Edge.LEFT ? left : key.edge() == Handset.Edge.RIGHT ? right : top;
            float out = key.out() * 0.05F, in = Math.min(0.025F, out), at = key.from() + key.length() / 2;
            // From the top for those on the sides, and from the left for those on the top.
            float along = key.edge() == Handset.Edge.TOP ? -wide / 2 + (at - keysFrom()) * dot : high / 2 - (at - what.size.top()) * dot;
            Line line = Line.round(thick, key.length() * dot, thick * 0.47F, 3);
            // The ways to the right are toward the back on the right side and on the top.
            Place there = side.on(key.edge() == Handset.Edge.LEFT ? z : -z, along, 0);
            Kind kind = what == Handset.ORIGINAL || what == Handset.FOUR ? Kind.CHROME : Kind.METAL;
            // It begins inside of the frame. On one that's round there, it would hang in the air otherwise.
            wall(there, line, kind, true, at(0, -sunk), at(0, out - in), at(in, out));
            lid(there, line, in, out, kind, true);
        }
    }

    /** How far in the frame is at a depth. */
    private float bent(float z) {
        if (z <= bent[0][1]) return bent[0][0];
        for (int i = 0; i + 1 < bent.length; i++) {
            float from = bent[i][1], to = bent[i + 1][1];
            if (z <= to && to > from) return bent[i][0] + (bent[i + 1][0] - bent[i][0]) * (z - from) / (to - from);
        }
        return bent[bent.length - 1][0];
    }

    /** The middle of a key, which is as near to the middle of the phone as it can be without leaving the part of the frame that's flat. */
    private float flat(float thick) {
        float from = Float.MAX_VALUE, to = -Float.MAX_VALUE;
        for (float[] one : bent) if (one[0] == 0) {
            from = Math.min(from, one[1]);
            to = Math.max(to, one[1]);
        }
        return to - from <= thick ? (from + to) / 2 : Within.of(0, from + thick / 2, to - thick / 2);
    }

    /** Where the left side is that the keys on the top are measured from. */
    private float keysFrom() {
        return what.folds() ? what.open.left() : what.size.left();
    }

    /** What's at the bottom: the port, a screw on each side of it, and the holes for the sound. */
    private void port(float middle, float z, boolean old) {
        Place bottom = new Place(three(middle, -high / 2, z), three(1, 0, 0), three(0, 0, 1), three(0, -1, 0));
        // Until the 5, the port was a wide one.
        float across = what == Handset.ORIGINAL || what == Handset.FOUR ? 0.98F : old ? 0.36F : 0.46F;
        lid(bottom.on(0, 0, 0.004F), Line.round(across, 0.13F, what == Handset.ORIGINAL || what == Handset.FOUR ? 0.02F : 0.065F, 3), 0, 0, Kind.BLACK, true);
        if (what == Handset.ORIGINAL) {
            for (int way = -1; way <= 1; way += 2) lid(bottom.on(way * 0.73F, 0, 0.004F), Line.round(0.3F, 0.1F, 0.05F, 3), 0, 0, Kind.BLACK, true);
            return;
        }
        for (int way = -1; way <= 1; way += 2) for (int i = 0; i < (across > 0.9F ? 3 : 5); i++) lid(bottom.on(way * (across / 2 + (across > 0.9F ? 0.14F : 0.23F) + i * 0.115F), 0, 0.004F), disc(0.036F, 2), 0, 0, Kind.BLACK, true);
        // The round hole for headphones, which the 6s was the last one to have.
        if (what == Handset.FIVE_S || what == Handset.FIVE_C || what == Handset.SIX_S) lid(bottom.on(-wide / 2 + 0.52F, 0, 0.005F), disc(0.085F, 4), 0, 0, Kind.BLACK, true);
        if (what == Handset.FOUR) lid(new Place(three(-wide / 2 + 0.4F, high / 2, 0), three(1, 0, 0), three(0, 0, -1), three(0, 1, 0)).on(0, 0, 0.004F), disc(0.085F, 4), 0, 0, Kind.BLACK, true);
    }
}
