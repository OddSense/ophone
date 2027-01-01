package com.studiobing.ophone;

import com.mojang.authlib.GameProfile;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.world.ClientChunkManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.GlobalPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.PalettesFactory;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.chunk.ChunkNibbleArray;
import net.minecraft.world.chunk.light.ChunkLightingView;
import net.minecraft.world.chunk.light.LightingProvider;
import net.minecraft.world.attribute.WorldEnvironmentAttributeAccess;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.dimension.DimensionTypes;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** A player on a server with others, in a little world of the game's own blocks. None of it runs, but the phone can look at all of it. */
final class Stage {
    static final class Player extends ClientPlayerEntity {
        boolean flies;

        private Player() {
            super(null, null, null, null, null, null, false);
        }

        @Override
        public boolean isInvisible() {
            return false;
        }

        @Override
        public boolean isOnGround() {
            return !flies;
        }

        @Override
        public World getEntityWorld() {
            return MinecraftClient.getInstance().world;
        }
    }

    static final class Land extends ClientWorld {
        private Land() {
            super(null, null, null, null, 0, 0, null, false, 0, 0);
        }

        @Override
        public int getLightLevel(BlockPos pos) {
            return 15;
        }

        /** Lamps light up what's around them. Nothing else has any light in it. */
        @Override
        public int getLightLevel(LightType type, BlockPos pos) {
            if (type == LightType.SKY) return 15;
            int most = 0;
            for (BlockPos lamp : lamps) most = Math.max(most, 15 - lamp.getManhattanDistance(pos));
            return most;
        }

        private List<Entity> everybody;
        private WorldEnvironmentAttributeAccess air;

        List<Entity> everybody() {
            return everybody;
        }

        @Override
        public List<AbstractClientPlayerEntity> getPlayers() {
            return everybody.stream().filter(one -> one instanceof AbstractClientPlayerEntity).map(one -> (AbstractClientPlayerEntity) one).toList();
        }

        @Override
        public Iterable<Entity> getEntities() {
            return everybody;
        }

        @Override
        public WorldEnvironmentAttributeAccess getEnvironmentAttributes() {
            if (air == null) air = WorldEnvironmentAttributeAccess.builder().world(this).build();
            return air;
        }

        @Override
        public LightingProvider getLightingProvider() {
            return lights;
        }

        private LightingProvider lights;
        private net.minecraft.scoreboard.Scoreboard teams;

        @Override
        public net.minecraft.scoreboard.Scoreboard getScoreboard() {
            if (teams == null) teams = new net.minecraft.scoreboard.Scoreboard();
            return teams;
        }

        @Override
        public int getColor(BlockPos pos, ColorResolver resolver) {
            return resolver.getColor(getBiomeAccess().getBiome(pos).value(), pos.getX(), pos.getZ());
        }
    }

    /** The same light as above, in the way that blocks ask for it. */
    static final class Lights extends LightingProvider {
        private Land land;

        private Lights() {
            super(null, false, false);
        }

        @Override
        public ChunkLightingView get(LightType type) {
            return new ChunkLightingView() {
                @Override
                public ChunkNibbleArray getLightSection(net.minecraft.util.math.ChunkSectionPos pos) {
                    return null;
                }

                @Override
                public int getLightLevel(BlockPos pos) {
                    return type == LightType.BLOCK ? land.getLightLevel(type, pos) : pos.getY() < ground(pos.getX(), pos.getZ()) && land.getBlockState(pos).isOpaque() ? 0 : 15;
                }

                @Override
                public void checkBlock(BlockPos pos) {
                }

                @Override
                public boolean hasUpdates() {
                    return false;
                }

                @Override
                public int doLightUpdates() {
                    return 0;
                }

                @Override
                public void setSectionStatus(net.minecraft.util.math.ChunkSectionPos pos, boolean empty) {
                }

                @Override
                public void setColumnEnabled(ChunkPos pos, boolean enabled) {
                }

                @Override
                public void propagateLight(ChunkPos pos) {
                }
            };
        }
    }

    static final class Chunks extends ClientChunkManager {
        private Map<Long, WorldChunk> made;
        private Land land;
        /** Nothing is loaded farther away. */
        private int far;

        private Chunks() {
            super(null, 0);
        }

        @Override
        public WorldChunk getChunk(int x, int z, ChunkStatus status, boolean create) {
            if (Math.abs(x) > far || Math.abs(z) > far) return null;
            return made.computeIfAbsent(ChunkPos.toLong(x, z), key -> land(land, x, z));
        }
    }

