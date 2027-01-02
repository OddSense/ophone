package com.studiobing.ophone;

import com.studiobing.ophone.far.Account;
import com.studiobing.ophone.far.Air;
import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.Cubit;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.far.Pass;
import net.minecraft.client.MinecraftClient;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cubit, where players show each other photos and videos from the game, whichever server they're on: everything this phone knows of it, and what nobody
 * wants to see left out. Only used on the game's own thread. {@link Cubit} brings it here and has already checked who it's from.
 */
final class Feed implements Cubit.Ear {
    /** So many players have to report something before nobody sees it anymore, until somebody has decided about it. */
    static final int REPORTS = 3;
    /** The most of one player that counts in a day, however they've been sent, and the most this phone posts. */
    private static final int EACH = 30, MINE = 20;
    private static final long DAY = 24 * 60 * 60 * 1000L;
    private static final int SMALL = 40_000;

    /** Somebody in Cubit. */
    record Person(UUID player, String name, String bio) {
        /** The one who decides about reports. */
        boolean decides() {
            return player.equals(Cubit.ODDSENSE);
        }
    }

    /** One that's on its way out, or didn't get there. */
    static final class Sending {
        String ticket = "", photo = "", text = "";
        /** Who can be seen in it. */
        List<Bit.Tag> tags = new ArrayList<>();
        transient boolean busy;
    }

    private static final class Saved {
        Set<UUID> blocked = new LinkedHashSet<>();
        /** What this player has reported, which they don't have to see again. */
        Set<String> away = new LinkedHashSet<>();
        /** Up to when the player has seen what others did, and up to when they were told. */
        long looked, told;
        List<Sending> sending = new ArrayList<>();
        /** When this phone has posted something. */
        List<Long> posted = new ArrayList<>();
    }

    private final Phone phone;
    private final Path folder;
    final Media media;
    Cubit cubit;
    private Saved saved;

    private final Map<String, Bit> posts = new HashMap<>(), rules = new HashMap<>();
    private final Map<String, Map<UUID, Bit>> likes = new HashMap<>(), reports = new HashMap<>();
    private final Map<String, Map<String, Bit>> comments = new HashMap<>();
    /** Who's followed by whom. */
    private final Map<UUID, Map<UUID, Bit>> follows = new HashMap<>();
    private final Map<UUID, Person> people = new HashMap<>();

    /** Somebody's live, and when this phone last knew that it's going on, or 0. */
    private record Airing(Bit bit, long heard) {
    }

    private final Map<UUID, Airing> lives = new HashMap<>();
    /** The ones that the player has been told about, and how many there were a moment ago. */
    private final Set<String> airing = new HashSet<>();
    private int going;
    private final Map<String, Media.Shot> small = new HashMap<>(), large = new HashMap<>();
    private final Set<String> busy = new HashSet<>();
    /** Goes up with everything new. */
    int version;

    Feed(Phone phone) {
        this(phone, new GameAccount(MinecraftClient.getInstance()), Cubit.ODDSENSE);
    }

    Feed(Phone phone, Account account, UUID boss) {
        this.phone = phone;
        folder = folder(phone.settings.folder());
        media = new Media(phone, folder.resolve("photos"));
        Saved read = Kept.read(folder.resolve("feed.json"), Saved.class);
        saved = read == null || read.blocked == null || read.away == null || read.sending == null || read.posted == null ? new Saved() : read;
        saved.sending.removeIf(one -> one == null || one.ticket == null || one.photo == null || one.text == null);
        for (Sending one : saved.sending) if (one.tags == null || one.tags.stream().anyMatch(tag -> tag == null || !tag.fine())) one.tags = new ArrayList<>();
        connect(account, boss);
    }

    /** Where all of it is. In there is also the key that says which posts are this player's own, so what the first versions have saved comes along. */
    static Path folder(Path settings) {
        Path folder = settings.resolve("cubit"), before = settings.resolve("ender");
        if (Files.exists(folder) || !Files.isDirectory(before)) return folder;
        try {
            return Files.move(before, folder);
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't rename the folder of Cubit", e);
            return before;
        }
    }

    /** Who also knows this player's name before anybody has said it to the others. */
    private Account account;

