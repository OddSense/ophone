package com.studiobing.ophone;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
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
 * The conversations. There are two ways for a message, and each one only ever goes one of them:
 * <ul>
 * <li>to anybody who has a phone, from anywhere, see {@link Far}. Somebody on the same server only gets it that way once it's sure that it gets
 * through, which is when their phone has answered before;
 * <li>to anybody else on the same server as one of the server's own private messages, so it also works with players who don't have the mod, and on every
 * server, see {@link Phones}.
 * </ul>
 * To a group it goes to each one in it, one of these ways, see {@link Groups}.
 * <p>
 * They're the same in every world, like on any phone.
 */
public final class Chats {
    /** Every world used to have a conversation with all the phones on it, by this name. They're still in the files, but nothing shows them. */
    private static final String EVERYONE = "*";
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
        /** What it does when somebody sees it for the first time, and whether that was. */
        @Nullable Effect effect;
        boolean played;
        /** What it said before it was changed, the oldest first. */
        @Nullable List<String> before;
        /** It was taken back, and this is only what's left of it. */
        boolean unsent;
        /** Something to choose from, or the game that it's a turn of. */
        @Nullable Poll poll;
        @Nullable Match match;
        /** Where it is on the one that it's about, if it's a sticker that was put there. */
        Extra.@Nullable Spot on;
        private transient byte @Nullable [] seen;
        /** When the ink on it was last wiped away, and whether somebody wants to see what it said before. */
        transient long clear;
        transient boolean past;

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
            if (poll != null && poll.broken()) poll = null;
            if (match != null && (match.kind == null || match.id == null || match.state == null || !MatchCard.fine(match))) match = null;
            if (before != null) before.removeIf(java.util.Objects::isNull);
            return from == null || text == null || taps != null && (taps.containsKey(null) || taps.containsValue(null));
        }
    }

    /** One that's going to be sent later. */
    static final class Later {
        long due;
        String text;
        /** Where the photos and stickers are that go along. */
        List<String> photos = new ArrayList<>();
        @Nullable String about;
        @Nullable Effect effect;
        /** What it looks like until then. */
        transient @Nullable Line line;

        String words() {
            Pin pin = Pin.read(text);
            String words = pin != null ? pin.name() == null ? pin.at() : pin.name() : text;
            return photos.isEmpty() ? words : (words.isEmpty() ? "" : words + "\n") + (photos.size() == 1 ? say("one_photo", 1) : say("photos_number", photos.size()));
        }

        private static String say(String key, Object... with) {
            return Canvas.say(key, with);
        }

        Later(String text, long due) {
            this.text = text;
            this.due = due;
        }
    }

    static final class Talk {
        String name;
        @Nullable UUID uuid;
        /** What it is if there are several others in it. */
        @Nullable Group group;
        List<Line> lines = new ArrayList<>();
        /** What's still to be sent, in that order. */
        List<Later> later = new ArrayList<>();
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

    /** The game's own way to the others. */
    private static final class Server implements Phones.Post, Handoff.Wire {
        private @Nullable Phones phones;

        @Override
        public boolean relays() {
            return takes(Relay.Say.ID);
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
            return takes(Relay.Pass.ID) && phones != null && phones.here().contains(player);
        }

        @Override
        public void send(String player, byte[] what) {
            ClientPlayNetworking.send(new Relay.Pass(player, what));
        }
    }

    private final Phone phone;
    final Phones phones;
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
    /** What's left in the file of a world once its conversations are with the others, and that file. */
    private @Nullable JsonObject rest;
    private @Nullable Path file;
    /** What came in while there was no world to show it in. */
    private final List<Runnable> late = new ArrayList<>();

    Chats(Phone phone) {
        this(phone, new Server());
    }

    private Chats(Phone phone, Server server) {
        this(phone, server, server);
        server.phones = phones;
    }

    Chats(Phone phone, Phones.Post post, Handoff.Wire wire) {
        this.phone = phone;
        phones = new Phones(post);
        folder = phone.settings.folder().resolve("messages");
        contacts = new ContactsLink(phone);
        media = new Media(phone, folder.resolve("photos"));
        groups = new Groups(phone, this, folder.resolve("groups"));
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
        if (phone.profiles != null) phone.profiles.connect(account);
        if (phone.backdrops != null) phone.backdrops.connect(account);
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
        phones.tick();
        handoff.tick();
        if (waits != null) waits.run();
        if (client.world == null) return;
        boolean second = ticks++ % 20 == 0;
        phone.signals.next();
        for (var player : client.world.getPlayers()) {
            if (player == client.player) continue;
            phone.signals.see(player.getUuid(), (player.getDataTracker().get(PlayerLikeEntityAccessor.ophone$parts()) & Phones.MARK) != 0);
            Boolean has = second ? phone.signals.has(player.getUuid()) : null;
            if (has != null) phones.knows(player.getGameProfile().name(), has);
        }
        if (!second) return;
        meet();
        for (Runnable one : late) one.run();
        late.clear();
        due();
        unanswered();
        groups.photos.tick();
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
        if (talk.group != null) return talk.stranger();
        if (contacts.of(talk.player()) != null || talk.uuid != null && (contacts.of(talk.uuid) != null || reached.contains(talk.uuid))) return false;
        return talk.stranger() || !wrote(talk) && !phone.calls.called(talk.name);
    }

    boolean unknown(String player) {
        if (Groups.is(player) || contacts.of(player) != null) return false;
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
        return new SyncedClientOptions(of.language(), of.viewDistance(), of.chatVisibility(), of.chatColorsEnabled(), OPhone.phone() == null || OPhone.phone().signals.marked() ? of.playerModelParts() | Phones.MARK : of.playerModelParts(), of.mainArm(), of.filtersText(),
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
        if (phone.lines.signal(said.mine, said.name, said.text) || phone.calls.signal(said.mine, said.name, said.text) || phone.airdrop.signal(said.mine, said.name, said.text, new byte[0]) || groups.signal(said.mine, said.name, said.text)) return true;
        if (Phones.before(said.text)) {
            if (!said.mine) phones.knows(said.name, true);
            return true;
        }
        // Phones before 0.33.0 send the turns of their games as an ordinary message, and games are only for phones.
        Line line = said(said);
        return line != null && line.match != null;
    }

    /** An ordinary private message, from or to somebody. @return what has come into the conversation, or null if it was there already */
    @Nullable Line said(Said said) {
        Talk talk = talk(said.name);
        if (said.mine && sure(talk, said.text)) return null;
        Line line = new Line(said.mine, said.name, said.text, System.currentTimeMillis());
        line.way = plain(said.name);
        if (!said.mine) expected(line, ref(line));
        words(line, said.text);
        add(talk, line);
        if (!said.mine) news(talk, ContactsLink.title(said.name), words(line));
        return line;
    }

    void news(Talk talk, String title, String text) {
        touch(talk);
        if (phone.reading(talk.name)) {
            phone.tones.received();
            return;
        }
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
        if (line.shot != null) {
            if (line.shot.speech != null && line.shot.file != null && phone.voices.has(media.file(line.shot.file))) phone.voices.unload();
            media.delete(line.shot);
        }
        if (line.mine && line.id != null) far.forget(line.id);
    }

    /** Whatever other phones say from anywhere. */
    private final class Away implements Far.Ear {
        @Override
        public void letter(Letter letter, @Nullable String name, boolean friend) {
            if (contacts.blocks(letter.from()) || phone.airdrop.takes(letter)) return;
            if (letter.kind() == Letter.Kind.REPORT) {
                ContactsLink.Person known = contacts.of(letter.from());
                String called = known != null ? known.name() : name != null ? name : called(letter.from());
                if (called != null && Contacts.PLAYER.matcher(called).matches()) phone.reports.hear(letter, called, friend);
                return;
            }
            ContactsLink.Person person = contacts.of(letter.from());
            if (letter.kind() == Letter.Kind.SIGN) {
                // Only from friends. Nobody else gets to tell this phone where they are.
                if (person != null) phone.lines.letter(person.name(), letter);
                return;
            }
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
            Media.Speech speech = letter.parcel() == null ? null : Media.Speech.of(letter.parcel().sort());
            if (speech == Media.Speech.MAIL || speech == Media.Speech.GREETING) {
                String called = person != null ? person.name() : name != null ? name : called(letter.from());
                if (called != null && Contacts.PLAYER.matcher(called).matches() && letter.group() == null) phone.voicemail.letter(called, letter, speech);
                return;
            }
            if (letter.group() != null) {
                String called = person != null ? person.name() : name != null ? name : called(letter.from());
                if (called != null && Contacts.PLAYER.matcher(called).matches()) groups.hear(letter, new Letter.Member(letter.from(), called), person != null);
                return;
            }
            Talk talk = with(letter.from());
            if (letter.kind() == Letter.Kind.EDIT || letter.kind() == Letter.Kind.UNSENT || letter.kind() == Letter.Kind.VOTE) {
                change(talk, letter, talk == null ? "" : talk.player());
                return;
            }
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
            if (phone.airdrop.state(id, state) || phone.reports.state(id, state) || phone.voicemail.state(id, state)) return;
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
        // Larger than anybody could say in that time.
        if (letter.parcel() != null && letter.parcel().sort() == Letter.Parcel.Sort.VOICE && letter.parcel().size() > Packed.most(Packed.NOTE) + 64) return;
        Line line = new Line(false, from, letter.text(), Math.min(letter.time(), System.currentTimeMillis()));
        line.way = Way.FAR;
        line.id = letter.id();
        line.about = letter.about();
        if (line.pin() != null) line.map(letter.view());
        Extra extra = Extra.read(letter.more());
        Letter.Parcel parcel = letter.parcel();
        if (parcel != null) {
            Media.Shot shot = line.shot = new Media.Shot();
            shot.video = parcel.sort() == Letter.Parcel.Sort.VIDEO;
            shot.speech = Media.Speech.of(parcel.sort());
            shot.wide = parcel.wide();
            shot.high = parcel.high();
            shot.seconds = parcel.seconds();
            shot.look = Base64.getEncoder().encodeToString(parcel.look());
            shot.letter = letter.json();
            shot.hidden = talk.stranger();
        }
        extra.into(line);
        line.on = extra.on();
        words(line, line.text);
        add(talk, line);
        List<Letter> changes = early.remove(line.id);
        if (changes != null) for (Letter one : changes) if (one.from().equals(letter.from())) change(talk, line, one, from);
        if (line.unsent) return;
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
        if (line.note) return line.text;
        String[] post = line.shot != null ? null : Feed.linked(line.text);
        if (line.effect == Effect.INK && !line.mine) return Canvas.say("sent_with", Effect.INK.title());
        if (line.poll != null) return line.poll.title.isEmpty() ? Canvas.say("poll") : Canvas.say("poll") + ": " + line.poll.title;
        if (line.match != null) return line.match.kind.title();
        if (line.shot != null && line.shot.sticker) return Canvas.say("sticker");
        return post != null ? Canvas.say(post[2].equals("live") ? "cubit.live_by" : "cubit.post_by", post[0]) : line.pin() != null ? line.pin().title() : line.shot == null ? line.text : Canvas.say(line.shot.speech != null ? "voice_message" : line.shot.video ? "a_video" : "a_photo");
    }

    /** What comes over the server from phone to phone. */
    private final class Near implements Handoff.Ear {
        @Override
        public void types(String player) {
            if (!contacts.blocks(player)) talk(player).types = System.currentTimeMillis();
        }

        @Override
        public void got(String player, String id, Media.Shot shot, byte[] what) {
            if (contacts.blocks(player) || phone.airdrop.takes(player, id, shot, what) || phone.voicemail.takes(player, id, shot, what)) return;
            Talk in = groups.coming(player, id), talk = in == null ? talk(player) : in;
            if (talk.line(id) != null) return;
            Line line = new Line(false, player, "", System.currentTimeMillis());
            line.way = Way.HERE;
            line.id = id;
            line.shot = shot;
            shot.hidden = contacts.of(player) == null;
            expected(line, id);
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
            else if (text.startsWith(Groups.PHOTO)) groups.picture(player, text.substring(Groups.PHOTO.length()), look);
            else if (text.startsWith(MAP)) shown(player, text.substring(MAP.length()), look);
            else if (!contacts.blocks(player) && !phone.lines.signal(false, player, text)) phone.airdrop.signal(false, player, text, look);
        }

        @Override
        public void over(String player, String id, boolean fine) {
            if (phone.airdrop.over(id, fine) || phone.voicemail.over(id, fine)) return;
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
        for (Talk talk : talks.values()) {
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
        phone.tones.sent();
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

    /** Which way something that was said gets to a player's phone right now, or null if there's none. The game's own messages have no room for it. */
    Calls.@Nullable Way speaks(String name) {
        Calls.Way way = Groups.is(name) ? null : line(name);
        return way == Calls.Way.WHISPER ? null : way;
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
            case WHISPER -> phones.whisper(name, Calls.texts(signal), true);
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

    /** Plays a voice message, or stops it for a moment. The ones right after it that nobody has heard follow on their own. */
    void listen(Talk talk, Line line) {
        phone.voices.toggle(media.file(line.shot.file), () -> {
            int next = talk.lines.indexOf(line) + 1;
            Line after = next <= 0 || next >= talk.lines.size() ? null : talk.lines.get(next);
            if (after != null && !after.mine && after.shot != null && after.shot.speech != null && after.shot.file != null && !after.shot.heard && !after.shot.hidden) listen(talk, after);
        });
        if (line.shot.heard) return;
        line.shot.heard = true;
        touch(talk);
    }

    /** Puts the words of a voice message below it, if this phone can find out what they are. */
    void understand(Talk talk, Line line) {
        Media.Shot shot = line.shot;
        if (shot.file == null || shot.hidden || shot.said != null) return;
        phone.voices.understand(media.file(shot.file), words -> {
            shot.said = words;
            line.rows = null;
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
        return phones.here().contains(name) ? Way.PHONE : Way.TEXT;
    }

    /** Which way a message to them goes right now, or null if there's none. */
    @Nullable Way way(Talk talk) {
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
        return !phone.look().anywhere && far.able() && player(talk.player()) == null;
    }

    void send(String to, String text) {
        send(talk(to), text, null);
    }

    void send(Talk to, String text, @Nullable Line about) {
        send(to, text, about, line -> {
        });
    }

    /** @param more what the message has besides its words */
    void send(Talk to, String text, @Nullable Line about, Consumer<Line> more) {
        String clean = text.strip();
        if (clean.isEmpty()) return;
        phone.tones.sent();
        Talk talk = answer(to);
        Way way = way(talk);
        if (talk.group != null) {
            Line line = line(way, clean);
            line.about = about == null ? null : about.id;
            more.accept(line);
            words(line, clean);
            add(talk, line);
            if (!line.lost) groups.send(talk, line);
            return;
        }
        met(talk, way);
        if (way != Way.TEXT && way != Way.PHONE) {
            Line line = line(way, clean);
            line.about = about == null ? null : about.id;
            more.accept(line);
            words(line, clean);
            add(talk, line);
            write(talk, line);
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
            if (parts == 0) {
                if (way == Way.PHONE) more.accept(line);
                words(line, clean);
            }
            add(talk, line);
            beside(talk.player(), line);
            signal(talk.player(), line.text);
            clean = clean.substring(end).strip();
        }
    }

    /** How long the other phone has to say that a turn is there, in milliseconds. */
    private static final int ANSWERS = 20_000;
    /** What it says then, next to the number of that turn. Phones from before never do. */
    private static final String THERE = "{\"there\":1}";

    private record Turn(Talk talk, Line line) {
    }

    /** The ones that nobody has said anything about yet. */
    private final List<Turn> turns = new ArrayList<>();

    /**
     * Sends a turn of a game. Those only go from phone to phone: on a server without oPhone an ordinary message would be in the chat of both players, and
     * somebody without a phone couldn't do anything with it.
     */
    void play(Talk to, Match match) {
        String text = Canvas.say("game.turn", match.kind.title(), match.turn);
        Talk talk = answer(to);
        Way way = way(talk);
        if (talk.group != null || way == Way.FAR) {
            send(talk, text, null, line -> line.match = match);
            return;
        }
        phone.tones.sent();
        Line line = line(way == Way.TEXT ? null : way, text);
        line.id = Letter.newId();
        line.match = match;
        add(talk, line);
        if (line.lost) return;
        met(talk, way);
        boolean goes = groups.aside(talk.player(), new Letter(line.id, line.time, NOBODY, NOBODY, Letter.Kind.TEXT, text, null, null, List.of(), null, null, Extra.text(line)));
        line.state = goes ? Far.State.SENDING : Far.State.LOST;
        if (goes) turns.add(new Turn(talk, line));
    }

    /** A turn from a phone on the same server. */
    private void played(String from, Letter letter) {
        Match match = Extra.read(letter.more()).match();
        if (match == null) return;
        groups.aside(from, new Letter(letter.id(), System.currentTimeMillis(), NOBODY, NOBODY, Letter.Kind.MORE, "", null, letter.id(), List.of(), null, null, THERE));
        Talk talk = talk(from);
        if (talk.line(letter.id()) != null) return;
        Line line = new Line(false, from, letter.text(), System.currentTimeMillis());
        line.way = Way.PHONE;
        line.id = letter.id();
        line.match = match;
        add(talk, line);
        news(talk, ContactsLink.title(from), words(line));
    }

    /** One of the player's turns has got there. */
    private void there(String who, String id) {
        Talk talk = talks.get(who);
        Line line = talk == null ? null : talk.line(id);
        if (line == null || !line.mine || line.match == null || line.way == Way.FAR) return;
        line.state = Far.State.ARRIVED;
        touch(talk);
    }

    /** Whoever has a phone that doesn't know this way, or none anymore, never says anything. */
    private void unanswered() {
        long now = System.currentTimeMillis();
        turns.removeIf(turn -> {
            if (turn.line.state != Far.State.SENDING) return true;
            if (now - turn.line.time < ANSWERS) return false;
            turn.line.state = Far.State.LOST;
            touch(turn.talk);
            return true;
        });
    }

    void ask(Talk to, Poll poll) {
        send(to, poll.text(), null, line -> line.poll = poll);
    }

    /** The message with the newest turn of a game. */
    static @Nullable Line turn(Talk talk, String match) {
        Line newest = null;
        for (Line line : talk.lines) if (line.match != null && line.match.id.equals(match) && (newest == null || line.match.turn >= newest.match.turn)) newest = line;
        return newest;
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

    /** The player's own name. */
    static String me() {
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
            else line.id = far.text(talk.uuid, line.text, line.about, line.map(), Extra.text(line)).id();
            touch(talk);
        });
    }

    /** Sends a photo or a video. It's in the conversation right away, and on its way once it's small enough. */
    void send(Talk to, Path photo) {
        send(to, photo, null);
    }

    /** Photos and stickers first, and then the words, which would be faster than they are. */
    void send(Talk to, List<Path> photos, String text, @Nullable Line about, @Nullable Effect effect) {
        boolean words = !text.isBlank();
        for (int i = 0; i < photos.size(); i++) {
            if (phone.stickers.is(photos.get(i))) stick(to, photos.get(i), null, null);
            else send(to, photos.get(i), words || i < photos.size() - 1 ? null : effect);
        }
        if (!words) return;
        Runnable send = () -> send(to, text, about, line -> line.effect = effect);
        if (photos.isEmpty()) send.run();
        else media.after(send);
    }

    void send(Talk to, Path photo, @Nullable Effect effect) {
        phone.tones.sent();
        Talk talk = answer(to);
        Line line = line(way(talk), "");
        line.state = line.lost ? null : Far.State.SENDING;
        line.shot = new Media.Shot();
        line.shot.video = VideoLink.is(photo);
        line.shot.wide = 3;
        line.shot.high = 4;
        line.effect = effect;
        if (talk.group == null) met(talk, line.way);
        add(talk, line);
        media.prepare(photo, ready -> ready(talk, line, ready));
    }

    /** Sends something that was said the same way. */
    void speak(Talk to, Path recording, int seconds, byte[] waves) {
        phone.tones.sent();
        Talk talk = answer(to);
        Line line = line(way(talk), "");
        line.state = line.lost ? null : Far.State.SENDING;
        Media.Shot shot = line.shot = new Media.Shot();
        shot.speech = Media.Speech.NOTE;
        shot.wide = shot.high = 1;
        shot.seconds = seconds;
        shot.look = Base64.getEncoder().encodeToString(waves);
        if (talk.group == null) met(talk, line.way);
        add(talk, line);
        media.speech(recording, Media.Speech.NOTE, ready -> ready(talk, line, ready));
    }

    /** It's small enough now, or can't be sent at all. */
    private void ready(Talk talk, Line line, Media.@Nullable Ready ready) {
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
                else line.id = far.parcel(talk.uuid, from, shot.sort(), shot.wide, shot.high, shot.seconds, look, line.about, Extra.text(line, line.on)).id();
                touch(talk);
            });
        } else if (way != null && handoff.reaches(talk.player())) {
            line.way = Way.HERE;
            line.id = Letter.newId();
            beside(talk.player(), line);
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
        return way == Way.FAR || way != null && handoff.reaches(talk.player());
    }

    /** Sends one again that didn't get there. */
    void again(Talk talk, Line line) {
        talk.lines.remove(line);
        line.time = System.currentTimeMillis();
        line.lost = false;
        if (line.shot != null) {
            Path from = line.shot.file == null ? null : line.shot.video || line.shot.speech != null ? media.packed(line.shot.file.replaceAll("\\.\\w+$", "")) : media.file(line.shot.file);
            add(talk, line);
            if (from == null) line.lost = true;
            else carry(talk, line, from, line.shot.look());
        } else if (line.pin() != null) {
            line.way = way(talk);
            line.lost = line.way == null;
            line.state = null;
            add(talk, line);
            if (!line.lost) place(talk, line);
        } else if (line.match != null) {
            touch(talk);
            play(talk, line.match);
        } else {
            touch(talk);
            Line about = talk.line(line.about);
            send(talk, line.text, about, again -> {
                again.effect = line.effect;
                again.poll = line.poll;
            });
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

    // ---------------------------------------------------------------- more than words

    /** For how long a message can be changed and taken back, as on an iPhone, and a little more for the way to the other phone. */
    private static final long CHANGES = 15 * 60_000, BACK = 2 * 60_000, GRACE = 60_000;
    private static final int TIMES = 5;

    /** What has come in about messages that aren't here yet, by their numbers. */
    private final Map<String, List<Letter>> early = new LinkedHashMap<>();

    private record Expected(@Nullable String about, @Nullable String more) {
    }

    /** What messages have besides their words, or are about, that are about to come in over the server. */
    private final Map<String, Expected> expected = new LinkedHashMap<>();

    void expect(String from, String ref, @Nullable String about, @Nullable String more) {
        if (more == null && about == null) return;
        if (expected.size() > 60) expected.clear();
        expected.put(from + " " + ref, new Expected(about, more));
    }

    private void expected(Line line, String ref) {
        Expected what = expected.remove(line.from + " " + ref);
        if (what == null) return;
        Extra extra = Extra.read(what.more);
        extra.into(line);
        line.on = extra.on();
        if (line.shot != null) line.about = what.about;
    }

    /** Some words do something on their own. */
    private static void words(Line line, String text) {
        if (line.effect == null && line.poll == null && line.match == null && line.shot == null) line.effect = Effect.said(text);
    }

    /** Whether the other phone understands more than words. */
    boolean rich(Talk talk) {
        Way way = talk.stranger() ? null : way(talk);
        return way == Way.PHONE || way == Way.FAR;
    }

    /** Which message it is, for both phones. The server's own ones have no number, so it's made out of what they said at first. */
    static String ref(Line line) {
        if (line.id != null) return line.id;
        try {
            byte[] all = java.security.MessageDigest.getInstance("SHA-256").digest((line.before == null || line.before.isEmpty() ? line.text : line.before.getFirst()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(all, 0, 16);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The newest one that it can be. */
    static @Nullable Line find(Talk talk, @Nullable String ref) {
        if (ref == null) return null;
        Line line = talk.line(ref);
        if (line != null) return line;
        for (Line one : talk.lines.reversed()) if (one.id == null && !one.note && ref(one).equals(ref)) return one;
        return null;
    }

    private static final UUID NOBODY = new UUID(0, 0);

    private static Letter letter(Letter.Kind kind, String about, String text, @Nullable String more) {
        return new Letter(Letter.newId(), System.currentTimeMillis(), NOBODY, NOBODY, kind, text, null, about, List.of(), null, null, more);
    }

    /** Sends what the next message on this server has besides its words, just before it. */
    private void beside(String player, Line line) {
        String more = Extra.text(line, line.on);
        if (more == null && (line.shot == null || line.about == null)) return;
        groups.aside(player, new Letter(ref(line), System.currentTimeMillis(), NOBODY, NOBODY, Letter.Kind.MORE, "", null, line.about == null ? ref(line) : line.about, List.of(), null, null, more));
    }

    /** From a phone on the same server, for the conversation with it. */
    void aside(String from, Letter letter) {
        if (contacts.blocks(from)) return;
        if (letter.kind() == Letter.Kind.TEXT) played(from, letter);
        else if (letter.kind() == Letter.Kind.MORE && THERE.equals(letter.more())) there(from, letter.id());
        else if (letter.kind() == Letter.Kind.MORE) expect(from, letter.id(), letter.id().equals(letter.about()) ? null : letter.about(), letter.more());
        else if (letter.kind() == Letter.Kind.EDIT || letter.kind() == Letter.Kind.UNSENT || letter.kind() == Letter.Kind.VOTE) change(talk(from), letter, from);
    }

    /** Somebody has changed one of theirs, or has chosen something. */
    void change(@Nullable Talk talk, Letter letter, String from) {
        Line line = talk == null ? null : find(talk, letter.about());
        if (line != null) {
            change(talk, line, letter, from);
            return;
        }
        // The newest ones can come in first.
        if (early.size() > 200) early.clear();
        early.computeIfAbsent(letter.about(), one -> new ArrayList<>()).add(letter);
    }

    private void change(Talk talk, Line line, Letter letter, String from) {
        long after = letter.time() - line.time;
        boolean theirs = !line.mine && !line.note && line.from.equals(from);
        switch (letter.kind()) {
            case EDIT -> {
                if (theirs && !letter.text().isEmpty() && after < CHANGES + GRACE && plain(line)) edited(line, letter.text());
            }
            case UNSENT -> {
                if (!theirs || after > BACK + GRACE) return;
                int at = talk.lines.indexOf(line), left = talk.lines.size() - at;
                if (talk.unread >= left && at >= 0) talk.unread--;
                unsent(line, Canvas.say("unsent_by", ContactsLink.title(from)));
                if (talk.unread == 0) phone.notices.remove(App.MESSAGES, talk.name);
            }
            case VOTE -> {
                if (line.poll == null) return;
                String more = letter.more();
                if (more != null) try {
                    var choice = com.google.gson.JsonParser.parseString(more).getAsJsonObject();
                    line.poll.add(choice.get("id").getAsString(), Letter.clean(choice.get("text").getAsString()));
                } catch (RuntimeException ignored) {
                    // Nothing a phone would send.
                }
                line.poll.vote(from, letter.text());
            }
            default -> {
                return;
            }
        }
        touch(talk);
    }

    /** Whether it's nothing but words. */
    private static boolean plain(Line line) {
        return !line.note && line.shot == null && line.poll == null && line.match == null && line.pin() == null && Feed.linked(line.text) == null;
    }

    private static void edited(Line line, String text) {
        if (line.before == null) line.before = new ArrayList<>();
        if (line.before.size() >= TIMES || text.equals(line.text)) return;
        line.before.add(line.text);
        line.text = text;
        line.rows = null;
    }

    private void unsent(Line line, String note) {
        forget(line);
        line.note = line.unsent = true;
        line.text = note;
        line.rows = null;
        line.before = null;
        line.shot = null;
        line.taps = null;
        line.effect = null;
        line.poll = null;
        line.match = null;
        line.on = null;
        line.map(null);
        line.about = null;
        line.lost = false;
        line.state = null;
        line.states = null;
    }

    /** Whether the other phone can still be told something about it. */
    private boolean changes(Talk talk, Line line) {
        if (line.note || line.failed()) return false;
        if (talk.group != null) return line.states != null || !line.mine && line.id != null;
        if (line.way == Way.FAR) return line.id != null && talk.uuid != null && phone.look().anywhere;
        return line.way != Way.TEXT && way(talk) != null && phones.here().contains(talk.player());
    }

    /** Whether the player can still change what it says. */
    boolean edits(Talk talk, Line line) {
        return line.mine && plain(line) && System.currentTimeMillis() - line.time < CHANGES && (line.before == null || line.before.size() < TIMES) && changes(talk, line);
    }

    /** Whether they can take it back. */
    boolean takesBack(Talk talk, Line line) {
        return line.mine && System.currentTimeMillis() - line.time < BACK && changes(talk, line);
    }

    private void tell(Talk talk, Line line, Letter.Kind kind, String text, @Nullable String more) {
        if (talk.group != null) groups.change(talk, line, kind, text, more);
        else if (line.way == Way.FAR) far.change(talk.uuid, kind, line.id, text, more);
        else groups.aside(talk.player(), letter(kind, ref(line), text, more));
    }

    void edit(Talk talk, Line line, String to) {
        String clean = Letter.clean(to);
        if (!edits(talk, line) || clean.isEmpty() || clean.equals(line.text)) return;
        tell(talk, line, Letter.Kind.EDIT, clean, null);
        edited(line, clean);
        touch(talk);
    }

    void takeBack(Talk talk, Line line) {
        if (!takesBack(talk, line)) return;
        tell(talk, line, Letter.Kind.UNSENT, "", null);
        unsent(line, Canvas.say("unsent_mine"));
        touch(talk);
    }

    /** Whether the player can choose something in there. */
    boolean votes(Talk talk, Line line) {
        return line.poll != null && !talk.stranger() && (talk.group == null || !talk.group.left) && changes(talk, line);
    }

    void vote(Talk talk, Line line, Poll.Choice choice) {
        if (!votes(talk, line)) return;
        line.poll.toggle(choice);
        tell(talk, line, Letter.Kind.VOTE, line.poll.chosen(), null);
        touch(talk);
    }

    /** One more choice for everybody. */
    void suggest(Talk talk, Line line, String text) {
        Poll.Choice choice = votes(talk, line) ? line.poll.add(text) : null;
        if (choice == null) return;
        com.google.gson.JsonObject json = new com.google.gson.JsonObject();
        json.addProperty("id", choice.id);
        json.addProperty("text", choice.text);
        tell(talk, line, Letter.Kind.VOTE, line.poll.chosen(), json.toString());
        touch(talk);
    }

    /** Sends a sticker, or puts it onto a message. */
    void stick(Talk to, Path sticker, @Nullable Line about, Extra.@Nullable Spot where) {
        Path file = phone.stickers.used(sticker);
        phone.tones.sent();
        Talk talk = answer(to);
        Line line = line(way(talk), "");
        line.state = line.lost ? null : Far.State.SENDING;
        line.shot = new Media.Shot();
        line.shot.sticker = true;
        line.shot.wide = line.shot.high = 1;
        if (about != null) {
            line.about = ref(about);
            line.on = where;
        }
        if (talk.group == null) met(talk, line.way);
        add(talk, line);
        media.sticker(file, ready -> ready(talk, line, ready));
    }

    // ---------------------------------------------------------------- what's sent later

    void later(Talk to, String text, List<Path> photos, @Nullable Line about, @Nullable Effect effect, long due) {
        String clean = text.strip();
        if (clean.isEmpty() && photos.isEmpty()) return;
        Talk talk = answer(to);
        Later later = new Later(clean, due);
        for (Path photo : photos) later.photos.add((phone.stickers.is(photo) ? phone.stickers.used(photo) : photo).toString());
        later.about = about == null ? null : about.id;
        later.effect = effect;
        talk.later.add(later);
        order(talk);
    }

    void order(Talk talk) {
        talk.later.sort(Comparator.comparingLong(one -> one.due));
        touch(talk);
    }

    /** Sends one right now. */
    void now(Talk talk, Later later) {
        if (!talk.later.remove(later)) return;
        touch(talk);
        Pin pin = Pin.read(later.text);
        if (pin != null) send(talk, pin);
        List<Path> photos = new ArrayList<>();
        for (String one : later.photos) if (Files.isRegularFile(Path.of(one))) photos.add(Path.of(one));
        send(talk, photos, pin != null ? "" : later.text, talk.line(later.about), later.effect);
    }

    void drop(Talk talk, Later later) {
        talk.later.remove(later);
        touch(talk);
    }

    /** Sends whatever it's time for. What can't get there right now waits until it can. */
    private void due() {
        long now = System.currentTimeMillis();
        for (Talk talk : List.copyOf(talks.values())) while (!talk.later.isEmpty() && talk.later.getFirst().due <= now && way(talk) != null) now(talk, talk.later.getFirst());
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
        if (talk.group != null || talk.stranger() || now - typed < 3000) return;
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
            there.later.addAll(talk.later);
            order(there);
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
        int unread = 0;
        for (Talk talk : talks.values()) if (talk.unread > 0 && tells(talk)) unread += talk.unread;
        return unread;
    }

    /** By who wrote last. Unknown ones are only in here as long as the player wants to hear of them. */
    List<Talk> all() {
        List<Talk> all = new ArrayList<>(talks.values());
        all.removeIf(talk -> talk.lines.isEmpty() && talk.later.isEmpty() || talk.stranger() && !phone.look().unknownMessages);
        all.sort(Comparator.comparingLong(talk -> -talk.last()));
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
        talk.later.clear();
        talk.unread = 0;
        talk.pinned = talk.muted = false;
        phone.notices.remove(App.MESSAGES, talk.name);
        touch(talk);
        // The others go on writing in a group, and it's still the same one then.
        if (talk.group != null && talk.group.known && !talk.group.left && !talk.stranger()) return;
        talks.remove(talk.name);
        delete(file(talk));
        if (talk.group != null) groups.photos.drop(talk.group.photo);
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

    void work(Runnable what) {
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
                if (talk == null || talk.lines == null || talk.name == null || talk.name.isEmpty()) continue;
                if (Groups.is(talk.player()) != (talk.group != null) || talk.group != null && (talk.group.broken() || !talk.player().equals(Groups.MARK + talk.group.id)) || !file(talk).equals(file)) continue;
                talk.lines = new ArrayList<>(talk.lines);
                // Versions before said it here when somebody had a new phone, which nobody has to know. Only groups still have something to say.
                talk.lines.removeIf(line -> line == null || line.broken() || line.note && talk.group == null && !line.unsent);
                talk.later = talk.later == null ? new ArrayList<>() : new ArrayList<>(talk.later.stream().filter(one -> one != null && one.text != null && one.photos != null && (!one.text.isBlank() || !one.photos.isEmpty())).toList());
                // Whatever was on its way over a server, or wasn't even ready for that when the game was closed, never got there.
                for (Line line : talk.lines) if (line.state == Far.State.SENDING && (line.way != Way.FAR || line.id == null)) line.state = Far.State.LOST;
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
        phones.enter(world);
        for (Talk talk : talks.values()) talk.types = 0;
        file = world == null ? null : world.resolve("messages.json");
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            JsonObject all = GSON.fromJson(Files.readString(file), JsonObject.class);
            if (all == null) return;
            JsonElement everyone = all.remove(EVERYONE);
            Map<String, Talk> read = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> one : all.entrySet()) read.put(one.getKey(), GSON.fromJson(one.getValue(), Talk.class));
            if (read.isEmpty()) return;
            // Every world used to have its own ones with everybody.
            read.forEach((name, talk) -> {
                // Without a name it's the server's chat, which used to be in here.
                if (talk == null || talk.lines == null || name.isEmpty()) return;
                Talk back = talk(name);
                Set<String> there = new HashSet<>();
                for (Line line : back.lines) there.add(line.time + line.text);
                for (Line line : talk.lines) if (line != null && !line.broken() && there.add(line.time + line.text)) add(back, line);
            });
            rest = new JsonObject();
            if (everyone != null) rest.add(EVERYONE, everyone);
        } catch (IOException | JsonParseException e) {
            OPhone.LOG.warn("oPhone couldn't read the messages: {}", e.getClass().getSimpleName());
        }
    }

    /** Only the conversations that have changed, and never on the game's own thread. */
    void save() {
        phones.save();
        for (Talk talk : talks.values()) {
            if (!talk.unsaved || talk.lines.isEmpty() && talk.later.isEmpty() && (talk.group == null || !talk.group.known)) continue;
            talk.unsaved = false;
            var what = GSON.toJsonTree(talk);
            Path to = file(talk);
            work(() -> Kept.write(to, what));
        }
        if (rest == null || file == null) return;
        JsonObject what = rest;
        Path to = file;
        rest = null;
        if (what.isEmpty()) delete(to);
        else work(() -> Kept.write(to, what));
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
