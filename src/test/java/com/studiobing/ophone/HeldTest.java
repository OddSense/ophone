package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.*;

/** A phone in somebody's hand, and how others find out about it. */
class HeldTest {
    /** Two phones and what the server passes on between them, sometimes a little late. */
    @Test
    void signals() {
        UUID who = UUID.randomUUID(), nobody = UUID.randomUUID();
        for (int late = 0; late < 3; late++) {
            RandomGenerator random = RandomGenerator.of("L64X128MixRandom");
            Signals mine = new Signals(), theirs = new Signals();
            boolean seen = true, going = true;
            int arrives = -1, sent = 0;
            for (int body = 0; body < 11; body++) {
                for (int tick = 0; tick < 2 * Signals.EVERY; tick++) {
                    if (mine.tick(true, body)) {
                        going = mine.marked();
                        arrives = random.nextInt(late + 1);
                        sent++;
                    }
                    if (arrives-- == 0) seen = going;
                    theirs.next();
                    theirs.see(who, seen);
                    theirs.see(nobody, false);
                    if (tick > 100) assertEquals(new Signals.State(true, body), theirs.of(who), "body " + body + " tick " + tick + " late " + late);
                }
                for (int tick = 0; tick < 100; tick++) {
                    if (mine.tick(false, body)) {
                        going = mine.marked();
                        arrives = random.nextInt(late + 1);
                    }
                    if (arrives-- == 0) seen = going;
                    theirs.next();
                    theirs.see(who, seen);
                    if (tick > 30) assertFalse(theirs.of(who).out(), "put away");
                }
            }
            assertTrue(sent < 11 * 2 * 14, "not much is sent: " + sent);
            assertNull(theirs.of(nobody));
            // Somebody who has just come near.
            Signals late2 = new Signals();
            mine.tick(true, 7);
            for (int tick = 0; tick < 137; tick++) mine.tick(true, 7);
            for (int tick = 0; tick < Signals.EVERY + 80; tick++) {
                mine.tick(true, 7);
                late2.next();
                late2.see(who, mine.marked());
            }
            assertEquals(new Signals.State(true, 7), late2.of(who));
            // Without the mod there's never a mark again.
            for (int tick = 0; tick < 1000; tick++) {
                late2.next();
                late2.see(who, false);
            }
            assertNull(late2.of(who));
            assertEquals(false, late2.has(who));
        }
    }

