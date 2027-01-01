package com.studiobing.ophone;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.CocoaBlock;
import net.minecraft.block.CropBlock;
import net.minecraft.block.NetherWartBlock;
import net.minecraft.block.PitcherCropBlock;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The fields that the player has planted, and how much of each is ripe. The phone looks after them as long as the game knows what's there, and says once
 * when it's time for the harvest. Whoever stands in a field also sees it in the island.
 */
final class Fields {
    /** One kind of plant that grows close together. */
    static final class Field {
        String world = "", crop = "";
        /** Where all of it is, as the game packs a place into one number. */
        Set<Long> at = new HashSet<>();
        /** Whether the player already knows that it's ripe. */
        boolean told;
        /** How much of it was there at the last look, and how much of that was ripe. */
        transient int seen, ripe;
    }

    private static final class Saved {
        Map<String, List<Field>> worlds = new HashMap<>();
    }

    /** Fewer aren't a field, and nobody has more than that. */
    static final int LEAST = 6, MOST = 4000, LOOKS = 800;
    private static final int EVERY = 20, CLOSE = 3, FIELDS = 60;
    private final Goings goings;
    private final Path file;
    private @Nullable Saved saved;
    private @Nullable String place;
    private int ticks;
    private boolean changed;

    Fields(Goings goings, Path file) {
        this.goings = goings;
        this.file = file;
    }

    private Saved saved() {
        if (saved == null) {
            saved = Kept.read(file, Saved.class);
            if (saved == null) saved = new Saved();
            if (saved.worlds == null) saved.worlds = new HashMap<>();
            saved.worlds.values().removeIf(list -> list == null);
            for (List<Field> list : saved.worlds.values()) list.removeIf(one -> one == null || one.world == null || one.crop == null || one.at == null || one.at.contains(null));
        }
        return saved;
    }

    void enter(@Nullable Path world) {
        if (changed) save();
        place = world == null ? null : world.getFileName().toString();
        ticks = 0;
    }

    List<Field> all() {
        return place == null ? List.of() : saved().worlds.computeIfAbsent(place, key -> new ArrayList<>());
    }

    private void save() {
        changed = false;
        Saved now = saved();
        now.worlds.values().removeIf(List::isEmpty);
        Kept.write(file, now);
    }

