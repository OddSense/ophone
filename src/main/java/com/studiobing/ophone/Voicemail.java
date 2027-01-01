package com.studiobing.ophone;

import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * What others have said after nobody has picked up here, and what they hear before that. It comes the same ways as a photo in a message, so whoever leaves
 * one doesn't need this phone to be on: it's kept where letters are until it is. The other side of it is {@link Beep}.
 * <p>
 * Anybody who may call could leave as many as they want, so there's only so much of it from each of them, and less from somebody unknown.
 */
final class Voicemail {
    static final class Mail {
        String id = "", name = "";
        long time;
        /** When it was thrown away, or 0. */
        long deleted;
        Media.Shot shot = new Media.Shot();
    }

    /** One from here that isn't there yet. */
    private static final class Going {
        String name = "";
        boolean far;
        Media.Shot shot = new Media.Shot();
    }

    private static final class Saved {
        List<Mail> mails = new ArrayList<>();
        Map<String, Going> going = new LinkedHashMap<>();
        Media.@Nullable Shot greeting;
    }

    /** What phones say to each other about it is about this. */
    private static final String TOPIC = "voicemail", ASK = "?";
    static final int DAYS = 30, MOST = 200;
    /** How many there can be from one player, altogether and in an hour, and from an unknown one. */
    static final int EACH = 30, SOON = 10, UNKNOWN = 5, UNKNOWN_SOON = 3;
    private static final long HOUR = 60 * 60_000, CALLED = 3 * 60_000, AGAIN = 1_500, FAR_AGAIN = 60_000;

    /** Its files are in a folder of their own, but are looked after like the ones in messages. */
    final Media media;
    private final Phone phone;
    private final Path file;
    private Saved saved;
    /** Who has asked for the greeting, and who has got it from here over the internet, and when. */
    private final Map<String, Long> asked = new HashMap<>(), given = new HashMap<>();
    /** Notifications for when there's a world to show them in. */
    private final List<Runnable> late = new ArrayList<>();
    private boolean fetched;

    Voicemail(Phone phone, Path file, Path folder) {
        this.phone = phone;
        this.file = file;
        media = new Media(phone, folder);
        saved = Kept.read(file, Saved.class);
        if (saved == null) saved = new Saved();
        saved.mails = saved.mails == null ? new ArrayList<>() : new ArrayList<>(saved.mails);
        saved.mails.removeIf(mail -> mail == null || mail.id == null || mail.name == null || broken(mail.shot));
        saved.going = saved.going == null ? new LinkedHashMap<>() : new LinkedHashMap<>(saved.going);
        saved.going.values().removeIf(one -> one == null || one.name == null || broken(one.shot));
        if (saved.greeting != null && (broken(saved.greeting) || saved.greeting.file == null)) saved.greeting = null;
        phone.lines.listen(TOPIC, this::hear);
    }

    /** Only what's in its own folder. */
    private static boolean broken(Media.@Nullable Shot shot) {
        return shot == null || shot.speech == null || shot.file != null && !shot.file.matches("[0-9a-f]{32}\\.wav");
    }

    private void save() {
        // It may change again before it's written.
        var what = new com.google.gson.Gson().toJsonTree(saved);
        Chores.write(file, what);
    }

    // ---------------------------------------------------------------- what there is

    /** The newest one is the first. */
    List<Mail> all() {
        return saved.mails.stream().filter(mail -> mail.deleted == 0).sorted(Comparator.comparingLong(mail -> -mail.time)).toList();
    }

    List<Mail> deleted() {
        return saved.mails.stream().filter(mail -> mail.deleted > 0).sorted(Comparator.comparingLong(mail -> -mail.deleted)).toList();
    }

