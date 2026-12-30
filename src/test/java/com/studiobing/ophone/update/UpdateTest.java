package com.studiobing.ophone.update;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Finding and installing newer versions, only with a made-up GitHub and made-up mods. */
class UpdateTest {
    private static final String NEEDS = "{\"fabricloader\":\">=0.16.0\",\"minecraft\":\"~1.21.11\",\"java\":\">=21\",\"fabric-api\":\"*\"}";

    private static void until(String what, BooleanSupplier done) throws InterruptedException {
        long end = System.nanoTime() + 20_000_000_000L;
        while (!done.getAsBoolean()) {
            if (System.nanoTime() > end) throw new AssertionError("Never happened: " + what);
            Thread.sleep(10);
        }
    }

    private static Set<String> there(Github github) throws IOException {
        try (Stream<Path> all = Files.list(github.mods)) {
            return all.map(one -> one.getFileName().toString()).collect(Collectors.toSet());
        }
    }

    @Test
    void installs() throws Exception {
        try (Github github = new Github("0.13.0")) {
            byte[] file = Github.jar("0.14.0", NEEDS, 90_000);
            github.release("0.14.0", file, "New things");
            github.slow = 8;
            Updater updater = github.updater("0.13.0");
            assertFalse(updater.waits());
            updater.tick();
            until("found", () -> updater.state() == Updater.State.THERE);
            assertEquals("0.14.0", updater.release().version());
            assertEquals("New things", updater.release().notes());
            assertTrue(updater.waits());
            updater.tick();
            Thread.sleep(200);
            assertEquals(1, github.asked.get(), "not again for hours");
            assertEquals(0, github.loaded.get(), "nothing happens before somebody wants it");
            assertEquals(Set.of("ophone-0.13.0.jar", "other-1.0.jar"), there(github));

            updater.install();
            updater.install();
            until("on its way", () -> updater.part() > 0.2F);
            assertTrue(updater.state() == Updater.State.LOADS && !updater.waits());
            assertFalse(there(github).contains("ophone-0.14.0.jar"), "never half of one");
            until("installed", () -> updater.state() == Updater.State.READY);
            assertEquals(1, github.loaded.get());
            assertArrayEquals(file, Files.readAllBytes(github.mods.resolve("ophone-0.14.0.jar")));
            assertEquals(Set.of("ophone-0.13.0.jar", "ophone-0.14.0.jar", "other-1.0.jar"), there(github), "the running one stays until the game closes");
            assertEquals(github.jar, updater.old());

            // The game closes.
            updater.clear();
            assertEquals(Set.of("ophone-0.14.0.jar", "other-1.0.jar"), there(github));
        }
    }

    /** Where a file that's in use can't be deleted, the new version does it. */
    @Test
    void tidies() throws Exception {
        try (Github github = new Github("0.13.0")) {
            github.release("0.14.0", Github.jar("0.14.0", NEEDS, 10), "");
            Updater updater = github.updater("0.13.0");
            updater.tick();
            until("found", () -> updater.state() == Updater.State.THERE);
            updater.install();
            until("installed", () -> updater.state() == Updater.State.READY);
            Files.write(github.mods.resolve("ophone-0.15.0.jar.part"), new byte[9]);
            String note = Files.readString(github.memory);
            // Somebody has taken the new one out again, so the old one runs and has nothing to delete but what's half.
            github.updater("0.13.0").tidy();
            assertTrue(Files.exists(github.jar));
            assertFalse(Files.exists(github.memory));
            Files.writeString(github.memory, note);
            assertFalse(Files.exists(github.mods.resolve("ophone-0.15.0.jar.part")));
            Updater next = new Updater(new Updater.Installed("0.14.0", github.mods.resolve("ophone-0.14.0.jar"), id -> null), github.memory, "", "");
            next.tidy();
            assertEquals(Set.of("ophone-0.14.0.jar", "other-1.0.jar"), there(github));
            assertFalse(Files.exists(github.memory));
            next.tidy();
            // Something else with that name stays.
            Files.writeString(github.memory, "{\"old\":\"../mods/other-1.0.jar\"}");
            next.tidy();
            assertEquals(Set.of("ophone-0.14.0.jar", "other-1.0.jar"), there(github));
        }
    }

