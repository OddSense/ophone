package com.studiobing.ophone.far;

import com.studiobing.ophone.Within;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Something that's said around a live. Relays pass it on to whoever's there and forget it right away (they call that ephemeral), so nothing of it stays
 * anywhere. It's signed and closed like every {@link Bit}.
 *
 * @param live which one it's about
 * @param key what it was signed with
 * @param text a comment
 * @param hearts how many somebody has given since the last time
 * @param state only from whoever is live
 */
public record Air(What what, String live, UUID player, String key, String text, int hearts, @Nullable State state) {
    public enum What {
        /** Somebody's still watching. */
        HERE, LEFT, SAY,
        /** What the live is like right now, and where its newest pieces are. */
        STATE
    }

    /**
     * @param open what the pieces are closed with
     * @param away players that nobody should read anything of in there
     */
    public record State(int watching, long hearts, boolean paused, boolean over, byte[] open, List<Piece> pieces, List<UUID> away) {
    }

    /** A few seconds of it. @param long_ in milliseconds */
    public record Piece(int number, String place, String hash, int size, int long_) {
    }

    /** Between 20000 and 29999 nothing is kept. */
    static final int KIND = 20_378;
    static final String TAG = "ophone-ender-air";
    /** The most hearts that count at once, how many pieces there can be in one, and how large one is at most. */
    public static final int HEARTS = 60;
    static final int PIECES = 8, LARGEST = 4 << 20;
    private static final int AWAY = 200;

    static Event event(byte[] secret, What what, String live, String text, int hearts, @Nullable State state) throws GeneralSecurityException {
        JsonObject json = new JsonObject();
        json.addProperty("what", what.name());
        if (!text.isEmpty()) json.addProperty("text", text);
        if (hearts > 0) json.addProperty("hearts", hearts);
        if (state != null) {
            json.addProperty("watching", state.watching);
            json.addProperty("all", state.hearts);
            json.addProperty("paused", state.paused);
            json.addProperty("over", state.over);
            json.addProperty("open", Base64.getEncoder().encodeToString(state.open));
            JsonArray pieces = new JsonArray(), away = new JsonArray();
            for (Piece one : state.pieces) {
                JsonObject piece = new JsonObject();
                piece.addProperty("number", one.number);
                piece.addProperty("place", one.place);
                piece.addProperty("hash", one.hash);
                piece.addProperty("size", one.size);
                piece.addProperty("long", one.long_);
                pieces.add(piece);
            }
            state.away.stream().limit(AWAY).forEach(one -> away.add(one.toString()));
            json.add("pieces", pieces);
            json.add("away", away);
        }
        return Event.of(secret, System.currentTimeMillis() / 1000, KIND, List.of(List.of("e", live), List.of("t", TAG)), Bit.closed(json));
    }

    /** @param by who the key belongs to
     *  @return null if there's anything wrong with it */
    static @Nullable Air read(Event event, UUID by) {
        String live = event.tag("e");
        JsonObject json = live == null || !Bit.isId(live) ? null : Bit.opened(event, KIND);
        if (json == null) return null;
        try {
            What what = What.valueOf(json.get("what").getAsString());
            String text = json.has("text") ? Letter.clean(json.get("text").getAsString()) : "";
            int hearts = json.has("hearts") ? Within.of(json.get("hearts").getAsInt(), 0, HEARTS) : 0;
            if (text.length() > Bit.WORDS || what == What.SAY && text.isEmpty()) return null;
            return new Air(what, live, by, event.from(), text, hearts, what == What.STATE ? state(json) : null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static State state(JsonObject json) {
        byte[] open = Base64.getDecoder().decode(json.get("open").getAsString());
        if (open.length != 32) throw new IllegalArgumentException("Not a key");
        List<Piece> pieces = new ArrayList<>();
        for (JsonElement one : json.getAsJsonArray("pieces")) {
            JsonObject piece = one.getAsJsonObject();
            Piece read = new Piece(piece.get("number").getAsInt(), piece.get("place").getAsString(), piece.get("hash").getAsString(), piece.get("size").getAsInt(), piece.get("long").getAsInt());
            if (read.number < 0 || read.place.length() > 300 || !Bit.isId(read.hash) || read.size < 16 || read.size > LARGEST || read.long_ < 1 || read.long_ > 20_000) throw new IllegalArgumentException("Not a piece");
            if (pieces.size() < PIECES) pieces.add(read);
        }
        List<UUID> away = new ArrayList<>();
        for (JsonElement one : json.getAsJsonArray("away")) if (away.size() < AWAY) away.add(UUID.fromString(one.getAsString()));
        return new State(Math.max(0, json.get("watching").getAsInt()), Math.max(0, json.get("all").getAsLong()), json.get("paused").getAsBoolean(), json.get("over").getAsBoolean(), open, List.copyOf(pieces), List.copyOf(away));
    }

    /** Every piece has a number of its own, so with the same key none is ever closed with the same one twice. */
    static byte[] nonce(int number) {
        return new byte[]{'l', 'i', 'v', 'e', 0, 0, 0, 0, (byte) (number >> 24), (byte) (number >> 16), (byte) (number >> 8), (byte) number};
    }
}
