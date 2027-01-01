package com.studiobing.ophone;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.studiobing.ophone.far.Account;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import net.minecraft.client.network.PlayerListEntry;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Conversations of several players. There's nothing in the middle that knows about them: whoever writes something sends it to each of the others, and to each
 * one the best way there is, see {@link Chats}. Every message also says what the group is like as far as its phone knows, and the newest counts.
 * <p>
 * Only somebody who's in it can write to it or change it, and that's everybody in it.
 */
final class Groups {
    /** In front of the number of a group, where a conversation with one player has their name. No player's name starts like that. */
    static final String MARK = "+";
    /** What the server's log shows, and what goes in front of it from phone to phone over a server that has the mod. */
    static final String WORD = "Group", OVER = "[oPhone] " + WORD;
    /** In front of the number of a group that a picture is for, over such a server. Phones from before don't know that and leave it alone. */
    static final String PHOTO = "[oPhone] Group photo ";
    /** How many others there can be, and how many groups. */
    static final int OTHERS = Letter.Group.MOST - 1, MOST = 200;
    private static final int LARGEST = 16_000;
    /** What's in most of them, so it doesn't need any room. */
    private static final byte[] USUAL = "\"kind\":\"coming\"\"kind\":\"reaction\"\"about\":\"\"title\":\"\"],[\"\"]]}}{\"id\":\"\",\"kind\":\"group\",\"kind\":\"text\",\"text\":\"\",\"group\":{\"id\":\"\",\"stamp\":1,\"members\":[[\"".getBytes(StandardCharsets.UTF_8);
    private static final Comparator<Letter.Member> ORDER = Comparator.comparing(Letter.Member::name, String.CASE_INSENSITIVE_ORDER);

    private static @Nullable Groups all;

    private final Phone phone;
    private final Chats chats;
    private final Slips slips = new Slips(WORD, 24);
    /** Photos that somebody has announced, and what they're for. */
    private final Map<String, Chats.Talk> coming = new HashMap<>();
    final GroupPhotos photos;

    Groups(Phone phone, Chats chats, Path pictures) {
        this.phone = phone;
        this.chats = chats;
        photos = new GroupPhotos(phone, chats, pictures);
        all = this;
    }

    // ---------------------------------------------------------------- what it's called and what it looks like

    static boolean is(String name) {
        return name.startsWith(MARK);
    }

    /** By what its conversation goes by. */
    static @Nullable Group of(String name) {
        Chats.Talk talk = all == null || !is(name) ? null : all.find(name.substring(MARK.length()));
        return talk == null ? null : talk.group;
    }

    static String title(String name) {
        Group group = of(name);
        return group == null ? Canvas.say("talks.group") : title(group);
    }

    static String title(Group group) {
        if (!group.title.isEmpty()) return group.title;
        List<String> names = group.members.stream().map(one -> Contacts.name(one.name())).toList();
        return switch (names.size()) {
            case 0 -> Canvas.say("talks.group");
            case 1 -> names.getFirst();
            case 2 -> names.get(0) + " & " + names.get(1);
            case 3 -> names.get(0) + ", " + names.get(1) + " & " + names.get(2);
            default -> Canvas.say("talks.others", names.get(0), names.get(1), names.size() - 2);
        };
    }

    /** Where the faces are in the circle and how large, for two, three and more of them. */
    private static final float[][][] PLACES = {{{0.5F, 0.5F, 0.8F}}, {{0.36F, 0.36F, 0.5F}, {0.68F, 0.68F, 0.42F}}, {{0.34F, 0.36F, 0.44F}, {0.72F, 0.44F, 0.36F}, {0.46F, 0.75F, 0.34F}},
        {{0.33F, 0.33F, 0.42F}, {0.71F, 0.36F, 0.34F}, {0.33F, 0.71F, 0.32F}, {0.68F, 0.71F, 0.36F}}};

    /** The picture that it has, or else some of the ones in it. Nobody has to look at what somebody unknown has chosen. */
    static void face(Canvas c, String name, float x, float y, float size) {
        Chats.Talk talk = all == null || !is(name) ? null : all.find(name.substring(MARK.length()));
        if (talk == null || talk.stranger() || !all.photos.draw(c, talk.group, x, y, size)) faces(c, talk == null ? null : talk.group, x, y, size);
    }

