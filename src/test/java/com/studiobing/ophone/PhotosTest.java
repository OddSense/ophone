package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhotosTest {
    /** One pixel too many and there's no photo at all, which happened in a window of 2940 by 1846. */
    @Test
    void fitsInEveryWindow() {
        assertArrayEquals(new int[]{777, 0, 1385, 1846}, Photos.part(2940, 1846, 1));
        for (int width = 1; width <= 5200; width += width < 40 ? 1 : 7) {
            for (int height = 1; height <= 3000; height++) {
                for (float zoom : new float[]{1, 1.15F, 1.3225F, 2.313F, 6}) {
                    int[] part = Photos.part(width, height, zoom);
                    boolean in = part[0] >= 0 && part[1] >= 0 && part[2] > 0 && part[3] > 0 && part[0] + part[2] <= width && part[1] + part[3] <= height;
                    if (!in) throw new AssertionError(width + "x" + height + " at " + zoom + ": " + java.util.Arrays.toString(part));
                    if (width > 400 && height > 1200) assertTrue(Math.abs(part[2] / (double) part[3] - Photos.SHAPE) < 0.01, "another shape at " + width + "x" + height);
                }
            }
        }
    }
}
