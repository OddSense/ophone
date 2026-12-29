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

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.DoubleSupplier;

/** A recording from some place on, as something that the game plays like all of its own sounds, so its volume counts for this too. */
final class TapeSound extends AbstractSoundInstance implements TickableSoundInstance {
    private final Tape tape;
    private final double from;
    private final float speed;
    private final DoubleSupplier loudness;
    /** Whether its file has been opened, so it can be heard any moment, or that it couldn't be. */
    volatile boolean started, failed;
    boolean done;
    int age;

    TapeSound(Tape tape, double from, float speed, DoubleSupplier loudness) {
        // This kind goes on behind the menu that stops the game, as a phone does.
        super(OPhone.id("memo"), SoundCategory.UI, Random.create());
        this.tape = tape;
        this.from = from;
        this.speed = speed;
        this.loudness = loudness;
        relative = true;
        attenuationType = AttenuationType.NONE;
    }

    @Override
    public WeightedSoundSet getSoundSet(SoundManager manager) {
        sound = new Sound(id, ConstantFloatProvider.create(1), ConstantFloatProvider.create(1), 1, Sound.RegistrationType.FILE, true, false, 16);
        return new WeightedSoundSet(id, null);
    }

    @Override
    public CompletableFuture<AudioStream> getAudioStream(SoundLoader loader, Identifier file, boolean repeats) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                AudioStream stream = new TapeStream(tape, from, speed);
                started = true;
                return stream;
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't play {}", tape.file.getFileName(), e);
                failed = true;
                throw new CompletionException(e);
            }
        }, Util.getDownloadWorkerExecutor());
    }

    @Override
    public float getVolume() {
        return (float) loudness.getAsDouble();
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
        age++;
    }
}
