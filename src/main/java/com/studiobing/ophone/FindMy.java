package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Where friends and pets are. Nobody's place goes anywhere by itself: a phone that looks at the map asks, and the other one only answers if its player shares
 * with exactly that account right now. On the same server the answer is a place. A friend who's somewhere else only gets to know which server it is, and only
 * if that has a switch of its own turned on. An account is always one that the server or a signed letter vouches for, never a name that anybody could take.
 */
final class FindMy {
    static final String TOPIC = "Find";
    static final long FOREVER = Long.MAX_VALUE;

    /** What's known about somebody who shares with this player, or the other way around. */
    static final class Friend {
        UUID uuid = new UUID(0, 0);
        String name = "";
        /** Until when this player shares with them, or 0. */
        long mine;
        /** Whether they share with this player, and until when, or 0 for as long as they like. */
        boolean theirs;
        long until;
        /** They'd like to know where this player is. */
        boolean asks;
        /** Whether there's a notification once they're near. */
        boolean tells;
        /** Where they were last, on which server that was, and when. */
        double x, y, z;
        @Nullable String world;
        String on = "";
        long seen;
        /** Where they are when that's not here, when that was, and the address if they share it. */
        Where where = Where.UNKNOWN;
        @Nullable String address;
        long heard;

        /** When they were last asked and answered, and what they were last told about this player. */
        private transient long asked, answered, told, noticed, wished;
        private transient @Nullable String last;

        boolean follows() {
            return mine > System.currentTimeMillis();
        }

        String title() {
            return Contacts.name(name);
        }
    }

    /** Where somebody is who isn't on this server. */
    enum Where {
        UNKNOWN, SERVER, ONLINE, OWN, HIDDEN
    }

    private static final class Saved {
        List<Friend> friends = new ArrayList<>();
    }

    private static final Pattern PLACE = Pattern.compile("at (-?\\d{1,8}(?:\\.\\d)?) (-?\\d{1,5}(?:\\.\\d)?) (-?\\d{1,8}(?:\\.\\d)?) ([a-z0-9_.-]{1,40}:[a-z0-9_./-]{1,80})"),
        ADDRESS = Pattern.compile("[A-Za-z0-9_.-]{1,100}(?::\\d{1,5})?|\\[[0-9A-Fa-f:]{2,45}](?::\\d{1,5})?");
    /** How long to wait before asking somebody again: with room on the server, with only private messages there, and from anywhere. The one who's looked at comes first. */
    private static final long STRAIGHT = 1000, WHISPERED = 4000, WHISPERED_REST = 12_000, FAR = 60_000;
    /** The same while nobody looks and it's only about a notification. */
    private static final long WAITING = 15_000, WAITING_WHISPERED = 40_000;
    /** How often this phone answers one player at most. */
    private static final long ANSWERS = 400, ANSWERS_WHISPERED = 2500, ANSWERS_FAR = 20_000;
    private static final long NOTICES = 5 * 60_000, SETTLES = 8000, SAME = 6 * 3_600_000L, FRESH = 180_000;
    /** How close is near, and how much farther away it has to be first. */
    private static final double NEAR = 48;
    private static final int FRIENDS = 100, SAVE = 20 * 60;

    private final Phone phone;
    private final Path file;
    private final Saved saved;
    final Pets pets;
    /** Where the player is: the address they've joined, or null if that's nobody else's business. A test has no server. */
    Supplier<@Nullable String> server = FindMy::joined;
    /** What the world is called that the player's in. A place in another one isn't on this map. */
    private String on = "";
    /** The way to a friend who's somewhere else, which is the one that messages take. */
    interface Mail {
        /** @return false if there is none */
        boolean send(UUID to, String text);
    }

    Mail mail;
    /** What copies, which in a test is never the real clipboard. */
    Consumer<String> copies = text -> MinecraftClient.getInstance().keyboard.setClipboard(text);
    private boolean changed;
    private int ticks;
    private long looks, entered;
    private @Nullable Friend focus;

