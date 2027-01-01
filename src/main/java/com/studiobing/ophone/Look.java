package com.studiobing.ophone;

import com.google.gson.annotations.SerializedName;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Everything about the phone that's a matter of taste, and what its switches are set to. Whoever changes something tells the settings to save it. */
final class Look {
    /** What app icons look like on the home screen. */
    enum Icons {
        DEFAULT, DARK, CLEAR, TINTED;

        String title() {
            return Canvas.say("icons." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** What there was before every color was for every model, see {@link Finish}. Older phones are still told one of these. */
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
    /** Which iPhone it is, in which color, and whether it's open if it's one that opens. */
    Handset handset = Handset.PRO_16;
    @Nullable Finish shade;
    boolean opened;
    /** How that was kept before: as one of the model's own colors, or -1 for a plain one. */
    private @Nullable Body body;
    private int finish = -1;
    /** From 0 to 1. */
    float brightness = 1;
    /** The wallpaper is soft behind the apps, and only sharp on the lock screen. */
    boolean blur;

    // ---------------------------------------------------------------- the lock screen

    Dial dial = new Dial();
    /** How that was kept before. */
    private @Nullable Integer font, color;
    /** Below the clock. */
    List<LockWidget> widgets = new ArrayList<>(List.of(LockWidget.WEATHER, LockWidget.BATTERY));
    Control left = Control.FLASHLIGHT, right = Control.CAMERA;
    /** Whether there's none in one of these places. */
    boolean noLeft, noRight;
    LockLine line = LockLine.DATE;
    /** Whether the wallpaper moves behind the clock. */
    boolean deep;
    /** All of the player's lock screens, and which of them is in use. That one's place in the list is only brought up to date by {@link Posters}. */
    List<Poster> posters = new ArrayList<>();
    int poster;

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
            Tile.of(Control.FOCUS), Tile.of(Control.FLASHLIGHT), Tile.of(Control.TIMER), Tile.of(Control.CALCULATOR),
            Tile.of(Control.CAMERA), Tile.of(Control.RECORD), Tile.of(Control.DARK_MODE), Tile.of(Control.NOTE)));
    }

    // ---------------------------------------------------------------- switches

    boolean airplane, wifi = true, cellular = true, bluetooth = true, airdrop = true;
    /** Whether both mouse buttons at once take a picture of the screen. */
    boolean snaps = true;
    /** Where the phone is while it's at the side, from its usual place toward the middle and down, in heights of the window, and how large. */
    float sideX, sideY, sideSize = 1;
    static final float SMALLEST = 0.5F, LARGEST = 1.4F;
    /** Wide videos don't turn the phone. */
    boolean upright;
    boolean flashlight;
    /** How strong and how wide its light is, from 0 to 1. */
    float lightPower = 0.75F, lightWidth = 0.6F;
    /** Whether it's only on for the camera. */
    transient boolean lamp;

    /** What the button on its side does, and what was chosen for the ones where there's something to choose. */
    Act act = Act.SILENT;
    String actCamera = "photo";
    Control actControl = Control.DARK_MODE;
    App actApp = App.MAPS;

    // ---------------------------------------------------------------- the battery

    /** Whether the number is on it. */
    boolean percent = true;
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
    /** Whether the camera can take Live Photos, whether it does right now, and whether it stays that way instead of being on again the next time. */
    boolean live = true, liveOn = true, liveKept;
    /** Whether others see the phone in the player's hand. */
    boolean shown = true;
    /** Whether messages also come from players who are somewhere else, which is off until somebody has been asked, and whether those hear that they were read. */
    boolean anywhere, invited, receipts = true;
    /** Whether what comes in with an effect shows it right away. */
    boolean effects = true;
    /** Whether everybody with a phone can come across this player, and whether they know that, as they aren't in the list before. */
    boolean listed = true, toldListed;
    /** Whether this player knows that others see the picture they have chosen for themselves, as it was only for this phone before. */
    boolean toldPhoto;
    /** Whether players who aren't contacts get through with more than a line in a list. */
    boolean unknownMessages = true, unknownCalls = true;
    /** Whether somebody has said yes to what the first call says, and to what the first one with somebody who isn't a contact does. */
    boolean calls, callsUnknown;
    /** Whether Cubit is on, which it is once somebody has said yes to what it says, and whether it tells what others do there. */
    @SerializedName(value = "cubit", alternate = "ender")
    boolean cubit;
    @SerializedName(value = "cubitNews", alternate = "enderNews")
    boolean cubitNews = true;
    /** Whether the player knows what it means to go live. */
    boolean aired;
    /** Whether what's new shows its words on the lock screen. */
    boolean previews = true;
    /** The emoji that were used last, the newest first, and which skin some of them have, by the one with the lightest. */
    List<String> emoji = new ArrayList<>();
    Map<String, String> skins = new HashMap<>();
    /** What a call and what's new sound like, by the names in {@link Tones}. Nobody has chosen without one. */
    @Nullable String ring, alert;
    /** From when there were only five, which had these names. */
    private int ringtone;
    private static final List<String> BEFORE = List.of("Reflection", "Chimes", "Harp", "Playtime", "Arcade");
    /** Which microphone is used, by its name. Without one it's the one that's chosen in the computer's own settings. */
    @Nullable String microphone;

