package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The phone's address book, the same in every world. Players are kept by their account, so nobody gets lost when they change their name, and by name for as
 * long as the account isn't known. Everything on the phone that shows a player asks here what they're called and what they look like.
 */
final class Contacts {
    static final class Contact {
        @Nullable UUID uuid;
        String name = "";
        String nickname = "", note = "";
        /** Of the birthday, or 0 without one. */
        int month, day;
        boolean favorite, blocked;
        /** What's behind them on their profile, or 0 for the color they get from their skin or their name. */
        int color;
        /** The picture that somebody has chosen for them on this phone, by its name in the folder for that, or null for their skin. */
        @Nullable String photo;
        /** Not in the address book, and only remembered because they're blocked. */
        boolean hidden;
        /** When they were last on the same server, or 0, and what that's called. */
        long seen;
        String where = "";

        Contact() {
        }

        Contact(@Nullable UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }

        /** What they're called on this phone. */
        String title() {
            return nickname.isBlank() ? name : nickname;
        }

        boolean birthday() {
            return month > 0 && day > 0;
        }

        private Contact copy() {
            Contact copy = new Contact(uuid, name);
            copy.nickname = nickname;
            copy.note = note;
            copy.month = month;
            copy.day = day;
            copy.favorite = favorite;
            copy.color = color;
            copy.photo = photo;
            copy.blocked = blocked;
            copy.hidden = hidden;
            copy.seen = seen;
            copy.where = where;
            return copy;
        }

        /** What's in a file can be from another version or changed by hand. */
        private boolean fine() {
            if (name == null || !PLAYER.matcher(name).matches()) return false;
            if (nickname == null) nickname = "";
            if (note == null) note = "";
            if (where == null) where = "";
            if (photo != null && !Faces.FILE.matcher(photo).matches()) photo = null;
            if (month < 1 || month > 12 || day < 1 || day > ContactForm.days(month)) month = day = 0;
            return true;
        }
    }

    private static final class Saved {
        Contact me = new Contact();
        List<Contact> contacts = new ArrayList<>();
        /** Everybody who has been added by themselves or by the phone, so whoever gets deleted doesn't come back. */
        Set<String> met = new TreeSet<>();
    }

    /** Also the ones from other editions of the game, which some servers put a dot in front of. */
    static final Pattern PLAYER = Pattern.compile("[.*]?\\w{1,16}");
    static final Comparator<Contact> ORDER = Comparator.comparing(Contact::title, String.CASE_INSENSITIVE_ORDER).thenComparing(one -> one.name);
    private static final int LOOK = 40, SAVE = 20 * 60 * 3;
    /** There's only one phone, and names are needed everywhere on it. */
    private static @Nullable Contacts book;

    final Faces faces = new Faces();
    private final Path file;
    private final Saved saved;
    private final Map<String, Contact> names = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private List<Contact> shown = List.of();
    private final List<BiConsumer<Contact, Boolean>> listeners = new ArrayList<>();
    private boolean changed;
    /** Only when somebody was last seen, which doesn't have to be written right away. */
    private boolean stale;
    private int ticks;

    Contacts(Path file) {
        this.file = file;
        faces.folder = file.resolveSibling("contact photos");
        Saved read = Kept.read(file, Saved.class);
        saved = read == null ? new Saved() : read;
        if (saved.me == null) saved.me = new Contact();
        saved.me.name = "me";
        if (!saved.me.fine()) saved.me = new Contact();
        if (saved.met == null) saved.met = new TreeSet<>();
        saved.contacts = saved.contacts == null ? new ArrayList<>() : new ArrayList<>(saved.contacts);
        saved.contacts.removeIf(one -> one == null || !one.fine());
        sort();
        book = this;
    }

    private void sort() {
        names.clear();
        for (Contact one : saved.contacts) names.put(one.name, one);
        shown = saved.contacts.stream().filter(one -> !one.hidden).sorted(ORDER).toList();
    }

    /** Something about somebody isn't what it was. */
    void changed() {
        sort();
        changed = true;
    }

    /** Called with everybody who's added, and with false for everybody who's removed. */
    void listen(BiConsumer<Contact, Boolean> listener) {
        listeners.add(listener);
    }

