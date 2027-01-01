package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Everything that was recorded with the Voice Memos app. The recordings are ordinary files in a folder next to the photos, so they can be sent to somebody, and
 * others can be put there too. What only the phone knows about them, like their titles, is saved with its other things.
 */
final class Memos {
    static final class Memo {
        String file = "", title = "";
        long made = System.currentTimeMillis();
        /** When it was thrown away, or 0. */
        long deleted;
        double seconds;
        boolean favorite;
    }

    private static final class Saved {
        List<Memo> memos = new ArrayList<>();
    }

    /** What's in a file that nobody has told the phone about. */
    private record Found(double seconds, long made) {
    }

    private static final String END = ".wav";
    /** How long a deleted one can still be taken back. */
    private static final int DAYS = 30;
    final Recorder recorder = new Recorder();
    final TapePlayer player;
    /** Shows a file to the player. Tests only look which one it would be. */
    Consumer<Path> shows = Memos::reveal;
    private final Phone phone;
    private final Path file, folder;
    private final List<Memo> all = new ArrayList<>();
    private @Nullable Memo open;
    /** The microphone couldn't be used, and nobody has seen that yet. */
    private boolean trouble;

    Memos(Phone phone, Path file, Path folder) {
        this.phone = phone;
        this.file = file;
        this.folder = folder;
        player = new TapePlayer(phone);
        Saved saved = Kept.read(file, Saved.class);
        if (saved == null || saved.memos == null) return;
        for (Memo memo : saved.memos) if (memo != null && memo.file != null && memo.title != null && !memo.file.contains("/") && !memo.file.contains("\\")) all.add(memo);
    }

    private void save() {
        Saved saved = new Saved();
        for (Memo memo : all) {
            Memo copy = new Memo();
            copy.file = memo.file;
            copy.title = memo.title;
            copy.made = memo.made;
            copy.deleted = memo.deleted;
            copy.seconds = memo.seconds;
            copy.favorite = memo.favorite;
            saved.memos.add(copy);
        }
        Chores.write(file, saved);
    }

    /** Does something slow with files, and then goes on in the game with what came out. */
    private static <T> void later(java.util.function.Supplier<T> slow, Consumer<T> then) {
        Chores.later(() -> {
            T result = slow.get();
            MinecraftClient.getInstance().execute(() -> then.accept(result));
        });
    }

    // ---------------------------------------------------------------- what there is

    private List<Memo> some(Predicate<Memo> which, Comparator<Memo> order) {
        return all.stream().filter(which).sorted(order).toList();
    }

    /** The newest one is the first. */
    List<Memo> shown() {
        return some(memo -> memo.deleted == 0, Comparator.comparing(memo -> -memo.made));
    }

    List<Memo> favorites() {
        return some(memo -> memo.deleted == 0 && memo.favorite, Comparator.comparing(memo -> -memo.made));
    }

    List<Memo> deleted() {
        return some(memo -> memo.deleted > 0, Comparator.comparing(memo -> -memo.deleted));
    }

