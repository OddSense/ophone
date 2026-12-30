package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderTickCounter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.File;
import java.nio.file.Path;

/** What a phone's camera sees of the game's own world, drawn with the game's own parts. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class LensTest {
    private final File folder = new File(System.getProperty("pictures"));

    @Test
    void film() throws Exception {
        Studio.open();
        String skin = System.getProperty("skin");
        Stage stage = new Stage(skin == null ? null : Path.of(skin), false);
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        var kai = stage.visit("Kai", 6, -14, 150);
        var me = stage.visit("OddSense_", 12, 14, 200);
        Scenery scenery = new Scenery();
        Lens lens = new Lens(scenery), own = new Lens(scenery);
        for (int i = 0; i < 400 && (i < 40 || !scenery.done()); i++) {
            lens.film(kai, true, 720, 1560);
            own.film(me, true, 480, 640);
            Thread.sleep(32);
        }
        long start = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            Thread.sleep(32);
            lens.film(kai, true, 720, 1560);
        }
        System.out.printf("one picture: %.2f ms%n", (System.nanoTime() - start) / 1e6 / 20 - 32);
        Studio.save(Studio.read(lens.picture()), new File(folder, "lens-other.png"));
        Studio.save(Studio.read(own.picture()), new File(folder, "lens-own.png"));
        for (int i = 0; i < 60; i++) {
            own.film(me, false, 720, 1560);
            Thread.sleep(32);
        }
        Studio.save(Studio.read(own.picture()), new File(folder, "lens-back.png"));
        // As wide as the game shows a selfie on the whole window. The camera is as far away there.
        for (int i = 0; i < 60; i++) {
            own.film(me, true, 1600, 900, 0.65F / (float) Reach.WIDE);
            Thread.sleep(32);
        }
        Studio.save(Studio.read(own.picture()), new File(folder, "lens-selfie.png"));
        stage.world.everybody().remove(me);
        var noor = stage.visit("Noor", -24, 12, 80);
        noor.setPitch(25);
        noor.lastPitch = 25;
        var held = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_SWORD);
        noor.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, held);
        noor.equipStack(net.minecraft.entity.EquipmentSlot.CHEST, new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_CHESTPLATE));
        for (int i = 0; i < 90; i++) {
            own.film(noor, true, 720, 1560);
            Thread.sleep(32);
        }
        Studio.save(Studio.read(own.picture()), new File(folder, "lens-lake.png"));
        own.pretend(kai.getSkin(), "Kai", 720, 1560);
        Studio.save(Studio.read(own.picture()), new File(folder, "lens-far.png"));
        Stage.leave();
    }
}
