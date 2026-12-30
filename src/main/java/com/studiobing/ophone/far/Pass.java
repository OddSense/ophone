package com.studiobing.ophone.far;

import org.jspecify.annotations.Nullable;

import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Who's behind something in Cubit. Everything there is signed with a key that the phone has made itself, and this says which Minecraft account that key
 * belongs to. It's signed just like a {@link Claim}, so nobody can post, like or report as somebody else, or more often than they have accounts.
 *
 * @param name what they say they're called, which Mojang still has to be asked about
 * @param key what everything of theirs is signed with, as relays write it
 * @param bio a few words about them
 */
public record Pass(UUID player, String name, long time, String key, String bio, long until, byte[] open, byte[] proof, byte[] signature) {
    static final String FOR = "oPhone Ender 1";
    public static final int BIO = 150;
    /** Names can be looked for by how they start, from so many letters on. */
    private static final int START = 2;

    static Pass make(String key, UUID player, String name, String bio, long time, Account.Proof with) throws GeneralSecurityException {
        Signature sign = Signature.getInstance("SHA256withRSA");
        sign.initSign(with.secret());
        sign.update(said(player, name, time, key));
        return new Pass(player, name, time, key, bio, with.until(), with.open(), with.signature(), sign.sign());
    }

    /** Starts with what it's for, so it can't be anything else that the same key signs. */
    private static byte[] said(UUID player, String name, long time, String key) {
        return String.join("\n", FOR, player.toString(), name, String.valueOf(time), key).getBytes(StandardCharsets.UTF_8);
    }

    boolean real(Account account, long now) {
        return Claim.signed(account, player, name, time, until, open, proof, said(player, name, time, key), signature, now);
    }

    /** What it can be found by: the start of the name in every length. */
    static String start(String name) {
        String small = name.toLowerCase(Locale.ROOT);
        return "ophone-ender-name-" + small.substring(0, Math.min(16, small.length()));
    }

    static boolean searchable(String name) {
        return name.length() >= START && name.matches("\\w{1,16}");
    }

    List<List<String>> tags() {
        List<List<String>> tags = new ArrayList<>();
        tags.add(List.of("d", Bit.tag(Bit.Kind.MEMBER)));
        tags.add(List.of("t", Bit.tag(Bit.Kind.MEMBER)));
        tags.add(List.of("p", Bit.address(player)));
        for (int i = START; i <= name.length(); i++) tags.add(List.of("t", start(name.substring(0, i))));
        return tags;
    }

    JsonObject json() {
        JsonObject json = new JsonObject();
        Base64.Encoder to = Base64.getEncoder();
        json.addProperty("player", player.toString());
        json.addProperty("name", name);
        json.addProperty("time", time);
        json.addProperty("bio", bio);
        json.addProperty("until", until);
        json.addProperty("open", to.encodeToString(open));
        json.addProperty("proof", to.encodeToString(proof));
        json.addProperty("signature", to.encodeToString(signature));
        return json;
    }

    /** @return what it says if everything about it is right, or null */
    static @Nullable Pass open(Event event, Account account, long now) {
        JsonObject json = Bit.opened(event);
        if (json == null || !Bit.tag(Bit.Kind.MEMBER).equals(event.tag("d"))) return null;
        try {
            Base64.Decoder from = Base64.getDecoder();
            String bio = Letter.clean(json.get("bio").getAsString());
            Pass pass = new Pass(UUID.fromString(json.get("player").getAsString()), json.get("name").getAsString(), json.get("time").getAsLong(), event.from(), bio.length() > BIO ? "" : bio,
                json.get("until").getAsLong(), from.decode(json.get("open").getAsString()), from.decode(json.get("proof").getAsString()), from.decode(json.get("signature").getAsString()));
            return Bit.address(pass.player).equals(event.tag("p")) && pass.real(account, now) ? pass : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