    final Player player;
    final Land world;
    final ClientPlayNetworkHandler server;

    Stage(Path skin, boolean nether) throws Exception {
        Identifier own = skin == null ? Identifier.ofVanilla("textures/entity/player/wide/steve.png") : register("skin", skin);
        world = TestWorld.make(Land.class);
        var dimension = nether ? DimensionTypes.THE_NETHER : DimensionTypes.OVERWORLD;
        RegistryEntry<DimensionType> type = TestWorld.registries.getOrThrow(RegistryKeys.DIMENSION_TYPE).getOrThrow(dimension);
        RegistryKey<World> name = nether ? World.NETHER : World.OVERWORLD;
        TestWorld.putAny(World.class, world, "dimensionEntry", type);
        TestWorld.putAny(World.class, world, "registryKey", name);
        TestWorld.putAny(World.class, world, "registryManager", TestWorld.registries);
        TestWorld.putAny(World.class, world, "palettesFactory", PalettesFactory.fromRegistryManager(TestWorld.registries));
        TestWorld.putBoolean(World.class, world, "isClient", true);
        var biome = TestWorld.registries.getOrThrow(RegistryKeys.BIOME).getOrThrow(nether ? BiomeKeys.NETHER_WASTES : BiomeKeys.FOREST);
        TestWorld.putAny(World.class, world, "biomeAccess", new BiomeAccess((x, y, z) -> biome, 0));
        var properties = new ClientWorld.Properties(Difficulty.NORMAL, false, false);
        properties.setTimeOfDay(24000 * 11 + 4000);
        TestWorld.putAny(World.class, world, "properties", properties);
        TestWorld.putAny(ClientWorld.class, world, "clientWorldProperties", properties);
        Chunks chunks = TestWorld.make(Chunks.class);
        chunks.made = new HashMap<>();
        chunks.land = world;
        chunks.far = 14;
        world.everybody = new java.util.ArrayList<>();
        Lights lights = TestWorld.make(Lights.class);
        lights.land = world;
        world.lights = lights;
        TestWorld.putAny(ClientWorld.class, world, "chunkManager", chunks);

        server = TestWorld.make(ClientPlayNetworkHandler.class);
        Map<UUID, PlayerListEntry> entries = new LinkedHashMap<>();
        TestWorld.putAny(ClientPlayNetworkHandler.class, server, "playerListEntries", entries);
        TestWorld.putAny(ClientPlayNetworkHandler.class, server, "listedPlayerListEntries", new LinkedHashSet<PlayerListEntry>());
        PlayerListEntry me = join("OddSense_", own, PlayerSkinType.WIDE);
        TestWorld.putAny(ClientPlayNetworkHandler.class, server, "profile", me.getProfile());
        String[] names = {"Kai", "Noor", "Zuri", "Sunny", "Makena", "Efe"};
        for (String one : names) join(one, Identifier.ofVanilla("textures/entity/player/wide/" + one.toLowerCase(java.util.Locale.ROOT) + ".png"), PlayerSkinType.WIDE);

        player = TestWorld.make(Player.class);
        // Everything that a real one has. Only its connection to the server is missing.
        OtherClientPlayerEntity whole = new OtherClientPlayerEntity(world, me.getProfile());
        for (Class<?> part = AbstractClientPlayerEntity.class; part != Object.class; part = part.getSuperclass()) {
            for (var field : part.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                if (field.getType() == boolean.class) TestWorld.putBoolean(part, player, field.getName(), field.getBoolean(whole));
                else if (field.getType() == float.class) TestWorld.putFloat(part, player, field.getName(), field.getFloat(whole));
                else if (field.getType() == int.class) TestWorld.putInt(part, player, field.getName(), field.getInt(whole));
                else if (!field.getType().isPrimitive()) TestWorld.putAny(part, player, field.getName(), field.get(whole));
            }
        }
        layers(player);
        player.input = new net.minecraft.client.input.Input();
        world.everybody.add(player);
        TestWorld.putAny(ClientPlayerEntity.class, player, "networkHandler", server);
        TestWorld.putAny(AbstractClientPlayerEntity.class, player, "playerListEntry", me);
        TestWorld.putAny(PlayerEntity.class, player, "gameProfile", me.getProfile());
        TestWorld.putAny(PlayerEntity.class, player, "lastDeathPos", Optional.of(GlobalPos.create(name, new BlockPos(-22, 64, 19))));
        TestWorld.putAny(Entity.class, player, "world", world);
        TestWorld.putAny(Entity.class, player, "velocity", Vec3d.ZERO);
        move(3, 70, 5, -140);
        Studio.put("world", world);
        Studio.put("player", player);
    }

