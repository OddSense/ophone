package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.Locale;

/** Everything that can be put into the controls, and most of it also onto the lock screen. */
enum Control {
    CONNECTIONS(Canvas.Mark.WIFI, 2, 2), MUSIC(Canvas.Mark.NOTE, 2, 2), BRIGHTNESS(Canvas.Mark.SUN, 1, 2), VOLUME(Canvas.Mark.SOUND, 1, 2), FOCUS(Canvas.Mark.MOON, 2, 1),
    ROTATION(Canvas.Mark.ROTATION, 1, 1), SILENT(Canvas.Mark.BELL_OFF, 1, 1), LOW_POWER(Canvas.Mark.LOW_POWER, 1, 1), FLASHLIGHT(Canvas.Mark.FLASHLIGHT, 1, 1), DARK_MODE(Canvas.Mark.DARK_MODE, 1, 1),
    AIRPLANE(Canvas.Mark.AIRPLANE, 1, 1), WIFI(Canvas.Mark.WIFI, 1, 1), CELLULAR(Canvas.Mark.CELLULAR, 1, 1), BLUETOOTH(Canvas.Mark.BLUETOOTH, 1, 1),
    TIMER(Canvas.Mark.TIMER, 1, 1), STOPWATCH(Canvas.Mark.STOPWATCH, 1, 1), ALARM(Canvas.Mark.ALARM, 1, 1), CALCULATOR(Canvas.Mark.CALCULATOR, 1, 1), CAMERA(Canvas.Mark.CAMERA, 1, 1),
    SELFIE(Canvas.Mark.PERSON_CIRCLE, 1, 1), VIDEO(Canvas.Mark.VIDEO, 1, 1), RECORD(Canvas.Mark.RECORD, 1, 1), MEMO(Canvas.Mark.WAVEFORM, 1, 1), NOTE(Canvas.Mark.WRITE, 1, 1), MAPS(Canvas.Mark.PIN, 1, 1),
    COMPASS(Canvas.Mark.COMPASS, 1, 1), WEATHER(Canvas.Mark.CLOUD, 1, 1), CALENDAR(Canvas.Mark.CALENDAR, 1, 1), FITNESS(Canvas.Mark.FLAME, 1, 1), MESSAGE(Canvas.Mark.CHAT, 1, 1), SIRI(Canvas.Mark.SIRI, 1, 1),
    MIRRORING(Canvas.Mark.COPY, 1, 1);

    final Canvas.Mark mark;
    /** How large it is at first. */
    final int wide, high;

    Control(Canvas.Mark mark, int wide, int high) {
        this.mark = mark;
        this.wide = wide;
        this.high = high;
    }

    String title() {
        return Canvas.say("control." + name().toLowerCase(Locale.ROOT));
    }

    /** What it can be resized to. */
    int[][] sizes() {
        return switch (this) {
            case CONNECTIONS -> new int[][]{{2, 2}};
            case MUSIC -> new int[][]{{2, 2}, {4, 2}};
            case BRIGHTNESS, VOLUME -> new int[][]{{1, 2}};
            default -> new int[][]{{1, 1}, {2, 1}};
        };
    }

    /** Whether it's also something for the lock screen. */
    boolean key() {
        return switch (this) {
            case CONNECTIONS, MUSIC, BRIGHTNESS, VOLUME -> false;
            default -> true;
        };
    }

    /** What's on, or null for the ones that only open something. */
    @Nullable Boolean on(Phone phone) {
        Look look = phone.look();
        return switch (this) {
            case FOCUS -> phone.settings.quiet();
            case ROTATION -> look.upright;
            case SILENT -> phone.settings.muted();
            case LOW_POWER -> look.saver;
            case FLASHLIGHT -> look.flashlight;
            case DARK_MODE -> look.dark;
            case AIRPLANE -> look.airplane;
            case WIFI -> look.wifi && !look.airplane;
            case CELLULAR -> look.cellular && !look.airplane;
            case BLUETOOTH -> look.bluetooth;
            case RECORD -> phone.films.records();
            default -> null;
        };
    }

    /** The color of its symbol while it's on. */
    int color() {
        return switch (this) {
            case FOCUS -> 0xFF5E5CE6;
            case ROTATION, SILENT, RECORD -> 0xFFFF453A;
            case LOW_POWER -> 0xFFE6B800;
            case FLASHLIGHT, WIFI, BLUETOOTH -> 0xFF0A84FF;
            case AIRPLANE -> 0xFFFF9500;
            case CELLULAR -> 0xFF30C050;
            default -> 0xFF1C1C1E;
        };
    }

    void press(Phone phone) {
        Look look = phone.look();
        switch (this) {
            case FOCUS -> phone.settings.quiet(!phone.settings.quiet());
            case ROTATION -> look.upright = !look.upright;
            case SILENT -> phone.settings.muted(!phone.settings.muted());
            case LOW_POWER -> look.saver = !look.saver;
            case FLASHLIGHT -> phone.flashlight(!look.flashlight);
            case DARK_MODE -> phone.dark(!look.dark);
            case AIRPLANE -> look.airplane = !look.airplane;
            case WIFI -> look.wifi = !look.wifi;
            case CELLULAR -> look.cellular = !look.cellular;
            case BLUETOOTH -> look.bluetooth = !look.bluetooth;
            case RECORD -> phone.films.toggle();
            case TIMER, STOPWATCH, ALARM -> phone.open(App.CLOCK, name().toLowerCase(Locale.ROOT));
            case CALCULATOR -> phone.open(App.CALCULATOR);
            case CAMERA, VIDEO, SELFIE -> phone.open(App.CAMERA, name().toLowerCase(Locale.ROOT));
            case MEMO -> phone.open(App.MEMOS, "new");
            case NOTE -> phone.open(App.NOTES, "new");
            case MAPS -> phone.open(App.MAPS);
            case COMPASS -> phone.open(App.COMPASS);
            case WEATHER -> phone.open(App.WEATHER);
            case CALENDAR -> phone.open(App.CALENDAR);
            case FITNESS -> phone.open(App.FITNESS);
            case MESSAGE -> phone.open(App.MESSAGES);
            case SIRI -> phone.siri();
            // There's never a television around.
            case MIRRORING -> phone.island.tell(Canvas.Mark.COPY, Canvas.WHITE, Canvas.say("no_devices"));
            default -> {
            }
        }
        phone.settings.changed();
    }
}
