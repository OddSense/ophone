package com.studiobing.ophone;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.damage.DamageSources;
import net.minecraft.fluid.Fluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.CombinedDynamicRegistries;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.loot.LootTable;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryLoader;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.ReloadableRegistries;
import net.minecraft.registry.SimpleRegistry;
import net.minecraft.registry.ServerDynamicRegistryType;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.TagGroupLoader;
import net.minecraft.resource.LifecycledResourceManagerImpl;
import net.minecraft.resource.ResourceType;
import net.minecraft.resource.VanillaDataPackProvider;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.resource.featuretoggle.FeatureSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.block.NeighborUpdater;
import net.minecraft.world.block.WireOrientation;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.dimension.DimensionTypes;
import net.minecraft.world.event.GameEvent;
import net.minecraft.world.rule.GameRules;
import net.minecraft.world.tick.WorldTickScheduler;
import org.jspecify.annotations.Nullable;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * As much of a server's world as these tests need, without starting one: the game's real blocks, rules and tags, and blocks that
 * notice when one next to them changes. It's put together without its constructor, so anything not set here is missing.
 */
public final class TestWorld extends ServerWorld {
    public static DynamicRegistryManager registries;
    private static Unsafe unsafe;

    public final Map<BlockPos, BlockState> blocks;
    /** What a real one would tell its players about at the end of the tick. */
    public final Map<BlockPos, BlockState> changes;
    private final Set<BlockPos> falling;
    /** Whether blocks react to each other. Off while building. */
    public boolean alive;
    private MinecraftServer minecraft;
    private WorldBorder border;
    private GameRules rules;

    private TestWorld() {
        super(null, null, null, null, null, null, false, 0, null, false, null);
        blocks = null;
        changes = null;
        falling = null;
    }

    /** The parts of a server that explosions ask for. */
    private static final class Server extends IntegratedServer {
        private Server() {
            super(null, null, null, null, null, null, null);
        }

        @Override
        public ReloadableRegistries.Lookup getReloadableRegistries() {
            return new ReloadableRegistries.Lookup(registries) {
                // What drops doesn't matter here.
                @Override
                public LootTable getLootTable(RegistryKey<LootTable> key) {
                    return LootTable.EMPTY;
                }

                @Override
                public RegistryWrapper.WrapperLookup createRegistryLookup() {
                    return RegistryWrapper.WrapperLookup.of(java.util.stream.Stream.of(new SimpleRegistry<>(RegistryKeys.LOOT_TABLE, com.mojang.serialization.Lifecycle.stable())));
                }
            };
        }
    }

    /** Loads the game once. */
    public static void load() throws Exception {
        if (registries != null) return;
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        unsafe = (Unsafe) field.get(null);
        // Fabric waits with this until every mod is loaded.
        Method freeze = Registries.class.getDeclaredMethod("freezeRegistries");
        freeze.setAccessible(true);
        freeze.invoke(null);
        var data = new LifecycledResourceManagerImpl(ResourceType.SERVER_DATA, List.of(VanillaDataPackProvider.createDefaultPack()));
        CombinedDynamicRegistries<ServerDynamicRegistryType> fixed = ServerDynamicRegistryType.createCombinedDynamicRegistries();
        List<Registry.PendingTagLoad<?>> tags = TagGroupLoader.startReload(data, fixed.get(ServerDynamicRegistryType.STATIC));
        var before = TagGroupLoader.collectRegistries(fixed.getPrecedingRegistryManagers(ServerDynamicRegistryType.WORLDGEN), tags);
        var loaded = RegistryLoader.loadFromResource(data, before, RegistryLoader.DYNAMIC_REGISTRIES);
        tags.forEach(Registry.PendingTagLoad::apply);
        registries = fixed.with(ServerDynamicRegistryType.WORLDGEN, loaded).getCombinedRegistryManager();
    }