    /** The model from every side, with a real screen. */
    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void model() throws Exception {
        Shots shots = new Shots("model");
        shots.finger.pause(900);
        shots.phone.mirror.layer(0);
        shots.finger.pause(200);
        assertNotNull(shots.phone.mirror.layer(0), "the screen is there");
        Turntable table = new Turntable();
        int wide = 700, high = 1000;
        float[][] views = {{-28, 12, 0, .8F}, {180, 0, 0, .8F}, {152, 14, 0, .8F}, {205, -8, 0, .8F}, {90, 0, 0, .8F}, {0, 0, 90, .5F}, {160, -58, 0, .8F}, {168, 10, 0, 2.6F}};
        Finish[] bodies = {Finish.TITANIUM, Finish.ORANGE, Finish.ORANGE, Finish.BLUE, Finish.TITANIUM, Finish.BLACK, Finish.SILVER, Finish.PINK};
        BufferedImage all = new BufferedImage(4 * wide, 2 * high, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = all.createGraphics();
        g.setColor(new java.awt.Color(0xE9E9EF));
        g.fillRect(0, 0, all.getWidth(), all.getHeight());
        long start = 0;
        for (int i = 0; i < views.length; i++) {
            float[] view = views[i];
            table.draw(2 * wide, 2 * high, view[0], view[1], view[2], view[3], new Wear(Handset.PRO_16, bodies[i], false), 0, i == 3, i == 1 ? null : shots.phone.mirror);
            if (i == 0) start = System.nanoTime();
            g.drawImage(Studio.read(table.picture()).getScaledInstance(wide, high, java.awt.Image.SCALE_AREA_AVERAGING), i % 4 * wide, i / 4 * high, null);
        }
        g.dispose();
        Studio.save(all, new File(System.getProperty("pictures"), "model.png"));
        System.out.println("LIVE sides " + Model.of(Handset.PRO_16).sides.size() + " small " + Model.of(Handset.PRO_16).sides.stream().filter(Model.Side::small).count());
        var sink = new net.minecraft.client.util.BufferAllocator(1 << 20);
        start = System.nanoTime();
        for (int i = 0; i < 200; i++) {
            var corners = new net.minecraft.client.render.BufferBuilder(sink, HeldPhone.large().getDrawMode(), HeldPhone.large().getVertexFormat());
            HeldPhone.draw(new org.joml.Matrix4f().translation(0, 0, -5), corners, 0, new Wear(Handset.PRO_16, Finish.NATURAL_TITANIUM, false), 0, false, true, true, true);
            corners.end().close();
        }
        System.out.printf("LIVE one phone: %.3f ms%n", (System.nanoTime() - start) / 1e6 / 200);
        table.close();
        // The player themself, seen from behind and from above, with the same screen in the hand.
        PictureTest.set(null, OPhone.class, "phone", shots.phone);
        var me = MinecraftClient.getInstance().player;
        shots.phone.open(App.JUKEBOX);
        shots.finger.pause(700);
        Lens lens = new Lens(new Scenery());
        for (int i = 0; i < 120; i++) {
            lens.film(me, false, 1000, 1000);
            Thread.sleep(8);
        }
        Method draw = Lens.class.getDeclaredMethod("draw", net.minecraft.client.world.ClientWorld.class, Vec3d.class, Vector3f.class, List.class, int.class, int.class, float.class);
        draw.setAccessible(true);
        BufferedImage two = new BufferedImage(2000, 1000, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 2; i++) {
            EntityRenderState state = MinecraftClient.getInstance().getEntityRenderDispatcher().getAndUpdateRenderState(me, 1);
            assertTrue(state.getData(Held.KEY).mine());
            state.displayName = null;
            state.shadowPieces.clear();
            double turn = Math.toRadians(me.getYaw() + (i == 0 ? 222 : 30)), far = i == 0 ? 1.5 : 1.9;
            Vec3d at = me.getEyePos().add(-Math.sin(turn) * far, i == 0 ? 0.55 : -0.1, Math.cos(turn) * far), to = me.getEyePos().add(0, -0.3, 0).subtract(at).normalize();
            draw.invoke(lens, shots.stage.world, at, new Vector3f((float) to.x, (float) to.y, (float) to.z), List.of(state), 1000, 1000, 1F);
            two.createGraphics().drawImage(Studio.read(lens.picture()), i * 1000, 0, null);
        }
        Studio.save(two, new File(System.getProperty("pictures"), "held-own.png"));
        PictureTest.set(null, OPhone.class, "phone", null);
        shots.phone.open(App.SETTINGS, "body");
        for (int i = 0; i < 3; i++) {
            shots.finger.pause(i == 0 ? 900 : 3500);
            shots.take("body " + i);
        }
        shots.close();
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void looks() throws Exception {
        Studio.open();
        String skin = System.getProperty("skin");
        Stage stage = new Stage(skin == null ? null : Path.of(skin), false);
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        Path temp = Files.createTempDirectory("ophone-held");
        Settings settings = new Settings(temp.resolve("ophone.json"));
        Phone phone = new Phone(settings, new Web(temp, settings, List.of()), new Photos(temp), Voice.NONE);
        PictureTest.set(null, OPhone.class, "phone", phone);
        var me = stage.visit("OddSense_", 12, 14, 200);
        me.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_SWORD));
        Lens lens = new Lens(new Scenery());
        for (int i = 0; i < 200; i++) {
            lens.film(me, false, 700, 700);
            Thread.sleep(16);
        }
        Method draw = Lens.class.getDeclaredMethod("draw", net.minecraft.client.world.ClientWorld.class, Vec3d.class, Vector3f.class, List.class, int.class, int.class, float.class);
        draw.setAccessible(true);
        Finish[] bodies = {Finish.TITANIUM, Finish.ORANGE, Finish.BLUE, Finish.BLACK, Finish.PINK, Finish.GREEN};
        BufferedImage all = new BufferedImage(3 * 700, 2 * 700, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = all.createGraphics();
        for (int i = 0; i < 6; i++) {
            phone.signals.told(me.getUuid(), new Signals.State(true, bodies[i].ordinal()));
            EntityRenderState state = MinecraftClient.getInstance().getEntityRenderDispatcher().getAndUpdateRenderState(me, 1);
            state.displayName = null;
            state.shadowPieces.clear();
            assertNotNull(state.getData(Held.KEY));
            var features = LivingEntityRenderer.class.getDeclaredField("features");
            features.setAccessible(true);
            assertTrue(((List<?>) features.get(MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(state))).stream().anyMatch(HeldPhone.class::isInstance), "whoever draws players also draws the phone");
            double turn = Math.toRadians(me.getYaw() + new int[]{0, 35, -40, 180, 140, 215}[i]), far = i == 1 ? 1.5 : 2.1;
            Vec3d at = me.getEyePos().add(-Math.sin(turn) * far, i < 3 ? 0.1 : 0.5, Math.cos(turn) * far), to = me.getEyePos().add(0, -0.45, 0).subtract(at).normalize();
            draw.invoke(lens, stage.world, at, new Vector3f((float) to.x, (float) to.y, (float) to.z), List.of(state), 700, 700, 1F);
            g.drawImage(Studio.read(lens.picture()), i % 3 * 700, i / 3 * 700, null);
        }
        g.dispose();
        Studio.save(all, new File(System.getProperty("pictures"), "held.png"));
        PictureTest.set(null, OPhone.class, "phone", null);
        phone.web.close();
        Stage.leave();
    }
}
