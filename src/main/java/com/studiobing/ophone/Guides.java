package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What Maps remembers about this world besides the saved places: home and work, where somebody has looked lately, and the lists that are called guides, of
 * which Favorites is always there. It has a file of its own, so an older phone still finds all of its places in theirs.
 */
final class Guides {
    /** A list of places with a name. */
    static final class Guide {
        String name = "";
        List<Places.Place> places = new ArrayList<>();

        boolean has(Places.Place place) {
            return places.stream().anyMatch(one -> same(one, place));
        }

        void remove(Places.Place place) {
            places.removeIf(one -> same(one, place));
        }
    }

    private static final class Saved {
        Places.@Nullable Place home, work;
        List<Places.Place> recents = new ArrayList<>();
        Guide favorites = new Guide();
        List<Guide> guides = new ArrayList<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int RECENTS = 30;
    private final Phone phone;
    private Saved saved = new Saved();
    private @Nullable Path file;

    Guides(Phone phone) {
        this.phone = phone;
    }

    /** Whether it's the same place, whatever it's called and whether or not both know how high it is. */
    static boolean same(Places.Place one, Places.Place other) {
        return one.x() == other.x() && one.z() == other.z() && one.world().equals(other.world()) && (one.y() == null || other.y() == null || one.y().equals(other.y()));
    }

    // ---------------------------------------------------------------- home and work

    /** The one that was chosen, or else the bed. */
    Places.@Nullable Place home() {
        if (saved.home != null) return saved.home.named(Canvas.say("maps.home"));
        Places.Place bed = phone.reminders.bed();
        return bed == null ? null : bed.named(Canvas.say("maps.home"));
    }

    /** Whether that one was chosen, so it can be taken away again. */
    boolean choseHome() {
        return saved.home != null;
    }

    Places.@Nullable Place work() {
        return saved.work == null ? null : saved.work.named(Canvas.say("maps.work"));
    }

    void home(Places.@Nullable Place place) {
        saved.home = place;
        save();
    }

    void work(Places.@Nullable Place place) {
        saved.work = place;
        save();
    }

    // ---------------------------------------------------------------- recents

    List<Places.Place> recents() {
        return saved.recents;
    }

    /** Somebody has looked it up, opened it, or is on the way there. */
    void seen(Places.Place place) {
        if (!saved.recents.isEmpty() && saved.recents.getFirst().equals(place)) return;
        saved.recents.removeIf(one -> same(one, place));
        saved.recents.addFirst(place);
        while (saved.recents.size() > RECENTS) saved.recents.removeLast();
        save();
    }

    void forget(Places.Place place) {
        saved.recents.removeIf(one -> same(one, place));
        save();
    }

    void clear() {
        saved.recents.clear();
        save();
    }

    // ---------------------------------------------------------------- guides

    Guide favorites() {
        return saved.favorites;
    }

    /** All of them, Favorites first. */
    List<Guide> all() {
        List<Guide> all = new ArrayList<>(saved.guides);
        all.addFirst(saved.favorites);
        return all;
    }

    String title(Guide guide) {
        return guide == saved.favorites ? Canvas.say("favorites") : guide.name;
    }

    Guide create(String name) {
        Guide guide = new Guide();
        guide.name = name.strip();
        saved.guides.add(guide);
        save();
        return guide;
    }

    void rename(Guide guide, String name) {
        guide.name = name.strip();
        save();
    }

    void delete(Guide guide) {
        saved.guides.remove(guide);
        save();
    }

    void add(Guide guide, Places.Place place) {
        if (guide.has(place)) return;
        guide.places.add(place);
        save();
    }

    void remove(Guide guide, Places.Place place) {
        guide.remove(place);
        save();
    }

    /** A saved place has another name now, and so it has everywhere. */
    void renamed(Places.Place place, String name) {
        saved.recents.replaceAll(one -> same(one, place) ? one.named(name) : one);
        for (Guide guide : all()) guide.places.replaceAll(one -> same(one, place) ? one.named(name) : one);
        save();
    }

    // ---------------------------------------------------------------- the file

    void enter(@Nullable Path world) {
        saved = new Saved();
        file = world == null ? null : world.resolve("maps.json");
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            Saved read = GSON.fromJson(Files.readString(file), Saved.class);
            if (read != null) saved = mended(read);
        } catch (IOException | JsonParseException e) {
            OPhone.LOG.warn("oPhone couldn't read what Maps knows", e);
        }
    }

    /** Somebody could have changed the file by hand. */
    private static Saved mended(Saved read) {
        if (!fine(read.home)) read.home = null;
        if (!fine(read.work)) read.work = null;
        read.recents = places(read.recents);
        if (read.favorites == null) read.favorites = new Guide();
        read.guides = read.guides == null ? new ArrayList<>() : new ArrayList<>(read.guides.stream().filter(Objects::nonNull).toList());
        for (Guide guide : read.guides) if (guide.name == null) guide.name = "";
        read.favorites.places = places(read.favorites.places);
        for (Guide guide : read.guides) guide.places = places(guide.places);
        return read;
    }

    private static List<Places.Place> places(@Nullable List<Places.Place> read) {
        return read == null ? new ArrayList<>() : new ArrayList<>(read.stream().filter(Guides::fine).toList());
    }

    private static boolean fine(Places.@Nullable Place place) {
        return place != null && place.name() != null && place.world() != null;
    }

    private void save() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(saved));
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't save what Maps knows", e);
        }
    }
}