    // Find My and Emergency SOS
    /** Whether friends may see where this player is, also on which server, and whether others may ask for it. */
    boolean findMe = true, findServer, findAsks = true;
    /** Who's told when the player calls for help, by their accounts. Without anybody it's off. */
    List<String> sosTo = new ArrayList<>();
    /** The same for the servers and worlds that have their own, by the names of their folders, and what all of them are called. */
    Map<String, List<String>> sosPlaces = new HashMap<>();
    Map<String, String> placeNames = new HashMap<>();
    /** Holding the key on the side calls, few hearts do, and whether those without a phone get a private message. */
    boolean sosHold = true, sosLow, sosTexts;
    /** With how many hearts it calls by itself. */
    int sosHearts = 3;
    /** Whether others can call this phone for help. */
    boolean sosAlerts = true;

    // Voice messages and voicemail
    /** Whether the microphone may be used for voice messages, and for voicemail. Whoever says no is asked again the next time. */
    boolean speaksMessages, speaksCalls;
    /** Whether others can leave voicemail, and whether they hear the player's own greeting before that. */
    boolean voicemail = true, greets;

    // The camera
    /** How many pictures a second slow motion wants. */
    int slowRate = 240;

    /** What the Measure app counts in. */
    Scales scales = Scales.BLOCKS;

    // Maps
    /** When it's night on the map, and whether places have their names on it. */
    MapModes.Light mapLight = MapModes.Light.OUTSIDE;
    boolean mapNames = true;

    // Shazam and the island
    /** What the island and the lock screen don't tell about. */
    Set<Goings.Kind> quietGoings = new HashSet<>();

    // The voice of Siri
    /** Whether Siri talks with its new voice, and whether somebody was asked about it yet. */
    boolean kore, meetsKore;

    Finish finish() {
        return shade == null ? Finish.TITANIUM : shade;
    }

    Handset.Size size() {
        return handset.size(opened);
    }

    Handset.Front front() {
        return handset.front(opened);
    }

    /** The file can be from another version or changed by hand. */
    Look mended() {
        if (icons == null) icons = Icons.DEFAULT;
        if (handset == null) handset = Handset.PRO_16;
        if (shade == null) shade = finish >= 0 && finish < handset.sold.length ? handset.sold[finish] : body == null ? Finish.TITANIUM : Finish.values()[body.ordinal()];
        body = null;
        finish = -1;
        opened &= handset.folds();
        if (line == null) line = LockLine.DATE;
        posters = posters == null ? new ArrayList<>() : new ArrayList<>(posters.stream().filter(Objects::nonNull).map(Poster::mended).limit(Posters.MOST).toList());
        poster = Within.of(poster, 0, Math.max(0, posters.size() - 1));
        if (left == null || !left.key()) left = Control.FLASHLIGHT;
        if (right == null || !right.key()) right = Control.CAMERA;
        if (act == null) act = Act.SILENT;
        if (scales == null) scales = Scales.BLOCKS;
        if (actCamera == null || !Act.CAMERAS.contains(actCamera)) actCamera = "photo";
        if (actControl == null || !actControl.key()) actControl = Control.DARK_MODE;
        if (actApp == null) actApp = App.MAPS;
        if (mapLight == null) mapLight = MapModes.Light.OUTSIDE;
        emoji = emoji == null ? new ArrayList<>() : new ArrayList<>(emoji.stream().filter(Objects::nonNull).toList());
        if (skins == null) skins = new HashMap<>();
        sosTo = sosTo == null ? new ArrayList<>() : new ArrayList<>(sosTo.stream().filter(Objects::nonNull).distinct().toList());
        sosPlaces = sosPlaces == null ? new HashMap<>() : new HashMap<>(sosPlaces);
        sosPlaces.values().removeIf(Objects::isNull);
        sosPlaces.replaceAll((place, who) -> new ArrayList<>(who.stream().filter(Objects::nonNull).distinct().toList()));
        placeNames = placeNames == null ? new HashMap<>() : new HashMap<>(placeNames);
        placeNames.values().removeIf(Objects::isNull);
        sosHearts = Within.of(sosHearts, 1, 9);
        quietGoings = quietGoings == null ? new HashSet<>() : new HashSet<>(quietGoings);
        quietGoings.remove(null);
        flashlight = false;
        if (!Float.isFinite(sideX) || !Float.isFinite(sideY)) sideX = sideY = 0;
        sideX = Math.clamp(sideX, -4, 4);
        sideY = Math.clamp(sideY, -2, 2);
        sideSize = Float.isFinite(sideSize) ? Within.of(sideSize, SMALLEST, LARGEST) : 1;
        lightPower = Float.isFinite(lightPower) ? Math.clamp(lightPower, 0, 1) : 0.75F;
        lightWidth = Float.isFinite(lightWidth) ? Math.clamp(lightWidth, 0, 1) : 0.6F;
        if (slowRate != 120) slowRate = 240;
        anywhere &= invited;
        if (ring == null && ringtone > 0 && ringtone < BEFORE.size()) ring = BEFORE.get(ringtone);
        ringtone = 0;
        dial = font != null ? Dial.before(font, color) : dial == null ? new Dial() : dial.mended();
        font = color = null;
        brightness = Float.isFinite(brightness) ? Math.clamp(brightness, 0, 1) : 1;
        charge = Float.isFinite(charge) ? Math.clamp(charge, 0, 100) : 100;
        widgets = widgets == null ? new ArrayList<>() : LockWidget.fitting(widgets);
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
