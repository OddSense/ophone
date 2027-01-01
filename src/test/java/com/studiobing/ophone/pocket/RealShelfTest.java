package com.studiobing.ophone.pocket;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * With -Pdownload=(a folder): gets the real newest release from Mojang, and checks that its own Java and its own window library work with the phone. The
 * game itself isn't started: the small program of {@link InsideTest} takes its place.
 */
@EnabledIfSystemProperty(named = "download", matches = ".+")
class RealShelfTest {
    @Test
    void gets() throws Exception {
        Path folder = Path.of(System.getProperty("download")), home = folder.resolve("home"), launcher = Path.of(System.getProperty("user.home"), "Library/Application Support/ModrinthApp/meta/assets");
        Shelf shelf = new Shelf(folder.resolve("minecraft"), launcher, Shelf.Source.MOJANG, new Shelf.Player("Player", "00000000000000000000000000000000"), "test");
        Thread tells = new Thread(() -> {
            try {
                while (true) {
                    Thread.sleep(5000);
                    System.out.println("LIVE " + shelf.gets());
                }
            } catch (InterruptedException e) {
                // It's there.
            }
        });
        tells.setDaemon(true);
        tells.start();
        long began = System.nanoTime();
        List<String> command = shelf.command(home, 1000, 462);
        tells.interrupt();
        System.out.println("LIVE got it in " + (System.nanoTime() - began) / 1_000_000_000 + " s");
        began = System.nanoTime();
        assertEquals(command, shelf.command(home, 1000, 462));
        System.out.println("LIVE again in " + (System.nanoTime() - began) / 1_000_000 + " ms");
        int main = command.indexOf("com.studiobing.ophone.pocket.Inside");
        System.out.println("LIVE " + command.subList(main, command.size()));
        for (String one : command.get(command.indexOf("-cp") + 1).split(File.pathSeparator)) assertTrue(Files.isRegularFile(Path.of(one)), one);

        // Its Java, its library, and everything it's told, but not the game.
        List<String> plain = new ArrayList<>(command);
        plain.set(main + 1, "com.studiobing.ophone.pocket.Plain");
        int path = plain.indexOf("-cp") + 1;
        // The last one is the game itself.
        assertTrue(plain.get(path).endsWith("client.jar"));
        plain.set(path, plain.get(path).substring(0, plain.get(path).lastIndexOf(File.pathSeparatorChar)) + File.pathSeparator + Path.of(Plain.class.getProtectionDomain().getCodeSource().getLocation().getPath()));
        Files.deleteIfExists(home.resolve("said.txt"));
        Second game = new Second(home, (at, wide, high) -> plain);
        try {
            game.open(1000, 462);
            SecondTest.until("there's a picture", () -> game.pictures() > 10 || game.state() == Second.State.FAILED);
            assertEquals(Second.State.ON, game.state(), Files.readString(home.resolve("start.log")));
            game.button(0, true, 0);
            SecondTest.until("the mouse belongs to it", () -> game.now().plays());
            System.out.println("LIVE " + Files.readAllLines(home.resolve("said.txt")));
        } finally {
            game.close();
        }
    }
}
