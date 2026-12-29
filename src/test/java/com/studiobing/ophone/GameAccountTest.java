package com.studiobing.ophone;

import net.minecraft.network.encryption.SignatureVerifier;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whether somebody really has the account they say, with a made-up Mojang that signs keys just like the real one. */
class GameAccountTest {
    @Test
    void checks() throws Exception {
        KeyPairGenerator pairs = KeyPairGenerator.getInstance("RSA");
        pairs.initialize(2048);
        KeyPair mojang = pairs.generateKeyPair(), chat = pairs.generateKeyPair(), other = pairs.generateKeyPair();
        SignatureVerifier verifier = SignatureVerifier.create(mojang.getPublic(), "SHA1withRSA");
        UUID player = UUID.randomUUID();
        byte[] open = chat.getPublic().getEncoded();
        long now = System.currentTimeMillis();
        // Also long after the key was replaced, as what it has signed stays true.
        for (long until : new long[]{now + TimeUnit.DAYS.toMillis(2), now - TimeUnit.DAYS.toMillis(60)}) {
            byte[] signature = sign(mojang, player, until, open);
            assertTrue(GameAccount.checks(verifier, player, until, open, signature));
            assertFalse(GameAccount.checks(verifier, UUID.randomUUID(), until, open, signature), "somebody else's");
            assertFalse(GameAccount.checks(verifier, player, until + 1, open, signature), "another time");
            assertFalse(GameAccount.checks(verifier, player, until, other.getPublic().getEncoded(), signature), "another key");
            assertFalse(GameAccount.checks(verifier, player, until, open, sign(other, player, until, open)), "not from Mojang");
            assertFalse(GameAccount.checks(null, player, until, open, signature), "nobody to ask");
        }
        for (byte[] broken : new byte[][]{{}, {1, 2, 3}, new byte[256]}) {
            assertFalse(GameAccount.checks(verifier, player, now, open, broken));
            assertFalse(GameAccount.checks(verifier, player, now, broken, sign(mojang, player, now, open)));
        }
    }

    /** What Mojang signs: whose key it is, until when, and the key. */
    private static byte[] sign(KeyPair by, UUID player, long until, byte[] open) throws Exception {
        Signature sign = Signature.getInstance("SHA1withRSA");
        sign.initSign(by.getPrivate());
        sign.update(ByteBuffer.allocate(24 + open.length).putLong(player.getMostSignificantBits()).putLong(player.getLeastSignificantBits()).putLong(until).put(open).array());
        return sign.sign();
    }
}