    /** Some of the ones in it, in one circle. */
    static void faces(Canvas c, @Nullable Group group, float x, float y, float size) {
        c.fade(x, y, size, size, size / 2, 0xFFA5ABB9, 0xFF858994);
        if (group == null || group.members.isEmpty()) {
            c.mark(Canvas.Mark.PEOPLE, x + size * 0.14F, y + size * 0.14F, size * 0.72F, Canvas.WHITE);
            return;
        }
        float[][] places = PLACES[Math.min(PLACES.length, group.members.size()) - 1];
        for (int i = 0; i < places.length; i++) {
            float wide = places[i][2] * size;
            Contacts.face(c, group.members.get(i).name(), x + places[i][0] * size - wide / 2, y + places[i][1] * size - wide / 2, wide);
        }
    }

    // ---------------------------------------------------------------- finding them

    Chats.@Nullable Talk find(String id) {
        Chats.Talk talk = chats.known(MARK + id);
        return talk == null ? chats.known(Chats.STRANGER + MARK + id) : talk;
    }

    /** The player themselves, as the others know them. */
    private Letter.Member me() {
        Account account = chats.far.account();
        return new Letter.Member(Chats.real(account.id()) ? account.id() : null, account.name());
    }

    private static boolean has(Collection<Letter.Member> all, Letter.Member who) {
        return all.stream().anyMatch(one -> one.is(who.player(), who.name()));
    }

    /** Whether somebody could be in one: only phones understand them. */
    boolean can(String name) {
        PlayerListEntry here = Chats.player(name);
        if (here == null) return chats.far.able();
        return way(new Letter.Member(Chats.real(here.getProfile().id()) ? here.getProfile().id() : null, name)) != null;
    }

    /** Which way something gets to one of them right now, or null if there's none. */
    private Chats.@Nullable Way way(Letter.Member one) {
        PlayerListEntry here = Chats.player(one.name());
        if (one.player() != null && phone.look().anywhere && chats.far.able() && (here == null || chats.far.reaches(one.player()) && chats.far.mutual(one.player()))) return Chats.Way.FAR;
        if (here == null) return null;
        return chats.handoff.reaches(one.name()) ? Chats.Way.HERE : chats.phones.here().contains(one.name()) ? Chats.Way.PHONE : null;
    }

    /** The ones who pictures get to right now. */
    List<Letter.Member> near(Group group) {
        return group.members.stream().filter(one -> !chats.contacts.blocks(one.name()) && way(one) instanceof Chats.Way way && way != Chats.Way.PHONE).toList();
    }

    /** Whether anybody gets what's written. */
    boolean reaches(Group group) {
        return !group.left && group.members.stream().anyMatch(one -> way(one) != null);
    }

    /** Whether a photo gets to anybody, which private messages are too short for. */
    boolean shows(Group group) {
        return !group.left && group.members.stream().map(this::way).anyMatch(way -> way == Chats.Way.FAR || way == Chats.Way.HERE);
    }

    /** Whether some of them could only be reached if messages went anywhere. */
    boolean invites(Group group) {
        return !group.left && !phone.look().anywhere && chats.far.able() && group.members.stream().anyMatch(one -> Chats.player(one.name()) == null);
    }

    /** Everybody who can be in a call of that group, or nobody if it isn't one of the player's. */
    List<String> callable(String name) {
        Chats.Talk talk = find(name.substring(MARK.length()));
        if (talk == null || talk.stranger() || talk.group.left) return List.of();
        return talk.group.members.stream().map(Letter.Member::name).filter(one -> !chats.contacts.blocks(one)).toList();
    }

    /** The account of somebody who's in a group with the player. */
    static @Nullable UUID account(Chats chats, String name) {
        for (Chats.Talk talk : chats.groups()) {
            Letter.Member one = talk.group.left ? null : talk.group.member(null, name);
            if (one != null && one.player() != null) return one.player();
        }
        return null;
    }

    // ---------------------------------------------------------------- what the player does