    /** How ripe a plant is from 0 to 1, or less if it's something else. */
    static float ripe(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock crop) return (float) crop.getAge(state) / crop.getMaxAge();
        if (block instanceof NetherWartBlock) return state.get(NetherWartBlock.AGE) / 3F;
        if (block instanceof CocoaBlock) return state.get(CocoaBlock.AGE) / 2F;
        if (block instanceof SweetBerryBushBlock) return state.get(SweetBerryBushBlock.AGE) / 3F;
        if (block instanceof PitcherCropBlock) return state.get(PitcherCropBlock.HALF) == net.minecraft.block.enums.DoubleBlockHalf.LOWER ? state.get(PitcherCropBlock.AGE) / 4F : -1;
        return -1;
    }

    private static String name(BlockState state) {
        return Registries.BLOCK.getId(state.getBlock()).toString();
    }

    /** The player has just put something there. */
    void planted(ClientWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (place == null || ripe(state) < 0) return;
        String in = Atlas.name(world), crop = name(state);
        Field mine = null;
        for (Field one : List.copyOf(all())) {
            if (!one.world.equals(in) || !one.crop.equals(crop) || !near(one, pos)) continue;
            if (mine == null) mine = one;
            else {
                // What was planted now joins two fields.
                mine.at.addAll(one.at);
                all().remove(one);
            }
        }
        if (mine == null) {
            mine = new Field();
            mine.world = in;
            mine.crop = crop;
            all().add(mine);
            while (all().size() > FIELDS) all().removeFirst();
        }
        if (mine.at.size() < MOST) mine.at.add(pos.asLong());
        changed = true;
    }

    private static boolean near(Field field, BlockPos pos) {
        for (int x = -CLOSE; x <= CLOSE; x++) for (int y = -1; y <= 1; y++) for (int z = -CLOSE; z <= CLOSE; z++)
            if (field.at.contains(BlockPos.asLong(pos.getX() + x, pos.getY() + y, pos.getZ() + z))) return true;
        return false;
    }

    void tick(MinecraftClient client) {
        if (place == null || ticks++ % EVERY != 0) return;
        ClientWorld world = client.world;
        String in = Atlas.name(world);
        BlockPos me = client.player.getBlockPos();
        for (Field one : List.copyOf(all())) if (one.world.equals(in)) look(one, world);
        if (changed && ticks % (EVERY * 15) == 1) save();
        show(world, in, me);
    }

    private void look(Field field, ClientWorld world) {
        int seen = 0, ripe = 0;
        boolean all = true;
        for (var each = field.at.iterator(); each.hasNext(); ) {
            BlockPos pos = BlockPos.fromLong(each.next());
            if (world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4) == null) {
                all = false;
                continue;
            }
            BlockState state = world.getBlockState(pos);
            float part = ripe(state);
            if (part < 0 || !name(state).equals(field.crop)) {
                each.remove();
                changed = true;
                continue;
            }
            seen++;
            if (part >= 1) ripe++;
        }
        field.seen = seen;
        field.ripe = ripe;
        if (field.at.isEmpty()) {
            all().remove(field);
            return;
        }
        // A field that's only partly there can't be judged.
        if (!all || seen < LEAST) return;
        if (field.told && ripe < seen / 2) {
            field.told = false;
            changed = true;
        } else if (!field.told && ripe >= seen * 0.95F) {
            field.told = changed = true;
            BlockPos middle = middle(field);
            goings.post(Goings.Kind.FIELD, middle.toShortString(), title(field.crop), Canvas.say("goings.ripe", ripe), goings.show(title(field.crop), field.world, middle));
        }
    }

    private static BlockPos middle(Field field) {
        long x = 0, y = 0, z = 0;
        for (long one : field.at) {
            x += BlockPos.unpackLongX(one);
            y += BlockPos.unpackLongY(one);
            z += BlockPos.unpackLongZ(one);
        }
        int count = field.at.size();
        return new BlockPos(Math.round((float) x / count), Math.round((float) y / count), Math.round((float) z / count));
    }

    private static String title(String crop) {
        return Noise.word("block", crop);
    }

    // ---------------------------------------------------------------- the one that the player stands in

    private void show(ClientWorld world, String in, BlockPos me) {
        Going live = goings.of(Goings.Kind.FIELD);
        live.rows = List.of();
        BlockPos first = null;
        for (int far = 0; far <= 2 && first == null; far++) for (int x = -far; x <= far && first == null; x++) for (int z = -far; z <= far && first == null; z++) for (int y = 1; y >= -1 && first == null; y--)
            if (ripe(world.getBlockState(me.add(x, y, z))) >= 0) first = me.add(x, y, z);
        if (first == null) return;
        BlockState plant = world.getBlockState(first);
        String crop = name(plant);
        // Somebody else's field isn't watched, but whoever stands in it can see how it's doing.
        Set<Long> all = new HashSet<>(Set.of(first.asLong()));
        Deque<BlockPos> next = new ArrayDeque<>(List.of(first));
        for (Field one : all()) if (one.world.equals(in) && one.crop.equals(crop) && one.at.contains(first.asLong())) all.addAll(one.at);
        int seen = 0, ripe = 0, most = all.size() + LOOKS;
        while (!next.isEmpty() && all.size() < most) {
            BlockPos at = next.poll();
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = -1; y <= 1; y++) {
                BlockPos beside = at.add(x, y, z);
                if (!all.contains(beside.asLong()) && world.getBlockState(beside).isOf(plant.getBlock()) && all.add(beside.asLong())) next.add(beside);
            }
        }
        for (long one : all) {
            float part = ripe(world.getBlockState(BlockPos.fromLong(one)));
            if (part < 0) continue;
            seen++;
            if (part >= 1) ripe++;
        }
        if (seen < LEAST) return;
        ItemStack shows = switch (crop) {
            case "minecraft:wheat" -> new ItemStack(net.minecraft.item.Items.WHEAT);
            case "minecraft:beetroots" -> new ItemStack(net.minecraft.item.Items.BEETROOT);
            default -> plant.getPickStack(world, first, false);
        };
        Goings.Kind kind = Goings.Kind.FIELD;
        live.rows = List.of(new Going.Row(kind.mark, kind.color, shows.isEmpty() ? null : shows, null, title(crop), Canvas.say("goings.ripe_of", ripe, seen), ripe * 100 / seen + "%", "", (float) ripe / seen));
        BlockPos at = first;
        live.tap = goings.show(title(crop), in, at);
    }
}
