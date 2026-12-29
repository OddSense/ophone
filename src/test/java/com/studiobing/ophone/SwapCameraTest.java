package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import org.joml.Vector2f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.io.File;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The buttons for the camera while a website films: to the other one, and closer. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class SwapCameraTest {
    /** Films right away, has a button of its own to flip, and a wide video to tap on. */
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><body style="margin:0;background:#313338"><video id=v autoplay muted playsinline style="width:414px;height:552px;background:#111"></video>
        <button id=b style="position:fixed;left:0;top:560px;width:200px;height:100px;font-size:30px">Flip</button><video id=w muted playsinline style="position:fixed;left:210px;top:560px;width:200px;height:112px;background:#050"></video>
        <script>let way='user';const go=async()=>{for(const t of v.srcObject?v.srcObject.getTracks():[])t.stop();v.srcObject=await navigator.mediaDevices.getUserMedia({video:{facingMode:way}})};go();
        b.onclick=()=>{way=way==='user'?'environment':'user';go()};
        const c=document.createElement('canvas');c.width=640;c.height=360;const p=c.getContext('2d');setInterval(()=>{p.fillStyle='#204060';p.fillRect(0,0,640,360)},50);w.srcObject=c.captureStream(20);w.play();w.onclick=()=>w.requestFullscreen()</script>""";
    private static final float SWAP_X = Canvas.RIGHT - 8, SWAP_Y = Canvas.Y + 28, ZOOM_Y = SWAP_Y + 10.5F;

    @AfterEach
    void dark() {
        Canvas.dress(true);
    }

    /** With the mouse at a place on the phone. */
    private static void look(Phone phone, Pose pose, float x, float y, String name) throws Exception {
        Vector2f at = pose.show(pose.turn(), x, y, 0);
        BufferedImage image = Studio.draw(Finger.WIDTH / Finger.SCALE, Finger.HEIGHT / Finger.SCALE, Finger.SCALE, 0xFF7FA6C9, context -> {
            for (int i = 0; i < 2; i++) phone.draw(context, at.x, at.y);
        });
        String folder = System.getProperty("pictures");
        if (folder != null) Studio.save(image, new File(folder, "swap-" + name + ".png"));
    }

    @Test
    void swapsAndZooms() throws Exception {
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
        Path folder = Files.createTempDirectory("ophone-swap");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Settings settings = new Settings(folder.resolve("ophone.json"));
        settings.allow(Site.GOOGLE, Web.Wish.CAMERA, true);
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        Phone phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(folder.resolve("photos")), Voice.NONE);
        try {
            Finger finger = new Finger(phone, "swap");
            String skin = System.getProperty("skin");
            Stage stage = new Stage(skin == null ? null : Path.of(skin), false);
            stage.move(12, Stage.ground(12, 14) + 1, 14, 200);
            finger.icon(App.GOOGLE);
            String address = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            finger.until("a site is there", 40, () -> phone.web.url().startsWith("http"));
            phone.web.go(address);
            finger.until("the page", 20, () -> phone.web.url().equals(address));
            finger.until("it asks or films", 10, () -> phone.asked() || phone.web.filming(Site.GOOGLE));
            // Google opens every website, so each of them is asked about.
            if (phone.asked()) finger.click(55, 97);
            finger.until("it films", 10, () -> phone.web.filming(Site.GOOGLE));
            finger.pause(2500);
            finger.draw("front");
            assertFalse(phone.web.back(Site.GOOGLE));
            finger.click(SWAP_X, ZOOM_Y);
            assertEquals(2, phone.cameras.zoom());
            finger.pause(1500);
            finger.draw("front-2x");
            finger.click(SWAP_X, ZOOM_Y);
            assertEquals(1, phone.cameras.zoom(), "not more than twice as close");

            finger.click(SWAP_X, SWAP_Y);
            assertTrue(phone.web.back(Site.GOOGLE));
            finger.pause(180);
            finger.draw("turning");
            finger.pause(2000);
            finger.draw("back");
            float[] steps = {2, 3, 0.5F, 1};
            for (float step : steps) {
                finger.click(SWAP_X, ZOOM_Y);
                assertEquals(step, phone.cameras.zoom());
                if (step == 0.5F || step == 3) {
                    finger.pause(1500);
                    finger.draw("back-" + SitePage.zoom(step));
                }
            }
            // The wheel over it, and anywhere else.
            Pose close = Pose.close(Finger.WIDTH, Finger.HEIGHT);
            Vector2f on = close.show(close.turn(), SWAP_X, ZOOM_Y, 0), off = close.show(close.turn(), 20, 90, 0);
            for (int i = 0; i < 3; i++) finger.screen.mouseScrolled(on.x / Finger.SCALE, on.y / Finger.SCALE, 0, 1);
            assertEquals("1.4x", SitePage.zoom(phone.cameras.zoom()));
            finger.screen.mouseScrolled(off.x / Finger.SCALE, off.y / Finger.SCALE, 0, 1);
            assertEquals("1.4x", SitePage.zoom(phone.cameras.zoom()));
            for (int i = 0; i < 40; i++) finger.screen.mouseScrolled(on.x / Finger.SCALE, on.y / Finger.SCALE, 0, 1);
            assertEquals(6, phone.cameras.zoom());
            finger.pause(1500);
            for (int i = 0; i < 12; i++) look(phone, close, SWAP_X, SWAP_Y, "mouse-on-it");

            // The site's own button tells the phone.
            finger.click(Canvas.X + 100F / Web.WIDTH * Canvas.WIDTH, Canvas.TOP + 610F / Web.WIDTH * Canvas.WIDTH);
            finger.click(Canvas.X + 100F / Web.WIDTH * Canvas.WIDTH, Canvas.TOP + 610F / Web.WIDTH * Canvas.WIDTH);
            finger.until("the front again", 6, () -> phone.web.filming(Site.GOOGLE) && !phone.web.back(Site.GOOGLE));
            finger.pause(700);
            assertEquals(1, phone.cameras.zoom(), "starts again");

            // On its side.
            finger.click(Canvas.X + 310F / Web.WIDTH * Canvas.WIDTH, Canvas.TOP + 610F / Web.WIDTH * Canvas.WIDTH);
            finger.until("it turns", 8, phone::sideways);
            finger.pause(1500);
            finger.draw("wide");
            finger.click(Canvas.RIGHT - 17, Canvas.BOTTOM - 8);
            assertTrue(phone.web.back(Site.GOOGLE), "the button is where it can be seen");
            finger.click(Canvas.RIGHT - 27.5, Canvas.BOTTOM - 8);
            assertEquals(2, phone.cameras.zoom());
            Stage.leave();
        } finally {
            phone.web.close();
            server.stop(0);
        }
    }
}
