package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** What a message can do when it comes in, the same ones as on an iPhone: with its own bubble, or on all of the glass. */
enum Effect {
    SLAM(900), LOUD(1700), GENTLE(2600), INK(0),
    ECHO(3600), SPOTLIGHT(3600), BALLOONS(5200), CONFETTI(4600), LOVE(4200), LASERS(4200), FIREWORKS(5200), CELEBRATION(4200);

    /** How long it takes, in milliseconds. The ink stays. */
    final int length;

    Effect(int length) {
        this.length = length;
    }

    /** Whether it's on all of the glass. */
    boolean screen() {
        return ordinal() >= ECHO.ordinal();
    }

    static List<Effect> all(boolean screen) {
        return Arrays.stream(values()).filter(one -> one.screen() == screen).toList();
    }

    String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    String title() {
        return Canvas.say("effect." + id());
    }

    static @Nullable Effect of(@Nullable String id) {
        for (Effect one : values()) if (one.id().equals(id)) return one;
        return null;
    }

    private static final Pattern BIRTHDAY = Pattern.compile("\\bhappy (birthday|bday|b-day)\\b"), CONGRATS = Pattern.compile("\\b(congratulations|congrats)\\b"), YEAR = Pattern.compile("\\bhappy new year\\b"),
        PEW = Pattern.compile("\\bpew pew\\b");

    /** Some words have one of their own. */
    static @Nullable Effect said(String text) {
        if (text.length() > 200) return null;
        String low = text.toLowerCase(Locale.ROOT);
        return BIRTHDAY.matcher(low).find() ? BALLOONS : CONGRATS.matcher(low).find() ? CONFETTI : YEAR.matcher(low).find() ? FIREWORKS : PEW.matcher(low).find() ? LASERS : null;
    }
}
