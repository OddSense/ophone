package com.studiobing.ophone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The words that write themselves when somebody sets up their phone. They aren't from any font: every letter is a few places that one line goes through, and
 * each goes on where the one before it ends, like somebody who never takes the pen off the paper.
 */
final class Handwriting {
    /** Where a letter starts is 0, its line is at 0, and a small letter is 1 high. */
    private record Letter(float wide, float[]... strokes) {
    }

    /** The pen turns around at the end of a stroke, and the next one starts right there. */
    private static final Map<Character, Letter> LETTERS = Map.of(
        'h', new Letter(1.12F, new float[]{-0.62F, 0.24F, -0.22F, 0.52F, 0.22F, 1.02F, 0.44F, 1.5F, 0.38F, 1.76F, 0.2F, 1.74F, 0.07F, 1.42F, -0.02F, 0.8F, -0.12F, -0.02F},
            new float[]{-0.04F, 0.46F, 0.12F, 0.84F, 0.36F, 0.99F, 0.56F, 0.82F, 0.56F, 0.48F, 0.54F, 0.18F, 0.72F, -0.01F}),
        'e', new Letter(0.86F, new float[]{0, 0.02F, 0.34F, 0.2F, 0.62F, 0.52F, 0.64F, 0.84F, 0.44F, 0.99F, 0.19F, 0.84F, 0.08F, 0.5F, 0.18F, 0.14F, 0.46F, -0.02F}),
        'l', new Letter(0.86F, new float[]{0, 0.03F, 0.3F, 0.26F, 0.56F, 0.78F, 0.68F, 1.34F, 0.6F, 1.7F, 0.42F, 1.77F, 0.24F, 1.54F, 0.13F, 1, 0.1F, 0.46F, 0.2F, 0.1F, 0.44F, -0.02F}),
        'o', new Letter(1, new float[]{0, 0.05F, 0.18F, 0.34F, 0.32F, 0.72F, 0.62F, 0.98F, 0.96F, 0.82F, 1.04F, 0.46F, 0.82F, 0.06F, 0.5F, 0.02F, 0.28F, 0.3F, 0.36F, 0.72F, 0.66F, 0.92F, 0.98F, 0.82F}),
        'a', new Letter(1.5F, new float[]{0, 0.05F, 0.17F, 0.36F, 0.32F, 0.74F, 0.6F, 0.98F, 0.88F, 0.9F, 1, 0.62F, 0.86F, 0.14F, 0.52F, 0.01F, 0.28F, 0.28F, 0.34F, 0.72F, 0.62F, 0.97F, 0.98F, 0.88F},
            new float[]{0.97F, 0.42F, 1.03F, 0.08F, 1.3F, -0.02F}),
        'c', new Letter(0.92F, new float[]{0, 0.05F, 0.16F, 0.34F, 0.28F, 0.72F, 0.5F, 0.97F, 0.74F, 0.9F}, new float[]{0.52F, 0.97F, 0.28F, 0.76F, 0.18F, 0.4F, 0.3F, 0.06F, 0.56F, -0.02F}),
        'w', new Letter(1.72F, new float[]{-0.16F, 0.8F, 0.04F, 0.96F, 0.14F, 0.74F, 0.1F, 0.3F, 0.28F, 0, 0.54F, 0.2F, 0.7F, 0.62F, 0.74F, 0.94F},
            new float[]{0.68F, 0.4F, 0.84F, 0.02F, 1.14F, 0.18F, 1.32F, 0.62F, 1.28F, 0.94F, 1.44F, 0.84F, 1.62F, 0.78F}),
        'm', new Letter(2.04F, new float[]{0.06F, 0.84F, 0.22F, 0.98F, 0.34F, 0.8F, 0.3F, 0.3F, 0.26F, -0.02F}, new float[]{0.34F, 0.5F, 0.52F, 0.88F, 0.74F, 0.98F, 0.86F, 0.78F, 0.82F, 0.3F, 0.78F, -0.02F},
            new float[]{0.86F, 0.5F, 1.04F, 0.88F, 1.26F, 0.98F, 1.4F, 0.78F, 1.36F, 0.36F, 1.44F, 0.06F, 1.66F, -0.01F}),
        // Those that come after one that ends at its top, like "o" and "w".
        'L', new Letter(1, new float[]{0.24F, 0.77F, 0.46F, 0.85F, 0.68F, 1.13F, 0.8F, 1.48F, 0.72F, 1.72F, 0.54F, 1.77F, 0.37F, 1.54F, 0.27F, 1, 0.24F, 0.46F, 0.34F, 0.1F, 0.58F, -0.02F}),
        'E', new Letter(0.86F, new float[]{0.06F, 0.66F, 0.38F, 0.58F, 0.62F, 0.68F, 0.6F, 0.9F, 0.42F, 0.99F, 0.19F, 0.84F, 0.08F, 0.5F, 0.18F, 0.14F, 0.46F, -0.02F}));
    /** How the last letter of a word goes on. */
    private static final Map<Character, float[]> ENDS = Map.of('o', new float[]{1.22F, 0.8F, 1.42F, 0.94F}, 'a', new float[]{1.52F, 0.16F}, 'e', new float[]{0.8F, 0.1F, 1.02F, 0.34F});
    private static final Map<String, Handwriting> WORDS = new HashMap<>();
    /** How wide the line is, where a small letter is 1 high. */
    static final float THICK = 0.25F;
    private static final float STEP = 0.03F;