    public static TestWorld create(long seed) throws Exception {
        TestWorld world = make(TestWorld.class);
        putAny(TestWorld.class, world, "blocks", new HashMap<>());
        putAny(TestWorld.class, world, "changes", new LinkedHashMap<>());
        putAny(TestWorld.class, world, "falling", new LinkedHashSet<>());
        putAny(World.class, world, "random", Random.create(seed));
        putAny(World.class, world, "threadSafeRandom", Random.create(seed));
        putAny(World.class, world, "damageSources", new DamageSources(registries));
        putAny(World.class, world, "dimensionEntry", registries.getOrThrow(RegistryKeys.DIMENSION_TYPE).getOrThrow(DimensionTypes.OVERWORLD));
        world.minecraft = make(Server.class);
        putAny(ServerWorld.class, world, "server", world.minecraft);
        world.border = new WorldBorder();
        world.rules = new GameRules(FeatureFlags.VANILLA_FEATURES);
        return world;
    }

    @SuppressWarnings("unchecked")
    public static <T> T make(Class<T> type) throws Exception {
        return (T) unsafe.allocateInstance(type);
    }

    private static Field field(Class<?> owner, String name, boolean primitive) throws Exception {
        Field field = owner.getDeclaredField(name);
        if (field.getType().isPrimitive() != primitive) throw new IllegalArgumentException(name + " is a " + field.getType());
        return field;
    }

