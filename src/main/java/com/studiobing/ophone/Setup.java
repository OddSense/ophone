package com.studiobing.ophone;

import com.google.gson.annotations.SerializedName;
import org.jspecify.annotations.Nullable;

/**
 * What a new phone asks before it can be used, in the order a real one does. Only somebody who has never had one sees it: {@link Settings} decides that once,
 * when it looks for what was there before. Whoever puts the phone away in the middle goes on at the same place, also after the game was closed.
 */
final class Setup {
    enum Step {
        HELLO, LOOK, MODEL, WALLPAPER,
        /** There was a page before this one and one before the tour, and whoever was there goes on with what came next. */
        @SerializedName(value = "MESSAGES", alternate = "CONTACT")
        MESSAGES,
        SIRI, VOICE,
        @SerializedName(value = "TOUR", alternate = "ACTION")
        TOUR,
        /** What to do without buttons. Each of these has to be tried once, or skipped. */
        GO_HOME, SWITCH, CONTROLS, NOTICES, WELCOME;

        boolean lesson() {
            return this == GO_HOME || this == SWITCH || this == CONTROLS || this == NOTICES;
        }

        /** All of the glass is a wallpaper with something written on it. */
        boolean cover() {
            return this == HELLO || this == WELCOME;
        }
    }

    private final Phone phone;
    final SetupView view;
    /** Only in the game, so a phone for a test can be used right away. */
    private boolean introduces;
    /** Whether somebody wanted it again, who can also change their mind about that. */
    private boolean again;

    Setup(Phone phone) {
        this.phone = phone;
        view = new SetupView(phone, this);
    }

    /** From now on a new phone really asks. */
    void introduce() {
        introduces = true;
        // Everything else the phone keeps comes right after this, and by the next time that would look like somebody has had it for long.
        if (step() != null) phone.settings.setup(step());
    }

    /** Whether nothing else on the phone can be used yet. */
    boolean on() {
        return introduces && step() != null;
    }

    @Nullable Step step() {
        return phone.settings.setup();
    }

    void go(Step to) {
        phone.settings.setup(to);
    }

    /** From the settings. Everything stays as it is until something else is chosen. */
    void again() {
        phone.begin(false);
        introduces = again = true;
        go(Step.HELLO);
        view.start();
    }

    /** Leads to the home screen. */
    void done() {
        again = false;
        phone.settings.setup(null);
        phone.settings.keep();
        view.forget();
        phone.begin(true);
    }

    /** Before the first page there's only a way out for those who know what the phone is like without it. */
    boolean leaves() {
        if (again) done();
        return again;
    }

    Step next(Step from) {
        return beside(from, 1);
    }

    Step last(Step from) {
        return beside(from, -1);
    }

    /** Leaves out what this phone doesn't have. */
    private Step beside(Step from, int way) {
        Step[] all = Step.values();
        int at = from.ordinal();
        do at = Within.of(at + way, 0, all.length - 1); while (!fits(all[at]));
        return all[at];
    }

    private boolean fits(Step what) {
        return switch (what) {
            case VOICE -> phone.look().siri && phone.siri.kore.offers();
            default -> true;
        };
    }
}