    /** The one with exactly these players, or a new one, which nobody hears of before something's written. */
    Chats.Talk start(List<String> names) {
        for (Chats.Talk talk : chats.groups()) {
            Group group = talk.group;
            if (!talk.stranger() && !group.left && group.title.isEmpty() && group.members.size() == names.size() && names.stream().allMatch(name -> group.member(null, name) != null)) return talk;
        }
        Chats.Talk talk = new Chats.Talk("");
        talk.group = new Group();
        talk.name = MARK + talk.group.id;
        chats.put(talk);
        join(talk.group, names, () -> chats.touch(talk));
        return talk;
    }

    /** Puts them into it, and says so once it's known which accounts they have. */
    private void join(Group group, List<String> names, Runnable done) {
        List<Letter.Member> more = new ArrayList<>(group.members);
        List<String> fresh = names.stream().distinct().filter(name -> group.member(null, name) == null).limit(Math.max(0, OTHERS - more.size())).toList();
        // One more, so it's never done before all of them are in it.
        int[] left = {fresh.size() + 1};
        for (String name : fresh) {
            int at = more.size();
            more.add(new Letter.Member(null, name));
            chats.account(name, found -> {
                if (found != null) {
                    // It may take a moment to find somebody, and until then others can have changed something.
                    Letter.Member with = new Letter.Member(found, name);
                    if (more.get(at).player() == null) more.set(at, with);
                    group.members = group.members.stream().map(one -> one.player() == null && one.name().equalsIgnoreCase(name) ? with : one).toList();
                }
                if (--left[0] == 0) done.run();
            });
        }
        group.members = List.copyOf(more);
        if (--left[0] == 0) done.run();
    }

    private Letter.Group whole(Group group) {
        List<Letter.Member> members = new ArrayList<>(group.members);
        if (!group.left) members.addFirst(me());
        return new Letter.Group(group.id, group.title, group.stamp, List.copyOf(members), group.photo);
    }

    /** To one of them. Returns which way it went, or null if there's none. */
    private Chats.@Nullable Way send(Letter.Member to, Group group, String id, long time, Letter.Kind kind, String text, @Nullable String about) {
        return send(to, group, id, time, kind, text, about, null, null);
    }

    private Chats.@Nullable Way send(Letter.Member to, Group group, String id, long time, Letter.Kind kind, String text, @Nullable String about, byte @Nullable [] view, @Nullable String more) {
        Chats.Way way = way(to);
        if (way == null) return null;
        Letter.Group what = whole(group);
        if (way == Chats.Way.FAR) {
            chats.far.group(to.player(), id, time, kind, text, about, what, view, more);
            return way;
        }
        boolean told = way == Chats.Way.PHONE && kind != Letter.Kind.GROUP && !group.told.add(to.name());
        UUID nobody = new UUID(0, 0);
        byte[] packed = pack(new Letter(id, time, nobody, nobody, kind, text, null, about, List.of(), told ? new Letter.Group(group.id, "", group.stamp, List.of()) : what, null, more));
        if (way == Chats.Way.HERE) {
            chats.handoff.tell(to.name(), OVER, packed);
            if (kind != Letter.Kind.GROUP) chats.show(to.name(), text, view);
            else if (view != null) chats.handoff.tell(to.name(), PHOTO + group.id, view);
            return way;
        }
        List<String> texts = slips.cut(packed);
        chats.phones.whisper(to.name(), texts, false);
        return texts.isEmpty() ? null : way;
    }

    private static String key(Letter.Member one) {
        return one.player() == null ? one.name() : one.player().toString();
    }

    /** From now on the others know about it. */
    private void open(Group group) {
        if (group.known) return;
        group.known = true;
        group.stamp = 1;
    }

    /** A line that's already in the conversation. */
    void send(Chats.Talk talk, Chats.Line line) {
        Group group = talk.group;
        open(group);
        line.id = Letter.newId();
        line.states = new LinkedHashMap<>();
        for (Letter.Member one : group.members) {
            Chats.Way way = send(one, group, line.id, line.time, Letter.Kind.TEXT, line.text, line.about, line.map(), Extra.text(line));
            line.states.put(key(one), way == null ? Far.State.LOST : way == Chats.Way.FAR ? Far.State.WAITING : Far.State.ARRIVED);
        }
        judge(talk, line);
    }

