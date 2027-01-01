package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.jspecify.annotations.Nullable;

/**
 * A real container for a {@link Swap}, used the way a player does: turning to it, opening it, and clicking. The server can't tell the difference, so it
 * needs nothing for it. Its menu never comes up, because {@link Trades} catches that.
 */
final class Crate implements Swap.Table {
    private final MinecraftClient client = MinecraftClient.getInstance();
    private final BlockPos pos;
    private @Nullable ScreenHandler open;
    /** Where the container's places and the player's are in its menu. */
    private int[] slots = {};
    private int size;
    /** How many places it has. Some servers answer with a menu of their own, and nothing may ever go into that. */
    private final int places;

    Crate(BlockPos pos, int places) {
        this.pos = pos;
        this.places = places;
    }

    /** Where to look at it, or null if something is in front of it. */
    static @Nullable BlockHitResult sees(ClientPlayerEntity player, BlockPos pos) {
        Vec3d eyes = player.getEyePos();
        var world = player.getEntityWorld();
        var shape = world.getBlockState(pos).getOutlineShape(world, pos);
        Vec3d middle = shape.isEmpty() ? Vec3d.ofCenter(pos) : shape.getBoundingBox().getCenter().add(Vec3d.of(pos));
        // Its middle first, then a little to every side.
        for (int i = 0; i < 7; i++) {
            Vec3d to = i == 0 ? middle : middle.add(Vec3d.of(Direction.values()[i - 1].getVector()).multiply(0.36));
            Vec3d past = to.add(to.subtract(eyes).normalize().multiply(0.6));
            BlockHitResult hit = world.raycast(new RaycastContext(eyes, past, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, player));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) return hit;
        }
        return null;
    }

    @Override
    public void open() {
        ClientPlayerEntity player = client.player;
        if (player == null || client.interactionManager == null) return;
        if (player.currentScreenHandler != player.playerScreenHandler) shut(player);
        open = null;
        BlockHitResult hit = sees(player, pos);
        if (hit == null) return;
        Vec3d way = hit.getPos().subtract(player.getEyePos());
        player.setYaw((float) (MathHelper.atan2(way.z, way.x) * MathHelper.DEGREES_PER_RADIAN) - 90);
        player.setPitch((float) -(MathHelper.atan2(way.y, Math.sqrt(way.x * way.x + way.z * way.z)) * MathHelper.DEGREES_PER_RADIAN));
        client.interactionManager.interactBlock(player, Hand.MAIN_HAND, hit);
        player.swingHand(Hand.MAIN_HAND);
    }

    @Override
    public boolean ready() {
        ClientPlayerEntity player = client.player;
        if (player == null) return false;
        ScreenHandler now = player.currentScreenHandler;
        if (now == player.playerScreenHandler || !(now instanceof GenericContainerScreenHandler || now instanceof ShulkerBoxScreenHandler)) return false;
        if (now == open) return true;
        // What's in it comes right after it has opened, and every such message counts up.
        if (now.getRevision() == 0) return false;
        PlayerInventory bag = player.getInventory();
        size = (int) now.slots.stream().filter(slot -> slot.inventory != bag).count();
        if (size != places) return false;
        slots = new int[size + 36];
        int next = 0;
        for (Slot slot : now.slots) {
            if (slot.inventory != bag) slots[next++] = slot.id;
            else if (slot.getIndex() < 36) slots[size + slot.getIndex()] = slot.id;
        }
        open = now;
        return true;
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public ItemStack at(int slot) {
        return open == null || slot >= slots.length ? ItemStack.EMPTY : open.getSlot(slots[slot]).getStack();
    }

    private void click(int slot, int button, SlotActionType how) {
        if (open != null && client.player != null && client.interactionManager != null && client.player.currentScreenHandler == open)
            client.interactionManager.clickSlot(open.syncId, slots[slot], button, how, client.player);
    }

    @Override
    public void left(int slot) {
        click(slot, 0, SlotActionType.PICKUP);
    }

    @Override
    public void right(int slot) {
        click(slot, 1, SlotActionType.PICKUP);
    }

    @Override
    public void quick(int slot) {
        click(slot, 0, SlotActionType.QUICK_MOVE);
    }

    @Override
    public void close() {
        if (client.player != null && client.player.currentScreenHandler != client.player.playerScreenHandler) shut(client.player);
        open = null;
    }

    /** The same as closing its menu, but the phone stays in front. */
    private void shut(ClientPlayerEntity player) {
        client.getNetworkHandler().sendPacket(new CloseHandledScreenC2SPacket(player.currentScreenHandler.syncId));
        player.currentScreenHandler = player.playerScreenHandler;
    }
}
