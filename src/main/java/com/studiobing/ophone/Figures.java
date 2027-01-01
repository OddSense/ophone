package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;

/**
 * The digits of the clock on the lock screen. Fonts in the game are pictures of letters with one weight each, and a clock whose lines get thicker under the
 * finger and whose edges are made of glass needs more than that. So here are their outlines at a few weights, see tools/digits.py: those are mixed, and what
 * comes out is how far every place is from the edge. That also rounds off corners, cuts a stencil out of a font, and makes a line out of a wide one.
 */
final class Figures {
    /** One font at a few weights, where a digit is 1000 high and its line is at 0. */
    private static final class Outlines {
        int[] weights, upright, flat;
        Digit[] digits;
    }

    private static final class Digit {
        /** How many places each part of it has. Every second one is where the line goes, and the others are what it bends toward. */
        int[] parts;
        int[] wide;
        int[][] at;
    }

    /** What the clock can look like. */
    enum Cut {
        REGULAR("regular", 100, 900), ROUND("round", 200, 930), STENCIL("regular", 300, 900), SERIF("serif", 200, 900), SLAB("slab", 300, 800), TALL("tall", 200, 700), LINES("regular", 400, 900);

        /** Which of the outlines it's made of, and its weights from thin to thick. */
        private final String from;
        final int least, most;

        Cut(String from, int least, int most) {
            this.from = from;
            this.least = least;
            this.most = most;
        }

        /** Where a weight is between the thinnest and the thickest one. */
        float at(int weight) {
            return (float) (weight - least) / (most - least);
        }
    }

    /** What its numbers are. */
    enum Script {
        LATIN('0', ""), ARABIC('\u0660', "arabic"), DEVANAGARI('\u0966', "devanagari");

        private final char first;
        private final String name;

        Script(char first, String name) {
            this.first = first;
            this.name = name;
        }

        String of(String digits) {
            StringBuilder all = new StringBuilder();
            for (char one : digits.toCharArray()) all.append(one >= '0' && one <= '9' ? (char) (first + one - '0') : one);
            return all.toString();
        }

        /** A stencil and a narrow one only make sense for the digits that they were made for. */
        boolean has(Cut cut) {
            return this == LATIN || cut == Cut.REGULAR || cut == Cut.ROUND || cut == Cut.SERIF;
        }

        private String outlines(Cut cut) {
            return this == LATIN ? cut.from : cut == Cut.SERIF ? name + "_serif" : cut == Cut.ROUND ? name + "_round" : name;
        }
    }

    /** How many places there are on top of each other in a digit, and how many while it's changing all the time. */
    static final int FINE = 144, ROUGH = 72;
    /** How much room there is around a digit, and how far from the edge both of the numbers in the picture go. The shader has to know them too. */
    static final float ROOM = 0.06F, NEAR = 0.03F, FAR = 0.13F;
    /** How thick the line of an outline is, and how wide the cuts of a stencil are. */
    private static final float THIN = 0.048F, SLIT = 0.05F;
    private static volatile Map<String, Outlines> all;

    private Figures() {
    }

    /** Reads the outlines, which is done ahead of time so that nobody waits for the clock. */
    static synchronized Map<String, Outlines> load() {
        if (all != null) return all;
        try (var in = Objects.requireNonNull(Figures.class.getResourceAsStream("/assets/ophone/digits.json")); var reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return all = new Gson().fromJson(reader, new TypeToken<Map<String, Outlines>>() {
            }.getType());
        } catch (IOException e) {
            throw new UncheckedIOException("oPhone's digits are missing", e);
        }
    }

    /** One of them at one weight: what it looks like, and how much room it takes. The colon is number 10. */
    record Form(float[][] parts, float wide, float left, float right, float low, float top, float upright, float flat) {
    }

