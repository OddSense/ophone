package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.OggAudioStream;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundInstanceListener;
import net.minecraft.client.sound.TickableSoundInstance;
import net.minecraft.client.sound.WeightedSoundSet;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.SoftReference;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * What the phone's microphone hears: every sound the game plays near the player. Nothing's recorded while it goes on. It only remembers which sound
 * started when and where, and once the video is over, they're put together again on another thread. So the computer's own microphone and speakers have
 * nothing to do with it, and how loud the game is right now doesn't matter either.
 */
final class Hearing implements SoundInstanceListener {
    /** Where files come from, which is somewhere else in tests. */
    interface Files {
        InputStream open(Identifier file) throws IOException;
    }

    /** One sound, how it moves, and when it was gone. */
    private static final class Heard {
        final @Nullable SoundInstance sound;
        final Identifier file;
        final long since;
        final float pitch, range;
        final boolean relative, fades, repeats, moves;
        /** When, where, and how loud. Only sounds that move have more than one. */
        final List<float[]> places = new ArrayList<>();
        long until = Long.MAX_VALUE;

        Heard(@Nullable SoundInstance sound, Identifier file, long since, float pitch, float range, boolean relative, boolean fades, boolean repeats) {
            this.sound = sound;
            this.file = file;
            this.since = since;
            this.pitch = pitch;
            this.range = range;
            this.relative = relative;
            this.fades = fades;
            this.repeats = repeats;
            moves = sound instanceof TickableSoundInstance;
        }
    }

    private static final int MOST = 200, BLOCK = Reel.RATE * 10, STEP = Reel.RATE / 100;
    Files files = file -> MinecraftClient.getInstance().getResourceManager().open(file);
    /** What can still be heard, also from before anybody films. */
    private final List<Heard> now = new ArrayList<>();
    private final List<Take> takes = new ArrayList<>();
    private Predicate<SoundInstance> plays = sound -> MinecraftClient.getInstance().getSoundManager().isPlaying(sound);
    private boolean listens;

    /** The game only has somebody to tell once it's running. */
    private void listen() {
        var manager = MinecraftClient.getInstance().getSoundManager();
        if (listens || manager == null) return;
        listens = true;
        manager.registerListener(this);
    }

    @Override
    public void onSoundPlayed(SoundInstance sound, WeightedSoundSet set, float range) {
        SoundCategory kind = sound.getCategory();
        // Songs of the game, clicks in menus, and the phone's own sounds aren't in the world.
        if (kind == SoundCategory.MUSIC || kind == SoundCategory.UI || kind == SoundCategory.MASTER || sound.getSound() == null) return;
        float level = MinecraftClient.getInstance().options.getCategorySoundVolume(kind);
        boolean fades = sound.getAttenuationType() == SoundInstance.AttenuationType.LINEAR;
        Heard heard = new Heard(sound, sound.getSound().getLocation(), Util.getMeasuringTimeMs(), MathHelper.clamp(sound.getPitch(), 0.5F, 2), Float.isInfinite(range) ? 16 : range, sound.isRelative(), fades,
            sound.isRepeatable() && sound.getRepeatDelay() == 0);
        heard.places.add(place(sound, level));
        add(heard);
    }

    private static float[] place(SoundInstance sound, float level) {
        return new float[]{Util.getMeasuringTimeMs(), (float) sound.getX(), (float) sound.getY(), (float) sound.getZ(), MathHelper.clamp(sound.getVolume(), 0, 1) * level};
    }

    private void add(Heard heard) {
        now.add(heard);
        if (now.size() > MOST) now.removeFirst();
        for (Take take : takes) take.all.add(heard);
    }

    /** Something that didn't come from the game's sounds, for tests. */
    void hear(Identifier file, long since, float x, float y, float z, float volume, float pitch, float range) {
        Heard heard = new Heard(null, file, since, pitch, range, false, true, false);
        heard.places.add(new float[]{since, x, y, z, volume});
        add(heard);
    }

    /** Twenty times a second. */
    void tick() {
        listen();
        long time = Util.getMeasuringTimeMs();
        now.removeIf(heard -> {
            // It takes a moment until a sound that has just started counts as playing.
            if (time - heard.since < 500) return false;
            if (heard.sound != null && plays.test(heard.sound)) return false;
            heard.until = time;
            return true;
        });
        if (takes.isEmpty()) return;
        for (Heard heard : now) {
            if (!heard.moves || heard.sound == null) continue;
            float[] last = heard.places.getLast(), next = place(heard.sound, MinecraftClient.getInstance().options.getCategorySoundVolume(heard.sound.getCategory()));
            if (last[1] != next[1] || last[2] != next[2] || last[3] != next[3] || last[4] != next[4]) heard.places.add(next);
        }
        for (Take take : takes) take.stand();
    }

