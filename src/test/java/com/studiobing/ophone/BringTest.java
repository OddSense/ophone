package com.studiobing.ophone;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pictures and videos from the computer, dropped on the game while the phone is in front. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class BringTest {
    /** With a note that the camera was held upright, as every phone writes it. */
    private static byte[] turned(byte[] jpeg) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        byte[] note = {(byte) 0xFF, (byte) 0xE1, 0, 34, 'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 1, 18, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0};
        out.write(note);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    @Test
    void bring() throws Exception {
        Shots shots = LibraryTest.prepared("bring");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        finger.icon(App.PHOTOS);
        finger.pause(300);
        Path from = Files.createTempDirectory("ophone-bring");
        ImageFile.write(LibraryTest.view(3, 3000, 1500), "png", from.resolve("large.png"));
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(LibraryTest.view(5, 800, 600), "jpg", jpeg);
        Files.write(from.resolve("Upright.JPG"), turned(jpeg.toByteArray()));
        ImageFile.write(LibraryTest.view(7, 300, 300), "gif", from.resolve("small.gif"));
        LibraryTest.film(from.resolve("film.mov"), 1, 3);
        Files.writeString(from.resolve("notes.txt"), "nothing to see");
        Files.write(from.resolve("broken.png"), new byte[100]);
        int before = phone.photos.all().size();
        int[] said = {-1};
        var tell = phone.photos.onAdded;
        assertNotNull(tell);
        phone.photos.onAdded = count -> {
            said[0] = count;
            tell.accept(count);
        };
        try (var files = Files.list(from)) {
            phone.photos.bring(files.sorted().toList());
        }
        finger.until("they're there", 30, () -> said[0] >= 0);
        assertEquals(4, said[0]);
        assertEquals(before + 4, phone.photos.all().size());
        List<Path> all = phone.photos.all().subList(0, 4);
        List<String> sizes = all.stream().map(photo -> phone.photos.facts.of(photo).width + "x" + phone.photos.facts.of(photo).height).sorted().toList();
        assertEquals(List.of("2048x1024", "300x300", "360x640", "600x800"), sizes);
        assertTrue(all.stream().allMatch(photo -> phone.photos.facts.of(photo).imported));
        finger.pause(500);
        shots.take("added");
        shots.large("added");
        shots.close();
    }

    private static final class ImageFile {
        static void write(BufferedImage image, String kind, Path to) throws Exception {
            assertTrue(javax.imageio.ImageIO.write(image, kind, to.toFile()));
        }
    }
}
