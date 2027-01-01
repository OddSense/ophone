package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * What the phone sounds like. A Mac has all of Apple's own ringtones, and there it's them that are heard: each is read from where macOS keeps it whenever it's
 * needed, and no copy of it stays anywhere. Other computers don't have them, so they get {@link Mallets}. Only used on the game's own thread.
 */
final class Tones {
    /**
     * One that can be chosen.
     *
     * @param classic one from before, which are in a list of their own
     */
    record Choice(String name, boolean classic, @Nullable Path file, @Nullable Supplier<short[]> made) {
        String title() {
            return file == null ? Canvas.say("tone." + name) : name;
        }
    }

    /** Where macOS has them. */
    static Path shelf = Path.of("/System/Library/PrivateFrameworks/ToneLibrary.framework/Versions/A/Resources"), drawer = Path.of("/System/Library/Components/CoreAudio.component/Contents/SharedSupport/SystemSounds/system");
    /** What every new iPhone has. */
    static final String RING = "Reflection", ALERT = "Rebound";
    /** At the end of the names of the ones since iOS 17. */
    private static final String NEW = "-EncoreInfinitum";
    private static final Path TURNER = Path.of("/usr/bin/afconvert");
    private static final String[] RINGS = {"skylight", "chimes", "harp", "playtime", "arcade"}, ALERTS = {"bounce", "glimmer", "tap", "strum"};
    private static @Nullable List<Choice> rings, alerts;

    static synchronized List<Choice> rings() {
        if (rings == null) rings = all(RING, List.of("Ringtones"), RINGS, Mallets::ring);
        return rings;
    }

    static synchronized List<Choice> alerts() {
        if (alerts == null) alerts = all(ALERT, List.of("AlertTones/EncoreInfinitum", "AlertTones/Modern", "AlertTones/Classic"), ALERTS, Mallets::alert);
        return alerts;
    }

    /** For tests. */
    static synchronized void look(Path shelf, Path drawer) {
        Tones.shelf = shelf;
        Tones.drawer = drawer;
        rings = alerts = null;
    }

    private static List<Choice> all(String first, List<String> folders, String[] ours, java.util.function.IntFunction<short[]> play) {
        List<Choice> all = new ArrayList<>();
        if (Files.isExecutable(TURNER)) for (String folder : folders) {
            try (var files = Files.list(shelf.resolve(folder))) {
                for (Path file : files.toList()) {
                    String name = file.getFileName().toString();
                    if (!name.matches(".+\\.(m4r|caf)")) continue;
                    name = name.substring(0, name.length() - 4);
                    boolean recent = name.endsWith(NEW);
                    if (recent) name = name.substring(0, name.length() - NEW.length());
                    // The first one is also there as another take of itself.
                    String one = name;
                    if (all.stream().anyMatch(other -> other.name.equals(one))) continue;
                    all.add(new Choice(name, !recent && !name.equals(first), file, null));
                }
            } catch (IOException | RuntimeException e) {
                // Not a Mac, or one that keeps them somewhere else.
            }
        }
        all.sort(Comparator.comparing((Choice one) -> !one.name.equals(first)).thenComparing(Choice::classic).thenComparing(Choice::name));
        if (all.isEmpty()) for (int i = 0; i < ours.length; i++) {
            int which = i;
            all.add(new Choice(ours[i], false, null, () -> play.apply(which)));
        }
        return List.copyOf(all);
    }

    /** The one with this name, or the first if this computer doesn't have it. */
    static Choice pick(List<Choice> from, @Nullable String name) {
        for (Choice one : from) if (one.name.equalsIgnoreCase(name == null ? "" : name)) return one;
        return from.getFirst();
    }

    /** One of the sounds that belong to the phone itself. */
    private static Choice own(Path there, String name, Supplier<short[]> made) {
        return Files.isRegularFile(there) && Files.isExecutable(TURNER) ? new Choice(name, false, there, null) : new Choice(name, false, null, made);
    }

    // ---------------------------------------------------------------- reading them

