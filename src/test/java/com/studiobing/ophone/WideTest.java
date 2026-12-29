package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Arm;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A sideways video goes on at the side of the window, and comes back from there. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class WideTest {
    /** A wide video that's another color twice a second, and fills the screen when it's tapped. */
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><body style="margin:0"><video id=v autoplay muted playsinline style="width:100vw;height:100vh;background:#000"></video>
        <script>const c=document.createElement('canvas');c.width=640;c.height=360;const p=c.getContext('2d');let n=0;
        setInterval(()=>{p.fillStyle=Math.floor(n++/10)%2?'#ff2020':'#2020ff';p.fillRect(0,0,640,360)},50);
        v.srcObject=c.captureStream(20);v.play();v.onclick=()=>v.requestFullscreen()</script>""";

    /** The color in the middle of the turned glass. */
    private static int middle(BufferedImage image, Pose pose) {
        Vector2f at = pose.show(pose.turn(), Canvas.MIDDLE, 86, 0);
        return image.getRGB((int) at.x, (int) at.y);
    }

    private static boolean red(int color) {
        return (color >> 16 & 255) > 150 && (color & 255) < 100;
    }

    private static boolean blue(int color) {
        return (color >> 16 & 255) < 100 && (color & 255) > 150;
    }

    /** Whether both colors come by, so it's really playing. */
    private static void plays(Finger finger, Pose pose, String save) throws Exception {
        boolean[] seen = new boolean[2];
        for (int i = 0; i < 80 && !(seen[0] && seen[1]); i++) {
            int color = middle(finger.draw(i == 0 ? save : null), pose);
            seen[0] |= red(color);
            seen[1] |= blue(color);
        }
        assertTrue(seen[0] && seen[1], "stands still at " + save);
    }

    @Test
    void atTheSide() throws Exception {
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
        Path folder = Files.createTempDirectory("ophone-wide");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        Phone phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(folder.resolve("photos")), Voice.NONE);
        try {
            Finger finger = new Finger(phone, "wide");
            finger.icon(App.GOOGLE);
            String address = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            finger.until("a site is there", 40, () -> phone.web.url().startsWith("http"));
            phone.web.go(address);
            finger.until("the video's page", 20, () -> phone.web.url().equals(address));
            finger.pause(1500);
            finger.click(Canvas.MIDDLE, 80);
            finger.until("it turns", 8, phone::sideways);
            finger.pause(1500);
            plays(finger, Pose.wide(Finger.WIDTH, Finger.HEIGHT), "up-close");

            // What the game does to a menu that closes, which Escape and a click next to the phone both do.
            finger.screen.removed();
            assertEquals(Phone.Where.HAND, finger.where());
            finger.pause(1200);
            assertTrue(phone.sideways(), "it's still turned");
            plays(finger, Pose.handWide(Finger.WIDTH, Finger.HEIGHT, MinecraftClient.getInstance().options.getMainArm().getValue() == Arm.RIGHT ? -1 : 1), "at-the-side");

            finger.close();
            assertTrue(phone.sideways());
            plays(finger, Pose.wide(Finger.WIDTH, Finger.HEIGHT), "back");
            finger.rightClick();
            finger.until("upright", 6, () -> !phone.sideways());
            assertEquals(App.GOOGLE, finger.app());
            finger.screen.removed();
            finger.pause(800);
            assertFalse(phone.sideways());
            finger.draw("upright");
        } finally {
            phone.web.close();
            server.stop(0);
        }
    }
}
