package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * What's said into the phone for somebody else, and what others have said: voice messages, voicemail, and what's said before one. All of them share one
 * microphone and one player, so there's only ever one of them to hear. Recordings for the player's own ears are {@link Memos}.
 * <p>
 * It only records while something red on the phone says so. As soon as nothing does, like when the phone's put away, that's the end of it.
 */
final class Voices {
    /** Turns talking into words on this computer. */
    interface Ear {
        /** Whether it could right now. It never fetches anything for that. */
        boolean there();

        /** @param sound {@link Packed#RATE} samples a second, at most half a minute */
        String hear(float[] sound) throws Exception;
    }

    /** Something that was recorded and has gone nowhere yet. */
    record Take(Path file, byte[] waves, double seconds, boolean says) {
    }

    /** Anything shorter was only a press on the button by mistake. */
    private static final double LEAST = 0.4;
    /** How long a piece is that's understood at once, and where it may be cut, in seconds. */
    private static final int PIECE = 27, CUT = 8;
    /** How often it looks whether it can understand anything by now. */
    private static final int LOOKS = 5000;

    final Recorder recorder = new Recorder(Packed.RATE);
    final TapePlayer player;
    /** Tests bring their own. */
    Ear ear;
    private final Phone phone;
    private final Path folder;
    /** What the player has or is getting, by the file, and what happens once it's over. */
    private @Nullable Path loaded;
    private @Nullable Runnable after;
    private boolean ran;
    private int most;
    /** What happens with the recording that's going on, however it ends. */
    private @Nullable Consumer<@Nullable Take> then;
    private final Set<Path> understood = new HashSet<>();
    private final ExecutorService work = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "oPhone transcripts");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    Voices(Phone phone, Path folder) {
        this.phone = phone;
        this.folder = folder;
        player = new TapePlayer(phone);
        Path model = phone.settings.folder().resolve("voice");
        ear = new Ear() {
            @Override
            public boolean there() {
                return Ears.there(model);
            }

            @Override
            public String hear(float[] sound) throws Exception {
                // Opening it without the file would fetch it, which only Siri does after a question.
                if (!Ears.there(model)) return "";
                Ears.open(model, List.of());
                return Ears.hear(sound);
            }
        };
        // Whatever wasn't sent before the game was closed is gone, like the words that somebody was writing.
        Chores.later(() -> {
            if (!Files.isDirectory(folder)) return;
            try (Stream<Path> files = Files.list(folder)) {
                for (Path one : files.toList()) Files.deleteIfExists(one);
            } catch (IOException ignored) {
                // The next time, then.
            }
        });
    }

    // ---------------------------------------------------------------- the microphone

    /**
     * Begins to record, and everything else that makes a sound stops.
     *
     * @param most how many seconds it can be
     * @param then gets it, whatever has ended it, or null if there's nothing
     */
    void record(int most, Consumer<@Nullable Take> then) {
        if (recorder.on() || phone.calls.busy()) return;
        hush();
        player.pause();
        if (phone.memos.recorder.records()) phone.memos.recorder.pause();
        this.most = most;
        this.then = then;
        recorder.start(folder, "Voice");
    }

    /** What's been said since it began, or null while nothing's recorded. */
    @Nullable Levels hears() {
        Recorder.Take take = recorder.take();
        return take == null ? null : take.levels;
    }

    double seconds() {
        Recorder.Take take = recorder.take();
        return take == null ? 0 : Math.min(most, take.seconds());
    }

    /** When there was no microphone the last time, and for how long it says so. */
    private long lost = -SAYS;
    private static final int SAYS = 3500;

    /** Whether there was no microphone a moment ago, which is said wherever it was needed. */
    boolean deaf() {
        return Util.getMeasuringTimeMs() - lost < SAYS;
    }

    /** Whether the computer doesn't let anybody hear anything. */
    boolean silent() {
        Recorder.Take take = recorder.take();
        return take != null && take.silent();
    }

    /** Ends it, and whoever wanted it gets it. */
    void stop() {
        Recorder.Take take = recorder.stop();
        if (take == null) return;
        Consumer<@Nullable Take> then = this.then;
        this.then = null;
        Path file = take.file();
        boolean fine = file != null && take.seconds() >= LEAST;
        if (file != null && !fine) delete(file);
        if (then != null) then.accept(fine ? new Take(file, Packed.waves(take.levels), Math.min(most, take.seconds()), Packed.says(take.levels)) : null);
    }

    /** Ends it, and nobody gets it. */
    void drop() {
        then = null;
        Recorder.Take take = recorder.stop();
        if (take != null && take.file() != null) delete(take.file());
    }

    void delete(Path file) {
        if (file.equals(loaded)) unload();
        Chores.later(() -> {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // It goes when the game starts the next time.
            }
        });
    }

    // ---------------------------------------------------------------- the player

    private void hush() {
        phone.memos.player.pause();
        phone.still();
        if (phone.web.loud()) phone.web.hush();
    }

    /** Whether the player has that one, playing or not. */
    boolean has(@Nullable Path file) {
        return file != null && file.equals(loaded);
    }

    boolean plays(@Nullable Path file) {
        return has(file) && player.playing();
    }

    /** Where it is in that one, in seconds. */
    double at(@Nullable Path file) {
        return has(file) ? player.at() : 0;
    }

    /** Plays it, or stops it for a moment. */
    void toggle(Path file, @Nullable Runnable after) {
        if (plays(file)) player.pause();
        else play(file, after);
    }

    /** @param after what happens when it's over, unless something else is played before that */
    void play(Path file, @Nullable Runnable after) {
        if (recorder.records() || phone.calls.busy()) return;
        hush();
        if (has(file) && player.tape() != null) {
            this.after = after;
            player.play();
            return;
        }
        load(file, () -> {
            if (player.tape() == null) {
                unload();
                if (after != null) after.run();
                return;
            }
            this.after = after;
            player.play();
        });
    }

    /** Goes to a place in it, also if it hasn't been played yet. */
    void seek(Path file, double seconds) {
        if (has(file)) {
            if (player.tape() != null) player.seek(seconds);
        } else load(file, () -> player.seek(seconds));
    }

    private void load(Path file, Runnable then) {
        unload();
        loaded = file;
        Chores.later(() -> {
            Tape tape = Tape.read(file);
            MinecraftClient.getInstance().execute(() -> {
                if (!file.equals(loaded)) return;
                player.load(tape);
                then.run();
            });
        });
    }

    void unload() {
        after = null;
        loaded = null;
        ran = false;
        player.load(null);
    }

    /** Nothing goes on after leaving, or with an empty battery. */
    void rest() {
        stop();
        unload();
    }

    /** Twenty times a second, also with the phone away. */
    void tick(boolean there, boolean calls, float loudness) {
        if (!there) {
            rest();
            return;
        }
        Recorder.Take take = recorder.take();
        if (take != null && take.lost) lost = Util.getMeasuringTimeMs();
        if (take != null && (calls || take.lost || recorder.unseen() || take.seconds() >= most)) stop();
        player.tick(calls || recorder.records() || phone.memos.recorder.records() || phone.memos.player.playing() || phone.plays(), loudness);
        boolean plays = player.playing();
        // It only goes back to its start when it was heard to the end.
        if (ran && !plays && player.at() == 0 && after != null) {
            Runnable then = after;
            after = null;
            then.run();
        }
        ran = plays;
    }

    // ---------------------------------------------------------------- the words in it

    private boolean able;
    private long looked = -LOOKS;

    /** Tries to understand it once, if this phone can do that already. Until then there's nothing, and nobody's told. */
    void understand(Path file, Consumer<String> then) {
        long now = Util.getMeasuringTimeMs();
        if (now - looked >= LOOKS) {
            looked = now;
            able = ear.there();
        }
        if (!able || !understood.add(file)) return;
        work.execute(() -> {
            String words;
            try {
                words = words(Packed.read(file, Packed.NOTE));
            } catch (Exception | LinkageError e) {
                OPhone.LOG.warn("oPhone couldn't understand a voice message: {}", e.getClass().getSimpleName());
                words = "";
            }
            String done = words;
            MinecraftClient.getInstance().execute(() -> then.accept(done));
        });
    }

    /** It only takes so much at once, so a longer one is cut where it's quiet. */
    private String words(short[] sound) throws Exception {
        StringBuilder all = new StringBuilder();
        for (int from = 0; from < sound.length; ) {
            int to = Math.min(sound.length, from + PIECE * Packed.RATE);
            if (to < sound.length) to = quiet(sound, to - CUT * Packed.RATE, to);
            float[] some = new float[to - from];
            for (int i = 0; i < some.length; i++) some[i] = sound[from + i] / 32768F;
            String words = Packed.says(Packed.levels(java.util.Arrays.copyOfRange(sound, from, to))) ? ear.hear(some).strip() : "";
            if (!words.isEmpty()) all.append(all.isEmpty() ? "" : " ").append(words);
            from = to;
        }
        return all.toString();
    }

    /** The middle of the quietest quarter of a second. */
    private static int quiet(short[] sound, int from, int to) {
        int piece = Packed.RATE / 4, best = to;
        long least = Long.MAX_VALUE;
        for (int at = from; at + piece <= to; at += piece / 2) {
            long loud = 0;
            for (int i = at; i < at + piece; i++) loud += Math.abs(sound[i]);
            if (loud >= least) continue;
            least = loud;
            best = at + piece / 2;
        }
        return best;
    }
}
