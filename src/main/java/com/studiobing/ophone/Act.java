package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/** What the Action button on the phone's side can do, each with the color that the button shines in and its picture. */
enum Act {
    SILENT(Canvas.Mark.BELL_OFF, 0xFFF0914A, 0xFFFFFFC8), FOCUS(Canvas.Mark.MOON, 0xFF7268F2, 0xFFE9E6FF), CAMERA(Canvas.Mark.CAMERA, 0xFFA9B2C0, 0xFFFFFFFF), FLASHLIGHT(Canvas.Mark.FLASHLIGHT, 0xFF3E8EF7, 0xFFE4F2FF),
    MEMO(Canvas.Mark.WAVEFORM, 0xFFF2574B, 0xFFFFE9E0), RECOGNIZE(Canvas.Mark.HEARD, 0xFF1FA5F2, 0xFFE2F7FF), LOOK(Canvas.Mark.ASK, 0xFFC25FE8, 0xFFFCE8FF), PIN(Canvas.Mark.PIN, 0xFF3FC76A, 0xFFE8FFEA),
    CONTROL(Canvas.Mark.OPTIONS, 0xFF2FB8AE, 0xFFE2FFFB), APP(Canvas.Mark.APPS, 0xFF5B7BF5, 0xFFE9EEFF), NONE(Canvas.Mark.CROSS, 0xFF3C3A39, 0xFF9C9996);

    /** What the camera can start with, by the names it knows them by. */
    static final List<String> CAMERAS = List.of("photo", "selfie", "video", "portrait", "slow", "lapse", "pano");
    final Canvas.Mark mark;
    /** What the button shines in, and the picture on it. */
    final int color, ink;

    Act(Canvas.Mark mark, int color, int ink) {
        this.mark = mark;
        this.color = color;
        this.ink = ink;
    }

    String title() {
        return Canvas.say("act." + name().toLowerCase(Locale.ROOT));
    }

    String about() {
        return Canvas.say("act." + name().toLowerCase(Locale.ROOT) + ".about");
    }

    /** What was chosen for the ones where there's something to choose, or null. */
    @Nullable String choice(Look look) {
        return switch (this) {
            case CAMERA -> Canvas.say("act.camera." + look.actCamera);
            case CONTROL -> look.actControl.title();
            case APP -> look.actApp.title();
            default -> null;
        };
    }

    void run(Phone phone) {
        Look look = phone.look();
        switch (this) {
            case SILENT -> phone.mute();
            case FOCUS -> {
                boolean on = !phone.settings.quiet();
                phone.settings.quiet(on);
                phone.island.tell(Canvas.Mark.MOON, on ? 0xFF9A93FF : Canvas.WHITE, Canvas.say(on ? "on" : "off"));
            }
            case CAMERA -> phone.open(App.CAMERA, look.actCamera);
            case FLASHLIGHT -> phone.flashlight(!look.flashlight);
            case MEMO -> phone.open(App.MEMOS, "new");
            case RECOGNIZE -> phone.shazam.toggle();
            case LOOK -> phone.open(App.CAMERA, "siri");
            case PIN -> pin(phone);
            case CONTROL -> look.actControl.press(phone);
            case APP -> phone.open(look.actApp);
            case NONE -> {
            }
        }
        phone.settings.changed();
    }

    /** Keeps where the player is on the map. */
    private void pin(Phone phone) {
        var player = MinecraftClient.getInstance().player;
        String world = MapsPage.world();
        if (player == null || world == null) return;
        phone.places.add(new Places.Place(Canvas.say("act.pin.name"), world, player.getBlockX(), player.getBlockZ(), player.getBlockY()));
        phone.island.tell(mark, color, Canvas.say("act.pin.done"));
    }
}
