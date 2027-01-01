package com.studiobing.ophone;

import java.util.List;

/** Which iPhone somebody has, in which color, and whether it's open. That's all others need to know to show it. */
record Wear(Handset what, Finish finish, boolean open) {
    /**
     * How many parts of a number it takes: four for the plain color that's most like it, five for the iPhone, three for its color if that's one this iPhone
     * was sold in, and one for whether it's open. That's all oPhone 0.28.0 and older know. The rest is the color itself, if all that doesn't say it.
     */
    static final int PLAIN = 4, BITS = PLAIN + 9, TINT = 6, ALL = (1 << BITS + TINT) - 1;

    static Wear of(Look look) {
        return new Wear(look.handset, look.finish(), look.opened && look.handset.folds());
    }

    /** What others are told. */
    static int number(Look look) {
        Handset what = look.handset;
        Finish finish = look.finish();
        int sold = List.of(what.sold).indexOf(finish) + 1, color = finish.plain() ? finish.ordinal() : near(finish.back).ordinal();
        return color | what.ordinal() << PLAIN | (finish.plain() ? 0 : sold) << PLAIN + 5 | (look.opened && what.folds() ? 1 << BITS - 1 : 0) | (finish.plain() || sold > 0 ? 0 : finish.ordinal() + 1 << BITS);
    }

    static Wear of(int number) {
        Handset what = Handset.of(number >> PLAIN & 31);
        int sold = (number >> PLAIN + 5 & 7) - 1;
        Finish finish = Finish.of((number >> BITS & (1 << TINT) - 1) - 1);
        if (finish == null) finish = sold >= 0 && sold < what.sold.length ? what.sold[sold] : Finish.values()[Look.Body.of(number & 15).ordinal()];
        return new Wear(what, finish, what.folds() && (number >> BITS - 1 & 1) != 0);
    }

    /** The plain color that looks most like it. */
    private static Look.Body near(int color) {
        Look.Body best = Look.Body.TITANIUM;
        int least = Integer.MAX_VALUE;
        for (Look.Body one : Look.Body.values()) {
            int red = (one.color >> 16 & 255) - (color >> 16 & 255), green = (one.color >> 8 & 255) - (color >> 8 & 255), blue = (one.color & 255) - (color & 255), far = red * red + green * green + blue * blue;
            if (far >= least) continue;
            least = far;
            best = one;
        }
        return best;
    }
}
