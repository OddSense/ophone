package com.studiobing.ophone.far;

import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * What two phones have to tell each other for a call, closed so that nobody on the way can read it, as addresses are in it. Each phone makes new keys for
 * every call, and they're gone with it.
 */
public final class Secret {
    public static final int KEY = 32;
    private final Seal.Pair mine;

    public Secret() {
        try {
            mine = Seal.pair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What the other phone needs to close something for this one. */
    public byte[] key() {
        return mine.open().clone();
    }

    /** Never two different things with the same purpose, as they'd be closed in the same way. */
    private static byte[] purpose(int what) {
        return ("oPhone call 1 " + what).getBytes(StandardCharsets.UTF_8);
    }

    /** @param about what isn't secret, but has to be the same when it's opened */
    public byte @Nullable [] close(byte[] to, int purpose, byte[] about, byte[] what) {
        try {
            return Seal.close(mine, to, purpose(purpose), about, what);
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    /** Null if it isn't for this phone, or isn't what somebody has closed. */
    public byte @Nullable [] open(int purpose, byte[] about, byte[] what) {
        try {
            return Seal.open(mine, purpose(purpose), about, what);
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    /** The key of whoever has closed it. */
    public static byte[] from(byte[] closed) {
        return Arrays.copyOf(closed, KEY);
    }
}
