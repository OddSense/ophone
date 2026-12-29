package com.studiobing.ophone.far;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * The signatures relays ask for: Schnorr's on the curve secp256k1, just as BIP 340 describes them. Java has taken that curve out, so it's calculated here.
 * Relays only use them to see that nothing was changed on the way. Who wrote a message is proven inside of it, with Java's own keys, see {@link Letter}.
 */
public final class Curve {
    private static final BigInteger P = new BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16);
    private static final BigInteger N = new BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16);
    private static final BigInteger THREE = BigInteger.valueOf(3), SEVEN = BigInteger.valueOf(7);
    private static final Point G = new Point(new BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16),
        new BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16), BigInteger.ONE);
    private static final Point NOWHERE = new Point(BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO);
    static final SecureRandom RANDOM = new SecureRandom();

    private Curve() {
    }

    /** With a third number, so there's no slow division until the end. */
    private record Point(BigInteger x, BigInteger y, BigInteger z) {
        Point twice() {
            if (z.signum() == 0 || y.signum() == 0) return NOWHERE;
            BigInteger a = x.multiply(x).mod(P), b = y.multiply(y).mod(P), c = b.multiply(b).mod(P);
            BigInteger d = x.add(b).pow(2).subtract(a).subtract(c).shiftLeft(1).mod(P), e = a.multiply(THREE), f = e.multiply(e).mod(P);
            BigInteger x3 = f.subtract(d.shiftLeft(1)).mod(P);
            return new Point(x3, e.multiply(d.subtract(x3)).subtract(c.shiftLeft(3)).mod(P), y.multiply(z).shiftLeft(1).mod(P));
        }

        Point plus(Point other) {
            if (z.signum() == 0) return other;
            if (other.z.signum() == 0) return this;
            BigInteger z1 = z.multiply(z).mod(P), z2 = other.z.multiply(other.z).mod(P);
            BigInteger u1 = x.multiply(z2).mod(P), u2 = other.x.multiply(z1).mod(P);
            BigInteger s1 = y.multiply(other.z).mod(P).multiply(z2).mod(P), s2 = other.y.multiply(z).mod(P).multiply(z1).mod(P);
            BigInteger h = u2.subtract(u1).mod(P), r = s2.subtract(s1).mod(P);
            if (h.signum() == 0) return r.signum() == 0 ? twice() : NOWHERE;
            BigInteger h2 = h.multiply(h).mod(P), h3 = h2.multiply(h).mod(P), v = u1.multiply(h2).mod(P);
            BigInteger x3 = r.multiply(r).subtract(h3).subtract(v.shiftLeft(1)).mod(P);
            return new Point(x3, r.multiply(v.subtract(x3)).subtract(s1.multiply(h3)).mod(P), h.multiply(z).mod(P).multiply(other.z).mod(P));
        }

        Point times(BigInteger by) {
            Point sum = NOWHERE, twice = this;
            // Always both steps, so how long it takes says little about a secret.
            for (int i = 0; i < 256; i++) {
                Point more = sum.plus(twice);
                if (by.testBit(i)) sum = more;
                twice = twice.twice();
            }
            return sum;
        }

        Point flat() {
            if (z.signum() == 0) return this;
            BigInteger back = z.modInverse(P), square = back.multiply(back).mod(P);
            return new Point(x.multiply(square).mod(P), y.multiply(square).mod(P).multiply(back).mod(P), BigInteger.ONE);
        }
    }

    /** The point with this x whose y is even, or null if there's none. */
    private static Point lift(byte[] from) {
        BigInteger x = new BigInteger(1, from);
        if (x.compareTo(P) >= 0) return null;
        BigInteger c = x.pow(3).add(SEVEN).mod(P), y = c.modPow(P.add(BigInteger.ONE).shiftRight(2), P);
        if (!y.multiply(y).mod(P).equals(c)) return null;
        return new Point(x, y.testBit(0) ? P.subtract(y) : y, BigInteger.ONE);
    }

    private static byte[] bytes(BigInteger number) {
        byte[] all = number.toByteArray(), to = new byte[32];
        int length = Math.min(32, all.length);
        System.arraycopy(all, all.length - length, to, 32 - length, length);
        return to;
    }

    static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            // Every Java has it.
            throw new IllegalStateException(e);
        }
    }

    private static BigInteger tagged(String tag, byte[]... parts) {
        byte[] name = sha().digest(tag.getBytes(StandardCharsets.UTF_8));
        MessageDigest all = sha();
        all.update(name);
        all.update(name);
        for (byte[] part : parts) all.update(part);
        return new BigInteger(1, all.digest());
    }

    /** A new secret key. */
    static byte[] secret() {
        while (true) {
            byte[] secret = new byte[32];
            RANDOM.nextBytes(secret);
            BigInteger number = new BigInteger(1, secret);
            if (number.signum() > 0 && number.compareTo(N) < 0) return secret;
        }
    }

    /** The public key that belongs to a secret one. */
    static byte[] open(byte[] secret) {
        BigInteger number = new BigInteger(1, secret);
        if (secret.length != 32 || number.signum() == 0 || number.compareTo(N) >= 0) throw new IllegalArgumentException("Not a key");
        return bytes(G.times(number).flat().x);
    }

    static byte[] sign(byte[] secret, byte[] message) {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        return sign(secret, message, random);
    }

    static byte[] sign(byte[] secret, byte[] message, byte[] random) {
        BigInteger key = new BigInteger(1, secret);
        if (secret.length != 32 || key.signum() == 0 || key.compareTo(N) >= 0) throw new IllegalArgumentException("Not a key");
        Point open = G.times(key).flat();
        if (open.y.testBit(0)) key = N.subtract(key);
        byte[] x = bytes(open.x);
        BigInteger once = tagged("BIP0340/nonce", bytes(key.xor(tagged("BIP0340/aux", random))), x, message).mod(N);
        if (once.signum() == 0) throw new IllegalStateException("Never happens");
        Point r = G.times(once).flat();
        if (r.y.testBit(0)) once = N.subtract(once);
        byte[] rx = bytes(r.x);
        BigInteger e = tagged("BIP0340/challenge", rx, x, message).mod(N);
        byte[] signature = Arrays.copyOf(rx, 64);
        System.arraycopy(bytes(once.add(e.multiply(key)).mod(N)), 0, signature, 32, 32);
        return signature;
    }

    static boolean verify(byte[] open, byte[] message, byte[] signature) {
        if (open.length != 32 || signature.length != 64) return false;
        Point key = lift(open);
        BigInteger r = new BigInteger(1, Arrays.copyOf(signature, 32)), s = new BigInteger(1, Arrays.copyOfRange(signature, 32, 64));
        if (key == null || r.compareTo(P) >= 0 || s.compareTo(N) >= 0) return false;
        BigInteger e = tagged("BIP0340/challenge", bytes(r), open, message).mod(N);
        Point sum = G.times(s).plus(key.times(N.subtract(e).mod(N))).flat();
        return sum.z.signum() != 0 && !sum.y.testBit(0) && sum.x.equals(r);
    }
}
