package com.studiobing.ophone.web;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.studiobing.ophone.web.ChromeTest.js;
import static com.studiobing.ophone.web.ChromeTest.tab;
import static com.studiobing.ophone.web.ChromeTest.until;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a site can want from the phone, on made-up sites: one put together like Discord, and one with a wide video and a place for a picture. */
@EnabledIfSystemProperty(named = "live", matches = ".+")
class PhoneSiteTest {
    /** Put together like the real one of December 2026, with its own styles for where things go. */
    static final String CHAT = """
        <!doctype html><title>(3) Discord | #general</title><style>body{margin:0;--custom-guild-sidebar-width:375px!important}body{--custom-guild-list-width:72px}
        .container{display:flex;height:100vh;overflow:hidden;position:relative;width:100%}
        .base{flex-grow:1;overflow:hidden;position:relative;display:grid;grid-template-areas:"titleBar titleBar titleBar" "guildsList notice notice" "guildsList channelsList page";grid-template-columns:[start] min-content [guildsEnd] min-content [channelsEnd] 1fr [end];grid-template-rows:[top] 32px [titleBarEnd] min-content [noticeEnd] 1fr [end]}
        .content{min-height:0;min-width:0;display:grid;grid-column:start/end;grid-row:titleBarEnd/end;grid-template-columns:subgrid;grid-template-rows:subgrid}
        .sidebar{position:relative;overflow:hidden;width:var(--custom-guild-sidebar-width);display:grid;grid-column:start/channelsEnd;grid-row:titleBarEnd/end;grid-template-columns:subgrid;grid-template-rows:subgrid;background:#223}
        .guilds{grid-area:guildsList;width:var(--custom-guild-list-width)}.sidebarList{grid-area:channelsList;container-type:inline-size;min-height:0;overflow:hidden;width:calc(var(--custom-guild-sidebar-width) - var(--custom-guild-list-width) - 1px)}
        .handle{position:absolute;right:0;top:0;bottom:0;width:4px}.panels{position:absolute;bottom:8px;left:8px;height:56px;width:calc(100% - 16px)}
        .page{grid-area:page;box-sizing:border-box;display:flex;height:100%;min-width:0;position:relative;width:100%;overflow:auto}
        .chat{display:flex;flex:1;flex-direction:column;min-width:0}.bar{height:48px;flex:none}.inner{display:flex;flex:1;min-height:0}main{flex:1 1 auto;min-width:0;background:#335}.people{width:264px;flex:none}</style>
        <div id=app><div class=container><div class=base><div class=bar id=title>Direct Messages</div><div class=content><div class=sidebar id=side><nav class=guilds><div data-list-id=guildsnav role=tree>servers</div></nav>
        <div class=sidebarList id=list><ul data-list-id=private-channels-uid_1><li><a id=general data-list-item-id=private-channels-uid_1___7>general</a></li></ul></div><div role=separator class=handle></div><section class=panels>me</section></div>
        <div class=page id=page><div class=chat><section class=bar>Kai</section><div class=inner><main id=chat>messages</main><div class=people id=people><ul data-list-id=members-1></ul></div></div></div></div></div></div></div></div>
        <script>window.asked=Notification.permission;window.shout=()=>{const n=new Notification('Kai',{body:'are you there?'});n.onclick=()=>window.clicked=1};
        window.full=()=>['side','page','chat','people'].map(i=>{const e=document.getElementById(i);return e?e.getBoundingClientRect().width:'gone'}).join()</script>""";
    private static final String WIDE = """
        <!doctype html><meta name=viewport content="width=device-width"><style>body{margin:0;background:#222}button,input{position:fixed;left:20px;width:200px;height:50px}video{width:414px}</style>
        <video id=v muted playsinline></video><button id=big style="top:300px" onclick="v.requestFullscreen()">big</button><input id=pick type=file accept="image/*" style="top:400px" onchange="window.picked=pick.files[0].name+' '+pick.files[0].size">
        <script>const c=document.createElement('canvas');c.width=640;c.height=360;const g=c.getContext('2d');let i=0;setInterval(()=>{g.fillStyle='hsl('+(i+=5)+' 80% 50%)';g.fillRect(0,0,640,360)},33);v.srcObject=c.captureStream(30);v.play()</script>""";

