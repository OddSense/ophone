package com.studiobing.ophone;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The small things below the clock on the lock screen, and the wide ones that take the place of two of them. */
enum LockWidget {
    WEATHER, BATTERY, STEPS, RINGS, CALENDAR, COMPASS, HEIGHT, DAYS, SUN, ALARM, CITY, UP_NEXT,
    HEARTS, FOOD, ARMOR, LEVEL, TOOL, GAME_TIME, MOON, BED, PLAYERS, TO_DO, SCREEN,
    FORECAST(true), EVENT(true), DUTIES(true), HEALTH(true), POSITION(true), ACTIVITY(true), FRIEND(true), DAYLIGHT(true), USAGE(true), CHARGE(true);

    /** That many small ones fit next to each other. */
    static final int MOST = 4;
    final boolean wide;

    LockWidget() {
        this(false);
    }

    LockWidget(boolean wide) {
        this.wide = wide;
    }

    int spots() {
        return wide ? 2 : 1;
    }

    static int spots(List<LockWidget> all) {
        return all.stream().mapToInt(LockWidget::spots).sum();
    }

    boolean fits(List<LockWidget> next) {
        return spots(next) + spots() <= MOST;
    }

    /** The first of them that fit. */
    static List<LockWidget> fitting(List<LockWidget> all) {
        List<LockWidget> some = new ArrayList<>();
        for (LockWidget one : all) if (one != null && !some.contains(one) && one.fits(some)) some.add(one);
        return some;
    }

    String title() {
        return Canvas.say("lock_widget." + name().toLowerCase(Locale.ROOT));
    }
}