    /** Uses this account from now on. */
    void connect(Account account, UUID boss) {
        if (cubit != null) cubit.close();
        this.account = account;
        Path messages = phone.settings.folder().resolve("messages");
        cubit = new Cubit(account, new Chats.Shelf(folder), new Chats.Shelf(messages), folder.resolve("mine"), this, MinecraftClient.getInstance()::execute, boss);
        if (phone.profiles != null) phone.profiles.connect(account);
        if (phone.backdrops != null) phone.backdrops.connect(account);
    }

    private void keep() {
        Chores.write(folder.resolve("feed.json"), saved);
    }

    void tick() {
        boolean on = phone.look().cubit && phone.online();
        if (!on || since == 0) since = on ? System.currentTimeMillis() : 0;
        cubit.on(on);
        airing();
        if (phone.page() instanceof CubitPage page) page.watch();
    }

    /** Since when it's on, or 0. */
    private long since;

    /** Whether it has only just begun, so what isn't here may still be on its way. */
    boolean fresh() {
        return since > 0 && (System.currentTimeMillis() - since < 5000 || !cubit.connected());
    }

    private final Map<String, Long> asks = new HashMap<>();

    /** Asks for one, wherever its number is from, and again after a while as long as it doesn't come. */
    void want(String id) {
        long now = System.currentTimeMillis();
        if (posts.containsKey(id) || !cubit.connected() || now - asks.getOrDefault(id, 0L) < 8000) return;
        asks.put(id, now);
        cubit.one(id, () -> version++);
    }

    void bio(String text) {
        String clean = Letter.clean(text), bio = clean.length() > Pass.BIO ? clean.substring(0, Pass.BIO) : clean;
        people.put(me(), new Person(me(), person(me()).name, bio));
        version++;
        cubit.bio(bio);
    }

    /** What a report about a live begins with, as that isn't kept anywhere. */
    private static final String LIVE = "live ";
    /** The same for the picture of a player, and whose it is in as few letters as possible. */
    private static final String PHOTO = "photo ";
    private static final int SHORT = 22;

