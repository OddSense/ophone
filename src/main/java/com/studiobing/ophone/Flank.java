package com.studiobing.ophone;

import org.lwjgl.system.MemoryUtil;

import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.ForkJoinPool;
import java.util.stream.IntStream;

/**
 * The phone's side from close up, worked out dot by dot: the frame, the button on it that shines, and the edge of the screen once it's turned toward it.
 * The phone looks the same all the way up and down here, so what's hit is only worked out once for each column, and how the light falls on it for every few
 * rows. Only around the button is it done for each dot. That's quick enough to do it for every frame, and it's never done on the game's own thread.
 * <p>
 * Everything's measured in the glass's own pixels as they are when it's seen straight on: x to the right, which is toward the screen, z toward the eye with
 * the metal at 0, and v down from the middle of the button.
 */
final class Flank {
    /** Where the button is on the glass while it's seen straight on, and how high the eye is. */
    static final float LINE = 64.3F, HORIZON = 78.2F;
    static final float WIDE = 72, HIGH = 156;
    /** From one picture to the next, and how large they are. */
    static final float STEP = 25.3F, SIZE = 13.4F;
    private static final float FOCAL = 140, MM = 48.4F / 8.25F;
    /** How far the button sticks out, and how deep the hollow around it is. */
    private static final float OUT = 3, IN = 1.6F, KEY = 8.53F, GROOVE = 10.17F, CORE = 10.75F;
    /** How much there is of the pictures that aren't on the button. */
    private static final float BESIDE = 0.31F;
    private static final float VOLUME = 81, VOLUME_CORE = 20.8F;
    /** One row for each of so many of the glass's pixels has its light worked out. */
    private static final float ROW = 3;

    /** What the frame is made of. */
    enum Surface {
        /** Titanium with fine lines along it. */
        BRUSHED,
        /** Aluminum, a little rough everywhere. */
        MATTE,
        /** Titanium that's as smooth as a mirror. */
        POLISHED
    }

    /**
     * What's different from phone to phone.
     *
     * @param half  of how thick it is
     * @param near  how round the frame's edge is at the screen, and {@code far} at the back
     * @param black how much of the glass has no picture
     */
    record Shape(float half, float near, float far, float black, Surface surface) {
        static Shape of(Handset what) {
            float half = what.deep * MM / 2 * 1.055F;
            return switch (what) {
                case AIR -> new Shape(half, 9.5F, 11, 13, Surface.POLISHED);
                case PRO_17 -> new Shape(half, 8.5F, 12, 14, Surface.MATTE);
                case SEVENTEEN -> new Shape(half, 8.5F, 8.5F, 14, Surface.MATTE);
                default -> new Shape(half, 8, 8, 14.5F, Surface.BRUSHED);
            };
        }
    }

    /** A picture on the button, only how much of it there is or in all of its colors. */
    record Icon(int size, int[] dots, boolean colored) {
    }

