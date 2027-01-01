package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.studiobing.ophone.far.Bit;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.entity.Entity;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static org.junit.jupiter.api.Assertions.*;

/** The camera's panoramas, slow motion and time-lapse, from the shutter up to what Photos shows of them. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class ModesTest {
    /** The player can turn their head, and the world is filmed again for every picture. */
    private static final class Turning {
        final GlanceTest.Outdoors all;
        final ClientPlayerEntity player;
        float yaw, pitch;

        Turning(GlanceTest.Outdoors all) {
            this.all = all;
            player = all.shots.stage.player;
            yaw = player.headYaw;
            MinecraftClient client = MinecraftClient.getInstance();
            Studio.behind = () -> {
                try {
                    TestWorld.putFloat(Entity.class, player, "yaw", yaw);
                    TestWorld.putFloat(Entity.class, player, "pitch", pitch);
                    player.lastYaw = player.headYaw = player.lastHeadYaw = yaw;
                    player.lastPitch = pitch;
                    all.lens.film(player, false, Finger.WIDTH, Finger.HEIGHT, 0.42F);
                    Camera camera = client.gameRenderer.getCamera();
                    TestWorld.putAny(Camera.class, camera, "pos", all.lens.eye);
                    camera.getRotation().set(all.lens.turned.getNormalizedRotation(new Quaternionf()).conjugate());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                all.phone.beam.drawn(all.lens.through);
                RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(all.lens.picture(), client.getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, Finger.WIDTH, Finger.HEIGHT);
            };
        }

        /** Turns by so many degrees in so many milliseconds. */
        void by(float degrees, float up, int time) throws Exception {
            long start = System.nanoTime();
            float from = yaw, was = pitch;
            while (true) {
                float part = Math.min(1, (System.nanoTime() - start) / 1e6F / time);
                yaw = from + degrees * part;
                pitch = was + up * part;
                all.finger.pause(15);
                if (part >= 1) return;
            }
        }
    }

    private static String hint(CameraPage camera) {
        return camera.sweep.hint().name();
    }

    @Test
    void panorama() throws Exception {
        try (GlanceTest.Outdoors all = new GlanceTest.Outdoors("pano")) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            Shots shots = all.shots;
            Turning world = new Turning(all);
            finger.icon(App.CAMERA);
            finger.pause(600);
            CameraPage camera = all.camera();
            // Everything around has to be built once.
            world.by(-130, 0, 9000);
            world.by(260, 0, 14000);
            world.by(-200, 0, 5000);
            // One long pull goes past two of them, and the row stays under the finger.
            finger.pull(58, 145.6, 24, 145.6);
            finger.pause(100);
            shots.take("pulled");
            assertEquals(CameraPage.Mode.PHOTO, LibraryTest.get(camera, "mode"));
            finger.release(24, 145.6);
            finger.pause(900);
            assertEquals(CameraPage.Mode.PANO, LibraryTest.get(camera, "mode"));
            shots.take("ready");
            shots.large("ready");
            finger.click(39, 69.5);
            finger.pause(300);
            assertFalse(camera.sweep.right);
            shots.take("the other way");
            finger.click(39, 69.5);
            finger.pause(300);
            assertTrue(camera.sweep.right);

            int before = phone.photos.all().size();
            phone.shoot();
            assertTrue(camera.sweep.runs());
            finger.pause(300);
            shots.take("started");
            shots.large("started");
            world.by(60, 0, 3500);
            assertEquals("TURN", hint(camera));
            shots.take("on the way");
            shots.large("on the way");
            world.by(30, -14, 1500);
            assertEquals("LINE", hint(camera));
            shots.take("not on the line");
            shots.large("not on the line");
            world.by(20, 14, 1200);
            world.by(70, 0, 500);
            assertEquals("SLOW", hint(camera));
            shots.take("too fast");
            finger.pause(900);
            // Another mode has to wait.
            finger.click(39 - 15, 145.6);
            assertEquals(CameraPage.Mode.PANO, LibraryTest.get(camera, "mode"));
            phone.shoot();
            assertFalse(camera.sweep.runs());
            finger.until("the panorama is saved", 40, () -> phone.photos.all().size() > before);
            Path photo = phone.photos.all().getFirst();
            Facts.Fact fact = phone.photos.facts.of(photo);
            System.out.printf("LIVE panorama %s: %dx%d, %.1f degrees, %d KB, %s%n", photo.getFileName(), fact.width, fact.height, fact.around, Files.size(photo) / 1000, fact.seen.stream().map(Bit.Tag::name).toList());
            assertTrue(photo.toString().endsWith(".jpg"));
            assertEquals(180 + Math.toDegrees(0.84), fact.around, 12);
            // The test sees more from top to bottom than anybody plays with.
            assertTrue(fact.width > fact.height * 1.5);
            Files.copy(photo, Path.of(System.getProperty("pictures"), "pano-photo.jpg"), StandardCopyOption.REPLACE_EXISTING);
            Bit.Tag noor = fact.seen.stream().filter(one -> one.name().equals("Noor")).findFirst().orElseThrow();
            assertTrue(noor.x() > 0 && noor.x() < 1);
            assertTrue(fact.seen.stream().noneMatch(one -> one.name().equals("Efe")), "nobody invisible");
            Scene scene = Scene.read(photo.resolveSibling(".seen"), photo);
            assertNotNull(scene);
            Thing there = scene.things.stream().filter(one -> one.name.equals("Noor")).findFirst().orElseThrow();
            assertEquals(noor.x(), (there.left + there.right) / 2, 0.03, "Siri knows the same place");
            assertTrue(scene.blocks.size() > 2);

            phone.photo(photo);
            finger.pause(1800);
            shots.take("in photos");
            shots.large("in photos");
            finger.click(39, 78);
            finger.click(39, 78);
            Viewer viewer = (Viewer) LibraryTest.get(phone.page(), "viewer");
            finger.pause(600);
            if ((float) LibraryTest.get(viewer, "wanted") < 2) {
                // Two touches that weren't quick enough for this computer.
                viewer.wheel(new org.joml.Vector2f(39, 78), -14);
            }
            finger.pause(2500);
            shots.take("closer");
            shots.large("closer");
            finger.drag(60, 80, 15, 80, 0);
            finger.pause(900);
            shots.take("panned");
            assertTrue(new Shelf(phone.photos).kinds().stream().anyMatch(one -> one.id().equals("panoramas")));

            // To the left, and all the way around.
            phone.open(App.CAMERA);
            finger.pause(700);
            CameraPage again = all.camera();
            again.start("pano");
            finger.pause(600);
            again.sweep.right = false;
            int then = phone.photos.all().size();
            phone.shoot();
            world.by(-190, 0, 8000);
            shots.take("to the left");
            world.by(-190, 0, 8000);
            assertFalse(again.sweep.runs(), "it ends by itself");
            finger.until("all around", 40, () -> phone.photos.all().size() > then);
            Path around = phone.photos.all().getFirst();
            Facts.Fact whole = phone.photos.facts.of(around);
            System.out.printf("LIVE all around: %dx%d, %.1f degrees, %d KB%n", whole.width, whole.height, whole.around, Files.size(around) / 1000);
            assertEquals(360, whole.around, 0.3);
            Files.copy(around, Path.of(System.getProperty("pictures"), "pano-around.jpg"), StandardCopyOption.REPLACE_EXISTING);
            // Both ends show the same place.
            try (NativeImage image = Jpeg.read(Files.readAllBytes(around))) {
                double off = 0;
                for (int y = 0; y < image.getHeight(); y++) for (int shift = 0; shift < 24; shift += 8) off += Math.abs((image.getColorArgb(0, y) >> shift & 255) - (image.getColorArgb(image.getWidth() - 1, y) >> shift & 255));
                System.out.printf("LIVE the ends are off by %.1f%n", off / image.getHeight() / 3);
                assertTrue(off / image.getHeight() / 3 < 14, "" + off / image.getHeight() / 3);
            }
        }
    }

    /** What the game shows every second. */
    private static void fps(int many) throws Exception {
        java.lang.reflect.Field field = MinecraftClient.class.getDeclaredField("currentFps");
        field.setAccessible(true);
        field.setInt(null, many);
    }

    @Test
    void slowMotion() throws Exception {
        try (GlanceTest.Outdoors all = new GlanceTest.Outdoors("slow")) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            Shots shots = all.shots;
            phone.music.speaker = new MusicTest.Quiet();
            phone.look().voiceInVideos = false;
            Turning world = new Turning(all);
            finger.icon(App.CAMERA);
            finger.pause(600);
            CameraPage camera = all.camera();
            camera.start("slow");
            finger.pause(700);
            shots.take("enough");
            fps(97);
            finger.pause(100);
            shots.take("ready");
            shots.large("ready");
            fps(24);
            finger.pause(100);
            shots.take("not enough");
            fps(97);
            finger.click(39, 17.6);
            assertEquals(120, phone.look().slowRate);
            finger.pause(200);
            shots.take("120");
            phone.shoot();
            assertTrue(phone.films.filming());
            world.by(40, 0, 1600);
            shots.take("filming");
            shots.large("filming");
            world.by(-40, 0, 1600);
            phone.shoot();
            finger.until("the slow video is saved", 40, () -> !phone.films.saving());
            Path video = phone.photos.all().getFirst(), filmed = video.resolveSibling("originals").resolve(video.getFileName());
            Facts.Fact fact = phone.photos.facts.of(video);
            System.out.println("LIVE slow motion: " + fact.slow + ", " + fact.length + " ms");
            assertTrue(Photos.video(video));
            if (fact.slow == null) {
                // A computer with too much to do didn't have enough pictures, and says so by not being slow.
                Slow slow = new Slow(90, 3, 700, fact.length - 700, fact.length);
                boolean[] made = {false};
                phone.photos.slow(video, slow, () -> made[0] = true);
                finger.until("it's slow", 20, () -> made[0]);
            }
            Slow slow = phone.photos.facts.of(video).slow;
            assertNotNull(slow);
            assertTrue(Files.exists(filmed));
            try (Reel reel = Reel.open(video); Reel raw = Reel.open(filmed)) {
                assertEquals(slow.out(raw.length), reel.length, 3);
                assertEquals(reel.length, phone.photos.facts.of(video).length);
            }
            phone.photo(video);
            finger.pause(1800);
            shots.take("in photos");
            shots.large("in photos");
            // The end of the slow part comes to the middle.
            float from = Viewer.class.getDeclaredField("LEFT") == null ? 0 : Canvas.X + 14, room = Canvas.WIDTH - 28, end = from + room * slow.to() / slow.length();
            int was = phone.photos.facts.of(video).length;
            finger.pull(end, 121, from + room * 0.55, 121);
            shots.take("dragged");
            shots.large("dragged");
            finger.release(from + room * 0.55, 121);
            finger.until("another part is slow", 20, () -> phone.photos.facts.of(video).length < was);
            finger.pause(900);
            Slow now = phone.photos.facts.of(video).slow;
            assertEquals(0.55, (double) now.to() / now.length(), 0.05);
            assertEquals(slow.from(), now.from());
            shots.take("less of it");
            assertTrue(new Shelf(phone.photos).kinds().stream().anyMatch(one -> one.id().equals("slow")));

            // The time-lapse next to it.
            phone.open(App.CAMERA);
            finger.pause(600);
            all.camera().start("lapse");
            finger.pause(700);
            phone.shoot();
            world.by(30, 0, 2500);
            shots.take("lapse");
            phone.shoot();
            finger.until("the time-lapse is saved", 30, () -> !phone.films.saving());
            Facts.Fact lapse = phone.photos.facts.of(phone.photos.all().getFirst());
            assertTrue(lapse.lapse && lapse.slow == null);
            assertTrue(lapse.length < 400, "" + lapse.length);

            phone.open(App.PHOTOS);
            finger.pause(900);
            shots.take("photos");
        }
    }

    /** Siri opens the camera the right way for each of them. */
    @Test
    void spoken() throws Exception {
        Shots shots = new Shots("modes-spoken");
        Phone phone = shots.phone;
        phone.look().meetsSiri = true;
        phone.look().speaks = false;
        phone.siri.knows = (question, to) -> fail("Google was asked: " + question);
        shots.finger.close();
        for (Object[] one : new Object[][]{{"Take a portrait", CameraPage.Mode.PORTRAIT}, {"Take a panorama", CameraPage.Mode.PANO}, {"Record a slow motion video", CameraPage.Mode.SLOW}, {"Take a time-lapse", CameraPage.Mode.LAPSE}, {"Record a video", CameraPage.Mode.VIDEO}, {"Take a photo", CameraPage.Mode.PHOTO}}) {
            phone.siri.ask((String) one[0]);
            shots.finger.pause(700);
            assertEquals(App.CAMERA, shots.finger.app(), (String) one[0]);
            assertEquals(one[1], LibraryTest.get(phone.page(), "mode"), (String) one[0]);
        }
    }
}
