package com.studiobing.ophone;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** What the Measure app counts in. A block is a meter, so the other two are what a building would have in the real world. */
enum Scales {
    BLOCKS, METERS, FEET;

    private static final double INCHES = 39.37007874, SQUARE = 10.76391042;

    String title() {
        return Canvas.say("units." + name().toLowerCase(Locale.ROOT));
    }

    /** What's said next to this one. */
    Scales other() {
        return this == BLOCKS ? FEET : BLOCKS;
    }

    /** Without any zeros at its end. */
    static String number(double value, int places) {
        BigDecimal all = BigDecimal.valueOf(value).setScale(places, RoundingMode.HALF_UP).stripTrailingZeros();
        return all.signum() == 0 ? "0" : all.toPlainString();
    }

    /** As short as it goes. Something as thin as a carpet still isn't nothing. */
    String length(double blocks) {
        return length(blocks, blocks < 0.1 ? 2 : 1);
    }

    /** With everything that can be told, for where there's room. */
    String exact(double blocks) {
        return length(blocks, 2);
    }

    private String length(double blocks, int places) {
        return switch (this) {
            case BLOCKS -> counted(number(blocks, places), "");
            case METERS -> blocks < 0.995 ? Canvas.say("units.cm", number(blocks * 100, places - 1)) : Canvas.say("units.m", number(blocks, 2));
            case FEET -> {
                long inches = Math.round(blocks * INCHES);
                // Like on a real one, where short things only have inches.
                if (inches < 36) yield number(blocks * INCHES, places - 1) + "\u2033";
                yield inches / 12 + "\u2032" + (inches % 12 == 0 ? "" : " " + inches % 12 + "\u2033");
            }
        };
    }

    private static String counted(String number, String square) {
        return Canvas.say(number.equals("1") ? "units.block" : "units.many", number) + square;
    }

    String area(double blocks) {
        return switch (this) {
            case BLOCKS -> counted(number(blocks, 1), "\u00B2");
            case METERS -> Canvas.say("units.m", number(blocks, 2)) + "\u00B2";
            case FEET -> Canvas.say("units.ft", number(blocks * SQUARE, 1)) + "\u00B2";
        };
    }

    /** Both sides of something. */
    String sides(double wide, double high) {
        return this == BLOCKS ? number(wide, 2) + " \u00D7 " + number(high, 2) : length(wide) + " \u00D7 " + length(high);
    }
}
