package com.studiobing.ophone.far;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Something one phone has for another. It's signed by the phone it's from and closed for the one it's to, and only that one can find out who has written
 * it. All of them are one of a few sizes, so a relay can't tell from it what's inside.
 *
 * @param id the same however many relays bring it
 * @param about the letter it answers or reacts to
 * @param ids the letters that have arrived or that were read
 * @param group the conversation it belongs to, if there's more than one other player in it
 * @param view what a place in the text looks like on a map, as a small picture
 * @param more what it has besides its words, like an effect, which phones from before leave out. What's in there is up to Messages
 */
public record Letter(String id, long time, UUID from, UUID to, Kind kind, String text, @Nullable Parcel parcel, @Nullable String about, List<String> ids, @Nullable Group group, byte @Nullable [] view, @Nullable String more) {
    public enum Kind {
        TEXT, PARCEL, REACTION,
        /** Its letters are there, somebody has looked at them, and its photo doesn't have to be kept for this phone anymore. */
        ARRIVED, READ, TAKEN,
        /** Something about a call, see Calls. */
        CALL,
        /** Only says what a group is like now. */
        GROUP,
        /** A photo for a group is on its way over the server, with the same number. */
        COMING,
        /** Something doesn't work, for whoever makes oPhone, or a photo of that. */
        REPORT,
        /** What an app tells the same one on the other phone, like where somebody is. Phones from before leave it out. */
        SIGN,
        /** Its words have been changed, it has been taken back, or somebody has chosen something in it. It says which one that is, and phones from before leave it out. */
        EDIT, UNSENT, VOTE,
        /** What a message has besides its words, if those go another way. */
        MORE;

        /** Whether it only changes another one, so nobody has to hear that it's there. */
        public boolean quiet() {
            return this == REACTION || this == SIGN || this == EDIT || this == UNSENT || this == VOTE || this == MORE;
        }

        private boolean answers() {
            return this == REACTION || this == EDIT || this == UNSENT || this == VOTE || this == MORE;
        }
    }

    /** @param player their account, or null if it isn't a real one */
    public record Member(@Nullable UUID player, String name) {
        private static final Pattern NAME = Pattern.compile("[.*]?\\w{1,16}");

        /** Whether that could be the same one. Names are only for whoever has no account. */
        public boolean is(@Nullable UUID who, String called) {
            return player != null && who != null ? player.equals(who) : name.equalsIgnoreCase(called);
        }
    }

    /**
     * What the phone that has written it knows about the group. Everybody in it gets every letter from the one who has written it, so nobody has to be
     * asked who else is in it.
     *
     * @param title empty if it's called like the ones in it
     * @param stamp goes up with everything that changes, so the newest counts
     * @param members all of them, or none if that hasn't changed since the last letter
     * @param photo which picture it has, empty if it has none anymore, or null if that phone doesn't know of any, as phones from before never do
     */
    public record Group(String id, String title, int stamp, List<Member> members, @Nullable String photo) {
        public static final int TITLE = 40, MOST = 12;

        public Group(String id, String title, int stamp, List<Member> members) {
            this(id, title, stamp, members, null);
        }
    }

    /** One that isn't for a group. */
    public Letter(String id, long time, UUID from, UUID to, Kind kind, String text, @Nullable Parcel parcel, @Nullable String about, List<String> ids) {
        this(id, time, from, to, kind, text, parcel, about, ids, null);
    }

    public Letter(String id, long time, UUID from, UUID to, Kind kind, String text, @Nullable Parcel parcel, @Nullable String about, List<String> ids, @Nullable Group group) {
        this(id, time, from, to, kind, text, parcel, about, ids, group, null, null);
    }

    /**
     * A photo or a video. It's too large for a relay, so it's somewhere else and just as closed, and the key to it is in here.
     *
     * @param places where it is, one as good as the other
     * @param hash of what's there
     * @param size of what's there
     * @param look what it looks like, very small
     */
    public record Parcel(Sort sort, List<String> places, byte[] key, byte[] nonce, String hash, int size, int wide, int high, int seconds, byte[] look) {
        public enum Sort {
            PHOTO, VIDEO,
            /** Something to listen to: in a conversation, after nobody has picked up, and what's said before that. Phones from before don't get these. */
            VOICE, VOICEMAIL, GREETING
        }
    }