    FindMy(Phone phone, Path file) {
        this.phone = phone;
        this.file = file;
        pets = new Pets(phone);
        mail = (to, text) -> phone.lines.far(to, TOPIC, text);
        Saved read = Kept.read(file, Saved.class);
        saved = read == null || read.friends == null ? new Saved() : read;
        saved.friends.removeIf(one -> one == null || one.uuid == null || one.name == null || !Contacts.PLAYER.matcher(one.name).matches());
        for (Friend one : saved.friends) {
            if (one.where == null) one.where = Where.UNKNOWN;
            if (one.on == null) one.on = "";
        }
        phone.lines.listen(TOPIC, this::hear);
    }

    void enter(@Nullable Path world) {
        pets.enter(world);
        if (changed) save();
        on = world == null ? "" : world.getFileName().toString();
        entered = System.currentTimeMillis();
        guides = null;
        for (Friend one : saved.friends) one.asked = one.answered = 0;
    }

    void hears(Text message) {
        pets.hears(message);
    }

    private void save() {
        changed = false;
        Kept.write(file, saved);
    }

    // ---------------------------------------------------------------- who there is

    /** The ones who share first, by their names. */
    List<Friend> friends() {
        return saved.friends.stream().filter(one -> one.theirs || one.follows() || one.asks)
            .sorted(Comparator.comparing((Friend one) -> !one.asks || one.follows()).thenComparing(one -> !one.theirs).thenComparing(Friend::title, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Nullable Friend of(UUID uuid) {
        for (Friend one : saved.friends) if (one.uuid.equals(uuid)) return one;
        return null;
    }

    private Friend friend(UUID uuid, String name) {
        Friend one = of(uuid);
        if (one == null) {
            one = new Friend();
            one.uuid = uuid;
            if (saved.friends.size() >= FRIENDS) saved.friends.stream().filter(old -> !old.theirs && !old.follows()).findFirst().ifPresent(saved.friends::remove);
            saved.friends.add(one);
        }
        one.name = name;
        return one;
    }

    /** The account that goes with a name: the one on this server, or the one in the address book. */
    @Nullable UUID account(String name) {
        PlayerListEntry here = Chats.player(name);
        if (here != null) return here.getProfile().id();
        Contacts.Contact one = phone.contacts.of(name);
        return one == null ? null : one.uuid;
    }

    /** What somebody is called on this server, or null if they aren't here. */
    private static @Nullable String here(UUID uuid) {
        var server = MinecraftClient.getInstance().getNetworkHandler();
        PlayerListEntry one = server == null ? null : server.getPlayerListEntry(uuid);
        return one == null ? null : one.getProfile().name();
    }

    boolean here(Friend one) {
        return here(one.uuid) != null;
    }

    /** Whether the place that's known of them is one in the world this player is in. */
    boolean placed(Friend one) {
        return one.theirs && one.world != null && one.seen > 0 && one.on.equals(on);
    }

    /** Whether that place is where they are right now. */
    boolean live(Friend one) {
        return placed(one) && here(one) && System.currentTimeMillis() - one.seen < 45_000;
    }

    /** As good as it's known: right where they can be seen, as long as they still answer. */
    double[] at(Friend one) {
        var world = MinecraftClient.getInstance().world;
        if (world != null && live(one)) for (PlayerEntity player : world.getPlayers()) if (player.getUuid().equals(one.uuid)) return new double[]{player.getX(), player.getY(), player.getZ()};
        return new double[]{one.x, one.y, one.z};
    }

    Places.@Nullable Place place(Friend one) {
        if (!placed(one)) return null;
        double[] at = at(one);
        return new Places.Place(one.title(), one.world, (int) Math.floor(at[0]), (int) Math.floor(at[2]), (int) Math.floor(at[1]));
    }

    // ---------------------------------------------------------------- what the player does

    static long endOfDay() {
        return LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** @return false if nobody knows whose account that is, or there's no way to them */
    boolean share(String name, long until) {
        UUID uuid = account(name);
        if (uuid == null) return false;
        Friend one = friend(uuid, name);
        if (!send(one, "share " + (until == FOREVER ? 0 : until))) {
            if (!one.theirs && !one.follows() && !one.asks) saved.friends.remove(one);
            return false;
        }
        one.mine = until;
        one.asks = false;
        one.last = null;
        changed = true;
        return true;
    }

    void stop(Friend one) {
        // Also when its time is over, as they don't know what time it is here.
        boolean was = one.mine != 0;
        one.mine = 0;
        one.asks = false;
        changed = true;
        if (was) send(one, "stop");
    }

    /** Asks somebody to share with this player. */
    boolean ask(String name) {
        UUID uuid = account(name);
        if (uuid == null) return false;
        Friend one = friend(uuid, name);
        one.wished = System.currentTimeMillis();
        return send(one, "ask");
    }

    /** They aren't on the list anymore, and nothing's shared with them. */
    void remove(Friend one) {
        stop(one);
        saved.friends.remove(one);
        if (focus == one) focus = null;
        changed = true;
    }

    void tells(Friend one, boolean on) {
        one.tells = on;
        changed = true;
    }

    /** Somebody looks at the map right now. @param one who's looked at the most */
    void looks(@Nullable Friend one) {
        looks = System.currentTimeMillis();
        focus = one;
    }

    void copy(Friend one) {
        if (one.address == null) return;
        copies.accept(one.address);
        phone.island.tell(Canvas.Mark.COPY, Canvas.WHITE, Canvas.say("copied"));
    }

    // ---------------------------------------------------------------- directions to somebody who moves

    private @Nullable Supplier<Places.@Nullable Place> guides;
    private Places.@Nullable Place guided;

    /** The pin on the map goes along with whoever that is. */
    void guide(Supplier<Places.@Nullable Place> where) {
        guides = where;
        guided = where.get();
        phone.places.go(guided);
        phone.open(App.MAPS);
    }

    private void guides() {
        if (guides == null) return;
        if (guided == null || phone.places.target() != guided) {
            guides = null;
            return;
        }
        Places.Place next = guides.get();
        if (next == null || next.world().equals(guided.world()) && Math.abs(next.x() - guided.x()) < 2 && Math.abs(next.z() - guided.z()) < 2) return;
        guided = next;
        phone.places.go(next);
    }

    // ---------------------------------------------------------------- where this player is

    private static @Nullable String joined() {
        MinecraftClient client = MinecraftClient.getInstance();
        var server = client.getCurrentServerEntry();
        return client.getServer() != null || server == null || server.isLocal() || server.isRealm() ? null : server.address;
    }

    /** Whether an address is one that everybody may know. Worlds on somebody's own computer never are, also when they can be reached through a tunnel. */
    static boolean open(@Nullable String address) {
        if (address == null || !ADDRESS.matcher(address).matches()) return false;
        String host = address.toLowerCase(Locale.ROOT);
        if (host.startsWith("[")) {
            host = host.substring(1, host.indexOf(']'));
            return !host.matches("::1?|f[cd].*|fe[89ab].*|::ffff:.*");
        }
        host = host.replaceFirst(":\\d+$", "").replaceFirst("\\.+$", "");
        if (!host.contains(".") || host.matches("(?:.*\\.)?(?:localhost|local|lan|home|internal|intranet|arpa|e4mc\\.link|essential\\.gg|ngrok\\.io|ts\\.net)")) return false;
        if (!host.matches("[0-9.]+")) return true;
        return host.matches("(?:\\d{1,3}\\.){3}\\d{1,3}") && !host.matches("(?:0|10|127)\\..*|169\\.254\\..*|192\\.168\\..*|172\\.(?:1[6-9]|2\\d|3[01])\\..*|100\\.(?:6[4-9]|[7-9]\\d|1[01]\\d|12[0-7])\\..*|2(?:2[4-9]|[345]\\d)\\..*");
    }

    /** What friends who are somewhere else get to know. */
    private String status() {
        if (!phone.look().findMe) return "none";
        String address = server.get();
        if (!open(address)) return "own";
        return phone.look().findServer ? "on " + address : "online";
    }

    private @Nullable String place() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return null;
        return String.format(Locale.ROOT, "at %.1f %.1f %.1f %s", client.player.getX(), client.player.getY(), client.player.getZ(), Atlas.name(client.world));
    }

    // ---------------------------------------------------------------- between the phones

    /** On this server if they're here, or the way messages to anywhere go. */
    private boolean send(Friend to, String text) {
        String here = here(to.uuid);
        if (here != null && phone.lines.tell(here, TOPIC, text)) return true;
        return phone.contacts.of(to.uuid) != null && mail.send(to.uuid, text);
    }

    private void hear(String from, String text, boolean here) {
        if (phone.look().airplane) return;
        UUID uuid;
        if (here) {
            PlayerListEntry entry = Chats.player(from);
            uuid = entry == null ? null : entry.getProfile().id();
        } else {
            Contacts.Contact one = phone.contacts.of(from);
            uuid = one == null ? null : one.uuid;
            // Whoever writes letters has a phone, which is good to know if they're on this server.
            String called = uuid == null ? null : here(uuid);
            if (called != null && !phone.lines.reaches(called)) phone.chats.phones.knows(called, true);
        }
        if (uuid == null) return;
        String[] words = text.split(" ", 2);
        Friend one = of(uuid);
        switch (words[0]) {
            case "ask" -> asked(uuid, from);
            case "share" -> shared(uuid, from, words.length < 2 ? "" : words[1]);
            case "where" -> answer(one, from, here, words.length < 2 ? "" : words[1]);
            case "stop" -> {
                if (one == null || !one.theirs) return;
                one.theirs = one.tells = false;
                forget(one);
            }
            default -> told(one, text, here);
        }
    }

    private void forget(Friend one) {
        one.world = one.address = null;
        one.seen = one.heard = 0;
        one.where = Where.UNKNOWN;
        changed = true;
    }

    private void notice(Friend one, String key) {
        long now = System.currentTimeMillis();
        if (now - one.noticed < NOTICES) return;
        one.noticed = now;
        phone.notices.post(App.FINDMY, "friend " + one.uuid, one.title(), Canvas.say(key), () -> phone.open(App.FINDMY, "friend:" + one.uuid));
    }

    private boolean stranger(String name) {
        return !phone.look().unknownMessages && phone.chats.unknown(name);
    }

    private void asked(UUID uuid, String name) {
        if (!phone.look().findAsks || stranger(name)) return;
        Friend one = friend(uuid, name);
        if (one.follows()) {
            // They must have lost it.
            send(one, "share " + (one.mine == FOREVER ? 0 : one.mine));
            return;
        }
        one.asks = changed = true;
        notice(one, "find.asks");
    }

    private void shared(UUID uuid, String name, String until) {
        if (stranger(name) || !until.matches("\\d{1,15}")) return;
        long end = Long.parseLong(until);
        if (end != 0 && end < System.currentTimeMillis()) return;
        Friend one = friend(uuid, name);
        boolean was = one.theirs;
        one.theirs = changed = true;
        one.until = end;
        one.asked = 0;
        // Whoever has just asked for it knows what they'll get.
        if (!was) notice(one, "find.shares");
    }

    private void answer(@Nullable Friend to, String from, boolean here, String when) {
        long now = System.currentTimeMillis();
        if (to == null) return;
        if (!to.follows()) {
            // They haven't heard that it's over.
            if (now - to.answered < FAR) return;
            to.answered = now;
            send(to, "stop");
            return;
        }
        to.name = from;
        boolean straight = here && phone.lines.straight(from);
        if (now - to.answered < (straight ? ANSWERS : here ? ANSWERS_WHISPERED : ANSWERS_FAR)) return;
        if (!here) {
            // One that has waited until this phone was on again is about another time.
            if (!when.matches("\\d{1,12}") || Math.abs(now / 1000 - Long.parseLong(when)) > 150) return;
            to.answered = now;
            tellFar(to);
            return;
        }
        String place = phone.look().findMe ? place() : "none";
        if (place == null) return;
        to.answered = now;
        phone.lines.tell(from, TOPIC, place);
    }

    private void tellFar(Friend to) {
        to.last = status();
        to.told = System.currentTimeMillis();
        mail.send(to.uuid, to.last);
    }

    private void told(@Nullable Friend one, String text, boolean here) {
        if (one == null || !one.theirs) return;
        long now = System.currentTimeMillis();
        var place = PLACE.matcher(text);
        if (here && place.matches()) {
            one.x = Double.parseDouble(place.group(1));
            one.y = Double.parseDouble(place.group(2));
            one.z = Double.parseDouble(place.group(3));
            one.world = place.group(4);
            one.on = on;
            one.seen = one.heard = now;
            one.where = Where.ONLINE;
            changed = true;
            near(one);
            return;
        }
        String[] words = text.split(" ", 2);
        Where where = switch (words[0]) {
            case "on" -> Where.SERVER;
            case "online" -> Where.ONLINE;
            case "own" -> Where.OWN;
            case "none" -> Where.HIDDEN;
            default -> null;
        };
        if (where == null || where == Where.SERVER && (words.length < 2 || !open(words[1]))) return;
        one.where = where;
        one.address = where == Where.SERVER ? words[1] : null;
        if (where == Where.HIDDEN) one.world = null;
        one.heard = now;
        changed = true;
    }

    private void near(Friend one) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!one.tells || client.player == null || client.world == null || !Atlas.name(client.world).equals(one.world)) return;
        if (Math.hypot(one.x - client.player.getX(), one.z - client.player.getZ()) > NEAR) return;
        one.tells = false;
        phone.notices.post(App.FINDMY, "friend " + one.uuid, one.title(), Canvas.say("find.near"), () -> phone.open(App.FINDMY, "friend:" + one.uuid));
    }

    /** Whether what's known about somebody who's somewhere else is still true. */
    static boolean fresh(Friend one) {
        return System.currentTimeMillis() - one.heard < FRESH;
    }

    // ---------------------------------------------------------------- what goes on by itself

    void tick(MinecraftClient client) {
        pets.tick(client);
        if (ticks++ % 5 != 0) return;
        guides();
        long now = System.currentTimeMillis();
        for (Friend one : List.copyOf(saved.friends)) {
            // Whoever gets blocked doesn't get to know anything from then on.
            if (phone.contacts.blocks(one.uuid)) {
                remove(one);
                continue;
            }
            if (one.mine != 0 && one.mine <= now) stop(one);
            if (one.theirs && one.until != 0 && one.until <= now) {
                one.theirs = one.tells = false;
                forget(one);
            }
            String here = here(one.uuid);
            if (here != null && !here.equals(one.name)) {
                one.name = here;
                changed = true;
            }
        }
        if (!phone.look().airplane && !phone.battery.dead()) {
            boolean seen = now - looks < 1500;
            for (Friend one : saved.friends) if (one.theirs && (seen || one.tells)) ask(one, seen, now);
            if (now - entered > SETTLES) tells(now);
        }
        if (changed && ticks % SAVE < 5) save();
    }

    private void ask(Friend one, boolean seen, long now) {
        String here = here(one.uuid);
        boolean reaches = here != null && phone.lines.reaches(here);
        if (!reaches && !seen) return;
        long wait = !reaches ? FAR : phone.lines.straight(here) ? seen ? STRAIGHT : WAITING : !seen ? WAITING_WHISPERED : one == focus ? WHISPERED : WHISPERED_REST;
        if (now - one.asked < wait) return;
        one.asked = now;
        if (reaches) phone.lines.tell(here, TOPIC, "where");
        else if (phone.contacts.of(one.uuid) != null) mail.send(one.uuid, "where " + now / 1000);
    }

    /** Friends who are somewhere else hear about it when this player goes somewhere else, once they've stayed there for a moment. */
    private void tells(long now) {
        String status = status();
        for (Friend one : saved.friends) {
            if (!one.follows() || here(one) || status.equals(one.last) && now - one.told < SAME || now - one.told < ANSWERS_FAR || phone.contacts.of(one.uuid) == null) continue;
            tellFar(one);
            // One after the other.
            return;
        }
    }
}
