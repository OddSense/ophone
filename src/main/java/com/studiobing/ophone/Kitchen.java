package com.studiobing.ophone;

import com.studiobing.ophone.mixin.AbstractFurnaceScreenHandlerAccessor;
import net.minecraft.block.AbstractFurnaceBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.BrewingStandBlock;
import net.minecraft.block.HopperBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.display.FurnaceRecipeDisplay;
import net.minecraft.recipe.display.SlotDisplayContexts;
import net.minecraft.screen.AbstractFurnaceScreenHandler;
import net.minecraft.screen.BrewingStandScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.util.math.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the player has put into a furnace or a brewing stand. The game only tells what's in one while it's open, so the phone looks at it then, and
 * goes on counting by itself once it's closed. The fire that everybody can see tells whether it's still right.
 */
final class Kitchen {
    /** One of them, at its place. It's an {@link Oven} or a {@link Still}. */
    private static final class Pot {
        final String world;
        final BlockPos at;
        final Block block;
        @Nullable Oven oven;
        @Nullable Still still;
        /** What goes in, and what comes out of it, or nothing if nobody knows. */
        ItemStack in = ItemStack.EMPTY, makes = ItemStack.EMPTY;
        /** When it was last right, in the game's own ticks. */
        long counted;
        /** For how long its fire hasn't been what it should be. */
        int doubt;
        /** What was in it before, so that only what's new counts where a hopper takes all of it away. */
        boolean drains;
        Oven.@Nullable End end;
        int ended;

        Pot(String world, BlockPos at, Block block) {
            this.world = world;
            this.at = at;
            this.block = block;
        }

        String name() {
            return block.getName().getString();
        }
    }

    private record Place(String world, BlockPos at) {
    }

    /** The click that opens one comes a moment before its screen. */
    private static final int OPENS = 100, SHOWN = 3, DOUBTS = 30, WAITS = 12, TOGETHER = 40;
    private final Goings goings;
    private final Map<Place, Pot> pots = new HashMap<>();
    private @Nullable BlockPos touched;
    private int since;
    /** The one that's open right now, and for how long. */
    private @Nullable ScreenHandler open;
    private @Nullable Pot looks;
    private int ticks;
    private final Map<Item, ItemStack> known = new HashMap<>();
    /** What got ready a moment ago, as several often do at once. */
    private final List<Pot> ready = new ArrayList<>();
    private int waited;

    Kitchen(Goings goings) {
        this.goings = goings;
    }

    void leave() {
        pots.clear();
        ready.clear();
        known.clear();
        touched = null;
        open = null;
        looks = null;
    }

    void touched(BlockPos pos) {
        touched = pos.toImmutable();
        since = 0;
    }

    void tick(MinecraftClient client) {
        ClientWorld world = client.world;
        String name = Atlas.name(world);
        since++;
        look(client, world, name);
        long now = world.getTime();
        for (Pot pot : List.copyOf(pots.values())) if (pot != looks) go(pot, world, name, client.player.getBlockPos(), now);
        if (!ready.isEmpty() && ++waited >= TOGETHER) tell();
        show(world);
    }

    // ---------------------------------------------------------------- looking into it

    private void look(MinecraftClient client, ClientWorld world, String name) {
        ScreenHandler now = client.player.currentScreenHandler;
        if (!(now instanceof AbstractFurnaceScreenHandler) && !(now instanceof BrewingStandScreenHandler)) now = null;
        if (now != open) {
            // It was closed. Whatever doesn't do anything then is nothing to wait for.
            if (looks != null && !works(looks, world)) pots.values().remove(looks);
            looks = null;
            open = now;
            ticks = 0;
            if (now != null && touched != null && since < OPENS) {
                BlockState there = world.getBlockState(touched);
                boolean furnace = now instanceof AbstractFurnaceScreenHandler;
                if (furnace ? there.getBlock() instanceof AbstractFurnaceBlock : there.getBlock() instanceof BrewingStandBlock) {
                    looks = pots.computeIfAbsent(new Place(name, touched), place -> new Pot(name, place.at, there.getBlock()));
                    ready.remove(looks);
                }
            }
        }
        // What's in it comes a moment after the screen.
        if (looks == null || ++ticks < SHOWN) return;
        looks.counted = world.getTime();
        looks.doubt = looks.ended = 0;
        looks.end = null;
        looks.drains = world.getBlockState(looks.at.down()).getBlock() instanceof HopperBlock;
        if (now instanceof AbstractFurnaceScreenHandler furnace) read(client.player, world, looks, furnace);
        else if (now instanceof BrewingStandScreenHandler stand) read(looks, stand);
    }

