package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Songs on a music site go on while its app is closed, and the phone's own buttons work with them. The site is a made-up one that nobody can hear. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class SongTest {
    /** Its player isn't on the page, like on some real ones. */
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><title>Made up - Spotify</title><body style="margin:0;background:#1b3a5c;height:100vh;color:#fff;font:30px sans-serif">
        <p id=t>Tap</p><script>
        const all=[['Paper Boats','Noor and Kai'],['Lantern Street','Makena'],['Low Tide','Efe']];let at=0;const a=new Audio('/tone.wav');
        const show=()=>{t.textContent=all[at][0];navigator.mediaSession.metadata=new MediaMetadata({title:all[at][0],artist:all[at][1],artwork:[{src:'/small.png',sizes:'60x60'},{src:'/large.png',sizes:'544x544'}]})};
        const go=by=>{at=(at+by+3)%3;a.currentTime=0;show();a.play()};
        const m=navigator.mediaSession;m.setActionHandler('nexttrack',()=>go(1));m.setActionHandler('previoustrack',()=>go(-1));m.setActionHandler('play',()=>a.play());m.setActionHandler('pause',()=>a.pause());
        onclick=()=>go(0)</script>""";
    private static final String FILM = "<!doctype html><title>Film</title><body style='margin:0;height:100vh'><audio id=a src=/tone.wav loop></audio><script>onclick=()=>a.play()</script>";

    /** A minute of something very quiet, which only ever plays in a browser without sound. */
    private static byte[] tone() {
        int count = 8000 * 60;
        ByteBuffer to = ByteBuffer.allocate(44 + count * 2).order(ByteOrder.LITTLE_ENDIAN);
        to.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + count * 2).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
            .putInt(8000).putInt(16000).putShort((short) 2).putShort((short) 16).put("data".getBytes(StandardCharsets.US_ASCII)).putInt(count * 2);
        for (int i = 0; i < count; i++) to.putShort((short) (Math.sin(i * 0.3) * 60));
        return to.array();
    }

    private Phone phone;
    private Finger finger;

    /** What the game does twenty times a second. */
    private void tick() {
        try {
            var music = Phone.class.getDeclaredMethod("music", MinecraftClient.class);
            music.setAccessible(true);
            music.invoke(phone, MinecraftClient.getInstance());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void until(String what, BooleanSupplier done) throws Exception {
        finger.until(what, 12, () -> {
            tick();
            return done.getAsBoolean();
        });
    }

    private void pause(int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        finger.until("time passes", 60, () -> {
            tick();
            return System.nanoTime() > end;
        });
    }

    private void open(App app, String address) throws Exception {
        phone.home.install(app);
        finger.pause(200);
        for (int i = 0; i < 200 && phone.home.arrived(app) < 1; i++) finger.pause(50);
        phone.open(app);
        finger.until("a site is there", 40, () -> phone.web.url().startsWith("http"));
        // The real site may still be on its way, and then it takes the place back.
        for (int i = 0; i < 5; i++) {
            phone.web.go(address);
            finger.pause(2000);
            if (phone.web.url().equals(address)) break;
        }
        assertEquals(address, phone.web.url());
        finger.click(Canvas.MIDDLE, 90);
    }

    @Test
    void goesOn() throws Exception {
        byte[] tone = tone();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool(run -> {
            Thread thread = new Thread(run);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            byte[] answer = path.equals("/tone.wav") ? tone : (path.equals("/film") ? FILM : PAGE).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", path.equals("/tone.wav") ? "audio/wav" : "text/html");
            exchange.sendResponseHeaders(200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
        String here = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        Studio.open();
        new Stage(null, false);
        Path folder = Files.createTempDirectory("ophone-songs");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Settings settings = new Settings(folder.resolve("ophone.json"));
        // Without that it first asks whether somebody wants to sign in.
        for (Site site : List.of(Site.SPOTIFY, Site.YTMUSIC, Site.TUBI)) settings.linked(site, true);
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(folder.resolve("photos")), Voice.NONE);
        phone.music.speaker = new MusicTest.Quiet();
        finger = new Finger(phone, "songs");
        try {
            assertSame(phone.music, phone.player());
            open(App.SPOTIFY, here);
            until("it plays", () -> phone.web.sings());
            pause(1500);
            Player player = phone.player();
            assertEquals(App.SPOTIFY, player.app());
            assertEquals("Paper Boats", player.title());
            assertEquals("Noor and Kai", player.artist());
            assertEquals(60, player.length(), 0.2);
            assertTrue(player.position() > 1 && player.position() < 12, "at " + player.position());
            assertTrue(player.skips() && player.rewinds());
            assertEquals(here + "large.png", phone.web.song().cover());
            assertFalse(phone.web.loud());
            assertTrue(phone.plays(), "the game's own music waits");

            // Closed.
            double before = player.position();
            phone.home();
            pause(2500);
            assertTrue(player.playing());
            assertTrue(player.position() > before + 2, "it goes on");
            finger.draw("island");
            player.skip();
            until("the next song", () -> "Lantern Street".equals(player.title()));
            assertTrue(player.position() < 3, "from the start");
            player.rewind();
            until("the one before", () -> "Paper Boats".equals(player.title()));

            // The buttons on the lock screen, with the finger.
            finger.lock();
            finger.draw("lock");
            float play = LockScreen.KEYS - 4 - MusicPage.CARD + 30;
            finger.click(Canvas.MIDDLE, play);
            assertFalse(player.playing(), "right away");
            pause(1500);
            assertFalse(player.playing(), "and the site says so too");
            assertTrue(player.shows());
            finger.draw("lock-paused");
            // Asleep, and still ready to go on.
            phone.web.awake(false);
            pause(700);
            phone.web.awake(true);
            pause(700);
            assertFalse(player.playing());
            finger.click(Canvas.MIDDLE, play);
            until("it plays again", player::playing);
            pause(1800);
            assertTrue(player.playing());
            phone.web.awake(false);
            pause(1500);
            assertTrue(player.playing(), "with the phone put away");
            phone.web.awake(true);
            phone.unlock();

            // A call, for which the phone would do this twenty times a second.
            phone.web.hold(true);
            finger.pause(1200);
            assertFalse(player.playing());
            assertTrue(phone.web.holds());
            phone.web.hold(true);
            finger.pause(300);
            phone.web.hold(false);
            until("it goes on after the call", player::playing);
            pause(1500);
            assertTrue(player.playing());

            phone.shade.over = Shade.Over.CONTROLS;
            pause(800);
            finger.draw("controls");
            phone.shade.over = Shade.Over.NONE;

            // The phone's own songs.
            phone.music.play(phone.music.songs(), 0);
            pause(1500);
            assertFalse(phone.web.sings(), "one at a time");
            assertSame(phone.music, phone.player());
            assertTrue(phone.music.playing());
            open(App.YTMUSIC, here);
            until("the other site plays", () -> phone.web.sings());
            pause(1200);
            assertFalse(phone.music.playing());
            assertEquals(App.YTMUSIC, phone.player().app());

            // The first site again, which stops the second one.
            phone.open(App.SPOTIFY);
            pause(1000);
            finger.click(Canvas.MIDDLE, 90);
            until("the first one plays", () -> phone.player().app() == App.SPOTIFY && phone.web.sings());
            pause(1500);
            assertEquals(App.SPOTIFY, phone.player().app(), "and stays the only one");

            // A video.
            open(App.TUBI, here + "film");
            until("the video", () -> phone.web.loud());
            pause(1200);
            assertFalse(phone.web.sings(), "a video stops it");
            assertTrue(phone.web.loud(), "and goes on");
            phone.player().toggle();
            until("the song", () -> phone.web.sings());
            pause(1200);
            assertTrue(phone.web.sings());
            assertFalse(phone.web.loud(), "and the other way around");

            // Gone for good.
            phone.end(App.SPOTIFY);
            pause(600);
            assertNull(phone.web.song());
            assertSame(phone.music, phone.player());
        } finally {
            phone.web.close();
            server.stop(0);
        }
    }

    /** The real one as a guest, who hears a part of every song. Its cover has to come from the internet. */
    @Test
    void spotify() throws Exception {
        Studio.open();
        new Stage(null, false);
        Path folder = Files.createTempDirectory("ophone-spotify");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(folder.resolve("photos")), Voice.NONE);
        phone.music.speaker = new MusicTest.Quiet();
        finger = new Finger(phone, "spotify");
        try {
            phone.open(App.SPOTIFY);
            finger.pause(700);
            finger.draw("store");
            phone.home.install(App.YTMUSIC);
            phone.home.install(App.SPOTIFY);
            finger.pause(200);
            for (int i = 0; i < 200 && (phone.home.arrived(App.SPOTIFY) < 1 || phone.home.arrived(App.YTMUSIC) < 1); i++) finger.pause(50);
            phone.home();
            finger.pause(700);
            finger.draw("home");
            phone.open(App.SPOTIFY);
            finger.pause(900);
            finger.draw("first");
            finger.click(Canvas.MIDDLE, 139 + 3);
            finger.until("the site", 40, () -> phone.web.url().startsWith("https://open.spotify.com"));
            String album = "https://open.spotify.com/album/4LH4d3cOWNNsVw41Gqt2kv";
            phone.web.go(album);
            finger.until("the album", 30, () -> phone.web.url().equals(album));
            finger.pause(6000);
            finger.click(Canvas.X + 0.891F * Canvas.WIDTH, Canvas.TOP + 66);
            until("it plays", () -> phone.web.sings());
            pause(2500);
            finger.draw("plays");
            assertEquals("Speak to Me", phone.player().title());
            assertEquals("Pink Floyd", phone.player().artist());
            phone.home();
            var cover = SitePlayer.class.getDeclaredField("picture");
            cover.setAccessible(true);
            until("the cover", () -> {
                try {
                    return cover.get(phone.player()) != null;
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            });
            pause(700);
            finger.draw("closed");
            finger.lock();
            finger.draw("lock");
            assertTrue(phone.player().playing());
        } finally {
            phone.web.close();
        }
    }

    @Test
    void covers() throws Exception {
        var wide = new java.awt.image.BufferedImage(1280, 720, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g = wide.createGraphics();
        g.setColor(new java.awt.Color(0x2040C0));
        g.fillRect(280, 0, 720, 720);
        g.dispose();
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(wide, "png", out);
        try (var square = SitePlayer.square(out.toByteArray())) {
            assertEquals(256, square.getWidth());
            assertEquals(256, square.getHeight());
            for (int at : new int[]{0, 128, 255}) assertEquals(0xFF2040C0, square.getColorArgb(at, at), "only the middle of it");
            assertTrue(Faces.strongest(square) != 0);
        }
        var small = new java.awt.image.BufferedImage(60, 60, java.awt.image.BufferedImage.TYPE_INT_RGB);
        out.reset();
        javax.imageio.ImageIO.write(small, "png", out);
        try (var square = SitePlayer.square(out.toByteArray())) {
            assertEquals(0xFF000000, square.getColorArgb(200, 13));
            assertEquals(0, Faces.strongest(square), "black isn't a color");
        }
    }
}
