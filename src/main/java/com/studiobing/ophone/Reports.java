package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.studiobing.ophone.far.Cubit;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What players say doesn't work. A report goes to the phone of whoever makes oPhone, the same closed way as a message, so nobody else can read it. It only has
 * what's on the page before it's sent: the words, the photos, and what the game runs on if that's left on.
 */
final class Reports {
    static final int TITLE = 60, WORDS = 1200, PHOTOS = 3;
    /** The most that are kept, how long all of one may be on its way, how many lines of an error it has, and the most photos that come in before their report. */
    private static final int MOST = 400, LONGEST = 3900, LINES = 9, EARLY = 40;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    static final class Report {
        String id = "", title = "", words = "", facts = "";
        /** The app it's about by its short name, or null for all of the phone. */
        @Nullable String app;
        long time;
        /** Whose it is, or null for one of this player's own. */
        @Nullable UUID player;
        @Nullable String name;
        Far.@Nullable State state;
        boolean seen, fixed;
        List<Media.Shot> shots = new ArrayList<>();

        boolean mine() {
            return player == null;
        }

        @Nullable App app() {
            for (App one : App.values()) if (one.id.equals(app)) return one;
            return null;
        }

        private boolean broken() {
            if (shots == null) shots = new ArrayList<>();
            shots.removeIf(java.util.Objects::isNull);
            return id == null || title == null || words == null || facts == null;
        }
    }

    private final Phone phone;
    private final Path file;
    private final List<Report> all = new ArrayList<>();
    /** Photos can be faster than what they belong to. */
    private final List<Letter> early = new ArrayList<>();
    /** Who gets them. Tests have somebody else. */
    UUID boss = Cubit.ODDSENSE;
    /** What went wrong last since the game was started. */
    private String fell = "";

    Reports(Phone phone, Path file) {
        this.phone = phone;
        this.file = file;
        Report[] read = Kept.read(file, Report[].class);
        if (read != null) for (Report one : read) if (one != null && !one.broken()) all.add(one);
    }

    private void save() {
        Kept.write(file, all);
    }

    // ---------------------------------------------------------------- looking at them

    /** Whether they come to this phone. */
    boolean decides() {
        return phone.chats.far.account().id().equals(boss);
    }

    List<Report> mine() {
        return all.stream().filter(Report::mine).toList();
    }

    /** Whatever still has to be fixed is first. */
    List<Report> others() {
        return all.stream().filter(one -> !one.mine()).sorted(Comparator.comparing(one -> one.fixed)).toList();
    }

    int unread() {
        return (int) all.stream().filter(one -> !one.mine() && !one.seen).count();
    }

    @Nullable Report get(String id) {
        for (Report one : all) if (one.id.equals(id)) return one;
        return null;
    }

    void looked(Report report) {
        phone.notices.remove(App.DEBUGGER, report.id);
        if (report.mine() || report.seen) return;
        report.seen = true;
        save();
    }

    void fixed(Report report) {
        report.fixed = !report.fixed;
        save();
    }

    void delete(Report report) {
        if (!all.remove(report)) return;
        phone.notices.remove(App.DEBUGGER, report.id);
        if (report.mine()) phone.chats.far.forget(report.id);
        for (Media.Shot shot : report.shots) phone.chats.media.delete(shot);
        save();
    }

    /** All of it as words, to paste it somewhere. */
    static String text(Report report) {
        StringBuilder all = new StringBuilder(report.title).append('\n');
        if (report.name != null) all.append("From ").append(report.name).append('\n');
        App app = report.app();
        all.append(app == null ? Canvas.say("debugger.phone") : app.title()).append(", ").append(Canvas.when(report.time)).append("\n\n").append(report.words);
        if (!report.facts.isEmpty()) all.append("\n\n").append(report.facts);
        return all.toString();
    }

    // ---------------------------------------------------------------- what the game runs on

