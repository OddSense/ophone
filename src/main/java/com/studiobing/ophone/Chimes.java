package com.studiobing.ophone;

import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;

/** What alarms and timers sound like. Each is a short tune on the game's own note blocks that starts over again. */
final class Chimes {
    static final int COUNT = 8;
    /** In ticks, how long each tune is with the quiet part at its end. */
    private static final int[] LONG = {40, 20, 48, 36, 40, 32, 24, 60};
    /** When each note comes, and how high it is, counted in half steps from the middle one. */
    private static final int[][][] NOTES = {
        {{0, 0}, {4, 4}, {8, 7}, {12, 12}, {20, 7}, {24, 12}},
        {{0, 12}, {3, 12}, {6, 12}},
        {{0, 0}, {12, -5}, {24, 0}, {36, -5}},
        {{0, 7}, {3, 12}, {6, 7}, {9, 4}, {12, 7}, {18, 0}},
        {{0, -5}, {5, 0}, {10, 4}, {15, 7}, {20, 4}},
        {{0, 0}, {2, 3}, {4, 7}, {6, 10}, {8, 12}, {16, 10}, {18, 12}},
        {{0, 0}, {4, 0}, {8, 0}, {10, 0}},
        {{0, 12}, {8, 11}, {16, 7}, {24, 4}, {32, 0}, {40, 4}}
    };

    private Chimes() {
    }

    static String title(int which) {
        return Canvas.say("chime." + Math.clamp(which, 0, COUNT - 1));
    }

    static int length(int which) {
        return LONG[Math.clamp(which, 0, COUNT - 1)];
    }

    /** Whatever comes in this tick of the tune. */
    static void play(int which, int tick) {
        which = Math.clamp(which, 0, COUNT - 1);
        int now = Math.floorMod(tick, LONG[which]);
        for (int[] note : NOTES[which]) if (note[0] == now) Notices.sound(sound(which), (float) Math.pow(2, note[1] / 12.0), 0.8F);
    }

    private static SoundEvent sound(int which) {
        return switch (which) {
            case 1 -> SoundEvents.BLOCK_NOTE_BLOCK_BIT.value();
            case 2 -> SoundEvents.BLOCK_NOTE_BLOCK_BELL.value();
            case 3 -> SoundEvents.BLOCK_NOTE_BLOCK_XYLOPHONE.value();
            case 4 -> SoundEvents.BLOCK_NOTE_BLOCK_HARP.value();
            case 5 -> SoundEvents.BLOCK_NOTE_BLOCK_PLING.value();
            case 6 -> SoundEvents.BLOCK_NOTE_BLOCK_COW_BELL.value();
            case 7 -> SoundEvents.BLOCK_NOTE_BLOCK_FLUTE.value();
            default -> SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value();
        };
    }
}
