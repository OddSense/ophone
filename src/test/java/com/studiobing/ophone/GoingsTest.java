package com.studiobing.ophone;

import net.minecraft.block.AbstractFurnaceBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.block.entity.BrewingStandBlockEntity;
import net.minecraft.block.entity.FurnaceBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.recipebook.ClientRecipeManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.item.FuelRegistry;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.potion.Potions;
import net.minecraft.recipe.BrewingRecipeRegistry;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.ServerRecipeManager;
import net.minecraft.recipe.SmeltingRecipe;
import net.minecraft.recipe.book.CookingRecipeCategory;
import net.minecraft.recipe.display.CuttingRecipeDisplay;
import net.minecraft.recipe.input.SingleStackRecipeInput;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.AbstractFurnaceScreenHandler;
import net.minecraft.screen.BlastFurnaceScreenHandler;
import net.minecraft.screen.BrewingStandScreenHandler;
import net.minecraft.screen.FurnaceScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What goes on in the game: whether the phone counts like it, and says so once. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class GoingsTest {
    // ---------------------------------------------------------------- the same as in the game

    /** A server has chunks, but none of them is there. */
    static final class None extends ServerChunkManager {
        private None() {
            super(null, null, null, null, null, null, 0, 0, false, null, null);
        }

        @Override
        public boolean isChunkLoaded(int x, int z) {
            return false;
        }
    }

    private static Object get(Class<?> owner, Object of, String name) throws Exception {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }

    private static TestWorld world() throws Exception {
        TestWorld world = TestWorld.create(1);
        TestWorld.putAny(ServerWorld.class, world, "chunkManager", TestWorld.make(None.class));
        TestWorld.putAny(MinecraftServer.class, world.getServer(), "fuelRegistry", FuelRegistry.createDefault(TestWorld.registries, FeatureFlags.VANILLA_FEATURES));
        TestWorld.putAny(MinecraftServer.class, world.getServer(), "brewingRecipeRegistry", BrewingRecipeRegistry.create(FeatureFlags.VANILLA_FEATURES));
        return world;
    }

    /** The game's own furnace does the same with the same things in it, tick for tick. */
    @Test
    void furnace() throws Exception {
        Studio.open();
        TestWorld world = world();
        BlockPos pos = new BlockPos(0, 10, 0);
        Random random = new Random(7);
        Item[] fuels = {Items.COAL, Items.STICK, Items.OAK_PLANKS, Items.LAVA_BUCKET, Items.BAMBOO, Items.COAL_BLOCK};
        for (int round = 0; round < 60; round++) {
            BlockState state = Blocks.FURNACE.getDefaultState();
            world.set(0, 10, 0, state);
            FurnaceBlockEntity real = new FurnaceBlockEntity(pos, state);
            var recipe = new SmeltingRecipe("", CookingRecipeCategory.MISC, Ingredient.ofItem(Items.RAW_IRON), new ItemStack(Items.IRON_INGOT), 0.7F, 200);
            ServerRecipeManager.MatchGetter<SingleStackRecipeInput, SmeltingRecipe> match = (input, in) -> Optional.of(new RecipeEntry<>(null, recipe));
            TestWorld.putAny(AbstractFurnaceBlockEntity.class, real, "matchGetter", match);
            @SuppressWarnings("unchecked") var has = (DefaultedList<ItemStack>) get(AbstractFurnaceBlockEntity.class, real, "inventory");
            Item fuel = fuels[random.nextInt(fuels.length)];
            int in = random.nextInt(1, 20), out = random.nextInt(4) == 0 ? 60 : random.nextInt(5), pieces = fuel == Items.LAVA_BUCKET ? 1 : random.nextInt(6);
            int burn = random.nextBoolean() ? 0 : random.nextInt(1, 300), spent = burn == 0 ? 0 : random.nextInt(200);
            has.set(0, new ItemStack(Items.RAW_IRON, in));
            has.set(1, pieces == 0 ? ItemStack.EMPTY : new ItemStack(fuel, pieces));
            has.set(2, out == 0 ? ItemStack.EMPTY : new ItemStack(Items.IRON_INGOT, out));
            TestWorld.putInt(AbstractFurnaceBlockEntity.class, real, "litTimeRemaining", burn);
            TestWorld.putInt(AbstractFurnaceBlockEntity.class, real, "cookingTimeSpent", spent);
            TestWorld.putInt(AbstractFurnaceBlockEntity.class, real, "cookingTotalTime", 200);
            Oven oven = new Oven();
            oven.in = in;
            oven.out = out;
            oven.fuel = pieces;
            oven.burn = burn;
            oven.spent = spent;
            oven.lasts = pieces == 0 ? 0 : world.getFuelRegistry().getFuelTicks(has.get(1));
            int says = oven.left(), ends = -1;
            boolean lacks = oven.lacks();
            for (int tick = 1; tick < 6000; tick++) {
                AbstractFurnaceBlockEntity.tick(world, pos, world.getBlockState(pos), real);
                boolean before = oven.end() == null;
                oven.step();
                String at = "round " + round + ", tick " + tick;
                assertEquals(has.get(0).getCount(), oven.in, at);
                assertEquals(has.get(2).getCount(), oven.out, at);
                assertEquals((int) get(AbstractFurnaceBlockEntity.class, real, "litTimeRemaining"), oven.burn, at);
                assertEquals((int) get(AbstractFurnaceBlockEntity.class, real, "cookingTimeSpent"), oven.spent, at);
                assertEquals(has.get(1).isOf(fuel) ? has.get(1).getCount() : 0, oven.fuel, at);
                if (before && oven.end() != null) ends = tick;
            }
            if (ends > 0) assertEquals(says, ends, "round " + round + " said when it would be over");
            assertTrue(ends > 0 || says == 0 || says >= 6000, "round " + round + ": " + says);
            if (ends > 0) assertEquals(lacks, oven.end() == Oven.End.EMPTY, "round " + round);
        }
    }

    @Test
    void stand() throws Exception {
        Studio.open();
        TestWorld world = world();
        BlockPos pos = new BlockPos(0, 10, 0);
        BlockState state = Blocks.BREWING_STAND.getDefaultState();
        world.set(0, 10, 0, state);
        Random random = new Random(9);
        Item[] with = {Items.NETHER_WART, Items.SUGAR, Items.REDSTONE, Items.GUNPOWDER, Items.DRAGON_BREATH, Items.BLAZE_POWDER, Items.DIRT};
        for (int round = 0; round < 60; round++) {
            BrewingStandBlockEntity real = new BrewingStandBlockEntity(pos, state);
            @SuppressWarnings("unchecked") var has = (DefaultedList<ItemStack>) get(BrewingStandBlockEntity.class, real, "inventory");
            Still still = new Still();
            for (int i = 0; i < 3; i++) if (random.nextInt(4) > 0) has.set(i, PotionContentsComponent.createStack(random.nextInt(5) == 0 ? Items.SPLASH_POTION : Items.POTION, random.nextBoolean() ? Potions.WATER : random.nextBoolean() ? Potions.AWKWARD : Potions.SWIFTNESS));
            Item in = with[random.nextInt(with.length)];
            // The empty bottles of several dragon breaths fall out into the world, and this one has nowhere to put them.
            has.set(3, new ItemStack(in, in == Items.DRAGON_BREATH ? 1 : random.nextInt(1, 4)));
            int powder = random.nextInt(3), fuel = random.nextInt(3);
            if (powder > 0) has.set(4, new ItemStack(Items.BLAZE_POWDER, powder));
            TestWorld.putInt(BrewingStandBlockEntity.class, real, "fuel", fuel);
            for (int i = 0; i < 3; i++) still.bottles[i] = has.get(i).copy();
            still.with = has.get(3).copy();
            still.powder = powder;
            still.fuel = fuel;
            for (int tick = 1; tick < 1500; tick++) {
                BrewingStandBlockEntity.tick(world, pos, state, real);
                still.step(world.getBrewingRecipeRegistry());
                String at = "round " + round + ", tick " + tick;
                assertEquals((int) get(BrewingStandBlockEntity.class, real, "brewTime"), still.time, at);
                assertEquals((int) get(BrewingStandBlockEntity.class, real, "fuel"), still.fuel, at);
                if (tick % 50 != 0) continue;
                for (int i = 0; i < 3; i++) assertTrue(ItemStack.areEqual(has.get(i), still.bottles[i]), at);
                assertTrue(ItemStack.areEqual(has.get(3), still.with), at);
            }
        }
    }

    // ---------------------------------------------------------------- on the phone

    /** Everything that whoever cooks asks the server about. */
    private static Shots shots(String name) throws Exception {
        Shots shots = new Shots(name);
        ShazamTest.whole(shots.stage);
        var server = shots.stage.server;
        TestWorld.putAny(ClientPlayNetworkHandler.class, server, "fuelRegistry", FuelRegistry.createDefault(TestWorld.registries, FeatureFlags.VANILLA_FEATURES));
        TestWorld.putAny(ClientPlayNetworkHandler.class, server, "brewingRecipeRegistry", BrewingRecipeRegistry.create(FeatureFlags.VANILLA_FEATURES));
        TestWorld.putAny(ClientPlayNetworkHandler.class, server, "recipeManager", new ClientRecipeManager(Map.of(), new CuttingRecipeDisplay.Grouping<>(List.of())));
        TestWorld.putInt(ClientWorld.class, shots.stage.world, "simulationDistance", 8);
        screen(shots, null);
        return shots;
    }

    private static void screen(Shots shots, ScreenHandler now) throws Exception {
        TestWorld.putAny(PlayerEntity.class, shots.stage.player, "currentScreenHandler", now);
    }

    static void put(Stage stage, BlockPos pos, BlockState state) {
        var chunk = stage.world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        chunk.getSection(chunk.getSectionIndex(pos.getY())).setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, state, false);
    }

    /** Some of the game's ticks, in which the phone looks at all of it. */
    private static void pass(Shots shots, int ticks) {
        var properties = shots.stage.world.getLevelProperties();
        for (int i = 0; i < ticks; i++) {
            properties.setTime(properties.getTime() + 1);
            shots.phone.goings.tick(MinecraftClient.getInstance());
        }
    }

    private static String news(Shots shots) {
        StringBuilder all = new StringBuilder();
        for (var one : shots.phone.notices.all()) all.append(one.app()).append(": ").append(one.title()).append(", ").append(one.text()).append('\n');
        shots.phone.notices.clear();
        return all.toString().trim();
    }

    private static Going.Row row(Shots shots, Goings.Kind kind) {
        Going live = shots.phone.goings.of(kind);
        return live.on() ? live.rows.getFirst() : null;
    }

    /** Opens one like the player does, with something in it. */
    private static AbstractFurnaceScreenHandler open(Shots shots, BlockPos at, boolean blast, ItemStack in, ItemStack fuel, ItemStack out, int burn, int spent) throws Exception {
        var inventory = shots.stage.player.getInventory();
        AbstractFurnaceScreenHandler screen = blast ? new BlastFurnaceScreenHandler(1, inventory) : new FurnaceScreenHandler(1, inventory);
        screen.getSlot(0).setStackNoCallbacks(in);
        screen.getSlot(1).setStackNoCallbacks(fuel);
        screen.getSlot(2).setStackNoCallbacks(out);
        screen.setProperty(0, burn);
        screen.setProperty(1, 1600);
        screen.setProperty(2, spent);
        screen.setProperty(3, blast ? 100 : 200);
        put(shots.stage, at, (blast ? Blocks.BLAST_FURNACE : Blocks.FURNACE).getDefaultState().with(AbstractFurnaceBlock.LIT, burn > 0));
        shots.phone.goings.touched(at);
        screen(shots, screen);
        pass(shots, 5);
        return screen;
    }

    @Test
    void kitchen() throws Exception {
        Shots shots = shots("kitchen");
        BlockPos me = shots.stage.player.getBlockPos(), one = me.add(2, 0, 0), two = me.add(3, 0, 0), three = me.add(4, 0, 0);
        assertNull(row(shots, Goings.Kind.OVEN));
        // Eight pieces with one coal that has just started, and two that are ready.
        open(shots, one, false, new ItemStack(Items.RAW_IRON, 7), ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT, 2), 1401, 0);
        var row = row(shots, Goings.Kind.OVEN);
        assertEquals("Iron Ingot, 7 left, 2 ready, 1:10", row.title() + ", " + row.text() + ", " + row.number());
        // It goes on once it's closed.
        screen(shots, null);
        pass(shots, 400);
        row = row(shots, Goings.Kind.OVEN);
        assertEquals("Iron Ingot, 5 left, 4 ready, 0:50", row.title() + ", " + row.text() + ", " + row.number());
        assertEquals("", news(shots));
        // Far away it stands still, and so does the number.
        double x = shots.stage.player.getX(), y = shots.stage.player.getY(), z = shots.stage.player.getZ();
        shots.stage.move(x + 16 * 10, y, z, 0);
        pass(shots, 3000);
        assertEquals("0:50", row(shots, Goings.Kind.OVEN).number());
        shots.stage.move(x, y, z, 0);
        pass(shots, 999);
        assertEquals("", news(shots));
        pass(shots, 60);
        assertEquals("MAPS: Iron Ingot, 9 ready", news(shots));
        // A chunk that the server has taken away is the same.
        BlockPos far = me.add(16 * 4, 0, 0);
        open(shots, far, false, new ItemStack(Items.RAW_IRON, 1), ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT, 1), 1601, 0);
        screen(shots, null);
        pass(shots, 100);
        assertEquals("0:05", row(shots, Goings.Kind.OVEN).number());
        TestWorld.putInt(Stage.Chunks.class, shots.stage.world.getChunkManager(), "far", 2);
        pass(shots, 2000);
        assertEquals("0:05", row(shots, Goings.Kind.OVEN).number());
        assertEquals("", news(shots));
        TestWorld.putInt(Stage.Chunks.class, shots.stage.world.getChunkManager(), "far", 14);
        pass(shots, 160);
        assertEquals("MAPS: Iron Ingot, 2 ready", news(shots));
        assertNull(row(shots, Goings.Kind.OVEN));
        pass(shots, 400);
        assertEquals("", news(shots), "only once");

        // Not enough fuel.
        open(shots, one, false, new ItemStack(Items.RAW_GOLD, 10), new ItemStack(Items.STICK, 2), new ItemStack(Items.GOLD_INGOT, 1), 0, 0);
        put(shots.stage, one, Blocks.FURNACE.getDefaultState().with(AbstractFurnaceBlock.LIT, true));
        screen(shots, null);
        pass(shots, 10);
        assertEquals("Not enough fuel", row(shots, Goings.Kind.OVEN).text());
        pass(shots, 189);
        put(shots.stage, one, Blocks.FURNACE.getDefaultState());
        pass(shots, 60);
        assertEquals("MAPS: Furnace, Out of fuel, 9 left: Gold Ingot", news(shots).replace("10 left", "9 left"));

        // Full: nothing more fits.
        open(shots, one, false, new ItemStack(Items.RAW_IRON, 5), new ItemStack(Items.COAL, 5), new ItemStack(Items.IRON_INGOT, 62), 1000, 100);
        screen(shots, null);
        pass(shots, 400);
        assertEquals("MAPS: Furnace, Full, 3 left: Iron Ingot", news(shots));

        // Three at once, one of them twice as fast. What's ready first comes first.
        open(shots, one, false, new ItemStack(Items.RAW_IRON, 8), new ItemStack(Items.COAL, 1), new ItemStack(Items.IRON_INGOT), 1600, 0);
        open(shots, two, true, new ItemStack(Items.RAW_GOLD, 8), new ItemStack(Items.COAL, 1), new ItemStack(Items.GOLD_INGOT), 800, 0);
        open(shots, three, false, new ItemStack(Items.RAW_IRON, 8), new ItemStack(Items.COAL, 1), new ItemStack(Items.IRON_INGOT), 1600, 0);
        screen(shots, null);
        pass(shots, 1);
        var rows = shots.phone.goings.of(Goings.Kind.OVEN).rows;
        assertEquals(List.of("Gold Ingot", "Iron Ingot", "Iron Ingot"), rows.stream().map(Going.Row::title).toList());
        assertEquals("0:40", rows.getFirst().number());
        pass(shots, 1700);
        assertEquals("MAPS: Iron Ingot, 18 ready in 2 × Furnace\nMAPS: Gold Ingot, 9 ready", news(shots));

        // Somebody has taken the rest out, so the fire is out, and nobody claims that anything is ready.
        open(shots, one, false, new ItemStack(Items.RAW_IRON, 8), ItemStack.EMPTY, ItemStack.EMPTY, 1600, 0);
        screen(shots, null);
        pass(shots, 100);
        put(shots.stage, one, Blocks.FURNACE.getDefaultState());
        pass(shots, 60);
        assertNull(row(shots, Goings.Kind.OVEN));
        assertEquals("", news(shots));
        // Neither once it's gone.
        open(shots, one, false, new ItemStack(Items.RAW_IRON, 8), ItemStack.EMPTY, ItemStack.EMPTY, 1600, 0);
        screen(shots, null);
        put(shots.stage, one, Blocks.AIR.getDefaultState());
        pass(shots, 2);
        assertNull(row(shots, Goings.Kind.OVEN));
        // Whoever doesn't want to know doesn't hear about it.
        shots.phone.look().quietGoings.add(Goings.Kind.OVEN);
        open(shots, one, false, new ItemStack(Items.RAW_IRON, 1), ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT), 1600, 0);
        screen(shots, null);
        assertNull(row(shots, Goings.Kind.OVEN));
        pass(shots, 400);
        assertEquals("", news(shots));
        shots.phone.look().quietGoings.clear();

        // A brewing stand.
        put(shots.stage, two, Blocks.BREWING_STAND.getDefaultState());
        BrewingStandScreenHandler stand = new BrewingStandScreenHandler(2, shots.stage.player.getInventory());
        for (int i = 0; i < 3; i++) stand.getSlot(i).setStackNoCallbacks(PotionContentsComponent.createStack(Items.POTION, Potions.AWKWARD));
        stand.getSlot(3).setStackNoCallbacks(new ItemStack(Items.SUGAR));
        stand.setProperty(0, 300);
        stand.setProperty(1, 5);
        shots.phone.goings.touched(two);
        screen(shots, stand);
        pass(shots, 5);
        screen(shots, null);
        pass(shots, 100);
        row = row(shots, Goings.Kind.BREWING);
        assertEquals("Swiftness, 3 bottles, 0:10", row.title() + ", " + row.text() + ", " + row.number());
        pass(shots, 260);
        assertEquals("MAPS: Potion of Swiftness, 3 ready", news(shots));
        assertNull(row(shots, Goings.Kind.BREWING));
        shots.close();
    }

    @Test
    void fields() throws Exception {
        Shots shots = shots("fields");
        Fields fields = shots.phone.goings.fields;
        BlockPos me = shots.stage.player.getBlockPos();
        CropBlock wheat = (CropBlock) Blocks.WHEAT;
        for (int x = 1; x <= 4; x++) for (int z = 0; z < 3; z++) {
            put(shots.stage, me.add(x, 0, z), wheat.getDefaultState());
            shots.phone.planted(me.add(x, 0, z));
        }
        // Another one far away, and some that are somebody else's.
        for (int i = 0; i < 7; i++) {
            put(shots.stage, me.add(20 + i, 0, 0), Blocks.CARROTS.getDefaultState());
            shots.phone.planted(me.add(20 + i, 0, 0));
        }
        assertEquals(2, fields.all().size());
        assertEquals(12, fields.all().getFirst().at.size());
        for (int x = 1; x <= 4; x++) put(shots.stage, me.add(x, 0, 0), wheat.withAge(7));
        pass(shots, 41);
        var row = row(shots, Goings.Kind.FIELD);
        assertEquals("4 of 12 ripe, 33%", row.text() + ", " + row.number());
        assertEquals("", news(shots));
        for (int x = 1; x <= 4; x++) for (int z = 0; z < 3; z++) put(shots.stage, me.add(x, 0, z), wheat.withAge(7));
        pass(shots, 41);
        String said = news(shots);
        assertTrue(said.startsWith("MAPS: Wheat") && said.endsWith(", 12 ripe"), said);
        pass(shots, 200);
        assertEquals("", news(shots), "once is enough");
        // It's remembered, and after the harvest it starts again.
        Goings again = new Goings(shots.phone, shots.folder);
        again.enter(shots.folder.resolve("world"));
        pass(shots, 400);
        shots.phone.goings.enter(shots.folder.resolve("world"));
        assertEquals(2, new java.util.ArrayList<>(shots.phone.goings.fields.all()).size());
        for (int x = 1; x <= 4; x++) for (int z = 0; z < 3; z++) {
            put(shots.stage, me.add(x, 0, z), wheat.getDefaultState());
            shots.phone.planted(me.add(x, 0, z));
        }
        pass(shots, 41);
        for (int x = 1; x <= 4; x++) for (int z = 0; z < 3; z++) put(shots.stage, me.add(x, 0, z), wheat.withAge(7));
        pass(shots, 41);
        assertTrue(news(shots).endsWith(", 12 ripe"));
        // What's gone isn't a field anymore, and whoever walks away doesn't see it.
        for (int x = 1; x <= 4; x++) for (int z = 0; z < 3; z++) put(shots.stage, me.add(x, 0, z), Blocks.AIR.getDefaultState());
        pass(shots, 41);
        assertEquals(1, fields.all().size());
        assertNull(row(shots, Goings.Kind.FIELD));
        shots.close();
    }

    private static BossBar bar(Text name, float part, boolean dragon) {
        BossBar bar = new BossBar(UUID.randomUUID(), name, BossBar.Color.RED, BossBar.Style.PROGRESS) {
        };
        bar.setPercent(part);
        bar.setDragonMusic(dragon);
        return bar;
    }

    @Test
    void fights() throws Exception {
        Shots shots = shots("fights");
        Goings goings = shots.phone.goings;
        BossBar raid = bar(Text.translatable("event.minecraft.raid"), 0, false);
        goings.fights.bars = () -> List.of(raid);
        for (int wave = 1; wave <= 2; wave++) {
            for (int i = 0; i <= 300; i++) {
                raid.setPercent(i / 300F);
                pass(shots, 1);
                if (i == 100) assertEquals("Wave " + wave + ", Next wave is coming", row(shots, Goings.Kind.RAID).title() + ", " + row(shots, Goings.Kind.RAID).text());
            }
            for (int left = 99; left >= 0; left -= 3) {
                raid.setPercent(left / 100F);
                if (left == 9) {
                    MutableText name = Text.translatable("event.minecraft.raid");
                    raid.setName(name.append(" - ").append(Text.translatable("event.minecraft.raid.raiders_remaining", 2)));
                    // A witch that heals itself isn't a new wave.
                    pass(shots, 2);
                    raid.setPercent(0.12F);
                }
                pass(shots, 2);
                if (left == 9) assertEquals("Wave " + wave + ", 2 raiders left, 12%", row(shots, Goings.Kind.RAID).title() + ", " + row(shots, Goings.Kind.RAID).text() + ", " + row(shots, Goings.Kind.RAID).number());
            }
            raid.setName(Text.translatable("event.minecraft.raid"));
        }
        assertEquals("", news(shots));
        raid.setName(Text.translatable("event.minecraft.raid.victory.full"));
        pass(shots, 100);
        String said = news(shots);
        assertTrue(said.startsWith("FITNESS: Raid Won, 2 waves in 0:0"), said);
        assertNull(row(shots, Goings.Kind.RAID));

        // The dragon loses.
        BossBar dragon = bar(Text.translatable("entity.minecraft.ender_dragon"), 0.73F, true);
        goings.fights.bars = () -> List.of(dragon);
        pass(shots, 2);
        assertEquals("Ender Dragon, 73%", row(shots, Goings.Kind.BOSS).title() + ", " + row(shots, Goings.Kind.BOSS).number());
        dragon.setPercent(0);
        pass(shots, 5);
        goings.fights.bars = List::of;
        pass(shots, 10);
        assertTrue(news(shots).startsWith("FITNESS: Ender Dragon Defeated, In 0:0"));
        // Whoever only walks away from the wither hasn't won.
        BossBar wither = bar(Text.translatable("entity.minecraft.wither"), 0.1F, false);
        goings.fights.bars = () -> List.of(wither);
        pass(shots, 2);
        assertEquals("Coming to life", row(shots, Goings.Kind.BOSS).text());
        wither.setPercent(1);
        pass(shots, 2);
        assertEquals("", row(shots, Goings.Kind.BOSS).text());
        wither.setPercent(0.4F);
        pass(shots, 2);
        assertEquals("Arrows can't hurt it", row(shots, Goings.Kind.BOSS).text());
        goings.fights.bars = List::of;
        pass(shots, 10);
        assertEquals("", news(shots));
        shots.close();
    }

    @Test
    void moments() throws Exception {
        Shots shots = shots("moments");
        Goings goings = shots.phone.goings;
        var me = shots.stage.player;
        var effects = me.getActiveStatusEffects();
        // One that's just started, one that a beacon keeps up, and one that nobody misses.
        effects.put(StatusEffects.SPEED, new StatusEffectInstance(StatusEffects.SPEED, 200, 0, true, true, true));
        effects.put(StatusEffects.POISON, new StatusEffectInstance(StatusEffects.POISON, 400));
        effects.put(StatusEffects.FIRE_RESISTANCE, new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 3600));
        pass(shots, 5);
        assertNull(row(shots, Goings.Kind.EFFECT));
        effects.put(StatusEffects.FIRE_RESISTANCE, new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 300));
        pass(shots, 1);
        assertEquals("Fire Resistance, 0:15", row(shots, Goings.Kind.EFFECT).title() + ", " + row(shots, Goings.Kind.EFFECT).number());
        effects.put(StatusEffects.FIRE_RESISTANCE, new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 1));
        pass(shots, 1);
        effects.clear();
        pass(shots, 1);
        assertEquals("FITNESS: Fire Resistance, Ran out", news(shots));
        assertNull(row(shots, Goings.Kind.EFFECT));

        // Flying, until the wings are nearly done, and down again.
        ItemStack wings = new ItemStack(Items.ELYTRA);
        me.equipStack(EquipmentSlot.CHEST, wings);
        me.startGliding();
        me.flies = true;
        double x = me.getX(), y = me.getY(), z = me.getZ();
        for (int i = 0; i < 100; i++) {
            shots.stage.move(x + i * 1.5, y, z, 0);
            pass(shots, 1);
        }
        var row = row(shots, Goings.Kind.FLIGHT);
        assertEquals("30 m/s, Wings last 7:11", row.number() + " " + row.unit() + ", " + row.text());
        wings.setDamage(wings.getMaxDamage() - 31);
        for (int i = 100; i < 1300; i++) {
            // Back and forth, as there's nothing further away.
            shots.stage.move(x + (i / 100 % 2 == 0 ? i % 100 : 100 - i % 100) * 1.5, y, z, 0);
            pass(shots, 1);
        }
        assertEquals("FITNESS: Elytra, Breaks in 30 seconds", news(shots));
        // On the ground it's over, even before the server says so.
        me.flies = false;
        pass(shots, 1);
        me.stopGliding();
        String said = news(shots);
        assertTrue(said.startsWith("FITNESS: Landed, 1,9") && said.endsWith("blocks in 1:05"), said);
        me.equipStack(EquipmentSlot.CHEST, ItemStack.EMPTY);
        shots.stage.move(x, y, z, 0);

        // Others go to bed.
        goings.told(Text.translatable("sleep.players_sleeping", 1, 2));
        pass(shots, 1);
        assertEquals("Sleeping, 1/2", row(shots, Goings.Kind.SLEEP).title() + ", " + row(shots, Goings.Kind.SLEEP).number());
        goings.told(Text.translatable("sleep.skipping_night"));
        pass(shots, 1);
        assertEquals("Skipping the night", row(shots, Goings.Kind.SLEEP).text());
        shots.stage.world.getLevelProperties().setTimeOfDay(24000 * 12 + 10);
        pass(shots, 1);
        assertEquals("CLOCK: Good Morning, Day 13", news(shots));
        assertNull(row(shots, Goings.Kind.SLEEP));

        // Something bites, which only the island says.
        FishingBobberEntity line = TestWorld.make(FishingBobberEntity.class);
        me.fishHook = line;
        pass(shots, 45);
        assertEquals("Waiting for a bite, 0:02", row(shots, Goings.Kind.FISHING).text() + ", " + row(shots, Goings.Kind.FISHING).number());
        TestWorld.putBoolean(FishingBobberEntity.class, line, "caughtFish", true);
        pass(shots, 1);
        assertEquals("Something bit", row(shots, Goings.Kind.FISHING).text());
        me.fishHook = null;
        pass(shots, 1);
        assertNull(row(shots, Goings.Kind.FISHING));
        assertEquals("", news(shots));

        // A tool that's nearly broken is only mentioned once.
        ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);
        me.equipStack(EquipmentSlot.MAINHAND, pickaxe);
        pass(shots, 1);
        assertEquals("", news(shots));
        for (int left = 14; left > 5; left--) {
            pickaxe.setDamage(pickaxe.getMaxDamage() - left);
            pass(shots, 1);
        }
        assertEquals("SETTINGS: Iron Pickaxe, 12 uses left", news(shots));
        ItemStack full = new ItemStack(Items.LEATHER_HELMET);
        assertFalse(Moments.worn(full));
        shots.close();
    }

    // ---------------------------------------------------------------- pictures

    @Test
    void looks() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            Shots shots = shots(dark ? "goings-dark" : "goings-light");
            Phone phone = shots.phone;
            Goings goings = phone.goings;
            phone.look().automatic = false;
            phone.look().dark = dark;
            BlockPos me = shots.stage.player.getBlockPos(), one = me.add(2, 0, 0), two = me.add(3, 0, 0), three = me.add(4, 0, 0);
            open(shots, one, false, new ItemStack(Items.RAW_IRON, 12), new ItemStack(Items.COAL, 4), new ItemStack(Items.IRON_INGOT, 20), 1400, 90);
            screen(shots, null);
            pass(shots, 1);
            shots.take("one in the island");
            phone.island.show(goings.of(Goings.Kind.OVEN));
            shots.finger.pause(500);
            shots.take("opened");
            if (!dark) shots.large("opened");
            phone.island.shut();
            shots.finger.lock();
            shots.take("locked");
            shots.news();
            shots.take("with something new");
            phone.notices.clear();
            open(shots, two, true, new ItemStack(Items.RAW_GOLD, 8), new ItemStack(Items.COAL, 1), new ItemStack(Items.GOLD_INGOT), 800, 0);
            open(shots, three, false, new ItemStack(Items.SAND, 64), new ItemStack(Items.COAL, 9), new ItemStack(Items.GLASS, 3), 1600, 0);
            screen(shots, null);
            BossBar raid = bar(Text.translatable("event.minecraft.raid"), 0, false);
            goings.fights.bars = () -> List.of(raid);
            for (int i = 0; i <= 100; i++) {
                raid.setPercent(i / 100F);
                pass(shots, 1);
            }
            raid.setPercent(0.62F);
            pass(shots, 1);
            shots.take("a raid too");
            if (dark) shots.large("locked");
            PictureTest.set(phone, Phone.class, "locked", false);
            phone.lift = 1;
            shots.finger.close();
            phone.island.show(goings.of(Goings.Kind.OVEN));
            shots.finger.pause(500);
            shots.take("three furnaces");
            phone.island.show(goings.of(Goings.Kind.RAID));
            shots.finger.pause(500);
            shots.take("a raid");
            goings.fights.bars = List::of;
            var effects = shots.stage.player.getActiveStatusEffects();
            effects.put(StatusEffects.FIRE_RESISTANCE, new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 3600));
            pass(shots, 1);
            effects.put(StatusEffects.FIRE_RESISTANCE, new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 300));
            pass(shots, 1);
            phone.island.show(goings.of(Goings.Kind.EFFECT));
            shots.finger.pause(500);
            shots.take("an effect");
            effects.clear();
            ItemStack wings = new ItemStack(Items.ELYTRA);
            wings.setDamage(150);
            shots.stage.player.equipStack(EquipmentSlot.CHEST, wings);
            shots.stage.player.startGliding();
            double x = shots.stage.player.getX(), y = shots.stage.player.getY(), z = shots.stage.player.getZ();
            for (int i = 0; i < 80; i++) {
                shots.stage.move(x + i * 0.05, y, z + i * 1.6, 0);
                pass(shots, 1);
            }
            phone.island.show(goings.of(Goings.Kind.FLIGHT));
            shots.finger.pause(500);
            shots.take("flying");
            phone.island.shut();
            shots.finger.pause(400);
            shots.take("flying, small");
            shots.stage.player.stopGliding();
            goings.told(Text.translatable("sleep.players_sleeping", 1, 2));
            pass(shots, 1);
            phone.island.show(goings.of(Goings.Kind.SLEEP));
            shots.finger.pause(500);
            shots.take("sleeping");
            CropBlock wheat = (CropBlock) Blocks.WHEAT;
            BlockPos here = shots.stage.player.getBlockPos();
            for (int i = 0; i < 24; i++) put(shots.stage, here.add(1 + i % 6, 0, i / 6), wheat.withAge(i < 17 ? 7 : 3));
            pass(shots, 41);
            phone.island.show(goings.of(Goings.Kind.FIELD));
            shots.finger.pause(500);
            shots.take("crops");
            for (int i = 0; i < 2; i++) {
                BlockPos at = here.add(-2 - i, 0, 0);
                put(shots.stage, at, Blocks.BREWING_STAND.getDefaultState());
                BrewingStandScreenHandler stand = new BrewingStandScreenHandler(2, shots.stage.player.getInventory());
                for (int k = 0; k < 3; k++) stand.getSlot(k).setStackNoCallbacks(PotionContentsComponent.createStack(Items.POTION, i == 0 ? Potions.AWKWARD : Potions.WATER));
                stand.getSlot(3).setStackNoCallbacks(new ItemStack(i == 0 ? Items.MAGMA_CREAM : Items.NETHER_WART));
                stand.setProperty(0, 300 + i * 60);
                stand.setProperty(1, 5);
                goings.touched(at);
                screen(shots, stand);
                pass(shots, 5);
                screen(shots, null);
            }
            pass(shots, 1);
            phone.island.show(goings.of(Goings.Kind.BREWING));
            shots.finger.pause(500);
            shots.take("brewing");
            BossBar dragon = bar(Text.translatable("entity.minecraft.ender_dragon"), 0.73F, true);
            goings.fights.bars = () -> List.of(dragon);
            pass(shots, 1);
            phone.island.show(goings.of(Goings.Kind.BOSS));
            shots.finger.pause(500);
            shots.take("a boss");
            goings.fights.bars = List::of;
            pass(shots, 1);
            FishingBobberEntity line = TestWorld.make(FishingBobberEntity.class);
            shots.stage.player.fishHook = line;
            pass(shots, 300);
            phone.island.show(goings.of(Goings.Kind.FISHING));
            shots.finger.pause(500);
            shots.take("fishing");
            phone.island.shut();
            shots.finger.pause(400);
            TestWorld.putBoolean(FishingBobberEntity.class, line, "caughtFish", true);
            pass(shots, 1);
            shots.finger.pause(500);
            shots.take("a bite");
            shots.stage.player.fishHook = null;
            pass(shots, 1);
            phone.open(App.SETTINGS, "live");
            shots.finger.pause(500);
            shots.take("settings");
            shots.close();
        }
    }
}