    /** Anything that isn't exactly right leaves everything as it was. */
    @Test
    void refuses() throws Exception {
        try (Github github = new Github("0.13.0")) {
            byte[] good = Github.jar("0.14.0", NEEDS, 5000), other = Github.jar("0.14.0", NEEDS, 5001);
            Set<String> before = there(github);
            for (String wrong : List.of("sum", "short", "long", "needs", "version", "id")) {
                byte[] file = switch (wrong) {
                    case "needs" -> Github.jar("0.14.0", "{\"minecraft\":\"~26.3\"}", 10);
                    case "version" -> Github.jar("0.12.0", NEEDS, 10);
                    case "id" -> new String(Github.jar("0.14.0", NEEDS, 0), java.nio.charset.StandardCharsets.ISO_8859_1).getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
                    default -> good;
                };
                if (wrong.equals("id")) file = new byte[]{'P', 'K', 3, 4, 0};
                github.release("0.14.0", file, "");
                if (wrong.equals("sum")) github.file = flipped(good);
                if (wrong.equals("short")) github.file = java.util.Arrays.copyOf(good, good.length - 7);
                if (wrong.equals("long")) github.file = other.length > good.length ? other : java.util.Arrays.copyOf(good, good.length + 9);
                Updater updater = github.updater("0.13.0");
                updater.tick();
                until("found", () -> updater.state() == Updater.State.THERE);
                updater.install();
                until("refused: " + wrong, () -> updater.state() == Updater.State.FAILED);
                assertEquals(before, there(github), wrong);
                assertFalse(Files.exists(github.memory), wrong);
                assertNull(updater.old());
                assertTrue(updater.waits());
                if (!wrong.equals("sum")) continue;
                // The next try may work.
                github.file = good;
                updater.install();
                until("installed", () -> updater.state() == Updater.State.READY);
                Files.delete(github.mods.resolve("ophone-0.14.0.jar"));
                Files.delete(github.memory);
            }
        }
    }

    private static byte[] flipped(byte[] file) {
        byte[] copy = file.clone();
        copy[copy.length / 2] ^= 1;
        return copy;
    }

    @Test
    void onlyNewerOnes() throws Exception {
        try (Github github = new Github("0.13.0")) {
            for (String version : new String[]{"0.13.0", "0.12.9", "0.9.2", "nonsense!"}) {
                github.release(version, Github.jar("0.14.0", NEEDS, 10), "");
                Updater updater = github.updater("0.13.0");
                updater.tick();
                until(version, () -> updater.state() == Updater.State.CURRENT);
                assertNull(updater.release());
                updater.install();
                assertEquals(Updater.State.CURRENT, updater.state());
            }
            assertTrue(Release.newer("0.13.1", "0.13.0") && Release.newer("0.100.0", "0.99.0") && Release.newer("1.0.0", "0.13.0") && !Release.newer("0.9.2", "0.13.0"));

            // Without an answer nobody knows, and somebody can ask again.
            github.code = 500;
            Updater updater = github.updater("0.13.0");
            updater.tick();
            until("no answer", () -> github.asked.get() == 5 && updater.state() == Updater.State.RESTS);
            github.code = 200;
            github.release("0.14.0", Github.jar("0.14.0", NEEDS, 10), "");
            updater.again();
            until("found", () -> updater.state() == Updater.State.THERE);
            github.code = 404;
            Updater none = github.updater("0.13.0");
            none.tick();
            until("there's no release", () -> none.state() == Updater.State.CURRENT);
        }
    }