    /** A photo that's already in the conversation, and small enough by now. */
    void send(Chats.Talk talk, Chats.Line line, Path from, byte[] look) {
        Group group = talk.group;
        Media.Shot shot = line.shot;
        open(group);
        line.id = Letter.newId();
        line.states = new LinkedHashMap<>();
        List<UUID> far = new ArrayList<>();
        List<String> here = new ArrayList<>();
        for (Letter.Member one : group.members) {
            Chats.Way way = way(one);
            if (way == Chats.Way.FAR) far.add(one.player());
            if (way == Chats.Way.HERE) here.add(one.name());
            line.states.put(key(one), way == Chats.Way.FAR || way == Chats.Way.HERE ? Far.State.SENDING : Far.State.LOST);
        }
        if (!far.isEmpty()) chats.far.group(far, line.id, line.time, from, shot.sort(), shot.wide, shot.high, shot.seconds, look, whole(group), line.about, Extra.text(line, line.on));
        for (Letter.Member one : group.members) if (here.contains(one.name())) send(one, group, line.id, line.time, Letter.Kind.COMING, "", line.about, null, Extra.text(line, line.on));
        chats.over(here, line, from, look);
        judge(talk, line);
    }

    /** @param with what it's called, or nothing to take it back */
    void tap(Chats.Talk talk, Chats.Line line, String with) {
        long now = System.currentTimeMillis();
        for (Letter.Member one : talk.group.members) send(one, talk.group, Letter.newId(), now, Letter.Kind.REACTION, with, line.id);
    }

    /** Something about one that's already there, see {@link Letter.Kind}. */
    void change(Chats.Talk talk, Chats.Line line, Letter.Kind kind, String text, @Nullable String more) {
        long now = System.currentTimeMillis();
        for (Letter.Member one : talk.group.members) send(one, talk.group, Letter.newId(), now, kind, text, line.id, null, more);
    }

    void rename(Chats.Talk talk, String to) {
        Group group = talk.group;
        String title = Letter.clean(to);
        if (title.length() > Letter.Group.TITLE) title = title.substring(0, Letter.Group.TITLE).strip();
        if (group.left || title.equals(group.title)) return;
        group.title = title;
        changed(talk, group.members, title.isEmpty() ? Canvas.say("talks.did_unname") : Canvas.say("talks.did_name", title), null);
    }

    /** @param id what it's called, or nothing to take it away
     *  @param what the picture itself, which is on this phone already */
    void photo(Chats.Talk talk, String id, byte @Nullable [] what) {
        Group group = talk.group;
        String before = group.photo;
        if (group.left || id.equals(before == null ? "" : before)) {
            photos.drop(id);
            return;
        }
        group.photo(id);
        photos.drop(before);
        changed(talk, group.members, Canvas.say(id.isEmpty() ? "talks.did_unphoto" : "talks.did_photo"), what);
    }

    /** Only the picture, to whoever doesn't have it. */
    void give(Group group, List<Letter.Member> to, byte[] what) {
        long now = System.currentTimeMillis();
        List<Letter.Member> near = near(group);
        for (Letter.Member one : to) if (has(near, one)) send(one, group, Letter.newId(), now, Letter.Kind.GROUP, "", null, what, null);
    }

    void ask(Group group, Letter.Member who) {
        send(who, group, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, null, GroupPhotos.ASKS);
    }

    void add(Chats.Talk talk, List<String> names) {
        Group group = talk.group;
        List<String> fresh = names.stream().filter(name -> group.member(null, name) == null).toList();
        if (group.left || fresh.isEmpty()) return;
        join(group, fresh, () -> {
            changed(talk, group.members, Canvas.say("talks.did_add", names(fresh)), null);
            if (group.known) photos.give(talk, group.members.stream().filter(one -> fresh.stream().anyMatch(one.name()::equalsIgnoreCase)).toList());
        });
    }

    void remove(Chats.Talk talk, Letter.Member who) {
        Group group = talk.group;
        List<Letter.Member> before = group.members;
        if (group.left || !before.contains(who)) return;
        group.members = before.stream().filter(one -> one != who).toList();
        changed(talk, before, Canvas.say("talks.did_remove", Contacts.name(who.name())), null);
    }

