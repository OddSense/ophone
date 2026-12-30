package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.studiobing.ophone.far.Account;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.mixin.PlayerLikeEntityAccessor;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.network.message.MessageType;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The conversations. There are three ways for a message, and each one only ever goes one of them:
 * <ul>
 * <li>to anybody who has a phone, from anywhere, see {@link Far}. Somebody on the same server only gets it that way once it's sure that it gets
 * through, which is when their phone has answered before;
 * <li>to anybody else on the same server as one of the server's own private messages, so it also works with players who don't have the mod, and on every
 * server;
 * <li>to every phone on the server, see {@link Everyone}.
 * </ul>
 * To a group it goes to each one in it, one of these ways, see {@link Groups}.
 * <p>
 * What's between players is the same in every world, like on any phone. The one with everyone belongs to its server.
 */
public final class Chats {
    /** The name of the conversation with every phone. No player can have it. */
    static final String EVERYONE = "*";
    /** In front of the names of players who aren't contacts and write from somewhere else. */
    static final String STRANGER = "?";
    static final int MOST_STRANGERS = 100;
    private static final int MOST = 500;
    /** The longest line the game's chat takes, and into how many of them a longer text is taken apart. */
    static final int LONGEST = 256 - 5 - 16, PARTS = 4;
    private static final Gson GSON = new Gson();

    enum Way {
        /** The server's own message to somebody without a phone, to somebody with one, from anywhere, and over a server that has the mod. */
        TEXT, PHONE, FAR, HERE
    }

    /** What can be stuck onto a message. */
    enum Tap {
        HEART, UP, DOWN, HAHA, WOW, WHAT;

        static @Nullable Tap of(String name) {
            for (Tap one : values()) if (one.name().toLowerCase(java.util.Locale.ROOT).equals(name)) return one;
            return null;
        }

        String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    static final class Line {
        boolean mine;
        String from;
        String text;
        long time;
        /** Nobody was there to get it. */
        boolean lost;
        /** Whether the server has said it back. */
        transient boolean sure;
        /** How many phones it's still on its way to. */
        transient int left;
        /** How it's broken into rows, which takes too long to do again each time. */
        transient @Nullable List<OrderedText> rows;

        /** How it came or went, or null for the ones from before there was more than one way. */
        @Nullable Way way;
        /** Its number, for what the other phone says about it later. */
        @Nullable String id;
        Far.@Nullable State state;
        /** In a group, how far it is for each of the others. */
        @Nullable Map<String, Far.State> states;
        /** When it was read over there, or that the other phone knows it was read here. */
        long read;
        /** The one it answers. */
        @Nullable String about;
        /** By who has stuck it on. The player's own one has no name. */
        @Nullable Map<String, Tap> taps;
        Media.@Nullable Shot shot;
        /** Not a message, but something the phone says about the conversation. */
        boolean note;
        /** What the place in it looks like on the map of whoever has sent it, as a small picture. */
        @Nullable String map;
        private transient byte @Nullable [] seen;

        Line(boolean mine, String from, String text, long time) {
            this.mine = mine;
            this.from = from;
            this.text = text;
            this.time = time;
        }

        /** The place in it, if it's nothing but that. */
        @Nullable Pin pin() {
            return note || shot != null ? null : Pin.read(text);
        }

        byte @Nullable [] map() {
            if (map != null && seen == null) {
                try {
                    seen = Base64.getDecoder().decode(map);
                } catch (IllegalArgumentException e) {
                    map = null;
                }
            }
            return map == null ? null : seen;
        }

        void map(byte @Nullable [] picture) {
            seen = picture == null || picture.length == 0 ? null : picture;
            map = seen == null ? null : Base64.getEncoder().encodeToString(seen);
        }

        boolean failed() {
            return lost || state == Far.State.LOST;
        }

        /** Whether it isn't a real one, or changed by hand into something else. */
        private boolean broken() {
            return from == null || text == null || taps != null && (taps.containsKey(null) || taps.containsValue(null));
        }
    }

    static final class Talk {
        String name;
        @Nullable UUID uuid;
        /** What it is if there are several others in it. */
        @Nullable Group group;
        List<Line> lines = new ArrayList<>();
        int unread;
        boolean pinned, muted;
        /** Goes up with everything that changes, so what's been measured is measured again. */
        transient int version;
        transient boolean unsaved;
        /** When the other one was last typing. */
        transient long types;

        Talk(String name) {
            this.name = name;
        }

        long last() {
            return lines.isEmpty() ? 0 : lines.getLast().time;
        }

        boolean stranger() {
            return name.startsWith(STRANGER);
        }

        boolean everyone() {
            return name.equals(EVERYONE);
        }

        /** Whether what others write needs their names. */
        boolean many() {
            return everyone() || group != null;
        }

        /** The player's own name. */
        String player() {
            return stranger() ? name.substring(STRANGER.length()) : name;
        }

        @Nullable Line line(@Nullable String id) {
            if (id != null) for (Line line : lines.reversed()) if (id.equals(line.id)) return line;
            return null;
        }
    }

    /** A private message. */
    record Said(boolean mine, String name, String text) {
    }

    /** Whether the server has the mod and wants these. */
    static boolean takes(CustomPayload.Id<?> what) {
        if (MinecraftClient.getInstance().getNetworkHandler() == null) return false;
        try {
            return ClientPlayNetworking.canSend(what);
        } catch (IllegalStateException | NullPointerException e) {
            // It's only just connecting, so the server hasn't said anything yet.
            return false;
        }
    }

    /** The game's own way to everyone. */
    private static final class Server implements Everyone.Post, Handoff.Wire {
        private @Nullable Everyone everyone;

        @Override
        public boolean relays() {
            return takes(Relay.Say.ID);
        }

        @Override
        public void relay(String text) {
            ClientPlayNetworking.send(new Relay.Say(text));
        }

        @Override
        public void whisper(String to, String text) {
            signal(to, text);
        }

        @Override
        public Collection<String> online() {
            return others().stream().map(one -> one.getProfile().name()).toList();
        }

        @Override
        public boolean reaches(String player) {
            return takes(Relay.Pass.ID) && everyone != null && everyone.phones().contains(player);
        }

        @Override
        public void send(String player, byte[] what) {
            ClientPlayNetworking.send(new Relay.Pass(player, what));
        }
    }