    /** @param thick from 0 to 1, and {@code high} how high it is when only its upright lines get longer */
    static Form form(Cut cut, Script script, int which, float thick, float high) {
        // The colon is always the plain one.
        Outlines font = (all == null ? load() : all).get(script.outlines(cut));
        Digit digit = font.digits[which];
        float weight = cut.least + (cut.most - cut.least) * Math.clamp(thick, 0, 1);
        int[] steps = font.weights;
        int at = 0;
        while (at < steps.length - 2 && steps[at + 1] < weight) at++;
        float part = steps.length < 2 ? 0 : Math.clamp((weight - steps[at]) / (steps[at + 1] - steps[at]), 0, 1);
        int to = Math.min(at + 1, steps.length - 1);
        float upright = mix(font.upright[at], font.upright[to], part) / 1000, flat = mix(font.flat[at], font.flat[to], part) / 1000;
        // One that there's only one weight of gets thicker on all sides, so it has to be lower before.
        float more = steps.length > 1 ? 0 : (weight - steps[0]) * 0.00011F;
        float[][] parts = new float[digit.parts.length][];
        float left = Float.MAX_VALUE, right = -Float.MAX_VALUE, low = Float.MAX_VALUE, top = -Float.MAX_VALUE;
        int first = 0;
        for (int i = 0; i < parts.length; i++) {
            int count = digit.parts[i], curves = count / 2;
            float[] line = new float[curves * STEPS * 2];
            int points = 0;
            for (int k = 0; k < curves; k++) {
                float[] x = new float[3], y = new float[3];
                for (int j = 0; j < 3; j++) {
                    int place = (first + 2 * k + j) * 2;
                    x[j] = mix(digit.at[at][place], digit.at[to][place], part) / 1000;
                    y[j] = mix(digit.at[at][place + 1], digit.at[to][place + 1], part) / 1000;
                }
                boolean straight = Math.abs((x[1] - x[0]) * (y[2] - y[0]) - (y[1] - y[0]) * (x[2] - x[0])) < 1e-5F;
                // Something straight has to have places in between too when it's made longer.
                for (int j = 0; j < STEPS; j += straight && high <= 1 ? STEPS : 1) {
                    float t = (float) j / STEPS, a = (1 - t) * (1 - t), b = 2 * t * (1 - t), c = t * t;
                    line[points++] = a * x[0] + b * x[1] + c * x[2];
                    line[points++] = a * y[0] + b * y[1] + c * y[2];
                }
            }
            first += count;
            parts[i] = Arrays.copyOf(line, points);
            for (int k = 0; k < points; k += 2) {
                left = Math.min(left, line[k]);
                right = Math.max(right, line[k]);
                low = Math.min(low, line[k + 1]);
                top = Math.max(top, line[k + 1]);
            }
        }
        // The colon is halfway up, and not on the line like in a text.
        float lift = which == 10 ? 0.5F - (low + top) / 2 : 0;
        for (float[] line : parts) for (int k = 0; k < line.length; k += 2) {
            float y = line[k + 1] + lift;
            if (more != 0) y = 0.5F + (y - 0.5F) * (1 - 2 * more);
            line[k + 1] = high <= 1 ? y : longer(which, (line[k] - left) / (right - left), y, high, flat);
        }
        low = high <= 1 ? 0.5F + (low + lift - 0.5F) * (1 - 2 * more) : low + lift;
        top = high <= 1 ? 0.5F + (top + lift - 0.5F) * (1 - 2 * more) : top + lift + high - 1;
        float wide = mix(digit.wide[at], digit.wide[to], part) / 1000;
        return new Form(parts, wide + 2 * more, left - more, right + more, low - more, top + more, upright + 2 * more, flat + 2 * more);
    }

    private static final int STEPS = 10;

    private static float mix(float from, float to, float part) {
        return from + (to - from) * part;
    }

