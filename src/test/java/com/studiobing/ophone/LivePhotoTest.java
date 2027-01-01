package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.opengl.GL11;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Live Photos in the test world: taking them, what it costs, and everything that's done with them later. Nothing makes a sound. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class LivePhotoTest {
    private static final double LIVE = Canvas.RIGHT - 16.4, TOP = 17.6;

    private static Object field(Object from, String name) throws Exception {
        return LibraryTest.get(from, name);
    }

    /** Kai walks from side to side, and the game draws that. */
    private static void walks(GlanceTest.Outdoors all) {
        Runnable color = Studio.behind;
        double x = all.kai.getX(), z = all.kai.getZ();
        Studio.behind = () -> {
            double part = Math.sin(Util.getMeasuringTimeMs() / 420.0) * 0.8;
            all.kai.setPos(x + part * 0.94, all.kai.getY(), z + part * 0.34);
            all.kai.lastX = all.kai.lastRenderX = all.kai.getX();
            all.kai.lastZ = all.kai.lastRenderZ = all.kai.getZ();
            all.kai.setBoundingBox(all.kai.getDimensions(all.kai.getPose()).getBoxAt(all.kai.getX(), all.kai.getY(), all.kai.getZ()));
            all.lens.film(all.shots.stage.player, false, Finger.WIDTH, Finger.HEIGHT, 0.42F);
            color.run();
        };
    }

    private static Path shoot(GlanceTest.Outdoors all) throws Exception {
        int before = all.phone.photos.all().size();
        all.phone.shoot();
        all.finger.until("a photo", 20, () -> all.phone.photos.all().size() > before);
        return all.phone.photos.all().getFirst();
    }

    private static Path film(Path photo) {
        return photo.resolveSibling(".live").resolve(photo.getFileName() + ".mov");
    }

    private static Path made(Path photo) {
        return photo.resolveSibling(".live").resolve(photo.getFileName() + ".made.mov");
    }

    private static LivePhoto playing(Phone phone) throws Exception {
        Object viewer = field(phone.page(), "viewer");
        return viewer == null ? null : (LivePhoto) field(viewer, "live");
    }

    private static boolean ready(Phone phone) {
        try {
            return playing(phone) != null;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void choose(GlanceTest.Outdoors all, Path photo, Motion how) throws Exception {
        boolean[] done = {false};
        all.phone.photos.motion(photo, how, () -> done[0] = true);
        all.finger.until("it's " + how, 30, () -> done[0]);
    }

    @Test
    void live() throws Exception {
        try (GlanceTest.Outdoors all = new GlanceTest.Outdoors("live-photo")) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            Shots shots = all.shots;
            phone.music.speaker = new MusicTest.Quiet();
            phone.films.ears.files = id -> MusicTest.asset(id.getNamespace() + "/" + id.getPath());
            walks(all);

            // ---------------- the switches
            phone.open(App.SETTINGS, "camera");
            finger.pause(700);
            shots.take("settings");
            shots.large("settings");
            assertTrue(phone.look().live && phone.look().liveOn && !phone.look().liveKept);

            // ---------------- the camera
            phone.open(App.CAMERA);
            finger.pause(900);
            CameraPage camera = all.camera();
            assertFalse(camera.tape.rests(), "it's on, as it usually is");
            shots.take("on");
            shots.large("on");
            finger.click(LIVE, TOP);
            finger.pause(200);
            shots.take("switched off");
            shots.large("switched off");
            assertTrue(camera.tape.rests(), "nothing of it is left while it's off");
            finger.pause(1700);
            shots.take("off");
            Path plain = shoot(all);
            finger.pause(2000);
            assertNull(phone.photos.facts.of(plain).live);
            assertFalse(Files.exists(film(plain)));
            finger.click(LIVE, TOP);
            finger.pause(200);
            shots.take("switched on");
            cost(all, camera);
            finger.click(all.mode(CameraPage.Mode.VIDEO), 145.6);
            finger.pause(600);
            assertTrue(camera.tape.rests(), "nothing of it is left in another mode");
            finger.click(all.mode(CameraPage.Mode.PHOTO), 145.6);
            finger.pause(2200);

            // ---------------- taking some
            long now = Util.getMeasuringTimeMs();
            var self = shots.stage.player;
            phone.films.ears.hear(Identifier.ofVanilla("sounds/random/bow.ogg"), now + 100, (float) self.getX(), (float) self.getEyeY(), (float) self.getZ(), 1, 1, 16);
            Path photo = shoot(all);
            assertTrue(camera.tape.taking());
            shots.take("taking");
            shots.large("taking");
            // Two more right after that, which have some of the same pictures.
            Path second = shoot(all), third = shoot(all);
            finger.until("they're all live", 20, () -> phone.photos.facts.of(third).live == Motion.LIVE);
            for (Path one : List.of(photo, second, third)) {
                Facts.Fact fact = phone.photos.facts.of(one);
                assertEquals(Motion.LIVE, fact.live);
                try (Reel reel = Reel.open(film(one))) {
                    System.out.println("LIVE film: " + reel.count() + " pictures, " + reel.length + " ms, the photo at " + fact.still + ", " + Files.size(film(one)) / 1000 + " KB, sound " + reel.samples);
                    assertEquals(3000, reel.length, 260);
                    assertEquals(1500, fact.still, 130);
                    assertTrue(reel.count() > 20, "pictures: " + reel.count());
                    assertEquals(480, reel.width);
                }
            }
            loud(photo, phone.photos.facts.of(photo).still);
            assertTrue(phone.photos.all().stream().noneMatch(one -> one.toString().contains(".live")), "it's never a video of its own");
            assertEquals(0, phone.photos.all().stream().filter(Photos::video).count());

            // With the timer, and a selfie in the hand.
            CameraPage page = camera;
            LibraryTest.get(page, "timer");
            PictureTest.set(page, CameraPage.class, "timer", 3);
            int before = phone.photos.all().size();
            phone.shoot();
            finger.until("the timer", 20, () -> phone.photos.all().size() > before);
            Path timed = phone.photos.all().getFirst();
            finger.until("it's live too", 20, () -> phone.photos.facts.of(timed).live != null);
            PictureTest.set(page, CameraPage.class, "timer", 0);
            self.setBoundingBox(self.getDimensions(self.getPose()).getBoxAt(self.getX(), self.getY(), self.getZ()));
            phone.flip();
            finger.set("where", Phone.Where.HAND);
            finger.pause(2600);
            assertTrue(camera.finder.lensed());
            Path selfie = shoot(all);
            // Closing the camera ends it early, and what's there is kept.
            finger.pause(500);
            phone.open(App.PHOTOS);
            finger.until("the selfie is live", 20, () -> phone.photos.facts.of(selfie).live != null);
            assertTrue(phone.photos.facts.of(selfie).selfie);
            try (Reel reel = Reel.open(film(selfie))) {
                System.out.println("LIVE selfie: " + reel.count() + " pictures, " + reel.length + " ms");
                assertTrue(reel.length > 1700 && reel.length < 2900);
                frame(shots, reel, "selfie frame");
            }
            assertTrue(camera.tape.rests());
            finger.close();
            library(all, photo, second, third, plain);
        }
    }

    /** The sound of a bow is right after the photo, and it's quiet before that. */
    private static void loud(Path photo, int still) throws Exception {
        try (Reel reel = Reel.open(film(photo))) {
            assertTrue(reel.samples > 0);
            double[] much = new double[2];
            for (int i = 0; i < 2; i++) {
                short[] some = new short[8820 * 2];
                reel.sound((long) (still + (i == 0 ? -900 : 150)) * Reel.RATE / 1000, some, 8820);
                for (short one : some) much[i] += Math.abs(one) / (double) some.length;
            }
            System.out.printf("LIVE sound: %.1f before, %.1f after%n", much[0], much[1]);
            assertTrue(much[1] > 50 && much[0] < much[1] / 10);
        }
    }

    private static void frame(Shots shots, Reel reel, String name) throws Exception {
        Files.write(Path.of(System.getProperty("pictures"), "live-photo-" + name + ".jpg"), reel.frame(reel.count() / 2));
    }

    /** How long a picture of the game takes with it and without it. */
    private static void cost(GlanceTest.Outdoors all, CameraPage camera) throws Exception {
        Runnable behind = Studio.behind;
        // The world itself stands still for that, as it's not what's measured.
        finish(all, 30);
        long[] taken = new long[2];
        int[] count = new int[2];
        double most = 0;
        for (int i = 0; i < 400; i++) {
            int size = ((java.util.Deque<?>) field(camera.tape, "last")).size();
            Object last = size == 0 ? null : ((java.util.Deque<?>) field(camera.tape, "last")).getLast();
            GL11.glFinish();
            long start = System.nanoTime();
            camera.tape.see(camera.finder);
            long own = System.nanoTime() - start;
            GL11.glFinish();
            long whole = System.nanoTime() - start;
            Object then = ((java.util.Deque<?>) field(camera.tape, "last")).getLast();
            if (then != last) {
                taken[0] += own;
                taken[1] += whole;
                count[0]++;
                most = Math.max(most, whole / 1e6);
            }
            long waits = System.nanoTime();
            com.mojang.blaze3d.systems.RenderSystem.executePendingTasks();
            count[1]++;
            BACK[0] += System.nanoTime() - waits;
            Thread.sleep(7);
        }
        System.out.printf("LIVE cost: %d of %d pictures of the game, each %.3f ms on the game's thread, %.3f ms with the graphics chip, at most %.3f, and %.3f ms to get it back%n",
            count[0], count[1], taken[0] / 1e6 / count[0], taken[1] / 1e6 / count[0], most, BACK[0] / 1e6 / count[0]);
        Studio.behind = behind;
    }

    private static final long[] BACK = {0};

    private static void finish(GlanceTest.Outdoors all, int frames) throws Exception {
        for (int i = 0; i < frames; i++) all.finger.pause(5);
    }

    private static void library(GlanceTest.Outdoors all, Path photo, Path second, Path third, Path plain) throws Exception {
        Phone phone = all.phone;
        Finger finger = all.finger;
        Shots shots = all.shots;
        phone.photo(photo);
        finger.until("it's ready", 20, () -> ready(phone));
        finger.pause(900);
        shots.take("in photos");
        shots.large("in photos");

        // ---------------- holding it, where nobody is
        finger.press(Canvas.X + 14, 50);
        finger.pause(430);
        finger.draw("goes over");
        finger.until("it plays", 10, () -> plays(phone));
        finger.pause(1500);
        shots.take("held");
        shots.large("held");
        finger.release(Canvas.X + 14, 50);
        assertFalse(playing(phone).plays());
        finger.pause(700);
        assertFalse(playing(phone).covers());
        shots.take("let go");

        // ---------------- the menu
        finger.click(Canvas.X + 14, Canvas.TOP + 16.4);
        finger.pause(500);
        shots.take("menu");
        shots.large("menu");
        // Below the first one is the second, 11 farther down.
        finger.click(Canvas.X + 24, Canvas.TOP + 16.4 + 4 + 1.6 + 16.5);
        finger.until("a loop", 30, () -> phone.photos.facts.of(photo).live == Motion.LOOP && ready(phone));
        finger.pause(700);
        assertTrue(Files.exists(made(photo)));
        shots.take("loop");
        try (Reel reel = Reel.open(made(photo)); Reel from = Reel.open(film(photo))) {
            assertTrue(reel.count() < from.count() && reel.samples == 0);
        }
        choose(all, photo, Motion.BOUNCE);
        finger.until("there and back", 30, () -> ready(phone) && Files.exists(made(photo)));
        finger.pause(500);
        shots.take("bounce");
        try (Reel reel = Reel.open(made(photo)); Reel from = Reel.open(film(photo))) {
            assertEquals(2 * from.count() - 2, reel.count());
        }
        byte[] sharp = Files.readAllBytes(photo);
        choose(all, photo, Motion.EXPOSURE);
        finger.pause(900);
        shots.take("long exposure");
        shots.large("long exposure");
        Files.copy(photo, Path.of(System.getProperty("pictures"), "live-photo-long.png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        assertFalse(java.util.Arrays.equals(sharp, Files.readAllBytes(photo)));
        assertNull(playing(phone));
        choose(all, photo, Motion.OFF);
        finger.pause(700);
        shots.take("live off");
        same(sharp, Files.readAllBytes(photo));
        assertNull(playing(phone));
        choose(all, photo, Motion.LIVE);

        // ---------------- edited: what plays is cut off and turned around the same way
        Edit edit = new Edit();
        edit.mirrored = true;
        edit.left = 0.1F;
        edit.right = 0.9F;
        edit.top = 0.2F;
        edit.bottom = 0.8F;
        boolean[] done = {false};
        phone.photos.edit(photo, edit, () -> done[0] = true);
        finger.until("it's edited", 30, () -> done[0] && ready(phone) && Files.exists(made(photo)));
        finger.pause(600);
        shots.take("edited");
        finger.press(Canvas.MIDDLE, 56);
        finger.pause(2000);
        boolean still = ((Viewer) field(phone.page(), "viewer")) != null && plays(phone);
        shots.take(still ? "edited, held" : "edited, lifted");
        finger.release(Canvas.MIDDLE, 56);
        finger.pause(400);
        try (Reel reel = Reel.open(made(photo))) {
            Facts.Fact fact = phone.photos.facts.of(photo);
            assertEquals((float) fact.width / fact.height, (float) reel.width / reel.height, 0.01);
            assertTrue(reel.samples > 0, "its sound is still there");
        }
        // A copy has everything that it was made of.
        int before = phone.photos.all().size();
        phone.photos.duplicate(List.of(photo), () -> {
        });
        finger.until("a copy", 20, () -> phone.photos.all().size() > before);
        Path copy = phone.photos.all().stream().filter(one -> !List.of(photo, second, third, plain).contains(one) && phone.photos.edited(one)).findFirst().orElseThrow();
        assertEquals(Motion.LIVE, phone.photos.facts.of(copy).live);
        assertTrue(Files.exists(film(copy)));

        // ---------------- a video for everybody else
        int films = phone.photos.all().size();
        Path[] video = new Path[1];
        phone.photos.filmed(photo, one -> video[0] = one);
        finger.until("a video", 20, () -> video[0] != null && phone.photos.all().size() > films);
        assertTrue(Photos.video(video[0]) && phone.photos.facts.of(video[0]).length > 2500);
        assertTrue(phone.photos.facts.of(video[0]).game(), "it's made in the game, so it can go everywhere");
        assertNull(phone.photos.facts.of(video[0]).live);
        finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6);
        finger.pause(500);
        shots.take("more");
        finger.click(Canvas.X + 6, 150);
        finger.pause(300);

        // ---------------- swiping to another one
        phone.photo(second);
        finger.until("it's ready", 20, () -> ready(phone));
        finger.pause(500);
        assertFalse(playing(phone).plays(), "opening one is calm");
        finger.drag(Canvas.MIDDLE + 20, 90, Canvas.MIDDLE - 20, 90, 0);
        finger.until("a glimpse", 10, () -> plays(phone));
        shots.take("glimpse");
        finger.until("it's over", 10, () -> !plays(phone));
        finger.pause(500);
        shots.take("after that");

        // ---------------- its own album
        Shelf shelf = new Shelf(phone.photos);
        Shelf.Album album = shelf.find("live_photos");
        assertNotNull(album);
        assertFalse(album.photos().contains(plain));
        assertTrue(album.photos().contains(second));
        finger.click(Canvas.X + 8, Canvas.TOP + 5.6);
        finger.pause(600);
        finger.click(39, 148);
        finger.pause(700);
        ((PhotosPage) phone.page()).slide(400);
        finger.pause(700);
        shots.take("albums");
        shots.large("albums");

        // ---------------- throwing it away and taking it back
        phone.photos.delete(third);
        Path gone = third.resolveSibling("deleted").resolve(third.getFileName());
        finger.until("it's in the bin", 20, () -> phone.photos.deleted().contains(gone));
        assertTrue(Files.exists(film(third)));
        phone.photos.recover(List.of(gone));
        finger.until("it's back", 20, () -> phone.photos.all().contains(third));
        assertEquals(Motion.LIVE, phone.photos.facts.of(third).live);
        assertEquals(film(third), until(finger, phone, third));
        phone.photos.delete(copy);
        Path bin = copy.resolveSibling("deleted").resolve(copy.getFileName());
        finger.until("it's in the bin", 20, () -> phone.photos.deleted().contains(bin));
        phone.photos.erase(List.of(bin));
        finger.pause(700);
        assertFalse(Files.exists(film(copy)) || Files.exists(made(copy)), "nothing of it is left");

        // ---------------- a crash: half a film is thrown away, and a whole one that nobody had written down yet is found
        phone.photos.facts.mine(third).live = null;
        phone.photos.facts.write();
        Path half = film(second).resolveSibling("2026-12-30_10.00.00.png.mov" + Reel.PART);
        Files.write(half, new byte[100]);
        Photos again = new Photos(third.getParent());
        again.refresh();
        finger.until("it's there again", 20, () -> again.all().size() > 0);
        assertEquals(Motion.LIVE, again.facts.of(third).live);
        assertFalse(Files.exists(half));
        assertEquals(Motion.LIVE, again.facts.of(second).live);
    }

    private static Path until(Finger finger, Phone phone, Path photo) throws Exception {
        finger.until("its film", 20, () -> phone.photos.film(photo) != null);
        return phone.photos.film(photo);
    }

    private static boolean plays(Phone phone) {
        try {
            LivePhoto one = playing(phone);
            return one != null && one.plays();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void same(byte[] one, byte[] other) throws Exception {
        try (NativeImage a = Jpeg.read(one); NativeImage b = Jpeg.read(other)) {
            for (int i = 0; i < 400; i++) assertEquals(a.getColorArgb(i * 37 % a.getWidth(), i * 91 % a.getHeight()), b.getColorArgb(i * 37 % b.getWidth(), i * 91 % b.getHeight()));
        }
    }
}
