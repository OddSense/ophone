package com.studiobing.ophone;

import com.studiobing.ophone.far.Air;
import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.CubitTest;
import com.studiobing.ophone.far.TestAccount;
import com.studiobing.ophone.web.Broadcast;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/** Going live from the phone to somebody who watches, all of it on this computer. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
@EnabledIfSystemProperty(named = "live", matches = ".+")
class LiveHostTest {
    static Bit live(CubitTest.Someone who, java.util.UUID whose) {
        return who.bits.values().stream().filter(bit -> bit.kind() == Bit.Kind.LIVE && bit.player().equals(whose) && bit.on()).findFirst().orElse(null);
    }

    @Test
    void goesLive() throws Exception {
        try (CubitPageTest.Scene scene = new CubitPageTest.Scene("live-host", new TestAccount("Robin"))) {
            Feed feed = scene.feed;
            Finger finger = scene.finger;
            Shots shots = scene.shots;
            Phone phone = scene.phone;
            OnAir air = phone.air;
            scene.browser();
            phone.look().cubit = true;
            CubitTest.Someone alex = scene.other("Alex"), milo = scene.other("Milo"), zuri = scene.other("Zuri");
            finger.icon(App.CUBIT);
            scene.until("connected", feed.cubit::connected);
            scene.tap(CubitPage.Tab.NEW);
            scene.wait(500);
            shots.take("a new post");
            finger.click(Canvas.X + PostGrid.WIDE * 1.5, Canvas.LARGE + 20);
            scene.wait(600);
            assertFalse(phone.look().aired);
            assertFalse(air.films(), "no camera before somebody knows what it means");
            shots.take("the first time");
            shots.large("welcome");
            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 24);
            scene.wait(900);
            assertTrue(phone.look().aired);
            assertTrue(air.films() && !air.on());
            shots.take("before");
            finger.click(Canvas.MIDDLE, Canvas.TOP + 6);
            finger.type("Castle day 3");
            scene.wait(200);
            shots.take("with a title");
            shots.large("before");

            // Changing one's mind while it counts.
            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 18);
            scene.wait(700);
            assertEquals(OnAir.State.STARTING, air.state());
            shots.take("it counts");
            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 6);
            scene.wait(200);
            assertEquals(OnAir.State.OFF, air.state());
            assertTrue(scene.relay.events.stream().noneMatch(event -> event.toString().contains("live\"")));

            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 18);
            scene.wait(1500);
            shots.large("counts");
            scene.until("live", air::live);
            java.util.UUID me = feed.me();
            scene.until("others know", () -> live(alex, me) != null && live(milo, me) != null && live(zuri, me) != null);
            Bit live = live(alex, me);
            assertEquals("Castle day 3", live.text());

            // Somebody really watches it.
            List<byte[]> seen = new CopyOnWriteArrayList<>();
            java.nio.file.Path folder = Files.createTempDirectory("ophone-guest");
            Files.createSymbolicLink(folder.resolve("chrome"), java.nio.file.Path.of(System.getProperty("live"), "chrome"));
            Broadcast guest = new com.studiobing.ophone.web.Web(folder, phone.settings, List.of("--mute-audio")).broadcast(new Broadcast.Ear() {
                @Override
                public void picture(byte[] jpeg) {
                    seen.add(jpeg);
                }

                @Override
                public void broken() {
                }
            });
            alex.cubit.tune(live, guest::take);
            milo.cubit.tune(live(milo, me), piece -> {
            });
            zuri.cubit.tune(live(zuri, me), piece -> {
            });
            scene.until("three of them", () -> air.watching() == 3);
            shots.take("somebody joined");
            assertTrue(air.hears(), "the microphone's on");
            milo.cubit.air(Air.What.SAY, live.id(), "First!", 0);
            scene.wait(800);
            alex.cubit.air(Air.What.SAY, live.id(), "How long did that roof take?", 0);
            scene.wait(900);
            zuri.cubit.air(Air.What.HERE, live.id(), "", 9);
            zuri.cubit.air(Air.What.SAY, live.id(), "That tower is so good, show us the inside next", 0);
            scene.until("all of it", () -> air.hearts() == 9);
            scene.wait(500);
            shots.take("live");
            // The player says something too.
            finger.click(Canvas.MIDDLE - 8, Canvas.BOTTOM - 9);
            finger.type("about two hours");
            finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
            scene.wait(600);
            shots.large("live");
            scene.until("a picture", () -> seen.size() > 20);
            Studio.save(javax.imageio.ImageIO.read(new ByteArrayInputStream(seen.getLast())), new File(System.getProperty("pictures"), "live-host-watched.png"));
            assertTrue(scene.relay.blobs.size() > 0 && feed.cubit.casts() && !air.weak());

            finger.click(Canvas.RIGHT - 8.4, Canvas.BOTTOM - 26);
            assertEquals(Calls.Shows.BACK, air.shows);
            scene.wait(700);
            shots.take("the other camera");
            finger.click(Canvas.RIGHT - 8.4, Canvas.BOTTOM - 38);
            assertTrue(air.muted() && !air.hears());
            scene.wait(300);
            shots.take("muted");
            finger.click(Canvas.RIGHT - 8.4, Canvas.BOTTOM - 38);
            assertTrue(air.hears());

            // Next to the game it goes on.
            finger.set("where", Phone.Where.HAND);
            scene.wait(900);
            assertTrue(air.casts());
            finger.draw("side");
            finger.set("where", Phone.Where.CLOSE);
            scene.wait(400);
            // Somewhere else on the phone it rests.
            finger.click(Canvas.X + 14, Canvas.TOP + 40);
            finger.line();
            scene.wait(1200);
            assertNull(phone.page());
            assertTrue(air.paused() && !air.films() && !air.hears());
            shots.take("at home it rests");
            shots.large("paused");
            finger.click(Canvas.MIDDLE, Canvas.Y + 6);
            scene.wait(900);
            assertTrue(phone.page() instanceof CubitPage page && page.view() instanceof LiveDesk);
            assertFalse(air.paused());

            // Someone who's blocked isn't heard by anybody anymore.
            phone.feed.block(milo.account.id(), true);
            scene.wait(300);
            shots.take("without one of them");
            // As their phones say every few seconds.
            alex.cubit.air(Air.What.HERE, live.id(), "", 0);
            zuri.cubit.air(Air.What.HERE, live.id(), "", 0);
            scene.until("the two others", () -> air.watching() == 2);
            zuri.cubit.leave();
            scene.until("one less", () -> air.watching() == 1);

            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 6);
            scene.wait(500);
            shots.take("sure");
            shots.large("sure");
            finger.click(Canvas.MIDDLE + 12, 83);
            scene.wait(300);
            if (air.live()) finger.draw("failed");
            assertEquals(OnAir.State.OVER, air.state());
            scene.until("nobody sees it anymore", () -> live(alex, me) == null);
            alex.cubit.say(Bit.Kind.FOLLOW, me.toString(), me, true, "");
            shots.take("how it was");
            shots.large("over");
            OnAir.Summary how = air.summary();
            assertEquals(3, how.viewers());
            assertEquals(9, how.hearts());
            assertTrue(how.seconds() > 5 && how.why() == null);
            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 18);
            scene.wait(500);
            assertEquals(OnAir.State.OFF, air.state());
            assertFalse(scene.page().view() instanceof LiveDesk);
            guest.close();
        }
    }
}