    /** An app had to be closed. */
    void fell(@Nullable App app, Throwable why) {
        StringBuilder text = new StringBuilder(app == null ? "Phone" : app.id).append(" closed: ").append(why);
        StackTraceElement[] path = why.getStackTrace();
        for (int i = 0; i < Math.min(LINES, path.length); i++) text.append("\n at ").append(path[i].getClassName().replaceFirst("^com\\.studiobing\\.ophone\\.", "")).append('.').append(path[i].getMethodName()).append(':').append(path[i].getLineNumber());
        fell = quiet(text.toString());
    }

    /** Folders on a computer often have somebody's real name in them. */
    static String quiet(String text) {
        String home = System.getProperty("user.home", ""), name = System.getProperty("user.name", "");
        if (home.length() > 1) text = text.replace(home, "~").replace(home.replace('\\', '/'), "~");
        return name.length() > 2 ? text.replaceAll("\\b" + java.util.regex.Pattern.quote(name) + "\\b", "~") : text;
    }

    /** What helps to find out why something doesn't work. Nothing in it says who somebody is or where. */
    String facts() {
        StringBuilder text = new StringBuilder();
        text.append("oPhone ").append(version("ophone")).append("\nMinecraft ").append(version("minecraft")).append("\nFabric ").append(version("fabricloader"));
        text.append('\n').append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.version")).append(' ').append(System.getProperty("os.arch"));
        text.append("\nJava ").append(System.getProperty("java.version")).append(", ").append(Runtime.getRuntime().maxMemory() >> 20).append(" MB");
        text.append("\nBrowser ").append(phone.web.ready() ? "yes" : "no").append(", messages ").append(phone.look().anywhere ? "anywhere" : "here");
        text.append('\n').append(phone.look().handset.title).append(phone.look().opened ? ", open" : "");
        if (!fell.isEmpty()) text.append("\n\n").append(fell);
        String mods = mods(FabricLoader.getInstance().getAllMods());
        if (!mods.isEmpty()) text.append("\n\nMods: ").append(mods);
        return text.toString();
    }

