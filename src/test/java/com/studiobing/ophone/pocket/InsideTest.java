package com.studiobing.ophone.pocket;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** The inner side of the game on the phone, with the library the newest Minecraft has its window from, and a small program instead of the game. */
class InsideTest {
    @TempDir
    Path folder;

    private List<Path> library() {
        List<Path> all = new ArrayList<>();
        for (String one : System.getProperty("window").split(File.pathSeparator)) all.add(Path.of(one));
        return all;
    }

    /** Where the classes of these tests are, which is where the small program is. */
    private static String tests() {
        return Path.of(Plain.class.getProtectionDomain().getCodeSource().getLocation().getPath()).toString();
    }

    private Second.Start start() {
        return (home, wide, high) -> {
            List<String> files = new ArrayList<>(List.of(Patch.write(library(), 21, folder.resolve("own")).toString()));
            for (Path one : library()) files.add(one.toString());
            files.add(tests());
            List<String> all = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
            if (System.getProperty("os.name").contains("Mac")) all.add("-XstartOnFirstThread");
            all.addAll(List.of("-Djava.awt.headless=true", "-cp", String.join(File.pathSeparator, files), "com.studiobing.ophone.pocket.Inside", "com.studiobing.ophone.pocket.Plain", wide + "x" + high, "--one", "two"));
            return all;
        };
    }

    private List<String> said() {
        try {
            return Files.exists(folder.resolve("said.txt")) ? Files.readAllLines(folder.resolve("said.txt")) : List.of();
        } catch (IOException e) {
            return List.of();
        }
    }

