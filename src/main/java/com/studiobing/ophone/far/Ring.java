package com.studiobing.ophone.far;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.HexFormat;

/**
 * The phone's own keys. They're made once and never leave it.
 *
 * @param box where its letters are, which is also the key that relays know it by
 * @param seal what they're closed for
 * @param hand what it signs its own ones with
 */
record Ring(byte[] box, Seal.Pair seal, Seal.Pair hand) {
    private static final byte[] OPEN = HexFormat.of().parseHex("302a300506032b6570032100"), SECRET = HexFormat.of().parseHex("302e020100300506032b657004220420");

    static Ring make() throws GeneralSecurityException {
        KeyPair hand = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        return new Ring(Curve.secret(), Seal.pair(), new Seal.Pair(Seal.last(hand.getPrivate().getEncoded()), Seal.last(hand.getPublic().getEncoded())));
    }

    /** The public half of the box, as relays write it. */
    String address() {
        return HexFormat.of().formatHex(Curve.open(box));
    }

    byte[] sign(byte[] what) throws GeneralSecurityException {
        return sign(hand, what);
    }

    static byte[] sign(Seal.Pair hand, byte[] what) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("Ed25519");
        signature.initSign(KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(Seal.join(SECRET, hand.secret()))));
        signature.update(what);
        return signature.sign();
    }

    static boolean signed(byte[] hand, byte[] what, byte[] signature) {
        if (hand.length != 32 || signature.length != 64) return false;
        try {
            Signature check = Signature.getInstance("Ed25519");
            check.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Seal.join(OPEN, hand))));
            check.update(what);
            return check.verify(signature);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- remembering

    /** How it's written into its file. */
    static final class Saved {
        String box, seal, sealed, hand, handed;
    }

    Saved save() {
        Saved saved = new Saved();
        HexFormat hex = HexFormat.of();
        saved.box = hex.formatHex(box);
        saved.seal = hex.formatHex(seal.secret());
        saved.sealed = hex.formatHex(seal.open());
        saved.hand = hex.formatHex(hand.secret());
        saved.handed = hex.formatHex(hand.open());
        return saved;
    }

    static Ring read(Saved saved) {
        HexFormat hex = HexFormat.of();
        Ring ring = new Ring(hex.parseHex(saved.box), new Seal.Pair(hex.parseHex(saved.seal), hex.parseHex(saved.sealed)), new Seal.Pair(hex.parseHex(saved.hand), hex.parseHex(saved.handed)));
        ring.address();
        for (byte[] key : new byte[][]{ring.seal.secret(), ring.seal.open(), ring.hand.secret(), ring.hand.open()}) if (key.length != 32) throw new IllegalArgumentException("Not a key");
        return ring;
    }
}