    /**
     * One moment of it.
     *
     * @param turn   from 0, where it's seen straight on, to 1, and {@code sway} a few more degrees
     * @param at     which picture is on the button, also between two of them
     * @param shines how bright the button is, and {@code comes} everything
     * @param ink    the picture's color on the button
     */
    record Moment(Shape shape, int metal, float turn, float sway, float at, float shines, float comes, int color, int ink, Icon[] icons) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Moment o && shape.equals(o.shape) && metal == o.metal && turn == o.turn && sway == o.sway && at == o.at && shines == o.shines && comes == o.comes && color == o.color
                && ink == o.ink && Arrays.equals(icons, o.icons);
        }

        @Override
        public int hashCode() {
            return Float.hashCode(turn + 31 * at + 7 * shines) * 31 + color;
        }
    }

    // ---------------------------------------------------------------- where the eye is

    /** The eye, for one moment. */
    static final class Eye {
        final float sin, cos, away, side, up;
        private final Shape shape;

        Eye(Moment now) {
            float degrees = 35 * now.turn + now.sway;
            shape = now.shape;
            sin = (float) Math.sin(Math.toRadians(degrees));
            cos = (float) Math.cos(Math.toRadians(degrees));
            away = 143 + 63 * now.turn;
            side = -2 * now.turn;
            up = 13.9F + 9.6F * now.turn;
        }

        /** Where a column of the glass is on everything that's as high as z. */
        float x(float k, float z) {
            return (k * (away - z * cos) - side + z * sin) / (cos + k * sin);
        }

        float depth(float x, float z) {
            return away - x * sin - z * cos;
        }

        /** How far it is from the metal down to a place on the front, always less than 0, or 1 where that can't be seen. */
        float front(float k) {
            float by = k * cos - sin;
            return by > -0.001F ? 1 : (k * (away - shape.half * sin) - side - shape.half * cos) / by;
        }

        /** On the glass, from its middle: the column where something at this depth of the front is. */
        float column(float z) {
            return FOCAL * (side + shape.half * cos - z * sin) / depth(shape.half, z);
        }

        /** How far from the button's middle something is, in a row of the glass. */
        float down(float row, float depth) {
            return (row - HORIZON) * depth / FOCAL + up;
        }
    }

    // ---------------------------------------------------------------- the light

    /** A line through some points, looked up. */
    private static final class Curve {
        private final float from, by;
        private final float[] all = new float[512];

        Curve(float... points) {
            int last = points.length - 2;
            from = points[0];
            by = 511 / (points[last] - from);
            float[] rough = new float[512];
            for (int i = 0, at = 0; i < 512; i++) {
                float x = from + i / by;
                while (at < last - 2 && points[at + 2] < x) at += 2;
                float part = Math.clamp((x - points[at]) / (points[at + 2] - points[at]), 0, 1);
                rough[i] = points[at + 1] + (points[at + 3] - points[at + 1]) * part;
            }
            // Without corners.
            for (int i = 0; i < 512; i++) {
                float sum = 0, count = 0;
                for (int j = -14; j <= 14; j++) {
                    float much = 15 - Math.abs(j);
                    sum += rough[Math.clamp(i + j, 0, 511)] * much;
                    count += much;
                }
                all[i] = sum / count;
            }
        }

        float at(float x) {
            float place = Math.clamp((x - from) * by, 0, 510.99F);
            int low = (int) place;
            return all[low] + (all[low + 1] - all[low]) * (place - low);
        }
    }

    /** How bright the metal is by where a look at it would bounce to, in degrees: seen straight on, and turned. */
    private static final Curve ROUND = new Curve(-180, 0.12F, -160, 0.2F, -136, 0.3F, -118, 0.19F, -96, 0.11F, -80, 0.11F, -56, 0.18F, -30, 0.35F, -14, 0.49F, 0, 0.57F, 4, 0.51F, 7, 0.42F, 20, 0.35F, 42, 0.31F, 62, 0.27F, 82, 0.13F, 98, 0.13F, 112, 0.27F, 140, 0.25F, 158, 0.2F, 172, 0.36F, 180, 0.2F),
        TURNED = new Curve(-180, 0.1F, -150, 0.2F, -120, 0.2F, -104, 0.2F, -88, 0.52F, -78, 0.46F, -72, 0.35F, -67, 0.17F, -62, 0.14F, -36, 0.13F, 0, 0.14F, 30, 0.2F, 56, 0.33F, 90, 0.38F, 115, 0.36F, 180, 0.3F);
    /** And how bright that is by the row. The edges have light from further up, and further down when it's turned. */
    private static final Curve MIDDLE = new Curve(0, 0.01F, 9, 0.05F, 18, 0.17F, 30, 0.42F, 42, 0.7F, 54, 0.9F, 64, 1, 76, 0.97F, 88, 0.7F, 100, 0.52F, 114, 0.32F, 124, 0.2F, 131, 0.13F, 140, 0.06F, 149, 0.01F, 156, 0),
        EDGE = new Curve(0, 0.03F, 9, 0.18F, 18, 0.5F, 30, 0.95F, 54, 1, 64, 0.95F, 76, 0.85F, 88, 0.76F, 100, 0.66F, 114, 0.5F, 124, 0.32F, 131, 0.2F, 140, 0.07F, 156, 0),
        MIDDLE_TURNED = new Curve(0, 0.03F, 12, 0.28F, 21, 0.63F, 30, 0.86F, 42, 1, 55, 0.98F, 62, 0.86F, 70, 0.67F, 82, 0.37F, 91, 0.23F, 103, 0.14F, 115, 0.1F, 127, 0.07F, 140, 0.03F, 156, 0),
        EDGE_TURNED = new Curve(0, 0.02F, 12, 0.18F, 21, 0.55F, 30, 0.76F, 42, 0.97F, 70, 1, 82, 0.95F, 91, 0.87F, 103, 0.71F, 115, 0.43F, 127, 0.21F, 140, 0.08F, 156, 0),
        STREAK = new Curve(0, 0, 42, 0.01F, 54, 0.06F, 66, 0.15F, 77, 0.24F, 88, 0.31F, 100, 0.32F, 114, 0.22F, 124, 0.13F, 138, 0.03F, 156, 0),
        STREAK_TURNED = new Curve(0, 0.01F, 12, 0.04F, 21, 0.12F, 30, 0.2F, 42, 0.3F, 54, 0.44F, 64, 0.66F, 82, 0.72F, 91, 0.62F, 103, 0.46F, 115, 0.28F, 127, 0.14F, 140, 0.04F, 156, 0),
        LINE_TURNED = new Curve(0, 0, 12, 0.03F, 21, 0.1F, 30, 0.22F, 42, 0.44F, 54, 0.62F, 70, 0.85F, 80, 0.85F, 91, 0.35F, 103, 0.13F, 140, 0),
        SCREEN = new Curve(0, 0.01F, 12, 0.07F, 21, 0.22F, 30, 0.42F, 42, 0.66F, 54, 0.83F, 70, 0.98F, 82, 0.98F, 91, 0.92F, 103, 0.76F, 115, 0.55F, 127, 0.33F, 140, 0.15F, 151, 0.03F, 156, 0),
        GLASS = new Curve(0, 0, 21, 0.02F, 30, 0.06F, 42, 0.17F, 54, 0.19F, 70, 0.16F, 82, 0.05F, 95, 0.01F, 156, 0),
        /** How much of its sharpness is lost farther away from the button. */
        SOFT = new Curve(0, 0.8F, 14, 0.2F, 24, 0, 86, 0, 95, 0.35F, 103, 0.8F, 115, 1.5F, 127, 2.3F, 140, 3.2F, 156, 3.6F);

    private static final float FOLLOWS = 60;
    private static final int GRAIN = 512;
    private static final float[] LINES = grain(true), ROUGH = grain(false);

    /** What the metal's own roughness does to the light, in a square that goes on at its other side. */
    private static float[] grain(boolean lines) {
        Random random = new Random(lines ? 16 : 17);
        float[] all = new float[GRAIN * GRAIN];
        for (int i = 0; i < all.length; i++) all[i] = (float) random.nextGaussian();
        int down = lines ? 9 : 2, right = lines ? 1 : 2;
        float[] soft = new float[all.length];
        for (int y = 0; y < GRAIN; y++) {
            for (int x = 0; x < GRAIN; x++) {
                float sum = 0;
                for (int j = 0; j < down; j++) for (int i = 0; i < right; i++) sum += all[(y + j) % GRAIN * GRAIN + (x + i) % GRAIN];
                soft[y * GRAIN + x] = sum / (float) Math.sqrt(down * right);
            }
        }
        return soft;
    }

    // ---------------------------------------------------------------- a picture of it

    private static final int BANDS = 6;
    private static final ForkJoinPool WORKERS = new ForkJoinPool(Math.clamp(Runtime.getRuntime().availableProcessors() / 3, 1, 3));

    static void later(Runnable what) {
        WORKERS.execute(what);
    }

    /** The two that are needed for nearly every dot, looked up. */
    private static final float[] BELL = new float[1025], FADES = new float[1025];

    static {
        for (int i = 0; i < 1024; i++) {
            BELL[i] = (float) Math.exp(-(i / 1024F * 3) * (i / 1024F * 3));
            FADES[i] = (float) Math.exp(-i / 1024F * 7);
        }
    }

    private static float bell(float x) {
        x = Math.abs(x) * (1024 / 3F);
        return x >= 1024 ? 0 : BELL[(int) x];
    }

    /** Less and less from 1 on, by e for each whole number. */
    private static float fades(float x) {
        x *= 1024 / 7F;
        return x >= 1024 ? 0 : FADES[(int) x];
    }

    private static float mix(float a, float b, float much) {
        return a + (b - a) * much;
    }

    /** How far outside of something round it is that's as long as a line and as wide as twice its radius, or less than 0 inside. */
    private static float pill(float x, float v, float core, float radius) {
        float down = Math.max(Math.abs(v) - core, 0);
        return (float) Math.sqrt(x * x + down * down) - radius;
    }

    private static float apart(float x, float v, float x1, float v1, float x2, float v2) {
        float right = x2 - x1, down = v2 - v1, long_ = right * right + down * down, part = long_ < 1E-6F ? 0 : Math.clamp(((x - x1) * right + (v - v1) * down) / long_, 0, 1);
        x -= x1 + part * right;
        v -= v1 + part * down;
        return (float) Math.sqrt(x * x + v * v);
    }

    /** The same for anywhere on the way from one place to another. */
    private static float along(float x1, float v1, float x2, float v2, float core, float radius) {
        if (x1 * x2 < 0) {
            float part = x1 / (x1 - x2), v = v1 + (v2 - v1) * part;
            if (Math.abs(v) <= core) return -radius;
        }
        float a = pill(x1, v1, core, 0), b = pill(x2, v2, core, 0), c = apart(0, -core, x1, v1, x2, v2), d = apart(0, core, x1, v1, x2, v2);
        return Math.min(Math.min(a, b), Math.min(c, d)) - radius;
    }

    /** One column of it. */
    private static final int NONE = 0, METAL = 1, FRONT = 2, PICTURE = 3;

    /**
     * Draws it, from its top, with four numbers of 8 bits for each dot: red, green, blue, and how much of what's below can't be seen. The wallpaper goes there.
     *
     * @param to     has to have room for {@code width * height * 4}
     * @param width  of all 72 of the glass's pixels
     */
    static void paint(Moment now, long to, int width, int height) {
        Eye eye = new Eye(now);
        Shape shape = now.shape;
        float sharp = width / WIDE, turn = now.turn, half = shape.half;
        // Two for each column, so edges are smooth.
        int fine = 2 * width;
        int[] what = new int[fine];
        float[] bounce = new float[fine], place = new float[fine], round = new float[fine], turned = new float[fine], middle = new float[fine];
        float[] flat = new float[width], face = new float[width], floor = new float[width], depth = new float[width], hit = new float[width], hits = new float[width];
        for (int i = 0; i < fine; i++) {
            float k = ((i + 0.5F) / fine - 0.5F) * WIDE / FOCAL;
            column(eye, shape, k, i, what, bounce, place);
            // Most of the light goes with it on its way, so it never gets dark in between.
            round[i] = ROUND.at(bounce[i] + FOLLOWS * turn);
            bounce[i] -= FOLLOWS * (1 - turn);
            turned[i] = TURNED.at(bounce[i]);
            // How much it is one of the edges, where the light's different.
            float in = what[i] == METAL ? Math.max((place[i] - (half - shape.near)) / shape.near, (-place[i] - (half - shape.far)) / shape.far) : 1;
            middle[i] = Math.clamp(1 - in * 2.2F, 0, 1);
        }
        for (int i = 0; i < width; i++) {
            float k = ((i + 0.5F) / width - 0.5F) * WIDE / FOCAL;
            flat[i] = eye.x(k, 0);
            face[i] = eye.x(k, OUT);
            floor[i] = eye.x(k, -IN);
            int one = 2 * i;
            float x = place[one];
            hit[i] = what[one] == METAL ? x : what[one] == NONE ? flat[i] : half;
            depth[i] = what[one] == METAL ? eye.depth(x, 0) : what[one] == NONE ? eye.depth(flat[i], 0) : eye.depth(half, x);
            hits[i] = what[one] == METAL ? 1 : 0;
        }

        float metalRed = tone(now.metal >> 16 & 255), metalGreen = tone(now.metal >> 8 & 255), metalBlue = tone(now.metal & 255);
        boolean polished = shape.surface == Surface.POLISHED, matte = shape.surface == Surface.MATTE;
        // Where it's smooth the light on it is smaller and brighter, and where it's rough the other way around.
        float narrow = polished ? 1.5F : matte ? 0.72F : 1, strong = polished ? 1.2F : matte ? 0.74F : 1, contrast = polished ? 1.35F : matte ? 0.86F : 1;
        int rows = (int) Math.ceil(HIGH / ROW) + 2;
        float[][] light = new float[rows][];
        WORKERS.submit(() -> IntStream.range(0, rows).parallel().forEach(row -> {
            float y = row * ROW, by = bell(0), much;
            float body = MIDDLE.at(y), edge = EDGE.at(y), bodyTurned = MIDDLE_TURNED.at(y), edgeTurned = EDGE_TURNED.at(y), streak = STREAK.at(y), streakTurned = STREAK_TURNED.at(y), line = LINE_TURNED.at(y),
                screen = SCREEN.at(y), glass = GLASS.at(y);
            // It leans to one side, and there's less of it further down.
            float center = -half + half * mix(0.44F, 0.27F, Math.clamp((y - 60) / 40, 0, 1)), wide = half * mix(0.2F, 0.075F, Math.clamp((y - 60) / 38, 0, 1)) / narrow;
            float centerTurned = mix(58, 17, Math.clamp((y - 24) / 46, 0, 1)), wideTurned = mix(26, 19, Math.clamp((y - 24) / 40, 0, 1)) / narrow;
            float[] all = new float[4 * width];
            for (int i = 0; i < fine; i++) {
                int at = i / 2 * 4;
                switch (what[i]) {
                    case METAL -> {
                        float one = round[i] * mix(edge, body, middle[i]), other = turned[i] * mix(edgeTurned, bodyTurned, middle[i]);
                        float plain = mix(one, other, turn);
                        plain = (float) Math.pow(plain, contrast) * (contrast > 1 ? 1.15F : contrast < 1 ? 1.06F : 1);
                        float off = (place[i] - center) / wide, first = streak * bell(off < 0 ? off * 1.25F : off * 0.9F);
                        float second = streakTurned * bell((bounce[i] - centerTurned) / wideTurned) + line * Math.clamp((-bounce[i] - 152) / 14, 0, 1);
                        float bright = strong * mix(first, second, turn);
                        all[at] += plain * metalRed + bright * mix(metalRed, 1, 0.6F);
                        all[at + 1] += plain * metalGreen + bright * mix(metalGreen, 1, 0.6F);
                        all[at + 2] += plain * metalBlue + bright * mix(metalBlue, 1, 0.6F);
                        all[at + 3] += 1;
                    }
                    case FRONT -> {
                        // How far it is from the frame. There's a thin gap first.
                        float from = -place[i] - shape.near, end = shape.black - from;
                        much = from < 0.45F ? 0.004F : 0.012F + 0.14F * edgeTurned * (float) Math.exp(-(from - 0.45F) / 1.5F) + glass * Math.clamp((shape.black * 0.36F - end) / (shape.black * 0.12F), 0, 1);
                        all[at] += much;
                        all[at + 1] += much * 0.985F;
                        all[at + 2] += much * 0.98F;
                        all[at + 3] += 1;
                    }
                    case PICTURE -> all[at + 3] += 1 - screen;
                    default -> all[at + 3] += 1;
                }
            }
            for (int i = 0; i < all.length; i++) all[i] *= 0.5F;
            float soft = SOFT.at(y) * mix(0.75F, 1, turn) * sharp;
            for (int i = 0; i < 2 && soft > 0.3F; i++) soften(all, width, soft);
            light[row] = all;
        })).join();

        float[] noise = polished ? null : matte ? ROUGH : LINES;
        float grain = matte ? 0.02F : 0.017F, fineness = matte ? 7 : 9;
        float red = (now.color >> 16 & 255) / 255F, green = (now.color >> 8 & 255) / 255F, blue = (now.color & 255) / 255F;
        float inkRed = (now.ink >> 16 & 255) / 255F, inkGreen = (now.ink >> 8 & 255) / 255F, inkBlue = (now.ink & 255) / 255F;
        float shines = now.shines, comes = now.comes;
        // The button and what's around it, which are hardly brighter than the metal while it's off.
        float[] key = {mix(0.15F, red, shines), mix(0.145F, green, shines), mix(0.14F, blue, shines)};
        float[] hollow = {mix(0.06F, deep(red), shines), mix(0.056F, deep(green), shines), mix(0.053F, deep(blue), shines)};
        float[] shine = {mix(red, 1, 0.04F), green * 0.88F, blue * 0.9F};
        int first = Math.max(0, (int) Math.floor(now.at - 2.6F)), last = Math.min(now.icons.length - 1, (int) Math.ceil(now.at + 2.6F));

        WORKERS.submit(() -> IntStream.range(0, BANDS).parallel().forEach(band -> {
            float[] rgb = new float[3];
            for (int j = height * band / BANDS; j < height * (band + 1) / BANDS; j++) {
                float y = (j + 0.5F) / sharp, row = y / ROW, part = row - (int) row;
                float[] above = light[(int) row], below = light[(int) row + 1];
                float rough = noise == null ? 0 : grain * Math.clamp((96 - y) / 14, 0, 1);
                float blur = SOFT.at(y);
                long line = to + (long) j * width * 4;
                for (int i = 0; i < width; i++) {
                    int at = 4 * i;
                    float r = mix(above[at], below[at], part), g = mix(above[at + 1], below[at + 1], part), b = mix(above[at + 2], below[at + 2], part), a = mix(above[at + 3], below[at + 3], part);
                    // Most of it is black.
                    if (what[2 * i] == NONE && r + g + b < 0.001F && a > 0.999F && Math.abs(flat[i]) > 44 && Math.abs(y - LINE) > 12) {
                        MemoryUtil.memPutInt(line + at, 0xFF000000);
                        continue;
                    }
                    float deep = eye.depth(flat[i], 0), x0 = flat[i], v0 = eye.down(y, deep);
                    float dot = deep / (FOCAL * sharp);
                    if (hits[i] > 0) {
                        float v = eye.down(y, depth[i]);
                        if (rough > 0) {
                            float by = 1 + rough * noise[((int) Math.floor(v * (noise == LINES ? 2.4F : fineness)) & GRAIN - 1) * GRAIN + ((int) Math.floor(hit[i] * fineness) & GRAIN - 1)];
                            r *= by;
                            g *= by;
                            b *= by;
                        }
                        // The key below it, which isn't in focus.
                        if (v0 > 36) {
                            float far = pill(x0, v0 - VOLUME, VOLUME_CORE, GROOVE);
                            if (far < 8) {
                                float soft = 0.55F + blur * 0.6F, wide = soft + 0.7F * turn, dark = 1 - 0.6F * bell((far + 1.4F) / (0.9F + soft)) * Math.min(1, 1.9F / soft);
                                float right = x0 > -3 ? 1 : 0.35F + 0.65F * Math.max(0, 1 + (x0 + 3) / 5), lit = turn * Math.clamp((120 - y) / 30, 0, 1) * (0.18F * right * bell((far + 3.6F) / wide) + 0.09F * right * bell((far - 0.4F) / (0.8F * wide)));
                                r = r * dark + lit;
                                g = g * dark + lit * 0.98F;
                                b = b * dark + lit * 0.95F;
                            }
                        }
                    }
                    float out = pill(x0, v0, CORE, GROOVE);
                    if (out < 26) {
                        float xf = face[i], vf = eye.down(y, eye.depth(xf, OUT));
                        // Its light on everything around it. Next to the phone there's nothing for it to fall on.
                        float open = Math.clamp(0.5F - out / dot, 0, 1);
                        if (shines > 0 && open < 1) {
                            float beyond = Math.max(0, out), much = shines * (hits[i] > 0 ? 1 : a < 0.99F ? 0.1F : 0.3F), near = 0.6F * fades(beyond / 1.25F) * much, wide = 0.2F * fades(beyond / 6.5F) * much * Math.clamp((26 - out) / 8, 0, 1);
                            r = mix(r, shine[0], near) + wide * red;
                            g = mix(g, shine[1], near) + wide * green * 0.85F;
                            b = mix(b, shine[2], near) + wide * blue * 0.75F;
                        }
                        if (open > 0) {
                            float down = v0 / 20.9F, dark = 0.95F - 0.05F * down;
                            rgb[0] = hollow[0] * dark;
                            rgb[1] = hollow[1] * dark;
                            rgb[2] = hollow[2] * dark;
                            // Its edge catches the light at the bottom, and on the right once it's turned.
                            float edge = (0.25F + 0.6F * shines) * bell((out + 0.42F) / 0.34F);
                            if (edge > 0) {
                                float toward = Math.abs(v0) <= CORE ? x0 > 0 ? 90 : -90 : (float) Math.toDegrees(Math.atan2(x0, v0 - Math.signum(v0) * CORE));
                                float spots = bell((toward + 40) / 24) + (1 - turn) * bell((toward - 60) / 20) + turn * (toward > 0 ? Math.clamp(Math.min(toward - 25, 172 - toward) / 40, 0, 1) : 0.12F);
                                lay(rgb, mix(key[0], 1, 0.85F), mix(key[1], 1, 0.85F), mix(key[2], 1, 0.85F), Math.min(1, edge * spots));
                            }
                            r = mix(r, rgb[0], open);
                            g = mix(g, rgb[1], open);
                            b = mix(b, rgb[2], open);
                            a = mix(a, 1, open);
                        }
                        // The button's side goes from its face down into the hollow, or only to the metal where that hides the rest.
                        if (Math.abs(xf) > KEY + 3 || Math.abs(vf) > CORE + KEY + 3) {
                            out = 26;
                        }
                        float x2 = out < 0 ? floor[i] : x0, v2 = out < 0 ? eye.down(y, eye.depth(floor[i], -IN)) : v0;
                        float all = out >= 26 ? 1 : along(xf, vf, x2, v2, CORE, KEY), covers = Math.clamp(0.5F - all / dot, 0, 1);
                        if (covers > 0) {
                            float on = pill(xf, vf, CORE, KEY), top = Math.clamp(0.5F - on / dot, 0, 1);
                            // Around the edge it's lit from above, and further in it's flat.
                            float up = -Math.clamp(vf / 19.3F, -1, 1), white = 0.03F + 0.05F * up;
                            for (int n = 0; n < 3; n++) rgb[n] = mix(key[n] * (0.965F + 0.02F * up), 1, Math.max(0, white));
                            if (top > 0) {
                                float bevel = Math.clamp((on + 1.5F) / 1.5F, 0, 1), rim = 0.16F * bell((on + 0.3F) / 0.22F) + 0.09F * turn * bell((on + 1.5F) / 0.35F);
                                float shade = 1 - 0.045F * bevel * bevel - 0.012F * (vf / 19.3F) * (vf / 19.3F);
                                for (int n = 0; n < 3; n++) rgb[n] = mix(rgb[n], mix(key[n] * shade, 1, rim), top);
                            }
                            r = mix(r, rgb[0], covers);
                            g = mix(g, rgb[1], covers);
                            b = mix(b, rgb[2], covers);
                            a = mix(a, 1, covers);
                        }
                    }
                    // All the pictures are on one level with the button's face.
                    float xf = face[i], deepf = eye.depth(xf, OUT), vf = eye.down(y, deepf);
                    if (Math.abs(vf) < 8) {
                        float on = Math.clamp(0.5F - pill(xf, vf, CORE, KEY) / dot, 0, 1);
                        for (int n = first; n <= last; n++) {
                            float u = xf - (n - now.at) * STEP;
                            if (Math.abs(u) > 8) continue;
                            Icon icon = now.icons[n];
                            float reach = SIZE * (icon.colored ? 0.43F : 0.6F), px = (u / reach + 1) / 2 * icon.size - 0.5F, py = (vf / reach + 1) / 2 * icon.size - 0.5F;
                            float much = pick(icon, px, py, rgb);
                            if (much <= 0) continue;
                            float shown = icon.colored ? mix(BESIDE, 1, on) : 1;
                            if (!icon.colored) {
                                shown = mix(BESIDE, 1, on);
                                rgb[0] = mix(1, inkRed, on);
                                rgb[1] = mix(1, inkGreen, on);
                                rgb[2] = mix(1, inkBlue, on);
                            }
                            much *= shown;
                            r = mix(r, rgb[0], much);
                            g = mix(g, rgb[1], much);
                            b = mix(b, rgb[2], much);
                            a = mix(a, 1, much);
                        }
                    }
                    r *= comes;
                    g *= comes;
                    b *= comes;
                    a = 1 - (1 - a) * comes;
                    // All of it's been laid on black so far, and it's laid on the wallpaper once more.
                    float whole = a < 0.004F ? 0 : 255 / a;
                    MemoryUtil.memPutInt(line + at, Math.min(255, (int) (a * 255 + 0.5F)) << 24 | dot(b * whole) << 16 | dot(g * whole) << 8 | dot(r * whole));
                }
            }
        })).join();
    }

    private static int dot(float much) {
        return Math.clamp((int) (much + 0.5F), 0, 255);
    }

    /** What the light is like that comes back from it. Black metal still shows its shape. */
    private static float tone(int color) {
        return Math.min(1.16F, 0.06F + 1.18F * (float) Math.pow(color / 255F, 0.72F));
    }

    private static float deep(float color) {
        return (float) Math.pow(color, 1.35F) * 0.68F;
    }

    private static void lay(float[] on, float red, float green, float blue, float much) {
        on[0] = mix(on[0], red, much);
        on[1] = mix(on[1], green, much);
        on[2] = mix(on[2], blue, much);
    }

    /** @return how much of the picture there is at a place, and its color goes into {@code rgb} */
    private static float pick(Icon icon, float x, float y, float[] rgb) {
        int left = (int) Math.floor(x), top = (int) Math.floor(y), size = icon.size;
        if (left < 0 || top < 0 || left >= size - 1 || top >= size - 1) return 0;
        float right = x - left, down = y - top, alpha = 0, red = 0, green = 0, blue = 0;
        for (int i = 0; i < 4; i++) {
            int color = icon.dots[(top + (i >> 1)) * size + left + (i & 1)];
            float much = ((i & 1) == 0 ? 1 - right : right) * (i >> 1 == 0 ? 1 - down : down) * (color >>> 24) / 255;
            alpha += much;
            red += much * (color >> 16 & 255);
            green += much * (color >> 8 & 255);
            blue += much * (color & 255);
        }
        if (alpha > 0 && icon.colored) {
            rgb[0] = red / alpha / 255;
            rgb[1] = green / alpha / 255;
            rgb[2] = blue / alpha / 255;
        }
        return alpha;
    }

    /** What's in one column: the frame with its round edges, then the glass, then the picture on it. */
    private static void column(Eye eye, Shape shape, float k, int i, int[] what, float[] bounce, float[] place) {
        float half = shape.half, x = eye.x(k, 0), normal;
        float toEye = (float) Math.toDegrees(Math.atan(-k)), turned = (float) Math.toDegrees(Math.atan2(eye.sin, eye.cos));
        if (x > -half + shape.far && x < half - shape.near) {
            normal = 0;
        } else {
            boolean front = x > 0;
            float r = front ? shape.near : shape.far, cx = front ? half - r : r - half, cz = -r;
            // Where it goes into a round edge.
            float ox = -eye.side * eye.cos + eye.away * eye.sin, oz = eye.side * eye.sin + eye.away * eye.cos, dx = k * eye.cos - eye.sin, dz = -k * eye.sin - eye.cos;
            float a = dx * dx + dz * dz, b = (ox - cx) * dx + (oz - cz) * dz, c = (ox - cx) * (ox - cx) + (oz - cz) * (oz - cz) - r * r, in = b * b - a * c;
            float deep = in < 0 ? 0 : (-b - (float) Math.sqrt(in)) / a, px = ox + dx * deep, pz = oz + dz * deep;
            if (in < 0 || pz < cz || (front ? px < cx : px > cx)) {
                float z = front ? eye.front(k) : 1;
                if (z > -r) {
                    what[i] = NONE;
                    return;
                }
                what[i] = z > -r - shape.black ? FRONT : PICTURE;
                place[i] = z;
                return;
            }
            normal = (float) Math.toDegrees(Math.atan2(px - cx, pz - cz));
            x = px;
        }
        what[i] = METAL;
        place[i] = x;
        bounce[i] = Math.clamp(2 * (normal - turned) - toEye, -180, 180);
    }

    /** Everything next to each other a little into each other. */
    private static void soften(float[] all, int width, float far) {
        int reach = (int) far;
        float rest = far - reach, whole = 2 * far + 1;
        float[] from = all.clone();
        for (int n = 0; n < 4; n++) {
            float sum = 0;
            for (int i = -reach; i <= reach; i++) sum += from[4 * Math.clamp(i, 0, width - 1) + n];
            for (int i = 0; i < width; i++) {
                all[4 * i + n] = (sum + rest * (from[4 * Math.max(0, i - reach - 1) + n] + from[4 * Math.min(width - 1, i + reach + 1) + n])) / whole;
                sum += from[4 * Math.min(width - 1, i + reach + 1) + n] - from[4 * Math.max(0, i - reach) + n];
            }
        }
    }

    /** A piece of a sheet of pictures. */
    static Icon cut(net.minecraft.client.texture.NativeImage from, int left, int top, int side, int size, boolean colored) {
        int[] dots = new int[size * size];
        float by = (float) side / size;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int alpha = 0, red = 0, green = 0, blue = 0, count = 0;
                for (int j = (int) (y * by); j < Math.max((int) (y * by) + 1, (int) ((y + 1) * by)); j++) {
                    for (int i = (int) (x * by); i < Math.max((int) (x * by) + 1, (int) ((x + 1) * by)); i++) {
                        int color = from.getColorArgb(left + i, top + j), a = color >>> 24;
                        alpha += a;
                        red += (color >> 16 & 255) * a;
                        green += (color >> 8 & 255) * a;
                        blue += (color & 255) * a;
                        count++;
                    }
                }
                float much = 1;
                if (colored) {
                    // With its own round corners.
                    float r = size * Canvas.BEND, dx = Math.max(Math.abs(x + 0.5F - size / 2F) - (size / 2F - r), 0), dy = Math.max(Math.abs(y + 0.5F - size / 2F) - (size / 2F - r), 0);
                    much = Math.clamp(r - 0.5F - (float) Math.hypot(dx, dy), 0, 1);
                }
                dots[y * size + x] = alpha == 0 ? 0 : Math.round(much * alpha / count) << 24 | red / alpha << 16 | green / alpha << 8 | blue / alpha;
            }
        }
        return new Icon(size, dots, colored);
    }

    private Flank() {
    }
}
