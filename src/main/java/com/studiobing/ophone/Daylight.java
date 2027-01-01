package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * How light gets around in three by three chunks. The game knows that too, but only for what's loaded, it's late with it, and other mods keep it somewhere
 * else. With this it's the same for what's there now and for what's only remembered. Light is from 0 to 15, as in the game.
 */
final class Daylight {
    static final int WIDE = 48;

    interface Cells {
        /** How much light is lost there, 15 for all of it. */
        int dims(int x, int y, int z);
    }

    private final int low, high;
    private final Cells cells;
    final byte[] light;
    private int[] line = new int[1 << 14];
    private int first, last;
    /** How light it is above all of it. */
    private int above;

    /** @param high above that there's nothing but sky */
    Daylight(int low, int high, Cells cells) {
        this.low = low;
        this.high = high;
        this.cells = cells;
        light = new byte[Math.max(0, high - low) * WIDE * WIDE];
    }

    private static final int UP = WIDE * WIDE;

    private int index(int x, int y, int z) {
        return ((y - low) * WIDE + z) * WIDE + x;
    }

    int at(int x, int y, int z) {
        return y >= high ? above : y < low || (x | z) < 0 || x >= WIDE || z >= WIDE ? 0 : light[index(x, y, z)];
    }

    /** From above, straight down without getting any darker, and from there to the sides. */
    Daylight sky() {
        above = 15;
        for (int z = 0; z < WIDE; z++) {
            for (int x = 0; x < WIDE; x++) {
                int now = 15;
                for (int y = high - 1; y >= low; y--) {
                    int dims = cells.dims(x, y, z);
                    now = now == 15 && dims == 0 ? 15 : now - Math.max(1, dims);
                    if (now <= 0) break;
                    light[index(x, y, z)] = (byte) now;
                }
            }
        }
        // Only from where it's darker on one side is there anything to do.
        for (int i = 0; i < light.length; i++) {
            int now = light[i], x = i % WIDE, z = i / WIDE % WIDE;
            if (now > 1 && (x > 0 && light[i - 1] < now - 1 || x < WIDE - 1 && light[i + 1] < now - 1 || z > 0 && light[i - WIDE] < now - 1 || z < WIDE - 1 && light[i + WIDE] < now - 1)) add(i);
        }
        spread();
        return this;
    }

    /** From a lamp. All of them come before {@link #spread}. */
    void lamp(int x, int y, int z, int bright) {
        if (y < low || y >= high) return;
        int at = index(x, y, z);
        if (light[at] >= bright) return;
        light[at] = (byte) bright;
        add(at);
    }

    private void add(int at) {
        if (last == line.length) {
            if (first > line.length / 2) {
                System.arraycopy(line, first, line, 0, last - first);
                last -= first;
                first = 0;
            } else line = Arrays.copyOf(line, line.length * 2);
        }
        line[last++] = at;
    }

    void spread() {
        while (first < last) {
            int at = line[first++], now = light[at], x = at % WIDE, z = at / WIDE % WIDE, y = at / UP;
            if (now < 2) continue;
            if (x > 0) to(at - 1, x - 1, y, z, now);
            if (x < WIDE - 1) to(at + 1, x + 1, y, z, now);
            if (z > 0) to(at - WIDE, x, y, z - 1, now);
            if (z < WIDE - 1) to(at + WIDE, x, y, z + 1, now);
            if (y > 0) to(at - UP, x, y - 1, z, now);
            if (y < high - low - 1) to(at + UP, x, y + 1, z, now);
        }
        first = last = 0;
    }

    private void to(int at, int x, int y, int z, int now) {
        if (light[at] >= now - 1) return;
        int then = now - Math.max(1, cells.dims(x, y + low, z));
        if (then <= light[at]) return;
        light[at] = (byte) then;
        add(at);
    }

    /** The nine chunks around the middle one, by a place in all of them. */
    static <T> @Nullable T of(T[] nine, int x, int z) {
        return nine[z / 16 * 3 + x / 16];
    }
}
