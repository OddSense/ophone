package com.studiobing.ophone;

import com.google.gson.Gson;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.AbstractSoundInstance;
import net.minecraft.client.sound.AudioStream;
import net.minecraft.client.sound.OggAudioStream;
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

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * The game's own songs, and which one is playing. That goes on while the phone is away, and only the player hears it. The songs are the files the
 * game has anyway, so nothing of them is in this mod.
 */
final class Music implements Player {
    /** The same as any other one with that file. An album has its songs and they have the album, so comparing everything would never end. */
    record Song(String path, String title, String artist, double seconds, Album album) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Song song && song.path.equals(path);
        }

        @Override
        public int hashCode() {
            return path.hashCode();
        }

        @Override
        public String toString() {
            return title;
        }
    }

    record Album(String id, String title, String artist, int year, int above, int below, List<Song> songs) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Album album && album.id.equals(id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }

        @Override
        public String toString() {
            return title;
        }

        /** The picture of it, for {@link Art}. */
        String cover() {
            return "album/" + id;
        }
    }

    enum Repeat { OFF, ALL, ONE }

    /** Where the songs are and where they come out. */
    interface Speaker {
        InputStream open(Identifier file) throws IOException;

        void play(TickableSoundInstance song);

        void stop(TickableSoundInstance song);

        boolean plays(TickableSoundInstance song);
    }

    private static final Speaker GAME = new Speaker() {
        @Override
        public InputStream open(Identifier file) throws IOException {
            return MinecraftClient.getInstance().getResourceManager().open(file);
        }

        @Override
        public void play(TickableSoundInstance song) {
            var sounds = MinecraftClient.getInstance().getSoundManager();
            if (sounds != null) sounds.play(song);
        }

        @Override
        public void stop(TickableSoundInstance song) {
            var sounds = MinecraftClient.getInstance().getSoundManager();
            if (sounds != null) sounds.stop(song);
        }

        @Override
        public boolean plays(TickableSoundInstance song) {
            return MinecraftClient.getInstance().getSoundManager().isPlaying(song);
        }
    };

    Speaker speaker = GAME;

    /** What's in the list that comes with the mod. */
    private static final class Listed {
        String id, title, artist;
        int year;
        List<String> colors;
        List<Track> songs;

        static final class Track {
            String path;
            double seconds;
        }
    }

    /** What's saved. */
    private static final class Saved {
        List<String> loved = new ArrayList<>(), albums = new ArrayList<>(), queue = new ArrayList<>();
        int at;
        double seconds;
        boolean shuffle;
        Repeat repeat = Repeat.OFF;
    }

    private static final int RECENT = 6, QUEUE = 300;
    /** Going back early in a song means the one before. Later it's the start of this one. */
    private static final double START = 3;

    private final Path file;
    private @Nullable List<Album> albums;
    private Saved saved = new Saved();
    /** In the order they'll be played, and as they were before they were mixed up. */
    private List<Song> queue = new ArrayList<>(), tidy = new ArrayList<>();
    private int at;
    private boolean playing;
    private double position;
    private @Nullable Tune tune;
    private long counted, stopped = -1;
    /** Stopped by a call, so it goes on after that. */
    private boolean waits;
    /** How often the sound was gone in the middle of a song. */
    private int lost;
    private float loudness = 1;

    Music(Path file) {
        this.file = file;
    }

    // ---------------------------------------------------------------- what there is

    /** Read when somebody first wants to see it, as the game knows its languages by then. */
    List<Album> albums() {
        if (albums != null) return albums;
        List<Album> all = new ArrayList<>();
        try (InputStream in = Music.class.getResourceAsStream("/assets/ophone/songs.json")) {
            for (Listed one : new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), Listed[].class)) {
                List<Song> songs = new ArrayList<>();
                Album album = new Album(one.id, one.title, one.artist, one.year, 0xFF000000 | Integer.parseInt(one.colors.getFirst(), 16), 0xFF000000 | Integer.parseInt(one.colors.getLast(), 16), Collections.unmodifiableList(songs));
                for (Listed.Track track : one.songs) {
                    // The game writes them as "C418 - Sweden".
                    boolean disc = track.path.startsWith("records/");
                    String[] name = net.minecraft.text.Text.translatable(disc ? "jukebox_song.minecraft." + track.path.substring(8) : track.path.replace('/', '.')).getString().split(" - ", 2);
                    songs.add(new Song(track.path, name[name.length - 1], name.length > 1 ? name[0] : one.artist, track.seconds, album));
                }
                all.add(album);
                Art.ahead(album.cover());
            }
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't read its list of songs", e);
        }
        albums = List.copyOf(all);
        Saved before = Kept.read(file, Saved.class);
        if (before != null) {
            saved = before;
            if (saved.repeat == null) saved.repeat = Repeat.OFF;
            if (saved.loved == null) saved.loved = new ArrayList<>();
            if (saved.albums == null) saved.albums = new ArrayList<>();
            if (saved.queue != null && queue.isEmpty()) {
                for (String path : saved.queue) if (song(path) instanceof Song song) queue.add(song);
                tidy = new ArrayList<>(queue);
                at = Within.of(saved.at, 0, Math.max(0, queue.size() - 1));
                position = queue.isEmpty() ? 0 : Within.of(saved.seconds, 0, queue.get(at).seconds);
            }
        }
        return albums;
    }

    /** By name, like everything in a library. */
    List<Song> songs() {
        List<Song> all = new ArrayList<>();
        for (Album album : albums()) all.addAll(album.songs);
        all.sort((a, b) -> a.title.compareToIgnoreCase(b.title));
        return all;
    }

    /** Jukeboxes leave out the letters that look like numbers. */
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ";

    /** What's on the key for a disc. */
    String letter(Album album) {
        return LETTERS.substring(Math.max(0, albums().indexOf(album))).substring(0, 1);
    }

    /** What one picks on a jukebox to hear a song, such as B7. */
    String code(Song song) {
        return letter(song.album) + (song.album.songs.indexOf(song) + 1);
    }

    private @Nullable Song song(String path) {
        for (Album album : albums()) for (Song song : album.songs) if (song.path.equals(path)) return song;
        return null;
    }

    List<Song> loved() {
        albums();
        List<Song> all = new ArrayList<>();
        for (String path : saved.loved) if (song(path) instanceof Song song) all.add(song);
        return all;
    }

    boolean loves(Song song) {
        return saved.loved.contains(song.path);
    }

    /** The newest one is the first. */
    void love(Song song) {
        if (!saved.loved.remove(song.path)) saved.loved.addFirst(song.path);
        save();
    }

    /** The ones that were played last. */
    List<Album> recent() {
        List<Album> all = new ArrayList<>();
        for (Album album : albums()) if (saved.albums.contains(album.id)) all.add(album);
        all.sort(java.util.Comparator.comparingInt(album -> saved.albums.indexOf(album.id)));
        return all;
    }

    // ---------------------------------------------------------------- what's playing

    /** The one that's playing or would go on, or null before the first one. */
    @Nullable Song song() {
        albums();
        return queue.isEmpty() ? null : queue.get(at);
    }

    @Override
    public App app() {
        return App.JUKEBOX;
    }

    @Override
    public @Nullable String title() {
        Song song = song();
        return song == null ? null : song.title;
    }

    @Override
    public String artist() {
        Song song = song();
        return song == null ? "" : song.artist;
    }

    @Override
    public double length() {
        Song song = song();
        return song == null ? 0 : song.seconds;
    }

    @Override
    public void cover(Canvas c, float x, float y, float size, float radius) {
        if (song() instanceof Song song) c.art(song.album.cover(), x, y, size, size, radius, Canvas.WHITE);
    }

    @Override
    public int color() {
        return song() instanceof Song song ? song.album.above : Canvas.WHITE;
    }

    @Override
    public boolean playing() {
        return playing;
    }

    @Override
    public double position() {
        return position;
    }

    @Override
    public boolean shows() {
        return playing || waits || stopped >= 0 && Util.getMeasuringTimeMs() - stopped < 5 * 60_000;
    }

    /** What comes after this one. */
    List<Song> next() {
        return queue.isEmpty() ? List.of() : List.copyOf(queue.subList(at + 1, queue.size()));
    }

    boolean shuffles() {
        return saved.shuffle;
    }

    Repeat repeat() {
        return saved.repeat;
    }

    void play(List<Song> songs, int from) {
        if (songs.isEmpty()) return;
        albums();
        tidy = new ArrayList<>(songs);
        queue = new ArrayList<>(songs);
        at = from;
        if (saved.shuffle) mix();
        begin(0);
    }

    /** All of them in any order. */
    void shuffle(List<Song> songs) {
        if (songs.isEmpty()) return;
        saved.shuffle = true;
        play(songs, (int) (Math.random() * songs.size()));
    }

    void shuffles(boolean on) {
        saved.shuffle = on;
        Song now = song();
        if (now != null) {
            if (on) mix();
            else {
                queue = new ArrayList<>(tidy);
                at = Math.max(0, queue.indexOf(now));
            }
        }
        save();
    }

    /** The one that's playing stays, and the others come after it in any order. */
    private void mix() {
        Song now = queue.remove(at);
        Collections.shuffle(queue);
        queue.addFirst(now);
        at = 0;
    }

    void again() {
        saved.repeat = Repeat.values()[(saved.repeat.ordinal() + 1) % 3];
        save();
    }

    /** Goes to one that comes later. */
    void jump(int further) {
        if (at + 1 + further >= queue.size()) return;
        at += 1 + further;
        begin(0);
    }

    @Override
    public void toggle() {
        if (playing) pause();
        else if (song() == null) {
            List<Song> all = songs();
            if (!all.isEmpty()) play(all, 0);
        } else begin(position);
    }

    void pause() {
        waits = false;
        if (!playing) return;
        playing = false;
        stopped = Util.getMeasuringTimeMs();
        end();
        save();
    }

    @Override
    public void skip() {
        if (song() == null) return;
        if (at + 1 < queue.size()) at++;
        else {
            at = 0;
            if (saved.repeat == Repeat.OFF) {
                position = 0;
                pause();
                return;
            }
        }
        start(0);
    }

    @Override
    public void rewind() {
        if (song() == null) return;
        if (position <= START && at > 0) at--;
        start(0);
    }

    void seek(double seconds) {
        Song song = song();
        if (song != null) start(Within.of(seconds, 0, Math.max(0, song.seconds - 0.5)));
    }

    /** Somewhere else in the songs, but it only makes a sound if it did before. */
    private void start(double seconds) {
        if (playing) begin(seconds);
        else position = seconds;
    }

    private void begin(double seconds) {
        lost = 0;
        waits = false;
        open(seconds);
        Album album = queue.get(at).album;
        saved.albums.remove(album.id);
        saved.albums.addFirst(album.id);
        while (saved.albums.size() > RECENT) saved.albums.removeLast();
        save();
    }

    private void open(double seconds) {
        end();
        playing = true;
        position = seconds;
        counted = 0;
        tune = new Tune(queue.get(at), seconds);
        speaker.play(tune);
    }

    private void end() {
        if (tune == null) return;
        tune.done = true;
        speaker.stop(tune);
        tune = null;
    }

    /**
     * Twenty times a second, also with the phone away.
     *
     * @param there whether there's a world to be in
     * @param hush  whether somebody's calling
     */
    void tick(boolean there, boolean hush, float loudness) {
        this.loudness = loudness;
        if (!there) {
            pause();
            return;
        }
        if (hush && playing) {
            pause();
            waits = true;
        } else if (!hush && waits) toggle();
        Tune now = tune;
        if (!playing || now == null) return;
        if (now.failed) {
            pause();
            return;
        }
        if (now.from < 0) return;
        long time = Util.getMeasuringTimeMs();
        if (counted == 0) position = now.from;
        else position += (time - counted) / 1000.0;
        counted = time;
        double seconds = now.song.seconds;
        if (position < seconds + 2 && (now.age < 20 || speaker.plays(now))) {
            if (now.age > 200) lost = 0;
            return;
        }
        if (position < seconds - 3) {
            // Something else stopped all sounds, like loading other resource packs.
            if (lost++ < 3) open(position);
            else pause();
            return;
        }
        if (saved.repeat == Repeat.ONE) open(0);
        else skip();
    }

    private void save() {
        saved.queue = queue.size() > QUEUE ? List.of() : queue.stream().map(Song::path).toList();
        saved.at = at;
        saved.seconds = position;
        Kept.write(file, saved);
    }

    // ---------------------------------------------------------------- the sound

    /** One song from some place on. */
    private final class Tune extends AbstractSoundInstance implements TickableSoundInstance {
        final Song song;
        private final double wanted;
        /** Where it really started, or -1 while the file is still being opened. */
        volatile double from = -1;
        volatile boolean failed;
        boolean done;
        int age;

        Tune(Song song, double from) {
            // This kind goes on behind the menu that stops the game, as a phone does.
            super(OPhone.id("music"), SoundCategory.UI, Random.create());
            this.song = song;
            wanted = from;
            relative = true;
            attenuationType = AttenuationType.NONE;
        }

        @Override
        public WeightedSoundSet getSoundSet(SoundManager manager) {
            sound = new Sound(Identifier.ofVanilla(song.path), ConstantFloatProvider.create(1), ConstantFloatProvider.create(1), 1, Sound.RegistrationType.FILE, true, false, 16);
            return new WeightedSoundSet(id, null);
        }

        @Override
        public CompletableFuture<AudioStream> getAudioStream(SoundLoader loader, Identifier file, boolean repeats) {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    InputStream in = speaker.open(file);
                    if (wanted < 0.1) {
                        AudioStream all = new OggAudioStream(in);
                        from = 0;
                        return all;
                    }
                    Skip rest = new Skip(in, wanted);
                    AudioStream some = new OggAudioStream(rest);
                    from = wanted;
                    return some;
                } catch (IOException | RuntimeException e) {
                    OPhone.LOG.warn("oPhone couldn't play {}", song.path, e);
                    failed = true;
                    throw new CompletionException(e);
                }
            }, Util.getDownloadWorkerExecutor());
        }

        @Override
        public float getVolume() {
            return loudness;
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
}
