package com.studiobing.ophone.web;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The microphone and the camera, on a site that makes a video call with itself. Chrome has made-up ones here, a beeping microphone and a camera that must never be seen. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class MediaTest {
    private static final String PAGE = "<!doctype html><title>call</title><video id=mine autoplay muted playsinline></video><video id=theirs autoplay muted playsinline></video><iframe id=frame src=/inside></iframe>";
    private static final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
    private static final Map<Web.Wish, Boolean> answers = new ConcurrentHashMap<>();

    /** Runs something that takes a while and gives back what comes out, or the name of the error. */
    private static String wait(Tab tab, String code) throws Exception {
        JsonObject answer = tab.send("Runtime.evaluate", "expression", "(async()=>{try{return String(await(async()=>{" + code + "})())}catch(e){return 'error '+e.name}})()", "awaitPromise", true, "returnByValue", true).get(20, TimeUnit.SECONDS);
        return answer.getAsJsonObject("result").get("value").getAsString();
    }

    private static String picture(Color color) throws Exception {
        BufferedImage image = new BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, 600, 800);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "jpg", out);
        return Base64.getEncoder().encodeToString(out.toByteArray());
    }

    /** What's in the middle of a video on the page. */
    private static int[] color(Tab tab, String video) throws Exception {
        String[] parts = wait(tab, "const c=document.createElement('canvas');c.width=c.height=1;const p=c.getContext('2d');p.drawImage(" + video + ",0,0,1,1);return p.getImageData(0,0,1,1).data.join()").split(",");
        return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
    }

    @Test
    void callsWithThePhonesCamera() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = PAGE.getBytes();
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        Web web = new Web(ChromeTest.folder("media"), new ChromeTest.Remembers(), List.of("--mute-audio", "--use-fake-device-for-media-stream"));
        web.listener = new Web.Listener() {
            @Override
            public void note(Site site, String title, String text, Runnable open) {
            }

            @Override
            public void wish(Site site, String website, Web.Wish wish, Consumer<Boolean> answer) {
                asked.add(site + " " + website + " " + wish);
                answer.accept(answers.getOrDefault(wish, false));
            }

            @Override
            public void picture(Site site, Web.Wants what) {
            }
        };
        try {
            assertTrue(web.ready());
            web.open(Site.DISCORD);
            ChromeTest.until("the site opens", 40, () -> ChromeTest.tab(web) != null);
            Tab tab = ChromeTest.tab(web);
            tab.send("Page.navigate", "url", "http://127.0.0.1:" + server.getAddress().getPort() + "/");
            ChromeTest.until("the page is there", 15, () -> {
                try {
                    return ChromeTest.js(tab, "document.readyState+document.title").getAsString().equals("completecall");
                } catch (AssertionError e) {
                    return false;
                }
            });
            String devices = "return (await navigator.mediaDevices.enumerateDevices()).filter(d=>d.kind=='videoinput').map(d=>d.label+'/'+d.deviceId+'/'+(d instanceof InputDeviceInfo)).join()";
            String state = "return (await navigator.permissions.query({name:'camera'})).state+(await navigator.permissions.query({name:'microphone'})).state";
            assertEquals("//true", wait(tab, devices), "one camera, and nobody knows its name yet");
            assertEquals("promptprompt", wait(tab, state));
            assertEquals("false", wait(tab, "return 'webkitSpeechRecognition' in window"));

            assertEquals("error NotAllowedError", wait(tab, "await navigator.mediaDevices.getUserMedia({video:true})"));
            assertEquals("error NotAllowedError", wait(tab, "await navigator.mediaDevices.getUserMedia({audio:true})"));
            assertEquals(List.of("DISCORD 127.0.0.1 CAMERA", "DISCORD 127.0.0.1 MICROPHONE"), List.copyOf(asked));
            assertEquals("denieddenied", wait(tab, state));
            assertFalse(web.filming() || web.listening());

            answers.put(Web.Wish.CAMERA, true);
            answers.put(Web.Wish.MICROPHONE, true);
            asked.clear();
            assertEquals("Front Camera live 600x800 1 1", wait(tab, """
                window.stream=await navigator.mediaDevices.getUserMedia({audio:true,video:{width:{ideal:1280},facingMode:'user'}});mine.srcObject=stream;
                const t=stream.getVideoTracks()[0],s=t.getSettings();return [t.label,t.readyState,s.width+'x'+s.height,stream.getVideoTracks().length,stream.getAudioTracks().length].join(' ')"""));
            assertEquals(List.of("DISCORD 127.0.0.1 CAMERA", "DISCORD 127.0.0.1 MICROPHONE"), List.copyOf(asked));
            ChromeTest.until("the phone knows", 5, () -> web.filming(Site.DISCORD) && web.listening());
            assertEquals("Front Camera/ophone-camera/true,Back Camera/ophone-camera-back/true", wait(tab, devices));
            assertEquals("grantedgranted", wait(tab, state));
            double loud = Double.parseDouble(wait(tab, """
                const a=new AudioContext(),n=a.createAnalyser();a.createMediaStreamSource(stream).connect(n);const d=new Float32Array(n.fftSize);let most=0;
                for(let i=0;i<30;i++){await new Promise(r=>setTimeout(r,50));n.getFloatTimeDomainData(d);for(const x of d)most=Math.max(most,Math.abs(x))}return most"""));
            System.out.println("LIVE the microphone is as loud as " + loud);
            assertTrue(loud > 0.01, "nothing to hear");

            // The one from the phone's settings, the usual one while that's unplugged, and the one that somebody chose on the site itself.
            String name = "const s=await navigator.mediaDevices.getUserMedia({audio:%s}),l=s.getAudioTracks()[0].label;s.getTracks().forEach(t=>t.stop());return l";
            String usual = wait(tab, name.formatted("true"));
            for (String one : List.of("Fake Audio Input 2", "fake  audio input 1")) {
                Web.microphone = one;
                tab.answer(Web.Wish.MICROPHONE, true);
                Thread.sleep(300);
                assertEquals(one.toLowerCase().replaceAll(" +", " "), wait(tab, name.formatted("{echoCancellation:true}")).toLowerCase());
            }
            Web.microphone = "Unplugged";
            tab.answer(Web.Wish.MICROPHONE, true);
            Thread.sleep(300);
            assertEquals(usual, wait(tab, name.formatted("true")));
            Web.microphone = "Fake Audio Input 2";
            tab.answer(Web.Wish.MICROPHONE, true);
            Thread.sleep(300);
            assertEquals("Fake Audio Input 1", wait(tab, name.formatted("{deviceId:{exact:(await navigator.mediaDevices.enumerateDevices()).find(d=>d.label=='Fake Audio Input 1').deviceId}}")));
            Web.microphone = "";

            // The way Discord and everybody else send it to others.
            wait(tab, """
                const a=new RTCPeerConnection(),b=new RTCPeerConnection();a.onicecandidate=e=>e.candidate&&b.addIceCandidate(e.candidate);b.onicecandidate=e=>e.candidate&&a.addIceCandidate(e.candidate);
                b.ontrack=e=>{if(e.track.kind=='video')theirs.srcObject=new MediaStream([e.track])};for(const t of stream.getTracks())a.addTrack(t,stream);
                await a.setLocalDescription(await a.createOffer());await b.setRemoteDescription(a.localDescription);await b.setLocalDescription(await b.createAnswer());await a.setRemoteDescription(b.localDescription)""");
            String red = picture(Color.RED), blue = picture(Color.BLUE);
            for (int i = 0; i < 45; i++) {
                web.film(red);
                Thread.sleep(66);
            }
            int[] mine = color(tab, "mine"), theirs = color(tab, "theirs");
            System.out.println("LIVE red: " + java.util.Arrays.toString(mine) + " and on the other side " + java.util.Arrays.toString(theirs));
            assertTrue(mine[0] > 200 && mine[1] < 60 && mine[2] < 60 && theirs[0] > 180 && theirs[2] < 80);
            for (int i = 0; i < 20; i++) {
                web.film(blue);
                Thread.sleep(66);
            }
            assertTrue(color(tab, "theirs")[2] > 180, "it goes on");
            web.film("");
            Thread.sleep(500);
            assertTrue(color(tab, "mine")[2] < 40, "covered");

            // The phone's own button. The site keeps what it has.
            String which = "const t=stream.getVideoTracks()[0],s=t.getSettings();return [t.label,s.deviceId,s.facingMode].join()";
            assertFalse(web.back(Site.DISCORD));
            web.turn(Site.DISCORD);
            assertTrue(web.back(Site.DISCORD));
            assertEquals("Back Camera,ophone-camera-back,environment", wait(tab, which));
            web.turn(Site.DISCORD);
            assertEquals("Front Camera,ophone-camera,user", wait(tab, which));
            // The site's own, which asks for the other one by where it looks or by its name.
            String[][] asks = {{"{facingMode:'environment'}", "true"}, {"{deviceId:{exact:'ophone-camera'}}", "false"}, {"{facingMode:{exact:'environment'}}", "true"}, {"true", "true"},
                {"{deviceId:'gone',facingMode:{ideal:['user']}}", "false"}, {"{advanced:[{facingMode:'environment'}]}", "true"}, {"{deviceId:['ophone-camera']}", "false"}};
            for (String[] ask : asks) {
                assertEquals("live", wait(tab, "const s=await navigator.mediaDevices.getUserMedia({video:" + ask[0] + "}),t=s.getVideoTracks()[0],is=t.readyState;t.stop();return is"));
                ChromeTest.until("the phone turns to " + ask[0], 5, () -> web.back(Site.DISCORD) == Boolean.parseBoolean(ask[1]));
            }

            // Inside of a frame nothing asks the phone, and Chrome says no by itself, even now.
            assertEquals("error NotAllowedError", wait(tab, "await frame.contentWindow.navigator.mediaDevices.getUserMedia({video:true})"));

            assertEquals("true", wait(tab, "const t=stream.getVideoTracks()[0],c=t.clone();t.stop();return c.label=='Front Camera'&&(window.copy=c)&&t.readyState=='ended'"));
            assertTrue(web.filming(), "there's still a copy");
            wait(tab, "copy.addEventListener('ended',()=>window.over=1)");
            web.refuse(Site.DISCORD, Web.Wish.CAMERA);
            ChromeTest.until("it's off", 5, () -> !web.filming());
            assertEquals("1", wait(tab, "return window.over"));
            assertTrue(web.listening(), "only the camera");
            web.refuse(Site.DISCORD, Web.Wish.MICROPHONE);
            ChromeTest.until("nobody listens", 5, () -> !web.listening());
        } finally {
            web.close();
            server.stop(0);
        }
    }
}
