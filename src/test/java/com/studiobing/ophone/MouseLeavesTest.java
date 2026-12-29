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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** A resting mouse leaves a film, because sites for computers show their buttons for as long as one is on it. Without anything playing it stays. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class MouseLeavesTest {
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><body style="margin:0;background:#234;height:100vh">
        <audio id=a src="/tone.wav" loop></audio>
        <script>addEventListener('mousemove',e=>{if(e.clientX>=0&&e.clientY>=0)fetch('/said?on')});
        document.addEventListener('mouseout',e=>{if(!e.relatedTarget)fetch('/said?left')});
        addEventListener('click',()=>{a.play();fetch('/said?plays')})</script>""";

    /** Two seconds of something very quiet, which only ever plays in a browser without sound. */
    private static byte[] tone() {
        int count = 16000;
        ByteBuffer to = ByteBuffer.allocate(44 + count * 2).order(ByteOrder.LITTLE_ENDIAN);
        to.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + count * 2).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
            .putInt(8000).putInt(16000).putShort((short) 2).putShort((short) 16).put("data".getBytes(StandardCharsets.US_ASCII)).putInt(count * 2);
        for (int i = 0; i < count; i++) to.putShort((short) (Math.sin(i * 0.3) * 60));
        return to.array();
    }

    @Test
    void leaves() throws Exception {
        Queue<String> said = new ConcurrentLinkedQueue<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/said")) said.add(exchange.getRequestURI().getQuery());
            byte[] answer = path.equals("/tone.wav") ? tone() : PAGE.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", path.equals("/tone.wav") ? "audio/wav" : "text/html");
            exchange.sendResponseHeaders(200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
        Studio.open();
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        Path folder = Files.createTempDirectory("ophone-mouse");
        Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
        Settings settings = new Settings(folder.resolve("ophone.json"));
        settings.linked(Site.TUBI, true);
        OPhone.key = new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, KeyBinding.Category.MISC);
        Phone phone = new Phone(settings, new Web(folder, settings, List.of("--mute-audio")), new Photos(folder.resolve("photos")), Voice.NONE);
        phone.music.speaker = new MusicTest.Quiet();
        try {
            Finger finger = new Finger(phone, "mouse-leaves");
            phone.home.install(App.TUBI);
            finger.pause(200);
            for (int i = 0; i < 200 && phone.home.arrived(App.TUBI) < 1; i++) finger.pause(50);
            phone.open(App.TUBI);
            finger.until("a site is there", 40, () -> phone.web.url().startsWith("http"));
            String address = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            phone.web.go(address);
            finger.until("the page", 20, () -> phone.web.url().equals(address));
            finger.pause(1500);

            finger.hover(Canvas.MIDDLE, 60);
            finger.until("the mouse is on it", 10, () -> said.contains("on"));
            finger.pause(2500);
            assertFalse(said.contains("left"), "nothing plays, so it stays " + said);

            finger.click(Canvas.MIDDLE, 70);
            finger.until("it plays", 10, () -> phone.web.loud());
            said.clear();
            finger.hover(Canvas.MIDDLE, 80);
            finger.until("the mouse is on it again", 10, () -> said.contains("on"));
            long since = System.nanoTime();
            finger.until("the mouse leaves", 10, () -> said.contains("left"));
            System.out.println("LIVE the mouse left after " + (System.nanoTime() - since) / 1_000_000 + " ms");
            said.clear();
            finger.pause(1500);
            assertEquals(List.of(), List.copyOf(said), "only once");
            finger.hover(Canvas.MIDDLE, 90);
            finger.until("and it's back when it's moved", 10, () -> said.contains("on"));
        } finally {
            phone.web.close();
            server.stop(0);
        }
    }
}