    private void read(ClientPlayerEntity player, ClientWorld world, Pot pot, AbstractFurnaceScreenHandler from) {
        var numbers = ((AbstractFurnaceScreenHandlerAccessor) from).ophone$numbers();
        ItemStack in = from.getSlot(0).getStack(), fuel = from.getSlot(1).getStack(), out = from.getSlot(2).getStack();
        Oven oven = pot.oven = new Oven();
        oven.in = in.getCount();
        oven.fuel = fuel.getCount();
        oven.out = out.getCount();
        oven.burn = numbers.get(0);
        oven.spent = numbers.get(2);
        oven.total = numbers.get(3) > 0 ? numbers.get(3) : pot.block == Blocks.FURNACE ? 200 : 100;
        // A blast furnace and a smoker are twice as fast, and so is their fire.
        oven.lasts = fuel.isEmpty() ? 0 : world.getFuelRegistry().getFuelTicks(fuel) / (pot.block == Blocks.FURNACE ? 1 : 2);
        pot.in = in.copy();
        pot.makes = in.isEmpty() ? out.copy() : makes(player, world, in, out);
        if (pot.makes.isEmpty()) return;
        oven.each = Math.max(1, pot.makes.getCount());
        oven.most = pot.makes.getMaxCount();
        // Something else is still in there, so nothing more fits.
        if (!out.isEmpty() && !ItemStack.areItemsEqual(out, pot.makes)) oven.most = 0;
        if (pot.drains) oven.out = 0;
    }

    /** What comes out, by the recipes that the player knows. The game keeps all others for itself. */
    private ItemStack makes(ClientPlayerEntity player, ClientWorld world, ItemStack in, ItemStack out) {
        ItemStack known = this.known.get(in.getItem());
        if (known != null) return known;
        var how = SlotDisplayContexts.createParameters(world);
        if (player.getRecipeBook() != null) for (var some : player.getRecipeBook().getOrderedResults()) for (var one : some.getAllRecipes()) {
            if (!(one.display() instanceof FurnaceRecipeDisplay recipe) || recipe.ingredient().getStacks(how).stream().noneMatch(stack -> stack.isOf(in.getItem()))) continue;
            known = recipe.result().getFirst(how);
            this.known.put(in.getItem(), known);
            return known;
        }
        return out.copyWithCount(1);
    }

    private static void read(Pot pot, BrewingStandScreenHandler from) {
        Still still = pot.still = new Still();
        for (int i = 0; i < 3; i++) still.bottles[i] = from.getSlot(i).getStack().copy();
        still.with = from.getSlot(3).getStack().copy();
        still.powder = from.getSlot(4).getStack().getCount();
        still.fuel = from.getFuel();
        still.time = from.getBrewTime();
    }

    // ---------------------------------------------------------------- counting

    private static boolean works(Pot pot, ClientWorld world) {
        return pot.oven != null ? pot.oven.end() == null : pot.still != null && pot.still.works(world.getBrewingRecipeRegistry());
    }

    private void go(Pot pot, ClientWorld world, String name, BlockPos me, long now) {
        long passed = now - pot.counted;
        // The game's clock also goes back a little at times, when a server was slower than it.
        if (passed <= 0) return;
        pot.counted = now;
        if (pot.end != null && pot.oven == null || !pot.world.equals(name) || !Goings.runs(world, me, pot.at)) return;
        BlockState there = world.getBlockState(pot.at);
        if (!there.isOf(pot.block)) {
            pots.values().remove(pot);
            return;
        }
        if (pot.still != null) {
            var book = world.getBrewingRecipeRegistry();
            boolean done = false;
            for (long i = 0; i < Math.min(passed, 100_000); i++) done |= pot.still.step(book);
            if (!pot.still.works(book)) {
                pots.values().remove(pot);
                pot.makes = pot.still.makes(book);
                if (done) ready(pot);
            }
            return;
        }
        for (long i = 0; i < Math.min(passed, 100_000) && pot.end == null; i++) {
            pot.oven.step();
            pot.end = pot.oven.end();
        }
        boolean lit = there.get(AbstractFurnaceBlock.LIT);
        if (pot.end == null) {
            // Somebody has taken something out of it, and nobody knows what's in there now.
            pot.doubt = lit ? 0 : pot.doubt + 1;
            if (pot.doubt > DOUBTS) pots.values().remove(pot);
            return;
        }
        // It takes a moment until the fire that's out can be seen.
        if (++pot.ended < WAITS) return;
        pots.values().remove(pot);
        // A hopper has brought more fuel, so it goes on without the phone knowing for how long.
        if (pot.end != Oven.End.EMPTY || !lit) ready(pot);
    }

