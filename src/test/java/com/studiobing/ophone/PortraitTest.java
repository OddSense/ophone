package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Portraits in the test world: whether the camera knows how far away everything is and who it's of, and what they look like in every light. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class PortraitTest {
    /** Lets the camera know what a game that has just drawn the world knows. */
    static void deep(GlanceTest.Outdoors all) {
        Runnable color = Studio.behind;
        Studio.behind = () -> {
            color.run();
            if (all.phone.page() instanceof CameraPage camera) camera.posing.world = all.lens::depth;
            all.phone.world();
        };
    }

    private static Object field(Object from, String name) throws Exception {
        return LibraryTest.get(from, name);
    }

    @Test
    void portraits() throws Exception {
        try (GlanceTest.Outdoors all = new GlanceTest.Outdoors("portrait")) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            Shots shots = all.shots;
            deep(all);
            finger.icon(App.CAMERA);
            finger.pause(600);
            CameraPage camera = all.camera();
            assertNull(field(camera.posing, "gauge"), "nothing's measured for an ordinary photo");
            finger.click(all.mode(CameraPage.Mode.PORTRAIT), 145.6);
            finger.pause(1200);
            assertEquals(CameraPage.Mode.PORTRAIT, field(camera, "mode"));
            assertEquals(Sitter.Trouble.NONE, camera.posing.trouble());
            assertTrue(camera.posing.sitter.person());
            shots.take("natural");
            shots.large("natural");
            distances(all, camera);

            // Every light, by turning the wheel.
            for (Portrait.Light light : Portrait.Light.values()) {
                if (light == Portrait.Light.NATURAL) continue;
                finger.drag(39, 109.5, 39 - 11.2, 109.5, 60);
                finger.pause(500);
                assertEquals(light, camera.posing.style.light());
                shots.take(light.name().toLowerCase());
                if (light == Portrait.Light.STAGE || light == Portrait.Light.CONTOUR) shots.large(light.name().toLowerCase());
            }
            finger.pull(39, 109.5, 39 + 25, 109.5);
            finger.pause(150);
            shots.take("wheel");
            shots.large("wheel");
            finger.release(39 + 60, 109.5);
            finger.pause(300);
            camera.posing.style = Portrait.Style.USUAL;
            finger.click(Canvas.RIGHT - 16.4, 17.6);
            finger.pause(300);
            finger.drag(39, 109.5, 39 + 16.2, 109.5, 60);
            finger.pause(400);
            assertEquals(1.4F, camera.posing.style.f(), 0.01);
            shots.take("wide open");
            shots.large("wide open");
            finger.drag(39, 109.5, 39 - 60, 109.5, 60);
            finger.pause(400);
            assertEquals(16, camera.posing.style.f(), 0.01);
            shots.take("closed");
            finger.click(Canvas.RIGHT - 16.4, 17.6);
            camera.posing.style = Portrait.Style.USUAL;
            finger.click(39 + 8.6, 94);
            finger.pause(700);
            assertEquals(3, camera.finder.zoom(), 0.01);
            shots.take("closer");
            finger.click(39 - 8.6, 94);
            finger.pause(700);

            // One in another light than usual.
            camera.posing.style = Portrait.Style.USUAL.light(Portrait.Light.CONTOUR).f(2);
            finger.pause(300);
            int before = phone.photos.all().size();
            phone.shoot();
            finger.until("the portrait is saved", 30, () -> phone.photos.all().size() > before);
            Path photo = phone.photos.all().getFirst();
            Facts.Fact fact = phone.photos.facts.of(photo);
            Path sharp = photo.resolveSibling("originals").resolve(photo.getFileName()), seen = photo.resolveSibling(".seen");
            assertNotNull(fact.portrait);
            assertTrue(fact.portrait.person());
            assertEquals(Portrait.Light.CONTOUR, fact.portrait.style().light());
            assertFalse(phone.photos.edited(photo), "it's not edited, only a portrait");
            assertTrue(Files.exists(sharp));
            assertTrue(Files.exists(Depth.file(seen, photo)));
            assertTrue(fact.seen.stream().anyMatch(one -> one.name().equals("Noor")), "who's in it");
            assertNotNull(Scene.read(seen, photo), "what Siri knows about it");
            System.out.println("LIVE portrait " + fact.portrait + ", " + Files.size(photo) / 1000 + " KB, sharp " + Files.size(sharp) / 1000 + " KB, distances " + Files.size(Depth.file(seen, photo)) / 1000 + " KB");
            Files.copy(photo, Path.of(System.getProperty("pictures"), "portrait-photo.png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);

            // Behind somebody invisible there's nobody.
            all.kai.setInvisible(true);
            finger.pause(900);
            assertNotSame(all.efe, ((java.util.List<?>) field(camera.posing.sitter, "them")).stream().findFirst().orElse(null));
            shots.take("kai hides");
            all.kai.setInvisible(false);

            changes(all, photo, sharp);
        }
    }

    /** Everywhere in the picture it's as far away as a ray says. */
    private static void distances(GlanceTest.Outdoors all, CameraPage camera) throws Exception {
        Sight sight = all.phone.beam.sight();
        NativeImage[] got = new NativeImage[1];
        ((Gauge) field(camera.posing, "gauge")).take(image -> got[0] = image);
        for (int i = 0; i < 100 && got[0] == null; i++) all.finger.pause(20);
        assertNotNull(got[0]);
        Depth depth = Depth.of(got[0]);
        got[0].close();
        MinecraftClient client = MinecraftClient.getInstance();
        Vec3d ahead = sight.way(0.5F, 0.5F, 1, sight.shape());
        int right = 0, wrong = 0, them = 0;
        for (int i = 0; i < 400; i++) {
            float u = (i % 20 + 0.5F) / 20, v = (i / 20 + 0.5F) / 20;
            Vec3d way = sight.way(u, v, 1, sight.shape());
            int at = (int) (v * depth.height) * depth.width + (int) (u * depth.width);
            if (depth.who[at] > 0.5F) {
                them++;
                continue;
            }
            HitResult hit = client.world.raycast(new RaycastContext(sight.eye(), sight.eye().add(way.multiply(40)), RaycastContext.ShapeType.VISUAL, RaycastContext.FluidHandling.NONE, client.player));
            if (hit.getType() == HitResult.Type.MISS || depth.over[at] == 0) continue;
            double want = hit.getPos().subtract(sight.eye()).dotProduct(ahead);
            // Plants, and others who stand there, aren't in the way of a ray.
            if (Math.abs(1 / depth.over[at] / want - 1) < 0.02) right++;
            else wrong++;
        }
        System.out.println("LIVE distances: " + right + " right, " + wrong + " wrong, " + them + " on somebody");
        assertTrue(right > 60 && wrong < right / 3, right + " and " + wrong);
        assertTrue(them > 0);
        // Right on Kai's chest, and not next to it.
        Box box = Scene.box(all.kai);
        float[] chest = sight.place(new Vec3d(box.getCenter().x, box.minY + 1.2, box.getCenter().z), 1, sight.shape());
        int at = (int) (chest[1] * depth.height) * depth.width + (int) (chest[0] * depth.width);
        assertTrue(depth.who[at] > 0.5F);
        assertEquals(box.getCenter().subtract(sight.eye()).dotProduct(ahead), 1 / depth.over[at], 0.45);
    }

    /** In Photos it can be in another light, softer, or no portrait at all. */
    private static void changes(GlanceTest.Outdoors all, Path photo, Path sharp) throws Exception {
        Phone phone = all.phone;
        Finger finger = all.finger;
        Shots shots = all.shots;
        phone.photo(photo);
        finger.pause(1500);
        shots.take("in photos");
        shots.large("in photos");
        PhotosPage page = (PhotosPage) phone.page();
        finger.click(Canvas.X + 14, Canvas.TOP + 16.4);
        finger.until("the editor", 10, () -> {
            try {
                return field(page, "retouch") != null;
            } catch (Exception e) {
                return false;
            }
        });
        finger.pause(2500);
        shots.take("edit");
        shots.large("edit");
        finger.drag(39, 120.5, 39 - 11.2, 120.5, 60);
        finger.pause(1800);
        shots.take("another light");
        shots.large("another light");
        Retouch retouch = (Retouch) field(page, "retouch");
        // The first capsule turns it off.
        float[] shown = (float[]) field(retouch, "shown");
        finger.click(Canvas.MIDDLE, shown[1] + 5.4);
        finger.pause(1500);
        shots.take("off");
        assertFalse(((Edit) field(retouch, "edit")).portrait.on());
        finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6);
        finger.until("it's saved", 20, () -> phone.photos.edited(photo));
        finger.pause(900);
        shots.take("saved without");
        try (NativeImage now = Jpeg.read(Files.readAllBytes(photo)); NativeImage before = Jpeg.read(Files.readAllBytes(sharp))) {
            for (int i = 0; i < 500; i++) assertEquals(before.getColorArgb(i * 37 % before.getWidth(), i * 91 % before.getHeight()), now.getColorArgb(i * 37 % now.getWidth(), i * 91 % now.getHeight()));
        }
        // Back to how it was taken.
        boolean[] done = {false};
        phone.photos.edit(photo, new Edit(), () -> done[0] = true);
        finger.until("it's a portrait again", 20, () -> done[0]);
        assertFalse(phone.photos.edited(photo));
        assertTrue(Files.exists(sharp), "the sharp one is still needed");
        try (NativeImage now = Jpeg.read(Files.readAllBytes(photo)); NativeImage before = Jpeg.read(Files.readAllBytes(sharp))) {
            int same = 0;
            for (int i = 0; i < 500; i++) if (before.getColorArgb(i * 37 % before.getWidth(), i * 91 % before.getHeight()) == now.getColorArgb(i * 37 % now.getWidth(), i * 91 % now.getHeight())) same++;
            assertTrue(same < 300, "it's soft again, " + same);
        }
        // A second one can be changed too.
        int before = phone.photos.all().size();
        phone.photos.duplicate(java.util.List.of(photo), () -> {
        });
        finger.until("a copy", 20, () -> phone.photos.all().size() > before);
        Path copy = phone.photos.all().stream().filter(one -> !one.equals(photo) && phone.photos.facts.of(one).portrait != null).findFirst().orElseThrow();
        assertTrue(Files.exists(sharp.resolveSibling(copy.getFileName())));
        assertTrue(Files.exists(Depth.file(photo.resolveSibling(".seen"), copy)));
        phone.photos.delete(copy);
        finger.pause(500);
        phone.photos.erase(java.util.List.of(photo.resolveSibling("deleted").resolve(copy.getFileName())));
        finger.pause(500);
        assertFalse(Files.exists(sharp.resolveSibling(copy.getFileName())));
        assertFalse(Files.exists(Depth.file(photo.resolveSibling(".seen"), copy)), "nothing of it is left");
        assertTrue(new Shelf(phone.photos).kinds().stream().anyMatch(one -> one.id().equals("portraits")));
    }

    /** From the front, close up in the hand. */
    @Test
    void selfie() throws Exception {
        try (GlanceTest.Outdoors all = new GlanceTest.Outdoors("portrait-selfie")) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            var self = all.shots.stage.player;
            self.setBoundingBox(self.getDimensions(self.getPose()).getBoxAt(self.getX(), self.getY(), self.getZ()));
            // What the game draws while somebody holds the phone out: the player from their own hand.
            Lens front = new Lens(new Scenery());
            Studio.behind = () -> {
                MinecraftClient client = MinecraftClient.getInstance();
                front.film(all.shots.stage.player, true, Finger.WIDTH, Finger.HEIGHT, 1);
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
            finger.icon(App.CAMERA);
            finger.pause(600);
            CameraPage camera = all.camera();
            camera.start("portrait");
            finger.pause(500);
            phone.flip();
            finger.pause(9000);
            assertTrue(camera.selfie());
            assertFalse(camera.finder.lensed());
            assertEquals(Sitter.Trouble.NONE, camera.posing.trouble());
            all.shots.take("natural");
            all.shots.large("natural");
            for (Portrait.Light light : Portrait.Light.values()) {
                camera.posing.style = Portrait.Style.USUAL.light(light);
                finger.pause(500);
                if (light != Portrait.Light.NATURAL) all.shots.take(light.name().toLowerCase());
            }
            camera.posing.style = Portrait.Style.USUAL.light(Portrait.Light.STAGE);
            finger.pause(300);
            all.shots.large("stage");
            int before = phone.photos.all().size();
            phone.shoot();
            finger.until("the selfie is saved", 30, () -> phone.photos.all().size() > before);
            assertNotNull(phone.photos.facts.of(phone.photos.all().getFirst()).portrait);
            // Nobody holds the phone anymore.
            all.shots.stage.world.everybody().remove(self);
            finger.pause(700);
            assertEquals(Sitter.Trouble.NOBODY, camera.posing.trouble());
            all.shots.take("nobody");
            all.shots.large("nobody");
            all.shots.stage.world.everybody().add(self);

            // At the side of the game, the phone has a lens of its own for that.
            finger.set("where", Phone.Where.HAND);
            camera.posing.style = Portrait.Style.USUAL;
            finger.pause(9000);
            assertTrue(camera.finder.lensed());
            assertEquals(Sitter.Trouble.NONE, camera.posing.trouble());
            assertTrue(camera.posing.sitter.person());
            all.finger.draw("side");
        }
    }
}
