package com.studiobing.ophone;

import com.studiobing.ophone.mixin.LivingEntityAccessor;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.MobSpawnerBlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.component.ComponentType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.AreaEffectCloudEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LazyEntityReference;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.decoration.painting.PaintingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.Angerable;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.thrown.ThrownItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.TintedParticleEffect;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.LazyRegistryEntryReference;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.state.property.Property;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.StringIdentifiable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.village.VillagerDataContainer;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * One thing that a camera has seen, with everything the game knew about it in that moment. It's only made of words and numbers and never of anything that's
 * alive in the world, so a photo can keep it, and Siri answers the same questions about a photo as about what's there right now.
 */
final class Thing {
    enum Kind {
        PLAYER, MOB, OBJECT, ITEM, BLOCK;

        /** Whether it has a life. */
        boolean lives() {
            return this == PLAYER || this == MOB;
        }
    }

    /** What somebody has to expect from a mob. */
    enum Mood { FRIENDLY, NEUTRAL, HOSTILE }

    /** Something in a hand, on somebody, or on the ground. */
    static final class Stack {
        /** By the name the game has for it, what it's called, and what a player has named it. */
        String id = "", name = "";
        @Nullable String called;
        int count = 1, worn, most;
        Map<String, Integer> magic = new LinkedHashMap<>();
        /** What it does as a weapon and as armor, on top of what everybody has. */
        float hurt, fast, armor, tough;

        String title() {
            return called == null ? name : called;
        }
    }

    /** An effect somebody has. The game only says how strong it is and how long it takes about the player's own. */
    static final class Aura {
        String id = "";
        int color, level = -1, left = -1;

        String name() {
            return word("effect", id);
        }
    }

    Kind kind = Kind.OBJECT;
    /** By the name the game has for it, and what it's called: a player's own name, or what kind of thing it is. */
    String id = "", name = "";
    /** What a player has named it. */
    @Nullable String called;
    @Nullable UUID uuid;
    /** Which one it is, while it's still there. */
    transient int number = -1;
    double x, y, z;
    /** How far it was from the player. */
    float far;
    /** Where it is in the picture, from 0 to 1. */
    float left, top, right, bottom;
    /** Whether it can be seen in there. The others are behind something or outside of it. */
    boolean seen;
    /** The player who has the phone. */
    boolean self;

    float health = -1, most, extra, armor, tough, speed, jump, high, yaw;
    List<Stack> worn = new ArrayList<>();
    @Nullable Stack main, off;
    List<Aura> effects = new ArrayList<>();
    boolean invisible, baby, burning, sneaking, sprinting, sleeping, gliding, blocking, glowing, looks, tamed, swells;
    @Nullable Mood mood;
    @Nullable String owner, sort, job, team, mode, rides;
    int level, ping = -1;
    /** How far the player who has the phone can reach. */
    float reach, arm;

    /** Of a block: what the game knows about its state, how hard it is, and how light it is on it. */
    @Nullable Map<String, String> state;
    float hard, blast;
    int light = -1;
    @Nullable String text, spawns;

    /** What an item on the ground or in a frame is. */
    @Nullable Stack stack;

    // ---------------------------------------------------------------- words

    static Mood mood(Entity one) {
        return one instanceof Angerable ? Mood.NEUTRAL : one instanceof Monster ? Mood.HOSTILE : Mood.FRIENDLY;
    }

    /** What the game calls something, in the player's language. */
    static String word(String kind, String id) {
        Identifier found = Identifier.tryParse(id);
        if (found == null) return id;
        String key = found.toTranslationKey(kind);
        return I18n.hasTranslation(key) ? I18n.translate(key) : Facts.Fact.words(found.getPath());
    }

    String title() {
        return called != null ? called : name;
    }

    float middleX() {
        return (left + right) / 2;
    }

    float middleY() {
        return (top + bottom) / 2;
    }

    /** How far it is from a place in the picture. */
    float from(float u, float v) {
        float across = Math.max(0, Math.max(left - u, u - right)), down = Math.max(0, Math.max(top - v, v - bottom));
        return (float) Math.hypot(across * Photos.SHAPE, down);
    }

    boolean has(float u, float v) {
        return u >= left && u <= right && v >= top && v <= bottom;
    }

    @Nullable Aura effect(String id) {
        for (Aura one : effects) if (one.id.equals("minecraft:" + id)) return one;
        return null;
    }

    /** Everything on it and in its hands that isn't nothing. */
    List<Stack> gear() {
        List<Stack> all = new ArrayList<>(worn);
        if (main != null) all.add(main);
        if (off != null) all.add(off);
        return all;
    }

    // ---------------------------------------------------------------- from the world

