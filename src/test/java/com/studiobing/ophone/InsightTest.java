package com.studiobing.ophone;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** What Siri says about what the camera sees, out of a world with players, mobs and blocks in it. */
class InsightTest {
    static final Map<LivingEntity, List<ParticleEffect>> SWIRLS = new java.util.IdentityHashMap<>();

    static Sight look(Vec3d eye, Vec3d at, float shape) {
        Vec3d way = at.subtract(eye).normalize();
        return new Sight(eye, new Matrix4f().lookAlong(new Vector3f((float) way.x, (float) way.y, (float) way.z), new Vector3f(0, 1, 0)), new Matrix4f().setPerspective((float) Math.toRadians(70), shape, 0.05F, 500), shape);
    }

    static ItemStack with(Item item, int worn, Object... magic) {
        ItemStack stack = item.getDefaultStack();
        stack.setDamage(worn);
        var all = new ItemEnchantmentsComponent.Builder(ItemEnchantmentsComponent.DEFAULT);
        for (int i = 0; i < magic.length; i += 2) {
            @SuppressWarnings("unchecked") var key = (RegistryKey<Enchantment>) magic[i];
            all.set(TestWorld.registries.getOrThrow(RegistryKeys.ENCHANTMENT).getOrThrow(key), (int) magic[i + 1]);
        }
        stack.set(DataComponentTypes.ENCHANTMENTS, all.build());
        return stack;
    }

    @SafeVarargs
    static void drinks(LivingEntity who, RegistryEntry<StatusEffect>... all) {
        List<ParticleEffect> colors = new ArrayList<>();
        for (var one : all) colors.add(one.value().createParticle(new StatusEffectInstance(one)));
        SWIRLS.put(who, colors);
    }

