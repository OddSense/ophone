package com.studiobing.ophone.far;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import javax.crypto.Cipher;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Says which keys a player's phone has, and proves it: it's signed with the key of their Minecraft account, and Mojang has signed that one, which is the
 * same way a server knows who's writing in its chat. So nobody can pretend to be somebody else, and nobody has to trust a relay.
 * <p>
 * It's found by an address that's made from the player's UUID, and closed with a key that's made from it too. Whoever doesn't look for a certain player
 * can't tell whose it is.
 * <p>
 * Whoever wants to be in the list of all players also has their UUID on the outside, so everybody with a phone can come across them.
 */
record Claim(UUID player, String name, long time, byte[] box, byte[] seal, byte[] hand, long until, byte[] open, byte[] proof, byte[] signature) {
    static final int KIND = 30078;
    /** What everybody in the list can be found by, and what their UUID is under. */
    static final String LIST = "ophone-players";
    private static final String PLAYER = "player";
    private static final String FOR = "oPhone claim 1";
    private static final int LONGEST = 8000, SIZE = 2560;
    /** Mojang's keys are good for two days. This is only so that nobody can say something about a time long before. */
    private static final long LASTS = TimeUnit.DAYS.toMillis(14), SKEW = TimeUnit.DAYS.toMillis(1);

    static Claim make(Ring ring, UUID player, String name, long time, Account.Proof with) throws GeneralSecurityException {
        Claim claim = new Claim(player, name, time, Curve.open(ring.box()), ring.seal().open(), ring.hand().open(), with.until(), with.open(), with.signature(), new byte[0]);
        Signature sign = Signature.getInstance("SHA256withRSA");
        sign.initSign(with.secret());
        sign.update(claim.said());
        return new Claim(claim.player, claim.name, claim.time, claim.box, claim.seal, claim.hand, claim.until, claim.open, claim.proof, sign.sign());
    }

    /** What the player signs. Starts with what it's for, so it can't be anything the game would sign in a chat. */
    private byte[] said() {
        HexFormat hex = HexFormat.of();
        return String.join("\n", FOR, player.toString(), name, String.valueOf(time), hex.formatHex(box), hex.formatHex(seal), hex.formatHex(hand)).getBytes(StandardCharsets.UTF_8);
    }

    /** Where its letters go, as relays write it. */
    String inbox() {
        return HexFormat.of().formatHex(box);
    }

    boolean real(Account account, long now) {
        return box.length == 32 && seal.length == 32 && hand.length == 32 && signed(account, player, name, time, until, open, proof, said(), signature, now);
    }

    /** Whether the player has signed that with the key of their account, at a time when it was good. */
    static boolean signed(Account account, UUID player, String name, long time, long until, byte[] open, byte[] proof, byte[] said, byte[] signature, long now) {
        if (!name.matches("\\w{1,16}") || open.length > 600 || proof.length > 600 || signature.length > 600) return false;
        if (time > now + SKEW || time > until + SKEW || time < until - LASTS || !account.checks(player, until, open, proof)) return false;
        try {
            if (!(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(open)) instanceof RSAPublicKey key) || key.getModulus().bitLength() < 2048) return false;
            Signature check = Signature.getInstance("SHA256withRSA");
            check.initVerify(key);
            check.update(said);
            return check.verify(signature);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    /** Whether it's still the same phone. */
    boolean same(Claim other) {
        return Arrays.equals(hand, other.hand);
    }

    // ---------------------------------------------------------------- as a text

    JsonObject json() {
        JsonObject json = new JsonObject();
        Base64.Encoder to = Base64.getEncoder();
        json.addProperty("player", player.toString());
        json.addProperty("name", name);
        json.addProperty("time", time);
        json.addProperty("box", to.encodeToString(box));
        json.addProperty("seal", to.encodeToString(seal));
        json.addProperty("hand", to.encodeToString(hand));
        json.addProperty("until", until);
        json.addProperty("open", to.encodeToString(open));
        json.addProperty("proof", to.encodeToString(proof));
        json.addProperty("signature", to.encodeToString(signature));
        return json;
    }

    static @Nullable Claim read(@Nullable JsonObject json) {
        if (json == null) return null;
        try {
            Base64.Decoder from = Base64.getDecoder();
            return new Claim(UUID.fromString(json.get("player").getAsString()), json.get("name").getAsString(), json.get("time").getAsLong(), from.decode(json.get("box").getAsString()),
                from.decode(json.get("seal").getAsString()), from.decode(json.get("hand").getAsString()), json.get("until").getAsLong(), from.decode(json.get("open").getAsString()),
                from.decode(json.get("proof").getAsString()), from.decode(json.get("signature").getAsString()));
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- on a relay

    private static byte[] from(UUID player, String what) {
        return Curve.sha().digest(Seal.join((FOR + " " + what + "\n").getBytes(StandardCharsets.UTF_8), ByteBuffer.allocate(16).putLong(player.getMostSignificantBits()).putLong(player.getLeastSignificantBits()).array()));
    }

    static String address(UUID player) {
        return HexFormat.of().formatHex(from(player, "address"));
    }

    /**
     * @param sent   when it's put there, as only the newest one counts
     * @param listed whether everybody may come across it
     */
    Event event(Ring ring, long sent, long lasts, boolean listed) throws GeneralSecurityException {
        byte[] nonce = new byte[12];
        Curve.RANDOM.nextBytes(nonce);
        byte[] plain = Event.GSON.toJson(json()).getBytes(StandardCharsets.UTF_8);
        if (plain.length > SIZE) throw new GeneralSecurityException("Too long");
        byte[] closed = Seal.file(Cipher.ENCRYPT_MODE, from(player, "key"), nonce, Arrays.copyOf(plain, SIZE));
        List<List<String>> tags = new ArrayList<>(List.of(List.of("d", address(player)), List.of("expiration", String.valueOf((time + lasts) / 1000))));
        if (listed) tags.addAll(List.of(List.of("t", LIST), List.of(PLAYER, player.toString())));
        return Event.of(ring.box(), sent / 1000, KIND, List.copyOf(tags), Base64.getEncoder().encodeToString(Seal.join(nonce, closed)));
    }

    /** Whose it says it is, if it's one for the list. */
    static @Nullable UUID listed(Event event) {
        String player = LIST.equals(event.tag("t")) ? event.tag(PLAYER) : null;
        try {
            return player == null ? null : UUID.fromString(player);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** @return the one of that player if everything about it is right, or null */
    static @Nullable Claim open(Event event, UUID player, Account account, long now) {
        if (event.kind() != KIND || event.content().length() > LONGEST || !address(player).equals(event.tag("d"))) return null;
        try {
            byte[] all = Base64.getDecoder().decode(event.content());
            if (all.length < 28) return null;
            byte[] plain = Seal.file(Cipher.DECRYPT_MODE, from(player, "key"), Arrays.copyOf(all, 12), Arrays.copyOfRange(all, 12, all.length));
            Claim claim = read(JsonParser.parseString(new String(plain, StandardCharsets.UTF_8).trim()).getAsJsonObject());
            // Whoever just copies somebody's claim can't get their letters with it.
            return claim != null && claim.player.equals(player) && claim.inbox().equals(event.from()) && claim.real(account, now) ? claim : null;
        } catch (GeneralSecurityException | RuntimeException e) {
            return null;
        }
    }
}
