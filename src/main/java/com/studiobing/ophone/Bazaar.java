package com.studiobing.ophone;

import com.mojang.serialization.DynamicOps;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.CopperChestBlock;
import net.minecraft.block.HopperBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The real world for {@link Trades}: which containers there are, and whether everything's right for a trade in one of them. */
final class Bazaar implements Trades.Market {
    /** Nobody else may be this close to it, or they could just take what's in there. Containers farther away than the second can't be chosen. */
    private static final double CROWD = 6, NEAR = 10;
    private static final int GOLEMS = 24;

    private final Phone phone;
    private final MinecraftClient client = MinecraftClient.getInstance();
    private List<Trades.Spot> near = List.of();
    private long looked;

    Bazaar(Phone phone) {
        this.phone = phone;
    }

    static boolean holds(BlockState state) {
        Block block = state.getBlock();
        return block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock;
    }

    /** The other half of a large chest, or null. */
    private static @Nullable BlockPos half(BlockPos pos, BlockState state) {
        return state.getBlock() instanceof ChestBlock && state.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE ? pos.offset(ChestBlock.getFacing(state)) : null;
    }

    private static Trades.Spot spot(ClientWorld world, BlockPos pos, BlockState state) {
        // Both halves are the same chest, whichever of them somebody has picked.
        BlockPos half = half(pos, state);
        if (half != null && holds(world.getBlockState(half)) && half.compareTo(pos) < 0) pos = half;
        return new Trades.Spot(Atlas.name(world), pos.toImmutable(), state.getBlock().getName().getString(), new ItemStack(state.getBlock()));
    }

    @Override
    public String me() {
        return client.getSession().getUsername();
    }

    @Override
    public boolean reaches(String player) {
        return phone.lines.reaches(player);
    }

    @Override
    public List<Trades.Spot> near() {
        ClientPlayerEntity player = client.player;
        ClientWorld world = client.world;
        long now = System.currentTimeMillis();
        if (player == null || world == null) return List.of();
        if (now - looked < 700) return near;
        looked = now;
        List<Trades.Spot> all = new ArrayList<>();
        Vec3d eyes = player.getEyePos();
        for (BlockPos pos : BlockPos.iterateOutwards(player.getBlockPos().up(), (int) NEAR, 5, (int) NEAR)) {
            BlockState state = world.getBlockState(pos);
            if (!holds(state) || pos.getSquaredDistance(eyes) > NEAR * NEAR) continue;
            Trades.Spot spot = spot(world, pos, state);
            // One behind a wall is nobody's business.
            if (all.stream().noneMatch(one -> one.at().equals(spot.at())) && Crate.sees(player, pos) != null) all.add(spot);
        }
        BlockPos aim = client.crosshairTarget instanceof BlockHitResult hit ? hit.getBlockPos() : null;
        BlockPos other = aim == null ? null : half(aim, world.getBlockState(aim));
        all.sort(Comparator.comparingDouble(one -> one.pos().equals(aim) || one.pos().equals(other) ? -1 : one.pos().getSquaredDistance(eyes)));
        return near = List.copyOf(all.subList(0, Math.min(12, all.size())));
    }

    @Override
    public Trades.@Nullable Spot spot(String map, BlockPos pos) {
        ClientWorld world = client.world;
        if (world == null || !map.matches("[a-z0-9_.:/-]{3,100}") || Math.abs((long) pos.getX()) > 30_000_000 || Math.abs((long) pos.getZ()) > 30_000_000 || Math.abs((long) pos.getY()) > 5000) return null;
        if (map.equals(Atlas.name(world)) && world.isPosLoaded(pos)) {
            BlockState state = world.getBlockState(pos);
            return holds(state) ? new Trades.Spot(map, pos, state.getBlock().getName().getString(), new ItemStack(state.getBlock())) : null;
        }
        return new Trades.Spot(map, pos, Canvas.say("trade_container"), ItemStack.EMPTY);
    }

