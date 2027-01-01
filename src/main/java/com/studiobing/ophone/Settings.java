package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** What the phone remembers. The sign-ins themselves are Chrome's and never get in here. */
final class Settings implements Web.Memory {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Saved {
        int volume = 6;
        boolean muted;
        Set<Site> linked = EnumSet.noneOf(Site.class);
        /** The ones to use without an account, so it doesn't ask again. */
        Set<Site> skipped = EnumSet.noneOf(Site.class);
        /** The ones that were answered in the window. */
        Set<Site> answered = EnumSet.noneOf(Site.class);
        boolean quiet;
        /** Discord has to run all the time for its messages, which takes memory. */
        boolean discord = true, voice = true;
        /** The name of a photo. */
        String wallpaper;
        /** Who may use the microphone and who may not. Anybody else has to ask. */
        Map<Site, Boolean> microphone = new EnumMap<>(Site.class);
        /** The same for the camera, which is the one in the game. */
        Map<Site, Boolean> camera = new EnumMap<>(Site.class);
        /** Or Celsius. Nobody has chosen without one. */
        Boolean fahrenheit;
        /** From 0 to 1. Before, there were only ten steps. */
        Float loudness;
        /** Where somebody with a new phone is in setting it up. Nothing for everybody who's done, and for those who had one before there was such a thing. */
        Setup.Step setup;
        Look look = new Look();
    }

    /** One press of the key on the side. */
    static final float STEP = 1 / 16F;
    private static final int LOUDEST = 10;
    private static final Set<String> HOT = Set.of("US", "PR", "LR", "BS", "BZ", "KY", "PW", "FM", "MH");
    private final Path file;
    private Saved saved = new Saved();

    Settings(Path file) {
        this.file = file;
        // What it was called at first.
        Path before = file.resolveSibling("doomphone.json");
        if (fresh(before)) saved.setup = Setup.Step.HELLO;
        try {
            if (Files.isRegularFile(before) && !Files.exists(file)) Files.move(before, file);
            Saved read = Files.isRegularFile(file) ? GSON.fromJson(Files.readString(file), Saved.class) : null;
            if (read != null && read.linked != null && read.skipped != null) saved = read;
            saved.linked.remove(null);
            saved.skipped.remove(null);
            if (saved.answered == null) saved.answered = EnumSet.noneOf(Site.class);
            saved.answered.remove(null);
            if (saved.loudness == null || !Float.isFinite(saved.loudness)) saved.loudness = saved.volume / (float) LOUDEST;
            saved.loudness = Math.clamp(saved.loudness, 0F, 1F);
            saved.look = saved.look == null ? new Look() : saved.look.mended();
            if (saved.microphone == null) saved.microphone = new EnumMap<>(Site.class);
            if (saved.camera == null) saved.camera = new EnumMap<>(Site.class);
            saved.microphone.keySet().remove(null);
            saved.camera.keySet().remove(null);
        } catch (IOException | JsonParseException e) {
            OPhone.LOG.warn("oPhone couldn't read its settings", e);
        }
        if (saved.loudness == null) saved.loudness = saved.volume / (float) LOUDEST;
    }

    /** Whether nothing of a phone is here yet, neither its settings nor anything that it has kept. */
    private boolean fresh(Path before) {
        if (Files.exists(file) || Files.exists(before)) return false;
        if (!Files.exists(folder())) return true;
        try (var all = Files.list(folder())) {
            return all.findAny().isEmpty();
        } catch (IOException e) {
            // Something's there, or there would be nothing to go wrong.
            return false;
        }
    }

    synchronized Setup.@Nullable Step setup() {
        return saved.setup;
    }

    /** @param at where it goes on, or null once all of it is done */
    synchronized void setup(Setup.@Nullable Step at) {
        saved.setup = at;
        save();
    }

    /** For everything else that's the same in every world. */
    Path folder() {
        return file.resolveSibling("ophone");
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(saved));
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't save its settings", e);
        }
    }

    /** From 0 to 1. */
    synchronized float volume() {
        return saved.loudness;
    }

    synchronized boolean muted() {
        return saved.muted;
    }

    /** Comes many times a second while somebody pulls at it, so it's saved a moment later. */
    synchronized void volume(float volume) {
        saved.loudness = Math.clamp(volume, 0F, 1F);
        saved.volume = Math.round(saved.loudness * LOUDEST);
        saved.muted = false;
        unsaved = true;
    }

    /** Only used on the game's own thread. */
    Look look() {
        return saved.look;
    }

    /** Something about the look isn't what it was. */
    synchronized void changed() {
        unsaved = true;
    }

    private boolean unsaved;

    /** Now and then, and when the phone's put away. */
    synchronized void keep() {
        if (!unsaved) return;
        unsaved = false;
        save();
    }

    synchronized void muted(boolean muted) {
        saved.muted = muted;
        save();
    }

    /** From 0 to 1. Ears hear a step at the quiet end as a bigger one, so those are smaller. */
    synchronized float loudness() {
        float part = saved.loudness;
        return saved.muted ? 0 : part * part;
    }

    @Override
    public synchronized boolean linked(Site site) {
        return saved.linked.contains(site.account());
    }

    @Override
    public synchronized void linked(Site site, boolean linked) {
        if (linked ? saved.linked.add(site.account()) : saved.linked.remove(site.account())) save();
    }

    @Override
    public synchronized boolean answered(Site site) {
        return saved.answered.contains(site);
    }

    @Override
    public synchronized void answered(Site site, boolean answered) {
        if (answered ? saved.answered.add(site) : saved.answered.remove(site)) save();
    }

    synchronized boolean skipped(Site site) {
        return saved.skipped.contains(site.account());
    }

    synchronized void skip(Site site) {
        if (saved.skipped.add(site.account())) save();
    }

    /** Nothing makes a sound or comes up by itself. */
    synchronized boolean quiet() {
        return saved.quiet;
    }

    synchronized void quiet(boolean quiet) {
        saved.quiet = quiet;
        save();
    }

    /** Whether a site tells about its messages while it's closed. */
    synchronized boolean alerts(Site site) {
        return site == Site.VOICE ? saved.voice : saved.discord;
    }

    synchronized void alerts(Site site, boolean on) {
        if (site == Site.VOICE) saved.voice = on;
        else saved.discord = on;
        save();
    }

    /** Whether a site may use something, or null if nobody has decided yet. */
    synchronized @Nullable Boolean allowed(Site site, Web.Wish wish) {
        return (wish == Web.Wish.CAMERA ? saved.camera : saved.microphone).get(site);
    }

    synchronized void allow(Site site, Web.Wish wish, boolean may) {
        (wish == Web.Wish.CAMERA ? saved.camera : saved.microphone).put(site, may);
        save();
    }

    /** Where people measure like that, it's on until somebody turns it off. */
    synchronized boolean fahrenheit() {
        return saved.fahrenheit != null ? saved.fahrenheit : HOT.contains(Locale.getDefault().getCountry());
    }

    synchronized void fahrenheit(boolean on) {
        saved.fahrenheit = on;
        save();
    }

    synchronized @Nullable String wallpaper() {
        return saved.wallpaper;
    }

    synchronized void wallpaper(@Nullable String photo) {
        saved.wallpaper = photo;
        save();
    }
}
