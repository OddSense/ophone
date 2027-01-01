package com.studiobing.ophone.far;

import org.jspecify.annotations.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.crypto.Cipher;

/**
 * One thing that somebody has done in Cubit. On a relay there's always only the newest one with the same address, so taking a like back is another one
 * in its place that says so. They're closed with a key that every phone has, which keeps them out of other programs that look at the same relays, but
 * they're no secret.
 *
 * @param id its own, for a post, a comment and a live, which nobody else can make another one with
 * @param about the post or comment it's about, or the player
 * @param key whose it is, as relays write it
 * @param time when it was made
 * @param stamp when it was changed the last time, in seconds
 * @param on false once it was taken back
 */
public record Bit(Kind kind, String id, String about, UUID player, String key, long time, long stamp, boolean on, String text, @Nullable Shot shot) {
    public enum Kind {
        MEMBER, POST, LIKE, COMMENT, FOLLOW, REPORT,
        /** What OddSense has decided about something. */
        RULE,
        /** That somebody is live, which is said again and again for as long as it's true. There's only ever one of a player, and what goes on in it is {@link Air}. */
        LIVE;

        int longest() {
            return this == POST ? CAPTION : this == COMMENT ? WORDS : this == LIVE ? TITLE : 40;
        }

        /** Whether it has a number of its own that others can talk about. */
        boolean own() {
            return this == POST || this == COMMENT || this == LIVE;
        }
    }

    /**
     * Somebody who can be seen in a photo or a video, as the phone that took it has noticed.
     *
     * @param x where in the photo, from 0 at its left to 1 at its right. In a video nobody stays in one place, so there it's -1
     * @param y the same from its top
     */
    public record Tag(UUID player, String name, float x, float y) {
        /** The most there are in one. */
        public static final int MOST = 20;
        private static final Pattern NAME = Pattern.compile("[.*]?\\w{1,16}");

        public static boolean named(String name) {
            return NAME.matcher(name).matches();
        }

        /** Whether it can be pointed at. */
        public boolean placed() {
            return x >= 0;
        }

        /** What somebody else has written may be anything. */
        public boolean fine() {
            return player != null && name != null && named(name) && (x == -1 && y == -1 || x >= 0 && x <= 1 && y >= 0 && y <= 1);
        }

        public Tag at(float x, float y) {
            return new Tag(player, name, x, y);
        }
    }

    /**
     * The photo or video of a post, and a small picture of it for wherever there are many.
     *
     * @param tags who can be seen in it. Phones that don't know about that yet leave it out
     */
    public record Shot(Letter.Parcel small, Letter.Parcel large, List<Tag> tags) {
        public boolean video() {
            return large.sort() == Letter.Parcel.Sort.VIDEO;
        }
    }

    /** What a rule can say. */
    public static final String REMOVED = "removed", KEPT = "kept", BANNED = "banned";
    public static final int CAPTION = 1000, WORDS = 300, TITLE = 60, KIND = 30078;
    private static final int LONGEST = 24_000, SMALL = 200_000;
    private static final byte[] KEY = Curve.sha().digest("oPhone Ender 1 key".getBytes(StandardCharsets.UTF_8));

    /** Everything on the relays still goes by its first name, Ender, or nobody would see the posts from before anymore. */
    static String tag(Kind kind) {
        return "ophone-ender-" + kind.name().toLowerCase(Locale.ROOT);
    }

    private static String hash(String... parts) {
        return HexFormat.of().formatHex(Curve.sha().digest(String.join("\n", parts).getBytes(StandardCharsets.UTF_8)));
    }

    /** What stands for a player on a relay. */
    static String address(UUID player) {
        return hash("oPhone Ender 1 player", player.toString());
    }

    /** Belongs to the key, so nobody can put something else in its place. */
    static String id(Kind kind, String key, String nonce) {
        return hash("oPhone Ender 1 " + kind, key, nonce);
    }

    static boolean isId(String text) {
        return text.length() == 64 && text.chars().allMatch(one -> one >= '0' && one <= '9' || one >= 'a' && one <= 'f');
    }

