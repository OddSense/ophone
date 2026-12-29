package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A website asks for a video and gets one of the phone's as an .mp4, and one from outside comes into the library. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class FilmSiteTest {
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><body style="margin:0;background:#fff">
        <button onclick="a.click()" style="position:fixed;left:0;top:100px;width:414px;height:150px;font-size:40px">Video</button>
        <button onclick="b.click()" style="position:fixed;left:0;top:300px;width:414px;height:150px;font-size:40px">Photo</button>
        <input id=a type=file accept="video/mp4,video/quicktime" style="display:none"><input id=b type=file accept="image/*" style="display:none">
        <video id=v muted autoplay loop style="position:fixed;left:107px;top:470px;height:300px"></video>
        <script>a.onchange=()=>{const f=a.files[0];v.onloadeddata=()=>fetch('/got?'+[f.name,f.type,f.size,v.videoWidth,v.videoHeight,v.duration.toFixed(1)].join(','));v.onerror=()=>fetch('/got?broken');v.src=URL.createObjectURL(f)}</script>""";

    @Test
    void given() throws Exception {
        AtomicReference<String> got = new AtomicReference<>("");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            if (exchange.getRequestURI().getPath().equals("/got")) got.set(exchange.getRequestURI().getQuery());
            byte[] page = PAGE.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        Studio.open();
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        Path folder = Files.createTempDirectory("ophone-films");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Path photos = folder.resolve("photos"), film = photos.resolve("2026-12-28_10.00.00.mov");
        Files.createDirectories(photos);
        LibraryTest.film(film, 3, 1);
        javax.imageio.ImageIO.write(LibraryTest.view(3, 600, 800), "png", photos.resolve("2026-12-27_10.00.00.png").toFile());
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        Phone phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(photos), Voice.NONE);
        phone.music.speaker = new MusicTest.Quiet();
        try {
            Finger finger = new Finger(phone, "film-site");
            finger.icon(App.GOOGLE);
            String address = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            finger.until("a site is there", 40, () -> phone.web.url().startsWith("http"));
            phone.web.go(address);
            finger.until("the page", 20, () -> phone.web.url().equals(address));
            finger.pause(1500);
            finger.click(Canvas.MIDDLE, Canvas.TOP + 375F / Web.WIDTH * Canvas.WIDTH);
            finger.until("Photos opens", 10, () -> finger.app() == App.PHOTOS);
            finger.pause(500);
            Grid grid = (Grid) LibraryTest.get(phone.page(), "library");
            finger.draw("photos");
            assertEquals(1, grid.all().size());
            phone.back();
            finger.pause(700);
            assertEquals(App.GOOGLE, finger.app());
            finger.click(Canvas.MIDDLE, Canvas.TOP + 175F / Web.WIDTH * Canvas.WIDTH);
            finger.until("Photos opens again", 10, () -> finger.app() == App.PHOTOS);
            finger.pause(500);
            finger.draw("videos");
            assertEquals(2, grid.all().size());
            float[] place = grid.place(film);
            finger.click(place[0] + 8, place[1] + 8);
            finger.pause(300);
            assertEquals(App.GOOGLE, finger.app());
            finger.draw("preparing");
            finger.until("the site has it", 30, () -> !got.get().isEmpty());
            System.out.println("LIVE given: " + got.get());
            assertTrue(got.get().startsWith("2026-12-28_10.00.00.mp4,video/mp4,"), got.get());
            assertTrue(got.get().endsWith(",360,640,3.0"), got.get());
            finger.pause(1500);
            finger.draw("given");

            // One from outside, which is the same one again here.
            Path mp4 = photos.resolve("mp4").resolve("2026-12-28_10.00.00.mp4"), other = folder.resolve("Holiday.mp4");
            Files.copy(mp4, other);
            int before = phone.photos.all().size();
            phone.photos.bring(List.of(other));
            finger.until("it's in the library", 40, () -> phone.photos.all().size() > before);
            Path added = phone.photos.all().getFirst();
            assertTrue(Photos.video(added));
            assertTrue(phone.photos.facts.of(added).imported);
            assertEquals(3000, phone.photos.facts.of(added).length, 60);
            assertEquals(Web.State.FINE, phone.web.state());
        } finally {
            phone.web.close();
            server.stop(0);
        }
    }
}
