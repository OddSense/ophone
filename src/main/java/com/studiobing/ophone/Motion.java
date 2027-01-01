package com.studiobing.ophone;

import java.util.Locale;

/** What a Live Photo does with what happened around it. */
enum Motion {
    LIVE(Canvas.Mark.LIVE), LOOP(Canvas.Mark.LOOP), BOUNCE(Canvas.Mark.BOUNCE), EXPOSURE(Canvas.Mark.EXPOSURE), OFF(Canvas.Mark.LIVE_OFF);

    final Canvas.Mark mark;

    Motion(Canvas.Mark mark) {
        this.mark = mark;
    }

    String title() {
        return Canvas.say("live." + name().toLowerCase(Locale.ROOT));
    }

    /** What's on the photo, so it's in large letters. */
    String badge() {
        return title().toUpperCase(Locale.ROOT);
    }

    /** Whether it never stops, and nobody has to hold it for that. */
    boolean rolls() {
        return this == LOOP || this == BOUNCE;
    }

    /** Whether there's anything to play. */
    boolean plays() {
        return this == LIVE || rolls();
    }
}
