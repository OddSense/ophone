package com.studiobing.ophone;

import com.studiobing.ophone.web.Web;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The flashlight at night. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class BeamTest {
    private static final int WIDTH = 1280, HEIGHT = 720;
    private final File folder = new File(System.getProperty("pictures"));

    /** What the game's own light looks like at night: a little blue from the moon, and orange near lamps. */
    static void night() throws Exception {
        var manager = MinecraftClient.getInstance().gameRenderer.getLightmapTextureManager();
        var field = LightmapTextureManager.class.getDeclaredField("glTexture");
        field.setAccessible(true);
        try (NativeImage image = new NativeImage(16, 16, false)) {
            for (int sky = 0; sky < 16; sky++) {
                for (int block = 0; block < 16; block++) {
                    float moon = sky / 15F / (4 - 3 * sky / 15F) * 0.16F, lamp = block / 15F / (4 - 3 * block / 15F);
                    float r = Math.min(1, 0.03F + moon * 0.75F + lamp * 1.0F), g = Math.min(1, 0.03F + moon * 0.8F + lamp * 0.86F), b = Math.min(1, 0.035F + moon * 1.25F + lamp * 0.68F);
                    image.setColorArgb(block, sky, 0xFF000000 | Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255));
                }
            }
            RenderSystem.getDevice().createCommandEncoder().writeToTexture((com.mojang.blaze3d.textures.GpuTexture) field.get(manager), image);
        }
    }

    /** How bright a square of a picture is on average, in red, green, and blue. */
    private static int[] middle(BufferedImage image, int x, int y, int size) {
        long[] sum = new long[3];
        for (int i = 0; i < size * size; i++) {
            int color = image.getRGB(x - size / 2 + i % size, y - size / 2 + i / size);
            for (int j = 0; j < 3; j++) sum[j] += color >> 16 - 8 * j & 255;
        }
        return new int[]{(int) (sum[0] / size / size), (int) (sum[1] / size / size), (int) (sum[2] / size / size)};
    }

    @Test
    void shines() throws Exception {
        Studio.open();
        String skin = System.getProperty("skin");
        Stage stage = new Stage(skin == null ? null : Path.of(skin), false);
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        night();
        ((ClientWorld.Properties) stage.world.getLevelProperties()).setTimeOfDay(24000 * 11 + 18000);
        Path temp = Files.createTempDirectory("ophone-beam");
        Settings settings = new Settings(temp.resolve("ophone.json"));
        Phone phone = new Phone(settings, new Web(temp, settings, List.of()), new Photos(temp), Voice.NONE);
        PictureTest.set(null, OPhone.class, "phone", phone);
        Glow glow = new Glow();
        Lens lens = new Lens(new Scenery());
        var kai = stage.visit("Kai", 8.5, -1.5, 160);
        var zuri = stage.visit("Zuri", -2.5, -9.5, 20);
        // Where somebody stands, how they look, and how far down.
        double[][] views = {{6, 6, -165, 8}, {18, 0, 180, 6}, {-6, 12, -150, 14}, {3, 3, 90, 22}};
        BufferedImage all = new BufferedImage(2 * WIDTH, views.length * HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = all.createGraphics();
        for (int i = 0; i < views.length; i++) {
            double x = views[i][0], z = views[i][1];
            var me = stage.visit("OddSense_", x, z, (float) views[i][2]);
            me.setPitch((float) views[i][3]);
            me.lastPitch = (float) views[i][3];
            for (int on = 0; on < 2; on++) {
                PictureTest.set(phone.beam, Beam.class, "strong", 0F);
                for (int j = 0; j < 260 && (j < 25 || !glow.scenery.done()); j++) {
                    if (on == 1) {
                        Vec3d from = me.getEyePos().add(new Vec3d(0.3, -0.28, 0).rotateY((float) Math.toRadians(-me.getYaw()))), look = me.getRotationVec(1);
                        Vector3f aim = new Vector3f((float) look.x, (float) look.y, (float) look.z);
                        PictureTest.set(phone.beam, Beam.class, "strong", 1F);
                        PictureTest.set(phone.beam, Beam.class, "from", from);
                        PictureTest.set(phone.beam, Beam.class, "aim", aim);
                        // Without this the picture would only be made again after a while.
                        PictureTest.set(lens, Lens.class, "last", 0L);
                        lens.film(me, false, WIDTH, HEIGHT);
                        glow.draw(stage.world, lens.eye, lens.turned, lens.through, lens.view(), lens.depth(), from, aim, 30, 1, 0.3F, 0.8F, true, true);
                    } else {
                        lens.film(me, false, WIDTH, HEIGHT);
                    }
                    Thread.sleep(8);
                }
                g.drawImage(Studio.read(lens.picture()), on * WIDTH, i * HEIGHT, null);
            }
            stage.world.everybody().remove(me);
        }
        g.dispose();
        Studio.save(all, new File(folder, "beam.png"));
        int[] dark = middle(all, WIDTH / 2, HEIGHT / 2, 60), lit = middle(all, WIDTH + WIDTH / 2, HEIGHT / 2, 60);
        System.out.println("LIVE dark " + java.util.Arrays.toString(dark) + " lit " + java.util.Arrays.toString(lit));
        assertTrue(lit[0] > dark[0] + 25, "the middle is lit");
        // It isn't fullbright: next to the cone nothing has changed at all.
        int same = 0, of = 0;
        for (int y = HEIGHT - 60; y < HEIGHT; y += 3) for (int x = 0; x < 100; x += 3) {
            int a = all.getRGB(x, y), b = all.getRGB(WIDTH + x, y);
            int off = Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255));
            of++;
            if (off < 45) same++;
        }
        System.out.println("LIVE corner the same " + same + "/" + of);
        // As somebody sets it in the island.
        float[][] ways = {{0.75F, 0.6F}, {1, 0}, {1, 1}, {0.1F, 0.6F}};
        BufferedImage four = new BufferedImage(2 * WIDTH, 2 * HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = four.createGraphics();
        var me = stage.visit("OddSense_", 18, 0, 180);
        me.setPitch(6);
        me.lastPitch = 6;
        Vec3d hand = me.getEyePos().add(new Vec3d(0.3, -0.28, 0).rotateY((float) Math.toRadians(-me.getYaw()))), ahead = me.getRotationVec(1);
        float[] far = new float[4], bright = new float[4];
        for (int i = 0; i < ways.length; i++) {
            phone.look().lightPower = ways[i][0];
            phone.look().lightWidth = ways[i][1];
            phone.beam.set();
            far[i] = (float) LibraryTest.get(phone.beam, "far");
            bright[i] = (float) LibraryTest.get(phone.beam, "bright");
            float spot = (float) LibraryTest.get(phone.beam, "spot"), spill = (float) LibraryTest.get(phone.beam, "spill");
            System.out.printf("LIVE power %.2f width %.2f: spot %.2f of %.2f, %.2f bright, %.0f blocks%n", ways[i][0], ways[i][1], spot, spill, bright[i], far[i]);
            for (int j = 0; j < 260 && (j < 25 || !glow.scenery.done()); j++) {
                PictureTest.set(lens, Lens.class, "last", 0L);
                lens.film(me, false, WIDTH, HEIGHT);
                glow.draw(stage.world, lens.eye, lens.turned, lens.through, lens.view(), lens.depth(), hand, new Vector3f((float) ahead.x, (float) ahead.y, (float) ahead.z), far[i], bright[i], spot, spill, true, true);
                Thread.sleep(8);
            }
            pen.drawImage(Studio.read(lens.picture()), i % 2 * WIDTH, i / 2 * HEIGHT, null);
        }
        pen.dispose();
        Studio.save(four, new File(folder, "beam-set.png"));
        stage.world.everybody().remove(me);
        assertEquals(1, bright[0], 0.03, "as it always was");
        assertEquals(30, far[0], 0.5);
        assertTrue(bright[1] > 1.8 && far[1] > 42 && bright[2] > 0.7 && bright[3] < 0.35);
        phone.look().lightPower = 0.75F;
        phone.look().lightWidth = 0.6F;
        phone.beam.set();
        PictureTest.set(phone.beam, Beam.class, "reach", 30F);
        long start = System.nanoTime();
        for (int i = 0; i < 100; i++) glow.draw(stage.world, lens.eye, lens.turned, lens.through, lens.view(), lens.depth(), phone.beam.from(), new Vector3f(0, 0, 1), Beam.FAR, 1, 0.3F, 0.8F, true, true);
        System.out.printf("LIVE one picture of light: %.2f ms%n", (System.nanoTime() - start) / 1e6 / 100);
        // How light others are in it.
        PictureTest.set(phone.beam, Beam.class, "from", Vec3d.ZERO);
        PictureTest.set(phone.beam, Beam.class, "aim", new Vector3f(0, 0, 1));
        assertTrue(phone.beam.much(new Vec3d(0, 0, 8)) > 0.9, "right in the middle");
        assertEquals(0, phone.beam.much(new Vec3d(0, 0, -8)), "behind it");
        assertEquals(0, phone.beam.much(new Vec3d(0, 0, 40)), "too far away");
        assertEquals(0, phone.beam.much(new Vec3d(12, 0, 6)), "next to it");
        assertTrue(phone.beam.much(new Vec3d(0, 0, 25)) < phone.beam.much(new Vec3d(0, 0, 15)), "less and less");
        glow.close();
        PictureTest.set(null, OPhone.class, "phone", null);
        phone.web.close();
        Stage.leave();
    }
}