    Take listen(long since) {
        Take take = new Take(since);
        take.all.addAll(now);
        take.stand();
        takes.add(take);
        return take;
    }

    /** Everything that belongs to one video. */
    final class Take implements FilmRecorder.Sound {
        private final long since;
        private final List<Heard> all = new ArrayList<>();
        /** When, where the player's head was, and which way it looked. */
        private final List<double[]> head = new ArrayList<>();
        /** What the player says, or null if that isn't in it. */
        @Nullable Speech speech;

        private Take(long since) {
            this.since = since;
        }

        private void stand() {
            var player = MinecraftClient.getInstance().player;
            if (player == null) return;
            Vec3d eyes = player.getEyePos();
            double[] next = {Util.getMeasuringTimeMs(), eyes.x, eyes.y, eyes.z, Math.toRadians(player.getYaw())}, last = head.isEmpty() ? null : head.getLast();
            if (last == null || last[1] != next[1] || last[2] != next[2] || last[3] != next[3] || last[4] != next[4]) head.add(next);
        }

        /** Nothing more belongs to it. */
        void end() {
            takes.remove(this);
        }

        /** A few seconds after the other, as an hour at once would be more than there's room for. */
        @Override
        public void write(Reel.Writer to, int milliseconds) throws IOException {
            long count = (long) milliseconds * Reel.RATE / 1000;
            Map<Identifier, SoftReference<Clip>> clips = new HashMap<>();
            List<Heard> all = List.copyOf(this.all);
            for (long from = 0; from < count; from += BLOCK) {
                int some = (int) Math.min(BLOCK, count - from);
                float[] mix = new float[some * 2];
                for (Heard heard : all) add(mix, from, some, heard, clips);
                if (speech != null) speech.add(mix, from, some);
                short[] samples = new short[some * 2];
                for (int i = 0; i < samples.length; i++) samples[i] = (short) Math.round(32767 * soft(mix[i] * 0.9F));
                to.sound(samples, some);
            }
        }

        /** Nobody will want to hear anything from before that anymore. In milliseconds, as the computer counts them. */
        void forget(long before) {
            all.removeIf(heard -> heard.until < before);
            while (head.size() > 1 && head.get(1)[0] <= before) head.removeFirst();
        }

        /** What was unpacked for a live, only used where that's put together. */
        private final Map<Identifier, SoftReference<Clip>> clips = new HashMap<>();

        /**
         * A part of it while it still goes on. What's before that is forgotten.
         *
         * @return puts it together, both ears after one another, on whichever thread that's done, or null if there was nothing to hear
         */
        @Nullable Supplier<short[]> part(long from, int some) {
            long start = since + from * 1000 / Reel.RATE, end = since + (from + some) * 1000 / Reel.RATE;
            forget(start);
            // It goes on changing here while the other thread looks at it.
            Take now = new Take(since);
            now.head.addAll(head);
            for (Heard heard : all) {
                if (heard.since >= end) continue;
                Heard one = new Heard(heard.sound, heard.file, heard.since, heard.pitch, heard.range, heard.relative, heard.fades, heard.repeats);
                for (int i = 0; i < heard.places.size(); i++) if (i == heard.places.size() - 1 || heard.places.get(i + 1)[0] > start) one.places.add(heard.places.get(i));
                one.until = heard.until;
                now.all.add(one);
            }
            return now.all.isEmpty() ? null : () -> {
                float[] mix = new float[some * 2];
                for (Heard heard : now.all) now.add(mix, from, some, heard, clips);
                short[] samples = new short[some * 2];
                for (int i = 0; i < samples.length; i++) samples[i] = (short) Math.round(32767 * soft(mix[i] * 0.9F));
                return samples;
            };
        }