    /** The colors around everybody who has an effect, which only the game itself can reach. */
    static Function<LivingEntity, List<ParticleEffect>> swirls = one -> one.getDataTracker().get(LivingEntityAccessor.ophone$swirls());

    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.BODY};
    /** What one kind of animal can look like. */
    private static final List<ComponentType<?>> SORTS = List.of(DataComponentTypes.SHEEP_COLOR, DataComponentTypes.WOLF_VARIANT, DataComponentTypes.CAT_VARIANT, DataComponentTypes.FROG_VARIANT, DataComponentTypes.AXOLOTL_VARIANT,
        DataComponentTypes.PARROT_VARIANT, DataComponentTypes.HORSE_VARIANT, DataComponentTypes.LLAMA_VARIANT, DataComponentTypes.FOX_VARIANT, DataComponentTypes.RABBIT_VARIANT, DataComponentTypes.MOOSHROOM_VARIANT,
        DataComponentTypes.COW_VARIANT, DataComponentTypes.CHICKEN_VARIANT, DataComponentTypes.PIG_VARIANT);

    /** @param me whoever has the phone */
    static Thing of(Entity one, @Nullable PlayerEntity me) {
        Thing to = new Thing();
        to.number = one.getId();
        to.uuid = one.getUuid();
        to.id = Registries.ENTITY_TYPE.getId(one.getType()).toString();
        to.name = one.getType().getName().getString();
        if (one.getCustomName() != null) to.called = clean(one.getCustomName());
        to.x = one.getX();
        to.y = one.getY();
        to.z = one.getZ();
        to.high = one.getHeight();
        to.yaw = one.getYaw();
        to.self = one == me;
        if (me != null) to.far = (float) me.getEyePos().distanceTo(one.getBoundingBox().getCenter());
        to.invisible = one.isInvisible();
        to.burning = one.isOnFire();
        to.sneaking = one.isSneaking();
        to.sprinting = one.isSprinting();
        to.glowing = one.isGlowing();
        if (one.getVehicle() != null) to.rides = clean(one.getVehicle().getName());
        double byX = one.getX() - one.lastX, byY = one.getY() - one.lastY, byZ = one.getZ() - one.lastZ;
        to.speed = (float) Math.sqrt(byX * byX + byY * byY + byZ * byZ) * 20;
        if (one.getScoreboardTeam() != null) to.team = clean(one.getScoreboardTeam().getDisplayName());
        if (one instanceof LivingEntity living) living(to, living, me);
        else if (one instanceof ItemEntity item) {
            to.kind = Kind.ITEM;
            to.stack = stack(item.getStack());
        } else if (one instanceof ItemFrameEntity frame) to.stack = stack(frame.getHeldItemStack());
        else if (one instanceof ThrownItemEntity thrown) to.stack = stack(thrown.getStack());
        else if (one instanceof AreaEffectCloudEntity cloud) color(to, cloud.getParticleType());
        else if (one instanceof PaintingEntity painting) to.sort = painting.getVariant().getKey().map(key -> key.getValue().toTranslationKey("painting", "title")).orElse(null);
        if (to.kind == Kind.ITEM && to.stack != null) {
            to.name = to.stack.name;
            to.called = to.stack.called;
            to.id = to.stack.id;
        }
        return to;
    }

    private static void living(Thing to, LivingEntity one, @Nullable PlayerEntity me) {
        to.kind = one instanceof PlayerEntity ? Kind.PLAYER : one instanceof ArmorStandEntity ? Kind.OBJECT : Kind.MOB;
        to.health = one.getHealth();
        to.most = one.getMaxHealth();
        to.extra = one.getAbsorptionAmount();
        to.armor = one.getArmor();
        to.tough = much(one, EntityAttributes.ARMOR_TOUGHNESS);
        to.baby = one.isBaby();
        to.sleeping = one.isSleeping();
        to.gliding = one.isGliding();
        to.blocking = one.isBlocking();
        for (EquipmentSlot slot : WORN) {
            Stack worn = stack(one.getEquippedStack(slot));
            if (worn != null) to.worn.add(worn);
        }
        to.main = stack(one.getMainHandStack());
        to.off = stack(one.getOffHandStack());
        auras(to, one);
        if (me != null && one != me) {
            var way = one.getRotationVector();
            var toMe = me.getEyePos().subtract(one.getEyePos());
            to.looks = toMe.lengthSquared() > 0.01 && way.dotProduct(toMe.normalize()) > 0.94;
        }
        if (one instanceof AbstractClientPlayerEntity player) player(to, player);
        else {
            to.mood = mood(one);
            to.sort = sort(one);
        }
        if (one instanceof TameableEntity pet) {
            to.tamed = pet.isTamed();
            to.owner = owner(pet.getOwnerReference(), me);
        }
        if (one instanceof AbstractHorseEntity horse) {
            to.tamed = horse.isTame();
            to.owner = owner(horse.getOwnerReference(), me);
            // As fast as it can run, and as high as it can jump, which nobody can see from outside.
            to.speed = much(one, EntityAttributes.MOVEMENT_SPEED) * 42.16F;
            float strong = much(one, EntityAttributes.JUMP_STRENGTH);
            to.jump = Math.max(0, -0.1817584952F * strong * strong * strong + 3.689713992F * strong * strong + 2.128599134F * strong - 0.343930367F);
        }
        if (one instanceof VillagerDataContainer villager) {
            var data = villager.getVillagerData();
            to.job = data.profession().getKey().map(key -> key.getValue().toString()).orElse(null);
            to.level = data.level();
        }
        if (one instanceof CreeperEntity creeper) {
            to.swells = creeper.getLerpedFuseTime(1) > 0;
            if (creeper.isCharged()) to.sort = "charged";
        }
    }

    private static void player(Thing to, AbstractClientPlayerEntity one) {
        to.name = one.getGameProfile().name();
        to.called = null;
        var network = MinecraftClient.getInstance().getNetworkHandler();
        PlayerListEntry entry = network == null ? null : network.getPlayerListEntry(one.getUuid());
        if (entry != null) {
            to.ping = entry.getLatency();
            if (entry.getGameMode() != null) to.mode = entry.getGameMode().getId();
        }
        to.reach = (float) one.getEntityInteractionRange();
        to.arm = (float) one.getBlockInteractionRange();
    }

    private static float much(LivingEntity one, RegistryEntry<EntityAttribute> what) {
        return one.getAttributes().hasAttribute(what) ? (float) one.getAttributeValue(what) : 0;
    }

    static String clean(Text text) {
        String plain = net.minecraft.util.Formatting.strip(text.getString());
        return plain == null ? "" : plain.strip();
    }

    private static @Nullable String owner(@Nullable LazyEntityReference<LivingEntity> of, @Nullable PlayerEntity me) {
        if (of == null) return null;
        if (me != null && of.getUuid().equals(me.getUuid())) return me.getGameProfile().name();
        var network = MinecraftClient.getInstance().getNetworkHandler();
        PlayerListEntry entry = network == null ? null : network.getPlayerListEntry(of.getUuid());
        return entry == null ? null : entry.getProfile().name();
    }

    static @Nullable String sort(Entity one) {
        for (ComponentType<?> kind : SORTS) {
            Object is = one.get(kind);
            if (is == null) continue;
            String name = is instanceof StringIdentifiable named ? named.asString() : is instanceof RegistryEntry<?> entry ? entry.getKey().map(key -> key.getValue().getPath()).orElse(null)
                : is instanceof LazyRegistryEntryReference<?> lazy ? lazy.getKey().map(key -> ((RegistryKey<?>) key).getValue().getPath()).orElse(null) : null;
            // What most of them look like isn't worth a word.
            return name == null || name.equals("temperate") || name.equals("pale") && kind == DataComponentTypes.WOLF_VARIANT ? null : name.replace('_', ' ');
        }
        return null;
    }

    /** Null for nothing. */
    static @Nullable Stack stack(@Nullable ItemStack of) {
        if (of == null || of.isEmpty()) return null;
        Stack to = new Stack();
        to.id = Registries.ITEM.getId(of.getItem()).toString();
        to.name = clean(of.getItem().getName(of));
        Text called = of.get(DataComponentTypes.CUSTOM_NAME);
        if (called != null) to.called = clean(called);
        to.count = of.getCount();
        if (of.isDamageable()) {
            to.worn = of.getDamage();
            to.most = of.getMaxDamage();
        }
        for (var one : of.getEnchantments().getEnchantmentEntries()) one.getKey().getKey().ifPresent(key -> to.magic.put(key.getValue().toString(), one.getIntValue()));
        var stored = of.get(DataComponentTypes.STORED_ENCHANTMENTS);
        if (stored != null) for (var one : stored.getEnchantmentEntries()) one.getKey().getKey().ifPresent(key -> to.magic.put(key.getValue().toString(), one.getIntValue()));
        var does = of.get(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        if (does != null) for (var one : does.modifiers()) {
            if (one.modifier().operation() != net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADD_VALUE) continue;
            float much = (float) one.modifier().value();
            if (one.attribute().equals(EntityAttributes.ATTACK_DAMAGE)) to.hurt += much;
            if (one.attribute().equals(EntityAttributes.ATTACK_SPEED)) to.fast += much;
            if (one.attribute().equals(EntityAttributes.ARMOR)) to.armor += much;
            if (one.attribute().equals(EntityAttributes.ARMOR_TOUGHNESS)) to.tough += much;
        }
        return to;
    }

    // ---------------------------------------------------------------- effects

    /** Which effect makes which particles. */
    private static final Map<Object, RegistryEntry<StatusEffect>> PARTICLES = new HashMap<>();

    /** Every effect has a color of its own, and some have particles of their own. Those around a beacon are only paler. */
    private static Object look(ParticleEffect of) {
        return of instanceof TintedParticleEffect tinted ? (Object) (Math.round(tinted.getRed() * 255) << 16 | Math.round(tinted.getGreen() * 255) << 8 | Math.round(tinted.getBlue() * 255)) : of.getType();
    }

    /** Null for a color that no effect has, like one that a server has made up. */
    static @Nullable RegistryEntry<StatusEffect> effect(ParticleEffect of) {
        if (PARTICLES.isEmpty()) Registries.STATUS_EFFECT.streamEntries().forEach(one -> PARTICLES.putIfAbsent(look(one.value().createParticle(new StatusEffectInstance(one))), one));
        return PARTICLES.get(look(of));
    }

    private static void auras(Thing to, LivingEntity one) {
        // The game tells everything about the player's own, and only the colors about everybody else's.
        for (StatusEffectInstance own : one.getStatusEffects()) {
            Aura aura = aura(own.getEffectType());
            aura.level = own.getAmplifier() + 1;
            aura.left = own.isInfinite() ? -1 : own.getDuration() / 20;
            to.effects.add(aura);
        }
        List<ParticleEffect> colors = swirls.apply(one);
        if (colors == null || !to.effects.isEmpty()) return;
        for (ParticleEffect color : colors) color(to, color);
    }

    private static void color(Thing to, ParticleEffect color) {
        RegistryEntry<StatusEffect> effect = effect(color);
        if (effect != null) {
            to.effects.add(aura(effect));
            return;
        }
        Aura unknown = new Aura();
        unknown.color = look(color) instanceof Integer rgb ? 0xFF000000 | rgb : Canvas.WHITE;
        to.effects.add(unknown);
    }

    private static Aura aura(RegistryEntry<StatusEffect> of) {
        Aura aura = new Aura();
        aura.id = of.getKey().map(key -> key.getValue().toString()).orElse("");
        aura.color = 0xFF000000 | of.value().getColor();
        return aura;
    }

    // ---------------------------------------------------------------- blocks

    /** The names of a block's state, as the game writes them. */
    static Thing of(World world, BlockPos at, BlockState state) {
        Thing to = new Thing();
        to.kind = Kind.BLOCK;
        to.id = Registries.BLOCK.getId(state.getBlock()).toString();
        to.name = clean(state.getBlock().getName());
        to.state = new LinkedHashMap<>();
        for (var one : state.getEntries().entrySet()) to.state.put(one.getKey().getName(), name(one.getKey(), one.getValue()));
        to.x = at.getX();
        to.y = at.getY();
        to.z = at.getZ();
        to.hard = state.getHardness(world, at);
        to.blast = state.getBlock().getBlastResistance();
        BlockEntity in = world.getBlockEntity(at);
        if (in instanceof SignBlockEntity sign) {
            PlayerEntity me = MinecraftClient.getInstance().player;
            StringBuilder all = new StringBuilder();
            for (Text line : sign.getText(me == null || sign.isPlayerFacingFront(me)).getMessages(false)) if (!line.getString().isBlank()) all.append(all.isEmpty() ? "" : " ").append(clean(line));
            to.text = all.toString();
        }
        if (in instanceof MobSpawnerBlockEntity spawner) {
            Entity shown = spawner.getLogic().getRenderedEntity(world, at);
            if (shown != null) to.spawns = clean(shown.getType().getName());
        }
        return to;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String name(Property<T> of, Comparable<?> is) {
        return of.name((T) is);
    }

    /** How light it is where a mob would stand on it: from blocks alone, as that's what counts for them. */
    void light(World world) {
        BlockPos above = BlockPos.ofFloored(x, y, z).up();
        light = world.getLightLevel(LightType.BLOCK, above);
    }

    /** The block again, for what the game can work out about it. Null for one that isn't in the game anymore. */
    @Nullable BlockState block() {
        Identifier found = Identifier.tryParse(id);
        if (kind != Kind.BLOCK || found == null || !Registries.BLOCK.containsId(found)) return null;
        BlockState is = Registries.BLOCK.get(found).getDefaultState();
        if (state != null) for (Property<?> one : is.getProperties()) if (state.containsKey(one.getName())) is = with(is, one, state.get(one.getName()));
        return is;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState is, Property<T> what, String to) {
        return what.parse(to).map(value -> is.with(what, value)).orElse(is);
    }

    /** A number out of a block's state, or -1. */
    int number(String what) {
        String is = state == null ? null : state.get(what);
        return is != null && is.matches("\\d{1,4}") ? Integer.parseInt(is) : -1;
    }
}