    void leave(Chats.Talk talk) {
        Group group = talk.group;
        if (group.left) return;
        group.left = true;
        changed(talk, group.members, Canvas.say("talks.did_leave"), null);
    }

    private static String names(List<String> names) {
        return String.join(", ", names.stream().map(Contacts::name).toList());
    }

    /** Tells the others, also somebody who isn't in it anymore.
     *  @param photo its picture, if that's what has changed */
    private void changed(Chats.Talk talk, List<Letter.Member> to, String note, byte @Nullable [] photo) {
        Group group = talk.group;
        chats.touch(talk);
        if (!group.known) return;
        group.stamp++;
        group.told.clear();
        long now = System.currentTimeMillis();
        for (Letter.Member one : to) send(one, group, Letter.newId(), now, Letter.Kind.GROUP, "", null, photo, null);
        note(talk, note, now);
    }

    private void note(Chats.Talk talk, String text, long time) {
        Chats.Line line = new Chats.Line(false, "", text, time);
        line.note = true;
        chats.add(talk, line);
    }

    /** Something between two phones on a server that belongs to a message. Returns whether there's a way for it. */
    boolean aside(String to, Letter letter) {
        byte[] packed = pack(letter);
        if (chats.handoff.reaches(to)) {
            chats.handoff.tell(to, OVER, packed);
            return true;
        }
        if (!chats.phones.here().contains(to)) return false;
        List<String> texts = slips.cut(packed);
        chats.phones.whisper(to, texts, true);
        return !texts.isEmpty();
    }

    // ---------------------------------------------------------------- what comes in

    /** @return whether this private message was for the phone */
    boolean signal(boolean mine, String from, String text) {
        if (!slips.is(text)) return false;
        byte[] all = mine ? null : slips.add(from, text);
        if (all != null) hear(from, all);
        return true;
    }

    /** Over the server, which says who it's from. */
    void hear(String from, byte[] packed) {
        PlayerListEntry here = Chats.player(from);
        UUID player = here != null && Chats.real(here.getProfile().id()) ? here.getProfile().id() : null;
        Letter letter = open(packed, player == null ? new UUID(0, 0) : player, chats.far.account().id());
        if (letter == null) return;
        // What's only for the player goes the same way, as even the oldest phones know that it's no message.
        if (letter.group() == null) chats.aside(from, letter);
        else hear(letter, new Letter.Member(player, from), true);
    }

    /** @param knows whether it's from somebody who may start a conversation with the player */
    void hear(Letter letter, Letter.Member from, boolean knows) {
        Letter.Group theirs = letter.group();
        if (theirs == null || chats.contacts.blocks(from.name())) return;
        Chats.Talk talk = find(theirs.id());
        boolean fresh = talk == null, asks = letter.kind() == Letter.Kind.GROUP && GroupPhotos.ASKS.equals(letter.more());
        long time = Math.min(letter.time(), System.currentTimeMillis());
        if (fresh) {
            // Somebody who thinks that this phone still knows about a group only asks for its picture, and that's no reason to start with it again.
            if (asks || !has(theirs.members(), me()) || !has(theirs.members(), from) || theirs.members().size() < 2 || chats.groups().size() >= MOST || !knows && chats.strangers().size() >= Chats.MOST_STRANGERS) return;
            talk = new Chats.Talk((knows ? "" : Chats.STRANGER) + MARK + theirs.id());
            Group group = talk.group = new Group();
            group.id = theirs.id();
            group.title = theirs.title();
            group.stamp = theirs.stamp();
            group.members = others(theirs.members());
            group.photo = theirs.photo();
            group.teller = from.name();
            group.by = from;
            group.known = true;
            chats.put(talk);
            check(talk);
            if (letter.kind() == Letter.Kind.GROUP) note(talk, Canvas.say("talks.added_by", Contacts.name(from.name())), time);
        } else {
            if (talk.group.member(from.player(), from.name()) == null) return;
            learn(talk, letter, from, time);
            if (talk.group.left) return;
        }
        if (asks) photos.asked(talk, from);
        else if (letter.kind() == Letter.Kind.GROUP && letter.view() != null) photos.came(talk, letter.view());
        switch (letter.kind()) {
            case TEXT, PARCEL -> chats.got(talk, letter, from.name());
            case REACTION -> chats.tapped(talk, letter, from.name());
            case EDIT, UNSENT, VOTE -> chats.change(talk, letter, from.name());
            case COMING -> {
                if (coming.size() > 40) coming.clear();
                coming.put(from.name() + " " + letter.id(), talk);
                chats.expect(from.name(), letter.id(), letter.about(), letter.more());
            }
            default -> {
                if (fresh) chats.news(talk, title(talk.group), talk.lines.getLast().text);
            }
        }
    }

