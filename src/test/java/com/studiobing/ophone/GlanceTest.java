package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** Siri in the camera and in photos, in front of a made-up world with players, a zombie and some blocks. Nobody's asked but made-up lists and a made-up Google. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class GlanceTest {
    /** A phone whose camera sees a real picture of the world around it. */
    static final class Outdoors implements AutoCloseable {
        final Shots shots;
        final Phone phone;
        final Finger finger;
        final OtherClientPlayerEntity kai, noor, efe;
        final ZombieEntity zombie;
        final BlockPos obsidian;
        final List<String> said = new ArrayList<>(), questions = new ArrayList<>();
        final List<Consumer<Siri.Answer>> waiting = new ArrayList<>();
        final Lens lens;
        final List<net.minecraft.client.gui.screen.Screen> screens = new ArrayList<>();

        Outdoors(String name) throws Exception {
            shots = new Shots(name);
            lens = new Lens(new Scenery());
            phone = shots.phone;
            finger = shots.finger;
            Studio.put("renderTickCounter", RenderTickCounter.ONE);
            Studio.put("currentScreen", null);
            Stage stage = shots.stage;
            double x = 12.5, z = 14.5, yaw = Math.toRadians(200), ax = -Math.sin(yaw), az = Math.cos(yaw), rx = -az, rz = ax;
            stage.move(x, Stage.ground(12, 14) + 1, z, 200);
            Thing.swirls = one -> InsightTest.SWIRLS.getOrDefault(one, List.of());
            kai = stage.visit("Kai", x + ax * 4.4, z + az * 4.4, 20);
            kai.setUuid(UUID.fromString("5b7e1c1a-7a53-4c0e-9d5e-3f1f6f1f9a01"));
            kai.equipStack(EquipmentSlot.HEAD, InsightTest.with(Items.NETHERITE_HELMET, 100, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3));
            kai.equipStack(EquipmentSlot.CHEST, InsightTest.with(Items.NETHERITE_CHESTPLATE, 500, Enchantments.PROTECTION, 4));
            kai.equipStack(EquipmentSlot.LEGS, InsightTest.with(Items.NETHERITE_LEGGINGS, 5, Enchantments.PROTECTION, 4));
            kai.equipStack(EquipmentSlot.FEET, InsightTest.with(Items.NETHERITE_BOOTS, 460, Enchantments.PROTECTION, 4, Enchantments.FEATHER_FALLING, 4));
            kai.equipStack(EquipmentSlot.MAINHAND, InsightTest.with(Items.NETHERITE_SWORD, 30, Enchantments.SHARPNESS, 5));
            kai.setHealth(17);
            InsightTest.drinks(kai, StatusEffects.STRENGTH, StatusEffects.SPEED);
            noor = stage.visit("Noor", x + ax * 6.5 + rx * 1.5, z + az * 6.5 + rz * 1.5, 0);
            noor.setHealth(20);
            efe = stage.visit("Efe", x + ax * 9 + rx * -1, z + az * 9 + rz * -1, 0);
            efe.setInvisible(true);
            zombie = new ZombieEntity(EntityType.ZOMBIE, stage.world);
            double zx = x + ax * 5.5 + rx * -1.4, zz = z + az * 5.5 + rz * -1.4;
            int ground = Stage.ground((int) Math.floor(zx), (int) Math.floor(zz)) + 1;
            zombie.setPos(zx, ground, zz);
            zombie.lastX = zombie.lastRenderX = zx;
            zombie.lastY = zombie.lastRenderY = ground;
            zombie.lastZ = zombie.lastRenderZ = zz;
            zombie.setYaw(20);
            zombie.bodyYaw = zombie.lastBodyYaw = zombie.headYaw = zombie.lastHeadYaw = 20;
            stage.world.everybody().add(zombie);
            for (var one : List.of(kai, noor, efe, zombie)) one.setBoundingBox(one.getDimensions(one.getPose()).getBoxAt(one.getX(), one.getY(), one.getZ()));
            stage.player.setHealth(20);
            int bx = (int) Math.floor(x + ax * 3 + rx * 1.1), bz = (int) Math.floor(z + az * 3 + rz * 1.1);
            obsidian = new BlockPos(bx, Stage.ground(bx, bz) + 1, bz);
            InsightTest.put(stage, obsidian, Blocks.OBSIDIAN.getDefaultState());
            // As the game would draw it on the whole window.
            for (int i = 0; i < 260; i++) {
                lens.film(stage.player, false, Finger.WIDTH, Finger.HEIGHT, 0.42F);
                Thread.sleep(31);
            }
            MinecraftClient client = MinecraftClient.getInstance();
            Camera camera = client.gameRenderer.getCamera();
            TestWorld.putAny(Camera.class, camera, "pos", lens.eye);
            camera.getRotation().set(lens.turned.getNormalizedRotation(new Quaternionf()).conjugate());
            phone.beam.drawn(lens.through);
            Studio.behind = () -> RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(lens.picture(), client.getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, Finger.WIDTH, Finger.HEIGHT);
            phone.siri.voice = new Siri.Voice() {
                @Override
                public void say(String text, float loud) {
                    said.add(text);
                }

                @Override
                public void hush() {
                }
            };
            phone.screens = screens::add;
            // A microphone that never hears anything.
            phone.siri.sound = to -> () -> {
            };
            phone.siri.knows = (question, to) -> {
                questions.add(question);
                waiting.add(to);
            };
            phone.look().meetsSiri = true;
            phone.look().siri = false;
        }

        CameraPage camera() {
            return (CameraPage) phone.page();
        }

        /** Where to touch one of the modes. */
        double mode(CameraPage.Mode one) throws Exception {
            float[] at = ((float[][]) LibraryTest.get(camera(), "places"))[one.ordinal()];
            return (at[0] + at[1]) / 2;
        }

        void siri() throws Exception {
            finger.icon(App.CAMERA);
            finger.pause(500);
            // It's too far away for the row, so there's a stop on the way.
            finger.click(mode(CameraPage.Mode.PORTRAIT), 145.6);
            finger.pause(600);
            finger.drag(Canvas.MIDDLE, 145.6, Canvas.MIDDLE - 27, 145.6, 300);
            finger.pause(900);
            assertEquals(CameraPage.Mode.SIRI, LibraryTest.get(camera(), "mode"));
        }

        Thing thing(String name) {
            return new Live(phone, camera().finder, () -> null).scene().things.stream().filter(one -> one.name.equals(name)).findFirst().orElseThrow();
        }

        /** The middle of something on the glass. */
        double[] place(Thing one) {
            float[] at = camera().glance.place(one);
            assertNotNull(at, one.name + " can be seen");
            return new double[]{at[0], at[1]};
        }

        Thing picked() throws Exception {
            return (Thing) LibraryTest.get(camera().glance, "picked");
        }

        @Override
        public void close() throws Exception {
            Studio.behind = null;
            Studio.put("currentScreen", null);
            TestWorld.putAny(Camera.class, MinecraftClient.getInstance().gameRenderer.getCamera(), "pos", Vec3d.ZERO);
            shots.close();
        }
    }

    @Test
    void camera() throws Exception {
        try (Outdoors all = new Outdoors("glance"); TiersTest.Lists lists = new TiersTest.Lists()) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            Shots shots = all.shots;
            finger.icon(App.CAMERA);
            finger.pause(600);
            assertEquals(Phone.Where.AIM, phone.where());
            shots.take("photo");
            phone.home();
            finger.pause(500);
            all.siri();
            shots.take("siri");
            shots.large("siri");
            CameraPage camera = all.camera();
            assertSame(camera.glance, phone.siri.eyes());

            // A touch on somebody.
            Thing kai = all.thing("Kai");
            double[] at = all.place(kai);
            finger.click(at[0], at[1]);
            finger.pause(500);
            assertEquals("Kai", all.picked().name);
            shots.take("picked");
            shots.large("picked");
            phone.siri.show("What effect is that potion particle");
            finger.pause(500);
            shots.take("listening");
            shots.large("listening");
            assertFalse(phone.siri.covers(), "the picture stays free");
            phone.siri.ask("What effect is that potion particle color on that player?");
            finger.pause(600);
            assertEquals(Siri.State.ANSWERS, phone.siri.state());
            assertTrue(all.said.getLast().contains("Strength"), all.said.getLast());
            shots.take("effect");
            shots.large("effect");

            // The lists of the best players, which take a moment.
            lists.says.put("two", new TiersTest.Says(200, TiersTest.KAI, 700));
            phone.siri.ask("What pvp tier is that player?");
            assertEquals(Siri.State.THINKS, phone.siri.state());
            finger.pause(350);
            shots.take("thinking");
            finger.until("the tier", 10, () -> phone.siri.state() == Siri.State.ANSWERS);
            assertTrue(phone.siri.text().contains("HT2"), phone.siri.text());
            finger.pause(500);
            shots.take("tier");
            shots.large("tier");
            assertEquals(0, all.questions.size());

            // The block next to them.
            phone.siri.stop();
            Vec3d middle = Vec3d.ofCenter(all.obsidian);
            float[] in = camera.finder.sight().place(middle, camera.finder.crop(), Photos.SHAPE);
            finger.click(Canvas.X + in[0] * Canvas.WIDTH, 17 + in[1] * Canvas.WIDTH / Photos.SHAPE);
            finger.pause(500);
            assertEquals("Obsidian", all.picked().name);
            phone.siri.ask("How long does that block take to mine with your fist?");
            finger.pause(600);
            assertTrue(phone.siri.text().contains("4 minutes 10 seconds"), phone.siri.text());
            shots.take("fist");
            shots.large("fist");

            // With letters.
            finger.set("where", Phone.Where.AIM);
            all.screens.clear();
            phone.flip();
            finger.pause(400);
            assertTrue(camera.typing(), "a right-click while looking around");
            assertEquals(Phone.Where.CLOSE, phone.where());
            assertInstanceOf(PhoneScreen.class, all.screens.getLast(), "the mouse is a finger again");
            shots.take("typing");
            finger.type("can i mine that");
            finger.pause(300);
            shots.take("typed");
            shots.large("typed");
            finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
            finger.pause(500);
            assertFalse(camera.typing());
            assertTrue(phone.siri.text().contains("Diamond Pickaxe"), phone.siri.text());
            shots.take("mining");
            phone.siri.stop();

            // Something that nobody can see here, for Google. It never gets to know who's there.
            phone.siri.ask("who won the world cup in 2022?");
            assertEquals(Siri.State.THINKS, phone.siri.state());
            assertEquals(1, all.questions.size());
            all.waiting.getLast().accept(new Siri.Answer(Siri.Kind.AI, "Argentina won the 2022 FIFA World Cup, beating France 4-2 on penalties after a 3-3 draw in the final.", null));
            finger.pause(600);
            shots.take("google");
            shots.large("google");
            // Something that has to be confirmed is in front of everything, with the mouse as a finger.
            finger.set("where", Phone.Where.AIM);
            phone.siri.ask("Text Kai dinner is ready");
            finger.pause(300);
            assertTrue(phone.siri.covers(), phone.siri.text());
            assertEquals(Phone.Where.CLOSE, phone.where());
            shots.take("a text");
            phone.siri.ask("no");
            assertFalse(phone.siri.on());
            // The wheel is for a closer look, and doesn't lose what's picked.
            phone.siri.ask("is Kai a good youtuber?");
            assertFalse(all.questions.getLast().contains("Kai"), all.questions.getLast());
            phone.siri.stop();

            // Nothing was said at all: then it says what's there.
            finger.click(at[0], 24);
            phone.siri.show("");
            phone.siri.ask("");
            finger.pause(600);
            assertEquals(Siri.State.ANSWERS, phone.siri.state());
            shots.take("everything");
            shots.large("everything");
            phone.siri.stop();

            // Compared with me, and something that has to be confirmed.
            finger.click(at[0], at[1]);
            phone.siri.ask("Who would win, me or them?");
            finger.pause(600);
            shots.take("compared");
            shots.large("compared");
            phone.siri.stop();

            // The wiki about a thing, and the address book about somebody.
            finger.click(Canvas.RIGHT - Glance.ASIDE, 128.8);
            finger.pause(900);
            assertEquals(App.CONTACTS, finger.app() == App.CALLS ? App.CONTACTS : finger.app(), "their card");
            shots.take("their card");
            assertNull(phone.siri.eyes(), "it only looks while the camera's there");
            phone.home();
            finger.pause(500);
            phone.siri.ask("What time is it?");
            assertTrue(phone.siri.covers(), "it's its usual self again");
            phone.siri.stop();
        }
    }

    /** A photo still knows everything that was there, however it's cropped, and nobody else ever gets that. */
    @Test
    void photos() throws Exception {
        try (Outdoors all = new Outdoors("glance-photo")) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            Shots shots = all.shots;
            phone.photos.refresh();
            finger.until("the old ones", 10, () -> phone.photos.all().size() >= 8);
            int before = phone.photos.all().size();
            finger.icon(App.CAMERA);
            finger.pause(600);
            phone.shoot();
            finger.until("the photo", 20, () -> phone.photos.all().size() > before);
            Path photo = phone.photos.all().getFirst(), seen = phone.photos.folder().resolve(".seen");
            assertTrue(Files.exists(Scene.file(seen, photo)));
            assertFalse(phone.photos.facts.of(photo).tags().stream().anyMatch(one -> one.name().equals("Efe")), "nobody who's invisible is ever named in what others get");
            String others = Files.readString(phone.photos.folder().resolve("photos.json"));
            assertFalse(others.contains("Efe") || others.contains("netherite"), "that's only in the file next to it");
            // All of them are gone, and the photo doesn't mind.
            shots.stage.world.everybody().removeIf(one -> one != shots.stage.player);
            Studio.behind = null;
            phone.home();
            finger.pause(600);
            finger.icon(App.PHOTOS);
            PhotosPage page = (PhotosPage) phone.page();
            page.show(photo);
            finger.until("its scene", 10, () -> phone.photos.scene(photo) != null);
            finger.pause(500);
            shots.take("a photo");
            shots.large("photo");
            Viewer viewer = (Viewer) LibraryTest.get(page, "viewer");
            assertFalse(viewer.asks());
            var place = Viewer.class.getDeclaredMethod("place");
            place.setAccessible(true);
            float[] at = (float[]) place.invoke(viewer);
            finger.click(Math.min(at[0] + at[2], Canvas.RIGHT) - 7.2, Math.min(at[1] + at[3], 129.5 - 8) - 7.2);
            assertTrue(viewer.asks());
            finger.pause(500);
            shots.take("asking");
            Scene scene = phone.photos.scene(photo);
            Thing kai = scene.things.stream().filter(one -> one.name.equals("Kai")).findFirst().orElseThrow();
            at = (float[]) place.invoke(viewer);
            finger.click(at[0] + (kai.left + kai.right) / 2 * at[2], at[1] + (kai.top + kai.bottom) / 2 * at[3]);
            finger.pause(400);
            Glance glance = (Glance) LibraryTest.get(viewer, "glance");
            assertEquals("Kai", ((Thing) LibraryTest.get(glance, "picked")).name);
            phone.siri.ask("What armor are they wearing?");
            finger.pause(600);
            assertTrue(phone.siri.text().contains("Netherite"), phone.siri.text());
            shots.take("armor");
            shots.large("armor");
            phone.siri.ask("Is anybody invisible here?");
            assertTrue(phone.siri.text().contains("Efe"), phone.siri.text());
            phone.siri.stop();
            // On the lock screen nobody sees the photo.
            finger.set("locked", true);
            assertNull(phone.siri.eyes());
            phone.siri.ask("What time is it?");
            assertTrue(phone.siri.covers());
            phone.siri.stop();
            finger.set("locked", false);
            // One step back after the other: what's picked, the questions, and the photo.
            phone.back();
            assertNull(LibraryTest.get(glance, "picked"));
            assertTrue(viewer.asks());
            phone.back();
            assertFalse(viewer.asks());
            assertNull(phone.siri.eyes());
            finger.pause(400);
            shots.take("a photo again");
            viewer.ask(true);
            assertNotNull(phone.siri.eyes());
            phone.home();
            assertNull(phone.siri.eyes(), "leaving the app is enough");
            // Also when it's locked in between.
            finger.pause(400);
            finger.icon(App.PHOTOS);
            page.show(photo);
            finger.pause(500);
            ((Viewer) LibraryTest.get(page, "viewer")).ask(true);
            finger.set("locked", true);
            phone.home();
            finger.set("locked", false);
            assertNull(phone.siri.eyes(), "and it's not still looking after that");
            finger.pause(400);

            // Only the left half of it is kept, so what's left has moved.
            Edit half = new Edit();
            half.right = 0.5F;
            boolean[] done = {false};
            phone.photos.edit(photo, half, () -> done[0] = true);
            finger.until("the edit", 20, () -> done[0]);
            finger.until("its new scene", 10, () -> phone.photos.scene(photo) != null);
            Thing moved = phone.photos.scene(photo).things.stream().filter(one -> one.name.equals("Kai")).findFirst().orElseThrow();
            assertEquals(kai.left * 2, moved.left, 0.02, "twice as far to the right");
            done[0] = false;
            int count = phone.photos.all().size();
            phone.photos.duplicate(List.of(photo), () -> done[0] = true);
            finger.until("a second one", 20, () -> done[0] && phone.photos.all().size() > count);
            Path second = phone.photos.all().stream().filter(one -> !one.equals(photo) && Files.exists(Scene.file(seen, one))).findFirst().orElseThrow();
            Thing same = Scene.read(seen, second).things.stream().filter(one -> one.name.equals("Kai")).findFirst().orElseThrow();
            assertEquals(moved.left, same.left, 0.01, "the copy looks like that from the start");
            phone.photos.delete(List.of(second));
            phone.photos.erase(List.of(second));
            finger.until("it's gone for good", 10, () -> !Files.exists(Scene.file(seen, second)));
            assertTrue(Files.exists(Scene.file(seen, photo)));
            // The other photos, from before, have nothing to ask about.
            Path old = phone.photos.all().getLast();
            finger.pause(300);
            assertNull(phone.photos.scene(old));
        }
    }

    /** On every shape of phone, with the longest answers. */
    @Test
    void models() throws Exception {
        try (Outdoors all = new Outdoors("glance-models")) {
            Phone phone = all.phone;
            Finger finger = all.finger;
            for (Handset what : new Handset[]{Handset.PRO_16, Handset.SIX_S, Handset.ORIGINAL, Handset.DUO, Handset.DUO}) {
                boolean opened = phone.look().handset == Handset.DUO;
                phone.become(what);
                phone.look().opened = opened;
                finger.pause(500);
                phone.home();
                finger.pause(500);
                all.siri();
                finger.close();
                String name = what.name().toLowerCase() + (opened ? " open" : "");
                Thing kai = new Live(phone, all.camera().finder, () -> null).scene().things.stream().filter(one -> one.name.equals("Kai")).findFirst().orElseThrow();
                all.camera().glance.tap(new org.joml.Vector2f(all.camera().glance.place(kai)));
                assertEquals("Kai", all.picked().name, name);
                phone.siri.ask("What armor is that player wearing?");
                finger.pause(600);
                all.shots.take(name);
                all.shots.large(name.replace(' ', '-'));
                float[] card = all.camera().glance.shown();
                assertTrue(card[0] >= Canvas.X && card[0] + card[2] <= Canvas.RIGHT && card[1] >= Canvas.Y && card[1] + card[3] <= 128, name + ": " + java.util.Arrays.toString(card));
                phone.siri.stop();
                all.camera().glance.write();
                finger.type("how far away are they");
                finger.pause(400);
                all.shots.take(name + ", typing");
                all.camera().glance.back();
            }
            phone.look().opened = false;
            phone.become(Handset.PRO_16);
        }
    }
}
