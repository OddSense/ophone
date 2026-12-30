package com.studiobing.ophone;

import com.studiobing.ophone.web.Site;
import com.studiobing.ophone.web.Web;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A site that asks whether somebody's really there gets a button that opens it in the player's own browser. The one asking here is made up. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class CheckTest {
    private static final String PAGE = """
        <!doctype html><meta name=viewport content="width=device-width"><title>Order</title><style>body{margin:0;background:#fff;font:22px sans-serif}header{height:60px;background:#06c167}</style>
        <header></header><p>Your order</p><iframe id=check src="about:blank#arkoselabs.com" style="position:fixed;left:30px;top:-9999px;width:350px;height:400px;background:#ddd"></iframe>
        <script>addEventListener('pointerdown',()=>window.pressed=(window.pressed||0)+1);window.ask=on=>document.getElementById('check').style.top=on?'180px':'-9999px'</script>""";

    @Test
    void button() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = PAGE.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        Shots shots = new Shots("check");
        try {
            Phone phone = shots.phone;
            Finger finger = shots.finger;
            Files.createSymbolicLink(shots.folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
            phone.settings.skip(Site.UBEREATS);
            phone.home.install(App.UBEREATS);
            finger.until("it's installed", 20, () -> phone.home.arrived(App.UBEREATS) >= 1);
            phone.open(App.UBEREATS);
            finger.until("the site", 40, () -> phone.web.running(Site.UBEREATS) && !phone.web.url().isEmpty());
            String here = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            // The real one may ask by itself, and it may still be on its way and take the place back.
            for (int i = 0; i < 5; i++) {
                phone.web.go(here);
                finger.pause(3000);
                if (phone.web.url().equals(here)) break;
            }
            assertEquals(here, phone.web.url());
            finger.until("nothing's left of the real one", 10, () -> !phone.web.checks(Site.UBEREATS));
            shots.take("nothing asked");
            assertFalse(phone.web.checks(Site.UBEREATS), "it's there, but nobody can see it");
            run(phone, "ask(true)");
            finger.until("it asks", 5, () -> phone.web.checks(Site.UBEREATS));
            finger.pause(400);
            shots.take("asks");
            shots.large("asks");
            // This one isn't on the internet, so no window opens for it. The site never gets the press either.
            finger.click(Canvas.MIDDLE, Canvas.TOP + 7);
            finger.pause(600);
            assertEquals(Web.State.FINE, phone.web.state());
            assertFalse(phone.web.verifying());
            assertEquals("undefined", run(phone, "String(window.pressed)"));
            run(phone, "ask(false)");
            finger.pause(1500);
            assertTrue(phone.web.checks(Site.UBEREATS), "it may ask again");
            finger.until("it's done asking", 10, () -> !phone.web.checks(Site.UBEREATS));
            finger.click(Canvas.MIDDLE, Canvas.TOP + 7);
            finger.pause(600);
            assertEquals("1", run(phone, "String(window.pressed)"), "now the site gets it");
            shots.take("done");

            // Somebody who orders can always go there.
            phone.web.go(here + "us/checkout?a=b");
            finger.until("the order", 20, () -> phone.web.url().contains("/checkout") && phone.web.checks(Site.UBEREATS));
            finger.pause(400);
            shots.take("the order");
            phone.web.go(here + "store/checkout-pizza");
            finger.until("not in a store", 20, () -> phone.web.url().contains("/store/") && !phone.web.checks(Site.UBEREATS));

            // What the phone says while the window's open.
            PictureTest.set(phone.web, Web.class, "verifying", true);
            PictureTest.set(phone.web, Web.class, "state", Web.State.SIGNING_IN);
            finger.pause(200);
            assertTrue(phone.web.verifying());
            shots.take("in the window");
            shots.large("in the window");
            PictureTest.set(phone.web, Web.class, "stuck", true);
            finger.pause(200);
            shots.take("only there");
            shots.large("only there");
            PictureTest.set(phone.web, Web.class, "stuck", false);
            PictureTest.set(phone.web, Web.class, "state", Web.State.FINE);
        } finally {
            shots.close();
            server.stop(0);
        }
    }

    private static String run(Phone phone, String code) throws Exception {
        return com.studiobing.ophone.web.Unheard.run(phone.web, code);
    }
}