    static void put(Stage stage, BlockPos at, BlockState state) {
        stage.world.getChunk(at.getX() >> 4, at.getZ() >> 4).getSection(stage.world.getChunk(at.getX() >> 4, at.getZ() >> 4).getSectionIndex(at.getY())).setBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15, state, false);
    }

    /** Kai in full armor in the middle, a zombie next to them, and obsidian and grown wheat in front. */
    static final class Set {
        final Stage stage;
        final net.minecraft.client.network.OtherClientPlayerEntity kai, noor, efe;
        final ZombieEntity zombie;
        final Vec3d eye;
        final int ground;

        Set() throws Exception {
            Studio.open();
            stage = new Stage(null, false);
            Thing.swirls = one -> SWIRLS.getOrDefault(one, List.of());
            // A flat place without anything in the way.
            ground = 90;
            for (int x = -10; x <= 10; x++) for (int z = -4; z <= 30; z++) {
                put(stage, new BlockPos(x, ground, z), Blocks.STONE.getDefaultState());
            }
            stage.move(0.5, ground + 1, 0.5, 0);
            eye = new Vec3d(0.5, ground + 2.62, 0.5);
            kai = visit("Kai", 0.5, 8.5, 180);
            noor = visit("Noor", 3.5, 12.5, 0);
            efe = visit("Efe", -2.5, 20.5, 0);
            kai.equipStack(EquipmentSlot.HEAD, with(Items.NETHERITE_HELMET, 100, Enchantments.PROTECTION, 4, Enchantments.UNBREAKING, 3));
            kai.equipStack(EquipmentSlot.CHEST, with(Items.NETHERITE_CHESTPLATE, 500, Enchantments.PROTECTION, 4));
            kai.equipStack(EquipmentSlot.LEGS, with(Items.NETHERITE_LEGGINGS, 5, Enchantments.PROTECTION, 4));
            kai.equipStack(EquipmentSlot.FEET, with(Items.NETHERITE_BOOTS, 460, Enchantments.PROTECTION, 4, Enchantments.FEATHER_FALLING, 4));
            kai.equipStack(EquipmentSlot.MAINHAND, with(Items.NETHERITE_SWORD, 30, Enchantments.SHARPNESS, 5, Enchantments.MENDING, 1));
            kai.equipStack(EquipmentSlot.OFFHAND, Items.TOTEM_OF_UNDYING.getDefaultStack());
            kai.setHealth(17);
            kai.getAttributes().getCustomInstance(net.minecraft.entity.attribute.EntityAttributes.ARMOR).setBaseValue(20);
            kai.getAttributes().getCustomInstance(net.minecraft.entity.attribute.EntityAttributes.ARMOR_TOUGHNESS).setBaseValue(12);
            drinks(kai, StatusEffects.STRENGTH, StatusEffects.SPEED);
            drinks(noor, StatusEffects.FIRE_RESISTANCE);
            noor.setHealth(20);
            efe.setInvisible(true);
            zombie = new ZombieEntity(EntityType.ZOMBIE, stage.world);
            stand(zombie, -2.5, 6.5, 0);
            zombie.setHealth(20);
            stage.player.setHealth(20);
            put(stage, new BlockPos(2, ground + 1, 5), Blocks.OBSIDIAN.getDefaultState());
            put(stage, new BlockPos(-1, ground + 1, 4), Blocks.WHEAT.getDefaultState().with(net.minecraft.block.CropBlock.AGE, 7));
        }

        private net.minecraft.client.network.OtherClientPlayerEntity visit(String name, double x, double z, float yaw) throws Exception {
            var one = stage.visit(name, x, z, yaw);
            place(one, x, z);
            return one;
        }

        private void place(net.minecraft.entity.Entity one, double x, double z) {
            one.setPos(x, ground + 1, z);
            one.lastX = one.lastRenderX = x;
            one.lastY = one.lastRenderY = ground + 1;
            one.lastZ = one.lastRenderZ = z;
            one.setBoundingBox(one.getDimensions(one.getPose()).getBoxAt(x, ground + 1, z));
        }

        void stand(LivingEntity one, double x, double z, float yaw) {
            place(one, x, z);
            one.setYaw(yaw);
            stage.world.everybody().add(one);
        }

        Scene scene(Vec3d at) {
            return Scene.of(look(eye, at, 1.6F), 1, Photos.SHAPE, false);
        }

        Scene scene() {
            return scene(new Vec3d(0.5, ground + 2, 8.5));
        }
    }

    private static String ask(Scene scene, Thing picked, String question) {
        Insight.Answer answer = Insight.answer(scene, picked, question);
        if (answer == null) return "null";
        if (answer.ranks() != null) return "tier of " + answer.ranks().name + (answer.mode() == null ? "" : " in " + answer.mode());
        StringBuilder all = new StringBuilder(answer.text());
        for (Insight.Row row : answer.rows()) all.append(" | ").append(row.name()).append(row.value().isEmpty() ? "" : ": " + row.value()).append(row.under() == null ? "" : " (" + row.under() + ")");
        assertFalse(all.toString().contains("ophone.") || all.toString().contains("sees.") || all.toString().contains("%s"), question + " -> " + all);
        return all.toString();
    }

    @Test
    void questions() throws Exception {
        Set set = new Set();
        Scene scene = set.scene();
        Thing kai = scene.things.stream().filter(one -> one.name.equals("Kai")).findFirst().orElseThrow(), zombie = scene.things.stream().filter(one -> one.id.equals("minecraft:zombie")).findFirst().orElseThrow();
        assertTrue(kai.seen && zombie.seen);
        System.out.println("LIVE kai " + kai.left + " " + kai.top + " " + kai.right + " " + kai.bottom + ", " + scene.blocks.stream().map(one -> one.name).toList());
        kai.uuid = UUID.randomUUID();
        List<String> wrong = new ArrayList<>();
        String[][] all = {
            // The user's own three.
            {"What effect is that potion particle color on that player?", "Kai has Strength and Speed. | Strength | Speed"}, {"What pvp tier is that player?", "tier of Kai"}, {"How long does that block take to mine with your fist?", "with a fist"},
            {"what effect is the red one", "Kai has Strength."}, {"what's the light blue one on him", "Kai has Speed."}, {"what potions does he have", "Kai has Strength and Speed."}, {"does he have strength?", "Yes. Kai has Strength."}, {"does he have fire resistance", "No. Kai doesn't have Fire Resistance."}, {"what effects does Noor have", "Noor has Fire Resistance."},
            {"what effects do I have", "OddSense_ has no effects."}, {"is there an effect on that zombie", "The Zombie has no effects."},
            {"what tier is Kai", "tier of Kai"}, {"what's his sword tier", "tier of Kai in Sword"}, {"is he good at pvp", "tier of Kai"}, {"What PVP tear is that player?", "tier of Kai"}, {"what is their crystal tier", "tier of Kai in Vanilla"}, {"what tier is noor", "No tiers for Noor."},
            {"how long does obsidian take to mine with your fist", "Obsidian takes 4 minutes 10 seconds with a fist. It drops nothing."}, {"how long to mine that obsidian with a diamond pickaxe", "Obsidian takes 9.4 seconds with a Diamond Pickaxe."}, {"how long does it take to break stone with a wooden pickaxe", "Stone takes 1.15 seconds with a Wooden Pickaxe."},
            {"How fast can I mine obsidian with a netherite pickaxe with efficiency five", "Obsidian takes 2.15 seconds with a Netherite Pickaxe with Efficiency V."}, {"how long would it take to dig dirt with an iron shovel", "Dirt takes"}, {"how many seconds to mine bedrock", "Bedrock can't be mined."}, {"how long does a diamond ore take with an iron pick axe to mine", "Diamond Ore takes 0.75 seconds with an Iron Pickaxe."},
            {"what tool do I need to mine obsidian", "Obsidian needs at least a Diamond Pickaxe."}, {"can I mine obsidian", "No. Obsidian drops nothing with a fist."}, {"what do i need to break iron ore", "Iron Ore needs at least a Stone Pickaxe."}, {"which tool is best to mine wheat", "Wheat Crops need no tool."}, {"what's the best tool to break dirt", "Dirt needs no tool. Fastest is a Wooden Shovel."},
            {"how much health does he have", "Kai has 8.5 of 10 hearts."}, {"how many hearts does Kai have left", "8.5 of 10"}, {"is he low", "8.5 of 10"}, {"how much hp does that zombie have", "The Zombie has 10 of 10 hearts."}, {"what's my health", "OddSense_ has 10 of 10 hearts."},
            {"what armor is he wearing", "Kai wears full Netherite armor."}, {"what gear does that player have", "Protection IV"}, {"what boots does he have", "Kai wears Netherite Boots."}, {"does he wear an elytra", "Kai wears no elytra."}, {"what is Noor wearing", "Noor wears no armor."},
            {"what is he holding", "Kai holds a Netherite Sword and a Totem of Undying."}, {"what's in his off hand", "Totem of Undying"}, {"what enchantments does his sword have", "Netherite Sword has 2 enchantments."}, {"is his armor enchanted", "Kai has 5 enchanted items."}, {"does he have mending", "Kai has"},
            {"how much durability is left on his boots", "Netherite Boots have 21 of 481 uses left."}, {"how long until his armor breaks", "Netherite Boots break first, with 21 uses left."}, {"is his sword about to break", "Netherite Sword has"},
            {"how far away is he", "Kai is 8"}, {"how far is that player", "blocks away."}, {"can he reach me", "Kai is"}, {"is he in range", "out of reach"}, {"is he looking at me", "Kai is looking this way."}, {"is Noor looking at me", "Noor is looking somewhere else."},
            {"where is Noor", "Noor is at 3, 91, 12. | Direction: South | Distance: "}, {"what are his coordinates", "Kai is at 0, 91, 8."}, {"how fast is he going", "Kai is standing still."}, {"what's his ping", "Kai has a ping of"}, {"what gamemode is he in", "Kai"}, {"what team is he on", "Kai isn't on a team."},
            {"are there any invisible players", "Efe is invisible, "}, {"is anyone invisible", "Efe is invisible"}, {"is he invisible", "No. Kai isn't invisible."}, {"who is around", "3 players nearby. | Kai: 8 blocks | Noor: "}, {"are there any players nearby", "3 players nearby."}, {"how many players are there", "3 players nearby."}, {"any mobs near me", "The Zombie is"}, {"how many zombies are there", "1 in view."},
            {"who is that", "That's Kai. | Health: 8.5 of 10 hearts"}, {"what is that", "That's Kai."}, {"what mob is that", "That's a Zombie."}, {"what block is that", "That's "}, {"is that a zombie", "No. That's Kai."}, {"what am I looking at", "That's Kai."}, {"what kind of mob is that", "That's a Zombie."},
            {"is that zombie dangerous", "The Zombie is hostile."}, {"how much damage does that zombie do", "The Zombie deals 1.5 hearts per hit."}, {"is that zombie a baby", "No. The Zombie isn't a baby."}, {"is he sneaking", "No. Kai isn't sneaking."}, {"how tall is that zombie", "The Zombie is"},
            {"would I win against him", "Kai has the edge."}, {"how many hits to kill him", "Kai goes down in"}, {"can i one shot that zombie", "The Zombie goes down in"}, {"who has better armor", "Kai has the better armor."}, {"is my sword better than his", "Kai has the better weapon."},
            {"is the wheat fully grown", "Wheat Crops are fully grown."}, {"is that wheat ready to harvest", "Wheat Crops are fully grown."}, {"how hard is obsidian", "Obsidian has a hardness of 50 and a blast resistance of 1,200."}, {"is obsidian tnt proof", "Yes. Obsidian survives TNT."}, {"would that stone survive a creeper explosion", "No. TNT breaks Stone."}, {"what's the blast resistance of cobblestone", "of 2 and a blast resistance of 6."},
            {"what's the light level there", "Light level 0. Monsters can spawn there."}, {"can mobs spawn there", "Monsters can spawn there."}, {"what do you see", "Forest with "}, {"describe this", "Kai"},
            {"what helmet does that guy have on", "Kai wears a Netherite Helmet."}, {"yo what is this dude wearing", "Kai wears full"}, {"how many hearts", "Kai has 8.5"}, {"is that player almost dead", "8.5"}, {"what weapon is he using", "Netherite Sword"}, {"is she wearing netherite", "Kai wears full Netherite"}, {"who's that guy", "That's Kai."}, {"what is that thing", "That's Kai."}, {"what's that called", "That's Kai."},
            {"what color particles are those", "Kai has Strength and Speed."}, {"what are those bubbles around him", "Kai has Strength and Speed."}, {"does Noor have speed", "No. Noor doesn't have Speed."}, {"how much armor does Noor have", "Noor wears no armor."}, {"which of us has better gear", "Kai has the better armor."}, {"how long would stone take with a gold pickaxe to break", "Stone takes 0.2 seconds with a Golden Pickaxe."},
            {"how long does it take to mine ancient debris with a diamond pickaxe with efficiency 5 and haste 2", "Ancient Debris takes"}, {"what's the mining time of obsidian", "Obsidian takes"}, {"how long does it take to punch a tree", "null"}, {"how long does an oak log take to break by hand", "Oak Log takes 3 seconds with a fist."}, {"how long do oak planks take to mine with my fist", "Oak Planks take 3 seconds with a fist."},
            {"where did that player go", "Kai is at"}, {"is Efe near me", "Efe is"}, {"how far is Efe", "Efe is 20.2 blocks away and invisible."}, {"what is Efe wearing", "Efe wears no armor."}, {"is that zombie burning", "No. The Zombie isn't on fire."}, {"read the sign", "null"}, {"who owns that wolf", "Nothing like that in view."}, {"is that a player", "Yes. That's Kai."}, {"is that a monster", "No. That's Kai."}, {"is that obsidian", "No. That's Kai."},
            {"why is the sky blue", "null"}, {"how old is that player", "null"}, {"what's the seed of this world", "null"}, {"how do I get rid of these mobs", "null"}, {"who built this", "null"}, {"how much is a stack of diamonds worth", "null"}, {"send a message to Kai", "null"}, {"turn on the flashlight", "null"}, {"turn the brightness up", "null"}, {"what level am I", "null"}, {"is it going to rain", "null"}, {"what biome is this", "null"}, {"what is minecraft", "null"},
            // Everything else isn't about what's there.
            {"what time is it", "null"}, {"take a photo", "null"}, {"text Kai the wheat is ready", "null"}, {"tell Noor her armor is almost broken", "null"}, {"remind me to mine that obsidian in 5 minutes", "null"}, {"tell me what armor he is wearing", "Kai wears full Netherite armor."}, {"how do I craft a beacon", "null"}, {"who is the president", "null"}, {"what does strength do", "null"}, {"set a timer for 5 minutes", "null"}, {"what's the weather", "null"}, {"where am I", "null"}, {"open spotify", "null"}, {"what is the capital of France", "null"}, {"what is 5 times 5", "null"},
            {"how do I tame a wolf", "null"}, {"what is that block used for", "null"}, {"what do cows drop", "null"}, {"tell me a joke", "null"}, {"call Kai", "null"}, {"what song is this", "null"}, {"play some music", "null"}, {"what's the best enchantment for a sword", "null"}, {"who's online", "null"}};
        for (String[] one : all) {
            String answer = ask(scene, null, one[0]);
            System.out.println("LIVE " + one[0] + " -> " + answer);
            if (one[1].equals("null") ? !answer.equals("null") : !answer.contains(one[1])) wrong.add(one[0] + " -> " + answer + " instead of " + one[1]);
        }
        // With something picked, "that" is it.
        for (String[] one : new String[][]{{"how much health does it have", "The Zombie has 10 of 10 hearts."}, {"what is this", "That's a Zombie."}, {"how far is it", "The Zombie is"}, {"what pvp tier is that player", "tier of Kai"}, {"is it dangerous", "The Zombie is hostile."}, {"how much health does Kai have", "Kai has 8.5"}}) {
            String answer = ask(scene, zombie, one[0]);
            System.out.println("LIVE (zombie) " + one[0] + " -> " + answer);
            if (!answer.contains(one[1])) wrong.add("(zombie) " + one[0] + " -> " + answer + " instead of " + one[1]);
        }
        Scene low = set.scene(new Vec3d(2.5, set.ground + 1.5, 5.5));
        for (String[] one : new String[][]{{"How long does that block take to mine with your fist?", "Obsidian takes 4 minutes 10 seconds with a fist. It drops nothing."}, {"what is that", "That's Obsidian. | Hardness: 50 | Tool: Diamond Pickaxe"}, {"what block is this", "That's Obsidian."}, {"how do i mine it", "Obsidian needs at least"}, {"can creepers blow it up", "Yes. Obsidian survives TNT."}}) {
            String answer = ask(low, null, one[0]);
            System.out.println("LIVE (obsidian) " + one[0] + " -> " + answer);
            if (!answer.contains(one[1])) wrong.add("(obsidian) " + one[0] + " -> " + answer + " instead of " + one[1]);
        }
        System.out.println("LIVE told: " + Insight.told(low, null, "what is that block used for?", true) + " / " + Insight.told(scene, null, "call him", false) + " / " + Insight.told(scene, null, "how do i beat that player", true) + " / " + Insight.told(scene, null, "who is the president", true) + " / " + Insight.told(scene, null, "what does strength do", true));
        assertEquals("what is Obsidian used for Minecraft", Insight.told(low, null, "what is that block used for?", true));
        assertEquals("call Kai", Insight.told(scene, null, "call him", false));
        assertFalse(Insight.told(scene, null, "how do i beat Kai", true).contains("Kai"), "nobody's name goes to Google");
        assertFalse(Insight.told(scene, null, "how do i beat that player", true).contains("Kai"));
        assertEquals("who is the president", Insight.told(scene, null, "who is the president", true));
        assertTrue(wrong.isEmpty(), wrong.size() + " wrong:\n" + String.join("\n", wrong));
        Stage.leave();
    }

    /** The game itself says how fast somebody mines, and it has to be the same. */
    @Test
    void digging() throws Exception {
        Set set = new Set();
        int checked = 0;
        for (Block block : Registries.BLOCK) for (Item item : List.of(Items.AIR, Items.WOODEN_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.STONE_AXE, Items.NETHERITE_SHOVEL, Items.GOLDEN_HOE, Items.SHEARS, Items.IRON_SWORD)) {
            BlockState state = block.getDefaultState();
            ItemStack tool = item.getDefaultStack();
            set.stage.player.getInventory().setStack(set.stage.player.getInventory().getSelectedSlot(), tool);
            float hard = state.getHardness(set.stage.world, BlockPos.ORIGIN), part = set.stage.player.getBlockBreakingSpeed(state) / hard / (set.stage.player.canHarvest(state) ? 30 : 100);
            int ticks = Digging.ticks(state, hard, tool, 0, 0, 0);
            assertEquals(hard < 0 ? Digging.NEVER : hard == 0 || part >= 1 ? Digging.NOW : (int) Math.ceil(1 / part), ticks, block + " with " + item);
            checked++;
        }
        System.out.println("LIVE " + checked + " ways to mine something");
        assertEquals(5000, Digging.ticks(Blocks.OBSIDIAN.getDefaultState(), 50, ItemStack.EMPTY, 0, 0, 0));
        assertTrue(Digging.ticks(Blocks.STONE.getDefaultState(), 1.5F, Items.DIAMOND_PICKAXE.getDefaultStack(), 5, 2, 0) == Digging.NOW, "Efficiency V and Haste II break stone right away");
        Stage.leave();
    }

    /** Every effect's particles are one of a kind, so their color says which one it is. */
    @Test
    void colors() throws Exception {
        Studio.open();
        List<String> wrong = new ArrayList<>();
        for (var one : Registries.STATUS_EFFECT.streamEntries().toList()) {
            RegistryEntry<StatusEffect> found = Thing.effect(one.value().createParticle(new StatusEffectInstance(one)));
            if (found != one) wrong.add(one.getIdAsString() + " looks like " + (found == null ? "nothing" : found.getIdAsString()));
        }
        System.out.println("LIVE " + wrong);
        assertTrue(wrong.stream().allMatch(one -> one.contains("saturation") || one.contains("instant")), wrong.toString());
    }

    /** A photo remembers all of it, small enough, and also after it was edited. */
    @Test
    void remembers() throws Exception {
        Set set = new Set();
        Scene scene = set.scene();
        Path folder = Files.createTempDirectory("ophone-scenes"), photo = folder.resolve("one.jpg");
        scene.write(folder, photo);
        long size = Files.size(Scene.file(folder, photo));
        System.out.println("LIVE a scene has " + scene.things.size() + " things, " + scene.blocks.size() + " blocks and " + size + " bytes");
        assertTrue(size < 40_000, size + " bytes");
        Scene again = Scene.read(folder, photo);
        assertNotNull(again);
        for (String one : List.of("how much health does he have", "what armor is he wearing", "what is that", "how long does obsidian take to mine with your fist", "what effects does he have", "is the wheat fully grown", "how many hits to kill him"))
            assertEquals(ask(scene, null, one), ask(again, null, one), one);
        assertTrue(ask(again, null, "when was this taken").startsWith("Taken on "));
        System.out.println("LIVE " + ask(again, null, "when was this taken") + " / " + ask(again, null, "where was this photo taken"));
        assertTrue(ask(again, null, "where was this taken").contains("Biome: Forest"));
        Edit edit = new Edit();
        edit.mirrored = true;
        Scene other = again.edited(edit, Photos.SHAPE);
        Thing was = again.things.stream().filter(one -> one.id.equals("minecraft:zombie")).findFirst().orElseThrow(), is = other.things.stream().filter(one -> one.id.equals("minecraft:zombie")).findFirst().orElseThrow();
        assertEquals(1 - was.right, is.left, 1e-4);
        assertEquals("minecraft:zombie", other.at(is.middleX(), is.middleY()).id);
        edit.mirrored = false;
        edit.left = 0.45F;
        edit.right = 0.55F;
        assertFalse(again.edited(edit, Photos.SHAPE).things.stream().filter(one -> one.id.equals("minecraft:zombie")).findFirst().orElseThrow().seen, "it was cut off");
        // Whatever somebody writes into that file, nothing breaks.
        for (String bad : List.of("", "{}", "{\"cells\":[1,2]}", "{\"things\":[null,{}],\"blocks\":[null]}", "[]", "{\"things\":[{\"kind\":\"PLAYER\",\"id\":\"x\",\"name\":\"y\",\"worn\":null,\"effects\":[null]}]}")) {
            Files.writeString(Scene.file(folder, photo), bad);
            Scene broken = Scene.read(folder, photo);
            if (broken != null) for (String one : List.of("what is that", "how much health does he have", "who is around", "how long does that block take to mine", "where was this")) ask(broken, null, one);
        }
        Stage.leave();
    }

    /** A place on the picture and the way to it are the same thing in both directions. */
    @Test
    void ways() throws Exception {
        Vec3d eye = new Vec3d(12.3, 70, -4);
        for (float shape : new float[]{1.6F, 0.6F, 2.4F}) for (float crop : new float[]{1, 2.5F}) {
            Sight sight = look(eye, eye.add(3, -1, 5), shape);
            for (float u = 0.05F; u < 1; u += 0.15F) for (float v = 0.05F; v < 1; v += 0.15F) {
                float[] at = sight.place(eye.add(sight.way(u, v, crop, 0.75F).multiply(17)), crop, 0.75F);
                assertNotNull(at);
                assertEquals(u, at[0], 1e-3);
                assertEquals(v, at[1], 1e-3);
            }
        }
    }
}
