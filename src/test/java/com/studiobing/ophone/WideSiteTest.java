package com.studiobing.ophone;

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

import static org.junit.jupiter.api.Assertions.*;

/** A website is as wide as whichever iPhone it's on, the finger is where it seems to be, and a wide video needs no turning on a wide one. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class WideSiteTest {
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><body style="margin:0;background:#fff;font:20px sans-serif">
        <div id=d style="position:fixed;inset:0;background:repeating-linear-gradient(90deg,#fff 0 49px,#bbb 49px 50px),#fff"></div><b id=t style="position:fixed;left:10px;top:20px"></b>
        <video id=v muted autoplay playsinline style="position:fixed;left:20px;top:60px;width:200px;background:#000"></video>
        <button id=b style="position:fixed;left:0;bottom:0;width:100%;height:80px">Full Screen</button>
        <script>
        const draw=document.createElement('canvas');draw.width=640;draw.height=360;const g=draw.getContext('2d');let n=0;
        setInterval(()=>{g.fillStyle='#2060c0';g.fillRect(0,0,640,360);g.fillStyle='#ffd000';g.fillRect(0,0,60,60);g.fillRect(580,300,60,60);g.fillStyle='#fff';g.fillRect(n++*5%640,170,20,20)},30);
        v.srcObject=draw.captureStream(30);
        const tell=(what)=>fetch('/got?'+what);
        const size=()=>{t.textContent=innerWidth+' x '+innerHeight;tell('size '+innerWidth+' '+innerHeight)};size();addEventListener('resize',size);
        b.onclick=()=>v.requestFullscreen();
        for(const on of ['mousedown','touchstart'])addEventListener(on,(e)=>{const at=e.touches?e.touches[0]:e;tell('at '+Math.round(at.clientX)+' '+Math.round(at.clientY))},{capture:true,passive:true});
        </script>""";

    @Test
    void widths() throws Exception {
        AtomicReference<String> size = new AtomicReference<>(""), at = new AtomicReference<>("");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            if (exchange.getRequestURI().getPath().equals("/got")) {
                String got = exchange.getRequestURI().getQuery();
                (got.startsWith("size") ? size : at).set(got.substring(got.indexOf(' ') + 1));
            }
            byte[] page = PAGE.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        Studio.open();
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        Path folder = Files.createTempDirectory("ophone-wide");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        Phone phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(folder.resolve("photos")), Voice.NONE);
        phone.music.speaker = new MusicTest.Quiet();
        try {
            Finger finger = new Finger(phone, "wide-site");
            phone.open(App.GOOGLE);
            String address = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            finger.until("a site is there", 40, () -> phone.web.url().startsWith("http"));
            phone.web.go(address);
            finger.until("the page", 20, () -> !size.get().isEmpty());
            // The one everybody has at first stays as it was.
            finger.until("414 wide, not " + size.get(), 10, () -> size.get().equals("414 736"));
            for (Object[] one : new Object[][]{{Handset.PRO_16, false, 414, 72}, {Handset.FIVE_S, false, 375, 88}, {Handset.DUO, false, 388, 90}, {Handset.DUO, true, 890, 220}, {Handset.TEN, false, 414, 72}}) {
                Handset what = (Handset) one[0];
                boolean open = (boolean) one[1];
                if (phone.look().handset != what) phone.become(what);
                phone.look().opened = open;
                finger.until(what + " is " + one[2] + " wide", 10, () -> size.get().startsWith(one[2] + " "));
                finger.pause(600);
                finger.draw(what.name().toLowerCase() + (open ? "-open" : ""));
                int wide = (int) one[3];
                at.set("");
                finger.click(Canvas.X + wide * 0.8, Canvas.TOP + 70);
                finger.until("a touch", 5, () -> !at.get().isEmpty());
                String[] got = at.get().split(" ");
                float per = (int) one[2] / (float) wide;
                assertEquals(wide * 0.8F * per, Float.parseFloat(got[0]), 2.5F, what + " across");
                assertEquals(70 * per, Float.parseFloat(got[1]), 2.5F, what + " down");
            }

            // A wide video turns a narrow one.
            phone.become(Handset.DUO);
            finger.until("closed", 10, () -> size.get().startsWith("388 "));
            finger.pause(700);
            finger.click(40, Canvas.END - 18);
            finger.until("the phone turns", 10, phone::sideways);
            finger.until("it has all of the glass", 10, () -> size.get().equals("673 466"));
            finger.pause(1200);
            finger.draw("video");
            assertTrue(phone.films());
            // And stays there when it opens, where it isn't on its side anymore.
            phone.fold();
            finger.until("it's open", 5, () -> !phone.hinge.moves());
            finger.until("it's as wide as that", 10, () -> size.get().equals("890 631"));
            finger.pause(900);
            finger.draw("video-open");
            assertFalse(phone.sideways());
            assertTrue(phone.films());
            at.set("");
            finger.click(Canvas.X + 200, Canvas.Y + 40);
            finger.until("a touch on the video", 5, () -> !at.get().isEmpty());
            String[] got = at.get().split(" ");
            assertEquals(200 * 890 / 220F, Float.parseFloat(got[0]), 2.5F);
            assertEquals(40 * 890 / 220F, Float.parseFloat(got[1]), 2.5F);
            assertEquals(Web.State.FINE, phone.web.state());

            // Next to another app it's as wide as its half.
            phone.back();
            finger.until("a page again", 10, () -> !phone.films());
            finger.pause(500);
            phone.split.begin();
            finger.until("half as wide", 10, () -> size.get().startsWith("445 "));
            finger.pause(700);
            finger.draw("half");
            assertTrue(phone.split.choices().stream().allMatch(app -> app.site == null));
        } finally {
            phone.web.close();
            server.stop(0);
        }
    }
}