    /** For how many days it can still be taken back. */
    static int left(Mail mail) {
        return Math.max(0, DAYS - (int) TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - mail.deleted));
    }

    /** Whether anything's said about one from them, or it's only in the list. */
    private boolean tells(String name) {
        return phone.look().unknownCalls || !phone.chats.unknown(name);
    }

    int unheard() {
        return (int) saved.mails.stream().filter(mail -> mail.deleted == 0 && !mail.shot.heard && tells(mail.name)).count();
    }

    Path file(Mail mail) {
        return media.file(mail.shot.file);
    }

    void toggle(Mail mail) {
        if (mail.shot.file == null) {
            fetch(mail);
            return;
        }
        phone.voices.toggle(file(mail), null);
        heard(mail);
    }

    void heard(Mail mail) {
        if (mail.shot.heard) return;
        mail.shot.heard = true;
        phone.notices.remove(App.CALLS, key(mail.name));
        save();
    }

    /** Finds out what's said in it, if this phone can. */
    void understand(Mail mail) {
        if (mail.shot.file == null || mail.shot.said != null) return;
        phone.voices.understand(file(mail), words -> {
            mail.shot.said = words;
            save();
        });
    }

    /** Can be taken back for a while. */
    void delete(Mail mail) {
        if (mail.shot.file != null && phone.voices.has(file(mail))) phone.voices.unload();
        mail.deleted = System.currentTimeMillis();
        mail.shot.heard = true;
        save();
    }

    void recover(Mail mail) {
        mail.deleted = 0;
        save();
    }

    void forget(Mail mail) {
        if (mail.shot.file != null && phone.voices.has(file(mail))) phone.voices.unload();
        saved.mails.remove(mail);
        media.delete(mail.shot);
        save();
    }

    void clear() {
        deleted().forEach(this::forget);
    }

    // ---------------------------------------------------------------- what comes in

    /** Whether there's room for another one from them. The oldest ones that nobody needs go for it. */
    private boolean room(String name) {
        boolean unknown = phone.chats.unknown(name);
        long now = System.currentTimeMillis();
        List<Mail> theirs = saved.mails.stream().filter(mail -> mail.name.equals(name)).toList();
        if (theirs.stream().filter(mail -> now - mail.time < HOUR).count() >= (unknown ? UNKNOWN_SOON : SOON)) return false;
        if (theirs.stream().filter(mail -> mail.deleted == 0).count() >= (unknown ? UNKNOWN : EACH)) return false;
        while (saved.mails.size() >= MOST) {
            Mail oldest = saved.mails.stream().filter(mail -> mail.shot.heard).min(Comparator.comparing((Mail mail) -> mail.deleted == 0).thenComparing(mail -> mail.time)).orElse(null);
            if (oldest == null) return false;
            forget(oldest);
        }
        return true;
    }

    private @Nullable Mail add(String from, String id, long time, Media.Shot shot) {
        if (!phone.look().voicemail || saved.mails.stream().anyMatch(mail -> mail.id.equals(id)) || !room(from)) return null;
        Mail mail = new Mail();
        mail.id = id;
        mail.name = from;
        mail.time = Math.min(time, System.currentTimeMillis());
        mail.shot = shot;
        saved.mails.add(mail);
        save();
        return mail;
    }

    /** Something that came over the server. @return whether it's for here, and isn't a message */
    boolean takes(String from, String id, Media.Shot shot, byte[] what) {
        if (shot.speech == Media.Speech.GREETING) {
            if (phone.beep.wants(from, id)) media.write(media.arriving(id), what, fine -> media.arrived(id, shot, there -> {
                if (there) phone.beep.greets(from, id, shot);
            }));
            return true;
        }
        if (shot.speech != Media.Speech.MAIL) return false;
        Mail mail = add(from, id, System.currentTimeMillis(), shot);
        if (mail != null) media.write(media.arriving(id), what, fine -> media.arrived(id, shot, there -> here(mail)));
        return true;
    }

    /** The same from anywhere, also from while this phone was off. */
    void letter(String from, Letter letter, Media.Speech what) {
        Letter.Parcel parcel = letter.parcel();
        if (parcel.size() > Packed.most(what.longest) + 64 || parcel.seconds() > what.longest + 1) return;
        Media.Shot shot = new Media.Shot();
        shot.speech = what;
        shot.wide = shot.high = 1;
        shot.seconds = parcel.seconds();
        shot.look = java.util.Base64.getEncoder().encodeToString(parcel.look());
        if (what == Media.Speech.GREETING) {
            String id = letter.about();
            if (id != null && phone.beep.wants(from, id)) phone.chats.far.fetch(letter, media.arriving(id), fine -> {
                if (fine) media.arrived(id, shot, there -> {
                    if (there) phone.beep.greets(from, id, shot);
                });
            });
            return;
        }
        shot.letter = letter.json();
        Mail mail = add(from, letter.id(), letter.time(), shot);
        if (mail != null) fetch(mail);
    }

    private void fetch(Mail mail) {
        Media.Shot shot = mail.shot;
        Letter letter = shot.letter == null || shot.file != null ? null : Letter.read(shot.letter);
        if (letter == null) return;
        boolean again = shot.gone;
        shot.gone = false;
        phone.chats.far.fetch(letter, media.arriving(mail.id), fine -> {
            if (fine) media.arrived(mail.id, shot, there -> here(mail));
            else {
                shot.gone = true;
                // It says so in the list, and it's tried again from there.
                if (!again) news(mail);
                save();
            }
        });
    }

    /** All of it is on this phone, or it turned out to be something else. */
    private void here(Mail mail) {
        if (mail.shot.file == null && mail.shot.letter == null) saved.mails.remove(mail);
        else news(mail);
        save();
    }

    private static String key(String name) {
        return TOPIC + " " + name;
    }

    private void news(Mail mail) {
        if (mail.deleted > 0 || mail.shot.heard || !saved.mails.contains(mail) || !tells(mail.name)) return;
        if (phone.used() && !phone.locked() && phone.page() instanceof CallsPage page && page.lists()) return;
        Runnable post = () -> phone.notices.post(App.CALLS, key(mail.name), Contacts.name(mail.name), Canvas.say("voicemail"), () -> phone.open(App.CALLS, TOPIC));
        if (MinecraftClient.getInstance().world != null) post.run();
        else late.add(post);
    }

    // ---------------------------------------------------------------- what goes out

    /** What was said to somebody who hasn't picked up. */
    void send(String to, Voices.Take take) {
        media.speech(take.file(), Media.Speech.MAIL, ready -> {
            if (ready == null) lost(to);
            else go(to, ready.shot());
        });
    }

    private void go(String to, Media.Shot shot) {
        Going one = new Going();
        one.name = to;
        one.shot = shot;
        one.far = phone.chats.speaks(to) == Calls.Way.FAR;
        carry(to, shot, one.far, null, id -> {
            if (id == null) {
                media.delete(shot);
                lost(to);
                return;
            }
            saved.going.put(id, one);
            save();
        });
    }

    /** @param about what the other phone knows it by, for a greeting
     *  @param then gets its number, or null if there's no way */
    private void carry(String to, Media.Shot shot, boolean far, @Nullable String about, java.util.function.Consumer<@Nullable String> then) {
        Path packed = media.packed(shot.file.replaceAll("\\.\\w+$", ""));
        if (far) {
            phone.chats.account(to, found -> then.accept(found == null ? null : phone.chats.far.parcel(found, packed, shot.sort(), 1, 1, shot.seconds, shot.look(), about).id()));
            return;
        }
        String id = about != null ? about : Letter.newId();
        media.bytes(packed, what -> {
            boolean fine = what != null && phone.chats.handoff.reaches(to);
            then.accept(fine ? id : null);
            if (fine) phone.chats.handoff.send(to, id, what, shot, shot.look());
        });
    }

    /** Something from here got there over the server, or didn't. @return whether it was one of these */
    boolean over(String id, boolean fine) {
        Going one = saved.going.remove(id);
        if (one == null) return saved.greeting != null && id.equals(number(saved.greeting));
        save();
        // They've left in the middle of it, and letters still get to them.
        if (!fine && !one.far && phone.chats.speaks(one.name) == Calls.Way.FAR) {
            go(one.name, one.shot);
            return true;
        }
        media.delete(one.shot);
        if (!fine) lost(one.name);
        return true;
    }

    /** The same for one that goes over the internet. */
    boolean state(String id, Far.State state) {
        if (state == Far.State.WAITING || state == Far.State.SENDING) return saved.going.containsKey(id);
        return saved.going.containsKey(id) && over(id, state != Far.State.LOST);
    }

    private void lost(String to) {
        phone.notices.post(App.CALLS, "lost " + to, Contacts.name(to), Canvas.say("voicemail_lost"), () -> phone.open(App.CALLS));
    }

    // ---------------------------------------------------------------- what others hear first

    Media.@Nullable Shot greeting() {
        return saved.greeting;
    }

    private static String number(Media.Shot greeting) {
        return greeting.file.replace(".wav", "");
    }

    /** Takes what was recorded as the new one. */
    void greet(Voices.Take take) {
        media.speech(take.file(), Media.Speech.GREETING, ready -> {
            if (ready == null) return;
            if (saved.greeting != null) media.delete(saved.greeting);
            saved.greeting = ready.shot();
            phone.look().greets = true;
            phone.settings.changed();
            save();
        });
    }

    /** Asks somebody's phone what to say or to play. Somebody who isn't on this server only answers their contacts, and everybody else hears the usual words. */
    void ask(String who) {
        if (phone.chats.speaks(who) == Calls.Way.HERE) {
            phone.lines.tell(who, TOPIC, ASK);
            return;
        }
        UUID account = phone.chats.number(who);
        if (account != null) phone.lines.far(account, TOPIC, ASK);
    }

    private void hear(String from, String text, boolean here) {
        if (!text.equals(ASK)) {
            phone.beep.hear(from, text);
            return;
        }
        long now = System.currentTimeMillis();
        // Only for whoever has just called, and not over and over.
        boolean called = phone.contacts.of(from) != null || phone.calls.with(from) || phone.calls.past().stream().anyMatch(one -> one.name().equals(from) && now - one.time() < CALLED);
        if (!called || now - asked.getOrDefault(from, 0L) < AGAIN) return;
        if (asked.size() > 200) asked.clear();
        asked.put(from, now);
        Media.Shot own = phone.look().greets ? saved.greeting : null;
        String answer = !phone.look().voicemail ? "off" : own == null ? "default" : "own " + number(own);
        if (here) {
            phone.lines.tell(from, TOPIC, answer);
            if (answer.startsWith("own")) carry(from, own, false, number(own), id -> {
            });
            return;
        }
        UUID account = phone.chats.number(from);
        if (account == null || !phone.lines.far(account, TOPIC, answer) || !answer.startsWith("own")) return;
        // Whoever has heard it before still has it.
        String which = from + " " + number(own);
        if (now - given.getOrDefault(which, 0L) < FAR_AGAIN) return;
        given.put(which, now);
        carry(from, own, true, number(own), id -> {
        });
    }

    // ---------------------------------------------------------------- all the time

    void tick(MinecraftClient client) {
        if (client.world == null) return;
        for (Runnable one : late) one.run();
        late.clear();
        if (fetched) return;
        fetched = true;
        // Whatever was still on its way when the game was closed, and the ones that have been in there for too long.
        for (Mail mail : deleted()) if (left(mail) == 0) forget(mail);
        for (Mail mail : all()) if (mail.shot.file == null) fetch(mail);
        // The ones over a server are gone with the game that sent them.
        for (Map.Entry<String, Going> one : List.copyOf(saved.going.entrySet())) if (!one.getValue().far) over(one.getKey(), false);
    }
}
