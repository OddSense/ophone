package com.studiobing.ophone.far;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import javax.crypto.Cipher;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * The picture of a player that they want others to see, signed just like a {@link Claim}. So nobody can show a picture for somebody else, and it doesn't
 * matter which phone or which app of theirs has brought it. It's small enough to be kept by the relays themselves, as places for files throw them away.
 * <p>
 * Everybody who knows the player's UUID can look at it, which is the idea of it.
 *
 * @param use     {@link #PROFILE} for what they look like, or {@link #BACKDROP} for what's on the phone in their hand
 * @param picture a small JPEG, or nothing once it was taken back. A backdrop can also be the name of one that every phone has
 */
record Likeness(String use, UUID player, String name, long time, byte[] picture, long until, byte[] open, byte[] proof, byte[] signature) {
    /** Every use has a place of its own, and what's said for one can't be taken for the other. */
    static final String PROFILE = "oPhone likeness 1", BACKDROP = "oPhone backdrop 1";
    /** The largest picture, and how long it's good for, in milliseconds. */
    static final int MOST = 16_000;
    static final long LASTS = 120L * 24 * 60 * 60 * 1000;

    static Likeness make(String use, UUID player, String name, byte[] picture, long time, Account.Proof with) throws GeneralSecurityException {
        Signature sign = Signature.getInstance("SHA256withRSA");
        sign.initSign(with.secret());
        sign.update(said(use, player, name, time, picture));
        return new Likeness(use, player, name, time, picture, with.until(), with.open(), with.signature(), sign.sign());
    }

    /** Starts with what it's for, so it can't be anything else that the same key signs. */
    private static byte[] said(String use, UUID player, String name, long time, byte[] picture) {
        return String.join("\n", use, player.toString(), name, String.valueOf(time), HexFormat.of().formatHex(Curve.sha().digest(picture))).getBytes(StandardCharsets.UTF_8);
    }

    boolean real(Account account, long now) {
        return picture.length <= MOST && time > now - LASTS && Claim.signed(account, player, name, time, until, open, proof, said(use, player, name, time, picture), signature, now);
    }

    private static byte[] from(String use, UUID player, String what) {
        return Curve.sha().digest(Seal.join((use + " " + what + "\n").getBytes(StandardCharsets.UTF_8), ByteBuffer.allocate(16).putLong(player.getMostSignificantBits()).putLong(player.getLeastSignificantBits()).array()));
    }

    /** What it can be found by. */
    static String address(String use, UUID player) {
        return HexFormat.of().formatHex(from(use, player, "address"));
    }

    /** What exactly this picture is called when somebody reports it. Another picture is another one. */
    static String id(UUID player, long time) {
        return HexFormat.of().formatHex(from(PROFILE, player, String.valueOf(time)));
    }

    Event event(byte[] secret, long sent) throws GeneralSecurityException {
        JsonObject json = new JsonObject();
        Base64.Encoder to = Base64.getEncoder();
        json.addProperty("player", player.toString());
        json.addProperty("name", name);
        json.addProperty("time", time);
        json.addProperty("until", until);
        json.addProperty("open", to.encodeToString(open));
        json.addProperty("proof", to.encodeToString(proof));
        json.addProperty("signature", to.encodeToString(signature));
        byte[] words = Event.GSON.toJson(json).getBytes(StandardCharsets.UTF_8), nonce = new byte[12];
        Curve.RANDOM.nextBytes(nonce);
        byte[] closed = Seal.file(Cipher.ENCRYPT_MODE, from(use, player, "key"), nonce, Seal.join(ByteBuffer.allocate(4).putInt(words.length).array(), words, picture));
        return Event.of(secret, sent / 1000, Claim.KIND, List.of(List.of("d", address(use, player)), List.of("expiration", String.valueOf((time + LASTS) / 1000))), to.encodeToString(Seal.join(nonce, closed)));
    }

    /** @return the one of that player if everything about it is right, or null */
    static @Nullable Likeness open(String use, Event event, UUID player, Account account, long now) {
        if (event.kind() != Claim.KIND || event.content().length() > 2 * MOST || !address(use, player).equals(event.tag("d"))) return null;
        try {
            byte[] all = Base64.getDecoder().decode(event.content());
            if (all.length < 32) return null;
            ByteBuffer plain = ByteBuffer.wrap(Seal.file(Cipher.DECRYPT_MODE, from(use, player, "key"), Arrays.copyOf(all, 12), Arrays.copyOfRange(all, 12, all.length)));
            byte[] words = new byte[Math.min(plain.getInt(), plain.remaining())], picture = new byte[plain.remaining() - words.length];
            plain.get(words).get(picture);
            JsonObject json = JsonParser.parseString(new String(words, StandardCharsets.UTF_8)).getAsJsonObject();
            Base64.Decoder from = Base64.getDecoder();
            Likeness one = new Likeness(use, UUID.fromString(json.get("player").getAsString()), json.get("name").getAsString(), json.get("time").getAsLong(), picture, json.get("until").getAsLong(),
                from.decode(json.get("open").getAsString()), from.decode(json.get("proof").getAsString()), from.decode(json.get("signature").getAsString()));
            return one.player.equals(player) && one.real(account, now) ? one : null;
        } catch (GeneralSecurityException | RuntimeException e) {
            return null;
        }
    }
}
