package com.studiobing.ophone;

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/** What alarms and timers sound like. On a Mac these are some of Apple's own, and on other computers short tunes of this mod's own that start over again. */
final class Chimes {
    static final int COUNT = 8;
    private static final String[] NAMES = {"Radar", "Alarm", "Bell Tower", "Daybreak", "Harp", "Twinkle", "Crystals", "By The Seaside"};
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

    /** Always the same things, so they can be told apart from each other. */
    private static final List<Supplier<short[]>> MADE = IntStream.range(0, COUNT).<Supplier<short[]>>mapToObj(i -> () -> Mallets.chime(i, LONG[i], NOTES[i])).toList();

    private Chimes() {
    }

    static Tones.Choice of(int number) {
        int which = Within.of(number, 0, COUNT - 1);
        for (Tones.Choice one : Tones.rings()) if (one.name().equals(NAMES[which])) return one;
        return new Tones.Choice("chime." + which, false, null, MADE.get(which));
    }

    static String title(int which) {
        Tones.Choice one = of(which);
        return one.file() == null ? Canvas.say(one.name()) : one.title();
    }
}