    /** For how many days it can still be taken back. */
    static int left(Memo memo) {
        return Math.max(0, DAYS - (int) TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - memo.deleted));
    }

    /** Looks what's really in the folder, as they're the player's own files. */
    void refresh() {
        for (Memo memo : deleted()) if (left(memo) == 0) forget(memo);
        List<Memo> before = List.copyOf(all);
        later(this::look, found -> {
            if (found == null) return;
            boolean changed = all.removeIf(memo -> before.contains(memo) && !found.containsKey(memo.file));
            for (Memo memo : all) found.remove(memo.file);
            Path now = recorder.take() == null ? null : recorder.take().file();
            for (var one : found.entrySet()) {
                if (now != null && now.getFileName().toString().equals(one.getKey())) continue;
                Memo memo = new Memo();
                memo.file = one.getKey();
                memo.title = memo.file.substring(0, memo.file.length() - END.length());
                memo.made = one.getValue().made;
                memo.seconds = one.getValue().seconds;
                all.add(memo);
                changed = true;
            }
            if (open != null && !all.contains(open)) open(null);
            if (changed) save();
        });
    }

    private @Nullable Map<String, Found> look() {
        Map<String, Found> found = new HashMap<>();
        if (!Files.isDirectory(folder)) return found;
        try (Stream<Path> files = Files.list(folder)) {
            for (Path one : files.filter(path -> path.getFileName().toString().endsWith(END)).toList()) {
                try (FileChannel in = FileChannel.open(one, StandardOpenOption.READ)) {
                    Wav.Head head = Wav.read(in);
                    if (head != null && head.count() > 0) found.put(one.getFileName().toString(), new Found((double) head.count() / head.rate(), Files.getLastModifiedTime(one).toMillis()));
                }
            }
            return found;
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't look through its recordings", e);
            return null;
        }
    }

    // ---------------------------------------------------------------- one of them

    /** Gets one ready to be played, or puts it away again. */
    void open(@Nullable Memo memo) {
        if (open == memo) return;
        open = memo;
        player.load(null);
        if (memo != null) read(memo);
    }

    @Nullable Memo open() {
        return open;
    }

    private void read(Memo memo) {
        later(() -> Tape.read(folder.resolve(memo.file)), tape -> {
            if (open != memo) return;
            player.load(tape);
            if (tape != null) memo.seconds = tape.seconds();
        });
    }

    void rename(Memo memo, String title) {
        String clean = title.strip();
        if (clean.isEmpty() || clean.equals(memo.title)) return;
        memo.title = clean;
        String was = memo.file;
        // The file is called the same, or nobody would find it in its folder.
        later(() -> {
            try {
                Path free = Recorder.free(folder, clean);
                Files.move(folder.resolve(was), free);
                return free.getFileName().toString();
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't rename {}", was, e);
                return was;
            }
        }, now -> {
            memo.file = now;
            if (open == memo && !now.equals(was)) {
                double at = player.at();
                boolean playing = player.playing();
                later(() -> Tape.read(folder.resolve(now)), tape -> {
                    if (open != memo) return;
                    player.load(tape);
                    player.seek(at);
                    if (playing) player.play();
                });
            }
            save();
        });
        save();
    }

    void favorite(Memo memo) {
        memo.favorite = !memo.favorite;
        save();
    }

    /** Can be taken back for a while. */
    void delete(Memo memo) {
        if (open == memo) open(null);
        memo.deleted = System.currentTimeMillis();
        save();
    }

    void recover(Memo memo) {
        if (open == memo) open(null);
        memo.deleted = 0;
        save();
    }

    void forget(Memo memo) {
        if (open == memo) open(null);
        all.remove(memo);
        Chores.later(() -> {
            try {
                Files.deleteIfExists(folder.resolve(memo.file));
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't delete {}", memo.file, e);
            }
        });
        save();
    }

    /** Keeps only what's left on that tape. */
    void keep(Memo memo, Tape tape) {
        player.load(null);
        later(() -> {
            Path next = tape.file.resolveSibling(tape.file.getFileName() + ".new");
            try {
                Files.deleteIfExists(next);
                tape.write(next);
                Files.move(next, tape.file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't cut {}", tape.file.getFileName(), e);
            }
            return Tape.read(tape.file);
        }, now -> {
            if (now == null) return;
            memo.seconds = now.seconds();
            if (open == memo) player.load(now);
            save();
        });
    }

    void show(Memo memo) {
        shows.accept(folder.resolve(memo.file));
    }

    /** In the computer's own window for files, with that one selected where that's possible. */
    private static void reveal(Path file) {
        Chores.later(() -> {
            String path = file.toAbsolutePath().toString();
            try {
                switch (Util.getOperatingSystem()) {
                    case OSX -> new ProcessBuilder("open", "-R", path).start();
                    case WINDOWS -> new ProcessBuilder("explorer.exe", "/select,", path).start();
                    default -> Util.getOperatingSystem().open(file.getParent());
                }
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't open the folder of its recordings", e);
            }
        });
    }

    // ---------------------------------------------------------------- recording

    void start() {
        if (recorder.on() || phone.calls.busy()) return;
        player.pause();
        phone.still();
        if (phone.web.loud()) phone.web.hush();
        trouble = false;
        recorder.start(folder, title(MinecraftClient.getInstance()));
    }

    /** Named after where the player is, as an iPhone does, with a number when there already is one from there. */
    private String title(MinecraftClient client) {
        ClientWorld world = client.world;
        String place = world == null || client.player == null ? "" : world.getBiome(client.player.getBlockPos()).getKey().map(key -> Text.translatable(key.getValue().toTranslationKey("biome")).getString()).orElse("");
        if (place.isBlank()) place = Canvas.say("new_recording");
        String title = place;
        for (int i = 2; taken(title); i++) title = place + " " + i;
        return title;
    }

    private boolean taken(String title) {
        return all.stream().anyMatch(memo -> memo.title.equals(title));
    }

    /** Ends the recording and keeps it. Null if nothing was heard. */
    @Nullable Memo stop() {
        Recorder.Take take = recorder.stop();
        if (take == null || take.file() == null) return null;
        Memo memo = new Memo();
        memo.file = take.file().getFileName().toString();
        memo.title = take.title;
        memo.seconds = take.seconds();
        all.add(memo);
        save();
        return memo;
    }

    /** Keeps a copy of something that somebody else has said. */
    void bring(Path from, String title) {
        later(() -> {
            try {
                Files.createDirectories(folder);
                Path to = Recorder.free(folder, title);
                Files.copy(from, to);
                return to.getFileName().toString();
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't keep a voice message: {}", e.getClass().getSimpleName());
                return "";
            }
        }, name -> {
            if (!name.isEmpty()) phone.island.tell(Canvas.Mark.CHECK, 0xFF30D158, Canvas.say("memo_saved"));
            refresh();
        });
    }

    /** Nothing goes on after leaving, or with an empty battery. */
    void rest() {
        stop();
        player.pause();
    }

    boolean trouble() {
        return trouble;
    }

    void understood() {
        trouble = false;
    }

    /** Twenty times a second, also with the phone away. */
    void tick(boolean there, boolean calls, float loudness) {
        if (!there) rest();
        // A call needs the microphone, and nobody wants it in a recording.
        if (calls) recorder.pause();
        Recorder.Take take = recorder.take();
        if (take != null && take.lost) {
            stop();
            trouble = true;
        }
        player.tick(calls || recorder.records() || phone.plays(), loudness);
    }
}