    /** The picture of a group, over the server. */
    void picture(String from, String id, byte[] what) {
        Chats.Talk talk = chats.contacts.blocks(from) ? null : find(id);
        if (talk != null && talk.group.member(null, from) != null) photos.came(talk, what);
    }

    /** The group that a photo over the server is for, or null if it's only for the player. */
    Chats.@Nullable Talk coming(String from, String id) {
        return coming.remove(from + " " + id);
    }

    private List<Letter.Member> others(List<Letter.Member> all) {
        Letter.Member me = me();
        return all.stream().filter(one -> !one.is(me.player(), me.name())).toList();
    }

    /** What another phone knows about the group, if that's newer. */
    private void learn(Chats.Talk talk, Letter letter, Letter.Member from, long time) {
        Letter.Group theirs = letter.group();
        Group mine = talk.group;
        if (theirs.members().isEmpty() || theirs.stamp() < mine.stamp) return;
        List<Letter.Member> now = others(theirs.members()), before = mine.members;
        boolean in = has(theirs.members(), me()), was = !mine.left;
        String title = theirs.title(), had = mine.photo == null ? "" : mine.photo, photo = theirs.photo() == null ? had : theirs.photo();
        if (theirs.stamp() == mine.stamp) {
            if (in == was && title.equals(mine.title) && photo.equals(had) && now.size() == before.size() && now.stream().allMatch(one -> has(before, one))) return;
            // Two of them have changed something at the same moment, and every phone has to come to the same.
            List<Letter.Member> both = new ArrayList<>(before);
            for (Letter.Member one : now) if (!has(both, one)) both.add(one);
            both.sort(ORDER);
            now = both.size() > OTHERS ? List.copyOf(both.subList(0, OTHERS)) : both;
            in |= was;
            if (title.compareTo(mine.title) < 0) title = mine.title;
            if (photo.compareTo(had) < 0) photo = had;
        }
        if (letter.kind() == Letter.Kind.GROUP) {
            String who = Contacts.name(from.name());
            if (in && !was) note(talk, Canvas.say("talks.added_by", who), time);
            for (Letter.Member one : now) if (!has(before, one) && was) note(talk, Canvas.say("talks.added", who, Contacts.name(one.name())), time);
            for (Letter.Member one : before) if (!has(now, one)) note(talk, one.is(from.player(), from.name()) ? Canvas.say("talks.left", who) : Canvas.say("talks.removed", who, Contacts.name(one.name())), time);
            if (!title.equals(mine.title)) note(talk, title.isEmpty() ? Canvas.say("talks.unnamed", who) : Canvas.say("talks.named", who, title), time);
            if (!photo.equals(had)) note(talk, Canvas.say(photo.isEmpty() ? "talks.unphoto" : "talks.photo", who), time);
            if (!in && was) note(talk, Canvas.say("talks.removed_by", who), time);
        }
        mine.members = List.copyOf(now);
        mine.title = title;
        mine.stamp = theirs.stamp();
        mine.left = !in;
        mine.told.clear();
        if (!photo.equals(had)) {
            mine.photo(photo);
            mine.teller = from.name();
            photos.drop(had);
        }
        chats.touch(talk);
        check(talk);
    }

    /** Anybody could claim that somebody in it is called something else. */
    private void check(Chats.Talk talk) {
        Group group = talk.group;
        for (Letter.Member one : group.members) {
            if (one.player() == null) continue;
            ContactsLink.Person known = chats.contacts.of(one.player());
            if (known != null) named(talk, one.player(), known.name());
            else if (chats.far.able()) chats.far.name(one.player(), name -> {
                if (name != null) named(talk, one.player(), name);
            });
        }
    }

