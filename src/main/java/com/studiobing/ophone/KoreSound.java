package com.studiobing.ophone;

import net.minecraft.client.sound.AbstractSoundInstance;
import net.minecraft.client.sound.AudioStream;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.SoundLoader;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.client.sound.TickableSoundInstance;
import net.minecraft.client.sound.WeightedSoundSet;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.floatprovider.ConstantFloatProvider;
import net.minecraft.util.math.random.Random;
import org.jspecify.annotations.Nullable;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CompletableFuture;
import java.util.function.DoubleSupplier;

/** One sentence that Kore says, as something that the game plays like all of its own sounds. */
final class KoreSound extends AbstractSoundInstance implements TickableSoundInstance {
    /** Kore's own voice. It's played this much faster, which makes it a half step higher. So that it isn't faster as well, it talks that much slower. */
    static final int MADE = 24_000;
    static final double HIGHER = Math.pow(2, 1 / 12.0);
    static final int RATE = (int) Math.round(MADE * HIGHER);
    /** Kore talks softly. What gets too loud by this is rounded off, not cut. */
    private static final float LOUDER = 1.5F, ROUNDED = 0.8F;
    /** What's as quiet as this is before or after the words, and how much of that stays. */
    private static final float NOTHING = 0.004F;
    private static final int BEFORE = MADE / 25, AFTER = MADE / 24, RISES = MADE / 200, FALLS = MADE / 40;

    final short[] sound;
    private final DoubleSupplier loudness;
    /** Since when it's heard, or 0. */
    volatile long since;
    boolean done;

    KoreSound(short[] sound, DoubleSupplier loudness) {
        // This kind goes on behind the menu that stops the game, as a phone does.
        super(OPhone.id("siri"), SoundCategory.UI, Random.create());
        this.sound = sound;
        this.loudness = loudness;
        relative = true;
        attenuationType = AttenuationType.NONE;
    }

    /** Without the silence around it, and with soft ends, so nothing clicks. */
    static short[] shape(float[] made) {
        int first = 0, last = made.length;
        while (first < last && Math.abs(made[first]) < NOTHING) first++;
        while (last > first && Math.abs(made[last - 1]) < NOTHING) last--;
        if (first == last) return new short[0];
        first = Math.max(0, first - BEFORE);
        last = Math.min(made.length, last + AFTER);
        short[] all = new short[last - first];
        for (int i = 0; i < all.length; i++) {
            float now = made[first + i] * LOUDER, much = Math.abs(now);
            if (!Float.isFinite(now)) now = 0;
            else if (much > ROUNDED) now = Math.signum(now) * (ROUNDED + (1 - ROUNDED) * (float) Math.tanh((much - ROUNDED) / (1 - ROUNDED)));
            float soft = Math.min(1, Math.min((float) i / RISES, (float) (all.length - 1 - i) / FALLS));
            all[i] = (short) Math.round(now * 32767 * soft * soft * (3 - 2 * soft));
        }
        return all;
    }

    /** How long it is, in milliseconds. */
    long lasts() {
        return sound.length * 1000L / RATE;
    }

    /** How loud it is right now, from 0 to 1. */
    float level(long now) {
        int at = (int) ((now - since) * RATE / 1000), part = RATE / 30;
        if (since == 0 || at < 0 || at + part > sound.length) return 0;
        double all = 0;
        for (int i = at; i < at + part; i++) all += (double) sound[i] * sound[i];
        return Math.min(1, (float) Math.sqrt(all / part) / 32767 * 5);
    }

    @Override
    public WeightedSoundSet getSoundSet(SoundManager manager) {
        sound(id);
        return new WeightedSoundSet(id, null);
    }

    private void sound(Identifier id) {
        super.sound = new Sound(id, ConstantFloatProvider.create(1), ConstantFloatProvider.create(1), 1, Sound.RegistrationType.FILE, true, false, 16);
    }

    @Override
    public CompletableFuture<AudioStream> getAudioStream(SoundLoader loader, Identifier file, boolean repeats) {
        return CompletableFuture.completedFuture(new Stream());
    }

    private final class Stream implements AudioStream {
        private int at;

        @Override
        public AudioFormat getFormat() {
            return new AudioFormat(RATE, 16, 1, true, false);
        }

        @Override
        public @Nullable ByteBuffer read(int size) {
            if (since == 0) since = Util.getMeasuringTimeMs();
            int count = Math.min(size / 2, sound.length - at);
            if (count <= 0) return null;
            ByteBuffer out = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder());
            out.asShortBuffer().put(sound, at, count);
            at += count;
            return out;
        }

        @Override
        public void close() {
        }
    }

    @Override
    public float getVolume() {
        return done ? 0 : (float) loudness.getAsDouble();
    }

    @Override
    public boolean shouldAlwaysPlay() {
        return true;
    }

    @Override
    public boolean isDone() {
        return done;
    }

    @Override
    public void tick() {
    }
}
