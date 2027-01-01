package com.studiobing.ophone;

/** What a shape needs to get an edge, a shadow or light around it: how far everything is from it, and a softer one of itself. Each number is for one pixel. */
final class Spread {
    private static final float FAR = 1e9F;

    private Spread() {
    }

    /** How far each pixel is from the closest one that's in there by at least half. It's 0 inside. */
    static float[] away(float[] in, int wide, int high) {
        float[] far = new float[in.length];
        for (int i = 0; i < in.length; i++) far[i] = in[i] >= 0.5F ? 0 : FAR;
        return roots(far, wide, high);
    }

    /** How far each pixel is from the closest one that isn't in there. It's 0 outside, and what's next to the picture is outside too. */
    static float[] deep(float[] in, int wide, int high) {
        int w = wide + 2, h = high + 2;
        float[] far = new float[w * h], to = new float[in.length];
        for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) far[(y + 1) * w + x + 1] = in[y * wide + x] >= 0.5F ? FAR : 0;
        roots(far, w, h);
        for (int y = 0; y < high; y++) System.arraycopy(far, (y + 1) * w + 1, to, y * wide, wide);
        return to;
    }

    /** First down every column and then along every row, which is right for all of it, see Felzenszwalb and Huttenlocher. */
    private static float[] roots(float[] far, int wide, int high) {
        int most = Math.max(wide, high);
        float[] line = new float[most], done = new float[most], ends = new float[most + 1];
        int[] tops = new int[most];
        for (int x = 0; x < wide; x++) {
            for (int y = 0; y < high; y++) line[y] = far[y * wide + x];
            row(line, done, tops, ends, high);
            for (int y = 0; y < high; y++) far[y * wide + x] = done[y];
        }
        for (int y = 0; y < high; y++) {
            System.arraycopy(far, y * wide, line, 0, wide);
            row(line, done, tops, ends, wide);
            for (int x = 0; x < wide; x++) far[y * wide + x] = (float) Math.sqrt(done[x]);
        }
        return far;
    }

    private static void row(float[] from, float[] to, int[] tops, float[] ends, int count) {
        int k = 0;
        tops[0] = 0;
        ends[0] = -FAR;
        ends[1] = FAR;
        for (int i = 1; i < count; i++) {
            float meet = meet(from, i, tops[k]);
            while (k > 0 && meet <= ends[k]) meet = meet(from, i, tops[--k]);
            tops[++k] = i;
            ends[k] = meet;
            ends[k + 1] = FAR;
        }
        k = 0;
        for (int i = 0; i < count; i++) {
            while (ends[k + 1] < i) k++;
            float off = i - tops[k];
            to[i] = off * off + from[tops[k]];
        }
    }

    private static float meet(float[] from, int i, int j) {
        return ((from[i] + (float) i * i) - (from[j] + (float) j * j)) / (2F * (i - j));
    }

    /** Each pixel is the average of the ones around it, twice, which looks like something out of focus. */
    static float[] soft(float[] from, int wide, int high, int radius) {
        if (radius < 1) return from.clone();
        float[] one = from.clone(), two = new float[from.length];
        for (int i = 0; i < 2; i++) {
            across(one, two, wide, high, radius);
            down(two, one, wide, high, radius);
        }
        return one;
    }

    private static void across(float[] from, float[] to, int wide, int high, int radius) {
        for (int y = 0; y < high; y++) {
            int row = y * wide;
            float sum = 0;
            for (int x = -radius; x < wide; x++) {
                if (x + radius < wide) sum += from[row + x + radius];
                if (x - radius - 1 >= 0) sum -= from[row + x - radius - 1];
                if (x >= 0) to[row + x] = Math.max(0, sum / (2 * radius + 1));
            }
        }
    }

    private static void down(float[] from, float[] to, int wide, int high, int radius) {
        float[] sum = new float[wide];
        for (int y = -radius; y < high; y++) {
            if (y + radius < high) for (int x = 0; x < wide; x++) sum[x] += from[(y + radius) * wide + x];
            if (y - radius - 1 >= 0) for (int x = 0; x < wide; x++) sum[x] -= from[(y - radius - 1) * wide + x];
            if (y >= 0) for (int x = 0; x < wide; x++) to[y * wide + x] = Math.max(0, sum[x] / (2 * radius + 1));
        }
    }
}