    /**
     * Where a place is in a digit that's this high. Everywhere that a line goes across it stays as it is, and all that's in between gets longer. That's why no
     * line of a high clock is thicker than any other.
     *
     * @param x from its left side to its right one, from 0 to 1
     */
    private static float longer(int which, float x, float y, float high, float flat) {
        float end = flat * 0.9F, half = flat * 0.55F, more = high - 1;
        return switch (which) {
            case 1 -> y < 0.72F ? y * (0.72F + more) / 0.72F : y + more;
            case 2 -> y + more * (y < flat ? 0 : along(y, flat, 1 - end, 0.6F));
            case 3, 8 -> y + more * two(y, end, 0.53F, half, -1);
            case 4 -> y + more * (y < 0.3F ? along(y, 0, 0.3F - flat / 2, 0) * 0.27F : 0.27F + 0.73F * along(y, 0.3F + flat / 2, 1, 0));
            case 5 -> y + more * two(y, end, 0.59F, half, -1);
            // The line on the side without a gap goes past the one in the middle and must not notice that one, so both are equally far up where they meet.
            case 6 -> y + more * mix(along(y, end, 1 - end, 0.96F), two(y, end, 0.58F, half, along(0.557F, end, 1 - end, 0.96F)), aside(x));
            case 9 -> y + more * mix(along(y, end, 1 - end, 0.96F), two(y, end, 0.42F, half, along(0.443F, end, 1 - end, 0.96F)), aside(1 - x));
            case 7 -> y + more * along(y, 0, 1 - flat, 0);
            // Both dots stay round and only move away from each other.
            case 10 -> y + more * (y < 0.5F ? 0.3F : 0.7F);
            default -> y + more * along(y, end, 1 - end, 0.96F);
        };
    }

    private static float aside(float x) {
        float part = Math.clamp((x - 0.14F) / 0.2F, 0, 1);
        return part * part * (3 - 2 * part);
    }

    /** With a line across the middle too. @param share how much of it is below that, or less than 0 for as much as there is */
    private static float two(float y, float end, float middle, float half, float share) {
        float below = Math.max(0.01F, middle - half - end), above = Math.max(0.01F, 1 - end - middle - half);
        if (share < 0) share = below / (below + above);
        return along(y, end, end + below, 0.96F) * share + along(y, middle + half, middle + half + above, 0.96F) * (1 - share);
    }

    /** From 0 to 1 between two places. @param soft how slowly that starts and ends, as there'd be a dent in every curve otherwise */
    private static float along(float y, float from, float to, float soft) {
        float part = Math.clamp((y - from) / (to - from), 0, 1);
        return part - (float) Math.sin(2 * Math.PI * part) / (2 * (float) Math.PI) * soft;
    }

    /** How far every place is from the edge, in measures of a digit, more than 0 inside. The first line is the highest one. */
    record Field(int wide, int high, float left, float top, float[] far) {
    }

    static Field field(Cut cut, Form form, int which, int fine) {
        float left = form.left - ROOM, top = form.top + ROOM;
        int wide = (int) Math.ceil((form.right - form.left + 2 * ROOM) * fine), tall = (int) Math.ceil((form.top - form.low + 2 * ROOM) * fine);
        float[][] parts = new float[form.parts.length][];
        for (int i = 0; i < parts.length; i++) {
            parts[i] = form.parts[i].clone();
            for (int k = 0; k < parts[i].length; k += 2) {
                parts[i][k] = (parts[i][k] - left) * fine;
                parts[i][k + 1] = (top - parts[i][k + 1]) * fine;
            }
        }
        float[] far = edges(parts, wide, tall, FAR * fine);
        float thin = Math.min(form.upright, form.flat), round = switch (cut) {
            case ROUND -> 0;
            case REGULAR, STENCIL, LINES -> Math.min(0.05F, thin * 0.3F);
            default -> Math.min(0.016F, thin * 0.2F);
        };
        float more = cut == Cut.SLAB ? (form.upright - 0.171F) / 2 : 0;
        if (more != 0) for (int i = 0; i < far.length; i++) far[i] += more * fine;
        if (cut == Cut.STENCIL) slit(far, wide, tall, form, which, left, top, fine);
        soften(far, wide, tall, round * fine);
        if (cut == Cut.LINES) {
            float line = Math.min(THIN, thin * 0.34F) * fine;
            for (int i = 0; i < far.length; i++) far[i] = Math.min(far[i], line - far[i]);
        }
        for (int i = 0; i < far.length; i++) far[i] /= fine;
        return new Field(wide, tall, left, top, far);
    }

