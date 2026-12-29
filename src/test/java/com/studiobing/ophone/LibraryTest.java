package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Photos app with two years of photos and a video in it. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class LibraryTest {
    private static BufferedImage world;

    /** Somewhere in the picture of the game, another place for every number. */
    static BufferedImage view(int number, int wide, int high) throws Exception {
        if (world == null) world = javax.imageio.ImageIO.read(new File(System.getProperty("behind")));
        BufferedImage photo = new BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB);
        int tall = Math.min(world.getHeight(), world.getHeight() * (number % 4 + 3) / 7), across = Math.min(world.getWidth(), tall * wide / high), x = (world.getWidth() - across) * (number * 37 % 100) / 100, y = (world.getHeight() - tall) * (number * 53 % 80) / 100;
        Graphics2D g = photo.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(world, 0, 0, wide, high, x, y, x + across, y + tall, null);
        g.dispose();
        return photo;
    }

    static NativeImage image(BufferedImage from) {
        NativeImage image = new NativeImage(from.getWidth(), from.getHeight(), false);
        for (int y = 0; y < from.getHeight(); y++) for (int x = 0; x < from.getWidth(); x++) image.setColorArgb(x, y, 0xFF000000 | from.getRGB(x, y));
        return image;
    }

    /** A video that looks around, with a quiet tone. */
    static Path film(Path to, int seconds, int start) throws Exception {
        try (Reel.Writer writer = new Reel.Writer(to, 360, 640)) {
            BufferedImage large = view(start, 360 + seconds * 30 * 4, 640);
            for (int i = 0; i < seconds * 30; i++) try (NativeImage image = image(large.getSubimage(i * 4, 0, 360, 640))) {
                writer.frame(Jpeg.pack(image, 70), i * 1000 / 30);
            }
            short[] tone = new short[2 * Reel.RATE * seconds];
            for (int i = 0; i < tone.length; i++) tone[i] = (short) (Math.sin(i / 2 * 440 * Math.PI * 2 / Reel.RATE) * 3000 * (i / 2 % Reel.RATE < 6000 ? 1 : 0.1));
            writer.sound(tone, tone.length / 2);
            writer.finish(seconds * 1000);
        }
        return to;
    }

    static Shots prepared(String name) throws Exception {
        Shots shots = new Shots(name);
        Phone phone = shots.phone;
        phone.music.speaker = new MusicTest.Quiet();
        Path photos = phone.photos.folder();
        String[] places = {"minecraft:forest", "minecraft:cherry_grove", "minecraft:plains", "minecraft:desert", "minecraft:snowy_slopes"};
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < 34; i++) {
            LocalDateTime when = i < 9 ? now.minusMinutes(20L + i * 40) : i < 16 ? now.minusDays(1).minusMinutes(i * 7) : now.minusDays((i - 14) * (i - 14) * 2L).minusMinutes(i * 13);
            boolean video = i == 1 || i == 12;
            Path file = photos.resolve(when.format(Photos.NAME) + (video ? ".mov" : i % 5 == 3 ? ".jpg" : ".png"));
            if (video) film(file, i == 1 ? 4 : 2, i);
            else if (i % 5 == 3) try (NativeImage image = image(view(i, 900, 600))) {
                Files.write(file, Jpeg.pack(image, 90));
            }
            else javax.imageio.ImageIO.write(view(i, 600, 800), "png", file.toFile());
            Facts.Fact fact = new Facts.Fact();
            fact.biome = places[i * 7 % places.length];
            fact.dimension = "minecraft:overworld";
            fact.x = 20 + i * 3;
            fact.y = 70;
            fact.z = -12 + i * 5;
            fact.loved = i % 11 == 4;
            fact.selfie = i % 9 == 2;
            if (i % 9 == 2) fact.with.add("Kai");
            fact.width = video ? 360 : i % 5 == 3 ? 900 : 600;
            fact.height = video ? 640 : i % 5 == 3 ? 600 : 800;
            fact.length = video ? i == 1 ? 4000 : 2000 : 0;
            phone.photos.facts.put(file, fact);
        }
        phone.photos.facts.album("Builds", true);
        phone.photos.facts.write();
        phone.photos.refresh();
        shots.finger.until("they're there", 20, () -> phone.photos.all().size() > 30);
        return shots;
    }

    static Object get(Object from, String name) throws Exception {
        Field field = from.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(from);
    }

    @Test
    void library() throws Exception {
        Shots shots = prepared("library");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        finger.icon(App.PHOTOS);
        PhotosPage page = (PhotosPage) phone.page();
        finger.pause(900);
        shots.take("library");
        shots.large("dark");
        finger.drag(39, 70, 39, 130, 0);
        finger.pause(300);
        shots.take("scrolled");
        Grid grid = (Grid) get(page, "library");
        grid.resize(false, 80);
        finger.pause(120);
        shots.take("on its way");
        finger.pause(500);
        shots.take("more of them");
        grid.resize(true, 80);
        finger.pause(500);
        // Years, months and back.
        finger.click(39 - 15, 136.5);
        finger.pause(500);
        shots.take("years");
        finger.click(39, 100);
        finger.pause(600);
        shots.take("months");
        finger.click(39 + 15, 136.5);
        finger.pause(500);

        // Choosing some.
        finger.click(66, 22);
        assertNotNull(grid.chosen);
        finger.drag(10, 60, 68, 85, 0);
        finger.pause(300);
        shots.take("chosen");
        assertEquals(6, grid.chosen.size(), "two rows");
        int before = phone.photos.all().size();
        finger.click(68, 147);
        finger.pause(400);
        shots.take("really");
        finger.click(52, 91);
        finger.until("they're gone", 5, () -> phone.photos.all().size() == before - 6);
        assertNull(grid.chosen);
        finger.until("they're in the bin", 5, () -> phone.photos.deleted().size() == 6);

        // Collections.
        finger.click(39, 148);
        finger.pause(500);
        shots.take("collections");
        shots.large("collections");
        finger.drag(60, 60, 20, 60, 0);
        finger.pause(200);
        shots.take("other days");
        page.slide(95);
        finger.pause(300);
        shots.take("albums");
        page.slide(400);
        finger.pause(300);
        shots.take("kinds");
        finger.click(39, 124);
        finger.pause(600);
        shots.take("deleted");
        finger.click(12, 60);
        finger.pause(700);
        shots.take("one of them");
        finger.click(60, 145);
        finger.until("it's back", 5, () -> phone.photos.deleted().size() == 5);
        finger.rightClick();
        finger.pause(500);
        finger.rightClick();
        finger.pause(500);

        // Search.
        finger.click(66, 148);
        finger.pause(500);
        shots.take("search");
        finger.click(39, 32);
        finger.type("cherry");
        finger.pause(500);
        shots.take("found");
        phone.dark(false);
        finger.rightClick();
        finger.click(15, 148);
        finger.pause(500);
        shots.take("light");
        shots.large("light");
        finger.click(39, 148);
        finger.pause(500);
        shots.take("light collections");
        shots.close();
    }

    @Test
    void one() throws Exception {
        Shots shots = prepared("viewer");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        finger.icon(App.PHOTOS);
        PhotosPage page = (PhotosPage) phone.page();
        Grid grid = (Grid) get(page, "library");
        finger.pause(700);
        Path still = phone.photos.all().get(4);
        float[] at = grid.place(still);
        assertNotNull(at);
        finger.click(at[0] + 5, at[1] + 5);
        finger.pause(60);
        shots.take("opening");
        finger.pause(700);
        shots.take("open");
        shots.large("open");
        Viewer viewer = (Viewer) get(page, "viewer");
        assertEquals(still, viewer.photo());
        finger.pull(60, 80, 25, 80);
        shots.take("to the next");
        finger.release(20, 80);
        finger.pause(500);
        assertEquals(phone.photos.all().get(3), viewer.photo());
        shots.take("wide one");
        viewer.wheel(new Vector2f(50, 70), -4);
        finger.pause(500);
        shots.take("closer");
        viewer.back();
        finger.pause(300);
        finger.drag(39, 100, 39, 60, 0);
        finger.pause(500);
        shots.take("details");
        shots.large("details");
        finger.click(39, 40);
        finger.pause(400);
        finger.pull(39, 70, 48, 110);
        shots.take("away");
        finger.release(48, 116);
        finger.pause(60);
        shots.take("closing");
        finger.pause(500);
        assertNull(get(page, "viewer"));

        // A video.
        Path film = phone.photos.all().stream().filter(Photos::video).findFirst().orElseThrow();
        page.show(film);
        finger.pause(1500);
        viewer = (Viewer) get(page, "viewer");
        Film shown = (Film) get(viewer, "film");
        assertNotNull(shown);
        assertTrue(shown.playing(), "it starts on its own");
        assertTrue(shown.position() > 0.4, "" + shown.position());
        shots.take("video");
        finger.pull(39, 129.5, 50, 129.5);
        finger.pause(300);
        shots.take("scrubbing");
        shots.large("video");
        assertEquals(4 * (50 - 17) / 44.0, shown.position(), 0.1);
        finger.release(50, 129.5);
        finger.click(13, 129.5);
        assertFalse(shown.playing());

        // Sharing.
        finger.click(13, 145);
        finger.pause(500);
        shots.take("sharing");
        page.show(still);
        finger.pause(500);
        finger.click(13, 145);
        finger.pause(500);
        shots.take("sharing a photo");
        shots.large("sharing");
        finger.drag(39, 60, 39, 130, 0);
        finger.pause(400);
        finger.click(68, 22);
        finger.pause(400);
        shots.take("more");
        finger.click(60, 31);
        finger.pause(500);
        shots.take("to an album");
        finger.click(39, 115.5);
        finger.pause(500);
        shots.take("a new one");
        finger.type("Castle");
        finger.pause(200);
        shots.take("with a name");
        finger.key(GLFW.GLFW_KEY_ENTER);
        assertEquals(List.of("Castle"), phone.photos.facts.of(still).albums);
        shots.close();
    }

    @Test
    void edit() throws Exception {
        Shots shots = prepared("retouch");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        finger.icon(App.PHOTOS);
        PhotosPage page = (PhotosPage) phone.page();
        finger.pause(500);
        Path still = phone.photos.all().get(4);
        byte[] was = Files.readAllBytes(still);
        page.show(still);
        finger.pause(600);
        finger.click(50.4, 145);
        assertNotNull(get(page, "retouch"));
        finger.pause(900);
        shots.take("adjust");
        finger.drag(50, 131.5, 31, 131.5, 0);
        finger.pause(500);
        shots.take("brighter");
        shots.large("adjust");
        finger.click(39 + 26, 120.5);
        finger.pause(400);
        shots.take("shadows");
        finger.drag(30, 131.5, 45, 131.5, 0);
        finger.click(39, 145);
        finger.pause(600);
        shots.take("filters");
        finger.drag(60, 124, 5, 124, 0);
        finger.pause(600);
        shots.take("another");
        shots.large("filters");
        finger.click(56, 145);
        finger.pause(600);
        shots.take("crop");
        finger.drag(50, 131.5, 40, 131.5, 0);
        finger.pause(300);
        finger.drag(71, 103, 55, 90, 0);
        finger.pause(500);
        shots.take("cut");
        shots.large("crop");
        finger.click(39, 117);
        finger.pause(500);
        shots.take("turned");
        finger.click(53, 117);
        finger.pause(400);
        shots.take("shapes");
        finger.click(45, 64);
        finger.pause(500);
        shots.take("one shape");
        finger.click(67, 22.6);
        finger.until("it's saved", 20, () -> {
            try {
                return get(page, "retouch") == null;
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        finger.pause(700);
        shots.take("after");
        assertTrue(phone.photos.edited(still));
        ByteArrayOutputStream now = new ByteArrayOutputStream();
        now.write(Files.readAllBytes(still));
        assertFalse(java.util.Arrays.equals(was, now.toByteArray()));
        // And back to what it was.
        finger.click(50.4, 145);
        finger.pause(600);
        shots.take("again");
        finger.click(64, 22.6);
        finger.until("it's what it was", 20, () -> !phone.photos.edited(still));
        org.junit.jupiter.api.Assertions.assertArrayEquals(was, Files.readAllBytes(still));
        shots.close();
    }
}
