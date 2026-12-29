package com.studiobing.ophone.far;

import org.jspecify.annotations.Nullable;

import java.security.PrivateKey;
import java.util.UUID;

/** The Minecraft account behind this phone, and what the game knows about others. All of it may take a while, so it's never asked on the game's own thread. */
public interface Account {
    /**
     * The key the game signs the player's chat with. Mojang has signed that it belongs to this player.
     *
     * @param until when it's not to be used anymore, in milliseconds
     * @param open the public half, as Java writes it down
     * @param signature Mojang's
     */
    record Proof(long until, byte[] open, byte[] signature, PrivateKey secret) {
    }

    UUID id();

    String name();

    /** Whether there can be a proof at all, which is known right away. */
    default boolean able() {
        return true;
    }

    /** Null for accounts that Mojang doesn't know. */
    @Nullable Proof proof();

    /** Whether Mojang has signed that this key belongs to that player. */
    boolean checks(UUID player, long until, byte[] open, byte[] signature);

    @Nullable UUID find(String name);

    @Nullable String name(UUID player);
}
