package com.studiobing.ophone;

/** The small things below the clock on the lock screen. */
enum LockWidget {
    WEATHER, BATTERY, STEPS, RINGS, CALENDAR, COMPASS, HEIGHT, DAYS;

    /** That many fit next to each other. */
    static final int MOST = 4;

    String title() {
        return Canvas.say("lock_widget." + name().toLowerCase(java.util.Locale.ROOT));
    }
}