    private static @Nullable UUID uuid(String text) {
        try {
            return text.length() == 36 ? UUID.fromString(text) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The player it's about, if it is about one. */
    public @Nullable UUID whom() {
        return uuid(about);
    }

    /** Where it is on a relay, together with the key. */
    static String place(Kind kind, String id, String about) {
        UUID whom = uuid(about);
        return switch (kind) {
            case POST, COMMENT -> id;
            case LIVE -> "live";
            default -> kind.name().toLowerCase(Locale.ROOT) + "-" + (whom == null ? about : address(whom));
        };
    }

    // ---------------------------------------------------------------- closing and opening

    static String closed(JsonObject json) throws GeneralSecurityException {
        byte[] nonce = new byte[12];
        Curve.RANDOM.nextBytes(nonce);
        return Base64.getEncoder().encodeToString(Seal.join(nonce, Seal.file(Cipher.ENCRYPT_MODE, KEY, nonce, Event.GSON.toJson(json).getBytes(StandardCharsets.UTF_8))));
    }

    static @Nullable JsonObject opened(Event event) {
        return opened(event, KIND);
    }

    static @Nullable JsonObject opened(Event event, int kind) {
        if (event.kind() != kind || event.content().length() > LONGEST) return null;
        try {
            byte[] all = Base64.getDecoder().decode(event.content());
            if (all.length < 28) return null;
            return JsonParser.parseString(new String(Seal.file(Cipher.DECRYPT_MODE, KEY, Arrays.copyOf(all, 12), Arrays.copyOfRange(all, 12, all.length)), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (GeneralSecurityException | RuntimeException e) {
            return null;
        }
    }

    /**
     * @param nonce what its id is made from, for whatever has its own
     * @param whose the player who should hear about it, or whose it is for a post
     */
    static Event event(byte[] secret, Kind kind, String nonce, String about, @Nullable UUID whose, long time, long stamp, boolean on, String text, @Nullable Shot shot) throws GeneralSecurityException {
        JsonObject json = new JsonObject();
        json.addProperty("time", time);
        json.addProperty("on", on);
        if (!about.isEmpty()) json.addProperty("about", about);
        if (!text.isEmpty()) json.addProperty("text", text);
        if (!nonce.isEmpty()) json.addProperty("nonce", nonce);
        if (shot != null) {
            json.add("small", parcel(shot.small));
            json.add("large", parcel(shot.large));
            if (!shot.tags.isEmpty()) json.add("tags", tags(shot.tags));
        }
        String id = nonce.isEmpty() ? "" : id(kind, HexFormat.of().formatHex(Curve.open(secret)), nonce);
        List<List<String>> tags = new ArrayList<>(List.of(List.of("d", place(kind, id, about)), List.of("t", tag(kind))));
        if (isId(about)) tags.add(List.of("e", about));
        if (whose != null) tags.add(List.of("p", address(whose)));
        return Event.of(secret, stamp, KIND, tags, closed(json));
    }

    static @Nullable Kind kind(Event event) {
        String tag = event.tag("t");
        for (Kind kind : Kind.values()) if (tag(kind).equals(tag)) return kind;
        return null;
    }

    /** @param by who the key belongs to
     *  @return null if there's anything wrong with it */
    static @Nullable Bit read(Event event, UUID by) {
        Kind kind = kind(event);
        JsonObject json = kind == null || kind == Kind.MEMBER ? null : opened(event);
        if (json == null) return null;
        try {
            boolean on = json.get("on").getAsBoolean();
            String about = text(json, "about"), text = Letter.clean(text(json, "text")), nonce = text(json, "nonce");
            boolean own = kind.own(), whose = kind == Kind.POST || kind == Kind.LIVE;
            if (nonce.length() > 64 || own == nonce.isEmpty() || text.length() > kind.longest()) return null;
            boolean player = uuid(about) != null;
            if (whose ? !about.isEmpty() : kind == Kind.FOLLOW ? !player : kind == Kind.RULE ? !player && !isId(about) : !isId(about)) return null;
            String id = own ? id(kind, event.from(), nonce) : "";
            if (!place(kind, id, about).equals(event.tag("d")) || isId(about) && !about.equals(event.tag("e")) || whose && !address(by).equals(event.tag("p"))) return null;
            Shot shot = kind != Kind.POST || !on ? null : new Shot(parcel(json.getAsJsonObject("small")), parcel(json.getAsJsonObject("large")), tags(json));
            if (shot != null && (shot.small.sort() != Letter.Parcel.Sort.PHOTO || shot.large.sort().ordinal() > Letter.Parcel.Sort.VIDEO.ordinal() || shot.small.size() > SMALL)) return null;
            if (kind == Kind.COMMENT && on && text.isEmpty()) return null;
            // Nobody can be the newest by saying it's tomorrow.
            long time = Math.min(json.get("time").getAsLong(), event.time() * 1000 + 999);
            return new Bit(kind, id, about, by, event.from(), time, event.time(), on, on ? text : "", shot);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String text(JsonObject json, String name) {
        return json.has(name) ? json.get(name).getAsString() : "";
    }

    private static JsonArray tags(List<Tag> tags) {
        JsonArray all = new JsonArray();
        for (Tag tag : tags) {
            JsonObject one = new JsonObject();
            one.addProperty("player", tag.player.toString());
            one.addProperty("name", tag.name);
            if (tag.placed()) {
                // Nobody can see less than that.
                one.addProperty("x", Math.round(tag.x * 1000) / 1000.0);
                one.addProperty("y", Math.round(tag.y * 1000) / 1000.0);
            }
            all.add(one);
        }
        return all;
    }

    /** Whoever's in there and fine, but everybody only once. A post is still a post without them. */
    private static List<Tag> tags(JsonObject json) {
        Map<UUID, Tag> all = new LinkedHashMap<>();
        if (!(json.get("tags") instanceof JsonArray tags)) return List.of();
        for (var one : tags) {
            if (all.size() >= Tag.MOST) break;
            try {
                JsonObject in = one.getAsJsonObject();
                Tag tag = new Tag(uuid(text(in, "player")), text(in, "name"), in.has("x") ? in.get("x").getAsFloat() : -1, in.has("y") ? in.get("y").getAsFloat() : -1);
                if (tag.fine()) all.putIfAbsent(tag.player, tag);
            } catch (RuntimeException e) {
                // The others may be fine.
            }
        }
        return List.copyOf(all.values());
    }

    static JsonObject parcel(Letter.Parcel parcel) {
        JsonObject json = new JsonObject();
        Base64.Encoder to = Base64.getEncoder();
        json.addProperty("sort", parcel.sort().name());
        json.add("places", Event.GSON.toJsonTree(parcel.places()));
        json.addProperty("key", to.encodeToString(parcel.key()));
        json.addProperty("nonce", to.encodeToString(parcel.nonce()));
        json.addProperty("hash", parcel.hash());
        json.addProperty("size", parcel.size());
        json.addProperty("wide", parcel.wide());
        json.addProperty("high", parcel.high());
        json.addProperty("seconds", parcel.seconds());
        json.addProperty("look", to.encodeToString(parcel.look()));
        return json;
    }

    static Letter.Parcel parcel(JsonObject json) {
        Base64.Decoder from = Base64.getDecoder();
        List<String> places = new ArrayList<>();
        for (var one : json.getAsJsonArray("places")) places.add(one.getAsString());
        Letter.Parcel parcel = new Letter.Parcel(Letter.Parcel.Sort.valueOf(json.get("sort").getAsString()), List.copyOf(places), from.decode(json.get("key").getAsString()), from.decode(json.get("nonce").getAsString()),
            json.get("hash").getAsString(), json.get("size").getAsInt(), json.get("wide").getAsInt(), json.get("high").getAsInt(), Math.max(0, json.get("seconds").getAsInt()), from.decode(json.get("look").getAsString()));
        int most = 16_384;
        if (places.isEmpty() || places.size() > Letter.PLACES || places.stream().anyMatch(one -> one.length() > 300) || parcel.key().length != 32 || parcel.nonce().length != 12 || !isId(parcel.hash()) || parcel.size() < 16 || parcel.size() > Depot.MOST
            || parcel.wide() < 1 || parcel.high() < 1 || parcel.wide() > most || parcel.high() > most || parcel.look().length > 4000) throw new IllegalArgumentException("Not a photo");
        return parcel;
    }
}
