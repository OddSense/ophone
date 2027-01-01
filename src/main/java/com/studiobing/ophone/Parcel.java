package com.studiobing.ophone;

import com.mojang.serialization.DynamicOps;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/** Items as a line of text, with everything about them: names, enchantments, and what's in a shulker box. That's how the other phone knows what to expect. */
final class Parcel {
    static final String NONE = "-";
    /** How long one can be, so it still gets to another phone, and how much there may be in it. */
    static final int LONGEST = 4200, MOST = 27;
    private static final int WHOLE = 1 << 19;

    /** @return null if there's too much in it */
    static @Nullable String pack(List<ItemStack> all, DynamicOps<NbtElement> ops) {
        if (all.isEmpty()) return NONE;
        NbtCompound root = new NbtCompound();
        var list = ItemStack.CODEC.listOf().encodeStart(ops, all).result();
        if (list.isEmpty()) return null;
        root.put("i", list.get());
        Deflater most = new Deflater(Deflater.BEST_COMPRESSION, true);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes, most))) {
            NbtIo.writeCompound(root, out);
        } catch (IOException e) {
            return null;
        } finally {
            most.end();
        }
        String text = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
        return text.length() > LONGEST ? null : text;
    }

    /** @return null if it isn't one, because anybody can write anything */
    static @Nullable List<ItemStack> open(String text, DynamicOps<NbtElement> ops) {
        if (text.equals(NONE)) return List.of();
        if (text.length() > LONGEST) return null;
        Inflater inflater = new Inflater(true);
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(new InflaterInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(text)), inflater).readNBytes(WHOLE)))) {
            NbtElement list = NbtIo.readCompound(in, new NbtSizeTracker(WHOLE * 4L, 64)).get("i");
            if (list == null) return null;
            List<ItemStack> all = ItemStack.VALIDATED_CODEC.listOf().parse(ops, list).result().orElse(null);
            if (all == null || all.isEmpty() || all.size() > MOST) return null;
            for (ItemStack one : all) if (one.isEmpty() || one.getCount() > one.getMaxCount()) return null;
            return List.copyOf(all);
        } catch (IOException | RuntimeException e) {
            return null;
        } finally {
            inflater.end();
        }
    }

    /** Whether there's room for some items in an inventory once others have left it. */
    static boolean fits(List<ItemStack> bag, List<ItemStack> give, List<ItemStack> get) {
        List<ItemStack> all = new java.util.ArrayList<>(bag.stream().map(ItemStack::copy).toList());
        for (ItemStack one : give) take(all, one);
        for (ItemStack one : get) {
            int left = one.getCount();
            for (ItemStack there : all) if (left > 0 && ItemStack.areItemsAndComponentsEqual(there, one)) {
                int more = Math.min(left, there.getMaxCount() - there.getCount());
                there.increment(more);
                left -= more;
            }
            for (int i = 0; i < all.size() && left > 0; i++) if (all.get(i).isEmpty()) {
                int more = Math.min(left, one.getMaxCount());
                all.set(i, one.copyWithCount(more));
                left -= more;
            }
            if (left > 0) return false;
        }
        return true;
    }

    /** Whether all of it is in the inventory. */
    static boolean has(List<ItemStack> bag, List<ItemStack> give) {
        List<ItemStack> all = bag.stream().map(ItemStack::copy).toList();
        for (ItemStack one : give) if (take(all, one) > 0) return false;
        return true;
    }

    /** @return how many weren't there */
    private static int take(List<ItemStack> all, ItemStack what) {
        int left = what.getCount();
        for (ItemStack there : all) if (left > 0 && ItemStack.areItemsAndComponentsEqual(there, what)) {
            int some = Math.min(left, there.getCount());
            there.decrement(some);
            left -= some;
        }
        return left;
    }

    private Parcel() {
    }
}