    private void says(String line) throws Exception {
        try {
            SecondTest.until(line, () -> said().contains(line));
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + ", but " + said() + "\n" + Files.readString(folder.resolve("start.log")));
        }
    }

    private static int color(ByteBuffer pixels, int width, int x, int y) {
        return pixels.order(ByteOrder.BIG_ENDIAN).getInt((y * width + x) * 4);
    }

    private static void press(Second game, int key, int mods) {
        game.key(key, 0, true, mods);
        game.key(key, 0, false, 0);
    }

    @Test
    void plays() throws Exception {
        Second game = new Second(folder, start());
        try {
            game.open(1000, 462);
            try {
                SecondTest.until("there's a picture", () -> game.pictures() > 10 || game.state() == Second.State.FAILED);
                assertEquals(Second.State.ON, game.state());
            } catch (AssertionError e) {
                throw new AssertionError(said() + Files.readString(folder.resolve("start.log")), e);
            }
            says("told --one two");
            says("hidden true");
            says("full false density 1.0");
            says("still hidden true");
            assertTrue(game.take((pixels, width, height) -> {
                assertEquals(1000, width);
                assertEquals(462, height);
                // The first line is the lowest one, and everything's solid.
                assertEquals(0x00FF00FF, color(pixels, width, 500, 5));
                assertEquals(0x0000FFFF, color(pixels, width, 500, 455));
                assertEquals(0xFF0000FF, color(pixels, width, 3, 3) & 0xFFFF00FF);
            }));
            SecondTest.until("its first menu is there", () -> game.now().title() && !game.now().world() && !game.now().plays());

            // Another size, without a real window.
            game.size(640, 300);
            says("window 640 300");
            says("pixels 640 300");
            int[] size = new int[1];
            SecondTest.until("it's smaller", () -> {
                game.take((pixels, width, height) -> {
                    size[0] = width;
                    if (width == 640) assertEquals(0x0000FFFF, color(pixels, width, 600, 295));
                });
                return size[0] == 640;
            });

            game.mouse(200, 100);
            game.button(1, true, 0);
            game.button(1, false, 0);
            for (String line : List.of("mouse 200.0 100.0 200.0 100.0", "button 3 true 200.0 100.0 0", "button 3 false 200.0 100.0 0")) says(line);
            SecondTest.until("the mouse belongs to it", () -> game.now().plays() && game.now().world() && !game.now().title());
            game.move(7, -3);
            game.wheel(0, 1);
            says("mouse 200.0 100.0 7.0 -3.0");
            says("wheel 0.0 1.0");

            // W with shift, twice as it's held, and up again.
            game.key(GLFW.GLFW_KEY_W, 0, true, GLFW.GLFW_MOD_SHIFT);
            game.key(GLFW.GLFW_KEY_W, 0, true, GLFW.GLFW_MOD_SHIFT);
            game.key(GLFW.GLFW_KEY_W, 0, false, 0);
            for (String line : List.of("key W 119 1 true false 1 1", "key W 119 1 true true 1 1", "key W 119 0 false false 0 0")) says(line);
            // The finger says nothing about Shift, and it still counts, but not anymore once it's up, whatever the system says by then.
            game.key(GLFW.GLFW_KEY_RIGHT_SHIFT, 0, true, 0);
            game.button(2, true, 0);
            game.button(2, false, 0);
            game.key(GLFW.GLFW_KEY_RIGHT_SHIFT, 0, false, GLFW.GLFW_MOD_SHIFT);
            game.button(3, true, 0);
            game.button(3, false, 0);
            for (String line : List.of("key Right Shift 1073742053 2 true false 1 2", "button 2 true 200.0 100.0 2", "button 2 false 200.0 100.0 2", "key Right Shift 1073742053 0 false false 0 0", "button 4 true 200.0 100.0 0")) says(line);
            press(game, GLFW.GLFW_KEY_T, 0);
            SecondTest.until("something's written", () -> game.now().writes());
            game.letter('h', 0);
            game.letter(0x1F600, 0);
            says("text h");
            says("text " + Character.toString(0x1F600));
            press(game, GLFW.GLFW_KEY_ESCAPE, 0);
            SecondTest.until("nothing's written anymore", () -> !game.now().writes() && game.now().plays());

            // Nobody looks: it's told, nothing stays down, and there are no more pictures.
            game.key(GLFW.GLFW_KEY_SPACE, 0, true, 0);
            game.button(0, true, 0);
            says("button 1 true 200.0 100.0 0");
            game.there(false);
            says("focus false");
            says("key Space 32 0 false false 0 0");
            says("button 1 false 200.0 100.0 0");
            Thread.sleep(300);
            while (game.take((pixels, width, height) -> {
            })) Thread.sleep(20);
            long before = game.pictures();
            for (int i = 0; i < 25; i++) {
                Thread.sleep(20);
                assertFalse(game.take((pixels, width, height) -> {
                }), "nobody looks at it");
            }
            assertEquals(before, game.pictures());
            game.there(true);
            says("focus true");
            SecondTest.until("there are pictures again", () -> {
                game.take((pixels, width, height) -> {
                });
                return game.pictures() > before + 5;
            });
            press(game, GLFW.GLFW_KEY_ESCAPE, 0);
            SecondTest.until("there's a menu", () -> !game.now().plays() && !game.now().title());
            assertFalse(said().stream().anyMatch(line -> line.startsWith("nobody's") || line.startsWith("trouble")), said().toString());
            game.close();
            says("left");
        } finally {
            game.close();
        }
    }

    /** One that stops by itself before it has shown anything isn't one that somebody has left. */
    @Test
    void fits() throws Exception {
        Path one = Patch.write(library(), 21, folder), same = Patch.write(library(), 21, folder);
        assertEquals(one, same);
        try (Stream<Path> all = Files.list(folder)) {
            assertEquals(1, all.count(), "the same one isn't written twice");
        }
        // Everything that runs in there has to be in the list.
        try (Stream<Path> all = Files.list(Path.of(Inside.class.getProtectionDomain().getCodeSource().getLocation().toURI()).resolve("com/studiobing/ophone/pocket"))) {
            for (String name : all.map(file -> file.getFileName().toString().replace(".class", "")).filter(name -> name.matches("(Inside|Line|Side|Awake|Keys)(\\$\\w+)?")).toList()) assertTrue(Patch.OWN.contains(name), name);
        }
        IOException none = assertThrows(IOException.class, () -> Patch.write(library().stream().filter(file -> !file.toString().contains("sdl")).toList(), 21, folder));
        assertTrue(none.getMessage().contains("This Minecraft has no"), none.getMessage());
    }

    @Test
    void keys() {
        for (var one : Map.of(GLFW.GLFW_KEY_A, 4, GLFW.GLFW_KEY_Z, 29, GLFW.GLFW_KEY_1, 30, GLFW.GLFW_KEY_0, 39, GLFW.GLFW_KEY_ESCAPE, 41, GLFW.GLFW_KEY_F1, 58, GLFW.GLFW_KEY_F12, 69, GLFW.GLFW_KEY_LEFT_SHIFT, 225, GLFW.GLFW_KEY_UP, 82, GLFW.GLFW_KEY_KP_0, 98).entrySet())
            assertEquals(one.getValue(), Keys.place(one.getKey()));
        assertEquals(224, Keys.place(GLFW.GLFW_KEY_LEFT_CONTROL));
        assertEquals(44, Keys.place(GLFW.GLFW_KEY_SPACE));
        assertEquals(56, Keys.place(GLFW.GLFW_KEY_SLASH));
        assertEquals(231, Keys.place(GLFW.GLFW_KEY_RIGHT_SUPER));
        assertEquals(0, Keys.place(-1));
        assertEquals(0x1 | 0x40 | 0x400, Keys.with(GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER));
    }

    @Test
    void opaque() {
        ByteBuffer from = ByteBuffer.allocateDirect(20).order(ByteOrder.LITTLE_ENDIAN), to = ByteBuffer.allocateDirect(20).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 5; i++) from.putInt(i * 4, 0x20102030 + i);
        Inside.opaque(org.lwjgl.system.MemoryUtil.memAddress(from), org.lwjgl.system.MemoryUtil.memAddress(to), 20);
        for (int i = 0; i < 5; i++) assertEquals(0xFF102030 + i, to.getInt(i * 4));
    }
}