    public static final int LONGEST = 4000, LOOK = 12_000, MORE = 6000;
    private static final byte[] FOR = "oPhone letter 1".getBytes(StandardCharsets.UTF_8);
    /** All they can be long, with what makes them that long. */
    private static final int[] SIZES = {512, 1024, 2048, 4096, 8192, 16_384, 32_768};
    static final int LARGEST = (SIZES[SIZES.length - 1] + Seal.MORE + 2) / 3 * 4, IDS = 100, PLACES = 4;

    /** A new number for one. */
    public static String newId() {
        byte[] id = new byte[16];
        Curve.RANDOM.nextBytes(id);
        return HexFormat.of().formatHex(id);
    }

    private static boolean hex(String text, int length) {
        return text.length() == length && text.chars().allMatch(one -> one >= '0' && one <= '9' || one >= 'a' && one <= 'f');
    }

    /** Without anything that could look like something else than words. */
    public static String clean(String text) {
        String clean = text.replaceAll("§.?", "").replaceAll("[\\p{Cntrl}\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]+", " ").strip();
        if (clean.length() <= LONGEST) return clean;
        return clean.substring(0, Character.isHighSurrogate(clean.charAt(LONGEST - 1)) ? LONGEST - 1 : LONGEST);
    }

    // ---------------------------------------------------------------- closing and opening

    /** What's signed also says who it's for, so nobody can pass it on as if it were for somebody else. */
    private static byte[] signed(byte[] seal, byte[] what) {
        return Seal.join(FOR, seal, what);
    }

    String close(Ring mine, Claim theirs) throws GeneralSecurityException {
        byte[] what = Event.GSON.toJson(json()).getBytes(StandardCharsets.UTF_8), signature = mine.sign(signed(theirs.seal(), what));
        byte[] all = Seal.join(signature, ByteBuffer.allocate(4).putInt(what.length).array(), what);
        for (int size : SIZES) if (all.length <= size) return Base64.getEncoder().encodeToString(Seal.close(theirs.seal(), FOR, theirs.box(), Arrays.copyOf(all, size)));
        throw new GeneralSecurityException("Too long");
    }

    /** One that's been opened, but whose signature is still to be checked with the keys of whoever it says it's from. */
    record Opened(Letter letter, byte[] what, byte[] signature) {
        boolean by(Claim from, Ring mine) {
            return from.player().equals(letter.from) && Ring.signed(from.hand(), signed(mine.seal().open(), what), signature);
        }
    }