        /** Adds what's heard of one sound in some part of the video. */
        private void add(float[] mix, long block, int some, Heard heard, Map<Identifier, SoftReference<Clip>> clips) {
            long first = (heard.since - since) * Reel.RATE / 1000, from = Math.max(block, first), last = Math.min(block + some, heard.until == Long.MAX_VALUE ? Long.MAX_VALUE : (heard.until - since) * Reel.RATE / 1000);
            if (from >= last) return;
            SoftReference<Clip> kept = clips.get(heard.file);
            Clip clip = kept == null ? null : kept.get();
            if (clip == null) clips.put(heard.file, new SoftReference<>(clip = read(heard.file)));
            if (clip.count < 2) return;
            double step = heard.pitch * clip.rate / Reel.RATE;
            // A hundred times a second is often enough to look where it is, and in between it changes without a click.
            for (long part = from; part < last; ) {
                long next = Math.min(last, (part / STEP + 1) * STEP);
                float[] before = loud(heard, since + part * 1000.0 / Reel.RATE, clip.two != null), after = loud(heard, since + next * 1000.0 / Reel.RATE, clip.two != null);
                if (before[0] + before[1] + after[0] + after[1] > 0.0005F) for (long i = part; i < next; i++) {
                    double at = (i - first) * step;
                    if (at >= clip.count - 1) {
                        if (!heard.repeats) return;
                        at %= clip.count - 1;
                    }
                    int whole = (int) at, to = (int) (i - block) * 2;
                    float rest = (float) (at - whole), far = (float) (i - part) / (next - part), one = clip.one[whole] + (clip.one[whole + 1] - clip.one[whole]) * rest;
                    float two = clip.two == null ? one : clip.two[whole] + (clip.two[whole + 1] - clip.two[whole]) * rest;
                    mix[to] += one * (before[0] + (after[0] - before[0]) * far);
                    mix[to + 1] += two * (before[1] + (after[1] - before[1]) * far);
                }
                else if (!heard.repeats && (next - first) * step >= clip.count - 1) return;
                part = next;
            }
        }

        /** For the left ear and the right one. */
        private float[] loud(Heard heard, double time, boolean wide) {
            float[] place = heard.places.getFirst();
            for (float[] one : heard.places) if (one[0] <= time) place = one;
            float volume = place[4];
            double x = place[1], y = place[2], z = place[3], yaw = 0;
            if (!heard.relative) {
                double[] stands = null;
                for (double[] one : head) if (stands == null || one[0] <= time) stands = one;
                if (stands == null) return new float[]{volume, volume};
                x -= stands[1];
                y -= stands[2];
                z -= stands[3];
                yaw = stands[4];
            }
            double far = Math.sqrt(x * x + y * y + z * z);
            if (heard.fades) volume *= (float) Math.max(0, 1 - far / heard.range);
            if (wide || far < 0.01) return new float[]{volume, volume};
            // Which way is right for somebody who looks along their yaw.
            double side = heard.relative ? x / far : (-Math.cos(yaw) * x - Math.sin(yaw) * z) / far, turn = (side * 0.8 + 1) * Math.PI / 4;
            return new float[]{volume * (float) (Math.cos(turn) * Math.sqrt(2)), volume * (float) (Math.sin(turn) * Math.sqrt(2))};
        }
    }

    /** As loud as it can be without breaking off. */
    static float soft(float x) {
        float size = Math.abs(x);
        return size < 0.8F ? x : Math.signum(x) * (0.8F + 0.2F * (float) Math.tanh((size - 0.8F) / 0.2F));
    }

    /** A sound that's unpacked. The second ear is only there if it's a different one. */
    record Clip(float[] one, float @Nullable [] two, int count, float rate) {
        static final Clip NONE = new Clip(new float[0], null, 0, Reel.RATE);
    }

    private Clip read(Identifier file) {
        try (InputStream in = files.open(file)) {
            return unpack(in);
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.info("oPhone couldn't read the sound {}: {}", file, e.toString());
            return Clip.NONE;
        }
    }

    static Clip unpack(InputStream in) throws IOException {
        try (OggAudioStream stream = new OggAudioStream(in)) {
            ByteBuffer data = stream.readAll();
            ShortBuffer samples = data.order(ByteOrder.nativeOrder()).asShortBuffer();
            int ears = stream.getFormat().getChannels(), count = samples.remaining() / ears;
            float[] one = new float[count], two = ears > 1 ? new float[count] : null;
            for (int i = 0; i < count; i++) {
                one[i] = samples.get(i * ears) / 32768F;
                if (two != null) two[i] = samples.get(i * ears + 1) / 32768F;
            }
            return new Clip(one, two, count, stream.getFormat().getSampleRate());
        }
    }
}
