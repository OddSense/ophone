package com.studiobing.ophone;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.studiobing.ophone.web.Web;
import net.fabricmc.fabric.api.client.sound.v1.FabricSoundInstance;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.AudioStream;
import net.minecraft.client.sound.OggAudioStream;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.TickableSoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The songs, without a sound: what would be heard is only looked at. */
class MusicTest {
    private static final Path ASSETS = Path.of(System.getProperty("user.home"), ".gradle/caches/fabric-loom/assets");
    private static JsonObject index;

    static synchronized InputStream asset(String path) throws IOException {
        if (index == null) index = JsonParser.parseString(Files.readString(ASSETS.resolve("indexes/1.21.11-29.json"))).getAsJsonObject().getAsJsonObject("objects");
        if (!index.has(path)) throw new IOException("There's no " + path);
        String hash = index.getAsJsonObject(path).get("hash").getAsString();
        return Files.newInputStream(ASSETS.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash));
    }

    /** Opens the songs like the game does and then says nothing. */
    static final class Quiet implements Music.Speaker {
        final List<String> heard = new ArrayList<>();
        TickableSoundInstance now;
        AudioStream stream;
        boolean over;

        @Override
        public InputStream open(Identifier file) throws IOException {
            return asset(file.getNamespace() + "/" + file.getPath());
        }

        @Override
        public void play(TickableSoundInstance song) {
            over = false;
            now = song;
            song.getSoundSet(null);
            Sound sound = song.getSound();
            assertTrue(sound.isStreamed());
            heard.add(sound.getIdentifier().getPath().replaceAll(".*/", ""));
            stream = ((FabricSoundInstance) song).getAudioStream(null, sound.getLocation(), false).join();
        }

        @Override
        public void stop(TickableSoundInstance song) {
            assertTrue(song.isDone());
            if (now == song) now = null;
        }

        @Override
        public boolean plays(TickableSoundInstance song) {
            return now == song && !over;
        }

        String last() {
            return heard.isEmpty() ? "" : heard.getLast();
        }
    }

    private static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (OggAudioStream stream = new OggAudioStream(in)) {
            ByteBuffer read = stream.readAll();
            byte[] some = new byte[read.remaining()];
            read.get(some);
            out.write(some);
        }
        return out.toByteArray();
    }

    /** From anywhere in a song it's exactly the same as after listening to all of it up to there. */
    @Test
    void skipping() throws IOException {
        for (String song : new String[]{"music/game/key", "records/11", "music/game/creative/aria_math", "records/pigstep", "music/game/yakusoku"}) {
            String path = "minecraft/sounds/" + song + ".ogg";
            byte[] whole = all(asset(path));
            int frame, rate;
            try (OggAudioStream one = new OggAudioStream(asset(path))) {
                frame = one.getFormat().getFrameSize();
                rate = (int) one.getFormat().getSampleRate();
            }
            double length = whole.length / (double) frame / rate;
            for (double from : new double[]{0.4, 7, length / 2, length - 3, length - 0.3}) {
                long before = System.nanoTime();
                Skip rest = new Skip(asset(path), from);
                OggAudioStream opened = new OggAudioStream(rest);
                ByteBuffer first = opened.read(8192);
                long took = (System.nanoTime() - before) / 1_000_000;
                double start = rest.start();
                assertTrue(first.remaining() > 0 || from > length - 1, song + " from " + from);
                assertTrue(start <= from && start > from - 2, song + " from " + from + " starts at " + start);
                byte[] some = all(new Skip(asset(path), from));
                int at = (int) Math.round(start * rate) * frame, different = 0, count = 0;
                // The first few are made of what was before.
                int warm = 8192 * frame, late = whole.length - at - some.length;
                for (int i = warm; i + 1 < some.length; i += 2) {
                    int j = whole.length - some.length + i;
                    int a = (short) (some[i] & 255 | some[i + 1] << 8), b = (short) (whole[j] & 255 | whole[j + 1] << 8);
                    count++;
                    if (Math.abs(a - b) > 1) different++;
                }
                System.out.printf("%s from %.1f: starts at %.2f after %d ms, %d bytes off, %d of %d samples different%n", song, from, start, took, late, different, count);
                // In the last page, where it ends says nothing about where it starts.
                if (from < length - 1) assertEquals(0, different, song + " from " + from);
                assertTrue(Math.abs(late) < 8192 * frame, song + " from " + from + " is shifted by " + late);
            }
        }
    }

    /** Each card has its own letter and number, and each of the game's discs its own colors. */
    @Test
    void cards() throws Exception {
        Studio.open();
        Music music = new Music(Path.of("build/none.json"));
        java.util.Set<String> codes = new java.util.HashSet<>();
        for (Music.Song song : music.songs()) {
            assertTrue(codes.add(music.code(song)), music.code(song));
            assertTrue(music.code(song).matches("[A-HJ-NP-Z][1-9]\\d?"), music.code(song));
            assertEquals(song.path().startsWith("records/"), Jukebox.of(song).cover() == null, song.path());
        }
        assertEquals("A1", music.code(music.albums().getFirst().songs().getFirst()));
        for (int color : new int[]{0xFF210E26, 0xFF0C0C0E, 0xFFFFD6E3, 0xFF6FAA5B}) {
            int light = Jukebox.bright(color);
            assertEquals(255, Math.max(light >> 16 & 255, Math.max(light >> 8 & 255, light & 255)), "a light is bright");
        }
    }

    private void tab(int which) throws Exception {
        finger.click(Canvas.X + 4 + (Canvas.WIDTH - 8) * (which + 0.5F) / 5, Canvas.BOTTOM - 10);
        finger.pause(250);
    }

    private Phone phone;
    private Finger finger;
    private Quiet quiet;
    private boolean calls;

    private void until(String what, int seconds, BooleanSupplier done) throws Exception {
        finger.until(what, seconds, () -> {
            phone.music.tick(true, calls, 0.5F);
            return done.getAsBoolean();
        });
    }

    private void listen(int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        until("time passes", 60, () -> System.nanoTime() > end);
    }

    private String song() {
        return phone.music.song() == null ? "none" : phone.music.song().title();
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void app() throws Exception {
        Studio.open();
        new Stage(null, false);
        Path folder = Files.createTempDirectory("ophone-music");
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        phone = new Phone(settings, new Web(folder, settings, List.of()), new Photos(folder.resolve("photos")), Voice.NONE);
        phone.enter(folder.resolve("world"));
        phone.music.speaker = quiet = new Quiet();
        finger = new Finger(phone, "music");
        Music music = phone.music;

        assertEquals(86, music.songs().size());
        for (Music.Song song : music.songs()) assertFalse(song.title().contains("."), "no name for " + song.path());
        assertEquals("C418", music.albums().getFirst().songs().getFirst().artist());
        finger.icon(App.JUKEBOX);
        finger.pause(500);
        finger.draw("home");
        assertFalse(music.playing());

        // Everything the keys at the bottom lead to, and an artist.
        tab(1);
        finger.draw("songs");
        tab(3);
        finger.draw("favorites");
        tab(2);
        finger.draw("artists");
        finger.click(Canvas.X + 30, 36);
        finger.pause(200);
        finger.draw("artist");
        finger.click(Canvas.X + 8, Canvas.TOP + 6);
        finger.pause(200);
        assertEquals(App.JUKEBOX, finger.app());

        // To a disc, and down to its end.
        tab(0);
        finger.hover(Canvas.X + 20, 82);
        finger.draw("lifted");
        finger.click(Canvas.X + 20, 82);
        finger.pause(200);
        finger.draw("album");
        finger.click(Canvas.X + 30, 107);
        assertEquals("Key", song());
        assertTrue(music.playing());
        assertEquals("key", quiet.last());
        assertTrue(phone.plays());
        listen(1200);
        assertEquals(1.2, music.position(), 0.35);
        finger.drag(Canvas.MIDDLE, 115, Canvas.MIDDLE, 60, 0);
        finger.draw("album-playing");
        tab(0);
        finger.draw("home-playing");

        // The song on a page of its own, by pulling the small one up.
        finger.pull(Canvas.X + 25, 135, Canvas.X + 25, 80);
        finger.draw("pulled");
        finger.release(Canvas.X + 25, 80);
        listen(700);
        finger.draw("song");
        finger.click(Canvas.MIDDLE + 20, 124);
        assertEquals("Subwoofer Lullaby", song());
        finger.draw("changing");
        finger.click(Canvas.MIDDLE - 20, 124);
        assertEquals("Key", song(), "it had just started");
        finger.click(Canvas.X + 5 + 31, 106);
        listen(100);
        assertEquals(30, music.position(), 2.5, "the middle of a minute");
        finger.click(Canvas.MIDDLE - 20, 124);
        listen(100);
        assertEquals("Key", song());
        assertTrue(music.position() < 1.5, "the start of the same one");
        finger.drag(Canvas.X + 20, 137, Canvas.RIGHT - 12, 137, 0);
        assertEquals(1, settings.volume(), 0.02);
        finger.drag(Canvas.X + 20, 137, Canvas.MIDDLE, 137, 0);
        assertEquals(0.5, settings.volume(), 0.05);
        finger.click(Canvas.RIGHT - 9, 93);
        assertTrue(music.loves(music.song()));
        finger.click(Canvas.MIDDLE, 124);
        assertFalse(music.playing());
        assertNull(quiet.now);
        finger.pause(500);
        finger.draw("song-paused");
        finger.click(Canvas.MIDDLE, 124);
        assertTrue(music.playing());

        // What comes next, in order and mixed up.
        finger.click(Canvas.MIDDLE + 21, 148);
        listen(400);
        finger.draw("next");
        List<Music.Song> before = music.next();
        assertEquals(13, before.size());
        finger.click(Canvas.MIDDLE - 21, 148);
        assertTrue(music.shuffles());
        assertEquals(13, music.next().size());
        assertFalse(before.equals(music.next()));
        assertEquals("Key", song(), "goes on");
        finger.click(Canvas.MIDDLE - 21, 148);
        assertEquals(before, music.next());
        finger.click(Canvas.MIDDLE, 65);
        assertEquals("Living Mice", song(), "the second one in the list");
        finger.click(Canvas.MIDDLE, 148);
        assertEquals(Music.Repeat.ALL, music.repeat());
        finger.click(Canvas.MIDDLE, 148);
        assertEquals(Music.Repeat.ONE, music.repeat());
        listen(100);
        finger.draw("next-one");

        // At its end it starts again, and without that the next one does.
        music.seek(music.song().seconds() - 0.6);
        int heard = quiet.heard.size();
        long tick = System.nanoTime();
        until("the end", 10, () -> {
            for (int i = 0; i < 2 && quiet.now != null; i++) quiet.now.tick();
            quiet.over = quiet.heard.size() == heard && System.nanoTime() - tick > 1_200_000_000L;
            return quiet.heard.size() > heard;
        });
        assertEquals("living_mice", quiet.last());
        music.again();
        assertEquals(Music.Repeat.OFF, music.repeat());
        music.skip();
        assertEquals("Haggstrom", song());
        // A call has the word, and then it goes on.
        calls = true;
        listen(100);
        assertFalse(music.playing());
        calls = false;
        listen(100);
        assertTrue(music.playing());

        // Down again, and it goes on everywhere else.
        finger.drag(Canvas.MIDDLE, 30, Canvas.MIDDLE, 130, 0);
        listen(600);
        finger.draw("mini");
        finger.click(Canvas.RIGHT - 9, Canvas.BOTTOM - 10);
        listen(200);
        finger.draw("search");
        finger.click(Canvas.MIDDLE, Canvas.LARGE + 5);
        finger.type("sw");
        listen(200);
        finger.draw("found");
        finger.click(Canvas.X + 30, Canvas.LARGE + 20);
        assertEquals("Sweden", song());
        // By what's on its card, which is one of the game's own discs.
        phone.page().back();
        finger.click(Canvas.MIDDLE, Canvas.LARGE + 5);
        finger.type("h5");
        listen(200);
        finger.draw("picked");
        finger.click(Canvas.X + 30, Canvas.LARGE + 20);
        assertEquals("records/relic", music.song().path());
        listen(900);
        finger.draw("mini-disc");
        finger.click(Canvas.X + 25, 135);
        listen(900);
        // The list of what's next was still there.
        finger.click(Canvas.MIDDLE + 21, 148);
        listen(300);
        finger.draw("song-disc");
        finger.drag(Canvas.MIDDLE, 30, Canvas.MIDDLE, 130, 0);
        listen(500);
        music.play(music.songs(), music.songs().stream().map(Music.Song::title).toList().indexOf("Sweden"));
        finger.line();
        listen(700);
        finger.draw("island");
        finger.click(Canvas.MIDDLE, Canvas.Y + 6);
        listen(500);
        assertEquals(App.JUKEBOX, finger.app());
        finger.line();
        finger.drag(Canvas.RIGHT - 8, Canvas.Y + 5, Canvas.RIGHT - 8, 120, 0);
        listen(600);
        finger.draw("controls");
        finger.click(Controls.LEFT + 2 * Controls.STEP + 13.9F, Controls.TOP + 23.2F);
        assertFalse(music.playing());
        finger.click(Controls.LEFT + 2 * Controls.STEP + 13.9F, Controls.TOP + 23.2F);
        assertTrue(music.playing());
        phone.shade.over = Shade.Over.NONE;
        phone.notices.post(App.MESSAGES, "Mia", "Mia", "hi", () -> {
        });
        phone.notices.hide();
        finger.lock();
        listen(300);
        finger.draw("lock");
        finger.click(Canvas.MIDDLE, 124);
        assertFalse(music.playing());
        assertTrue(phone.locked());
        finger.click(Canvas.X + 30, 101);
        assertEquals(App.JUKEBOX, finger.app());
        assertFalse(phone.locked());

        // The next time it knows what was on.
        Music next = new Music(settings.folder().resolve("music.json"));
        assertEquals("Sweden", next.song().title());
        assertFalse(next.playing());
        assertEquals("Key", next.loved().getFirst().title());
        assertEquals("alpha", next.recent().getFirst().id());
    }
}