    /** What a stencil can't be without: every piece of it has to hang on to the rest. */
    private static void slit(float[] far, int wide, int high, Form form, int which, float left, float top, int fine) {
        float middle = (form.left + form.right) / 2, t = form.upright, f = form.flat;
        // From where to where each of them goes.
        float[][] cuts = switch (which) {
            case 0, 8 -> new float[][]{{middle, -1, middle, 2}};
            case 1 -> new float[][]{{form.right - t - SLIT / 2, -1, form.right - t - SLIT / 2, 2}};
            case 2 -> {
                // The slope goes on through the line at the bottom.
                float[] foot = foot(form);
                float away = (float) Math.hypot(foot[2], foot[3]), dx = foot[2] / away, dy = foot[3] / away, x = foot[0] + dy * SLIT / 2, y = foot[1] - dx * SLIT / 2;
                yield new float[][]{{middle + 0.02F, 1 - f * 1.3F, middle + 0.02F, 2}, {x - dx * 0.5F, y - dy * 0.5F, x + dx * 0.1F, y + dy * 0.1F}};
            }
            case 3 -> new float[][]{{middle, 1 - f * 1.3F, middle, 2}, {middle, -1, middle, f * 1.3F}};
            case 4 -> new float[][]{{form.right - t - 0.115F - SLIT / 2, -1, form.right - t - 0.115F - SLIT / 2, 2}};
            case 5 -> new float[][]{{middle + 0.02F, 0.36F, middle + 0.02F, 0.74F}, {middle + 0.02F, -1, middle + 0.02F, f * 1.3F}};
            case 6 -> new float[][]{{middle, -1, middle, f * 1.3F}, {middle, 1 - f * 1.3F, middle, 2}};
            case 7 -> new float[][]{{middle - 0.1F, 1 - f - SLIT / 2, 2, 1 - f - SLIT / 2}};
            case 9 -> new float[][]{{middle, -1, middle, f * 1.3F}, {middle, 1 - f * 1.3F, middle, 2}};
            default -> new float[0][];
        };
        for (float[] cut : cuts) {
            float x = (cut[0] - left) * fine, y = (top - cut[1]) * fine, dx = (cut[2] - cut[0]) * fine, dy = -(cut[3] - cut[1]) * fine, size = dx * dx + dy * dy;
            for (int j = 0; j < high; j++) for (int i = 0; i < wide; i++) {
                float px = i + 0.5F - x, py = j + 0.5F - y, along = Math.clamp((px * dx + py * dy) / size, 0, 1);
                float away = (float) Math.sqrt((px - along * dx) * (px - along * dx) + (py - along * dy) * (py - along * dy)) - SLIT / 2 * fine;
                far[j * wide + i] = Math.min(far[j * wide + i], away);
            }
        }
    }

    /** Where the slope of a two meets the line at its bottom, and the way up from there. */
    private static float[] foot(Form two) {
        float[] found = {(two.left + two.right) / 2, two.flat, 0.75F, 0.66F};
        for (float[] line : two.parts) for (int i = 0; i < line.length; i += 2) {
            if (Math.abs(line[i + 1] - two.flat) > 0.02F || line[i] >= found[0] || line[i] < two.left + 0.05F) continue;
            for (int way : new int[]{-2, 2}) {
                int next = Math.floorMod(i + way, line.length);
                if (line[next + 1] - line[i + 1] > 0.02F) found = new float[]{line[i], line[i + 1], line[next] - line[i], line[next + 1] - line[i + 1]};
            }
        }
        return found;
    }

    // ---------------------------------------------------------------- how far it is to the edge

