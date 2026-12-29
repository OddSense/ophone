package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What's new while the phone is away, at the top of the game's screen. The phone itself never comes out for it. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class BannerTest {
    private static final int W = 1920, H = 1080, SCALE = 3;
    private Phone phone;
    private BufferedImage empty;
    private double spent;
    private int frames;

    private BufferedImage draw() throws Exception {
        return Studio.draw(W / SCALE, H / SCALE, SCALE, 0xFF000000, context -> phone.draw(context, -1, -1));
    }

    private void wait(int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        while (System.nanoTime() < end) {
            long start = System.nanoTime();
            Studio.show(W / SCALE, H / SCALE, SCALE, context -> phone.draw(context, -1, -1));
            spent += (System.nanoTime() - start) / 1e6;
            frames++;
            Thread.sleep(8);
        }
    }

    /** From where to where something's different from the world alone, or null: left, top, right and bottom. */
    private int[] changed(BufferedImage image) {
        int[] all = {W, H, -1, -1};
        for (int y = 0; y < H; y += 2) for (int x = 0; x < W; x += 2) {
            int a = image.getRGB(x, y), b = empty.getRGB(x, y), far = 0;
            for (int shift = 0; shift < 24; shift += 8) far = Math.max(far, Math.abs((a >> shift & 255) - (b >> shift & 255)));
            if (far < 12) continue;
            all[0] = Math.min(all[0], x);
            all[1] = Math.min(all[1], y);
            all[2] = Math.max(all[2], x);
            all[3] = Math.max(all[3], y);
        }
        return all[2] < 0 ? null : all;
    }

    private int[] look(String name) throws Exception {
        BufferedImage image = draw();
        Studio.save(image, new File(System.getProperty("pictures"), "banner-" + name + ".png"));
        int[] at = changed(image);
        assertTrue(at != null, name + " can be seen");
        assertTrue(at[3] < H * 0.3, name + " is at the top, and nothing else: " + java.util.Arrays.toString(at));
        assertEquals(W / 2.0, (at[0] + at[2]) / 2.0, 12, name + " is in the middle");
        return at;
    }

    @Test
    void banners() throws Exception {
        Shots shots = new Shots("banner");
        phone = shots.phone;
        String behind = System.getProperty("behind");
        BufferedImage world = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        var g = world.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        if (behind != null) g.drawImage(javax.imageio.ImageIO.read(new File(behind)), 0, 0, W, H, null);
        g.dispose();
        GpuTexture texture = RenderSystem.getDevice().createTexture("world", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, W, H, 1, 1);
        try (NativeImage image = new NativeImage(W, H, false)) {
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) image.setColorArgb(x, H - 1 - y, world.getRGB(x, y) | 0xFF000000);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image);
        }
        Studio.behind = () -> RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(texture, MinecraftClient.getInstance().getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, W, H);
        shots.finger.set("where", Phone.Where.AWAY);
        shots.finger.set("close", 0F);
        wait(1200);
        empty = draw();
        spent = frames = 0;
        wait(300);
        double without = spent / frames;

        phone.notices.post(App.MESSAGES, "Noor", "Noor", "found a village with three blacksmiths, come quick before Kai gets there", () -> {
        });
        wait(60);
        draw();
        spent = frames = 0;
        wait(700);
        System.out.printf("BANNER %.2f ms a frame with one, %.2f without%n", spent / frames, without);
        int[] one = look("message");
        assertTrue(one[2] - one[0] > W * 0.18 && one[2] - one[0] < W * 0.3);
        wait(4800);
        assertEquals(null, changed(draw()), "it goes by itself");
        assertEquals(1, phone.notices.all().size(), "and it's still on the phone");

        // Somebody calls, and stops again.
        CallsTest.World others = new CallsTest.World();
        CallsTest.Side me = new CallsTest.Side(others, "Alex", phone.calls), kai = new CallsTest.Side(others, "Kai");
        kai.calls.call("Alex");
        others.ticks(10);
        assertEquals(Calls.State.RINGING, phone.calls.state());
        wait(900);
        int[] call = look("call");
        assertEquals(one[1], call[1], 4, "in the same place");
        assertEquals(Phone.Where.AWAY, phone.where());
        // Something new comes in under it.
        phone.notices.post(App.DISCORD, "Efe", "Efe", "did you see the new snapshot?", () -> {
        });
        wait(700);
        int[] both = look("call-and-message");
        assertTrue(both[3] > call[3] + 60);
        kai.calls.hangUp();
        others.ticks(5);
        wait(700);
        int[] left = changed(draw());
        assertEquals(one[1], left[1], 4, "it has moved up");
        phone.notices.clear();
        wait(400);
        assertEquals(null, changed(draw()));

        phone.clock.start(Clock.SECOND, "Smelting", 1, System.currentTimeMillis() - Clock.SECOND);
        phone.clock.tick(System.currentTimeMillis(), 0);
        assertTrue(phone.clock.rings());
        wait(700);
        look("timer");
        phone.clock.stop();
        wait(700);
        assertEquals(null, changed(draw()));

        // Talking with the phone away: only a small sign in the corner, as somebody can hear the player.
        kai.calls.call("Alex");
        others.ticks(10);
        phone.calls.accept();
        others.ticks(60);
        assertEquals(Calls.State.TALKING, phone.calls.state());
        wait(700);
        BufferedImage talks = draw();
        Studio.save(talks, new File(System.getProperty("pictures"), "banner-talking.png"));
        int[] sign = changed(talks);
        assertTrue(sign[1] > H * 0.85 && sign[2] < W * 0.25, "in the corner: " + java.util.Arrays.toString(sign));
        kai.calls.hangUp();
        others.ticks(60);
        wait(700);
        assertEquals(null, changed(draw()));

        // While the phone's out, it's on the phone.
        shots.finger.set("where", Phone.Where.HAND);
        wait(900);
        BufferedImage before = draw();
        phone.notices.post(App.MESSAGES, "Kai", "Kai", "on my way", () -> {
        });
        wait(700);
        BufferedImage after = draw();
        for (int x = W / 2 - 200; x < W / 2 + 200; x += 5) for (int y = 0; y < H / 5; y += 5) assertEquals(before.getRGB(x, y), after.getRGB(x, y));
        assertNotEquals(0, phone.notices.all().size());
        Studio.behind = null;
        texture.close();
        shots.close();
    }
}