    void move(double x, double y, double z, float yaw) throws Exception {
        TestWorld.putAny(Entity.class, player, "pos", new Vec3d(x, y, z));
        TestWorld.putAny(Entity.class, player, "blockPos", BlockPos.ofFloored(x, y, z));
        player.lastRenderX = x;
        player.lastRenderY = y;
        player.lastRenderZ = z;
        TestWorld.putFloat(Entity.class, player, "yaw", yaw);
        player.lastYaw = player.bodyYaw = player.lastBodyYaw = player.headYaw = player.lastHeadYaw = yaw;
    }

    /** Somebody who's really there. */
    OtherClientPlayerEntity visit(String name, double x, double z, float yaw) throws Exception {
        PlayerListEntry entry = server.getPlayerListEntry(name);
        OtherClientPlayerEntity one = new OtherClientPlayerEntity(world, entry.getProfile());
        TestWorld.putAny(AbstractClientPlayerEntity.class, one, "playerListEntry", entry);
        double y = ground((int) Math.floor(x), (int) Math.floor(z)) + 1;
        one.setPos(x, y, z);
        one.lastRenderX = x;
        one.lastRenderY = y;
        one.lastRenderZ = z;
        one.setYaw(yaw);
        one.lastYaw = one.bodyYaw = one.lastBodyYaw = one.headYaw = one.lastHeadYaw = yaw;
        layers(one);
        world.everybody.add(one);
        return one;
    }

    /** Everything that's drawn on top of a skin, like a hat. */
    private static void layers(PlayerEntity of) throws Exception {
        var field = PlayerLikeEntity.class.getDeclaredField("PLAYER_MODE_CUSTOMIZATION_ID");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") var layers = (net.minecraft.entity.data.TrackedData<Byte>) field.get(null);
        of.getDataTracker().set(layers, (byte) 127);
    }

    static void leave() throws Exception {
        Studio.put("player", null);
        Studio.put("world", null);
    }

