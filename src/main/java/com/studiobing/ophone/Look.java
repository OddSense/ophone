package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Everything about the phone that's a matter of taste, and what its switches are set to. Whoever changes something tells the settings to save it. */
final class Look {
    /** What app icons look like on the home screen. */
    enum Icons {
        DEFAULT, DARK, CLEAR, TINTED;

        String title() {
            return Canvas.say("icons." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** The metal around the phone. */
    enum Body {
        TITANIUM(0x9A9AA4), BLACK(0x46464C), SILVER(0xDCDCE2), GOLD(0xDCC29A), ORANGE(0xE07A3C), RED(0xC22F3C), PINK(0xECB4C2), PURPLE(0x9583C6), BLUE(0x4F78B4), TEAL(0x5FA6A4), GREEN(0x6E9468);

        final int color;

        Body(int color) {
            this.color = color;
        }

        /** By its number, also from a phone that knows more of them. */
        static Body of(int number) {
            return number >= 0 && number < values().length ? values()[number] : TITANIUM;
        }

        String title() {
            return Canvas.say("body." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** A control in its place, on a grid that's four wide. */
    static final class Tile {
        @Nullable Control what;
        int wide = 1, high = 1;

        static Tile of(Control what, int wide, int high) {
            Tile tile = new Tile();
            tile.what = what;
            tile.wide = wide;
            tile.high = high;
            return tile;
        }

        static Tile of(Control what) {
            return of(what, what.wide, what.high);
        }
    }

    // ---------------------------------------------------------------- how it looks

    boolean dark = true;
    /** Light while the sun's up where the player really is, going by the clock. */
    boolean automatic;
    Icons icons = Icons.DEFAULT;
    int tint = 0xFF5AC8FA;
    /** Larger icons, without names. */
    boolean large;
    Body body = Body.TITANIUM;
    /** From 0 to 1. */
    float brightness = 1;
    /** The wallpaper is soft behind the apps, and only sharp on the lock screen. */
    boolean blur;

    // ---------------------------------------------------------------- the lock screen

    static final int FONTS = 6;
    int font;
    int color = 0xFFFFFFFF;
    /** Below the clock. */
    List<LockWidget> widgets = new ArrayList<>(List.of(LockWidget.WEATHER, LockWidget.BATTERY));
    Control left = Control.FLASHLIGHT, right = Control.CAMERA;

    // ---------------------------------------------------------------- the controls

    List<Tile> controls = usual();

    /** What a new iPhone starts with. */
    static List<Tile> usual() {
        return new ArrayList<>(List.of(Tile.of(Control.CONNECTIONS), Tile.of(Control.MUSIC), Tile.of(Control.ROTATION), Tile.of(Control.MIRRORING), Tile.of(Control.BRIGHTNESS), Tile.of(Control.VOLUME),
            Tile.of(Control.FOCUS), Tile.of(Control.FLASHLIGHT), Tile.of(Control.TIMER), Tile.of(Control.CALCULATOR), Tile.of(Control.CAMERA)));
    }

    /** What oPhone 0.6.0 started with. Whoever still has exactly that never chose it. */
    private static List<Tile> before() {
        return new ArrayList<>(List.of(Tile.of(Control.CONNECTIONS), Tile.of(Control.MUSIC), Tile.of(Control.ROTATION), Tile.of(Control.SILENT), Tile.of(Control.BRIGHTNESS), Tile.of(Control.VOLUME),
            Tile.of(Control.FOCUS), Tile.of(Control.LOW_POWER), Tile.of(Control.FLASHLIGHT), Tile.of(Control.TIMER), Tile.of(Control.CALCULATOR),
            Tile.of(Control.CAMERA), Tile.of(Control.RECORD), Tile.of(Control.DARK_MODE), Tile.of(Control.NOTE)));
    }

    // ---------------------------------------------------------------- switches

    boolean airplane, wifi = true, cellular = true, bluetooth = true, airdrop = true;
    /** Wide videos don't turn the phone. */
    boolean upright;
    boolean flashlight;

    // ---------------------------------------------------------------- the battery

    /** Whether the number is on it. */
    boolean percent = true;
    boolean saver;
    float charge = 100;
    /** When it was last looked at. The phone also charges while the game is closed. */
    long charged;

    // ---------------------------------------------------------------- the rest

    /** Whether it answers to its name, and says its answers out loud. */
    boolean siri = true, speaks = true;
    /** Whether somebody has been asked about the microphone. */
    boolean meetsSiri;
    /** Whether the player's voice is in videos of the camera and in recordings of the screen. Null until somebody has been asked. */
    Boolean voiceInVideos, voiceOnScreen;
    /** Whether others see the phone in the player's hand. */
    boolean shown = true;
    /** Whether messages also come from players who are somewhere else, which is off until somebody has been asked, and whether those hear that they were read. */
    boolean anywhere, invited, receipts = true;
    /** Whether somebody has said yes to what the first call says. */
    boolean calls;
    /** Whether what's new shows its words on the lock screen. */
    boolean previews = true;
    /** The emoji that were used last, the newest first, and which skin some of them have, by the one with the lightest. */
    List<String> emoji = new ArrayList<>();
    Map<String, String> skins = new HashMap<>();
    int ringtone;
    static final int RINGTONES = 5;

    /** The file can be from another version or changed by hand. */
    Look mended() {
        if (icons == null) icons = Icons.DEFAULT;
        if (body == null) body = Body.TITANIUM;
        if (left == null || !left.key()) left = Control.FLASHLIGHT;
        if (right == null || !right.key()) right = Control.CAMERA;
        emoji = emoji == null ? new ArrayList<>() : new ArrayList<>(emoji.stream().filter(Objects::nonNull).toList());
        if (skins == null) skins = new HashMap<>();
        flashlight = false;
        anywhere &= invited;
        ringtone = Math.clamp(ringtone, 0, RINGTONES - 1);
        font = Math.clamp(font, 0, FONTS - 1);
        brightness = Float.isFinite(brightness) ? Math.clamp(brightness, 0, 1) : 1;
        charge = Float.isFinite(charge) ? Math.clamp(charge, 0, 100) : 100;
        widgets = widgets == null ? new ArrayList<>() : new ArrayList<>(widgets.stream().filter(Objects::nonNull).distinct().limit(LockWidget.MOST).toList());
        if (controls == null) controls = usual();
        controls = new ArrayList<>(controls);
        controls.removeIf(tile -> tile == null || tile.what == null);
        if (controls.stream().map(tile -> tile.what).toList().equals(before().stream().map(tile -> tile.what).toList())) controls = usual();
        for (Tile tile : controls) if (Arrays.stream(tile.what.sizes()).noneMatch(size -> size[0] == tile.wide && size[1] == tile.high)) {
            tile.wide = tile.what.wide;
            tile.high = tile.what.high;
        }
        return this;
    }
}