    private record Note(Site site, String title, String text, Runnable open) {
    }

    /** How wide each part is. */
    private static void layout(Tab chat, String what, String wide) throws Exception {
        String[] last = {""};
        try {
            until(what, 5, () -> (last[0] = js(chat, "full()").getAsString()).equals(wide));
        } catch (AssertionError e) {
            throw new AssertionError(what + ": " + last[0] + " and not " + wide + ", " + js(chat, "document.documentElement.outerHTML.replace(/<script[^]*?<.script>/g,'').slice(0,200)+[...document.querySelectorAll('[data-phone]')].map(e=>e.tagName+e.id+e.className+'='+e.dataset.phone).join()+' '+!!document.getElementById('phone-style')").getAsString(), e);
        }
    }

    /** Right between two pages there's nobody to answer. */
    private static String at(Tab tab) {
        try {
            return tab.send("Runtime.evaluate", "expression", "document.readyState+location.host", "returnByValue", true).get(2, java.util.concurrent.TimeUnit.SECONDS).getAsJsonObject("result").get("value").getAsString();
        } catch (Exception e) {
            return "";
        }
    }

    @Test
    void wantsThingsFromThePhone() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] page = (exchange.getRequestURI().getPath().startsWith("/channels") ? CHAT : WIDE).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        String here = "http://127.0.0.1:" + server.getAddress().getPort();
        Path folder = ChromeTest.folder("wants");
        // Never changes its mind, whatever the real sites say.
        var memory = new Web.Memory() {
            @Override
            public boolean linked(Site site) {
                return site == Site.DISCORD;
            }

            @Override
            public void linked(Site site, boolean linked) {
            }
        };
        Web web = new Web(folder, memory, List.of("--mute-audio"));
        List<Note> notes = new CopyOnWriteArrayList<>();
        List<Site> pictures = new CopyOnWriteArrayList<>();
        List<Web.Wants> wants = new CopyOnWriteArrayList<>();
        web.listener = new Web.Listener() {
            @Override
            public void note(Site site, String title, String text, Runnable open) {
                notes.add(new Note(site, title, text, open));
            }

            @Override
            public void wish(Site site, String website, Web.Wish wish, java.util.function.Consumer<Boolean> answer) {
                answer.accept(false);
            }

            @Override
            public void picture(Site site, Web.Wants what) {
                pictures.add(site);
                wants.add(what);
            }
        };
        try {
            // In the background first, like when the game starts.
            web.background(Site.DISCORD);
            until("Discord runs in the background", 40, () -> web.running(Site.DISCORD));
            assertEquals(0, web.frames.count(), "nobody's looking");
            var tabs = Web.class.getDeclaredField("tabs");
            tabs.setAccessible(true);
            Tab chat = (Tab) ((java.util.Map<?, ?>) tabs.get(web)).get(Site.DISCORD);
            chat.go(here + "/channels/1/7");
            until("how many are new", 15, () -> web.unread(Site.DISCORD) == 3);
            assertEquals("granted", js(chat, "window.asked").getAsString());
            js(chat, "shout()");
            until("the notification", 5, () -> !notes.isEmpty());
            assertEquals("Kai", notes.getFirst().title);
            assertEquals("are you there?", notes.getFirst().text);

            // The lists or the chat, never both.
            web.open(Site.DISCORD);
            until("it's open", 10, () -> tab(web) == chat);
            String seen = "full()";
            layout(chat, "only the lists", "414,0,0,0");
            assertEquals("72,342", js(chat, "document.querySelector('.guilds').offsetWidth+','+list.offsetWidth").getAsString(), "no gap on the right");
            web.touch(Web.Touch.DOWN, 40, 30);
            web.touch(Web.Touch.UP, 40, 30);
            js(chat, "general.click()");
            layout(chat, "only the chat", "0,414,414,0");
            boolean[] none = {false};
            web.back(() -> none[0] = true);
            layout(chat, "the lists again", "414,0,0,0");
            assertFalse(none[0]);
            notes.getFirst().open.run();
            until("a notification opens its chat", 5, () -> js(chat, seen).getAsString().equals("0,414,414,0") && js(chat, "window.clicked||0").getAsInt() == 1);

            // Screens without the usual parts, like a call, the shop, or a forum.
            web.back(() -> none[0] = true);
            layout(chat, "the lists once more", "414,0,0,0");
            js(chat, "page.innerHTML='<div class=chat><section class=bar>Shop</section><div id=chat style=flex:1>things</div></div>'");
            Thread.sleep(700);
            assertEquals("414,0,0,gone", js(chat, seen).getAsString(), "not the site for computers");
            js(chat, "general.click()");
            layout(chat, "the shop alone", "0,414,414,gone");
            // Another page in its place, a second main part above everything, and somebody who throws out what isn't theirs.
            js(chat, "const next=document.createElement('div');next.className='page';next.innerHTML='<div class=chat><section class=bar>Noor</section><div class=inner><main id=chat>hi</main><aside id=people style=width:340px;flex:none>about Noor</aside></div></div>';page.replaceWith(next);next.id='page';document.body.insertAdjacentHTML('afterbegin','<div style=position:fixed><main>news</main></div>');document.getElementById('phone-style').remove();document.documentElement.removeAttribute('data-phone')");
            layout(chat, "the chat alone, without the profile next to it", "0,414,414,0");
            web.back(() -> none[0] = true);
            layout(chat, "and its lists", "414,0,0,0");
            // Somebody found with the search, which isn't in the lists.
            js(chat, "document.body.insertAdjacentHTML('beforeend','<div style=position:fixed;top:0><a id=found>Noor</a></div>');found.onclick=()=>history.pushState({},'','/channels/@me/9');found.click()");
            layout(chat, "their chat", "0,414,414,0");
            // The servers alone, while their channels are still on the way.
            web.back(() -> none[0] = true);
            js(chat, "window.kept=list.innerHTML;list.innerHTML='';const b=page.cloneNode(true);page.replaceWith(b)");
            Thread.sleep(700);
            js(chat, "list.innerHTML=kept");
            until("the lists after loading", 5, () -> js(chat, seen).getAsString().equals("414,0,0,0") && js(chat, "list.offsetWidth").getAsInt() == 342);
            assertFalse(none[0]);

            // Lists that are called something else, which once looked like the site for computers, and a wide column that somebody has made even wider.
            js(chat, "document.body.style.setProperty('--custom-guild-sidebar-width','432px');document.querySelectorAll('[data-list-id^=private]').forEach(e=>e.dataset.listId='dms');general.dataset.listItemId='dms___7';const again=side.cloneNode(true);delete again.dataset.phone;side.replaceWith(again)");
            layout(chat, "the lists with other names", "414,0,0,0");
            js(chat, "general.onclick=()=>history.pushState({},'','/channels/@me/11');general.insertAdjacentHTML('beforebegin','<div id=group role=button aria-expanded=true data-list-item-id=channels___3>Text</div>');group.click()");
            Thread.sleep(700);
            assertEquals("414,0,0,0", js(chat, seen).getAsString(), "a group of channels only opens and closes");
            js(chat, "general.click()");
            layout(chat, "a chat out of them", "0,414,414,0");
            web.back(() -> none[0] = true);
            layout(chat, "back in the lists", "414,0,0,0");
            js(chat, "document.querySelectorAll('[data-list-id]').forEach(e=>e.removeAttribute('data-list-id'));const last=side.cloneNode(true);delete last.dataset.phone;side.replaceWith(last)");
            layout(chat, "no names at all", "414,0,0,0");
            js(chat, "general.onclick=()=>history.pushState({},'','/channels/@me/12');general.click()");
            layout(chat, "a chat without any names", "0,414,414,0");
            Thread.sleep(1500);
            assertEquals("0,414,414,0", js(chat, seen).getAsString(), "and it stays");
            web.back(() -> none[0] = true);
            layout(chat, "back in the lists without names", "414,0,0,0");
            // The page comes later than the lists.
            js(chat, "window.late=page;page.remove();const early=side.cloneNode(true);delete early.dataset.phone;side.replaceWith(early)");
            Thread.sleep(700);
            js(chat, "delete late.dataset.phone;document.querySelector('.content').append(late)");
            layout(chat, "the page came later", "414,0,0,0");
            assertFalse(none[0]);

            // A picture.
            web.open(Site.GOOGLE);
            until("the other site", 20, () -> tab(web) != null && tab(web) != chat);
            Tab tab = tab(web);
            // Only once its own page is on the way, which would otherwise come after this one and stay.
            until("its own page", 20, () -> at(tab).contains("google"));
            tab.go(here + "/");
            until("it's there", 15, () -> at(tab).startsWith("complete127"));
            until("the video plays", 10, () -> js(tab, "v.videoWidth").getAsInt() == 640);
            Thread.sleep(400);
            web.touch(Web.Touch.DOWN, 60, 425);
            web.touch(Web.Touch.UP, 60, 425);
            until("it wants a picture", 5, () -> pictures.equals(List.of(Site.GOOGLE)));
            Path picture = folder.resolve("photo.png");
            Files.write(picture, new byte[1234]);
            web.leave();
            web.open(Site.GOOGLE);
            web.file(Site.GOOGLE, picture);
            until("it has the picture", 5, () -> js(tab, "window.picked||''").getAsString().equals("photo.png 1234"));
            assertEquals(List.of(new Web.Wants(List.of("image/*"), false)), wants);
            // Films too, and several at once.
            js(tab, "pick.accept='image/*, VIDEO/*,.mov';pick.multiple=true;pick.onchange=()=>window.picked=[...pick.files].map(f=>f.name+f.type).join()");
            web.touch(Web.Touch.DOWN, 60, 425);
            web.touch(Web.Touch.UP, 60, 425);
            until("it wants more", 5, () -> wants.size() == 2);
            assertEquals(new Web.Wants(List.of("image/*", "video/*", ".mov"), true), wants.get(1));
            assertTrue(wants.get(1).videos() && wants.get(1).pictures() && !wants.getFirst().videos());
            Path film = folder.resolve("film.mp4");
            Files.write(film, new byte[99]);
            web.files(Site.GOOGLE, List.of(picture, film));
            until("it has both", 5, () -> js(tab, "window.picked||''").getAsString().equals("photo.pngimage/png,film.mp4video/mp4"));

            // A wide video, which turns the phone.
            assertFalse(web.sideways());
            until("open again", 5, () -> tab(web) == tab);
            web.touch(Web.Touch.DOWN, 60, 325);
            web.touch(Web.Touch.UP, 60, 325);
            until("it fills the turned phone", 6, () -> web.sideways() && js(tab, "innerWidth+' '+innerHeight").getAsString().equals(Web.LONG + " " + Web.WIDTH));
            int[] size = new int[2];
            until("wide pictures", 5, () -> web.frames.take(Site.GOOGLE, (pixels, width, height) -> {
                size[0] = width;
                size[1] = height;
            }) && size[0] > size[1]);
            assertEquals(Web.LONG * 2 + " " + Web.WIDTH * 2, size[0] + " " + size[1]);
            web.back(() -> none[0] = true);
            until("upright again", 6, () -> !web.sideways() && js(tab, "innerWidth").getAsInt() == Web.WIDTH);
            assertFalse(none[0]);
            until("upright pictures", 5, () -> web.frames.take(Site.GOOGLE, (pixels, width, height) -> size[0] = width) && size[0] == Web.WIDTH * 2);

            // An app that's thrown away.
            web.end(Site.DISCORD);
            until("it's gone", 5, () -> !web.running(Site.DISCORD) && web.unread(Site.DISCORD) == 0);
            assertTrue(web.running(Site.GOOGLE));
        } finally {
            web.close();
            server.stop(0);
        }
        assertEquals(0, ProcessHandle.allProcesses().filter(p -> p.info().commandLine().orElse("").contains(folder.toString())).count(), "Chrome is still running");
    }
}
