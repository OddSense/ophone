package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/** The photos in order: by day, month and year, and in albums. It's only sorted again after something has changed. */
final class Shelf {
    /** The lists are newest first. */
    record Album(String id, String title, Canvas.Mark mark, List<Path> photos, boolean own) {
        /** What's on it, or nothing while it's empty. */
        @Nullable Path cover() {
            return photos.isEmpty() ? null : photos.getFirst();
        }
    }

    record Group(String title, String more, List<Path> photos) {
    }

    static final String BIN = "bin", SHOTS = "shots";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMMM d", Locale.ENGLISH), DATE = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH), WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH),
        MONTH = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH), SHORT = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH), SHORT_DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH),
        WORDS = DateTimeFormatter.ofPattern("EEEE MMMM d yyyy", Locale.ENGLISH);

    private final Photos photos;
    private int seen = -1;
    private LocalDate today = LocalDate.MIN;
    private List<Album> albums = List.of(), kinds = List.of(), others = List.of();
    private List<Group> days = List.of(), months = List.of(), years = List.of();

    Shelf(Photos photos) {
        this.photos = photos;
    }

    private Shelf sorted() {
        LocalDate now = LocalDate.now();
        if (seen == photos.changes && today.equals(now)) return this;
        seen = photos.changes;
        today = now;
        List<Path> all = photos.all();
        Facts facts = photos.facts;
        List<Album> own = new ArrayList<>(), kind = new ArrayList<>(), rest = new ArrayList<>();
        own.add(new Album("recents", Canvas.say("recents"), Canvas.Mark.CLOCK, all, false));
        own.add(album("favorites", Canvas.Mark.HEART_OUT, photo -> facts.of(photo).loved));
        for (String name : facts.albums()) own.add(new Album("own/" + name, name, Canvas.Mark.ALBUMS, all.stream().filter(photo -> facts.of(photo).albums.contains(name)).toList(), true));
        kind.add(album("videos", Canvas.Mark.VIDEO, Photos::video));
        kind.add(album("selfies", Canvas.Mark.PERSON_CIRCLE, photo -> facts.of(photo).selfie));
        // Nobody has to know about these before there's one.
        for (Album one : List.of(album("live_photos", Canvas.Mark.LIVE, photo -> facts.of(photo).live != null && facts.of(photo).live != Motion.OFF), album("portraits", Canvas.Mark.CUBE, photo -> facts.of(photo).portrait != null), album("panoramas", Canvas.Mark.PANO, photo -> facts.of(photo).around > 0),
            album("lapses", Canvas.Mark.TIMER, photo -> facts.of(photo).lapse), album("slow", Canvas.Mark.SLOW, photo -> facts.of(photo).slow != null))) if (one.cover() != null) kind.add(one);
        kind.add(album("recordings", Canvas.Mark.RECORD, photo -> facts.of(photo).screen));
        if (!photos.screenshots().isEmpty()) kind.add(new Album(SHOTS, Canvas.say("screenshots"), Canvas.Mark.GAME, photos.screenshots(), false));
        rest.add(album("imported", Canvas.Mark.DOWNLOAD, photo -> facts.of(photo).imported));
        rest.add(new Album(BIN, Canvas.say("recently_deleted"), Canvas.Mark.TRASH, photos.deleted(), false));
        albums = List.copyOf(own);
        kinds = List.copyOf(kind);
        others = List.copyOf(rest);

        Map<LocalDate, List<Path>> byDay = new LinkedHashMap<>();
        Map<YearMonth, List<Path>> byMonth = new LinkedHashMap<>();
        Map<Integer, List<Path>> byYear = new LinkedHashMap<>();
        for (Path photo : all) {
            LocalDate day = photos.when(photo).toLocalDate();
            byDay.computeIfAbsent(day, one -> new ArrayList<>()).add(photo);
            byMonth.computeIfAbsent(YearMonth.from(day), one -> new ArrayList<>()).add(photo);
            byYear.computeIfAbsent(day.getYear(), one -> new ArrayList<>()).add(photo);
        }
        days = byDay.entrySet().stream().map(one -> new Group(day(one.getKey()), places(one.getValue()), one.getValue())).toList();
        months = byMonth.entrySet().stream().map(one -> new Group(one.getKey().format(MONTH), String.valueOf(one.getKey().getYear()), one.getValue())).toList();
        years = byYear.entrySet().stream().map(one -> new Group(String.valueOf(one.getKey()), count(one.getValue()), one.getValue())).toList();
        return this;
    }

    private Album album(String id, Canvas.Mark mark, Predicate<Path> in) {
        return new Album(id, Canvas.say(id), mark, photos.all().stream().filter(in).toList(), false);
    }

    /** The own ones, after the two that are always there. */
    List<Album> albums() {
        return sorted().albums;
    }

    List<Album> kinds() {
        return sorted().kinds;
    }

    List<Album> others() {
        return sorted().others;
    }

    /** What an album has in it now, or null when it's gone. */
    @Nullable Album find(String id) {
        sorted();
        for (List<Album> some : List.of(albums, kinds, others)) for (Album one : some) if (one.id.equals(id)) return one;
        return null;
    }

    List<Group> days() {
        return sorted().days;
    }

    List<Group> months() {
        return sorted().months;
    }

    List<Group> years() {
        return sorted().years;
    }

    // ---------------------------------------------------------------- words

    String day(LocalDate day) {
        LocalDate now = LocalDate.now();
        if (day.equals(now)) return Canvas.say("today");
        if (day.equals(now.minusDays(1))) return Canvas.say("yesterday");
        if (day.isAfter(now.minusDays(7)) && day.isBefore(now)) return day.format(WEEKDAY);
        return day.format(day.getYear() == now.getYear() ? DAY : DATE);
    }

    String day(Path photo) {
        return day(photos.when(photo).toLocalDate());
    }

    static String date(LocalDate day) {
        return day.format(day.getYear() == LocalDate.now().getYear() ? SHORT : SHORT_DATE);
    }

    /** From when to when some of them are, as in "Dec 20 to Dec 27". */
    String span(Path first, Path last) {
        LocalDate from = photos.when(first).toLocalDate(), to = photos.when(last).toLocalDate();
        return from.equals(to) ? date(from) : Canvas.say("from_to", date(from), date(to));
    }

    /** The places most of them were taken at. */
    private String places(List<Path> some) {
        Map<String, Integer> count = new LinkedHashMap<>();
        for (Path photo : some) {
            String place = photos.facts.of(photo).place();
            if (!place.isEmpty()) count.merge(place, 1, Integer::sum);
        }
        return count.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElseGet(() -> count(some));
    }

    static String count(List<Path> some) {
        int videos = 0;
        for (Path one : some) if (Photos.video(one)) videos++;
        int stills = some.size() - videos;
        String moving = Canvas.say(videos == 1 ? "one_video" : "some_videos", videos), still = Canvas.say(stills == 1 ? "one_photo" : "some_photos", stills);
        return videos == 0 ? still : stills == 0 ? moving : still + ", " + moving;
    }

    // ---------------------------------------------------------------- looking for something

    /** Every word has to be about it: where and when it was, who's on it, or what it is. */
    List<Path> find(String[] words) {
        return photos.all().stream().filter(photo -> {
            Facts.Fact fact = photos.facts.of(photo);
            String about = (photos.when(photo).format(WORDS) + " " + day(photo) + (Photos.video(photo) ? " videos" : " photos") + (fact.selfie ? " selfies" : "") + (fact.screen ? " screen recordings" : "")
                + (fact.portrait != null ? " portraits" : "") + (fact.around > 0 ? " panoramas" : "") + (fact.live != null && fact.live != Motion.OFF ? " live photos" : "") + (fact.lapse ? " time-lapses" : "") + (fact.slow != null ? " slo-mo slow motion" : "")
                + (fact.imported ? " imported" : "") + (fact.loved ? " favorites" : "")).toLowerCase(Locale.ROOT);
            for (String word : words) if (!about.contains(word) && !fact.has(word)) return false;
            return true;
        }).toList();
    }

    /** Everywhere somebody has taken one, with how many there are, and the same for who's on them. */
    Map<String, List<Path>> known(boolean players) {
        Map<String, List<Path>> found = new LinkedHashMap<>();
        for (Path photo : photos.all()) {
            Facts.Fact fact = photos.facts.of(photo);
            for (String one : players ? fact.with : List.of(fact.place())) if (!one.isEmpty()) found.computeIfAbsent(one, name -> new ArrayList<>()).add(photo);
        }
        return found;
    }
}
