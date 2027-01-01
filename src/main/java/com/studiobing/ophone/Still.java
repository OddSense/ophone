package com.studiobing.ophone;

import net.minecraft.item.ItemStack;
import net.minecraft.recipe.BrewingRecipeRegistry;

/** What goes on in a brewing stand while nobody looks into it, in the same order as in the game, like {@link Oven}. */
final class Still {
    static final int TAKES = 400, USES = 20;
    final ItemStack[] bottles = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
    ItemStack with = ItemStack.EMPTY;
    int powder, fuel, time;

    boolean can(BrewingRecipeRegistry book) {
        if (with.isEmpty() || !book.isValidIngredient(with)) return false;
        for (ItemStack bottle : bottles) if (!bottle.isEmpty() && book.hasRecipe(bottle, with)) return true;
        return false;
    }

    /** Whether something's brewing, or is about to. */
    boolean works(BrewingRecipeRegistry book) {
        return can(book) && (time > 0 || fuel > 0 || powder > 0);
    }

    /** What one of the bottles will be, or is if nothing changes about it. */
    ItemStack makes(BrewingRecipeRegistry book) {
        for (ItemStack bottle : bottles) if (!bottle.isEmpty() && book.hasRecipe(bottle, with)) return book.craft(with, bottle);
        return bottle();
    }

    private ItemStack bottle() {
        for (ItemStack bottle : bottles) if (!bottle.isEmpty()) return bottle;
        return ItemStack.EMPTY;
    }

    int count() {
        int count = 0;
        for (ItemStack bottle : bottles) if (!bottle.isEmpty()) count++;
        return count;
    }

    /** @return whether something got ready */
    boolean step(BrewingRecipeRegistry book) {
        if (fuel <= 0 && powder > 0) {
            fuel = USES;
            powder--;
        }
        boolean can = can(book);
        if (time > 0) {
            time--;
            if (!can) time = 0;
            if (time > 0 || !can) return false;
            for (int i = 0; i < 3; i++) if (!bottles[i].isEmpty()) bottles[i] = book.craft(with, bottles[i]);
            // The bottle of the last dragon breath should stay in there, but the game forgets about it.
            with = with.copyWithCount(with.getCount() - 1);
            return true;
        }
        if (can && fuel > 0) {
            fuel--;
            time = TAKES;
        }
        return false;
    }

    float part() {
        return time == 0 ? 0 : 1 - (float) time / TAKES;
    }
}
