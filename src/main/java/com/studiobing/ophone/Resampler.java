package com.studiobing.ophone;

/**
 * Turns sound into another number of samples a second, as it comes in. Every new sample is made from several old ones around its place, weighed so that
 * nothing higher than the new rate can hold is left in it, which would come back as a whistle.
 */
final class Resampler {
    /** More of them cut off more sharply what's too high. */
    private static final int WAVES = 12;
    private static final double KEEP = 0.93;
    private final int from, to, reach;
    /** What the old samples around count, for each place that a new one can have between two of them. */
    private final float[][] weights;
    /** The old ones that are still needed, and the place of the next new one after the first of them, in parts of an old sample. */
    private float[] kept;
    private int size;
    private long next;
    /** What came out the last time. */
    short[] out = new short[0];

    Resampler(int from, int to) {
        int both = both(from, to);
        this.from = from / both;
        this.to = to / both;
        double most = Math.min(1, (double) to / from) * KEEP;
        reach = (int) Math.ceil(WAVES / most);
        weights = new float[this.to][2 * reach];
        for (int i = 0; i < this.to; i++) {
            double sum = 0;
            double[] row = new double[2 * reach];
            for (int j = 0; j < row.length; j++) {
                double far = j - reach + 1 - (double) i / this.to, turn = Math.PI * far * most;
                double wave = Math.abs(turn) < 1e-9 ? 1 : Math.sin(turn) / turn;
                double soft = Math.abs(far) >= reach ? 0 : 0.42 + 0.5 * Math.cos(Math.PI * far / reach) + 0.08 * Math.cos(2 * Math.PI * far / reach);
                sum += row[j] = wave * soft;
            }
            for (int j = 0; j < row.length; j++) weights[i][j] = (float) (row[j] / sum);
        }
        // Silence before the first one.
        kept = new float[4 * reach];
        size = reach - 1;
        next = (long) (reach - 1) * this.to;
    }

    private static int both(int a, int b) {
        return b == 0 ? a : both(b, a % b);
    }

    /** @return how many there are now in {@link #out}. Some of the last ones only come with the next piece, as they need what's after them. */
    int pass(short[] in, int count) {
        if (size + count > kept.length) kept = java.util.Arrays.copyOf(kept, Math.max(size + count, kept.length * 2));
        for (int i = 0; i < count; i++) kept[size++] = in[i];
        int most = (int) ((long) count * to / from) + 2;
        if (out.length < most) out = new short[most];
        int made = 0;
        for (int at = (int) (next / to); at + reach < size && made < out.length; at = (int) (next / to)) {
            float[] row = weights[(int) (next % to)];
            float sum = 0;
            for (int i = 0, first = at - reach + 1; i < row.length; i++) sum += kept[first + i] * row[i];
            out[made++] = (short) Math.clamp(Math.round(sum), Short.MIN_VALUE, Short.MAX_VALUE);
            next += from;
        }
        int gone = Math.min(size, Math.max(0, (int) (next / to) - reach + 1));
        System.arraycopy(kept, gone, kept, 0, size - gone);
        size -= gone;
        next -= (long) gone * to;
        return made;
    }
}
