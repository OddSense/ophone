package com.studiobing.ophone.far;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * Closes something so that only one phone can open it: HPKE as in RFC 9180, with X25519, HKDF-SHA256 and ChaCha20-Poly1305, all of them Java's own. Every
 * time with a new key that's thrown away afterwards, so not even the phone that has sent something can open it again.
 */
final class Seal {
    /** What's in front of the 32 bytes of a key in the forms Java reads. */
    private static final byte[] OPEN = HexFormat.of().parseHex("302a300506032b656e032100"), SECRET = HexFormat.of().parseHex("302e020100300506032b656e04220420"),
        KEM = {'K', 'E', 'M', 0, 0x20}, SUITE = {'H', 'P', 'K', 'E', 0, 0x20, 0, 1, 0, 3};
    static final int MORE = 32 + 16;

    private Seal() {
    }

    /** Secret and public, 32 bytes each. */
    record Pair(byte[] secret, byte[] open) {
    }

    static Pair pair() throws GeneralSecurityException {
        KeyPair pair = KeyPairGenerator.getInstance("X25519").generateKeyPair();
        return new Pair(last(pair.getPrivate().getEncoded()), last(pair.getPublic().getEncoded()));
    }

    static byte[] last(byte[] encoded) {
        return Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
    }

    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (byte[] part : parts) all.writeBytes(part);
        return all.toByteArray();
    }

    private static byte[] agree(byte[] secret, byte[] open) throws GeneralSecurityException {
        if (secret.length != 32 || open.length != 32) throw new GeneralSecurityException("Not a key");
        KeyFactory keys = KeyFactory.getInstance("X25519");
        PrivateKey mine = keys.generatePrivate(new PKCS8EncodedKeySpec(join(SECRET, secret)));
        PublicKey theirs = keys.generatePublic(new X509EncodedKeySpec(join(OPEN, open)));
        KeyAgreement both = KeyAgreement.getInstance("X25519");
        both.init(mine);
        // Refuses the few keys with which everybody would get the same.
        both.doPhase(theirs, true);
        return both.generateSecret();
    }

    private static byte[] mac(byte[] key, byte[]... parts) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.length == 0 ? new byte[32] : key, "HmacSHA256"));
        for (byte[] part : parts) mac.update(part);
        return mac.doFinal();
    }

    private static byte[] text(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] extract(byte[] suite, byte[] salt, String label, byte[] from) throws GeneralSecurityException {
        return mac(salt, text("HPKE-v1"), suite, text(label), from);
    }

    /** Never more than one round, as 32 bytes are the most that's needed. */
    private static byte[] expand(byte[] suite, byte[] from, String label, byte[] info, int length) throws GeneralSecurityException {
        return Arrays.copyOf(mac(from, new byte[]{0, (byte) length}, text("HPKE-v1"), suite, text(label), info, new byte[]{1}), length);
    }

    private static Cipher cipher(int way, byte[] agreed, byte[] once, byte[] to, byte[] info, byte[] with) throws GeneralSecurityException {
        byte[] none = {}, shared = expand(KEM, extract(KEM, none, "eae_prk", agreed), "shared_secret", join(once, to), 32);
        byte[] context = join(new byte[]{0}, extract(SUITE, none, "psk_id_hash", none), extract(SUITE, none, "info_hash", info)), secret = extract(SUITE, shared, "secret", none);
        Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
        cipher.init(way, new SecretKeySpec(expand(SUITE, secret, "key", context, 32), "ChaCha20"), new IvParameterSpec(expand(SUITE, secret, "base_nonce", context, 12)));
        cipher.updateAAD(with);
        return cipher;
    }

    /**
     * @param info what it's for, so something that was closed for one thing can't be used for another
     * @param with what has to be the same when it's opened, but isn't secret
     */
    static byte[] close(byte[] to, byte[] info, byte[] with, byte[] what) throws GeneralSecurityException {
        return close(pair(), to, info, with, what);
    }

    static byte[] close(Pair once, byte[] to, byte[] info, byte[] with, byte[] what) throws GeneralSecurityException {
        return join(once.open, cipher(Cipher.ENCRYPT_MODE, agree(once.secret, to), once.open, to, info, with).doFinal(what));
    }

    static byte[] open(Pair mine, byte[] info, byte[] with, byte[] what) throws GeneralSecurityException {
        if (what.length < MORE) throw new GeneralSecurityException("Too short");
        byte[] once = Arrays.copyOf(what, 32);
        return cipher(Cipher.DECRYPT_MODE, agree(mine.secret, once), once, mine.open, info, with).doFinal(what, 32, what.length - 32);
    }

    /** Closes a file with a key of its own, which is sent in a message. */
    static byte[] file(int way, byte[] key, byte[] nonce, byte[] what) throws GeneralSecurityException {
        if (key.length != 32 || nonce.length != 12) throw new GeneralSecurityException("Not a key");
        Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
        cipher.init(way, new SecretKeySpec(key, "ChaCha20"), new IvParameterSpec(nonce));
        return cipher.doFinal(what);
    }
}