    private final Phone phone;
    final Everyone everyone;
    final ContactsLink contacts;
    final Media media;
    final Groups groups;
    /** What comes from and goes to anywhere. */
    Far far;
    Handoff handoff;
    private final Path folder;
    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone conversations");
        thread.setDaemon(true);
        return thread;
    });
    private int ticks;
    /** Looks for something every tick while another app is open, like a photo that's being taken for a conversation. */
    @Nullable Runnable waits;
    /** Whether it was already asked, since the game started, if messages may go to somebody who isn't here. */
    boolean asked;
    private final Map<String, Talk> talks = new LinkedHashMap<>();
    /** Players who aren't contacts and have been written to or called since the game was started, so they may answer. */
    private final Set<UUID> reached = new HashSet<>();
    /** What somebody is called who isn't a contact and has called, or was called. */
    private final Map<UUID, String> callers = new HashMap<>();
    private Talk all = new Talk(EVERYONE);
    private @Nullable Path file;
    /** What came in while there was no world to show it in. */
    private final List<Runnable> late = new ArrayList<>();

    Chats(Phone phone) {
        this(phone, new Server());
    }

    private Chats(Phone phone, Server server) {
        this(phone, server, server);
        server.everyone = everyone;
    }

    Chats(Phone phone, Everyone.Post post, Handoff.Wire wire) {
        this.phone = phone;
        everyone = new Everyone(post);
        folder = phone.settings.folder().resolve("messages");
        contacts = new ContactsLink(phone);
        media = new Media(phone, folder.resolve("photos"));
        groups = new Groups(phone, this);
        hands(wire);
        connect(new GameAccount(MinecraftClient.getInstance()));
        load();
    }

    void hands(Handoff.Wire wire) {
        handoff = new Handoff(wire, new Near());
    }

    /** Uses this account from now on. */
    void connect(Account account) {
        if (far != null) far.close();
        // Whoever plays with two accounts has two phones, as far as others can tell.
        far = new Far(account, new Shelf(folder), new Away(), MinecraftClient.getInstance()::execute);
    }

    /** Files that nobody else on the computer may read, one folder for each account. */
    static final class Shelf implements Far.Shelf {
        private final Path folder;

        Shelf(Path folder) {
            this.folder = folder;
        }

        private Path file(String name) {
            return folder.resolve(name + ".json");
        }

        @Override
        public <T> @Nullable T read(String name, Class<T> type) {
            return Kept.read(file(name), type);
        }

        @Override
        public void write(String name, Object what) {
            Path file = file(name);
            Kept.write(file, what);
            if (!name.equals("keys")) return;
            try {
                Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
            } catch (IOException | UnsupportedOperationException ignored) {
                // Windows keeps a player's own folder to them anyway.
            }
        }
    }

    void tick(MinecraftClient client) {
        everyone.tick();
        handoff.tick();
        if (waits != null) waits.run();
        if (client.world == null) return;
        boolean second = ticks++ % 20 == 0;
        phone.signals.next();
        for (var player : client.world.getPlayers()) {
            if (player == client.player) continue;
            phone.signals.see(player.getUuid(), (player.getDataTracker().get(PlayerLikeEntityAccessor.ophone$parts()) & Everyone.MARK) != 0);
            Boolean has = second ? phone.signals.has(player.getUuid()) : null;
            if (has != null) everyone.knows(player.getGameProfile().name(), has);
        }
        if (!second) return;
        meet();
        for (Runnable one : late) one.run();
        late.clear();
    }

    /** Tells the far side who may get through, once a second. */
    void meet() {
        Look look = phone.look();
        far.listed(look.anywhere && look.listed && look.toldListed);
        far.on(look.anywhere && phone.online());
        Set<UUID> friends = new HashSet<>(reached), blocked = new HashSet<>();
        for (ContactsLink.Person one : contacts.all()) {
            if (one.uuid() == null) continue;
            if (contacts.blocks(one.uuid())) {
                blocked.add(one.uuid());
                continue;
            }
            friends.add(one.uuid());
            // Somebody has another name now, or has become a contact.
            Talk known = with(one.uuid());
            if (known != null && known.stranger()) accept(known);
            else if (known != null && !known.name.equals(one.name())) rename(known, one.name());
        }
        Set<UUID> fellows = new HashSet<>();
        for (Talk talk : List.copyOf(talks.values())) {
            if (talk.group == null) {
                // Whoever was written to may answer.
                if (real(talk.uuid) && !talk.stranger() && !blocked.contains(talk.uuid) && wrote(talk)) friends.add(talk.uuid);
                continue;
            }
            if (talk.stranger() && talk.group.by != null && contacts.of(talk.group.by.name()) != null) accept(talk);
            else if (!talk.stranger() && !talk.group.left) for (Letter.Member one : talk.group.members) if (one.player() != null && !blocked.contains(one.player())) fellows.add(one.player());
        }
        far.friends(new Far.Friends(friends, blocked, fellows));
    }

    // ---------------------------------------------------------------- players who aren't contacts

    /** Whether the player has said anything in there. */
    private static boolean wrote(Talk talk) {
        for (Line line : talk.lines.reversed()) if (line.mine && !line.note) return true;
        return false;
    }

    /** Whether it's with somebody who's neither a contact nor anybody this player has written to or called. */
    boolean unknown(Talk talk) {
        if (talk.everyone()) return false;
        if (talk.group != null) return talk.stranger();
        if (contacts.of(talk.player()) != null || talk.uuid != null && (contacts.of(talk.uuid) != null || reached.contains(talk.uuid))) return false;
        return talk.stranger() || !wrote(talk) && !phone.calls.called(talk.name);
    }

    boolean unknown(String player) {
        if (player.equals(EVERYONE) || Groups.is(player) || contacts.of(player) != null) return false;
        Talk talk = talks.get(player);
        if (talk != null && !unknown(talk) || phone.calls.called(player)) return false;
        UUID account = number(player);
        return account == null || !reached.contains(account) && contacts.of(account) == null;
    }

    /** Whether somebody unknown gets a notification for that. */
    private boolean tells(Talk talk) {
        return phone.look().unknownMessages || !unknown(talk);
    }

    /** The account behind a name, if anything on this phone knows it. */
    @Nullable UUID number(String player) {
        ContactsLink.Person person = contacts.of(player);
        if (person != null && real(person.uuid())) return person.uuid();
        PlayerListEntry here = player(player);
        if (here != null && real(here.getProfile().id())) return here.getProfile().id();
        UUID fellow = Groups.account(this, player);
        if (fellow != null) return fellow;
        // On a server that doesn't check accounts it could be anybody.
        if (here != null) return null;
        for (Talk talk : talks.values()) if (talk.group == null && real(talk.uuid) && talk.player().equals(player)) return talk.uuid;
        for (Map.Entry<UUID, String> one : callers.entrySet()) if (one.getValue().equals(player)) return one.getKey();
        for (Far.Listed one : far.everybody()) if (one.name().equals(player)) return one.player();
        return null;
    }

    /** And the other way around, for somebody who isn't a contact. */
    private @Nullable String called(UUID player) {
        String name = callers.get(player);
        if (name != null) return name;
        Talk talk = with(player);
        return talk != null ? talk.player() : fellow(player);
    }

    /** The conversation with somebody, also if they've written first and aren't a contact. */
    Talk talk(Contacts.Contact with) {
        Talk there = with.uuid == null ? null : with(with.uuid);
        if (there == null) there = talks.get(STRANGER + with.name);
        if (there != null && (with.uuid == null || there.uuid == null || with.uuid.equals(there.uuid))) return there;
        Talk talk = talk(with.name);
        // Two players are never called the same, so it's from before somebody got another name.
        if (real(with.uuid)) talk.uuid = with.uuid;
        return talk;
    }

    /** Whether the name is already that of a contact or in a conversation, with another account. */
    boolean taken(UUID player, String name) {
        ContactsLink.Person person = contacts.of(name);
        Talk talk = talks.get(name);
        return person != null && !player.equals(person.uuid()) || talk != null && talk.uuid != null && !player.equals(talk.uuid);
    }

    /** The player writes back, so it's a conversation like any other. That doesn't make a contact of anybody. */
    Talk answer(Talk talk) {
        if (!talk.stranger() || talk.group != null) return talk;
        if (talk.uuid != null) reached.add(talk.uuid);
        return open(talk);
    }

    /** Whether it's the number of a real account. Servers that don't check accounts make their own ones from names. */
    static boolean real(@Nullable UUID player) {
        return player != null && player.version() == 4;
    }

    /** What the server and everybody near gets to know about this player, with the mark of a phone. */
    public static SyncedClientOptions mark(SyncedClientOptions of) {
        return new SyncedClientOptions(of.language(), of.viewDistance(), of.chatVisibility(), of.chatColorsEnabled(), OPhone.phone() == null || OPhone.phone().signals.marked() ? of.playerModelParts() | Everyone.MARK : of.playerModelParts(), of.mainArm(), of.filtersText(),
            of.allowsServerListing(), of.particleStatus());
    }

    // ---------------------------------------------------------------- understanding what the server writes

    private static final String ME = "(?:me|you|%s)", ARROW = "\\s*(?:->|→|»|➤|➡|⇒|>)\\s*",
        // With ranks like "[VIP]", but never with what a chat puts between a name and what was said.
        WHO = "(?<who>(?:[^:<>»→➤➡⇒\\[\\]]|\\[[^:<>\\[\\]]{1,30}\\]){1,60}?)", RANK = "\\[[^\\[\\]]*\\]";

    /** Whether the game says it's a private message. What's written in the chat never is one, whatever it looks like. */
    static boolean whispered(MessageType.Parameters how) {
        return how.type().matchesKey(MessageType.MSG_COMMAND_INCOMING) || how.type().matchesKey(MessageType.MSG_COMMAND_OUTGOING);
    }

    /**
     * Who wrote what to whom with /msg or /whisper. The game itself marks private messages. Servers with their own commands only send a line of text, so
     * only what can't be a line of the chat counts: "[Kai -> me] hi" does, but "Kai > you hi" could be Kai saying "you hi" to everybody.
     *
     * @param names everybody who's there, so other lines aren't mistaken for somebody talking
     */
    static @Nullable Said read(Text message, Collection<String> names, String me) {
        if (message.getContent() instanceof TranslatableTextContent told && told.getArgs().length >= 2) {
            String who = told.getArg(0).getString(), text = told.getArg(1).getString();
            switch (told.getKey()) {
                case "commands.message.display.incoming" -> {
                    return new Said(false, name(who, names, who), text);
                }
                case "commands.message.display.outgoing" -> {
                    return new Said(true, name(who, names, who), text);
                }
                default -> {
                    if (told.getKey().startsWith("chat.type.")) return null;
                }
            }
        }
        String line = message.getString().replaceAll("§.", "").strip(), self = String.format(ME, Pattern.quote(me));
        String[][] looks = {
            {"in", "^\\[" + WHO + ARROW + self + "\\]\\s*:?\\s+(?<text>.+)$"},
            {"out", "^\\[" + self + ARROW + WHO + "\\]\\s*:?\\s+(?<text>.+)$"},
            {"in", "^\\(?From " + WHO + "\\)?:\\s*(?<text>.+)$"},
            {"out", "^\\(?To " + WHO + "\\)?:\\s*(?<text>.+)$"},
            {"in", "^(?!\\*)" + WHO + " whispers to you:\\s*(?<text>.+)$"},
            {"out", "^You whisper(?:ed)? to " + WHO + ":\\s*(?<text>.+)$"},
            // What phones tell each other for calls and the like is sent with /msg too, and nobody writes that in the chat. So it's found in whatever way.
            {"in", "^\\[?(?<who>[^:]{1,60}?)" + ARROW + self + "\\]?\\s*:?\\s+(?<text>\\[oPhone] .+)$"},
            {"out", "^\\[?" + self + ARROW + "(?<who>[^:]{1,60}?)\\]?\\s*:?\\s+(?<text>\\[oPhone] .+)$"},
            {"in", "^(?<who>[^:]{1,60}?) whispers:\\s*(?<text>\\[oPhone] .+)$"},
        };
        for (String[] look : looks) {
            Matcher found = Pattern.compile(look[1], Pattern.CASE_INSENSITIVE).matcher(line);
            if (!found.matches()) continue;
            String who = found.group("who"), name = name(who.replaceAll(RANK, " "), names, null);
            // "[Kai] whispers to you: hi" is Kai saying that in the chat.
            boolean said = Pattern.compile(RANK).matcher(who).results().anyMatch(rank -> name(rank.group(), names, null) != null);
            if (name != null && !said && !name.equals(me)) return new Said(look[0].equals("out"), name, found.group("text"));
        }
        return null;
    }

    /** The player in something like "[VIP] Steve". */
    private static @Nullable String name(String in, Collection<String> names, @Nullable String otherwise) {
        String best = null;
        for (String name : names) {
            if ((best == null || name.length() > best.length()) && Pattern.compile("(?<!\\w)" + Pattern.quote(name) + "(?!\\w)").matcher(in).find()) best = name;
        }
        return best == null ? otherwise : best;
    }

    // ---------------------------------------------------------------- what comes in

    /** @return whether it's for the phone alone, and shouldn't be in the chat */
    boolean heard(Text message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) return false;
        String me = client.player.getGameProfile().name();
        Said said = read(message, names(), me);
        if (said == null) return false;
        // Nothing gets through, not even to the chat, unless the player has called them.
        if (!said.mine && contacts.blocks(said.name) && !phone.calls.with(said.name)) return true;
        if (phone.calls.signal(said.mine, said.name, said.text) || phone.airdrop.signal(said.mine, said.name, said.text, new byte[0]) || groups.signal(said.mine, said.name, said.text)) return true;
        String all = Everyone.read(said.text);
        if (all != null) {
            if (said.mine) return true;
            everyone.knows(said.name, true);
            everybody(said.name, all);
            return true;
        }
        Talk talk = talk(said.name);
        if (said.mine && sure(talk, said.text)) return false;
        Line line = new Line(said.mine, said.name, said.text, System.currentTimeMillis());
        line.way = plain(said.name);
        add(talk, line);
        if (!said.mine) news(talk, ContactsLink.title(said.name), said.text);
        return false;
    }

    /** Somebody wrote to everyone. */
    void everybody(String from, String text) {
        if (text.isBlank() || contacts.blocks(from)) return;
        add(all, new Line(false, from, text, System.currentTimeMillis()));
        news(all, Canvas.say("everyone"), ContactsLink.title(from) + ": " + text);
    }

    void news(Talk talk, String title, String text) {
        touch(talk);
        if (phone.reading(talk.name)) return;
        talk.unread++;
        if (talk.muted || !tells(talk)) return;
        Runnable post = () -> phone.notices.post(App.MESSAGES, talk.name, title, text, () -> phone.talk(talk.name));
        if (MinecraftClient.getInstance().world != null) post.run();
        else late.add(post);
    }

    /** What was sent from here comes back from the server and is already there. */
    private static boolean sure(Talk talk, String text) {
        for (Line line : talk.lines.reversed()) {
            if (System.currentTimeMillis() - line.time > 15_000) return false;
            if (!line.mine || line.sure || !line.text.equals(text) || line.way == Way.FAR || line.way == Way.HERE) continue;
            line.sure = true;
            return true;
        }
        return false;
    }

    void add(Talk talk, Line line) {
        line.sure = !line.mine;
        byte[] map = line.mine || maps.isEmpty() ? null : maps.remove(line.from + " " + line.text);
        if (map != null) line.map(map);
        // What was written while this phone was off comes in later, and the newest of it first.
        int at = talk.lines.size();
        while (at > 0 && talk.lines.get(at - 1).time > line.time) at--;
        talk.lines.add(at, line);
        while (talk.lines.size() > MOST) forget(talk.lines.removeFirst());
        touch(talk);
    }

    void touch(Talk talk) {
        talk.version++;
        talk.unsaved = true;
    }

    private void forget(Line line) {
        if (line.shot != null) media.delete(line.shot);
        if (line.mine && line.id != null) far.forget(line.id);
    }

    /** Whatever other phones say from anywhere. */
    private final class Away implements Far.Ear {
        @Override
        public void letter(Letter letter, @Nullable String name, boolean friend) {
            if (contacts.blocks(letter.from()) || phone.airdrop.takes(letter)) return;
            ContactsLink.Person person = contacts.of(letter.from());
            if (letter.kind() == Letter.Kind.CALL) {
                String called = person != null ? person.name() : name != null ? name : called(letter.from());
                if (called == null || !Contacts.PLAYER.matcher(called).matches()) return;
                if (person == null) {
                    if (callers.size() > 500) callers.clear();
                    callers.put(letter.from(), called);
                }
                called(called, letter);
                return;
            }
            if (letter.group() != null) {
                String called = person != null ? person.name() : name != null ? name : called(letter.from());
                if (called != null && Contacts.PLAYER.matcher(called).matches()) groups.hear(letter, new Letter.Member(letter.from(), called), person != null);
                return;
            }
            Talk talk = with(letter.from());
            // Only somebody's card was open, or their conversation, and nothing was written yet.
            if (talk != null && person == null && !talk.stranger() && unknown(talk)) {
                rename(talk, STRANGER + talk.name);
                talk = with(letter.from());
            }
            if (talk == null || person != null && talk.stranger()) {
                if (person != null) talk = talk(person.name());
                else {
                    String called = name != null ? name : called(letter.from());
                    if (called != null && reached.contains(letter.from())) talk = talk(called);
                    else if (strangers().size() >= MOST_STRANGERS) return;
                    else talk = talk(STRANGER + (called == null ? letter.from().toString().substring(0, 8) : called));
                }
                talk.uuid = letter.from();
            }
            if (letter.kind() == Letter.Kind.REACTION) {
                tapped(talk, letter, talk.player());
                return;
            }
            talk.types = 0;
            got(talk, letter, talk.player());
        }

        @Override
        public void state(UUID with, String id, Far.State state) {
            if (phone.airdrop.state(id, state)) return;
            Talk talk = with(with);
            Line line = talk == null ? null : talk.line(id);
            if (line == null) groups.state(with.toString(), id, state);
            if (line == null || !line.mine || line.state == state) return;
            // Two relays can say it in any order, and it never goes back.
            boolean out = state == Far.State.SENT || state == Far.State.ARRIVED || state == Far.State.READ;
            if (line.state != null && line.state != Far.State.LOST && line.state.ordinal() >= Far.State.SENT.ordinal() && (!out || line.state.ordinal() > state.ordinal())) return;
            if (out && line.shot != null) media.sent(line.shot);
            line.state = state;
            if (state == Far.State.READ) line.read = System.currentTimeMillis();
            touch(talk);
        }

        @Override
        public void moved(UUID with) {
            Talk talk = with(with);
            if (talk == null || talk.lines.isEmpty()) return;
            Line line = new Line(false, talk.player(), Canvas.say("new_phone", ContactsLink.title(talk.player())), System.currentTimeMillis());
            line.note = true;
            add(talk, line);
        }
    }

    /** Somebody who isn't a contact, but in a group with the player. */
    private @Nullable String fellow(UUID player) {
        for (Talk talk : groups()) {
            Letter.Member one = talk.stranger() || talk.group.left ? null : talk.group.member(player, "");
            if (one != null) return one.name();
        }
        return null;
    }

    /** A message from somebody else, with words or a photo. */
    void got(Talk talk, Letter letter, String from) {
        if (letter.kind() == Letter.Kind.TEXT && letter.text().isEmpty() || talk.line(letter.id()) != null) return;
        Line line = new Line(false, from, letter.text(), Math.min(letter.time(), System.currentTimeMillis()));
        line.way = Way.FAR;
        line.id = letter.id();
        line.about = letter.about();
        if (line.pin() != null) line.map(letter.view());
        Letter.Parcel parcel = letter.parcel();
        if (parcel != null) {
            Media.Shot shot = line.shot = new Media.Shot();
            shot.video = parcel.sort() == Letter.Parcel.Sort.VIDEO;
            shot.wide = parcel.wide();
            shot.high = parcel.high();
            shot.seconds = parcel.seconds();
            shot.look = Base64.getEncoder().encodeToString(parcel.look());
            shot.letter = letter.json();
            shot.hidden = talk.stranger();
        }
        add(talk, line);
        fetch(talk, line);
        news(talk, line);
    }

    private void news(Talk talk, Line line) {
        String from = ContactsLink.title(line.from);
        if (talk.group == null) news(talk, from, words(line));
        else news(talk, Groups.title(talk.group), from + ": " + words(line));
    }

    /** What somebody sticks onto a message, or takes off again. */
    void tapped(Talk talk, Letter letter, String from) {
        Line line = talk.line(letter.about());
        Tap tap = Tap.of(letter.text());
        if (line == null || line.note) return;
        if (line.taps == null) line.taps = new LinkedHashMap<>();
        if (tap == null) line.taps.remove(from);
        else line.taps.put(from, tap);
        touch(talk);
        if (tap == null || !line.mine) return;
        int before = talk.unread;
        String who = ContactsLink.title(from), what = Canvas.say("tap." + tap.id(), words(line));
        if (talk.group == null) news(talk, who, what);
        else news(talk, Groups.title(talk.group), who + ": " + what);
        talk.unread = before;
    }

    /** What a message is called where there's only room for words. */
    static String words(Line line) {
        String[] post = line.note || line.shot != null ? null : Feed.linked(line.text);
        return post != null ? Canvas.say(post[2].equals("live") ? "cubit.live_by" : "cubit.post_by", post[0]) : line.pin() != null ? line.pin().title() : line.shot == null ? line.text : Canvas.say(line.shot.video ? "a_video" : "a_photo");
    }

    /** What comes over the server from phone to phone. */
    private final class Near implements Handoff.Ear {
        @Override
        public void types(String player) {
            if (!contacts.blocks(player)) talk(player).types = System.currentTimeMillis();
        }

        @Override
        public void got(String player, String id, Media.Shot shot, byte[] what) {
            if (contacts.blocks(player) || phone.airdrop.takes(player, id, shot, what)) return;
            Talk in = groups.coming(player, id), talk = in == null ? talk(player) : in;
            if (talk.line(id) != null) return;
            Line line = new Line(false, player, "", System.currentTimeMillis());
            line.way = Way.HERE;
            line.id = id;
            line.shot = shot;
            shot.hidden = contacts.of(player) == null;
            talk.types = 0;
            add(talk, line);
            work(() -> {
                try {
                    Files.createDirectories(folder.resolve("photos"));
                    Files.write(media.arriving(id), what);
                    MinecraftClient.getInstance().execute(() -> fetch(talk, line));
                } catch (IOException e) {
                    OPhone.LOG.warn("oPhone couldn't save a photo from a message: {}", e.getClass().getSimpleName());
                }
            });
            news(talk, line);
        }

        @Override
        public void words(String player, String text, byte[] look) {
            if (contacts.blocks(player) && !phone.calls.with(player)) return;
            if (text.equals(CALL)) phone.calls.hear(Calls.Way.HERE, player, look, 0);
            else if (text.equals(Groups.OVER)) groups.hear(player, look);
            else if (text.startsWith(MAP)) shown(player, text.substring(MAP.length()), look);
            else if (!contacts.blocks(player)) phone.airdrop.signal(false, player, text, look);
        }

        @Override
        public void over(String player, String id, boolean fine) {
            if (phone.airdrop.over(id, fine)) return;
            Line line = talk(player).line(id);
            if (line == null) groups.state(player, id, fine);
            if (line == null) return;
            line.state = fine ? Far.State.ARRIVED : Far.State.LOST;
            if (fine && line.shot != null) media.sent(line.shot);
            touch(talk(player));
        }
    }

    // ---------------------------------------------------------------- places

    private static final String MAP = "[oPhone] Map ";
    /** Pictures of the map that were here before the message they belong to. */
    private final Map<String, byte[]> maps = new LinkedHashMap<>();

    /** Shows somebody what a place looks like that they've just been told, if there's more room than in a message. */
    void show(String player, String text, byte @Nullable [] map) {
        if (map != null && handoff.reaches(player)) handoff.tell(player, MAP + text, map);
    }

    private void shown(String player, String text, byte[] map) {
        if (contacts.blocks(player) || map.length == 0 || Pin.read(text) == null) return;
        List<Talk> in = new ArrayList<>(talks.values());
        in.add(all);
        for (Talk talk : in) {
            for (Line line : talk.lines.reversed()) {
                if (System.currentTimeMillis() - line.time > 30_000) break;
                if (line.mine || line.map != null || !line.from.equals(player) || !line.text.equals(text)) continue;
                line.map(map);
                touch(talk);
                return;
            }
        }
        if (maps.size() > 20) maps.clear();
        maps.put(player + " " + text, map);
    }

    /** Sends where somebody is. It's in the conversation right away, and on its way once there's a picture of the map there. */
    void send(Talk to, Pin pin) {
        Talk talk = answer(to);
        Line line = line(way(talk), pin.text());
        if (talk.group == null) met(talk, line.way);
        add(talk, line);
        if (line.lost) return;
        if (line.way == Way.FAR) line.state = Far.State.WAITING;
        Glimpse.take(phone.atlas, pin, map -> {
            line.map(map);
            touch(talk);
            if (talk.lines.contains(line)) place(talk, line);
        });
    }

    private void place(Talk talk, Line line) {
        if (talk.group != null) groups.send(talk, line);
        else if (talk.everyone()) everyone.send(line);
        else if (line.way == Way.FAR) write(talk, line);
        else {
            signal(talk.player(), line.text);
            show(talk.player(), line.text, line.map());
        }
    }

    // ---------------------------------------------------------------- calls

    private static final String CALL = "[oPhone] Call";

    /** Which way calls find somebody right now, or null if there's none. */
    Calls.@Nullable Way line(String name) {
        PlayerListEntry here = player(name);
        if (handoff.reaches(name)) return Calls.Way.HERE;
        UUID account = number(name);
        boolean known = real(account) && far.reaches(account) && far.mutual(account);
        if (phone.look().anywhere && far.able() && (here == null || known)) return Calls.Way.FAR;
        return here == null ? null : Calls.Way.WHISPER;
    }

    /** Whether they could be called from here if messages went anywhere. */
    boolean invites(String name) {
        if (Groups.is(name)) {
            Group group = Groups.of(name);
            return group != null && groups.invites(group) && groups.callable(name).stream().allMatch(one -> line(one) == null);
        }
        return !phone.look().anywhere && far.able() && player(name) == null;
    }

    void call(Calls.Way way, String name, byte[] signal) {
        switch (way) {
            case HERE -> handoff.tell(name, CALL, signal);
            case WHISPER -> everyone.whisper(name, Calls.texts(signal), true);
            case FAR -> {
                Runnable lost = () -> phone.calls.lost(signal);
                UUID known = number(name);
                if (known != null) call(known, name, signal, lost);
                else far.find(name, found -> {
                    if (found == null) lost.run();
                    else call(found, name, signal, lost);
                });
            }
        }
    }

    private void call(UUID player, String name, byte[] signal, Runnable lost) {
        // Whoever is called or picked up may say something back. Saying no to somebody doesn't count.
        if (contacts.of(player) == null) {
            callers.put(player, name);
            if (Calls.opens(signal) && reached.add(player)) meet();
        }
        far.call(player, signal, Calls.kept(signal), lost);
    }

    /** From somebody who's somewhere else. While the player isn't in any world, it waits, and then it's one they've missed. */
    private void called(String name, Letter letter) {
        byte[] signal;
        try {
            signal = Base64.getDecoder().decode(letter.text());
        } catch (IllegalArgumentException e) {
            return;
        }
        Runnable hear = () -> phone.calls.hear(Calls.Way.FAR, name, signal, System.currentTimeMillis() - letter.time());
        if (MinecraftClient.getInstance().world == null && Calls.rings(signal)) late.add(hear);
        else hear.run();
    }

    /** Gets a photo, unless it's from a stranger and nobody has asked for it. */
    void fetch(Talk talk, Line line) {
        Media.Shot shot = line.shot;
        if (shot == null || shot.file != null || shot.hidden || line.id == null) return;
        shot.gone = false;
        if (shot.letter == null) {
            media.arrived(line.id, shot, fine -> touch(talk));
            return;
        }
        Letter letter = Letter.read(shot.letter);
        if (letter != null) far.fetch(letter, media.arriving(line.id), fine -> {
            if (fine) media.arrived(line.id, shot, there -> touch(talk));
            else shot.gone = true;
            touch(talk);
        });
    }

    /** How much of a photo has gone or come, from 0 to 1, or -1 if it isn't on its way. */
    float part(Line line) {
        if (line.id == null) return -1;
        // In a group it can be both.
        float far = line.way == Way.HERE ? -1 : this.far.part(line.id);
        return far >= 0 || line.way == Way.FAR ? far : handoff.part(line.id);
    }

    // ---------------------------------------------------------------- what goes out

    /** Which of the server's own ways it is to somebody who's here. */
    private Way plain(String name) {
        return everyone.phones().contains(name) ? Way.PHONE : Way.TEXT;
    }

    /** Which way a message to them goes right now, or null if there's none. */
    @Nullable Way way(Talk talk) {
        if (talk.everyone()) return Way.PHONE;
        if (talk.group != null) return groups.reaches(talk.group) ? Way.PHONE : null;
        boolean here = player(talk.player()) != null, friend = talk.uuid != null && contacts.of(talk.uuid) != null;
        if (phone.look().anywhere && far.able() && (!here || friend && far.reaches(talk.uuid) && far.mutual(talk.uuid))) return Way.FAR;
        return here ? plain(talk.player()) : null;
    }

    /** Whether it goes as an ordinary message, which is green. */
    boolean green(Talk talk) {
        return way(talk) == Way.TEXT;
    }

    /** Whether they could be reached from here if that was turned on. */
    boolean invites(Talk talk) {
        if (talk.group != null) return groups.invites(talk.group);
        return !talk.everyone() && !phone.look().anywhere && far.able() && player(talk.player()) == null;
    }

    void send(String to, String text) {
        send(talk(to), text, null);
    }

    void send(Talk to, String text, @Nullable Line about) {
        String clean = text.strip();
        if (clean.isEmpty()) return;
        Talk talk = answer(to);
        Way way = way(talk);
        if (talk.group != null) {
            Line line = line(way, clean);
            line.about = about == null ? null : about.id;
            add(talk, line);
            if (!line.lost) groups.send(talk, line);
            return;
        }
        met(talk, way);
        if (talk.everyone() || way != Way.TEXT && way != Way.PHONE) {
            Line line = line(way, clean);
            line.about = about == null ? null : about.id;
            add(talk, line);
            if (talk.everyone()) everyone.send(line);
            else write(talk, line);
            return;
        }
        // The game's chat takes less at once than a message can be long.
        for (int parts = 0; !clean.isEmpty() && parts < PARTS; parts++) {
            int end = clean.length();
            if (end > LONGEST) {
                end = clean.lastIndexOf(' ', LONGEST);
                if (end < LONGEST / 2) end = Emoji.cut(clean, LONGEST).length();
            }
            Line line = line(way, clean.substring(0, end).strip());
            add(talk, line);
            signal(talk.player(), line.text);
            clean = clean.substring(end).strip();
        }
    }

    /** Whoever is written to on the same server is in the address book from then on. Somebody from anywhere is only once the player adds them. */
    private void met(Talk talk, @Nullable Way way) {
        if (way != Way.FAR) contacts.met(talk.player());
    }

    private Line line(@Nullable Way way, String text) {
        Line line = new Line(true, me(), text, System.currentTimeMillis());
        line.way = way;
        line.lost = way == null;
        return line;
    }

    private static String me() {
        var player = MinecraftClient.getInstance().player;
        return player == null ? "" : player.getGameProfile().name();
    }

    /** Knows the account of somebody first, if there's only a name. */
    private void account(Talk talk, Runnable then) {
        account(talk.uuid, talk.player(), found -> {
            talk.uuid = found;
            touch(talk);
            then.run();
        });
    }

    /** The same for somebody who's going to be in a group. A server's own numbers aren't accounts. */
    void account(String name, Consumer<@Nullable UUID> then) {
        PlayerListEntry here = player(name);
        if (here != null && !real(here.getProfile().id())) then.accept(null);
        else account(null, name, then);
    }

    private void account(@Nullable UUID player, String name, Consumer<@Nullable UUID> then) {
        if (player == null) {
            player = number(name);
        }
        if (player != null) reach(player, name, then);
        else far.find(name, found -> {
            if (found == null) then.accept(null);
            else reach(found, name, then);
        });
    }

    /** Whoever is written to may answer. */
    private void reach(UUID player, String name, Consumer<@Nullable UUID> then) {
        ContactsLink.Person person = contacts.of(name);
        // A contact whose account wasn't known before.
        if (person != null && !player.equals(person.uuid())) contacts.add(player, name);
        if (contacts.of(player) == null) reached.add(player);
        meet();
        then.accept(player);
    }

    /** Sends a line that's already there. */
    private void write(Talk talk, Line line) {
        if (line.way != Way.FAR) return;
        line.state = Far.State.WAITING;
        account(talk, () -> {
            if (talk.uuid == null) line.state = Far.State.LOST;
            else line.id = far.text(talk.uuid, line.text, line.about, line.map()).id();
            touch(talk);
        });
    }

    /** Sends a photo or a video. It's in the conversation right away, and on its way once it's small enough. */
    void send(Talk to, Path photo) {
        Talk talk = answer(to);
        Line line = line(way(talk), "");
        line.state = line.lost ? null : Far.State.SENDING;
        line.shot = new Media.Shot();
        line.shot.video = VideoLink.is(photo);
        line.shot.wide = 3;
        line.shot.high = 4;
        if (talk.group == null) met(talk, line.way);
        add(talk, line);
        media.prepare(photo, ready -> {
            if (!talk.lines.contains(line)) {
                if (ready != null) media.delete(ready.shot());
                return;
            }
            touch(talk);
            if (ready == null) {
                line.lost = line.shot.gone = true;
                line.state = null;
                return;
            }
            line.shot = ready.shot();
            carry(talk, line, ready.send(), ready.look());
        });
    }

    /** Brings a photo that's already in the conversation on its way. */
    private void carry(Talk talk, Line line, Path from, byte[] look) {
        Media.Shot shot = line.shot;
        Way way = way(talk);
        line.lost = false;
        line.state = Far.State.SENDING;
        if (talk.group != null) {
            line.way = Way.PHONE;
            groups.send(talk, line, from, look);
        } else if (way == Way.FAR) {
            line.way = way;
            account(talk, () -> {
                if (talk.uuid == null) line.state = Far.State.LOST;
                else line.id = far.parcel(talk.uuid, from, shot.video ? Letter.Parcel.Sort.VIDEO : Letter.Parcel.Sort.PHOTO, shot.wide, shot.high, shot.seconds, look).id();
                touch(talk);
            });
        } else if (way != null && !talk.everyone() && handoff.reaches(talk.player())) {
            line.way = Way.HERE;
            line.id = Letter.newId();
            work(() -> {
                try {
                    byte[] what = Files.readAllBytes(from);
                    MinecraftClient.getInstance().execute(() -> handoff.send(talk.player(), line.id, what, shot, look));
                } catch (IOException e) {
                    MinecraftClient.getInstance().execute(() -> {
                        line.state = Far.State.LOST;
                        touch(talk);
                    });
                }
            });
        } else {
            line.lost = true;
            line.state = null;
        }
        touch(talk);
    }

    /** A photo in a group, to those who get it over the server. */
    void over(List<String> to, Line line, Path from, byte[] look) {
        if (to.isEmpty()) return;
        work(() -> {
            try {
                byte[] what = Files.readAllBytes(from);
                MinecraftClient.getInstance().execute(() -> to.forEach(name -> handoff.send(name, line.id, what, line.shot, look)));
            } catch (IOException e) {
                MinecraftClient.getInstance().execute(() -> to.forEach(name -> groups.state(name, line.id, false)));
            }
        });
    }

    /** Whether photos can get to them at all. */
    boolean shows(Talk talk) {
        if (talk.group != null) return groups.shows(talk.group);
        Way way = way(talk);
        return way == Way.FAR || way != null && !talk.everyone() && handoff.reaches(talk.player());
    }

    /** Sends one again that didn't get there. */
    void again(Talk talk, Line line) {
        talk.lines.remove(line);
        line.time = System.currentTimeMillis();
        line.lost = false;
        if (line.shot != null) {
            Path from = line.shot.file == null ? null : line.shot.video ? media.packed(line.shot.file.replace(".mov", "")) : media.file(line.shot.file);
            add(talk, line);
            if (from == null) line.lost = true;
            else carry(talk, line, from, line.shot.look());
        } else if (line.pin() != null) {
            line.way = way(talk);
            line.lost = line.way == null;
            line.state = null;
            add(talk, line);
            if (!line.lost) place(talk, line);
        } else {
            touch(talk);
            Line about = talk.line(line.about);
            send(talk, line.text, about);
        }
    }

    /** As the server's own message, to somebody who's here but can't be reached any other way. */
    void plainly(Talk talk, Line line) {
        talk.lines.remove(line);
        if (line.id != null) far.forget(line.id);
        Line plain = line(plain(talk.player()), Emoji.cut(line.text, LONGEST));
        add(talk, plain);
        signal(talk.player(), plain.text);
    }

    void remove(Talk talk, Line line) {
        talk.lines.remove(line);
        forget(line);
        touch(talk);
    }

    /** Whether something can be stuck onto it, which the other phone has to understand. */
    boolean taps(Line line) {
        return (line.way == Way.FAR || line.states != null) && line.id != null && !line.note && !line.failed();
    }

    /** The same one again takes it off. */
    void tap(Talk talk, Line line, Tap tap) {
        if (!taps(line) || talk.uuid == null && talk.group == null || talk.stranger()) return;
        if (line.taps == null) line.taps = new LinkedHashMap<>();
        boolean off = line.taps.get("") == tap;
        if (off) line.taps.remove("");
        else line.taps.put("", tap);
        if (talk.group != null) groups.tap(talk, line, off ? "" : tap.id());
        else far.react(talk.uuid, line.id, off ? "" : tap.id());
        touch(talk);
    }

    /** The player is writing something, which the other phone shows if it's on the same server. */
    void types(Talk talk) {
        long now = System.currentTimeMillis();
        if (talk.many() || talk.stranger() || now - typed < 3000) return;
        typed = now;
        handoff.types(talk.player());
    }

    private long typed;

    /** Without leaving anything in the conversation. */
    static void signal(String to, String text) {
        ClientPlayNetworkHandler server = MinecraftClient.getInstance().getNetworkHandler();
        if (server != null) server.sendChatCommand("msg " + to + " " + text);
    }

    // ---------------------------------------------------------------- the conversations

    Talk talk(String name) {
        if (name.equals(EVERYONE)) return all;
        Talk talk = talks.computeIfAbsent(name, Talk::new);
        if (talk.group == null && Groups.is(talk.player())) {
            // Something still leads to one that isn't there anymore.
            talk.group = new Group();
            talk.group.left = true;
        }
        if (talk.uuid == null && !talk.stranger()) {
            ContactsLink.Person person = contacts.of(name);
            if (person != null && real(person.uuid())) talk.uuid = person.uuid();
        }
        return talk;
    }

    /** The one with that name, if there is one. */
    @Nullable Talk known(String name) {
        return talks.get(name);
    }

    void put(Talk talk) {
        talks.put(talk.name, talk);
    }

    List<Talk> groups() {
        List<Talk> all = new ArrayList<>();
        for (Talk talk : talks.values()) if (talk.group != null) all.add(talk);
        return all;
    }

    private @Nullable Talk with(UUID player) {
        for (Talk talk : talks.values()) if (player.equals(talk.uuid)) return talk;
        return null;
    }

    private void rename(Talk talk, String name) {
        delete(file(talk));
        phone.notices.remove(App.MESSAGES, talk.name);
        talks.remove(talk.name);
        Talk there = talks.get(name);
        if (there != null) {
            // There was already something from before with that name.
            for (Line line : talk.lines) add(there, line);
            there.unread += talk.unread;
            there.uuid = talk.uuid;
            touch(there);
            return;
        }
        talk.name = name;
        talks.put(name, talk);
        touch(talk);
    }

    void read(Talk talk) {
        if (talk.unread > 0) touch(talk);
        talk.unread = 0;
        phone.notices.remove(App.MESSAGES, talk.name);
        if (talk.uuid == null || talk.stranger()) return;
        List<String> ids = null;
        for (Line line : talk.lines.reversed()) {
            if (line.mine || line.way != Way.FAR || line.id == null) continue;
            if (line.read != 0) break;
            line.read = System.currentTimeMillis();
            if (ids == null) ids = new ArrayList<>();
            ids.add(line.id);
        }
        if (ids == null) return;
        talk.unsaved = true;
        if (phone.look().receipts) far.read(talk.uuid, ids);
    }

    int unread() {
        int unread = all.unread;
        for (Talk talk : talks.values()) if (talk.unread > 0 && tells(talk)) unread += talk.unread;
        return unread;
    }

    /** Everyone, and then everybody by who wrote last. Unknown ones are only in here as long as the player wants to hear of them. */
    List<Talk> all() {
        List<Talk> all = new ArrayList<>(talks.values());
        all.removeIf(talk -> talk.lines.isEmpty() || talk.stranger() && !phone.look().unknownMessages);
        all.sort(Comparator.comparingLong(talk -> -talk.last()));
        all.addFirst(this.all);
        return all;
    }

    /** Whoever isn't a contact and has written from somewhere else. */
    List<Talk> strangers() {
        List<Talk> all = new ArrayList<>();
        for (Talk talk : talks.values()) if (talk.stranger() && (talk.group == null || !talk.lines.isEmpty())) all.add(talk);
        all.sort(Comparator.comparingLong(talk -> -talk.last()));
        return all;
    }

    /** Everybody the player has written to on a server. */
    List<String> written() {
        return talks.values().stream().filter(talk -> !talk.stranger() && talk.group == null && talk.lines.stream().anyMatch(line -> line.mine && line.way != Way.FAR)).map(talk -> talk.name).toList();
    }

    void pin(Talk talk) {
        talk.pinned = !talk.pinned;
        touch(talk);
    }

    void mute(Talk talk) {
        talk.muted = !talk.muted;
        touch(talk);
    }

    void mark(Talk talk) {
        if (talk.unread > 0) read(talk);
        else talk.unread = 1;
        touch(talk);
    }

    void delete(Talk talk) {
        for (Line line : talk.lines) forget(line);
        talk.lines.clear();
        talk.unread = 0;
        talk.pinned = talk.muted = false;
        phone.notices.remove(App.MESSAGES, talk.name);
        touch(talk);
        // The others go on writing in a group, and it's still the same one then.
        if (talk.everyone() || talk.group != null && talk.group.known && !talk.group.left && !talk.stranger()) return;
        talks.remove(talk.name);
        delete(file(talk));
    }

    /** A stranger is a contact now, so everything they've sent may be seen, and they may know that it's here. */
    Talk accept(Talk talk) {
        if (!talk.stranger()) return talk;
        Letter.Member by = talk.group == null ? null : talk.group.by;
        if (by != null) contacts.add(by.player(), by.name());
        else if (talk.group == null) contacts.add(talk.uuid, talk.player());
        return open(talk);
    }

    /** Everything they've sent may be seen. */
    private Talk open(Talk talk) {
        rename(talk, talk.player());
        Talk known = talk(talk.player());
        List<String> ids = new ArrayList<>();
        for (Line line : known.lines) {
            if (line.mine || line.id == null || line.way != Way.FAR) continue;
            ids.add(line.id);
            if (line.shot != null && line.shot.hidden) {
                line.shot.hidden = false;
                fetch(known, line);
            }
        }
        if (known.uuid != null) far.arrived(known.uuid, ids);
        meet();
        return known;
    }

    void block(Talk talk) {
        Letter.Member by = talk.group == null ? null : talk.group.by;
        if (by != null) contacts.block(by.player(), by.name());
        else if (talk.group == null) contacts.block(talk.uuid, talk.player());
        delete(talk);
        meet();
    }

    // ---------------------------------------------------------------- the others

    static List<String> names() {
        ClientPlayNetworkHandler server = MinecraftClient.getInstance().getNetworkHandler();
        if (server == null) return List.of();
        List<String> names = new ArrayList<>();
        for (PlayerListEntry one : server.getPlayerList()) names.add(one.getProfile().name());
        return names;
    }

    /** Everybody else on the server, by name. */
    static List<PlayerListEntry> others() {
        ClientPlayNetworkHandler server = MinecraftClient.getInstance().getNetworkHandler();
        if (server == null) return List.of();
        List<PlayerListEntry> others = new ArrayList<>(server.getListedPlayerListEntries());
        others.removeIf(one -> one.getProfile().id().equals(server.getProfile().id()));
        others.sort(Comparator.comparing(one -> one.getProfile().name(), String.CASE_INSENSITIVE_ORDER));
        return others;
    }

    static @Nullable PlayerListEntry player(String name) {
        ClientPlayNetworkHandler server = MinecraftClient.getInstance().getNetworkHandler();
        return server == null ? null : server.getPlayerListEntry(name);
    }

    // ---------------------------------------------------------------- remembering

    private void work(Runnable what) {
        try {
            work.execute(what);
        } catch (RejectedExecutionException ignored) {
            // The game is closing.
        }
    }

    private Path file(Talk talk) {
        return folder.resolve("talks").resolve((talk.stranger() ? "stranger-" : "") + (talk.group == null ? OPhone.clean(talk.player()) : "group-" + talk.group.id) + ".json");
    }

    private void delete(Path file) {
        work(() -> {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't delete a conversation: {}", e.getClass().getSimpleName());
            }
        });
    }

    private void load() {
        Path from = folder.resolve("talks");
        if (!Files.isDirectory(from)) return;
        try (Stream<Path> files = Files.list(from)) {
            for (Path file : files.filter(one -> one.getFileName().toString().endsWith(".json")).toList()) {
                Talk talk = Kept.read(file, Talk.class);
                // Copies that a cloud makes have other names than what's in them.
                if (talk == null || talk.lines == null || talk.name == null || talk.name.isEmpty() || talk.everyone()) continue;
                if (Groups.is(talk.player()) != (talk.group != null) || talk.group != null && (talk.group.broken() || !talk.player().equals(Groups.MARK + talk.group.id)) || !file(talk).equals(file)) continue;
                talk.lines = new ArrayList<>(talk.lines);
                talk.lines.removeIf(line -> line == null || line.broken());
                // Whatever was on its way over a server, or wasn't even ready for that when the game was closed, never got there.
                for (Line line : talk.lines) if (line.state == Far.State.SENDING && (line.way == Way.HERE || line.id == null)) line.state = Far.State.LOST;
                talks.put(talk.name, talk);
            }
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't read the messages: {}", e.getClass().getSimpleName());
        }
    }

    /** @param world the folder for the world or server that's been joined, or null after leaving */
    void enter(@Nullable Path world) {
        handoff.clear();
        groups.clear();
        phone.airdrop.clear();
        save();
        everyone.enter(world);
        all = new Talk(EVERYONE);
        for (Talk talk : talks.values()) talk.types = 0;
        file = world == null ? null : world.resolve("messages.json");
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            Map<String, Talk> read = GSON.fromJson(Files.readString(file), new TypeToken<LinkedHashMap<String, Talk>>() {
            }.getType());
            if (read != null) read.forEach((name, talk) -> {
                // Without a name it's the server's chat, which used to be in here.
                if (talk == null || talk.lines == null || name.isEmpty()) return;
                Talk back = talk(name);
                // Every world used to have its own ones with everybody.
                Set<String> there = new HashSet<>();
                for (Line line : back.lines) there.add(line.time + line.text);
                for (Line line : talk.lines) if (line != null && !line.broken() && there.add(line.time + line.text)) {
                    if (back.everyone()) back.lines.add(line);
                    else add(back, line);
                }
                if (back.everyone()) back.unread = talk.unread;
                else all.unsaved = true;
            });
        } catch (IOException | JsonParseException e) {
            OPhone.LOG.warn("oPhone couldn't read the messages: {}", e.getClass().getSimpleName());
        }
    }

    /** Only the conversations that have changed, and never on the game's own thread. */
    void save() {
        everyone.save();
        for (Talk talk : talks.values()) {
            if (!talk.unsaved || talk.lines.isEmpty() && (talk.group == null || !talk.group.known)) continue;
            talk.unsaved = false;
            var what = GSON.toJsonTree(talk);
            Path to = file(talk);
            work(() -> Kept.write(to, what));
        }
        if (!all.unsaved || file == null) return;
        all.unsaved = false;
        var what = GSON.toJsonTree(Map.of(EVERYONE, all));
        Path to = file;
        work(() -> Kept.write(to, what));
    }

    /** The game closes. */
    void close() {
        save();
        far.close();
        work.shutdown();
        try {
            if (!work.awaitTermination(1, TimeUnit.SECONDS)) work.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
