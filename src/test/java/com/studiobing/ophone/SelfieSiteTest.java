package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** From a website that wants the camera, over the question on the phone, to the player's own face on that website. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class SelfieSiteTest {
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><body style="margin:0;background:#fff"><video id=v autoplay muted playsinline style="width:414px;height:552px;background:#f0f"></video>
        <button id=b style="position:fixed;left:0;top:560px;width:414px;height:120px;font-size:40px">Camera</button>
        <script>b.onclick=async()=>{try{v.srcObject=await navigator.mediaDevices.getUserMedia({video:true})}catch(e){document.body.style.background='#000'}}</script>""";

    private static int color(BufferedImage image, float x, float y) {
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        Vector2f at = pose.show(pose.turn(), x, y, 0);
        return image.getRGB((int) at.x, (int) at.y);
    }

    @Test
    void faceOnTheSite() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = PAGE.getBytes();
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        Studio.open();
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        Path folder = Files.createTempDirectory("ophone-selfie");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        Phone phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(folder.resolve("photos")), Voice.NONE);
        try {
            Finger finger = new Finger(phone, "selfie");
            String skin = System.getProperty("skin");
            Stage stage = new Stage(skin == null ? null : Path.of(skin), false);
            stage.move(12, Stage.ground(12, 14) + 1, 14, 200);
            finger.icon(App.GOOGLE);
            String address = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            finger.until("a site is there", 40, () -> phone.web.url().startsWith("http"));
            phone.web.go(address);
            finger.until("the page", 20, () -> phone.web.url().equals(address));
            finger.pause(1500);
            // Below the video.
            finger.click(Canvas.MIDDLE, Canvas.TOP + 620F / Web.WIDTH * Canvas.WIDTH);
            finger.until("the phone asks", 8, phone::asked);
            finger.pause(300);
            finger.draw("question");
            assertFalse(phone.web.filming());
            finger.click(55, 97);
            assertFalse(phone.asked(), "answered with a tap on Allow");
            finger.until("it films", 8, () -> phone.web.filming(Site.GOOGLE));
            finger.pause(5000);
            BufferedImage image = finger.draw("site");
            // The sky is above the head, and it's brighter and bluer than the ground.
            float top = Canvas.TOP + 12, low = Canvas.TOP + 88;
            int sky = color(image, Canvas.X + 6, top), ground = color(image, Canvas.X + 6, low);
            System.out.printf("LIVE selfie: %06x above and %06x below%n", sky & 0xFFFFFF, ground & 0xFFFFFF);
            assertTrue((sky & 255) > 150 && (sky & 255) > (ground & 255), "upside down, or nothing there");

            // Not while the phone is put away.
            finger.set("where", Phone.Where.AWAY);
            finger.pause(1500);
            finger.close();
            finger.draw("again");
            phone.allow(Site.GOOGLE, Web.Wish.CAMERA, false);
            finger.until("it's off", 5, () -> !phone.web.filming());
            Stage.leave();
        } finally {
            phone.web.close();
            server.stop(0);
        }
    }
}