    /** Whoever has that account is called this now. */
    private void named(Chats.Talk talk, UUID player, String name) {
        Letter.Member one = talk.group.member(player, name);
        if (one == null || !player.equals(one.player()) || one.name().equals(name) || !Contacts.PLAYER.matcher(name).matches()) return;
        talk.group.members = talk.group.members.stream().map(old -> old == one ? new Letter.Member(player, name) : old).toList();
        for (Chats.Line line : talk.lines) if (line.from.equals(one.name())) line.from = name;
        chats.touch(talk);
    }

    /** One of the player's own messages has got further. */
    void state(String who, String id, Far.State state) {
        for (Chats.Talk talk : chats.groups()) {
            Chats.Line line = talk.line(id);
            if (line == null || !line.mine || line.states == null) continue;
            Far.State before = line.states.get(who);
            // Two relays can say it in any order, and it never goes back.
            if (before == null || before != Far.State.LOST && before.ordinal() >= Far.State.SENT.ordinal() && (state == Far.State.LOST || state.ordinal() <= before.ordinal())) return;
            line.states.put(who, state);
            judge(talk, line);
            return;
        }
    }

    /** The same for a photo over the server, where they only have names. */
    void state(String name, String id, boolean there) {
        for (Chats.Talk talk : chats.groups()) {
            Letter.Member one = talk.line(id) == null ? null : talk.group.member(null, name);
            if (one != null) state(key(one), id, there ? Far.State.ARRIVED : Far.State.LOST);
        }
    }

    /** How far it has come altogether: it's there once everybody has it who can get it. */
    private void judge(Chats.Talk talk, Chats.Line line) {
        Far.State least = null, most = null;
        for (Far.State one : line.states.values()) {
            if (one == Far.State.LOST) continue;
            if (least == null || one.ordinal() < least.ordinal()) least = one;
            if (most == null || one.ordinal() > most.ordinal()) most = one;
        }
        line.state = least == null ? Far.State.LOST : least.ordinal() >= Far.State.ARRIVED.ordinal() ? Far.State.ARRIVED : most.ordinal() >= Far.State.SENT.ordinal() ? Far.State.SENT : most;
        if (least != null && least.ordinal() >= Far.State.SENT.ordinal() && line.shot != null) chats.media.sent(line.shot);
        chats.touch(talk);
    }

    // ---------------------------------------------------------------- as small as it can be

    static byte[] pack(Letter letter) {
        JsonObject json = letter.json();
        for (String known : new String[]{"from", "to", "time"}) json.remove(known);
        Deflater press = new Deflater(Deflater.BEST_COMPRESSION, true);
        try {
            press.setDictionary(USUAL);
            press.setInput(json.toString().getBytes(StandardCharsets.UTF_8));
            press.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] room = new byte[1024];
            while (!press.finished()) out.write(room, 0, press.deflate(room));
            return out.toByteArray();
        } finally {
            press.end();
        }
    }

    /** From another phone, which could send anything. */
    static @Nullable Letter open(byte[] packed, UUID from, UUID to) {
        Inflater press = new Inflater(true);
        try {
            press.setDictionary(USUAL);
            press.setInput(packed);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] room = new byte[1024];
            while (!press.finished()) {
                int more = press.inflate(room);
                if (more == 0 && !press.finished() || out.size() + more > LARGEST) return null;
                out.write(room, 0, more);
            }
            JsonObject json = JsonParser.parseString(out.toString(StandardCharsets.UTF_8)).getAsJsonObject();
            json.addProperty("from", from.toString());
            json.addProperty("to", to.toString());
            json.addProperty("time", System.currentTimeMillis());
            return Letter.read(json);
        } catch (DataFormatException | RuntimeException e) {
            return null;
        } finally {
            press.end();
        }
    }

    /** On another server, or on none. */
    void clear() {
        slips.clear();
        coming.clear();
        photos.clear();
        for (Chats.Talk talk : chats.groups()) talk.group.told.clear();
    }
}