    @SuppressWarnings("unchecked")
    private PlayerListEntry join(String name, Identifier skin, PlayerSkinType type) throws Exception {
        PlayerListEntry one = TestWorld.make(PlayerListEntry.class);
        TestWorld.putAny(PlayerListEntry.class, one, "profile", new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
        SkinTextures textures = SkinTextures.create(new AssetInfo.TextureAssetInfo(skin, skin), null, null, type);
        TestWorld.putAny(PlayerListEntry.class, one, "texturesSupplier", (java.util.function.Supplier<SkinTextures>) () -> textures);
        for (String field : new String[]{"playerListEntries", "listedPlayerListEntries"}) {
            var f = ClientPlayNetworkHandler.class.getDeclaredField(field);
            f.setAccessible(true);
            if (f.get(server) instanceof Map<?, ?> map) ((Map<UUID, PlayerListEntry>) map).put(one.getProfile().id(), one);
            else ((java.util.Set<PlayerListEntry>) f.get(server)).add(one);
        }
        return one;
    }

    static Identifier register(String name, Path file) throws Exception {
        Identifier id = OPhone.id(name);
        try (var in = Files.newInputStream(file)) {
            NativeImage image = NativeImage.read(in);
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> name, image));
        }
        return id;
    }

    // ---------------------------------------------------------------- hills, a lake, a river, woods, a tower, and a few houses

    static double hill(double x, double z) {
        return Math.sin(x / 31) * 6 + Math.cos(z / 27 + x / 90) * 6 + Math.sin((x + z) / 13) * 2 + Math.sin(x / 7 - z / 9) * 0.8;
    }

    static int ground(int x, int z) {
        int ground = 64 + (int) Math.round(hill(x, z));
        for (int[] house : HOUSES) if (Math.abs(x - house[0]) < 6 && Math.abs(z - house[1]) < 6) return Math.max(64, 64 + (int) Math.round(hill(house[0], house[1])));
        return ground;
    }

    /** Where the houses are. */
    private static final int[][] HOUSES = {{18, -10}, {-9, -16}, {30, 8}, {4, 33}};
    static final List<BlockPos> lamps = new java.util.ArrayList<>();

    static {
        for (int[] house : HOUSES) {
            lamps.add(new BlockPos(house[0] + 5, ground(house[0] + 5, house[1] + 6) + 2, house[1] + 6));
            lamps.add(new BlockPos(house[0], ground(house[0], house[1]) + 2, house[1]));
        }
        lamps.add(new BlockPos(48, ground(48, -30) + 17, -30));
    }

    private static WorldChunk land(Land world, int cx, int cz) {
        WorldChunk chunk = new WorldChunk(world, new ChunkPos(cx, cz));
        BlockPos.Mutable at = new BlockPos.Mutable();
        boolean nether = world.getRegistryKey() == World.NETHER;
        for (int x = cx * 16; x < cx * 16 + 16; x++) {
            for (int z = cz * 16; z < cz * 16 + 16; z++) {
                if (nether) {
                    // Solid with a big cave in it.
                    double floor = 45 + Math.sin(x / 9.0) * 4 + Math.cos(z / 11.0) * 5, roof = 92 + Math.sin(x / 17.0 + z / 23.0) * 9;
                    boolean cave = Math.abs(Math.sin(x / 29.0) * 14 - Math.floorMod(z + 40, 120) + 40) < 32;
                    for (int y = 30; y < 127; y++) {
                        boolean open = cave && y > floor && y < roof;
                        BlockState rock = y > 88 && (x * 7 + z * 13 + y) % 11 == 0 && cave ? Blocks.GLOWSTONE.getDefaultState() : (x / 5 + z / 7) % 6 == 0 ? Blocks.SOUL_SAND.getDefaultState() : Blocks.NETHERRACK.getDefaultState();
                        set(chunk, at, x, y, z, open ? y <= 42 ? Blocks.LAVA.getDefaultState() : Blocks.AIR.getDefaultState() : rock);
                    }
                    set(chunk, at, x, 127, z, Blocks.BEDROCK.getDefaultState());
                    continue;
                }
                int ground = ground(x, z);
                boolean path = Math.abs(z - 8 - Math.sin(x / 12.0) * 5) < 1.4 && ground >= 63;
                BlockState up = ground < 64 ? Blocks.SAND.getDefaultState() : ground > 74 ? Blocks.SNOW_BLOCK.getDefaultState() : ground > 71 ? Blocks.STONE.getDefaultState() : path ? Blocks.DIRT_PATH.getDefaultState() : Blocks.GRASS_BLOCK.getDefaultState();
                for (int y = 45; y <= ground; y++) set(chunk, at, x, y, z, y == ground ? up : ground < 63 ? Blocks.SAND.getDefaultState() : y > ground - 3 ? ground > 71 ? Blocks.STONE.getDefaultState() : Blocks.DIRT.getDefaultState() : Blocks.STONE.getDefaultState());
                for (int y = ground + 1; y <= 62; y++) set(chunk, at, x, y, z, Blocks.WATER.getDefaultState());
                int luck = Math.floorMod(x * 734_287 + z * 912_271 + (x * z) * 31, 97);
                if (up.isOf(Blocks.GRASS_BLOCK)) {
                    if (luck < 14) set(chunk, at, x, ground + 1, z, Blocks.SHORT_GRASS.getDefaultState());
                    else if (luck < 16) set(chunk, at, x, ground + 1, z, (luck == 14 ? Blocks.POPPY : Blocks.DANDELION).getDefaultState());
                }
            }
        }
        // One tree at most in every square of 6 by 6, where there are woods.
        for (int i = Math.floorDiv(cx * 16 - 3, 6); i <= (cx * 16 + 19) / 6 + 1; i++) {
            for (int j = Math.floorDiv(cz * 16 - 3, 6); j <= (cz * 16 + 19) / 6 + 1; j++) {
                int luck = Math.floorMod(i * 7919 + j * 104_729 + i * j * 17, 101), x = i * 6 + luck % 4, z = j * 6 + luck / 7 % 4, ground = ground(x, z);
                boolean near = false;
                for (int[] house : HOUSES) near |= Math.abs(x - house[0]) < 10 && Math.abs(z - house[1]) < 10;
                if (nether || near || ground < 65 || ground > 71 || Math.abs(z - 8 - Math.sin(x / 12.0) * 5) < 4 || luck > (hill(x + 40, z - 90) > 1 ? 88 : 12)) continue;
                boolean dark = luck % 5 == 0;
                int high = 4 + luck % 3;
                for (int y = high - 2; y <= high + 1; y++) {
                    int wide = y >= high ? 1 : 2;
                    for (int a = -wide; a <= wide; a++) for (int b = -wide; b <= wide; b++) if (Math.abs(a) + Math.abs(b) < wide * 2 || (luck + a + y) % 2 == 0) in(chunk, at, x + a, ground + y, z + b, (dark ? Blocks.SPRUCE_LEAVES : luck % 7 == 1 ? Blocks.BIRCH_LEAVES : Blocks.OAK_LEAVES).getDefaultState());
                }
                for (int y = 1; y < high; y++) in(chunk, at, x, ground + y, z, (dark ? Blocks.SPRUCE_LOG : luck % 7 == 1 ? Blocks.BIRCH_LOG : Blocks.OAK_LOG).getDefaultState());
            }
        }
        if (nether) return chunk;
        for (int[] house : HOUSES) {
            int ground = ground(house[0], house[1]);
            for (int a = -4; a <= 4; a++) {
                for (int b = -4; b <= 4; b++) {
                    int x = house[0] + a, z = house[1] + b;
                    boolean wall = Math.abs(a) == 3 && Math.abs(b) <= 3 || Math.abs(b) == 3 && Math.abs(a) <= 3, corner = Math.abs(a) == 3 && Math.abs(b) == 3;
                    if (Math.abs(a) <= 3 && Math.abs(b) <= 3) in(chunk, at, x, ground, z, Blocks.COBBLESTONE.getDefaultState());
                    for (int y = 1; y <= 4; y++) if (wall) in(chunk, at, x, ground + y, z, corner ? Blocks.OAK_LOG.getDefaultState() : a == 0 && y < 3 ? Blocks.AIR.getDefaultState() : (y == 2 || y == 3) && Math.abs(a) == 1 ? Blocks.GLASS.getDefaultState() : Blocks.OAK_PLANKS.getDefaultState());
                    // The roof has its top along x.
                    int up = 5 + 4 - Math.abs(b);
                    BlockState roof = house[0] > 20 ? Blocks.BRICKS.getDefaultState() : Blocks.SPRUCE_PLANKS.getDefaultState();
                    in(chunk, at, x, ground + up, z, roof);
                    if (Math.abs(a) == 3) for (int y = 5; y < up; y++) in(chunk, at, x, ground + y, z, Blocks.OAK_PLANKS.getDefaultState());
                }
            }
        }
        // A tower, and a field next to it.
        int ground = ground(48, -30);
        for (int a = -2; a <= 2; a++) for (int b = -2; b <= 2; b++) for (int y = -4; y < 16; y++) if (Math.abs(a) + Math.abs(b) < 4) in(chunk, at, 48 + a, ground + y, -30 + b, y == 15 ? Blocks.POLISHED_ANDESITE.getDefaultState() : Blocks.STONE_BRICKS.getDefaultState());
        for (int a = 0; a < 9; a++) for (int b = 0; b < 7; b++) {
            int x = -12 + a, z = 0 + b - 34, high = ground(x, z);
            in(chunk, at, x, high, z, a == 4 ? Blocks.WATER.getDefaultState() : Blocks.FARMLAND.getDefaultState());
            if (a != 4) in(chunk, at, x, high + 1, z, Blocks.WHEAT.getDefaultState().with(net.minecraft.block.CropBlock.AGE, a < 4 ? 7 : 3));
        }
        for (BlockPos lamp : lamps) {
            in(chunk, at, lamp.getX(), lamp.getY() - 1, lamp.getZ(), Blocks.OAK_FENCE.getDefaultState());
            in(chunk, at, lamp.getX(), lamp.getY(), lamp.getZ(), Blocks.GLOWSTONE.getDefaultState());
        }
        return chunk;
    }

    /** Only what's in this chunk. */
    private static void in(WorldChunk chunk, BlockPos.Mutable at, int x, int y, int z, BlockState state) {
        if (x >> 4 == chunk.getPos().x && z >> 4 == chunk.getPos().z) set(chunk, at, x, y, z, state);
    }

    /** Something of a test's own, where the player already is. */
    static void in(int x, int y, int z, BlockState state) {
        set((WorldChunk) MinecraftClient.getInstance().world.getChunkManager().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, true), new BlockPos.Mutable(), x, y, z, state);
    }

    private static void set(WorldChunk chunk, BlockPos.Mutable at, int x, int y, int z, BlockState state) {
        // Straight into it, as nothing should react.
        var section = chunk.getSection(chunk.getSectionIndex(y));
        BlockState old = section.setBlockState(x & 15, y & 15, z & 15, state, false);
        if (old != state) for (var map : chunk.getHeightmaps()) map.getValue().trackUpdate(x & 15, y, z & 15, state);
        if (!chunk.hasHeightmap(net.minecraft.world.Heightmap.Type.WORLD_SURFACE)) net.minecraft.world.Heightmap.populateHeightmaps(chunk, java.util.EnumSet.of(net.minecraft.world.Heightmap.Type.WORLD_SURFACE));
    }
}
