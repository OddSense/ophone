package com.studiobing.ophone;

import com.studiobing.ophone.update.Release;
import com.studiobing.ophone.update.Restart;
import com.studiobing.ophone.update.Updater;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.function.Predicate;

/** What the phone says about newer versions of itself. A press on it installs one, and until then nothing happens. */
final class SoftwareUpdate {
    private static final String KEY = "update";
    private final Phone phone;
    /** Null where nobody looks for one, like in tests. */
    private @Nullable Updater updater;
    /** Which version there was a message about, so there's one for each and not one for each world. */
    private String told = "";
    private boolean installs;
    /** The game can only be closed from here, not opened again. */
    private boolean closes = !Restart.able();
    /** Gets everything ready for the game to be opened again, and says whether that worked. */
    Predicate<@Nullable Path> ready = Restart::ready;
    /** Closes the game like its own button does, with everything saved. */
    Runnable stop = () -> MinecraftClient.getInstance().scheduleStop();

    SoftwareUpdate(Phone phone) {
        this.phone = phone;
    }

    void start(Updater updater) {
        this.updater = updater;
    }

    Updater.State state() {
        return updater == null ? Updater.State.CURRENT : updater.state();
    }

    @Nullable Release release() {
        return updater == null ? null : updater.release();
    }

    float part() {
        return updater == null ? 0 : updater.part();
    }

    /** The red number. */
    int waiting() {
        return updater != null && updater.waits() ? 1 : 0;
    }

    /** Only in a world, where there's a phone to tell somebody. */
    void tick() {
        if (updater == null) return;
        if (phone.online()) updater.tick();
        Release release = updater.release();
        if (release != null && state() == Updater.State.THERE && !told.equals(release.version())) {
            told = release.version();
            // The press on it is already the yes.
            say("update.there", release, () -> phone.open(App.SETTINGS, "install"));
        }
        if (installs && state() != Updater.State.LOADS) {
            installs = false;
            if (release != null && state() == Updater.State.READY && !phone.updating()) say("update.done", release, () -> phone.open(App.SETTINGS, "update"));
        }
    }

    private void say(String what, Release release, Runnable open) {
        phone.notices.remove(App.SETTINGS, KEY);
        phone.notices.post(App.SETTINGS, KEY, Canvas.say("settings.update"), Canvas.say(what, release.version()), open);
    }

    /** Whoever opens the page wants to know it now. */
    void look() {
        if (updater != null && phone.online()) updater.ask();
    }

    void again() {
        if (updater == null || !phone.online()) return;
        if (updater.release() == null) updater.again();
        else install();
    }

    void install() {
        if (updater == null || !phone.online()) return;
        phone.notices.remove(App.SETTINGS, KEY);
        installs = true;
        updater.install();
    }

    /** What the last button and the question before it are about. */
    String way() {
        return closes ? "close" : "restart";
    }

    void restart() {
        // Without a way back, it only closes when that's what the button said.
        if (!closes && !ready.test(updater == null ? null : updater.old())) {
            closes = true;
            return;
        }
        stop.run();
    }
}
