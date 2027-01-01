package com.studiobing.ophone.pocket;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** The second game, played by a stand-in: how it's started, that both understand each other, and that none of them is ever left over. */
class SecondTest {
    @TempDir
    Path folder;

    static void until(String what, BooleanSupplier is) throws InterruptedException {
        long end = System.nanoTime() + 40_000_000_000L;
        while (!is.getAsBoolean()) {
            assertTrue(System.nanoTime() < end, "It took too long until " + what);
            Thread.sleep(5);
        }
    }

    private boolean heard(String line) {
        try {
            return Files.exists(folder.resolve("heard.txt")) && Files.readAllLines(folder.resolve("heard.txt")).contains(line);
        } catch (java.io.IOException e) {
            return false;
        }
    }

    private static long running() {
        return ProcessHandle.current().children().filter(one -> one.info().commandLine().orElse(one.info().command().orElse("")).contains("java")).filter(ProcessHandle::isAlive).count();
    }

    @Test
    void talks() throws Exception {
        long before = running();
        Second game = new Second(folder, StandIn.start("stranger"));
        game.open(640, 296);
        assertEquals(Second.State.STARTING, game.state());
        until("it's there", () -> game.state() == Second.State.ON);
        until("there's a picture", () -> game.pictures() > 0);
        AtomicInteger seen = new AtomicInteger();
        assertTrue(game.take((pixels, width, height) -> {
            assertEquals(640, width);
            assertEquals(296, height);
            assertEquals(640 * 296 * 4, pixels.remaining());
            // The sky is the last line, and nothing's see-through.
            int color = pixels.order(ByteOrder.LITTLE_ENDIAN).getInt((295 * 640 + 600) * 4), ground = pixels.getInt(600 * 4);
            assertEquals(255, color >>> 24);
            assertTrue((color >> 16 & 255) > (color & 255), "more blue than red up there");
            assertTrue((ground >> 8 & 255) > (ground >> 16 & 255), "green down there");
            seen.incrementAndGet();
        }));
        assertEquals(1, seen.get());
        until("it goes on", () -> game.take((pixels, width, height) -> seen.incrementAndGet()));

        // Not one more than two on their way, as nobody takes them.
        Thread.sleep(400);
        long stuck = game.pictures();
        Thread.sleep(400);
        assertTrue(game.pictures() - stuck > 5, "those that nobody has seen make room for newer ones");

        until("the menu is there", () -> game.now().title());
        game.size(800, 370);
        until("the size is another one", () -> {
            int[] size = new int[1];
            game.take((pixels, width, height) -> size[0] = width);
            return size[0] == 800;
        });
        game.mouse(400, 185);
        game.button(0, true, 0);
        game.button(0, false, 0);
        until("it's in its world", () -> game.now().world() && game.now().plays());
        game.move(3, 4);
        game.wheel(0, -1);
        game.key(87, 13, true, 2);
        game.letter(0x1F600, 0);
        game.volume(0.5F);
        for (String line : List.of("MOUSE 400 185", "BUTTON 0 1 0", "MOVE 3 4", "WHEEL 0 -1", "KEY 87 13 1 2", "LETTER 128512 0", "VOLUME 0.5"))
            until(line + " is heard", () -> heard(line));
        game.there(false);
        until("it stops for a while", () -> !game.now().plays());
        Thread.sleep(200);
        long pictures = game.pictures();
        Thread.sleep(300);
        assertEquals(pictures, game.pictures(), "nobody looks at it");
        game.close();
        assertEquals(Second.State.OFF, game.state());
        until("it's gone", () -> running() <= before);
        assertTrue(heard("LEAVE "));
    }

    @Test
    void ends() throws Exception {
        long before = running();
        Second game = new Second(folder, StandIn.start("never"));
        game.open(320, 148);
        until("it has failed", () -> game.state() == Second.State.FAILED);
        game.forgive();
        assertEquals(Second.State.OFF, game.state());

        Second none = new Second(folder, (home, wide, high) -> List.of(folder.resolve("nothing").toString()));
        none.open(320, 148);
        until("there's nothing to start", () -> none.state() == Second.State.FAILED);

        // Stops in the middle, and starts again.
        Second again = new Second(folder, StandIn.start());
        again.open(320, 148);
        until("it's there", () -> again.state() == Second.State.ON);
        again.key(301, 0, true, 0);
        until("it has crashed", () -> again.state() == Second.State.FAILED);
        again.forgive();
        again.open(320, 148);
        until("it's back", () -> again.state() == Second.State.ON && again.pictures() > 0);
        // Its own button for leaving.
        again.mouse(160, 100);
        again.button(0, false, 0);
        until("it has left by itself", () -> again.state() == Second.State.OFF);

        // Closed before it has said anything.
        Second slow = new Second(folder, StandIn.start("slow"));
        slow.open(320, 148);
        Thread.sleep(300);
        slow.close();
        until("nothing's left", () -> running() <= before);
        assertEquals(Second.State.OFF, slow.state());
    }

    @Test
    void settings() throws Exception {
        Path from = folder.resolve("options.txt"), to = folder.resolve("phone.txt");
        Files.write(from, List.of("version:4671", "lang:de_de", "renderDistance:32", "key_key.forward:key.keyboard.w", "key_key.ophone.open:key.keyboard.y", "resourcePacks:[\"x\"]", "lastServer:play.example.com", "gamma:12.0", "soundDevice:\"\""));
        Second.settings(from, to);
        List<String> own = Files.readAllLines(to);
        assertTrue(own.containsAll(List.of("version:4671", "lang:de_de", "key_key.forward:key.keyboard.w", "renderDistance:7", "renderClouds:\"true\"", "onboardAccessibility:false")), own.toString());
        assertFalse(own.stream().anyMatch(one -> one.contains("example.com") || one.contains("ophone") || one.contains("resourcePacks") || one.contains("12.0")), own.toString());
        Files.write(to, List.of("mine"));
        Second.settings(from, to);
        assertEquals(List.of("mine"), Files.readAllLines(to), "the player's own from then on");
        // One from before gets the other clouds once. Who wants the flat ones after that keeps them.
        Files.delete(folder.resolve("clouds.txt"));
        List<String> flat = List.of("fov:0.5", "renderClouds:\"fast\"", "maxFps:60");
        Files.write(to, flat);
        Second.settings(from, to);
        assertEquals(List.of("fov:0.5", "renderClouds:\"true\"", "maxFps:60"), Files.readAllLines(to));
        Files.write(to, flat);
        Second.settings(from, to);
        assertEquals(flat, Files.readAllLines(to));
    }
}