    // ---------------------------------------------------------------- who there is

    /** By what they're called. */
    List<Contact> all() {
        return shown;
    }

    List<Contact> favorites() {
        return shown.stream().filter(one -> one.favorite).toList();
    }

    /** Null for whoever isn't in the address book. */
    @Nullable Contact of(String player) {
        Contact one = names.get(player);
        return one == null || one.hidden ? null : one;
    }

    @Nullable Contact of(UUID player) {
        for (Contact one : shown) if (player.equals(one.uuid)) return one;
        return null;
    }

    /** Everybody whose account is known, also the ones who are only remembered because they're blocked. */
    Map<UUID, Contact> accounts() {
        Map<UUID, Contact> all = new java.util.HashMap<>();
        for (Contact one : saved.contacts) if (one.uuid != null) all.put(one.uuid, one);
        return all;
    }

    /** The player, with a name and an account that are always the ones that are signed in. */
    Contact me() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            saved.me.uuid = client.player.getGameProfile().id();
            saved.me.name = client.player.getGameProfile().name();
        }
        return saved.me;
    }

    /** Somebody to show: a contact, or whoever that is without being one. */
    Contact anybody(String player) {
        Contact me = me();
        if (player.equals(me.name)) return me;
        Contact one = names.get(player);
        if (one != null) return one;
        PlayerListEntry here = Chats.player(player);
        return here == null ? new Contact(null, player) : new Contact(here.getProfile().id(), here.getProfile().name());
    }

    boolean has(Contact one) {
        return !one.hidden && saved.contacts.contains(one);
    }

    Contact add(@Nullable UUID uuid, String name) {
        Contact one = uuid == null ? null : of(uuid);
        if (one == null) one = names.get(name);
        if (one != null && !one.hidden) return one;
        if (one == null) saved.contacts.add(one = new Contact(uuid, name));
        one.hidden = false;
        saved.met.add(key(uuid, name));
        changed();
        look(one);
        for (BiConsumer<Contact, Boolean> listener : List.copyOf(listeners)) listener.accept(one, true);
        return one;
    }

    /** Shows them with another picture from now on, or with their skin again. */
    void photo(Contact one, @Nullable String photo) {
        if (java.util.Objects.equals(photo, one.photo)) return;
        if (one.photo != null) faces.forget(one.photo);
        one.photo = photo;
        changed();
    }

    /** Whoever's blocked stays that way. */
    void remove(Contact one) {
        if (!has(one)) return;
        if (one.blocked) {
            one.hidden = true;
            one.favorite = false;
            one.nickname = one.note = "";
            one.month = one.day = 0;
            photo(one, null);
        } else saved.contacts.remove(one);
        photo(one, null);
        changed();
        for (BiConsumer<Contact, Boolean> listener : List.copyOf(listeners)) listener.accept(one, false);
    }

    private static String key(@Nullable UUID uuid, String name) {
        return uuid == null ? name.toLowerCase(java.util.Locale.ROOT) : uuid.toString();
    }

    /** The player has written to somebody or called them. They're in the address book from then on, unless they've been taken out of it. */
    void met(String player) {
        if (names.get(player) != null || !PLAYER.matcher(player).matches() || player.equals(me().name)) return;
        PlayerListEntry here = Chats.player(player);
        UUID uuid = here == null ? null : here.getProfile().id();
        if (saved.met.contains(key(null, player)) || saved.met.contains(key(uuid, player))) return;
        add(uuid, player);
        saved.met.add(key(null, player));
    }

    // ---------------------------------------------------------------- blocking

    boolean blocks(String player) {
        Contact one = names.get(player);
        return one != null && one.blocked;
    }

    boolean blocks(UUID player) {
        for (Contact one : saved.contacts) if (one.blocked && player.equals(one.uuid)) return true;
        return false;
    }

    void block(Contact one, boolean block) {
        one.blocked = block;
        if (block && !saved.contacts.contains(one)) {
            one.hidden = true;
            saved.contacts.add(one);
        } else if (!block && one.hidden) {
            one.hidden = false;
            saved.contacts.remove(one);
        }
        changed();
    }

    // ---------------------------------------------------------------- for everything else on the phone

    /** What a player is called on this phone. */
    static String name(String player) {
        if (Groups.is(player)) return Groups.title(player);
        Contact one = book == null ? null : book.names.get(player);
        return one == null ? player : one.title();
    }

    static boolean blocked(String player) {
        return book != null && book.blocks(player);
    }

    /** What a player looks like, also when they're somewhere else. */
    static void face(Canvas c, String player, float x, float y, float size) {
        if (Groups.is(player)) {
            Groups.face(c, player, x, y, size);
            return;
        }
        Contact one = book == null ? null : player.equals(book.saved.me.name) ? book.saved.me : book.names.get(player);
        if (book == null) c.face(Chats.player(player), x, y, size);
        else book.faces.portrait(c, one == null ? book.faces.stranger(player) : one, x, y, size);
    }

    /** A list of others on the server. */
    static void list(Canvas c, List<PlayerListEntry> all, Page.Scroll scroll, float from, float to, String none, Consumer<String> pick) {
        int row = 15;
        scroll.fit(all.size() * row + Pose.HOME, to - from);
        c.clip(from, to);
        float y = from - scroll.at, size = 0.5F;
        for (PlayerListEntry one : all) {
            String name = one.getProfile().name();
            c.row(Canvas.X, y, Canvas.WIDTH, row, () -> pick.accept(name));
            face(c, name, Canvas.X + 4, y + 2.5F, 10);
            c.text(c.fit(name(name), size, Canvas.WIDTH - 22), Canvas.X + 18, y + 5.5F, size, Canvas.INK);
            c.rect(Canvas.X + 18, y + row - 0.25F, Canvas.WIDTH - 18, 0.25F, Canvas.LINE);
            y += row;
        }
        c.clip();
        if (all.isEmpty()) c.lines(Canvas.say(none), 80, 0.5F, Canvas.SOFT);
    }

    // ---------------------------------------------------------------- who's here

    void tick() {
        if (ticks++ % LOOK == 0) for (Contact one : saved.contacts) look(one);
        if (changed || stale && ticks % SAVE == 0) save();
    }

    /** Learns what it can about somebody who's on the same server. */
    private void look(Contact one) {
        PlayerListEntry here = here(one);
        if (here == null) return;
        String name = here.getProfile().name();
        UUID uuid = here.getProfile().id();
        if (one.uuid == null) {
            one.uuid = uuid;
            changed = true;
        }
        if (!name.equals(one.name) && uuid.equals(one.uuid) && PLAYER.matcher(name).matches()) {
            // Somebody else may have had that name before.
            Contact other = names.get(name);
            if (other != null && other != one) return;
            one.name = name;
            changed();
        }
        one.seen = System.currentTimeMillis();
        one.where = Objects.requireNonNullElse(Facts.home(), "");
        stale = true;
    }

    /** On the same server right now, or null. Servers that don't check accounts have their own numbers for them, so there it goes by name. */
    static @Nullable PlayerListEntry here(Contact one) {
        ClientPlayNetworkHandler server = MinecraftClient.getInstance().getNetworkHandler();
        if (server == null) return null;
        PlayerListEntry here = one.uuid == null ? null : server.getPlayerListEntry(one.uuid);
        if (here != null) return here;
        here = server.getPlayerListEntry(one.name);
        return here == null || one.uuid != null && real(one.uuid) && real(here.getProfile().id()) ? null : here;
    }

    /** Whether it's the number of a real account, and not one that a server has made from a name. */
    static boolean real(UUID uuid) {
        return uuid.version() == 4;
    }

    /** After joining: whoever was written to or called in here before is somebody the player knows. */
    void enter(Collection<String> known) {
        for (String player : known) met(player);
        ticks = 0;
        save();
    }

    void save() {
        if (!changed && !stale) return;
        changed = stale = false;
        Saved copy = new Saved();
        copy.me = saved.me.copy();
        for (Contact one : saved.contacts) copy.contacts.add(one.copy());
        copy.met = new TreeSet<>(saved.met);
        Chores.write(file, copy);
    }
}