    private static String version(String mod) {
        return FabricLoader.getInstance().getModContainer(mod).map(one -> one.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    /** Only the ones that somebody has put there, and not what they bring along. */
    private static String mods(Collection<ModContainer> all) {
        return all.stream().filter(one -> one.getContainingMod().isEmpty() && !one.getMetadata().getType().equals("builtin")).map(one -> one.getMetadata().getId() + " " + one.getMetadata().getVersion().getFriendlyString())
            .sorted().collect(Collectors.joining(", "));
    }

    // ---------------------------------------------------------------- sending one

    void send(String title, String words, @Nullable App app, String facts, List<Path> photos) {
        Report report = new Report();
        report.title = title.strip();
        report.words = words.strip();
        report.app = app == null ? null : app.id;
        report.facts = facts;
        report.time = System.currentTimeMillis();
        String what = pack(report);
        Letter letter = phone.chats.far.report(boss, what);
        report.id = letter.id();
        report.state = Far.State.SENDING;
        report.seen = true;
        all.addFirst(report);
        trim();
        save();
        for (Path photo : photos.subList(0, Math.min(PHOTOS, photos.size()))) phone.chats.media.prepare(photo, ready -> {
            if (ready == null || !all.contains(report)) return;
            Media.Shot shot = ready.shot();
            report.shots.add(shot);
            phone.chats.far.report(boss, report.id, ready.send(), shot.video ? Letter.Parcel.Sort.VIDEO : Letter.Parcel.Sort.PHOTO, shot.wide, shot.high, shot.seconds, ready.look());
            save();
        });
    }

    /** As one line. The list of mods can be endless, so it's the end of the facts that's left out. */
    private static String pack(Report report) {
        for (int room = report.facts.length(); ; room -= 100) {
            JsonObject json = new JsonObject();
            json.addProperty("title", report.title);
            json.addProperty("words", report.words);
            if (report.app != null) json.addProperty("app", report.app);
            if (room > 0) json.addProperty("facts", report.facts.substring(0, room));
            String text = GSON.toJson(json);
            if (text.length() <= LONGEST || room <= 0) return text;
        }
    }

    /** How far one of this player's own is. @return whether it was one */
    boolean state(String id, Far.State state) {
        Report report = get(id);
        if (report == null || !report.mine()) return false;
        if (report.state != null && report.state.ordinal() >= state.ordinal() && report.state != Far.State.LOST && state != Far.State.LOST) return true;
        report.state = state;
        save();
        return true;
    }

    private void trim() {
        while (all.size() > MOST) {
            Report last = all.removeLast();
            for (Media.Shot shot : last.shots) phone.chats.media.delete(shot);
        }
    }

    // ---------------------------------------------------------------- getting one

    /** @param friend whether they're a contact, whose photos can be shown right away */
    void hear(Letter letter, String name, boolean friend) {
        if (!decides()) return;
        phone.chats.far.arrived(letter.from(), List.of(letter.id()));
        if (letter.parcel() != null) {
            Report report = letter.about() == null ? null : get(letter.about());
            if (report != null) picture(report, letter, friend);
            else if (early.size() < EARLY) early.add(letter);
            return;
        }
        if (get(letter.id()) != null) return;
        Report report = new Report();
        try {
            JsonObject json = JsonParser.parseString(letter.text()).getAsJsonObject();
            report.title = words(json, "title", TITLE);
            report.words = words(json, "words", WORDS);
            report.facts = words(json, "facts", LONGEST);
            report.app = json.has("app") ? words(json, "app", 20) : null;
        } catch (RuntimeException e) {
            return;
        }
        if (report.title.isBlank()) return;
        report.id = letter.id();
        report.time = Math.min(letter.time(), System.currentTimeMillis());
        report.player = letter.from();
        report.name = name;
        int at = 0;
        while (at < all.size() && all.get(at).time > report.time) at++;
        all.add(at, report);
        trim();
        for (Letter one : List.copyOf(early)) if (report.id.equals(one.about())) {
            early.remove(one);
            picture(report, one, friend);
        }
        save();
        phone.notices.post(App.DEBUGGER, report.id, name, report.title, () -> phone.open(App.DEBUGGER, report.id));
    }

    private static String words(JsonObject json, String name, int most) {
        String text = json.has(name) ? json.get(name).getAsString().replaceAll("§.?", "").replaceAll("[\\p{Cntrl}&&[^\n]]", "") : "";
        return text.length() <= most ? text : text.substring(0, most);
    }

    private void picture(Report report, Letter letter, boolean friend) {
        Letter.Parcel parcel = letter.parcel();
        if (parcel == null || !letter.from().equals(report.player) || report.shots.size() >= PHOTOS) return;
        Media.Shot shot = new Media.Shot();
        shot.video = parcel.sort() == Letter.Parcel.Sort.VIDEO;
        shot.wide = parcel.wide();
        shot.high = parcel.high();
        shot.seconds = parcel.seconds();
        shot.look = java.util.Base64.getEncoder().encodeToString(parcel.look());
        shot.letter = letter.json();
        shot.hidden = !friend;
        report.shots.add(shot);
        save();
        fetch(shot);
    }

    /** Gets a photo, unless it's from a stranger and nobody has asked for it. */
    void fetch(Media.Shot shot) {
        if (shot.file != null || shot.hidden || shot.letter == null) return;
        shot.gone = false;
        Letter letter = Letter.read(shot.letter);
        if (letter == null) {
            shot.gone = true;
            return;
        }
        Media media = phone.chats.media;
        phone.chats.far.fetch(letter, media.arriving(letter.id()), fine -> {
            if (!fine) {
                shot.gone = true;
                return;
            }
            media.arrived(letter.id(), shot, there -> save());
        });
    }

    /** How much of a photo is here, from 0 to 1, or -1. */
    float part(Media.Shot shot) {
        return shot.letter == null ? -1 : phone.chats.far.part(shot.letter.get("id").getAsString());
    }
}