    /** Works for static ones as well. */
    public static void putAny(Class<?> owner, Object object, String name, Object value) throws Exception {
        Field field = field(owner, name, false);
        if (Modifier.isStatic(field.getModifiers())) unsafe.putObject(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), value);
        else unsafe.putObject(object, unsafe.objectFieldOffset(field), value);
    }

    public static void putBoolean(Class<?> owner, Object object, String name, boolean value) throws Exception {
        Field field = field(owner, name, true);
        if (Modifier.isStatic(field.getModifiers())) unsafe.putBoolean(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), value);
        else unsafe.putBoolean(object, unsafe.objectFieldOffset(field), value);
    }

    public static void putInt(Class<?> owner, Object object, String name, int value) throws Exception {
        unsafe.putInt(object, unsafe.objectFieldOffset(field(owner, name, true)), value);
    }

    public static void putFloat(Class<?> owner, Object object, String name, float value) throws Exception {
        unsafe.putFloat(object, unsafe.objectFieldOffset(field(owner, name, true)), value);
    }

    public static void putDouble(Class<?> owner, Object object, String name, double value) throws Exception {
        unsafe.putDouble(object, unsafe.objectFieldOffset(field(owner, name, true)), value);
    }

    public static void putLong(Class<?> owner, Object object, String name, long value) throws Exception {
        unsafe.putLong(object, unsafe.objectFieldOffset(field(owner, name, true)), value);
    }

    public void fill(int fromX, int fromY, int fromZ, int toX, int toY, int toZ, BlockState state) {
        for (BlockPos pos : BlockPos.iterate(fromX, fromY, fromZ, toX, toY, toZ)) setBlockState(pos, state, 0, 0);
    }

    public void set(int x, int y, int z, BlockState state) {
        setBlockState(new BlockPos(x, y, z), state, 0, 0);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return blocks.getOrDefault(pos, Blocks.AIR.getDefaultState());
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public boolean setBlockState(BlockPos pos, BlockState state, int flags, int depth) {
        pos = pos.toImmutable();
        BlockState old = getBlockState(pos);
        if (old == state) return false;
        blocks.put(pos, state);
        changes.put(pos, state);
        if (!alive) return true;
        if (state.getBlock() instanceof FallingBlock) falling.add(pos);
        if (depth <= 0) return true;
        for (Direction side : Direction.values()) {
            NeighborUpdater.replaceWithStateForNeighborUpdate(this, side.getOpposite(), pos.offset(side), pos, state, flags & ~34, depth - 1);
        }
        return true;
    }

    @Override
    public void replaceWithStateForNeighborUpdate(Direction direction, BlockPos pos, BlockPos neighbor, BlockState state, int flags, int depth) {
        NeighborUpdater.replaceWithStateForNeighborUpdate(this, direction, pos, neighbor, state, flags, depth - 1);
    }

    @Override
    public boolean breakBlock(BlockPos pos, boolean drop, @Nullable Entity breaker, int depth) {
        return setBlockState(pos, getFluidState(pos).getBlockState(), Block.NOTIFY_ALL, depth);
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean moved) {
        return setBlockState(pos, getFluidState(pos).getBlockState(), Block.NOTIFY_ALL, 512);
    }

    /** Sand lets go a moment after what's below it is gone. Torches and the like already did. */
    public void tickBlocks() {
        for (BlockPos pos : List.copyOf(falling)) {
            falling.remove(pos);
            if (getBlockState(pos).getBlock() instanceof FallingBlock && FallingBlock.canFallThrough(getBlockState(pos.down()))) setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL, 512);
        }
    }

    @Override
    public void scheduleBlockTick(BlockPos pos, Block block, int delay) {
        if (block instanceof FallingBlock) falling.add(pos.toImmutable());
    }

    @Override
    public WorldTickScheduler<Block> getBlockTickScheduler() {
        return new WorldTickScheduler<>(chunk -> true);
    }

    @Override
    public WorldTickScheduler<Fluid> getFluidTickScheduler() {
        return new WorldTickScheduler<>(chunk -> true);
    }

    @Override
    public void scheduleFluidTick(BlockPos pos, Fluid fluid, int delay) {
    }

    @Override
    public void updateNeighbor(BlockState state, BlockPos pos, Block source, @Nullable WireOrientation orientation, boolean notify) {
    }

    @Override
    public void updateNeighbors(BlockPos pos, Block source) {
    }

    @Override
    public void updateNeighborsAlways(BlockPos pos, Block source, @Nullable WireOrientation orientation) {
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public MinecraftServer getServer() {
        return minecraft;
    }

    @Override
    public DynamicRegistryManager getRegistryManager() {
        return registries;
    }

    @Override
    public DimensionType getDimension() {
        return getDimensionEntry().value();
    }

    @Override
    public GameRules getGameRules() {
        return rules;
    }

    @Override
    public WorldBorder getWorldBorder() {
        return border;
    }

    @Override
    public FeatureSet getEnabledFeatures() {
        return FeatureFlags.VANILLA_FEATURES;
    }

    @Override
    public boolean isReceivingRedstonePower(BlockPos pos) {
        return false;
    }

    @Override
    public int getLightLevel(LightType type, BlockPos pos) {
        return 15;
    }

    @Override
    public int getBaseLightLevel(BlockPos pos, int darkness) {
        return 15;
    }

    @Override
    public int getLightLevel(BlockPos pos) {
        return 15;
    }

    @Override
    public List<Entity> getOtherEntities(@Nullable Entity except, Box box, Predicate<? super Entity> predicate) {
        return List.of();
    }

    @Override
    public boolean doesNotIntersectEntities(@Nullable Entity except, VoxelShape shape) {
        return true;
    }

    @Override
    public void playSound(@Nullable Entity source, double x, double y, double z, RegistryEntry<SoundEvent> sound, SoundCategory category, float volume, float pitch, long seed) {
    }

    @Override
    public void syncWorldEvent(@Nullable Entity source, int event, BlockPos pos, int data) {
    }

    @Override
    public void emitGameEvent(RegistryEntry<GameEvent> event, Vec3d pos, GameEvent.Emitter emitter) {
    }

    @Override
    public long getTime() {
        return 1000;
    }

    @Override
    public int getBottomY() {
        return 0;
    }

    @Override
    public int getHeight() {
        return 128;
    }

    // Lithium keeps these from when a world is made, which this one never was.
    @Override
    public int getTopYInclusive() {
        return 127;
    }

    @Override
    public boolean isOutOfHeightLimit(BlockPos pos) {
        return isOutOfHeightLimit(pos.getY());
    }

    @Override
    public boolean isOutOfHeightLimit(int y) {
        return y < 0 || y > 127;
    }
}
