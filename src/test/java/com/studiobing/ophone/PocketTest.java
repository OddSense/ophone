package com.studiobing.ophone;

import com.studiobing.ophone.pocket.Second;
import com.studiobing.ophone.pocket.StandIn;
import net.minecraft.client.gui.Click;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.input.MouseInput;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** The page of the game on the phone, with a stand-in for the game. */
class PocketTest {
    @TempDir
    Path folder;
    private Second game;

    @BeforeEach
    void ready() {
        PocketPage.TRY = true;
    }

    @AfterEach
    void done() {
        PocketPage.TRY = false;
        if (game != null) game.close();
    }

    private List<String> heard() {
        try {
            return Files.exists(folder.resolve("heard.txt")) ? Files.readAllLines(folder.resolve("heard.txt")) : List.of();
        } catch (IOException e) {
            return List.of();
        }
    }

    private void hears(Finger finger, String... lines) throws Exception {
        for (String line : lines) try {
            finger.until(line + " is heard", 10, () -> heard().contains(line));
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + ", but " + heard());
        }
    }

    private void forget() throws IOException {
        Files.deleteIfExists(folder.resolve("heard.txt"));
    }

    /** Something as whoever holds the phone sees it, from the left and from the top. */
    private static float x(float across, float down) {
        return Canvas.RIGHT - down;
    }

    private static float y(float across, float down) {
        return Canvas.Y + across;
    }

    private static void focused(boolean is) throws Exception {
        TestWorld.putBoolean(net.minecraft.client.MinecraftClient.class, Studio.client, "windowFocused", is);
    }

    private Phone phone(Shots shots, String... how) throws Exception {
        focused(true);
        Phone phone = shots.phone;
        game = new Second(folder, StandIn.start(how));
        phone.pocket = new Pocket(phone, game);
        phone.home.install(App.MINECRAFT);
        return phone;
    }

    private void tick(Finger finger, Phone phone, int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        finger.until("time goes by", 30, () -> {
            phone.pocket.tick();
            return System.nanoTime() > end;
        });
    }

    @Test
    void plays() throws Exception {
        Shots shots = new Shots("pocket");
        shots.wide = 760;
        shots.across = 3;
        Phone phone = phone(shots, "slow");
        Finger finger = shots.finger;
        finger.pause(2500);
        phone.open(App.MINECRAFT);
        assertTrue(phone.sideways());
        assertFalse(phone.films(), "nothing moves yet");
        finger.pause(900);
        shots.take("loading");
        finger.until("there's a picture", 40, () -> {
            phone.pocket.tick();
            return game.pictures() > 2;
        });
        tick(finger, phone, 500);
        shots.take("menu");
        shots.large("menu");
        assertTrue(phone.films(), "the game behind the phone takes it slow");
        assertTrue(game.now().title());

        // Into a world. Nothing of the phone's own is on top of it.
        float wide = Canvas.HEIGHT, high = Canvas.WIDTH;
        finger.click(x(wide / 2, high / 2 - 5), y(wide / 2, high / 2 - 5));
        finger.until("it's in its world", 20, () -> game.now().plays());
        tick(finger, phone, 500);
        shots.take("world");
        shots.large("world");
        PocketPage page = (PocketPage) phone.page();
        assertTrue(page.catches(), "the mouse belongs to it");
        forget();
        finger.click(x(40, 50), y(40, 50));
        finger.pause(200);
        assertEquals(List.of(), heard(), "a place on the glass is nothing there");

        // Walking, looking around, hitting, and another thing in the hand.
        KeyInput walk = new KeyInput(GLFW.GLFW_KEY_W, 13, 0), third = new KeyInput(GLFW.GLFW_KEY_3, 20, 0);
        assertTrue(page.key(walk) && page.key(third));
        page.released(third);
        page.moved(64, -3);
        page.button(0, true, null, 0);
        page.button(0, false, null, 0);
        page.button(1, true, null, 0);
        page.button(1, false, null, 0);
        page.wheel(new org.joml.Vector2f(), 1);
        hears(finger, "KEY 87 13 1 0", "KEY 51 20 1 0", "KEY 51 20 0 0", "MOVE 64 -3", "BUTTON 0 1 0", "BUTTON 0 0 0", "BUTTON 1 1 0", "BUTTON 1 0 0", "WHEEL 0 -1");
        page.released(walk);
        hears(finger, "KEY 87 13 0 0");
        tick(finger, phone, 300);
        shots.take("playing");

        // Escape is its own menu, and the mouse is a finger again.
        assertTrue(page.escape());
        finger.until("the menu is there", 10, () -> !game.now().plays());
        assertFalse(page.catches());
        forget();
        finger.screen.mouseMoved(700, 460);
        finger.until("the mouse is on it", 10, () -> heard().stream().anyMatch(line -> line.startsWith("MOUSE")));
        tick(finger, phone, 300);
        shots.take("escape");
        assertTrue(page.escape());
        finger.until("it goes on", 10, page::catches);

        // Letters only go there while something's written.
        assertFalse(page.typing());
        page.key(new KeyInput(GLFW.GLFW_KEY_T, 17, 0));
        finger.until("something's written", 10, page::typing);
        page.type("hi");
        hears(finger, "LETTER 104 0", "LETTER 105 0");
        page.escape();
        finger.until("it goes on", 10, page::catches);

        // In another window, like the game itself.
        forget();
        focused(false);
        tick(finger, phone, 300);
        hears(finger, "THERE 0", "THERE 1");
        assertFalse(game.now().plays());
        focused(true);
        page.escape();
        finger.until("it goes on", 10, page::catches);

        // The control center comes down over it, and it stops until that's gone.
        forget();
        phone.shade.open(Shade.Over.CONTROLS);
        tick(finger, phone, 300);
        hears(finger, "THERE 0");
        assertFalse(page.plays() || page.catches());
        phone.shade.over = Shade.Over.NONE;
        tick(finger, phone, 600);
        hears(finger, "THERE 1");
        // Also at the side, where there's no mouse for it.
        page.escape();
        finger.until("it goes on", 10, page::catches);
        forget();
        finger.set("where", Phone.Where.HAND);
        tick(finger, phone, 600);
        hears(finger, "THERE 0");
        finger.set("where", Phone.Where.CLOSE);
        tick(finger, phone, 600);

        // Home, and back to where it was.
        forget();
        phone.home();
        tick(finger, phone, 500);
        hears(finger, "THERE 0");
        assertFalse(phone.films());
        phone.open(App.MINECRAFT);
        tick(finger, phone, 700);
        hears(finger, "THERE 1");
        assertTrue(phone.sideways());
        assertTrue(game.now().world(), "the same as before");
        shots.take("back");
        // Closed for good.
        phone.end(App.MINECRAFT);
        assertEquals(Second.State.OFF, game.state());
        assertFalse(phone.sideways());
        shots.close();
    }

    /** The first time, the newest release has to come from Mojang. */
    @Test
    void gets() throws Exception {
        Shots shots = new Shots("pocketgets");
        shots.wide = 760;
        shots.across = 2;
        Phone phone = shots.phone;
        long[] have = {0};
        CountDownLatch whole = new CountDownLatch(1), cleared = new CountDownLatch(1);
        Second.Start then = StandIn.start();
        game = new Second(folder, new Second.Start() {
            @Override
            public List<String> command(Path home, int wide, int high) throws IOException, InterruptedException {
                whole.await();
                return then.command(home, wide, high);
            }

            @Override
            public Second.Load gets() {
                return whole.getCount() == 0 ? Second.Load.NOTHING : new Second.Load(have[0], 412_300_000);
            }

            @Override
            public void clear() {
                cleared.countDown();
            }
        });
        phone.pocket = new Pocket(phone, game);
        phone.home.install(App.MINECRAFT);
        Finger finger = shots.finger;
        finger.pause(2500);
        phone.open(App.MINECRAFT);
        tick(finger, phone, 900);
        shots.take("getting nothing yet");
        have[0] = 187_400_000;
        tick(finger, phone, 900);
        shots.take("getting");
        shots.large("getting");
        // It goes on while the phone shows something else.
        phone.home();
        tick(finger, phone, 600);
        assertEquals(Second.State.STARTING, game.state());
        phone.open(App.MINECRAFT);
        whole.countDown();
        finger.until("there's a picture", 40, () -> {
            phone.pocket.tick();
            return game.pictures() > 2;
        });
        // Without the app, nobody needs all of that anymore.
        phone.delete(App.MINECRAFT);
        assertTrue(cleared.await(10, TimeUnit.SECONDS));
        assertEquals(Second.State.OFF, game.state());
        shots.close();
    }

    @Test
    void leaves() throws Exception {
        Shots shots = new Shots("pocketleaves");
        shots.wide = 400;
        shots.across = 2;
        Phone phone = phone(shots);
        Finger finger = shots.finger;
        finger.pause(2500);
        phone.open(App.MINECRAFT);
        finger.until("there's a picture", 40, () -> {
            phone.pocket.tick();
            return game.pictures() > 2;
        });
        tick(finger, phone, 400);
        PocketPage page = (PocketPage) phone.page();
        assertFalse(page.escape(), "at the first menu it puts the phone away");
        // It leaves by itself.
        game.key(301, 0, true, 0);
        finger.until("it's gone", 20, () -> game.state() == Second.State.FAILED);
        tick(finger, phone, 500);
        assertFalse(phone.sideways());
        shots.take("trouble");
        finger.click(Canvas.MIDDLE, 124);
        finger.until("it's back", 30, () -> {
            phone.pocket.tick();
            return game.pictures() > 2;
        });
        tick(finger, phone, 300);
        forget();
        float quit = Canvas.WIDTH / 2F + 8;
        finger.click(x(78, quit), y(78, quit));
        finger.until("the home screen is there", 20, () -> {
            phone.pocket.tick();
            return phone.page() == null;
        });
        shots.close();
    }

    @Test
    void models() throws Exception {
        Shots shots = new Shots("pocketmodels");
        shots.wide = 620;
        shots.across = 3;
        Phone phone = phone(shots);
        Finger finger = shots.finger;
        finger.pause(2500);
        for (Handset what : new Handset[]{Handset.ORIGINAL, Handset.SIX_S, Handset.TEN, Handset.AIR, Handset.DUO, Handset.DUO}) {
            boolean opened = what == Handset.DUO && phone.look().handset == Handset.DUO;
            phone.look().handset = what;
            if (opened) phone.fold();
            finger.pause(1200);
            phone.open(App.MINECRAFT);
            finger.until("there's a picture", 40, () -> {
                phone.pocket.tick();
                return game.pictures() > 2;
            });
            tick(finger, phone, 700);
            if (!game.now().world()) {
                game.mouse(300, 200);
                float wide = opened ? Canvas.WIDTH : Canvas.HEIGHT, high = opened ? Canvas.HEIGHT : Canvas.WIDTH;
                if (opened) finger.click(Canvas.X + wide / 2, Canvas.Y + high / 2 - 8);
                else finger.click(x(wide / 2, high / 2 - 5), y(wide / 2, high / 2 - 5));
            } else if (!game.now().plays()) game.key(256, 0, true, 0);
            finger.until("it's played on " + what, 20, () -> game.now().plays());
            tick(finger, phone, 500);
            shots.take(what.title + (opened ? " open" : ""));
            phone.home();
            tick(finger, phone, 500);
        }
        shots.close();
    }
}