    /** The last few, as samples for both ears. */
    private final Map<Choice, CompletableFuture<short[]>> known = new LinkedHashMap<>(8, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Choice, CompletableFuture<short[]>> eldest) {
            return size() > 6;
        }
    };

    CompletableFuture<short[]> load(Choice what) {
        return known.computeIfAbsent(what, one -> CompletableFuture.supplyAsync(() -> {
            try {
                return one.file == null ? one.made.get() : read(one.file);
            } catch (IOException | RuntimeException e) {
                OPhone.LOG.warn("oPhone can't play {}: {}", one.name, e.toString());
                return new short[0];
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new short[0];
            }
        }, Util.getIoWorkerExecutor()));
    }

    /** Java can't read them, but macOS comes with something that can. */
    private static short[] read(Path file) throws IOException, InterruptedException {
        Path made = Files.createTempFile("ophone", ".wav");
        try {
            Process process = new ProcessBuilder(TURNER.toString(), "-f", "WAVE", "-d", "LEI16@" + Reel.RATE, "-c", "2", file.toString(), made.toString())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("took too long");
            }
            if (process.exitValue() != 0) throw new IOException("can't be read");
            return samples(Files.readAllBytes(made));
        } finally {
            Files.deleteIfExists(made);
        }
    }

    static short[] samples(byte[] wave) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(wave).order(ByteOrder.LITTLE_ENDIAN);
        for (int at = 12; at + 8 <= wave.length; ) {
            int size = in.getInt(at + 4);
            if (size < 0) break;
            if (in.getInt(at) == 0x61746164) {
                short[] all = new short[Math.min(size, wave.length - at - 8) / 4 * 2];
                in.position(at + 8).slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(all);
                return all;
            }
            at += 8 + size + (size & 1);
        }
        throw new IOException("no sound in it");
    }

    // ---------------------------------------------------------------- playing them

    private static final int FADES = 140;
    /** For how long a ring goes on without anybody asking for it again, which it does every two seconds. */
    static final int CALL = 2600, SOON = 300;
    private final Settings settings;
    private final Supplier<Music.Speaker> speaker;
    /** What goes on until nobody asks for it anymore, and what's only heard once. */
    private @Nullable Choice ringing;
    private boolean once, always;
    private long until;
    private @Nullable Playing playing;
    private final List<Playing> last = new ArrayList<>();
    private final Map<Choice, Long> waiting = new LinkedHashMap<>();

    private final class Playing {
        final Tone tone;
        final long ends;
        final boolean always;
        long fades;

        Playing(short[] sound, boolean loops, boolean always, double loud) {
            int length = sound.length / 2;
            this.always = always;
            ends = loops ? Long.MAX_VALUE : Util.getMeasuringTimeMs() + length * 1000L / Reel.RATE + 400;
            tone = new Tone((from, to, count) -> {
                for (int i = 0; i < count; i++) {
                    int at = (int) ((from + i) % length) * 2;
                    to[i * 2] = sound[at];
                    to[i * 2 + 1] = sound[at + 1];
                }
            }, 0, loops ? Long.MAX_VALUE : length, () -> loud * loudness(this));
            speaker.get().play(tone);
        }

        void end() {
            tone.done = true;
            speaker.get().stop(tone);
        }
    }

    Tones(Settings settings, Supplier<Music.Speaker> speaker) {
        this.settings = settings;
        this.speaker = speaker;
    }

    private double loudness(Playing one) {
        if (settings.muted() && !one.always) return 0;
        double left = one.fades == 0 ? 1 : Math.max(0, 1 - (Util.getMeasuringTimeMs() - one.fades) / (double) FADES);
        // Never so quiet that nobody hears a call, only because a video was loud.
        return left * (0.35 + 0.65 * settings.volume());
    }

    Choice ringtone() {
        return pick(rings(), settings.look().ring);
    }

    Choice alertTone() {
        return pick(alerts(), settings.look().alert);
    }

    /** Has the usual ones ready, so the first call doesn't have to wait. */
    void prepare() {
        CompletableFuture.supplyAsync(() -> List.of(rings(), alerts()), Util.getIoWorkerExecutor());
    }

    /** Goes on with it for another moment, or starts it. */
    void ring(Choice what, int moment, boolean always) {
        start(what, moment, always, false);
    }

    /** Lets somebody hear one, for as long as they're looking at the list. */
    void show(Choice what) {
        if (once) quiet();
        start(what, SOON, true, true);
    }

    void keep() {
        if (ringing != null && once) until = Math.max(until, Util.getMeasuringTimeMs() + SOON);
    }

    private void start(Choice what, int moment, boolean always, boolean once) {
        long now = Util.getMeasuringTimeMs();
        if (!what.equals(ringing) || once != this.once) {
            quiet();
            ringing = what;
            this.once = once;
            this.always = always;
            load(what);
        }
        until = now + moment;
    }

    /** Right away, like when somebody picks up. */
    void quiet() {
        ringing = null;
        if (playing == null) return;
        playing.fades = Util.getMeasuringTimeMs();
        last.add(playing);
        playing = null;
    }

    boolean sounds() {
        return ringing != null;
    }

    private void play(Choice what) {
        load(what);
        waiting.put(what, Util.getMeasuringTimeMs());
    }

    void alert() {
        play(alertTone());
    }

    void sent() {
        if (!settings.muted()) play(own(drawer.resolve("SentMessage.caf"), "sent", Mallets::sent));
    }

    void received() {
        if (!settings.muted() && !settings.quiet()) play(own(shelf.resolve("AlertTones/ReceivedMessage.caf"), "received", Mallets::received));
    }

    private static final Choice BACK = new Choice("ringback", false, null, Mallets::ringback);

    /** What whoever calls hears. */
    void ringback() {
        ring(BACK, CALL, true);
    }

    private static final Choice BEEP = new Choice("beep", false, null, Mallets::beep);

    /** From then on it records what whoever calls has to say. It's never silent, or they'd wait for it. */
    void beep() {
        quiet();
        start(BEEP, 900, true, true);
    }

    /** Twenty times a second. */
    void tick() {
        long now = Util.getMeasuringTimeMs();
        if (ringing != null && now > until) quiet();
        if (ringing != null && playing == null && load(ringing).isDone()) {
            short[] sound = load(ringing).join();
            if (sound.length > 0) playing = new Playing(sound, !once, always, 1);
            else ringing = null;
        }
        if (playing != null && now > playing.ends) quiet();
        waiting.entrySet().removeIf(one -> {
            CompletableFuture<short[]> sound = load(one.getKey());
            // Something that took too long would only be strange.
            if (!sound.isDone()) return now - one.getValue() > 3000;
            if (sound.join().length > 0) last.add(new Playing(sound.join(), false, false, 0.9));
            return true;
        });
        last.removeIf(one -> {
            if (now < one.ends && (one.fades == 0 || now < one.fades + FADES)) return false;
            one.end();
            return true;
        });
    }
}
