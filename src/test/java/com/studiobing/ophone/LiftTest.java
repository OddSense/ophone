package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.entity.Entity;
import net.minecraft.util.Util;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.opengl.GL11;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Takes players and mobs out of photos in the test world, and makes stickers of them. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class LiftTest {
    private static final Path OUT = Path.of(System.getProperty("pictures", "."));

    private static Object field(Object from, String name) throws Exception {
        return LibraryTest.get(from, name);
    }

    private static Viewer viewer(Phone phone) throws Exception {
        return (Viewer) field(phone.page(), "viewer");
    }

    private static Lifted lifted(Phone phone) throws Exception {
        return (Lifted) field(viewer(phone), "lifted");
    }

    private static boolean is(java.util.concurrent.Callable<Boolean> what) {
        try {
            return what.call();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path shoot(Phone phone, Finger finger) throws Exception {
        int before = phone.photos.all().size();
        phone.shoot();
        finger.until("a photo", 20, () -> phone.photos.all().size() > before);
        return phone.photos.all().getFirst();
    }

    private static Path who(Path photo) {
        return Cutouts.file(photo.resolveSibling(".seen"), photo);
    }

    private static Cutouts cutouts(Phone phone, Finger finger, Path photo) throws Exception {
        finger.until("who's where in " + photo.getFileName(), 10, () -> phone.photos.cutouts(photo) != null);
        return phone.photos.cutouts(photo);
    }

    private static Set<Integer> everybody(Cutouts all) {
        Set<Integer> found = new TreeSet<>();
        for (byte one : all.which) if (one != 0) found.add(one & 255);
        return found;
    }

    /** Where somebody's chest is in the camera's picture, from 0 to 1. */
    private static float[] chest(Phone phone, Entity one, double high) {
        Sight sight = phone.beam.sight();
        return sight.place(new Vec3d(one.getX(), one.getY() + high, one.getZ()), 1, 0.75F);
    }

    private static double[] glass(Phone phone, float[] at) throws Exception {
        var method = Viewer.class.getDeclaredMethod("place");
        method.setAccessible(true);
        float[] place = (float[]) method.invoke(viewer(phone));
        return new double[]{place[0] + at[0] * place[2], place[1] + at[1] * place[3]};
    }

    private static void open(Phone phone, Finger finger, Path photo) throws Exception {
        phone.photo(photo);
        finger.pause(900);
    }

    /** Holds somebody until they come out. */
    private static double[] lift(Phone phone, Finger finger, float[] at) throws Exception {
        double[] spot = glass(phone, at);
        finger.press(spot[0], spot[1]);
        long since = Util.getMeasuringTimeMs();
        finger.until("somebody comes out", 10, () -> is(() -> lifted(phone) != null && lifted(phone).cut() != null));
        System.out.println("LIVE lifted after " + (Util.getMeasuringTimeMs() - since) + " ms");
        return spot;
    }

    /** What a cut looks like as every kind of sticker, in files. */
    private static void crafts(Phone phone, Finger finger, Path photo, int which, String name) throws Exception {
        Cut[] cut = new Cut[1];
        boolean[] done = {false};
        phone.photos.cut(photo, which, made -> {
            cut[0] = made;
            done[0] = true;
        });
        finger.until("a cut", 20, () -> done[0]);
        assertNotNull(cut[0], name);
        for (Craft one : Craft.values()) {
            long start = System.nanoTime();
            try (NativeImage image = one.make(cut[0])) {
                System.out.printf("LIVE %s %s: %d x %d in %.0f ms%n", name, one, image.getWidth(), image.getHeight(), (System.nanoTime() - start) / 1e6);
                image.writeTo(OUT.resolve("lift-sticker-" + name + "-" + one.name().toLowerCase() + ".png"));
                assertEquals(0, image.getColorArgb(0, 0) >>> 24, "it's clear around it");
            }
        }
        cut[0].close();
    }

    @Test
    void lifts() throws Exception {
        try (GlanceTest.Outdoors all = new GlanceTest.Outdoors("lift")) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            Shots shots = all.shots;
            phone.music.speaker = new MusicTest.Quiet();
            PortraitTest.deep(all);
            phone.open(App.CAMERA);
            finger.pause(2000);
            CameraPage camera = all.camera();
            float[] kai = chest(phone, all.kai, 1.1), noor = chest(phone, all.noor, 1.5), zombie = chest(phone, all.zombie, 1.3), efe = chest(phone, all.efe, 1.1);
            Path photo = shoot(phone, finger);
            finger.until("who's in it", 20, () -> Files.exists(who(photo)));
            Cutouts seen = cutouts(phone, finger, photo);
            int one = seen.at(kai[0], kai[1], 0), two = seen.at(noor[0], noor[1], 0.02F), three = seen.at(zombie[0], zombie[1], 0.01F);
            System.out.println("LIVE who: " + everybody(seen) + ", kai " + one + ", noor " + two + ", zombie " + three + ", where efe is " + seen.at(efe[0], efe[1], 0) + ", " + Files.size(who(photo)) / 1000 + " KB");
            assertEquals(3, everybody(seen).size(), "nobody who's invisible is in there");
            assertEquals(3, new TreeSet<>(Set.of(one, two, three)).size());
            assertFalse(everybody(seen).contains(0));
            paint(Cutouts.read(photo.resolveSibling(".seen"), photo, Cutouts.LARGEST));
            cost(all, camera);
            // The rest of the film has to be there before the camera's closed.
            finger.until("it's live", 10, () -> phone.photos.facts.of(photo).live != null);

            crafts(phone, finger, photo, one, "kai");
            crafts(phone, finger, photo, two, "noor");
            crafts(phone, finger, photo, three, "zombie");

            // ---------------- with the finger
            open(phone, finger, photo);
            double[] spot = lift(phone, finger, kai);
            finger.pause(160);
            shots.take("coming out");
            finger.pause(330);
            shots.take("glow");
            shots.large("glow");
            finger.move(spot[0], spot[1], spot[0] + 9, spot[1] - 14, 8);
            finger.pause(350);
            shots.take("dragged");
            shots.large("dragged");
            finger.release(spot[0] + 9, spot[1] - 14);
            finger.until("the menu", 5, () -> is(() -> lifted(phone).menu.isOpen()));
            finger.pause(600);
            shots.take("menu");
            shots.large("menu");
            // Somewhere else puts it back.
            finger.click(Canvas.X + 8, 120);
            finger.until("it's back", 5, () -> is(() -> lifted(phone) == null));
            finger.pause(300);
            shots.take("put back");

            // ---------------- a sticker of it
            StickerMaker.usual = Craft.OUTLINE;
            int had = phone.stickers.all().size();
            lift(phone, finger, kai);
            finger.pause(200);
            finger.release(spot[0], spot[1]);
            finger.until("the menu", 5, () -> is(() -> lifted(phone).menu.isOpen()));
            finger.pause(500);
            call("sticker", phone);
            finger.until("every kind", 20, () -> is(() -> field(viewer(phone), "maker") != null && ((java.util.Map<?, ?>) field(field(viewer(phone), "maker"), "looks")).size() == Craft.values().length));
            finger.pause(900);
            shots.take("outline");
            shots.large("outline");
            float cell = (Math.min(Canvas.WIDTH - 6, 5 * 12.6F + 4) - 4) / 5;
            for (Craft craft : Craft.values()) {
                if (craft == Craft.OUTLINE) continue;
                finger.click(Canvas.MIDDLE + (craft.ordinal() - 2) * cell, Canvas.BOTTOM - 33 + 10);
                finger.pause(500);
                assertEquals(craft, field(field(viewer(phone), "maker"), "craft"));
                shots.take(craft.name().toLowerCase());
                if (craft == Craft.PUFFY) shots.large("puffy");
            }
            finger.click(Canvas.MIDDLE - cell, Canvas.BOTTOM - 33 + 10);
            finger.pause(300);
            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6);
            finger.until("one more sticker", 20, () -> phone.stickers.all().size() == had + 1);
            finger.pause(400);
            shots.take("added");
            finger.until("the viewer's calm", 5, () -> is(() -> lifted(phone) == null && field(viewer(phone), "maker") == null));
            try (NativeImage sticker = NativeImage.read(Files.newInputStream(phone.stickers.all().getFirst()))) {
                assertEquals(0, sticker.getColorArgb(0, 0) >>> 24);
                assertTrue(Math.max(sticker.getWidth(), sticker.getHeight()) >= 200);
            }

            // ---------------- where nobody is, and a photo nobody knows anything about
            finger.press(Canvas.X + 14, 50);
            finger.pause(600);
            assertNull(lifted(phone));
            finger.release(Canvas.X + 14, 50);
            finger.pause(500);

            edited(all, photo, one, kai);

            // ---------------- sends one right away
            open(phone, finger, photo);
            int then = phone.stickers.all().size();
            Cutouts now = cutouts(phone, finger, photo);
            float[] rect = now.rect(one);
            lift(phone, finger, new float[]{(rect[0] + rect[2]) / 2, (rect[1] + rect[3]) / 2});
            finger.release(39, 80);
            finger.until("the menu", 5, () -> is(() -> lifted(phone).menu.isOpen()));
            call("send", phone);
            finger.until("messages", 20, () -> phone.stickers.all().size() == then + 1 && !(phone.page() instanceof PhotosPage));

            // ---------------- a portrait
            phone.open(App.CAMERA);
            finger.pause(600);
            CameraPage again = all.camera();
            again.start("portrait");
            finger.pause(1200);
            Path portrait = shoot(phone, finger);
            finger.until("who's in it", 20, () -> Files.exists(who(portrait)));
            assertEquals(3, everybody(cutouts(phone, finger, portrait)).size());
            assertNotNull(phone.photos.facts.of(portrait).portrait);
            assertNull(phone.photos.facts.of(portrait).live);
            open(phone, finger, portrait);
            lift(phone, finger, kai);
            finger.pause(500);
            shots.take("portrait");
            finger.release(39, 80);
            finger.pause(300);
        }
    }

    private static void call(String method, Phone phone) throws Exception {
        // As its menu does.
        Lifted one = lifted(phone);
        one.menu.close();
        var run = Viewer.class.getDeclaredMethod(method);
        run.setAccessible(true);
        run.invoke(viewer(phone));
    }

    /** A photo that's cut, mirrored, turned and leaning still has everybody where they are. */
    private static void edited(GlanceTest.Outdoors all, Path photo, int kai, float[] chest) throws Exception {
        Phone phone = all.phone;
        Finger finger = all.finger;
        Edit edit = new Edit();
        edit.mirrored = true;
        edit.left = 0.12F;
        edit.right = 0.92F;
        edit.top = 0.25F;
        edit.bottom = 0.85F;
        edit.lean = 7;
        boolean[] done = {false};
        phone.photos.edit(photo, edit, () -> done[0] = true);
        finger.until("it's edited", 30, () -> done[0]);
        open(phone, finger, photo);
        Cutouts now = cutouts(phone, finger, photo);
        float[] rect = now.rect(kai);
        assertNotNull(rect, "Kai is still in it");
        float middle = (rect[0] + rect[2]) / 2;
        assertTrue(middle > 0.3F && middle < 0.7F, "in the middle: " + middle);
        lift(phone, finger, new float[]{middle, (rect[1] + rect[3]) / 2});
        finger.pause(500);
        all.shots.take("edited");
        all.shots.large("edited");
        finger.release(39, 80);
        finger.pause(300);
        crafts(phone, finger, photo, kai, "edited");
    }

    /** What a shot costs with it. */
    private static void cost(GlanceTest.Outdoors all, CameraPage camera) throws Exception {
        double most = 0, whole = 0;
        int[] came = {0};
        for (int i = 0; i < 12; i++) {
            all.finger.pause(40);
            Scene scene = camera.finder.scene(0.75F);
            try (Stencil stencil = new Stencil()) {
                GL11.glFinish();
                long start = System.nanoTime();
                stencil.measure(all.lens.depth(), all.phone.beam.sight());
                stencil.cut(stencil.far(), camera.finder, scene, null, image -> {
                    came[0]++;
                    image.close();
                });
                GL11.glFinish();
                double took = (System.nanoTime() - start) / 1e6;
                if (i > 2) {
                    whole += took;
                    most = Math.max(most, took);
                }
                all.finger.pause(60);
            }
        }
        System.out.printf("LIVE stencil: %.2f ms once for each photo with 3 of them, at most %.2f, %d came back%n", whole / 9, most, came[0]);
    }

    /** Everybody in their own color, to look at. */
    private static void paint(Cutouts all) throws Exception {
        try (NativeImage image = new NativeImage(all.width, all.height, false)) {
            int[] colors = {0xFF101014, 0xFFFF453A, 0xFF30D158, 0xFF0A84FF, 0xFFFFD60A, 0xFFBF5AF2, 0xFF64D2FF, 0xFFFF9F0A, 0xFFFFFFFF};
            for (int y = 0; y < all.height; y++) for (int x = 0; x < all.width; x++) image.setColorArgb(x, y, colors[(all.which[y * all.width + x] & 255) % 9]);
            image.writeTo(OUT.resolve("lift-who.png"));
        }
    }

    /** The one who's lifted most often is whoever took the photo. */
    @Test
    void selfie() throws Exception {
        try (GlanceTest.Outdoors all = new GlanceTest.Outdoors("lift-selfie")) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            phone.music.speaker = new MusicTest.Quiet();
            var self = all.shots.stage.player;
            self.setBoundingBox(self.getDimensions(self.getPose()).getBoxAt(self.getX(), self.getY(), self.getZ()));
            Lens front = new Lens(new Scenery());
            Studio.behind = () -> {
                MinecraftClient client = MinecraftClient.getInstance();
                // The game draws the player like everybody else, so somebody who nobody sees stands where the phone is held.
                Vec3d look = self.getRotationVector(self.getPitch(), self.getYaw()), at = self.getEyePos().add(look.multiply(Reach.far(-self.getPitch())));
                var phoneAt = all.efe;
                phoneAt.setPos(at.x, at.y - phoneAt.getStandingEyeHeight(), at.z);
                phoneAt.lastX = phoneAt.lastRenderX = phoneAt.getX();
                phoneAt.lastY = phoneAt.lastRenderY = phoneAt.getY();
                phoneAt.lastZ = phoneAt.lastRenderZ = phoneAt.getZ();
                phoneAt.setYaw(self.getYaw() + 180);
                phoneAt.lastYaw = phoneAt.headYaw = phoneAt.lastHeadYaw = phoneAt.bodyYaw = phoneAt.lastBodyYaw = phoneAt.getYaw();
                phoneAt.setPitch(-self.getPitch());
                phoneAt.lastPitch = phoneAt.getPitch();
                front.film(phoneAt, false, Finger.WIDTH, Finger.HEIGHT, 1);
                try {
                    TestWorld.putAny(Camera.class, client.gameRenderer.getCamera(), "pos", front.eye);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                client.gameRenderer.getCamera().getRotation().set(front.turned.getNormalizedRotation(new Quaternionf()).conjugate());
                phone.beam.drawn(front.through);
                RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(front.picture(), client.getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, Finger.WIDTH, Finger.HEIGHT);
                if (phone.page() instanceof CameraPage camera) camera.posing.world = front::depth;
                phone.world();
            };
            phone.open(App.CAMERA);
            finger.pause(600);
            phone.flip();
            finger.pause(9000);
            assertTrue(all.camera().selfie() && !all.camera().finder.lensed());
            one(all, "up");
            phone.open(App.CAMERA);
            finger.pause(300);
            assertTrue(all.camera().selfie());
            finger.set("where", Phone.Where.HAND);
            finger.pause(9000);
            assertTrue(all.camera().finder.lensed());
            Path side = shoot(phone, finger);
            finger.until("who's in it", 20, () -> Files.exists(who(side)));
            finger.set("where", Phone.Where.CLOSE);
            sticker(all, side, "side");
        }
    }

    private static void one(GlanceTest.Outdoors all, String name) throws Exception {
        Path photo = shoot(all.phone, all.finger);
        all.finger.until("who's in it", 20, () -> Files.exists(who(photo)));
        sticker(all, photo, name);
    }

    private static void sticker(GlanceTest.Outdoors all, Path photo, String name) throws Exception {
        Phone phone = all.phone;
        Finger finger = all.finger;
        Files.copy(photo, OUT.resolve("lift-selfie-" + name + "-photo.png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        open(phone, finger, photo);
        Cutouts seen = cutouts(phone, finger, photo);
        int self = 0;
        float most = 0;
        for (int one : everybody(seen)) {
            float[] rect = seen.rect(one);
            float large = (rect[2] - rect[0]) * (rect[3] - rect[1]);
            if (large > most) {
                most = large;
                self = one;
            }
        }
        System.out.println("LIVE selfie " + name + ": " + everybody(seen) + ", the largest is " + self + " with " + most);
        assertTrue(most > 0.08F);
        crafts(phone, finger, photo, self, "selfie-" + name);
        float[] rect = seen.rect(self);
        lift(phone, finger, new float[]{(rect[0] + rect[2]) / 2, (rect[1] * 0.5F + rect[3] * 0.5F)});
        finger.pause(450);
        all.shots.take(name + " glow");
        finger.release(39, 90);
        finger.until("the menu", 5, () -> is(() -> lifted(phone).menu.isOpen()));
        finger.pause(500);
        all.shots.take(name + " menu");
        call("sticker", phone);
        finger.until("every kind", 20, () -> is(() -> field(viewer(phone), "maker") != null && ((java.util.Map<?, ?>) field(field(viewer(phone), "maker"), "looks")).size() == Craft.values().length));
        finger.pause(900);
        all.shots.take(name + " sticker");
        all.shots.large(name + " sticker");
        // The cross leaves it as it was.
        int had = phone.stickers.all().size();
        finger.click(Canvas.X + 8, Canvas.TOP + 5.6);
        finger.until("the photo", 5, () -> is(() -> field(viewer(phone), "maker") == null && lifted(phone) == null));
        assertEquals(had, phone.stickers.all().size());
    }
}