    @Test
    void reads() throws Exception {
        try (Github github = new Github("0.13.0")) {
            byte[] file = Github.jar("0.14.0", NEEDS, 10);
            String from = github.at("/download/");
            assertNotNull(Release.read(github.release("0.14.0", file, ""), from, "1.21.11"));
            JsonObject draft = github.release("0.14.0", file, "");
            draft.addProperty("prerelease", true);
            assertNull(Release.read(draft, from, "1.21.11"));
            JsonObject elsewhere = github.release("0.14.0", file, "");
            asset(elsewhere).addProperty("browser_download_url", "https://example.com/download/ophone-0.14.0.jar");
            assertNull(Release.read(elsewhere, from, "1.21.11"), "only from its own place");
            JsonObject unknown = github.release("0.14.0", file, "");
            asset(unknown).remove("digest");
            assertNull(Release.read(unknown, from, "1.21.11"), "nobody could check it");
            // A release with a jar for each version of the game.
            JsonObject two = github.release("0.14.0", file, "");
            JsonObject own = asset(two).deepCopy();
            own.addProperty("name", "ophone-0.14.0+26.3.jar");
            two.getAsJsonArray("assets").add(own);
            assertEquals("ophone-0.14.0.jar", Release.read(two, from, "1.21.11").file());
            assertEquals("ophone-0.14.0+26.3.jar", Release.read(two, from, "26.3").file());
            asset(two).addProperty("name", "ophone-0.14.0-sources.jar");
            assertNull(Release.read(two, from, "1.21.11"));
        }
    }

    private static JsonObject asset(JsonObject release) {
        return release.getAsJsonArray("assets").get(0).getAsJsonObject();
    }

    // ---------------------------------------------------------------- starting it again

    @Test
    void sameAsBefore() {
        List<String> known = List.of("-Xmx4G", "-Dmodrinth.internal.ipc.host=1", "-Dmodrinth.internal.ipc.port=2", "-agentlib:jdwp=x", "-Dfabric=1");
        assertEquals(List.of("-Xmx4G", "-Dfabric=1"), Restart.options(known, List.of("-Xdock:name=Minecraft"), false));
        assertEquals(List.of("-Xmx4G", "-Dfabric=1", "-Xdock:name=Minecraft", "-XstartOnFirstThread"), Restart.options(known, List.of("-Xdock:name=Minecraft", "-Xmx4G", "-XstartOnFirstThread"), true));
        assertEquals(List.of("--username", "Milo", "--versionType", "release"), Restart.game(List.of("--username", "Milo", "--versionType", "Fabric")));
        assertEquals(List.of("--versionType", "modified"), Restart.game(List.of("--versionType", "modified/Fabric")));
        assertEquals(List.of("--versionType"), Restart.game(List.of("--versionType")));
    }

    /** The little program that waits for the game to close, with programs that aren't the game. */
    @Test
    void waitsForTheEnd() throws Exception {
        Path folder = Files.createTempDirectory("ophone-relaunch"), said = folder.resolve("started again"), old = Files.write(folder.resolve("old.jar"), new byte[3]);
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Path program = Files.writeString(folder.resolve("Program.java"), "class Program { public static void main(String[] a) throws Exception { if (a.length == 0) Thread.sleep(3000); else java.nio.file.Files.writeString(java.nio.file.Path.of(a[0]), a[1]); } }");
        Process game = new ProcessBuilder(java, "-Djava.awt.headless=true", program.toString()).start();
        Relaunch.after(game.toHandle(), java, List.of(java, "-Djava.awt.headless=true", program.toString(), said.toString(), "a secret \u00e4"), old);
        Thread.sleep(1200);
        assertTrue(game.isAlive() && Files.exists(old) && !Files.exists(said), "not before it has closed");
        game.waitFor();
        until("the next one", () -> {
            try {
                return Files.exists(said) && Files.readString(said).equals("a secret \u00e4");
            } catch (IOException e) {
                return false;
            }
        });
        assertFalse(Files.exists(old));
    }
}
