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
import org.lwjgl.BufferUtils;

import javax.sound.sampled.AudioFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.function.DoubleSupplier;

/** Sound that isn't in a file of the game, like the one of a video. The game plays it like a song, and only this player hears it. */
final class Tone extends AbstractSoundInstance implements TickableSoundInstance {
    /** Where it comes from. */
    interface Source {
        /** @param to gets both ears after one another, and has to be filled */
        void read(long from, short[] to, int count) throws IOException;
    }

    private final Source source;
    private final long start, end;
    private final DoubleSupplier loudness;
    /** When the first of it was handed over, or 0. That's when it can be heard, as close as anybody can tell. */
    volatile long began;
    volatile boolean done;

    /** @param start and where it ends, in samples */
    Tone(Source source, long start, long end, DoubleSupplier loudness) {
        // This kind goes on behind the menu that stops the game, as a phone does.
        super(OPhone.id("video"), SoundCategory.UI, Random.create());
        this.source = source;
        this.start = start;
        this.end = end;
        this.loudness = loudness;
        relative = true;
        attenuationType = AttenuationType.NONE;
    }

    @Override
    public WeightedSoundSet getSoundSet(SoundManager manager) {
        sound = new Sound(Identifier.ofVanilla("music/menu/mutation"), ConstantFloatProvider.create(1), ConstantFloatProvider.create(1), 1, Sound.RegistrationType.FILE, true, false, 16);
        return new WeightedSoundSet(id, null);
    }

    @Override
    public CompletableFuture<AudioStream> getAudioStream(SoundLoader loader, Identifier file, boolean repeats) {
        return CompletableFuture.completedFuture(stream());
    }

    AudioStream stream() {
        return new AudioStream() {
            private long at = start;

            @Override
            public AudioFormat getFormat() {
                return new AudioFormat(Reel.RATE, 16, 2, true, false);
            }

            /** Never more than a moment at once, or it couldn't start or change quickly. */
            @Override
            public ByteBuffer read(int size) throws IOException {
                int count = (int) Math.min(Math.min(size / 4, Reel.RATE / 4), done ? 0 : end - at);
                ByteBuffer to = BufferUtils.createByteBuffer(Math.max(0, count) * 4);
                if (count <= 0) return to;
                short[] samples = new short[count * 2];
                source.read(at, samples, count);
                to.asShortBuffer().put(samples);
                at += count;
                if (began == 0) began = Util.getMeasuringTimeMs();
                return to;
            }

            @Override
            public void close() {
            }
        };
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
    }
}
