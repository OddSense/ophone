package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The map, drawn by the game of a world of the game's blocks. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class MapTest {
    private static final int W = 2940, H = 1846;
    private final File folder = new File(System.getProperty("pictures"));
    private Phone phone;
    private Path temp;

    private void look(int times) throws Exception {
        MinecraftClient client = MinecraftClient.getInstance();
        long start = System.nanoTime();
        for (int i = 0; i < times; i++) {
            phone.atlas.tick(client);
            if (i % 20 == 0) Thread.sleep(5);
        }
        System.out.printf("looking around: %.2f ms a tick%n", (System.nanoTime() - start) / 1e6 / times);
    }

    private BufferedImage draw(String name) throws Exception {
        BufferedImage image = null;
        // Its pieces are drawn in the background, and again once the ones next to them are there.
        for (int i = 0; i < 5; i++) {
            PictureTest.set(phone, Phone.class, "lastDrawn", System.nanoTime());
            image = Studio.draw(W / 4, H / 4, 4, 0xFF7FA6C9, context -> phone.draw(context, -1, -1));
            Thread.sleep(320);
        }
        Studio.save(image, new File(folder, "phone-" + name + ".png"));
        return image;
    }

    @Test
    void map() throws Exception {
        Studio.open();
        MinecraftClient client = MinecraftClient.getInstance();
        TestWorld.putAny(net.minecraft.util.thread.ThreadExecutor.class, client, "tasks", new java.util.concurrent.ConcurrentLinkedQueue<>());
        String skin = System.getProperty("skin");
        Stage stage = new Stage(skin == null ? null : Path.of(skin), false);
        temp = Files.createTempDirectory("ophone-map");
        Settings settings = new Settings(temp.resolve("ophone.json"));
        phone = new Phone(settings, new Web(temp, settings, List.of()), new Photos(temp), new PictureTest.CallsPictures());
        old(temp.resolve("world"));
        phone.enter(temp.resolve("world"));
        look(1500);
        phone.places.add(new Places.Place("House", Atlas.name(stage.world), 18, -10));
        PictureTest.set(phone, Phone.class, "where", Phone.Where.CLOSE);
        PictureTest.set(phone, Phone.class, "locked", false);
        PictureTest.set(phone, Phone.class, "lift", 1F);
        PictureTest.set(phone, Phone.class, "out", 1F);
        PictureTest.set(phone, Phone.class, "close", 1F);
        PictureTest.set(phone, Phone.class, "changed", -10_000L);
        draw("map-widget");
        phone.open(App.MAPS);
        PictureTest.set(phone, Phone.class, "changed", -10_000L);
        draw("map");
        MapsPage page = (MapsPage) phone.page();

        // What's tapped is what's there, on the ground as well as on a hill.
        for (int[] at : new int[][]{{3, 5}, {-30, 20}, {40, 40}, {60, -20}}) {
            int ground = Stage.ground(at[0], at[1]), v = at[1] - ground - 1;
            int[] under = phone.atlas.under(at[0], v);
            int shown = phone.atlas.show(at[0], at[1]);
            // It could be behind something.
            if (shown == v) assertArrayEquals(at, under, "at " + at[0] + ", " + at[1]);
            else System.out.println("hidden: " + at[0] + ", " + at[1] + " at " + ground + ", shown at " + (at[1] - shown - 1));
        }
        // Going up doesn't move anybody on the map.
        var player = client.player;
        double east = player.getX(), south = player.getZ();
        int feet = Stage.ground((int) Math.floor(east), (int) Math.floor(south)) + 1;
        ((Stage.Player) player).flies = true;
        for (double up : new double[]{0.4, 1.3, 12, 60, 180}) {
            stage.move(east, feet + up, south, player.getYaw());
            for (int i = 0; i < 40; i++) {
                MapsPage.down(player);
                Thread.sleep(20);
            }
            assertEquals(south - feet, MapsPage.down(player), 0.02, "this high up: " + up);
        }
        draw("map-flying");
        ((Stage.Player) player).flies = false;
        // Nor does digging down, and in a cellar it's the floor.
        for (int[] deep : new int[][]{{feet - 50, feet}, {feet - 5, feet - 5}}) {
            stage.move(east, deep[0], south, player.getYaw());
            for (int i = 0; i < 40; i++) {
                MapsPage.down(player);
                Thread.sleep(20);
            }
            assertEquals(south - deep[1], MapsPage.down(player), 0.02, "at " + deep[0]);
        }
        stage.move(east, feet, south, player.getYaw());
        for (float zoom : new float[]{4, 1, 0.4F, 0.125F}) {
            PictureTest.set(page, MapsPage.class, "zoom", zoom);
            draw("map-" + zoom);
        }
        PictureTest.set(page, MapsPage.class, "zoom", 1.5F);
        ((net.minecraft.client.world.ClientWorld.Properties) client.world.getLevelProperties()).setTimeOfDay(24000L * 12 + 18000);
        draw("map-night");
        ((net.minecraft.client.world.ClientWorld.Properties) client.world.getLevelProperties()).setTimeOfDay(24000L * 12 + 12800);
        draw("map-evening");

        // It's all there again the next time.
        int before = phone.atlas.show(18, -10);
        phone.enter(null);
        stage.move(9000, 70, 9000, 0);
        phone.enter(temp.resolve("world"));
        phone.atlas.tick(client);
        phone.atlas.picture(0, -1);
        Thread.sleep(400);
        assertEquals(before, phone.atlas.show(18, -10));

        // Somewhere nobody has been yet there's only paper.
        phone.enter(temp.resolve("empty"));
        phone.open(App.MAPS);
        PictureTest.set(phone, Phone.class, "changed", -10_000L);
        BufferedImage paper = draw("map-empty");
        int white = 0, all = paper.getWidth() * paper.getHeight();
        for (int y = 0; y < paper.getHeight(); y += 4) for (int x = 0; x < paper.getWidth(); x += 4) if ((paper.getRGB(x, y) & 0xF8F8F8) == 0xF8F8F8) white++;
        assertTrue(white * 16 > all * 0.12, "only " + white * 1600 / all + "% is white");

        new Stage(null, true);
        phone.enter(temp.resolve("nether"));
        look(1500);
        phone.open(App.MAPS);
        PictureTest.set(phone, Phone.class, "changed", -10_000L);
        draw("map-nether");
        phone.atlas.close();
        long size = 0;
        try (var files = Files.walk(temp.resolve("world"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) size += Files.size(file);
        }
        System.out.println("saved: " + size / 1024 + " KB");
        assertTrue(size > 0);
        Stage.leave();
    }

    /** What the last version saved: 512 by 512 blocks of the colors of the game's maps. */
    private static void old(Path world) throws IOException {
        Path file = world.resolve("map/minecraft_overworld/0.-1.gz");
        Files.createDirectories(file.getParent());
        byte[] colors = new byte[512 * 512];
        for (int z = 0; z < 512; z++) for (int x = 0; x < 512; x++) colors[z * 512 + x] = (byte) (x > 420 ? 0 : (Math.sin(x / 20.0) + Math.cos(z / 30.0) > 0.4 ? 12 : 1) * 4 + 2);
        try (var out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write(colors);
        }
    }
}
