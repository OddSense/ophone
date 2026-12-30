package com.studiobing.ophone;

import com.studiobing.ophone.far.Air;
import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.CubitTest;
import com.studiobing.ophone.far.TestAccount;
import com.studiobing.ophone.web.Broadcast;
import com.studiobing.ophone.web.Web;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Watching somebody else's live. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
@EnabledIfSystemProperty(named = "live", matches = ".+")
class LiveViewTest {
    /** Somebody who's live with a picture of a world that slowly goes by. */
    private static final class Host implements AutoCloseable {
        final CubitTest.Someone who;
        final Broadcast out;
        final Path folder = Files.createTempDirectory("ophone-live-host");
        volatile boolean rests, over;
        final long start = System.nanoTime();

        Host(CubitTest.Someone who, String title, Settings settings) throws Exception {
            this.who = who;
            Files.createSymbolicLink(folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
            out = new Web(folder, settings, List.of("--use-fake-device-for-media-stream", "--mute-audio")).broadcast(new Broadcast.Ear() {
                @Override
                public void piece(int number, int milliseconds, byte[] what) {
                    who.cubit.cast(number, milliseconds, what);
                }

                @Override
                public void broken() {
                    over = true;
                }
            });
            out.begin(Cameras.LIVE_WIDTH, Cameras.LIVE_HEIGHT, 20, 750_000);
            who.cubit.go("one", title);
            BufferedImage world = javax.imageio.ImageIO.read(new File(System.getProperty("behind")));
            Thread films = new Thread(() -> {
                try {
                    int high = world.getHeight() * 4 / 5, wide = high * Cameras.LIVE_WIDTH / Cameras.LIVE_HEIGHT;
                    while (!over) {
                        long time = (System.nanoTime() - start) / 1_000_000;
                        if (!rests) {
                            BufferedImage one = new BufferedImage(Cameras.LIVE_WIDTH, Cameras.LIVE_HEIGHT, BufferedImage.TYPE_INT_RGB);
                            Graphics2D g = one.createGraphics();
                            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                            int x = (int) ((world.getWidth() - wide) * (0.5 + 0.4 * Math.sin(time / 9000.0))), y = world.getHeight() / 10;
                            g.drawImage(world, 0, 0, one.getWidth(), one.getHeight(), x, y, x + wide, y + high, null);
                            g.dispose();
                            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
                            javax.imageio.ImageIO.write(one, "jpg", jpeg);
                            out.show(jpeg.toByteArray(), time);
                        }
                        Thread.sleep(60);
                    }
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            films.setDaemon(true);
            films.start();
        }

        void rest(boolean now) {
            rests = now;
            out.rest(now);
            who.cubit.set(3, 1240, now, List.of());
        }

        @Override
        public void close() {
            over = true;
            out.close();
        }
    }

    @Test
    void watches() throws Exception {
        try (CubitPageTest.Scene scene = new CubitPageTest.Scene("live-view", new TestAccount("Robin"))) {
            Feed feed = scene.feed;
            Finger finger = scene.finger;
            Shots shots = scene.shots;
            Phone phone = scene.phone;
            scene.browser();
            phone.look().cubit = true;
            CubitTest.Someone alex = scene.other("Alex"), milo = scene.other("Milo"), zuri = scene.other("Zuri");
            finger.icon(App.CUBIT);
            scene.until("connected", () -> feed.cubit.connected() && alex.cubit.connected() && milo.cubit.connected() && zuri.cubit.connected());
            scene.post(milo, 6, "The barn at noon");
            try (Host host = new Host(alex, "Castle tour", phone.settings)) {
                scene.until("it's there", () -> feed.lives().size() == 1);
                Bit live = feed.lives().getFirst();
                scene.wait(1500);
                shots.take("at home");
                shots.large("home");
                milo.cubit.tune(LiveHostTest.live(milo, alex.account.id()), piece -> {
                });
                host.rest(false);
                finger.click(Canvas.X + 11, Canvas.LARGE + 1 + 13 + 8);
                scene.wait(700);
                assertInstanceOf(LiveView.class, scene.page().view());
                shots.take("it comes");
                scene.until("a picture", () -> phone.watching() != null && phone.watching().look() != null);
                scene.wait(2500);
                assertEquals(3, phone.watching().watching());
                assertEquals(1240, phone.watching().hearts());
                shots.take("the first pictures");
                milo.cubit.air(Air.What.SAY, live.id(), "Is that all copper?", 0);
                scene.wait(700);
                alex.cubit.air(Air.What.SAY, live.id(), "yes, waxed by hand", 0);
                scene.wait(700);
                zuri.cubit.tune(LiveHostTest.live(zuri, alex.account.id()), piece -> {
                });
                scene.wait(500);
                // Twice on the picture gives a heart, and each press after that another one.
                for (int i = 0; i < 6; i++) {
                    finger.button(38, 70, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT, true);
                    finger.button(38, 70, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT, false);
                    scene.wait(90);
                }
                assertTrue(phone.watching().hearts() >= 1244, "hearts: " + phone.watching().hearts());
                shots.take("hearts");
                shots.large("watching");
                finger.click(Canvas.MIDDLE - 8, Canvas.BOTTOM - 9);
                finger.type("the windows are great");
                scene.wait(200);
                shots.take("writing");
                finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
                scene.wait(600);
                shots.take("said");
                finger.click(Canvas.RIGHT - 8.4, Canvas.BOTTOM - 51);
                scene.wait(500);
                shots.take("more");
                shots.large("more");
                scene.page().popup.close();
                scene.wait(300);
                // Following from there.
                finger.set("where", Phone.Where.HAND);
                scene.wait(700);
                finger.draw("side");
                finger.set("where", Phone.Where.CLOSE);
                scene.wait(300);

                host.rest(true);
                scene.until("it rests", () -> phone.watching().paused());
                scene.wait(300);
                shots.take("it rests");
                shots.large("paused");
                host.rest(false);
                scene.until("it goes on", () -> !phone.watching().waits() && !phone.watching().paused());

                // Whoever goes away doesn't watch, and coming back is enough.
                finger.line();
                scene.until("nobody watches", () -> phone.watching() == null);
                finger.icon(App.CUBIT);
                scene.until("again", () -> phone.watching() != null && phone.watching().look() != null);
                scene.wait(600);
                alex.cubit.over();
                // What was still on its way is shown first.
                scene.until("everybody knows", () -> !feed.alive(feed.live(live.id())));
                scene.wait(400);
                assertNotNull(phone.watching(), "cut off in the middle");
            }
            scene.until("over", () -> phone.watching() == null);
            scene.wait(300);
            shots.take("it's over");
            shots.large("over");
            assertEquals("cubit.live_over", ((LiveView) scene.page().view()).over);
            assertTrue(feed.lives().isEmpty());
            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 18);
            scene.wait(500);
            assertInstanceOf(HomeView.class, scene.page().view());
        }
    }
}
