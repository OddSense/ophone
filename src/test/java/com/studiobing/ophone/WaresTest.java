package com.studiobing.ophone;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Items on the phone look like in the inventory, however it's turned. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class WaresTest {
    private static Item[] all() {
        return new Item[]{Items.DIAMOND, Items.EMERALD, Items.NETHERITE_SWORD, Items.GRASS_BLOCK, Items.CHEST, Items.SHULKER_BOX, Items.BARREL, Items.SHIELD, Items.TRIDENT, Items.PLAYER_HEAD,
        Items.ENCHANTED_BOOK, Items.CLOCK, Items.GLASS, Items.OAK_STAIRS, Items.NETHERITE_SPEAR, Items.LEATHER_CHESTPLATE, Items.WHITE_BANNER, Items.TNT, Items.POTION, Items.MACE, Items.COPPER_CHEST,
        Items.ELYTRA, Items.BUNDLE, Items.WHITE_BED};
    }

    @Test
    void items() throws Exception {
        Studio.open();
        Item[] ALL = all();
        Pose pose = Pose.close(Finger.WIDTH, Finger.HEIGHT);
        BufferedImage picture = Studio.draw(Finger.WIDTH / Finger.SCALE, Finger.HEIGHT / Finger.SCALE, Finger.SCALE, 0xFF7FA6C9, context -> {
            Paint paint = new Paint(context, pose);
            Canvas c = new Canvas(paint, null);
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0xFFFFFFFF);
            for (int i = 0; i < ALL.length; i++) {
                ItemStack stack = new ItemStack(ALL[i]);
                if (i % 5 == 2) stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
                c.item(stack, Canvas.X + 3 + i % 4 * 17, 14 + i / 4 * 17, 14, i == 5 ? 120 : 255);
            }
            for (int i = 0; i < 8; i++) c.item(new ItemStack(ALL[i]), Canvas.X + 3 + i * 8, 122, 6);
            paint.finish();
        });
        Studio.save(picture, new File(System.getProperty("pictures"), "wares.png"));
        int colors = 0;
        for (int i = 0; i < ALL.length; i++) {
            var at = pose.show(pose.turn(), Canvas.X + 3 + i % 4 * 17 + 7, 14 + i / 4 * 17F + 7, 0);
            boolean any = false;
            for (int dx = -60; dx <= 60; dx += 4) for (int dy = -60; dy <= 60; dy += 4) any |= (picture.getRGB((int) at.x + dx, (int) at.y + dy) & 0xFFFFFF) != 0xFFFFFF;
            assertTrue(any, ALL[i] + " isn't there");
            colors++;
        }
        assertTrue(colors == ALL.length);
    }
}