    /**
     * @param parts of an outline, each closed, x and y after each other. They can lie on top of each other, as they do in many fonts.
     * @param most  nothing's further away than this
     */
    private static float[] edges(float[][] parts, int wide, int high, float most) {
        float[] lines = lines(parts);
        float[] far = new float[wide * high];
        Arrays.fill(far, most * most);
        for (int i = 0; i < lines.length; i += 4) {
            float x = lines[i], y = lines[i + 1], dx = lines[i + 2] - x, dy = lines[i + 3] - y, size = dx * dx + dy * dy;
            if (size < 1e-9F) continue;
            int from = Math.max(0, (int) (Math.min(y, y + dy) - most)), to = Math.min(high - 1, (int) (Math.max(y, y + dy) + most)), left = Math.max(0, (int) (Math.min(x, x + dx) - most)),
                right = Math.min(wide - 1, (int) (Math.max(x, x + dx) + most));
            for (int j = from; j <= to; j++) for (int k = left; k <= right; k++) {
                float px = k + 0.5F - x, py = j + 0.5F - y, along = Math.clamp((px * dx + py * dy) / size, 0, 1), ax = px - along * dx, ay = py - along * dy, now = ax * ax + ay * ay;
                if (now < far[j * wide + k]) far[j * wide + k] = now;
            }
        }
        boolean[] in = inside(parts, wide, high);
        for (int i = 0; i < far.length; i++) far[i] = in[i] ? (float) Math.sqrt(far[i]) : -(float) Math.sqrt(far[i]);
        return far;
    }

    /** The lines that are really an edge, and not those that are inside because another part lies over them. */
    private static float[] lines(float[][] parts) {
        int count = 0;
        for (float[] part : parts) count += part.length;
        float[] lines = new float[count * 2];
        int at = 0;
        for (float[] part : parts) {
            for (int k = 0; k < part.length; k += 2) {
                int next = (k + 2) % part.length;
                lines[at++] = part[k];
                lines[at++] = part[k + 1];
                lines[at++] = part[next];
                lines[at++] = part[next + 1];
            }
        }
        float[] found = new float[lines.length * 2];
        int size = 0;
        float[] cuts = new float[64];
        for (int i = 0; i < lines.length; i += 4) {
            float x = lines[i], y = lines[i + 1], dx = lines[i + 2] - x, dy = lines[i + 3] - y;
            int many = 0;
            cuts[many++] = 0;
            for (int k = 0; k < lines.length && many < cuts.length - 1; k += 4) {
                if (k == i) continue;
                float ox = lines[k], oy = lines[k + 1], ex = lines[k + 2] - ox, ey = lines[k + 3] - oy, across = dx * ey - dy * ex;
                if (Math.abs(across) < 1e-6F) continue;
                float mine = ((ox - x) * ey - (oy - y) * ex) / across, other = ((ox - x) * dy - (oy - y) * dx) / across;
                if (mine > 0 && mine < 1 && other >= 0 && other <= 1) cuts[many++] = mine;
            }
            cuts[many++] = 1;
            Arrays.sort(cuts, 0, many);
            float long2 = (float) Math.sqrt(dx * dx + dy * dy);
            for (int k = 0; k + 1 < many; k++) {
                float a = cuts[k], b = cuts[k + 1], middle = (a + b) / 2, out = 0.02F / Math.max(long2, 1e-6F);
                if (b - a < 1e-5F) continue;
                float mx = x + dx * middle, my = y + dy * middle;
                if (winding(lines, mx - dy * out, my + dx * out) != 0 == (winding(lines, mx + dy * out, my - dx * out) != 0)) continue;
                if (size + 4 > found.length) found = Arrays.copyOf(found, found.length * 2);
                found[size++] = x + dx * a;
                found[size++] = y + dy * a;
                found[size++] = x + dx * b;
                found[size++] = y + dy * b;
            }
        }
        return Arrays.copyOf(found, size);
    }

    /** How many times the outline goes around a place. */
    private static int winding(float[] lines, float x, float y) {
        int times = 0;
        for (int i = 0; i < lines.length; i += 4) {
            float above = lines[i + 1], below = lines[i + 3];
            if (above <= y == below <= y) continue;
            if (lines[i] + (y - above) / (below - above) * (lines[i + 2] - lines[i]) > x) times += above <= y ? 1 : -1;
        }
        return times;
    }