    static @Nullable Opened open(String closed, Ring mine, UUID me) {
        if (closed.length() > LARGEST) return null;
        try {
            byte[] all = Seal.open(mine.seal(), FOR, Curve.open(mine.box()), Base64.getDecoder().decode(closed));
            ByteBuffer in = ByteBuffer.wrap(all);
            byte[] signature = new byte[64];
            in.get(signature);
            int length = in.getInt();
            if (length < 2 || length > in.remaining()) return null;
            byte[] what = new byte[length];
            in.get(what);
            Letter letter = read(JsonParser.parseString(new String(what, StandardCharsets.UTF_8)).getAsJsonObject());
            return letter == null || !letter.to.equals(me) ? null : new Opened(letter, what, signature);
        } catch (GeneralSecurityException | RuntimeException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- as a text

    public JsonObject json() {
        JsonObject json = new JsonObject();
        json.addProperty("id", id);
        json.addProperty("time", time);
        json.addProperty("from", from.toString());
        json.addProperty("to", to.toString());
        json.addProperty("kind", kind.name().toLowerCase(Locale.ROOT));
        if (!text.isEmpty()) json.addProperty("text", text);
        if (about != null) json.addProperty("about", about);
        if (!ids.isEmpty()) json.add("ids", Event.GSON.toJsonTree(ids));
        if (parcel != null) {
            JsonObject in = new JsonObject();
            Base64.Encoder to = Base64.getEncoder();
            in.addProperty("sort", parcel.sort.name().toLowerCase(Locale.ROOT));
            in.add("places", Event.GSON.toJsonTree(parcel.places));
            in.addProperty("key", to.encodeToString(parcel.key));
            in.addProperty("nonce", to.encodeToString(parcel.nonce));
            in.addProperty("hash", parcel.hash);
            in.addProperty("size", parcel.size);
            in.addProperty("wide", parcel.wide);
            in.addProperty("high", parcel.high);
            in.addProperty("seconds", parcel.seconds);
            in.addProperty("look", to.encodeToString(parcel.look));
            json.add("parcel", in);
        }
        if (more != null && more.length() <= MORE) json.addProperty("more", more);
        if (view != null && view.length > 0 && view.length <= LOOK) json.addProperty("view", Base64.getEncoder().encodeToString(view));
        if (group != null) {
            JsonObject in = new JsonObject();
            in.addProperty("id", group.id);
            if (!group.title.isEmpty()) in.addProperty("title", group.title);
            in.addProperty("stamp", group.stamp);
            JsonArray members = new JsonArray();
            for (Member one : group.members) {
                JsonArray who = new JsonArray();
                who.add(one.name);
                if (one.player != null) who.add(one.player.toString());
                members.add(who);
            }
            if (!members.isEmpty()) in.add("members", members);
            if (group.photo != null) in.addProperty("photo", group.photo);
            json.add("group", in);
        }
        return json;
    }

    private static @Nullable Group group(JsonObject in) {
        String id = in.get("id").getAsString(), title = in.has("title") ? clean(in.get("title").getAsString()) : "";
        int stamp = in.get("stamp").getAsInt();
        if (!hex(id, 32) || title.length() > Group.TITLE || stamp < 0) return null;
        List<Member> members = new ArrayList<>();
        if (in.has("members")) for (JsonElement one : in.getAsJsonArray("members")) {
            JsonArray who = one.getAsJsonArray();
            String name = who.get(0).getAsString();
            if (members.size() >= Group.MOST || !Member.NAME.matcher(name).matches()) return null;
            members.add(new Member(who.size() > 1 ? UUID.fromString(who.get(1).getAsString()) : null, name));
        }
        String photo = in.has("photo") ? in.get("photo").getAsString() : null;
        return new Group(id, title, stamp, List.copyOf(members), photo == null || photo.isEmpty() || hex(photo, 32) ? photo : null);
    }

    private static List<String> list(@Nullable JsonElement from, int most, int longest) {
        List<String> all = new ArrayList<>();
        if (from instanceof JsonArray array) for (JsonElement one : array) {
            String text = one.getAsString();
            if (all.size() < most && text.length() <= longest) all.add(text);
        }
        return List.copyOf(all);
    }

    /** Null for whatever isn't just right, or is from a newer phone. */
    public static @Nullable Letter read(JsonObject json) {
        try {
            String id = json.get("id").getAsString(), about = json.has("about") ? json.get("about").getAsString() : null;
            Kind kind = Kind.valueOf(json.get("kind").getAsString().toUpperCase(Locale.ROOT));
            if (!hex(id, 32) || about != null && !hex(about, 32) || kind.answers() && about == null) return null;
            Parcel parcel = null;
            if (json.has("parcel")) {
                JsonObject in = json.getAsJsonObject("parcel");
                Base64.Decoder from = Base64.getDecoder();
                parcel = new Parcel(Parcel.Sort.valueOf(in.get("sort").getAsString().toUpperCase(Locale.ROOT)), list(in.get("places"), PLACES, 300), from.decode(in.get("key").getAsString()),
                    from.decode(in.get("nonce").getAsString()), in.get("hash").getAsString(), in.get("size").getAsInt(), in.get("wide").getAsInt(), in.get("high").getAsInt(), in.get("seconds").getAsInt(),
                    from.decode(in.get("look").getAsString()));
                if (parcel.key.length != 32 || parcel.nonce.length != 12 || !hex(parcel.hash, 64) || parcel.size < 16 || parcel.size > Depot.MOST || parcel.wide < 1 || parcel.high < 1 || parcel.wide > 8192 || parcel.high > 8192
                    || parcel.seconds < 0 || parcel.look.length > LOOK) return null;
            }
            byte[] view = json.has("view") ? Base64.getDecoder().decode(json.get("view").getAsString()) : null;
            if (view != null && view.length > LOOK) return null;
            String more = json.has("more") ? json.get("more").getAsString() : null;
            if (more != null && more.length() > MORE) return null;
            Group group = json.has("group") ? group(json.getAsJsonObject("group")) : null;
            if ((kind == Kind.PARCEL) != (parcel != null) && (kind != Kind.REPORT || about == null) || group == null && (json.has("group") || kind == Kind.GROUP || kind == Kind.COMING)) return null;
            return new Letter(id, json.get("time").getAsLong(), UUID.fromString(json.get("from").getAsString()), UUID.fromString(json.get("to").getAsString()), kind,
                json.has("text") ? clean(json.get("text").getAsString()) : "", parcel, about, list(json.get("ids"), IDS, 32), group, view, more);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