    private static String brief(UUID player) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(java.nio.ByteBuffer.allocate(16).putLong(player.getMostSignificantBits()).putLong(player.getLeastSignificantBits()).array());
    }

    /** Whose picture a report is about, or null if it's about something else. */
    private static @Nullable UUID pictured(Bit report) {
        String text = report.text();
        if (!text.startsWith(PHOTO) || text.length() < PHOTO.length() + SHORT) return null;
        try {
            java.nio.ByteBuffer all = java.nio.ByteBuffer.wrap(Base64.getUrlDecoder().decode(text.substring(PHOTO.length(), PHOTO.length() + SHORT)));
            return new UUID(all.getLong(), all.getLong());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String why(Bit report) {
        String text = report.text();
        return text.startsWith(LIVE) ? text.substring(LIVE.length()) : text.startsWith(PHOTO) && text.length() > PHOTO.length() + SHORT ? text.substring(PHOTO.length() + SHORT + 1) : text;
    }

    /** The picture that a player has chosen, if it's to be seen. */
    @Nullable Bit photo(UUID player) {
        Bit photo = phone.profiles.bit(player);
        return photo == null || hides(photo) ? null : photo;
    }

    /** What the reports about something say. */
    String reasons(String id) {
        return reports.getOrDefault(id, Map.of()).values().stream().filter(one -> one.on() && !banned(one.player())).map(Feed::why).distinct()
            .map(why -> Canvas.say("cubit.why." + (List.of("rude", "unsafe", "spam").contains(why) ? why : "other"))).collect(java.util.stream.Collectors.joining(", "));
    }

    List<UUID> banned() {
        return list("banned", () -> rules.entrySet().stream().filter(one -> one.getValue().on() && Bit.BANNED.equals(one.getValue().text()) && one.getKey().length() == 36).map(one -> UUID.fromString(one.getKey())).toList());
    }

    /** Players who aren't followed yet, the ones with the most followers first. */
    List<UUID> suggested() {
        return list("suggested", () -> people.keySet().stream().filter(one -> !one.equals(me()) && !follows(one) && !banned(one) && !saved.blocked.contains(one) && !by(one).isEmpty())
            .sorted(Comparator.comparingInt((UUID one) -> -followers(one).size()).thenComparing(one -> person(one).name)).limit(6).toList());
    }

    void close() {
        cubit.close();
    }

    // ---------------------------------------------------------------- what comes in

    @Override
    public void member(Pass pass, String name) {
        Person before = people.put(pass.player(), new Person(pass.player(), name, pass.bio()));
        if (before == null || !before.name.equals(name) || !before.bio.equals(pass.bio())) version++;
    }

    @Override
    public void bits(List<Bit> bits) {
        for (Bit bit : bits) take(bit);
        version++;
        tell();
    }

    private static <K> void newer(Map<K, Bit> in, K where, Bit bit) {
        Bit before = in.get(where);
        if (before == null || bit.stamp() >= before.stamp()) in.put(where, bit);
    }

    private void take(Bit bit) {
        switch (bit.kind()) {
            case POST -> {
                newer(posts, bit.id(), bit);
                if (bit.shot() != null) for (Bit.Tag one : bit.shot().tags()) tagged.putIfAbsent(one.player(), one.name());
            }
            case LIKE -> newer(likes.computeIfAbsent(bit.about(), one -> new HashMap<>()), bit.player(), bit);
            case COMMENT -> newer(comments.computeIfAbsent(bit.about(), one -> new LinkedHashMap<>()), bit.id(), bit);
            case REPORT -> newer(reports.computeIfAbsent(bit.about(), one -> new HashMap<>()), bit.player(), bit);
            case RULE -> newer(rules, bit.about(), bit);
            case FOLLOW -> newer(follows.computeIfAbsent(bit.whom(), one -> new HashMap<>()), bit.player(), bit);
            case LIVE -> air(bit);
            default -> {
            }
        }
    }

    // ---------------------------------------------------------------- lives

    /** The clocks of others can be wrong. So a live is going on if it says so right now, or if it says so once more while this phone listens. */
    private void air(Bit bit) {
        Airing before = lives.get(bit.player());
        if (before != null && bit.stamp() < before.bit.stamp()) return;
        boolean same = before != null && before.bit.id().equals(bit.id());
        long now = System.currentTimeMillis(), age = Math.abs(now - bit.stamp() * 1000), heard = age < Cubit.DEAD ? now - age : 0;
        if (same) heard = bit.stamp() > before.bit.stamp() ? now : Math.max(heard, before.heard);
        lives.put(bit.player(), new Airing(bit, heard));
    }

    @Override
    public void airs(List<Air> airs) {
        phone.airs(airs);
    }

    /** One that this phone knows of, whether it's still going on or not. */
    @Nullable Bit live(String id) {
        for (Airing one : lives.values()) if (one.bit.id().equals(id)) return one.bit;
        return null;
    }

    /** Whether it's still going on. */
    boolean alive(Bit live) {
        Airing one = lives.get(live.player());
        return one != null && one.bit.id().equals(live.id()) && one.bit.on() && System.currentTimeMillis() - one.heard < Cubit.DEAD;
    }

    /** Everybody who's live right now, first the ones who are followed. */
    List<Bit> lives() {
        return list("lives", () -> lives.values().stream().map(Airing::bit).filter(one -> !mine(one) && alive(one) && shows(one) && known(one.player()))
            .sorted(Comparator.comparing((Bit one) -> !follows(one.player())).thenComparing(one -> -one.time())).toList());
    }

    /** What this player has on air, or null. */
    @Nullable Bit live(UUID player) {
        for (Bit one : lives()) if (one.player().equals(player)) return one;
        return null;
    }

    /** Whether nobody may see this player's own live anymore. */
    boolean taken(String id) {
        String rule = rule(id);
        return banned(me()) || Bit.REMOVED.equals(rule) || !Bit.KEPT.equals(rule) && reported(id) >= REPORTS;
    }

    /** Forgets the ones that nobody has heard of for a while, and says who has begun. */
    private void airing() {
        int now = (int) lives.values().stream().filter(one -> alive(one.bit)).count();
        if (now != going) version++;
        going = now;
        if (now == 0) return;
        for (Bit one : lives()) {
            if (!follows(one.player()) || !airing.add(one.id())) continue;
            if (!phone.look().cubitNews || phone.page() instanceof CubitPage && phone.up() && !phone.locked()) continue;
            phone.notices.post(App.CUBIT, "LIVE " + one.player(), App.CUBIT.title(), Canvas.say("cubit.is_live", person(one.player()).name), () -> phone.open(App.CUBIT, "live:" + one.id()));
        }
    }

    @Override
    public void posted(String ticket, @Nullable String id) {
        for (Sending one : saved.sending) if (one.ticket.equals(ticket)) one.busy = false;
        if (id != null) {
            saved.sending.removeIf(one -> one.ticket.equals(ticket));
            saved.posted.add(System.currentTimeMillis());
            Notices.sound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.4F, 0.5F);
        }
        version++;
        keep();
    }

    // ---------------------------------------------------------------- what's to be seen

    Person person(UUID player) {
        Person one = people.get(player);
        if (one != null) return one;
        String name = player.equals(me()) ? account.name() : tagged.get(player);
        // A picture can be seen here of somebody who has never been in Cubit.
        if (name == null) {
            Contacts.Contact known = phone.contacts.of(player);
            if (known == null) known = phone.roster.of(player);
            name = known == null ? "" : known.name;
        }
        return new Person(player, name, "");
    }

    /** What players who aren't in Cubit are called, by the posts they can be seen in. Whoever is in it has said so themselves, and that counts more. */
    private final Map<UUID, String> tagged = new HashMap<>();

    /** Who can be seen in a post, without anybody that the player doesn't want to see. */
    List<Bit.Tag> tags(Bit post) {
        return post.shot() == null ? List.of() : post.shot().tags().stream().filter(one -> !blocks(one.player())).toList();
    }

    UUID me() {
        return cubit.me();
    }

    boolean mine(Bit bit) {
        return bit.player().equals(me());
    }

    /** Whether this phone has made it, so it can also take it away again. */
    boolean own(Bit bit) {
        return bit.key().equals(cubit.key());
    }

    private @Nullable String rule(String about) {
        Bit rule = rules.get(about);
        return rule == null || !rule.on() ? null : rule.text();
    }

    boolean banned(UUID player) {
        return Bit.BANNED.equals(rule(player.toString()));
    }

    /** Whether anybody can see it. */
    private boolean open(Bit bit) {
        return bit.on() && allowed(bit);
    }

    private boolean allowed(Bit bit) {
        if (banned(bit.player())) return false;
        String rule = rule(bit.id());
        return !Bit.REMOVED.equals(rule) && (Bit.KEPT.equals(rule) || reported(bit.id()) < REPORTS);
    }

    int reported(String id) {
        int count = 0;
        for (Bit one : reports.getOrDefault(id, Map.of()).values()) if (one.on() && !banned(one.player())) count++;
        return count;
    }

    /** Whether this player should see it. */
    boolean shows(Bit bit) {
        return bit.on() && !hides(bit);
    }

    /** Whether nobody, or not this player, may see it, which isn't the same as whether it's still there. */
    boolean hides(Bit bit) {
        return !allowed(bit) || saved.blocked.contains(bit.player()) || saved.away.contains(bit.id());
    }

    @Nullable Bit post(String id) {
        Bit post = posts.get(id);
        return post != null && post.on() ? post : null;
    }

    private final Map<String, Object> lists = new HashMap<>();
    private int counted = -1;

    /** Lists are only made again when something's new. */
    @SuppressWarnings("unchecked")
    private <T> List<T> list(String name, java.util.function.Supplier<List<T>> make) {
        if (counted != version) lists.clear();
        counted = version;
        List<T> list = (List<T>) lists.get(name);
        if (list == null) lists.put(name, list = make.get());
        return list;
    }

    /** All of them, the newest ones first. */
    List<Bit> newest() {
        return list("newest", () -> {
            List<Bit> all = new ArrayList<>(posts.values().stream().filter(this::shows).toList());
            all.sort(Comparator.comparingLong(Bit::time).thenComparing(Bit::id));
            // Whoever posts all day long doesn't have all of the room.
            Map<String, Integer> days = new HashMap<>();
            all.removeIf(post -> days.merge(post.player() + " " + post.time() / DAY, 1, Integer::sum) > EACH);
            return List.copyOf(all.reversed());
        });
    }

    /** From this player and whoever they follow. */
    List<Bit> following() {
        return list("following", () -> newest().stream().filter(post -> mine(post) || follows(post.player())).toList());
    }

    /** What others like, as long as it isn't too old. */
    List<Bit> popular() {
        return list("popular", () -> {
            long now = System.currentTimeMillis();
            Map<String, Double> worth = new HashMap<>();
            for (Bit post : newest()) worth.put(post.id(), (1 + 2 * likes(post.id()) + 3 * comments(post.id()).size()) / Math.pow((now - post.time()) / 3_600_000.0 + 12, 1.1));
            return newest().stream().sorted(Comparator.comparingDouble((Bit post) -> -worth.get(post.id())).thenComparing(post -> -post.time())).toList();
        });
    }

    List<Bit> videos() {
        return list("videos", () -> popular().stream().filter(post -> post.shot().video()).toList());
    }

    List<Bit> by(UUID player) {
        return list("by " + player, () -> newest().stream().filter(post -> post.player().equals(player)).toList());
    }

    int likes(String id) {
        int count = 0;
        for (Bit one : likes.getOrDefault(id, Map.of()).values()) if (one.on() && !banned(one.player())) count++;
        return count;
    }

    boolean liked(String id) {
        Bit mine = likes.getOrDefault(id, Map.of()).get(me());
        return mine != null && mine.on();
    }

    /** Who likes it. */
    List<UUID> likers(String id) {
        return list("likers " + id, () -> likes.getOrDefault(id, Map.of()).values().stream().filter(one -> one.on() && !banned(one.player())).sorted(Comparator.comparingLong(one -> -one.time())).map(Bit::player).toList());
    }

    /** What's written below it, the oldest one first. */
    List<Bit> comments(String id) {
        return list("comments " + id, () -> comments.getOrDefault(id, Map.of()).values().stream().filter(this::shows).sorted(Comparator.comparingLong(Bit::time)).toList());
    }

    boolean follows(UUID player) {
        Bit mine = follows.getOrDefault(player, Map.of()).get(me());
        return mine != null && mine.on();
    }

    List<UUID> followers(UUID player) {
        return list("followers " + player, () -> follows.getOrDefault(player, Map.of()).values().stream().filter(one -> one.on() && !banned(one.player())).sorted(Comparator.comparingLong(one -> -one.time())).map(Bit::player).toList());
    }

    List<UUID> followed(UUID player) {
        return list("followed " + player, () -> follows.entrySet().stream().filter(one -> one.getValue().containsKey(player) && one.getValue().get(player).on() && !banned(one.getKey())).map(Map.Entry::getKey).sorted(Comparator.comparing(one -> person(one).name.toLowerCase(Locale.ROOT))).toList());
    }

    /** Players whose names have that in them, the ones that start with it first. */
    List<Person> found(String words) {
        String small = words.toLowerCase(Locale.ROOT);
        return list("found " + small, () -> people.values().stream().filter(one -> one.name.toLowerCase(Locale.ROOT).contains(small) && !banned(one.player) && !saved.blocked.contains(one.player))
            .sorted(Comparator.comparing((Person one) -> !one.name.toLowerCase(Locale.ROOT).startsWith(small)).thenComparing(one -> one.name.toLowerCase(Locale.ROOT))).toList());
    }

    List<Bit> about(String words) {
        String small = words.toLowerCase(Locale.ROOT);
        return list("about " + small, () -> newest().stream().filter(post -> post.text().toLowerCase(Locale.ROOT).contains(small)).toList());
    }

    /** What was reported and nobody has decided about yet, the most reported ones first. Posts and comments. */
    List<Bit> judged() {
        return list("judged", () -> {
            List<Bit> all = new ArrayList<>();
            for (String id : reports.keySet()) {
                if (reported(id) == 0 || rule(id) != null) continue;
                Bit bit = posts.containsKey(id) ? posts.get(id) : live(id);
                if (bit == null) for (Map<String, Bit> one : comments.values()) if (one.containsKey(id)) bit = one.get(id);
                // A picture only as long as it's still the same one.
                if (bit == null) for (Bit report : reports.get(id).values()) {
                    UUID player = pictured(report);
                    Bit photo = player == null ? null : phone.profiles.bit(player);
                    if (photo != null && photo.id().equals(id)) bit = photo;
                }
                if (bit != null && bit.on() && !banned(bit.player())) all.add(bit);
            }
            all.sort(Comparator.comparingInt((Bit bit) -> -reported(bit.id())).thenComparing(bit -> -bit.time()));
            return all;
        });
    }

    /** Reported ones that this phone only knows the numbers of. */
    List<String> unknown() {
        // There's nothing left to look at of a live that's over.
        return reports.entrySet().stream().filter(one -> one.getValue().values().stream().noneMatch(report -> report.text().startsWith(LIVE) || report.text().startsWith(PHOTO))).map(Map.Entry::getKey)
            .filter(id -> reported(id) > 0 && rule(id) == null && !posts.containsKey(id) && comments.values().stream().noneMatch(one -> one.containsKey(id))).toList();
    }

    /** What others did that this player wants to know about, the newest first. */
    List<Bit> news() {
        return list("news", () -> {
            List<Bit> all = new ArrayList<>();
            for (Bit post : posts.values()) {
                if (!post.on() || !mine(post)) continue;
                all.addAll(likes.getOrDefault(post.id(), Map.of()).values());
                all.addAll(comments.getOrDefault(post.id(), Map.of()).values());
            }
            all.addAll(follows.getOrDefault(me(), Map.of()).values());
            all.removeIf(bit -> !bit.on() || mine(bit) || banned(bit.player()) || saved.blocked.contains(bit.player()) || bit.kind() == Bit.Kind.COMMENT && !shows(bit));
            all.sort(Comparator.comparingLong(Bit::time).reversed());
            return List.copyOf(all.subList(0, Math.min(200, all.size())));
        });
    }

    int unread() {
        int count = 0;
        for (Bit bit : news()) if (bit.time() > saved.looked) count++;
        return count;
    }

    boolean fresh(Bit bit) {
        return bit.time() > saved.looked;
    }

    /** The player has seen all of it. @return up to when they had before */
    long looked() {
        long before = saved.looked;
        saved.looked = saved.told = Math.max(saved.looked, news().stream().mapToLong(Bit::time).max().orElse(0));
        phone.notices.remove(App.CUBIT);
        version++;
        keep();
        return before;
    }

    static String words(Feed feed, Bit bit) {
        String name = feed.person(bit.player()).name;
        return switch (bit.kind()) {
            case LIKE -> Canvas.say("cubit.liked", name);
            case COMMENT -> Canvas.say("cubit.commented", name, bit.text());
            default -> Canvas.say("cubit.followed", name);
        };
    }

    /** At the top of the glass and on the lock screen. Not what happened long ago, or before the phone could know. */
    private void tell() {
        long now = System.currentTimeMillis(), last = saved.told;
        List<Bit> fresh = news().stream().filter(bit -> bit.time() > saved.told && now - bit.time() < 3 * DAY && !person(bit.player()).name.isEmpty()).toList();
        if (fresh.isEmpty()) return;
        for (Bit bit : fresh) last = Math.max(last, bit.time());
        saved.told = last;
        keep();
        if (!phone.look().cubitNews || phone.page() instanceof CubitPage && phone.up() && !phone.locked()) return;
        // Not one for each if there are many of them.
        for (Bit bit : fresh.subList(0, Math.min(3, fresh.size())).reversed()) {
            String to = bit.kind() == Bit.Kind.FOLLOW ? "player:" + bit.player() : "post:" + bit.about();
            phone.notices.post(App.CUBIT, bit.kind() + " " + bit.player() + " " + bit.about(), App.CUBIT.title(), words(this, bit), () -> phone.open(App.CUBIT, to));
        }
    }

    // ---------------------------------------------------------------- what the player does

    /** Shows it at once. The phone's own word for it comes back a moment later. */
    private void say(Bit.Kind kind, String about, @Nullable UUID whose, boolean on, String text, @Nullable Bit before) {
        long now = System.currentTimeMillis();
        take(new Bit(kind, "", about, me(), cubit.key(), now, before == null ? now / 1000 : Math.max(before.stamp(), now / 1000), on, text, null));
        version++;
        cubit.say(kind, about, whose, on, text);
    }

    /** Whether there's a way to do anything but look. */
    boolean able() {
        return cubit.able() && !banned(me());
    }

    void like(Bit post, boolean on) {
        if (able() && liked(post.id()) != on) say(Bit.Kind.LIKE, post.id(), post.player(), on, "", likes.getOrDefault(post.id(), Map.of()).get(me()));
    }

    void follow(UUID player, boolean on) {
        if (able() && !player.equals(me()) && follows(player) != on) say(Bit.Kind.FOLLOW, player.toString(), player, on, "", follows.getOrDefault(player, Map.of()).get(me()));
    }

    void comment(Bit post, String text) {
        String clean = Letter.clean(text);
        if (able() && !clean.isEmpty()) cubit.comment(post.id(), post.player(), clean.length() > Bit.WORDS ? clean.substring(0, Bit.WORDS) : clean);
    }

    void report(Bit bit, String why) {
        saved.away.add(bit.id());
        keep();
        version++;
        // A picture can also be seen without Cubit, and then it's only gone from this phone.
        if (able() && phone.look().cubit) say(Bit.Kind.REPORT, bit.id(), null, true, bit.kind() == Bit.Kind.LIVE ? LIVE + why : bit.kind() == Bit.Kind.MEMBER ? PHOTO + brief(bit.player()) + " " + why : why, null);
    }

    void block(UUID player, boolean on) {
        if (on) saved.blocked.add(player);
        else saved.blocked.remove(player);
        if (on) follow(player, false);
        version++;
        keep();
    }

    boolean blocks(UUID player) {
        return saved.blocked.contains(player);
    }

    List<UUID> blocked() {
        return List.copyOf(saved.blocked);
    }

    void remove(Bit bit) {
        if (!own(bit)) return;
        cubit.remove(bit);
        take(new Bit(bit.kind(), bit.id(), bit.about(), bit.player(), bit.key(), bit.time(), bit.stamp(), false, "", null));
        version++;
    }

    /** What OddSense has decided. */
    void rule(String about, String what) {
        if (cubit.decides()) say(Bit.Kind.RULE, about, null, true, what, rules.get(about));
    }

    // ---------------------------------------------------------------- posting

    /** Whether it was made in the game: with the phone's camera, or out of what that has made. */
    boolean game(Path photo) {
        return phone.photos.facts.of(photo).game();
    }

    /** Whether it was enough for today. */
    boolean full() {
        long now = System.currentTimeMillis();
        saved.posted.removeIf(time -> time == null || now - time > DAY);
        return saved.posted.size() >= MINE;
    }

    List<Sending> sending() {
        return saved.sending;
    }

    float part(Sending one) {
        return Math.max(0, cubit.part(one.ticket));
    }

    /** @param tags who can be seen in it */
    void post(Path photo, String text, List<Bit.Tag> tags) {
        if (!able() || full() || !game(photo)) return;
        Sending one = new Sending();
        one.ticket = Letter.newId();
        one.photo = photo.getFileName().toString();
        one.tags = new ArrayList<>(tags);
        String clean = Letter.clean(text);
        one.text = clean.length() > Bit.CAPTION ? clean.substring(0, Bit.CAPTION) : clean;
        saved.sending.add(one);
        send(one);
    }

    void send(Sending one) {
        Path photo = phone.photos.named(one.photo);
        if (one.busy || photo == null || !Files.exists(photo)) return;
        one.busy = true;
        keep();
        media.prepare(photo, ready -> {
            if (ready == null || !saved.sending.contains(one)) {
                one.busy = false;
                return;
            }
            Media.Shot shot = ready.shot();
            Path tiny = media.file(one.ticket + "-small.jpg");
            media.blur(shot, look -> media.small(shot, tiny, SMALL, (wide, high) -> {
                if (wide == 0) one.busy = false;
                else cubit.post(new Cubit.Draft(one.ticket, tiny, ready.send(), shot.video ? Letter.Parcel.Sort.VIDEO : Letter.Parcel.Sort.PHOTO, wide, high, shot.wide, shot.high, shot.seconds, look, one.text, List.copyOf(one.tags)));
            }));
        });
    }

    void forget(Sending one) {
        if (one.busy) return;
        saved.sending.remove(one);
        keep();
    }

    // ---------------------------------------------------------------- pictures

    /** @param large as large as it is, or only for a small place */
    Media.Shot shot(Bit post, boolean large) {
        return (large ? this.large : small).computeIfAbsent(post.id(), id -> {
            Letter.Parcel parcel = large ? post.shot().large() : post.shot().small();
            Media.Shot shot = new Media.Shot();
            shot.video = parcel.sort() == Letter.Parcel.Sort.VIDEO;
            shot.wide = parcel.wide();
            shot.high = parcel.high();
            shot.seconds = parcel.seconds();
            byte[] look = post.shot().small().look();
            shot.look = look.length == 0 ? null : Base64.getEncoder().encodeToString(look);
            String name = name(id, large) + (shot.video ? ".mov" : ".jpg");
            if (Files.exists(media.file(name))) shot.file = name;
            return shot;
        });
    }

    private static String name(String id, boolean large) {
        return id.substring(0, 40) + (large ? "l" : "s");
    }

    /** Gets it, unless it's there or on its way. */
    void bring(Bit post, boolean large) {
        Media.Shot shot = shot(post, large);
        String name = name(post.id(), large);
        if (shot.file != null || shot.gone || !busy.add(name)) return;
        cubit.fetch(large ? post.shot().large() : post.shot().small(), media.arriving(name), fine -> {
            if (fine) media.arrived(name, shot, done -> busy.remove(name));
            else {
                shot.gone = true;
                busy.remove(name);
            }
        });
    }

    /** How much of the large one is there, or -1 if it isn't on its way. */
    float part(Bit post) {
        return shot(post, true).file != null ? -1 : cubit.part(post.shot().large().hash());
    }

    /** What couldn't be brought here gets another chance. */
    void again() {
        for (Media.Shot shot : small.values()) shot.gone = false;
        for (Media.Shot shot : large.values()) shot.gone = false;
    }

    /** The best there is right now. */
    Photos.@Nullable Shown picture(Bit post, boolean large) {
        if (large) {
            bring(post, true);
            Media.Shot best = shot(post, true);
            Photos.Shown shown = best.file == null ? null : media.shown(best, true);
            if (shown != null) return shown;
        }
        if (!large || shot(post, true).file == null) bring(post, false);
        return media.shown(shot(post, false), false);
    }

    // ---------------------------------------------------------------- what's asked for

    private List<String> watched = List.of();
    private long asked;

    /** What's on the glass, so what's said about it stays up to date. */
    void watch(Collection<String> ids) {
        // Whether somebody has reported a live has to be known before it's shown, and the same for pictures of players.
        List<String> now = java.util.stream.Stream.of(ids.stream(), lives.values().stream().map(Airing::bit).filter(this::alive).map(Bit::id), phone.profiles.seen().stream()).flatMap(one -> one).distinct().sorted().toList();
        long time = System.currentTimeMillis();
        if (now.equals(watched) || time - asked < 700) return;
        watched = now;
        asked = time;
        cubit.about(now);
    }

    void older(long before, LongConsumer done) {
        cubit.older(before, done);
    }

    // ---------------------------------------------------------------- in messages

    private static final Pattern LINK = Pattern.compile("(?:Cubit|Ender) (post|live) by (\\w{1,16}) #([\\w-]{43})");

    /** What stands for a post or a live in a message. Phones that know Cubit show that instead. The first ones still said Ender, as it was called then. */
    String link(Bit post) {
        return "Cubit " + (post.kind() == Bit.Kind.LIVE ? "live" : "post") + " by " + person(post.player()).name + " #" + Base64.getUrlEncoder().withoutPadding().encodeToString(HexFormat.of().parseHex(post.id()));
    }

    /** Who it's from, its number, and whether it's a post or a live, or null if it's just words. */
    static String @Nullable [] linked(String text) {
        Matcher found = LINK.matcher(text);
        if (!found.matches()) return null;
        try {
            return new String[]{found.group(2), HexFormat.of().formatHex(Base64.getUrlDecoder().decode(found.group(3))), found.group(1)};
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** As in now, 5m, 3h or 2d. */
    static String ago(long time) {
        long minutes = Math.max(0, System.currentTimeMillis() - time) / 60_000;
        if (minutes < 1) return Canvas.say("cubit.now");
        if (minutes < 60) return minutes + "m";
        if (minutes < 24 * 60) return minutes / 60 + "h";
        if (minutes < 7 * 24 * 60) return minutes / (24 * 60) + "d";
        LocalDate day = LocalDate.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault());
        return java.time.format.DateTimeFormatter.ofPattern(day.getYear() == LocalDate.now().getYear() ? "MMM d" : "MMM d, yyyy", Locale.US).format(day);
    }

    /** As in 999, 1.2K or 34K. */
    static String count(int number) {
        if (number < 1000) return String.valueOf(number);
        if (number < 100_000) return String.format(Locale.ROOT, "%.1fK", Math.floor(number / 100.0) / 10).replace(".0", "");
        return number / 1000 + "K";
    }

    boolean known(UUID player) {
        return Objects.requireNonNullElse(people.get(player), new Person(player, "", "")).name.length() > 0;
    }
}
