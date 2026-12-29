package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

/** The world rests while a film has the whole phone. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class SpareTest {
    private static final int WORLD = 0xFF3A7A2C, EMPTY = 0xFF000000;
    private boolean films = true;

    private static void fill(int color) {
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(MinecraftClient.getInstance().getFramebuffer().getColorAttachment(), color);
    }

    private static void size(int width, int height, int scale) throws Exception {
        Studio.show(width, height, scale, context -> {
        });
    }

    private static int middle() throws Exception {
        var picture = Studio.read(MinecraftClient.getInstance().getFramebuffer().getColorAttachment());
        return picture.getRGB(picture.getWidth() / 2, picture.getHeight() / 2) | 0xFF000000;
    }

    /** One picture of the game. @return whether the world was drawn for it */
    private static boolean frame(Spare spare, int color, int millis) throws Exception {
        fill(EMPTY);
        boolean skipped = spare.skip();
        if (!skipped) {
            fill(color);
            spare.drawn();
        }
        Thread.sleep(millis);
        return !skipped;
    }

    @Test
    void rests() throws Exception {
        Studio.open();
        size(320, 180, 2);
        Spare spare = new Spare(null) {
            @Override
            public boolean on() {
                return films;
            }

            @Override
            void tick() {
            }
        };
        int worlds = 0, frames = 0;
        long start = System.nanoTime();
        while (System.nanoTime() - start < 1_500_000_000L) {
            if (frame(spare, WORLD, 5)) worlds++;
            assertEquals(WORLD, middle(), "the world is always there");
            frames++;
        }
        System.out.println("LIVE spare: the world in " + worlds + " of " + frames + " pictures");
        assertTrue(worlds >= 3 && worlds <= 13, worlds + " of " + frames);
        // The window gets another size: the picture from before doesn't fit anymore.
        frame(spare, WORLD, 0);
        size(400, 200, 2);
        assertTrue(frame(spare, WORLD, 0));
        assertEquals(WORLD, middle());
        // Without a film, every picture has a new one.
        films = false;
        for (int i = 0; i < 5; i++) assertTrue(frame(spare, 0xFF102030 + i, 0));
        assertEquals(0xFF102034, middle());
        films = true;
        assertTrue(frame(spare, 0xFF405060, 0), "never an old one from the last film");
    }
}
