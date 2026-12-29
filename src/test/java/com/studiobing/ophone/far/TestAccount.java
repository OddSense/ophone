package com.studiobing.ophone.far;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A made-up player, and a made-up Mojang that signs for them. */
public final class TestAccount implements Account {
    public static final KeyPair MOJANG = keys();
    private static final Map<UUID, String> NAMES = new ConcurrentHashMap<>();
    private final UUID id;
    private final String name;
    public final KeyPair keys = keys();
    /** Whether Mojang knows them. */
    public volatile boolean real = true;

    public TestAccount(String name) {
        this(number(name), name);
    }

    /** Always the same for a name, and one like the ones of real accounts. */
    public static UUID number(String name) {
        UUID made = UUID.nameUUIDFromBytes(name.getBytes());
        return new UUID(made.getMostSignificantBits() & ~0xF000L | 0x4000L, made.getLeastSignificantBits());
    }

    public TestAccount(UUID id, String name) {
        this.id = id;
        this.name = name;
        NAMES.putIfAbsent(id, name);
    }

    static KeyPair keys() {
        try {
            KeyPairGenerator make = KeyPairGenerator.getInstance("RSA");
            make.initialize(2048);
            return make.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** As the game writes it down for Mojang's signature. */
    public static byte[] said(UUID player, long until, byte[] open) {
        return ByteBuffer.allocate(24 + open.length).putLong(player.getMostSignificantBits()).putLong(player.getLeastSignificantBits()).putLong(until).put(open).array();
    }

    public static byte[] mojang(UUID player, long until, byte[] open) {
        try {
            Signature sign = Signature.getInstance("SHA1withRSA");
            sign.initSign(MOJANG.getPrivate());
            sign.update(said(player, until, open));
            return sign.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public UUID id() {
        return id;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public Proof proof() {
        long until = System.currentTimeMillis() + 40 * 60 * 60 * 1000L;
        byte[] open = keys.getPublic().getEncoded();
        return real ? new Proof(until, open, mojang(id, until, open), keys.getPrivate()) : null;
    }

    @Override
    public boolean checks(UUID player, long until, byte[] open, byte[] signature) {
        try {
            Signature check = Signature.getInstance("SHA1withRSA");
            check.initVerify(MOJANG.getPublic());
            check.update(said(player, until, open));
            return check.verify(signature);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    @Override
    public UUID find(String name) {
        return NAMES.entrySet().stream().filter(one -> one.getValue().equals(name)).map(Map.Entry::getKey).findFirst().orElse(null);
    }

    @Override
    public String name(UUID player) {
        return NAMES.get(player);
    }
}
