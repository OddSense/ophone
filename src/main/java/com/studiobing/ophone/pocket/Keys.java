package com.studiobing.ophone.pocket;

import java.nio.ByteBuffer;

/** The same keys have other numbers in the newest games than in this one. */
final class Keys {
    /** Shift, control, option and command, and the two locks, in the numbers of the newest games. */
    private static final int SHIFT = 0x1, CONTROL = 0x40, OPTION = 0x100, COMMAND = 0x400, NUMBERS = 0x1000, CAPITALS = 0x2000;
    private static final int FIRST = 224;
    /** The eight of them in the order of their places: control, shift, option and command on the left, and the same on the right. */
    private static final int[] HOLDS = {CONTROL, SHIFT, OPTION, COMMAND, CONTROL << 1, SHIFT << 1, OPTION << 1, COMMAND << 1};
    static final int MOST = 512;
    private static final int[] PLACES = new int[400];

    static {
        for (int i = 0; i < 26; i++) PLACES['A' + i] = 4 + i;
        for (int i = 0; i < 9; i++) PLACES['1' + i] = 30 + i;
        PLACES['0'] = 39;
        row(40, 257, 256, 259, 258, ' ', '-', '=', '[', ']', '\\');
        row(51, ';', '\'', '`', ',', '.', '/', 280);
        // F1 to F12, and F13 to F24.
        for (int i = 0; i < 12; i++) {
            PLACES[290 + i] = 58 + i;
            PLACES[302 + i] = 104 + i;
        }
        row(70, 283, 281, 284, 260, 268, 266, 261, 269, 267, 262, 263, 264, 265, 282);
        // The numbers at the right.
        row(84, 331, 332, 333, 334, 335);
        for (int i = 0; i < 9; i++) PLACES[321 + i] = 89 + i;
        PLACES[320] = 98;
        PLACES[330] = 99;
        PLACES[161] = 100;
        PLACES[348] = 101;
        PLACES[336] = 103;
        row(FIRST, 341, 340, 342, 343, 345, 344, 346, 347);
    }

    private static void row(int first, int... keys) {
        for (int key : keys) PLACES[key] = first++;
    }

    /** Where it is on a keyboard, or 0 if nobody knows. */
    static int place(int key) {
        return key >= 0 && key < PLACES.length ? PLACES[key] : 0;
    }

    /** What's held next to it. */
    static short with(int mods) {
        return (short) ((mods & 1) * SHIFT | (mods >> 1 & 1) * CONTROL | (mods >> 2 & 1) * OPTION | (mods >> 3 & 1) * COMMAND | (mods >> 4 & 1) * CAPITALS | (mods >> 5 & 1) * NUMBERS);
    }

    /** The same from the keys that are down right now. */
    static short held(ByteBuffer keys) {
        int all = 0;
        for (int i = 0; i < HOLDS.length; i++) if (keys.get(FIRST + i) != 0) all |= HOLDS[i];
        return (short) all;
    }

    /** Whether it's one of those that are held next to another one. */
    static boolean holds(int place) {
        return place >= FIRST && place < FIRST + HOLDS.length;
    }

    /** Left, right and middle, which are left, middle and right there. */
    static int button(int button) {
        return switch (button) {
            case 0 -> 1;
            case 1 -> 3;
            case 2 -> 2;
            default -> button + 1;
        };
    }

    private Keys() {
    }
}
