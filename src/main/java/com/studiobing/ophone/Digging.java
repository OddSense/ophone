package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** How long a block takes to mine. It's what the game works out by itself while somebody's mining, for any block and any tool. */
final class Digging {
    /** What it's never mined with, and what it's gone with right away. */
    static final int NEVER = -1, NOW = 0;
    private static final float[] TIRED = {1, 0.3F, 0.09F, 0.0027F, 0.00081F};
    /** One of each kind, as they only differ in how fast they are. */
    static final List<Item> KINDS = List.of(Items.DIAMOND_PICKAXE, Items.DIAMOND_AXE, Items.DIAMOND_SHOVEL, Items.DIAMOND_HOE, Items.SHEARS, Items.DIAMOND_SWORD);

    private Digging() {
    }

    /**
     * How many ticks it takes for somebody who stands on the ground.
     *
     * @param hard  how hard the block is
     * @param quick the level of Efficiency on the tool
     */
    static int ticks(BlockState block, float hard, ItemStack tool, int quick, int haste, int tired) {
        if (hard < 0) return NEVER;
        if (hard == 0) return NOW;
        float speed = tool.getMiningSpeedMultiplier(block);
        if (speed > 1 && quick > 0) speed += quick * quick + 1;
        speed *= 1 + haste * 0.2F;
        speed *= TIRED[Math.clamp(tired, 0, TIRED.length - 1)];
        float part = speed / hard / (drops(block, tool) ? 30 : 100);
        return part >= 1 ? NOW : (int) Math.ceil(1 / part);
    }

    /** Whether anything's left of it. */
    static boolean drops(BlockState block, ItemStack tool) {
        return !block.isToolRequired() || tool.isSuitableFor(block);
    }

    /** What's the fastest for it, or null if it doesn't matter. */
    static @Nullable Item best(BlockState block) {
        Item best = null;
        float most = 1;
        for (Item one : KINDS) {
            ItemStack tool = one.getDefaultStack();
            float now = tool.getMiningSpeedMultiplier(block) * (block.isToolRequired() && tool.isSuitableFor(block) ? 100 : 1);
            if (now <= most) continue;
            most = now;
            best = one;
        }
        return best;
    }

    /** The least of what's left of something that needs a tool: 0 for wood and gold, 1 for stone and copper, 2 for iron, and 3 for diamond. */
    static int least(BlockState block) {
        return block.isIn(BlockTags.NEEDS_DIAMOND_TOOL) ? 3 : block.isIn(BlockTags.NEEDS_IRON_TOOL) ? 2 : block.isIn(BlockTags.NEEDS_STONE_TOOL) ? 1 : 0;
    }
}