    private static boolean[] inside(float[][] parts, int wide, int high) {
        boolean[] in = new boolean[wide * high];
        int[] turns = new int[wide + 1];
        for (int j = 0; j < high; j++) {
            float y = j + 0.5F;
            Arrays.fill(turns, 0);
            for (float[] part : parts) for (int k = 0; k < part.length; k += 2) {
                int next = (k + 2) % part.length;
                float above = part[k + 1], below = part[next + 1];
                if (above <= y == below <= y) continue;
                float x = part[k] + (y - above) / (below - above) * (part[next] - part[k]);
                turns[Within.of((int) Math.ceil(x - 0.5F), 0, wide)] += above <= y ? 1 : -1;
            }
            for (int i = 0, now = 0; i < wide; i++) {
                now += turns[i];
                in[j * wide + i] = now != 0;
            }
        }
        return in;
    }

    /** Rounds off every corner that sticks out: only what a disc that's this large can reach without going over the edge stays. */
    private static void soften(float[] far, int wide, int high, float round) {
        if (round < 0.4F) return;
        // Where the middle of that disc can be at most, as places that are less than a step apart.
        float[] at = new float[1024];
        int count = 0;
        for (int j = 1; j < high - 1; j++) for (int i = 1; i < wide - 1; i++) {
            int place = j * wide + i;
            float by = round - far[place];
            if (Math.abs(by) > 0.75F) continue;
            float x = (far[place + 1] - far[place - 1]) / 2, y = (far[place + wide] - far[place - wide]) / 2, size = (float) Math.sqrt(x * x + y * y);
            // In the very middle of a thin line there's no way in anymore.
            if (size < 0.5F) {
                if (by > 0) continue;
                by = 0;
                size = 1;
            }
            if (count + 2 > at.length) at = Arrays.copyOf(at, 2 * count);
            at[count++] = i + x / size * by;
            at[count++] = j + y / size * by;
        }
        float reach = round + 2;
        float[] near = new float[wide * high];
        Arrays.fill(near, reach * reach);
        for (int k = 0; k < count; k += 2) {
            float x = at[k], y = at[k + 1];
            int left = Math.max(0, (int) (x - reach)), right = Math.min(wide - 1, (int) (x + reach) + 1), to = Math.min(high - 1, (int) (y + reach) + 1);
            for (int j = Math.max(0, (int) (y - reach)); j <= to; j++) {
                float down = (j - y) * (j - y);
                for (int i = left; i <= right; i++) {
                    float now = down + (i - x) * (i - x);
                    if (now < near[j * wide + i]) near[j * wide + i] = now;
                }
            }
        }
        for (int i = 0; i < far.length; i++) if (far[i] < round) far[i] = Math.min(far[i], round - (float) Math.sqrt(near[i]) + 0.02F);
    }

    // ---------------------------------------------------------------- a picture of that

    /** Four numbers for every place, from 0 to 255: how far the edge is, once very exact and once further in, and which way out is, to the right and down. */
    static int[] picture(Field field, int fine) {
        int wide = field.wide, high = field.high;
        int[] all = new int[wide * high];
        float[] far = field.far;
        for (int j = 0; j < high; j++) for (int i = 0; i < wide; i++) {
            float here = far[j * wide + i], x = 0, y = 0;
            // Over a few of them, as the way out turns around in the very middle of a line.
            for (int k = 1; k <= 2; k++) {
                x += far[j * wide + Math.max(0, i - k)] - far[j * wide + Math.min(wide - 1, i + k)];
                y += far[Math.max(0, j - k) * wide + i] - far[Math.min(high - 1, j + k) * wide + i];
            }
            float size = Math.max((float) Math.sqrt(x * x + y * y), 1.5F / fine);
            all[j * wide + i] = part(0.5F + 0.5F * here / NEAR) << 24 | part(0.5F + 0.5F * here / FAR) << 16 | part(0.5F + 0.5F * x / size) << 8 | part(0.5F + 0.5F * y / size);
        }
        return all;
    }

    private static int part(float much) {
        return Math.round(255 * Math.clamp(much, 0, 1));
    }
}