    /** Equally far from each other, so the line is always equally fast. */
    private final List<float[]> strokes = new ArrayList<>();
    private int places;
    /** From its left side to its right one. */
    final float wide;
    private final float left;

    static Handwriting of(String word) {
        return WORDS.computeIfAbsent(word, Handwriting::new);
    }

    private Handwriting(String word) {
        List<List<float[]>> all = new ArrayList<>(List.of(new ArrayList<>()));
        float x = 0;
        for (int i = 0; i < word.length(); i++) {
            Letter letter = LETTERS.get(word.charAt(i));
            for (int s = 0; s < letter.strokes.length; s++) {
                if (s > 0) all.add(new ArrayList<>(List.of(all.getLast().getLast())));
                add(all.getLast(), letter.strokes[s], x);
            }
            if (i == word.length() - 1) add(all.getLast(), ENDS.getOrDefault(Character.toLowerCase(word.charAt(i)), new float[0]), x);
            x += letter.wide;
        }
        float from = Float.MAX_VALUE, to = -Float.MAX_VALUE;
        for (List<float[]> one : all) {
            float[] line = even(bend(one));
            for (int i = 0; i < line.length; i += 2) {
                from = Math.min(from, line[i]);
                to = Math.max(to, line[i]);
            }
            strokes.add(line);
            places += line.length / 2;
        }
        left = from;
        wide = to - from;
    }

    private static void add(List<float[]> to, float[] places, float right) {
        for (int i = 0; i < places.length; i += 2) to.add(new float[]{right + places[i], -places[i + 1]});
    }

    /** A line without corners through all of them. */
    private static List<float[]> bend(List<float[]> through) {
        List<float[]> all = new ArrayList<>(through), line = new ArrayList<>();
        all.addFirst(beyond(through.getFirst(), through.get(1)));
        all.add(beyond(through.getLast(), through.get(through.size() - 2)));
        for (int i = 1; i < all.size() - 2; i++) {
            float[] a = all.get(i - 1), b = all.get(i), c = all.get(i + 1), d = all.get(i + 2);
            float one = far(a, b), two = one + far(b, c), three = two + far(c, d);
            for (int part = 0; part < 16; part++) {
                float at = one + (two - one) * part / 16;
                float[] ab = between(a, b, at / one), bc = between(b, c, (at - one) / (two - one)), cd = between(c, d, (at - two) / (three - two));
                line.add(between(between(ab, bc, at / two), between(bc, cd, (at - one) / (three - one)), (at - one) / (two - one)));
            }
        }
        line.add(through.getLast());
        return line;
    }

    private static float[] beyond(float[] end, float[] before) {
        return between(before, end, 2);
    }

    private static float[] between(float[] from, float[] to, float part) {
        return new float[]{from[0] + (to[0] - from[0]) * part, from[1] + (to[1] - from[1]) * part};
    }

    /** Short ways count for more than they are, or the line would swing out next to them. */
    private static float far(float[] from, float[] to) {
        return (float) Math.sqrt(Math.max(1e-4, Math.hypot(to[0] - from[0], to[1] - from[1])));
    }

    private static float[] even(List<float[]> line) {
        List<float[]> all = new ArrayList<>(List.of(line.getFirst()));
        float left = STEP;
        for (int i = 1; i < line.size(); i++) {
            float[] from = line.get(i - 1), to = line.get(i);
            float way = (float) Math.hypot(to[0] - from[0], to[1] - from[1]), at = 0;
            while (way - at >= left) {
                at += left;
                left = STEP;
                all.add(between(from, to, at / way));
            }
            left -= way - at;
        }
        all.add(line.getLast());
        float[] now = new float[all.size() * 2];
        for (int i = 0; i < all.size(); i++) {
            now[2 * i] = all.get(i)[0];
            now[2 * i + 1] = all.get(i)[1];
        }
        // Each place goes a little toward those next to it, again and again, until nobody can tell where the places were.
        for (int round = 0; round < 30; round++) {
            float[] next = now.clone();
            for (int i = 2; i < now.length - 2; i++) next[i] = (now[i - 2] + 2 * now[i] + now[i + 2]) / 4;
            now = next;
        }
        return now;
    }

    /**
     * Where its line goes, x and y after each other, as much of it as is there.
     *
     * @param y     the line it's written on
     * @param small how high a small letter is
     * @param from  how much of its beginning is gone already, and {@code to} how much of it is written, from 0 to 1
     */
    List<float[]> lines(float middle, float y, float small, float from, float to) {
        List<float[]> lines = new ArrayList<>();
        if (to <= from) return lines;
        float x = middle - (left + wide / 2) * small;
        int first = Math.round(from * places), last = Math.round(to * places), at = 0;
        for (float[] stroke : strokes) {
            int count = stroke.length / 2, one = Math.max(0, first - at), end = Math.min(count, last - at);
            at += count;
            if (end - one < 1) continue;
            float[] line = new float[(end - one) * 2];
            for (int i = 0; i < line.length; i += 2) {
                line[i] = x + stroke[2 * one + i] * small;
                line[i + 1] = y + stroke[2 * one + i + 1] * small;
            }
            lines.add(line);
        }
        return lines;
    }
}
