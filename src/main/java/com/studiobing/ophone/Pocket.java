package com.studiobing.ophone;

import com.studiobing.ophone.pocket.Second;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Path;

/** Looks after the game on the phone: it stands still while nobody looks at it, and ends after a while, as it takes a lot of memory. */
final class Pocket {
    /** Milliseconds it waits for somebody to come back. */
    private static final long WAITS = 10 * 60_000;
    final Second game;
    private final Phone phone;
    private boolean there;
    private long left;
    private float loud = -1;
    private Second.State was = Second.State.OFF;

    /** @param folder for the game itself, which isn't in any profile */
    Pocket(Phone phone, Path home, Path folder) {
        this(phone, new Second(home, folder));
    }

    Pocket(Phone phone, Second game) {
        this.phone = phone;
        this.game = game;
    }

    /** Whether somebody plays it right now, with nothing else on top of it. At the side there's no mouse for it. */
    boolean seen() {
        return phone.page() instanceof PocketPage && phone.up() && !phone.locked() && !phone.battery.dead() && phone.shade.over == Shade.Over.NONE && !phone.asked() && !phone.siri.covers() && !phone.shade.cards()
            && !(game.now().plays() && left());
    }

    /** Whether the player is in another window. Like the game itself, it only stops then if that's wanted. */
    private static boolean left() {
        MinecraftClient client = MinecraftClient.getInstance();
        return !client.isWindowFocused() && client.options.pauseOnLostFocus;
    }

    void tick() {
        Second.State now = game.state();
        if (now != was) {
            // A new one knows nothing yet.
            if (now == Second.State.ON) {
                there = true;
                loud = -1;
            }
            // Somebody has left it with its own button.
            if (now == Second.State.OFF && was == Second.State.ON && phone.page() instanceof PocketPage) phone.home();
            was = now;
        }
        if (now != Second.State.ON) return;
        boolean seen = seen();
        if (seen != there) {
            there = seen;
            left = System.currentTimeMillis();
            game.there(seen);
        }
        if (!seen && System.currentTimeMillis() - left > WAITS) {
            close();
            return;
        }
        float volume = phone.settings.loudness() * net.minecraft.client.MinecraftClient.getInstance().options.getSoundVolume(net.minecraft.sound.SoundCategory.MASTER) * (phone.calls.state() == Calls.State.TALKING || phone.siri.talks() ? 0.2F : 1);
        if (Math.abs(volume - loud) > 0.001F) game.volume(loud = volume);
    }

    /** The app is gone. Only its worlds stay. */
    void remove() {
        was = Second.State.OFF;
        game.remove();
    }

    /** It saves its world by itself. */
    void close() {
        was = Second.State.OFF;
        game.close();
    }
}
