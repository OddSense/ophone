package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherTest {
    private static final float SNOWY = 0, PLAINS = 0.8F, DESERT = 2;

    /** The forecast says the same as letting the game throw its dice very often. */
    @Test
    void oddsLikeTheGame() {
        for (boolean raining : new boolean[]{false, true}) {
            double[] odds = Weather.odds(raining, 12, raining ? 24 : 180, -1, -1, new double[100]);
            int[] wet = new int[100];
            Random random = new Random(5);
            int times = 0;
            while (times < 60_000) {
                // Somewhere in a long time of weather, and only if it's like that right then.
                double at = -random.nextDouble() * 400;
                boolean rains = random.nextBoolean();
                double next = at - 2000;
                while (next <= 0) {
                    rains = !rains;
                    next += rains ? 12 + random.nextDouble() * 12 : 12 + random.nextDouble() * 168;
                }
                if (rains != raining) continue;
                times++;
                for (int i = 0; i < 100; i++) {
                    while (next <= i) {
                        rains = !rains;
                        next += rains ? 12 + random.nextDouble() * 12 : 12 + random.nextDouble() * 168;
                    }
                    if (rains) wet[i]++;
                }
            }
            for (int i = 0; i < 100; i++) assertEquals(wet[i] / (double) times, odds[i], 0.05, (raining ? "raining" : "clear") + ", in " + i + " hours");
        }
    }

    @Test
    void knowsTheNextChange() {
        double[] rain = Weather.odds(false, 12, 180, 5, -1, new double[60]);
        for (int i = 0; i < 60; i++) {
            if (i < 5) assertEquals(0, rain[i], "still clear");
            else if (i < 17) assertEquals(1, rain[i], 1e-9, "at least half a day of rain");
            assertTrue(rain[i] >= 0 && rain[i] <= 1);
        }
        double[] stops = Weather.odds(true, 12, 24, 3, -1, new double[20]);
        assertEquals(1, stops[2]);
        assertEquals(0, stops[3], 1e-9);
    }

    @Test
    void temperatures() {
        double before = Weather.warm(PLAINS, false, 0, 0);
        for (long time = 0; time < 40L * Weather.DAY; time += 100) {
            double plains = Weather.warm(PLAINS, false, time, 0);
            assertTrue(Math.abs(plains - before) < 0.5, "jumps at " + time);
            before = plains;
            assertTrue(plains > 5 && plains < 35, "plains have " + plains);
            assertTrue(Weather.warm(SNOWY, false, time, 0) <= 0, "snow would melt");
            assertTrue(Weather.warm(PLAINS, false, time, 1) < plains, "rain is colder");
        }
        // Noon is at 6000 and midnight at 18000.
        assertTrue(Weather.warm(DESERT, true, 9000, 0) > Weather.warm(DESERT, true, 22000, 0) + 12);
        assertEquals(1, Weather.height(6000), 0.01);
        assertEquals(-1, Weather.height(18000), 0.01);
        assertEquals(0, Weather.height(Weather.SUNSET), 0.001);
    }
}
