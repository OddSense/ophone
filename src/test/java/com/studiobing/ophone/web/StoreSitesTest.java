package com.studiobing.ophone.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.tab;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The real sites from the App Store, as a guest and without sound, and only what a guest may do: looking, playing, and pressing play. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class StoreSitesTest {
    private interface Use {
        void with(Web web, ChromeTest.Remembers memory) throws Exception;
    }

    private Site site;

    private void say(String what) {
        System.out.println("LIVE " + site.id + ": " + what);
    }

    private void use(Site which, Use use) throws Exception {
        site = which;
        var memory = new ChromeTest.Remembers();
        Web web = new Web(ChromeTest.folder(site.id), memory, List.of("--mute-audio"));
        try {
            web.volume(0.3F);
            web.open(site);
            until("the site opens", 40, () -> tab(web) != null);
            until("it has loaded", 30, () -> js(tab(web), "document.readyState+location.protocol").getAsString().startsWith("completehttps"));
            use.with(web, memory);
        } finally {
            web.close();
        }
    }

    private BufferedImage last;

    private void unpack(java.nio.ByteBuffer pixels, int width, int height) {
        last = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < width * height; i++) last.setRGB(i % width, i / width, (pixels.get(i * 4) & 255) << 16 | (pixels.get(i * 4 + 1) & 255) << 8 | pixels.get(i * 4 + 2) & 255);
    }

    /** What the phone gets to show, and not what's on the page. There's only a new one when something on the site has changed. */
    private BufferedImage fresh(Web web, String save) throws Exception {
        web.frames.take(site, this::unpack);
        for (int i = 0; i < (last == null ? 500 : 40) && !web.frames.take(site, this::unpack); i++) Thread.sleep(20);
        if (last == null) throw new AssertionError("Never happened: a picture");
        String folder = System.getProperty("pictures");
        if (folder != null && save != null) javax.imageio.ImageIO.write(last, "png", new File(folder, "store-" + site.id + "-" + save + ".png"));
        return last;
    }

    /** How bright a part of a picture is on average, and how different from another one, from 0 to 255. */
    private static double[] compare(BufferedImage a, BufferedImage b, double x1, double y1, double x2, double y2) {
        double light = 0, other = 0;
        int count = 0;
        for (int x = (int) (x1 * a.getWidth()); x < x2 * a.getWidth(); x += 5) {
            for (int y = (int) (y1 * a.getHeight()); y < y2 * a.getHeight(); y += 5, count++) {
                int p = a.getRGB(x, y), q = b.getRGB(x, y);
                for (int shift = 0; shift < 24; shift += 8) {
                    light += (p >> shift & 255) / 3.0;
                    other += Math.abs((p >> shift & 255) - (q >> shift & 255)) / 3.0;
                }
            }
        }
        return new double[]{light / count, other / count};
    }

    private static void tap(Web web, double x, double y, int hold) throws Exception {
        web.touch(Web.Touch.DOWN, x, y);
        Thread.sleep(hold);
        web.touch(Web.Touch.UP, x, y);
    }

    /** Taps the middle of what this finds on the page. */
    private boolean tap(Web web, String find) throws Exception {
        var at = js(tab(web), "(()=>{const e=" + find + ";if(!e)return '';e.scrollIntoView({block:'nearest'});const b=e.getBoundingClientRect();return b.width?(b.x+b.width/2)+' '+(b.y+b.height/2):''})()");
        if (at == null || at.getAsString().isEmpty()) return false;
        String[] parts = at.getAsString().split(" ");
        web.hover(Double.parseDouble(parts[0]), Double.parseDouble(parts[1]));
        Thread.sleep(120);
        tap(web, Double.parseDouble(parts[0]), Double.parseDouble(parts[1]), 60);
        return true;
    }

    private static String named(String words) {
        return "[...document.querySelectorAll('button,a,[role=button]')].filter(e=>e.getClientRects().length&&/" + words + "/i.test((e.getAttribute('aria-label')||'')+' '+e.textContent.trim()))[0]";
    }

    // ---------------------------------------------------------------- films

    /** Whether something moves on the glass for a while, and it isn't black. */
    private void moves(Web web, String name, double x1, double y1, double x2, double y2) throws Exception {
        BufferedImage before = fresh(web, name);
        double most = 0, light = 0;
        for (int i = 0; i < 8; i++) {
            Thread.sleep(700);
            double[] seen = compare(fresh(web, i == 7 ? name + "-later" : null), before, x1, y1, x2, y2);
            light = Math.max(light, seen[0]);
            most = Math.max(most, seen[1]);
        }
        say(name + ": as bright as " + Math.round(light) + ", changes by " + Math.round(most) + ", sideways " + web.sideways());
        assertTrue(light > 8, "black");
        assertTrue(most > 3, "stands still");
    }

    private static final String VIDEO = "[...document.querySelectorAll('video')].map(v=>v.readyState+(v.paused?' paused ':' plays ')+Math.round(v.currentTime)+' '+v.videoWidth+'x'+v.videoHeight+(v.mediaKeys?' protected':'')).join()";

    /** Some film of today's that plays: they come and go with the months, and a few are only for browsers that Tubi trusts. */
    private void film(Web web) throws Exception {
        tab(web).go("https://tubitv.com/category/classics");
        String find = "([...document.querySelectorAll('a[href*=\"/movies/\"]')].map(a=>a.href).filter((a,i,all)=>all.indexOf(a)===i).slice(0,6).join(' '))";
        until("a list of films", 30, () -> tab(web).url.contains("/category/") && js(tab(web), find).getAsString().contains(" "));
        for (String film : js(tab(web), find).getAsString().split(" ")) {
            tab(web).go(film);
            until("the film's page", 20, () -> tab(web).url.contains("/movies/"));
            try {
                until("it plays", 15, () -> js(tab(web), "[...document.querySelectorAll('video')].some(v=>!v.paused&&v.readyState>2&&v.currentTime>1)").getAsBoolean());
                say("plays " + film);
                return;
            } catch (AssertionError e) {
                say("doesn't play: " + film);
            }
        }
        throw new AssertionError("None of them plays");
    }

    /** Its title and its buttons are only in the way after a while, however the mouse got there. */
    @Test
    void tubiRests() throws Exception {
        String shows = "(()=>{const seen=e=>{for(let o=1;e;e=e.parentElement){const s=getComputedStyle(e);o*=+s.opacity;if(s.visibility==='hidden'||s.display==='none'||o<.05)return false}return true};"
            + "return [...document.querySelectorAll('*')].filter(e=>!e.children.length&&/^\\d?\\d:\\d\\d(:\\d\\d)?$/.test(e.textContent.trim())&&e.getClientRects().length&&seen(e)).map(e=>e.textContent.trim()+' '+[...function*(){for(let p=e,i=0;p&&i<5;p=p.parentElement,i++)yield (p.dataset.testId||p.dataset.testid||p.id||String(p.className).slice(0,40))}()].join('<')).join(' | ')})()";
        use(Site.TUBI, (web, memory) -> {
            film(web);
            for (int i = 0; i < 5; i++) {
                web.hover(200 + i, 150);
                Thread.sleep(60);
            }
            String on = js(tab(web), shows).getAsString();
            fresh(web, "buttons");
            Thread.sleep(4000);
            String rests = js(tab(web), shows).getAsString();
            // What SitePage does with a mouse that rests.
            web.hover(-5, -5);
            Thread.sleep(4000);
            String gone = js(tab(web), shows).getAsString();
            fresh(web, "rests");
            say("with the mouse: " + on + "\nlater: " + rests + "\nwithout it: " + gone);
            assertTrue(on.matches("(?s).*\\d\\d:\\d\\d:\\d\\d.*"), on);
            assertEquals("", gone);

            // The same when it has the whole phone.
            for (int i = 0; i < 3; i++) web.hover(200 + i, 150);
            Thread.sleep(400);
            assertTrue(tap(web, named("full ?screen")));
            until("it's sideways", 10, web::sideways);
            for (int i = 0; i < 5; i++) {
                web.hover(200 + i, 350);
                Thread.sleep(60);
            }
            on = js(tab(web), shows).getAsString();
            fresh(web, "full-buttons");
            assertTrue(on.matches("(?s).*\\d\\d:\\d\\d:\\d\\d.*"), on);
            web.hover(-5, -5);
            Thread.sleep(4000);
            fresh(web, "full-rests");
            assertEquals("", js(tab(web), shows).getAsString());
        });
    }

    @Test
    void pluto() throws Exception {
        use(Site.PLUTO, (web, memory) -> {
            tab(web).go("https://pluto.tv/us/live-tv");
            until("a film plays", 40, () -> js(tab(web), "[...document.querySelectorAll('video')].some(v=>!v.paused&&v.readyState>2&&v.currentTime>1)").getAsBoolean());
            Thread.sleep(3000);
            say(js(tab(web), VIDEO).getAsString() + " at " + tab(web).url);
            var box = js(tab(web), "(()=>{const b=document.querySelector('video').getBoundingClientRect();return [b.x/innerWidth,b.y/innerHeight,b.right/innerWidth,b.bottom/innerHeight].map(n=>Math.min(1,Math.max(0,n))).join(' ')})()").getAsString().split(" ");
            moves(web, "live", Double.parseDouble(box[0]), Double.parseDouble(box[1]), Double.parseDouble(box[2]), Double.parseDouble(box[3]));
            // The buttons only show after a tap on the film.
            tap(web, "document.querySelector('video')");
            Thread.sleep(500);
            boolean found = tap(web, named("enter full ?screen"));
            say("full screen button " + found);
            Thread.sleep(2500);
            fresh(web, "full");
            say("sideways " + web.sideways() + ", " + js(tab(web), VIDEO).getAsString());
            assertTrue(web.sideways());
            moves(web, "full", 0.1, 0.1, 0.9, 0.9);
            assertTrue(web.sideways());
            boolean[] none = {false};
            web.back(() -> none[0] = true);
            until("upright again", 6, () -> !web.sideways());
            Thread.sleep(1500);
            fresh(web, "after");
            assertFalse(none[0] || web.sideways());
        });
    }

    @Test
    void tubi() throws Exception {
        use(Site.TUBI, (web, memory) -> {
            Thread.sleep(3000);
            fresh(web, "home");
            film(web);
            Thread.sleep(3000);
            say(js(tab(web), VIDEO).getAsString());
            moves(web, "film", 0.05, 0.02, 0.95, 0.25);
            // The buttons come with the mouse.
            web.hover(200, 150);
            Thread.sleep(400);
            web.hover(210, 160);
            Thread.sleep(400);
            boolean found = tap(web, named("full ?screen"));
            say("full screen button " + found);
            Thread.sleep(2500);
            fresh(web, "full");
            say("sideways " + web.sideways() + ", " + js(tab(web), VIDEO).getAsString());
            assertTrue(web.sideways());
            moves(web, "full", 0.1, 0.1, 0.9, 0.9);
        });
    }

    @Test
    void twitch() throws Exception {
        use(Site.TWITCH, (web, memory) -> {
            Thread.sleep(3000);
            fresh(web, "home");
            assertFalse(memory.linked(site));
            boolean found = tap(web, "[...document.querySelectorAll('a[href]')].filter(a=>/^\\/[a-z0-9_]+(\\/home)?$/i.test(a.getAttribute('href'))&&a.querySelector('img')&&!/directory|search|login/.test(a.href)&&a.getClientRects().length)[0]");
            say("a stream " + found);
            until("the channel", 15, () -> tab(web).url.matches("https://m\\.twitch\\.tv/\\w+(/home)?"));
            tab(web).go(tab(web).url.replaceFirst("/home$", ""));
            Thread.sleep(9000);
            say(tab(web).url + " " + js(tab(web), VIDEO).getAsString());
            moves(web, "stream", 0, 0.06, 1, 0.3);
            tap(web, 200, 150, 60);
            Thread.sleep(600);
            fresh(web, "buttons");
            say(js(tab(web), "[...document.querySelectorAll('button,[role=button]')].filter(e=>e.getClientRects().length).map(e=>(e.getAttribute('aria-label')||e.textContent.trim()).slice(0,30)).join(' | ')").getAsString());
            found = tap(web, named("full ?screen"));
            Thread.sleep(2500);
            fresh(web, "full");
            say("full screen button " + found + ", sideways " + web.sideways());
        });
    }

    // ---------------------------------------------------------------- games

    private static void press(Web web, int key, int hold) throws Exception {
        web.press(key, true, 0);
        Thread.sleep(hold);
        web.press(key, false, 0);
    }

    /** Whether there's the number of a new attempt in the middle, in large white letters. */
    private static boolean starts(BufferedImage image) {
        int count = 0;
        for (int x = 670; x < 1120; x += 5) for (int y = 170; y < 225; y += 5) if ((image.getRGB(x, y) & 0xF0F0F0) == 0xF0F0F0) count++;
        return count > 120;
    }

    /** How far down the top of the green cube is, or 0 when it isn't there. */
    private static int cube(BufferedImage image) {
        for (int y = 40; y < image.getHeight() - 200; y += 2) {
            int count = 0;
            for (int x = 380; x < 860; x += 4) {
                int color = image.getRGB(x, y);
                if ((color >> 8 & 255) > 200 && (color >> 16 & 255) < 90 && (color & 255) < 90) count++;
            }
            if (count >= 6) return y;
        }
        return 0;
    }

    @Test
    void geometry() throws Exception {
        use(Site.GEOMETRY, (web, memory) -> {
            assertTrue(web.sideways() && web.plays());
            until("the game is there", 30, () -> js(tab(web), "!!document.querySelector('canvas')&&document.querySelector('canvas').getBoundingClientRect().width>100").getAsBoolean());
            Thread.sleep(6000);
            fresh(web, "menu");
            say(js(tab(web), "(()=>{const b=document.querySelector('canvas').getBoundingClientRect();return innerWidth+'x'+innerHeight+' with a game of '+Math.round(b.width)+'x'+Math.round(b.height)+' at '+Math.round(b.x)+' '+Math.round(b.y)+', page '+document.documentElement.scrollWidth+'x'+document.documentElement.scrollHeight})()").getAsString());
            tap(web, Web.LONG / 2.0, Web.WIDTH / 2.0, 80);
            Thread.sleep(700);
            // On the ground, or in the air after a jump. Every attempt starts by itself, so it's asked for at the start of one.
            String[] ways = {"nothing", "touch", "space", "up", "hold"};
            for (String way : ways) {
                // It has hit something, and starts over.
                long till = System.nanoTime() + 15_000_000_000L;
                while (!starts(fresh(web, null))) if (System.nanoTime() > till) {
                    fresh(web, "stuck");
                    throw new AssertionError("it never starts over");
                }
                int ground = 0, high = 0;
                long end = System.nanoTime() + 12_000_000_000L;
                for (int same = 0, was = -1; System.nanoTime() < end && same < 4; was = ground) same = (ground = cube(fresh(web, null))) != 0 && ground == was ? same + 1 : 0;
                switch (way) {
                    case "touch" -> tap(web, 450, 200, 60);
                    case "hold" -> web.touch(Web.Touch.DOWN, 450, 200);
                    case "space" -> press(web, GLFW.GLFW_KEY_SPACE, 60);
                    case "up" -> press(web, GLFW.GLFW_KEY_UP, 60);
                    default -> {
                    }
                }
                int jumps = 0, count = 0, air = 0;
                boolean up = false;
                long from = System.nanoTime();
                BufferedImage best = null;
                while (System.nanoTime() - from < (way.equals("hold") ? 1_600_000_000L : 700_000_000L)) {
                    BufferedImage seen = fresh(web, null);
                    int at = cube(seen);
                    if (at == 0) continue;
                    count++;
                    if (ground - at > 8) air++;
                    if (ground - at > high) {
                        high = ground - at;
                        best = seen;
                    }
                    if (up != ground - at > 25) {
                        up = !up;
                        if (up) jumps++;
                    }
                }
                if (way.equals("hold")) web.touch(Web.Touch.UP, 450, 200);
                String folder = System.getProperty("pictures");
                if (folder != null && best != null) javax.imageio.ImageIO.write(best, "png", new File(folder, "store-geometry-jump-" + way + ".png"));
                say(way + ": " + jumps + " jumps, " + high + " pixels up, in the air for " + air * 100 / Math.max(1, count) + "%");
                assertEquals(!way.equals("nothing"), high > 60, way);
            }
            assertFalse(memory.linked(site));
        });
    }

    /** A guest never gets to the game itself, but the page around it hears what it would hear. */
    private void hears(Web web) throws Exception {
        js(tab(web), "window.heard=[];for(const n of ['keydown','keyup','mousemove','mousedown','mouseup'])addEventListener(n,e=>heard.push(n+' '+(e.code||Math.round(e.clientX)+','+Math.round(e.clientY))+(e.repeat?' again':'')),true)");
        press(web, GLFW.GLFW_KEY_W, 500);
        press(web, GLFW.GLFW_KEY_SPACE, 60);
        web.hover(200, 300);
        Thread.sleep(200);
        web.hover(240, 330);
        Thread.sleep(400);
        String heard = js(tab(web), "heard.join(' | ')").getAsString();
        say("hears " + heard);
        assertTrue(heard.contains("keydown KeyW | keyup KeyW | keydown Space | keyup Space") && heard.contains("mousemove 200,300 | mousemove 240,330"), heard);
    }

    @Test
    void roblox() throws Exception {
        use(Site.ROBLOX, (web, memory) -> {
            Thread.sleep(4000);
            hears(web);
            boolean found = tap(web, "[...document.querySelectorAll('a[href*=\"/games/\"]')].filter(e=>e.getClientRects().length)[0]");
            until("a game's page", 20, () -> tab(web).url.contains("/games/"));
            Thread.sleep(5000);
            fresh(web, "game");
            say("a game " + found + " " + tab(web).title);
            found = tap(web, "document.querySelector('[data-testid=\"play-button\"],#game-details-play-button-container button')");
            Thread.sleep(3000);
            fresh(web, "play");
            say("play button " + found + ", " + tab(web).url.replaceFirst("\\?.*", ""));
        });
    }

    /** What it shows when its app isn't there, built like its own. The buttons are the ones it has for this account. */
    private static String box(String buttons) {
        return "(()=>{document.querySelectorAll('.phone-test').forEach(e=>e.remove());document.body.insertAdjacentHTML('beforeend',`<div class='phone-test' style='position:fixed;inset:0;z-index:9999;background:#000a'><div role='dialog' class='foundation-web-dialog-content bg-surface-100 radius-large' style='position:absolute;left:24px;right:24px;top:290px;border-radius:14px;background:#191a1f;color:#fff;padding:20px 18px'>"
            + "<div class='download-dialog'><div class='flex flex-col items-center gap-xlarge'><h2 class='text-heading-small padding-x-xxlarge padding-y-none text-align-x-center' style='text-align:center;color:#fff;font-size:18px'>Download Roblox to play millions of experiences!</h2></div><div class='flex' style='display:flex;margin-top:20px'>" + buttons + "</div></div></div></div>`);return performance.timeOrigin})()";
    }

    /** Roblox decides by account who plays in the browser. Whoever may gets there with its own button, and everybody else is told so. */
    @Test
    void robloxPlay() throws Exception {
        String game = "https://www.roblox.com/games/2753915549/Blox-Fruits", download = "<button class='grow' style='flex:1;padding:12px;background:#335fff;color:#fff;border:0;border-radius:10px'>Download Roblox</button>";
        String answer = "(()=>{const e=document.querySelector('[data-phone=answer]');return e&&e.getClientRects().length?e.textContent:''})()";
        use(Site.ROBLOX, (web, memory) -> {
            tab(web).go(game);
            until("a game's page", 20, () -> tab(web).url.contains("/games/"));
            until("Roblox has measured", 25, () -> js(tab(web), "Object.keys(localStorage).some(k=>k.startsWith('RBX_WASM_DEVICE_PROBE')&&/\"features\"/.test(localStorage.getItem(k)))").getAsBoolean());
            double first = js(tab(web), box(download)).getAsDouble();
            // What it has measured only counts from the next page on.
            until("the page starts again", 15, () -> js(tab(web), "performance.timeOrigin").getAsDouble() != first);
            until("it's back", 25, () -> js(tab(web), "document.readyState").getAsString().equals("complete"));
            Thread.sleep(1500);
            double second = js(tab(web), box(download)).getAsDouble();
            until("an answer", 5, () -> !js(tab(web), answer).getAsString().isEmpty());
            Thread.sleep(700);
            fresh(web, "answer");
            say("says " + js(tab(web), answer));
            assertEquals("0", js(tab(web), "[...document.querySelectorAll('.phone-test button')].filter(e=>e.getClientRects().length).length+''").getAsString());
            assertEquals(second, js(tab(web), "performance.timeOrigin").getAsDouble());

            // Its own button, for an account that has it: it opens a new tab, and gets its place right here.
            js(tab(web), box("<button class='grow own' onclick=\"window.open('https://play.roblox.com/games/start?placeId=2753915549','_blank','noopener')\" style='flex:1;padding:12px'>Play in browser</button><button>Download Roblox</button>"));
            Thread.sleep(1500);
            assertEquals("", js(tab(web), answer).getAsString());
            assertTrue(tap(web, "document.querySelector('.own')"));
            until("it leads somewhere", 20, () -> !tab(web).url.contains("/games/2753915549"));
            say("its own button leads to " + tab(web).url.replaceFirst("(?i)(returnurl=)", "$1").substring(0, Math.min(120, tab(web).url.length())));
            assertTrue(tab(web).url.contains("play.roblox.com"), tab(web).url);
        });
    }

    @Test
    void chess() throws Exception {
        use(Site.CHESS, (web, memory) -> {
            Thread.sleep(4000);
            say("start " + tap(web, named("^\\W*start$")));
            Thread.sleep(1500);
            say("play " + tap(web, named("^\\W*play$")));
            Thread.sleep(4000);
            // It starts at the list of opponents, with the board above.
            for (int i = 0; i < 8; i++) web.wheel(200, 300, -1);
            Thread.sleep(1500);
            fresh(web, "board");
            String where = "(()=>{const b=document.querySelector('wc-chess-board,chess-board,.board');if(!b)return '';const r=b.getBoundingClientRect();return [r.x,r.y,r.width,b.className,document.querySelectorAll('.piece').length].join('/')})()";
            String[] board = js(tab(web), where).getAsString().split("/");
            say(String.join(" ", board));
            // The pawn in front of the king, two steps ahead.
            double each = Double.parseDouble(board[2]) / 8, x = Double.parseDouble(board[0]) + each * 4.5, y = Double.parseDouble(board[1]);
            tap(web, x, y + each * 6.5, 60);
            Thread.sleep(500);
            tap(web, x, y + each * 4.5, 60);
            Thread.sleep(4000);
            fresh(web, "moved");
            say("on its new square " + js(tab(web), "!!document.querySelector('.piece.square-54')") + ", moves " + js(tab(web), "[...document.querySelectorAll('.node')].map(e=>e.textContent.trim()).join(' ')"));
            assertTrue(js(tab(web), "!!document.querySelector('.piece.square-54')").getAsBoolean());
        });
    }
}
