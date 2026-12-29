package com.studiobing.ophone;

import com.mojang.authlib.GameProfile;
import com.studiobing.ophone.far.Account;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.session.ProfileKeys;
import net.minecraft.network.encryption.PlayerKeyPair;
import net.minecraft.network.encryption.PlayerPublicKey;
import net.minecraft.network.encryption.SignatureVerifier;
import org.jspecify.annotations.Nullable;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** The account the game was started with. It proves who the player is with the key that signs their chat, just as a server wants to have it proven. */
final class GameAccount implements Account {
    private final MinecraftClient client;

    GameAccount(MinecraftClient client) {
        this.client = client;
    }

    @Override
    public UUID id() {
        UUID id = client.getSession().getUuidOrNull();
        return id == null ? new UUID(0, 0) : id;
    }

    @Override
    public String name() {
        return client.getSession().getUsername();
    }

    @Override
    public boolean able() {
        ProfileKeys keys = client.getProfileKeys();
        return keys != null && keys != ProfileKeys.MISSING;
    }

    @Override
    public @Nullable Proof proof() {
        try {
            Optional<PlayerKeyPair> keys = client.getProfileKeys().fetchKeyPair().get(20, TimeUnit.SECONDS);
            if (keys.isEmpty()) return null;
            PlayerPublicKey.PublicKeyData open = keys.get().publicKey().data();
            return new Proof(open.expiresAt().toEpochMilli(), open.key().getEncoded(), open.keySignature(), keys.get().privateKey());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException | TimeoutException e) {
            return null;
        }
    }

    @Override
    public boolean checks(UUID player, long until, byte[] open, byte[] signature) {
        return checks(client.getApiServices().serviceSignatureVerifier(), player, until, open, signature);
    }

    static boolean checks(@Nullable SignatureVerifier mojang, UUID player, long until, byte[] open, byte[] signature) {
        if (mojang == null) return false;
        try {
            PlayerPublicKey.verifyAndDecode(mojang, player, new PlayerPublicKey.PublicKeyData(Instant.ofEpochMilli(until), KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(open)), signature));
            return true;
        } catch (PlayerPublicKey.PublicKeyException | GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }

    @Override
    public @Nullable UUID find(String name) {
        return client.getApiServices().profileResolver().getProfileByName(name).map(GameProfile::id).orElse(null);
    }

    @Override
    public @Nullable String name(UUID player) {
        return client.getApiServices().profileResolver().getProfileById(player).map(GameProfile::name).orElse(null);
    }
}