    private void ready(Pot pot) {
        if (ready.isEmpty()) waited = 0;
        ready.add(pot);
    }

    // ---------------------------------------------------------------- telling

    /** One line for everything of the same kind that got ready at once. */
    private void tell() {
        while (!ready.isEmpty()) {
            Pot first = ready.removeFirst();
            List<Pot> same = new ArrayList<>(List.of(first));
            ready.removeIf(one -> one.end == first.end && one.block == first.block && ItemStack.areItemsAndComponentsEqual(one.makes, first.makes) && same.add(one));
            int count = 0, left = 0;
            for (Pot one : same) {
                count += one.oven != null ? one.oven.out : one.still.count();
                left += one.oven != null ? one.oven.in : 0;
            }
            Goings.Kind kind = first.oven != null ? Goings.Kind.OVEN : Goings.Kind.BREWING;
            String what = title(first), where = same.size() > 1 ? Canvas.say("goings.several", same.size(), first.name()) : first.name(), title = what, text = Canvas.say("goings.ready", count);
            if (first.end == Oven.End.EMPTY) {
                title = where;
                text = Canvas.say("goings.empty", left, what);
            } else if (first.end == Oven.End.FULL) {
                title = where;
                text = Canvas.say("goings.full", left, what);
            } else if (same.size() > 1) text = Canvas.say("goings.ready_in", count, where);
            goings.post(kind, first.at.toShortString(), title, text, goings.show(first.name(), first.world, first.at));
        }
    }

    private static String title(Pot pot) {
        ItemStack made = pot.makes.isEmpty() ? pot.in : pot.makes;
        return made.getName().getString();
    }

    /** Its picture already says that it's a potion, and there isn't much room next to it. */
    private static String brief(String name) {
        return name.replaceFirst("^.*Potion of (?:the )?", "");
    }

    // ---------------------------------------------------------------- showing

    private void show(ClientWorld world) {
        List<Pot> ovens = new ArrayList<>(), stills = new ArrayList<>();
        var book = world.getBrewingRecipeRegistry();
        for (Pot pot : pots.values()) {
            if (pot.end != null || !works(pot, world)) continue;
            if (pot.oven != null) ovens.add(pot);
            else stills.add(pot);
        }
        show(Goings.Kind.OVEN, ovens, book);
        show(Goings.Kind.BREWING, stills, book);
    }

    private static int left(Pot pot) {
        return pot.oven != null ? pot.oven.left() : pot.still.time > 0 ? pot.still.time : Still.TAKES;
    }

    /** What's ready first comes first, and more than three are only a number. */
    private void show(Goings.Kind kind, List<Pot> all, net.minecraft.recipe.BrewingRecipeRegistry book) {
        all.sort(java.util.Comparator.comparingInt(Kitchen::left).thenComparing(pot -> pot.at));
        List<Going.Row> rows = new ArrayList<>();
        int most = all.size() > 3 ? 2 : 3;
        for (Pot pot : all.subList(0, Math.min(most, all.size()))) {
            if (pot.still != null) pot.makes = pot.still.makes(book);
            ItemStack shows = pot.makes.isEmpty() ? pot.in : pot.makes;
            String text = pot.still != null ? Canvas.say(pot.still.count() == 1 ? "goings.bottle" : "goings.bottles", pot.still.count())
                : pot.oven.lacks() ? Canvas.say("goings.lacks") : Canvas.say(pot.oven.out > 0 ? "goings.left_ready" : "goings.left", pot.oven.in, pot.oven.out);
            rows.add(new Going.Row(kind.mark, kind.color, shows.copyWithCount(1), null, brief(title(pot)), text, Clock.left(left(pot) * 50L), "", pot.oven != null ? pot.oven.part() : pot.still.part()));
        }
        if (all.size() > 3) rows.add(new Going.Row(kind.mark, kind.color, Canvas.say("goings.more", all.size() - 2), "", Clock.left(left(all.getLast()) * 50L), -1));
        Going live = goings.of(kind);
        live.rows = List.copyOf(rows);
        Pot first = all.isEmpty() ? null : all.getFirst();
        live.tap = first == null ? null : goings.show(first.name(), first.world, first.at);
    }
}