    @Override
    public @Nullable String trouble(Trades.Deal deal) {
        ClientPlayerEntity player = client.player;
        ClientWorld world = client.world;
        Trades.Spot place = deal.place;
        if (player == null || world == null || place == null) return "trade_no_place";
        if (!place.map().equals(Atlas.name(world)) || !world.isPosLoaded(place.pos())) return "trade_far";
        BlockPos pos = place.pos();
        BlockState state = world.getBlockState(pos);
        if (!holds(state)) return "trade_no_container";
        BlockPos half = half(pos, state);
        if (far(player, pos, half) > player.getBlockInteractionRange() - 0.3) return "trade_far";
        if (Crate.sees(player, pos) == null) return "trade_unseen";
        AbstractClientPlayerEntity other = null;
        boolean crowd = false;
        for (AbstractClientPlayerEntity one : world.getPlayers()) {
            if (one == player || one.isSpectator()) continue;
            if (one.getGameProfile().name().equals(deal.with)) other = one;
            // Nobody learns this way that somebody is hiding.
            else if (!one.isInvisible() && far(one, pos, half) < CROWD) crowd = true;
        }
        if (other == null || far(other, pos, half) > 5) return "trade_they_far";
        if (crowd) return "trade_crowd";
        if (state.getBlock() instanceof ChestBlock && (ChestBlock.isChestBlocked(world, pos) || half != null && ChestBlock.isChestBlocked(world, half))) return "trade_blocked";
        if (drains(world, pos) || half != null && drains(world, half)) return "trade_hopper";
        if (state.getBlock() instanceof CopperChestBlock && !world.getEntitiesByType(EntityType.COPPER_GOLEM, new Box(pos).expand(GOLEMS, 8, GOLEMS), Entity::isAlive).isEmpty()) return "trade_golem";
        if (state.getBlock() instanceof ShulkerBoxBlock && (boxed(deal.give) || boxed(deal.get))) return "trade_boxed";
        List<ItemStack> bag = bag();
        if (!Parcel.has(bag, deal.give)) return "trade_missing";
        return Parcel.fits(bag, deal.give, deal.get) ? null : "trade_room";
    }

    private static double far(Entity one, BlockPos pos, @Nullable BlockPos half) {
        double far = Math.sqrt(new Box(pos).squaredMagnitude(one.getEyePos()));
        return half == null ? far : Math.min(far, Math.sqrt(new Box(half).squaredMagnitude(one.getEyePos())));
    }

    private static boolean boxed(List<ItemStack> all) {
        return all.stream().anyMatch(one -> !one.getItem().canBeNested() || one.getItem() instanceof BlockItem item && item.getBlock() instanceof ShulkerBoxBlock);
    }

    /** Whether something would pull the items out from below. */
    private static boolean drains(ClientWorld world, BlockPos pos) {
        return world.getBlockState(pos.down()).getBlock() instanceof HopperBlock
            || !world.getEntitiesByType(EntityType.HOPPER_MINECART, new Box(pos.down()).expand(0.6, 0.5, 0.6), Entity::isAlive).isEmpty();
    }

    @Override
    public List<ItemStack> bag() {
        if (client.player == null) return List.of();
        List<ItemStack> all = new ArrayList<>(36);
        for (int i = 0; i < 36; i++) all.add(client.player.getInventory().getStack(i));
        return all;
    }

    @Override
    public Swap.Table table(BlockPos pos) {
        BlockState state = client.world.getBlockState(pos);
        BlockPos half = half(pos, state);
        // Half of a large one can be left over after commands or explosions.
        return new Crate(pos, half != null && client.world.getBlockState(half).isOf(state.getBlock()) ? 54 : 27);
    }

    @Override
    public boolean same(Trades.Spot spot, BlockPos pos) {
        ClientWorld world = client.world;
        return world != null && spot.map().equals(Atlas.name(world)) && (spot.pos().equals(pos) || spot.pos().equals(half(pos, world.getBlockState(pos))));
    }

    @Override
    public @Nullable DynamicOps<NbtElement> ops() {
        return client.world == null ? null : client.world.getRegistryManager().getOps(NbtOps.INSTANCE);
    }

    @Override
    public boolean looks(Trades.Deal deal) {
        return phone.up() && !phone.locked() && phone.page() instanceof WalletPage page && page.shows(deal);
    }

    @Override
    public void still() {
        KeyBinding.unpressAll();
    }
}
