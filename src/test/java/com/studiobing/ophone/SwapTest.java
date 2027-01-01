package com.studiobing.ophone;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two games and a server between them that knows nothing about trades. Everything takes its time, like on a real one: clicks and what the server says
 * about them are on their way for a while, and so is what the phones tell each other.
 */
class SwapTest {
    @BeforeAll
    static void game() {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
    }

    private record Later(int at, Runnable what) {
    }

    /** The server's side, and the clock. */
    static final class Server {
        final ItemStack[] box = new ItemStack[27];
        final Random random;
        final List<Later> later = new ArrayList<>();
        final Side[] sides = new Side[2];
        int now, lag, talk;

        Server(Random random, int lag, int talk) {
            this.random = random;
            this.lag = lag;
            this.talk = talk;
            Arrays.fill(box, ItemStack.EMPTY);
        }

        /** In order, like a connection. */
        void in(Side of, Runnable what) {
            of.last = Math.max(of.last, now + random.nextInt(lag + 1));
            later.add(new Later(of.last, what));
        }

        void out(Side of, Runnable what) {
            of.lastOut = Math.max(of.lastOut, now + random.nextInt(lag + 1));
            later.add(new Later(of.lastOut, what));
        }

        void tick() {
            now++;
            for (Side side : sides) if (!side.quit && side.swap != null) side.swap.tick();
            for (int i = 0; i < later.size(); i++) if (later.get(i).at <= now) {
                later.remove(i--).what.run();
            }
            for (Side side : sides) if (side.open) side.tellChanges();
        }
    }

    static final class Side implements Swap.Table, Swap.Mate {
        final Server server;
        final int me;
        /** What the server has, what it thinks the game shows, and what the game shows. */
        final ItemStack[] bag = new ItemStack[36], known = new ItemStack[63], view = new ItemStack[63];
        ItemStack cursor = ItemStack.EMPTY, held = ItemStack.EMPTY;
        boolean open, shown, quit, noted, refuses;
        int last, lastOut, lastTalk, clicks, most;
        Swap swap;

        Side(Server server, int me) {
            this.server = server;
            this.me = me;
            Arrays.fill(bag, ItemStack.EMPTY);
            Arrays.fill(view, ItemStack.EMPTY);
        }

        ItemStack real(int slot) {
            return slot < 27 ? server.box[slot] : bag[slot - 27];
        }

        void real(int slot, ItemStack to) {
            if (slot < 27) server.box[slot] = to;
            else bag[slot - 27] = to;
        }

        void tellChanges() {
            for (int i = 0; i < 63; i++) if (!ItemStack.areEqual(known[i], real(i))) {
                ItemStack now = real(i).copy();
                known[i] = now.copy();
                int slot = i;
                server.out(this, () -> {
                    if (shown) view[slot] = now;
                });
            }
        }

        @Override
        public void open() {
            if (refuses) return;
            server.in(this, () -> {
                open = true;
                ItemStack[] all = new ItemStack[63];
                for (int i = 0; i < 63; i++) {
                    all[i] = real(i).copy();
                    known[i] = real(i).copy();
                }
                server.out(this, () -> {
                    for (int i = 0; i < 63; i++) view[i] = all[i];
                    shown = true;
                });
            });
        }

        void shut() {
            open = false;
            server.out(this, () -> shown = false);
        }

        @Override
        public boolean ready() {
            return shown;
        }

        @Override
        public int size() {
            return 27;
        }

        @Override
        public ItemStack at(int slot) {
            return view[slot];
        }

        /** Runs the same click in the game and later on the server. */
        private void click(int slot, int kind) {
            clicks++;
            held = apply(view, slot, kind, held);
            ItemStack[] says = new ItemStack[63];
            for (int i = 0; i < 63; i++) says[i] = view[i].copy();
            server.in(this, () -> {
                if (!open) return;
                ItemStack[] all = new ItemStack[63];
                for (int i = 0; i < 63; i++) all[i] = real(i);
                cursor = apply(all, slot, kind, cursor);
                for (int i = 0; i < 63; i++) real(i, all[i]);
                // The server believes the game about what it shows after its own click.
                for (int i = 0; i < 63; i++) if (i == slot || i >= 27) known[i] = says[i];
            });
        }

        private static ItemStack apply(ItemStack[] all, int slot, int kind, ItemStack hand) {
            ItemStack there = all[slot];
            if (kind == 2) {
                if (there.isEmpty()) return hand;
                ItemStack left = there.copy();
                int from = slot < 27 ? 27 : 0, to = slot < 27 ? 63 : 27;
                for (int i = from; i < to && !left.isEmpty(); i++) if (ItemStack.areItemsAndComponentsEqual(all[i], left)) {
                    int more = Math.min(left.getCount(), all[i].getMaxCount() - all[i].getCount());
                    if (more > 0) {
                        all[i] = all[i].copyWithCount(all[i].getCount() + more);
                        left.decrement(more);
                    }
                }
                for (int i = from; i < to && !left.isEmpty(); i++) if (all[i].isEmpty()) {
                    all[i] = left.copy();
                    left = ItemStack.EMPTY;
                }
                all[slot] = left;
                return hand;
            }
            if (hand.isEmpty()) {
                if (there.isEmpty()) return hand;
                int take = kind == 0 ? there.getCount() : (there.getCount() + 1) / 2;
                ItemStack mine = there.copyWithCount(take);
                all[slot] = take == there.getCount() ? ItemStack.EMPTY : there.copyWithCount(there.getCount() - take);
                return mine;
            }
            int put = kind == 0 ? hand.getCount() : 1;
            if (there.isEmpty()) all[slot] = hand.copyWithCount(put);
            else if (ItemStack.areItemsAndComponentsEqual(there, hand)) {
                put = Math.min(put, there.getMaxCount() - there.getCount());
                all[slot] = there.copyWithCount(there.getCount() + put);
            } else {
                all[slot] = hand;
                return there;
            }
            return put == hand.getCount() ? ItemStack.EMPTY : hand.copyWithCount(hand.getCount() - put);
        }

        @Override
        public void left(int slot) {
            click(slot, 0);
        }

        @Override
        public void right(int slot) {
            click(slot, 1);
        }

        @Override
        public void quick(int slot) {
            click(slot, 2);
        }

        @Override
        public void close() {
            shown = false;
            server.in(this, () -> open = false);
        }

        @Override
        public void tell(String what) {
            Side other = server.sides[1 - me];
            lastTalk = Math.max(lastTalk, server.now + 1 + server.random.nextInt(server.talk + 1));
            String[] two = what.split(" ", 2);
            server.later.add(new Later(lastTalk, () -> {
                if (!other.quit) other.swap.hear(two[0], two.length < 2 ? "" : two[1]);
            }));
        }

        @Override
        public void note(boolean put) {
            noted = put;
        }

        @Override
        public boolean there() {
            return !server.sides[1 - me].quit;
        }

        int has(Item item) {
            int count = cursor.isOf(item) ? cursor.getCount() : 0;
            for (ItemStack one : bag) if (one.isOf(item)) count += one.getCount();
            return count;
        }

        void leave() {
            quit = true;
            open = false;
            // What's on the cursor goes back.
            if (!cursor.isEmpty()) for (int i = 0; i < 36; i++) if (bag[i].isEmpty()) {
                bag[i] = cursor;
                cursor = ItemStack.EMPTY;
            }
        }
    }

    private static int boxed(Server server, Item item) {
        return Stream.of(server.box).filter(one -> one.isOf(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** Puts items into the inventories in odd parts, and starts. */
    private static Server fresh(Random random, int lag, int talk, int diamonds, int emeralds) {
        Server server = new Server(random, lag, talk);
        for (int i = 0; i < 2; i++) server.sides[i] = new Side(server, i);
        Item[] kinds = {Items.DIAMOND, Items.EMERALD};
        int[] counts = {diamonds, emeralds};
        List<List<ItemStack>> piles = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            int left = 100;
            for (int at = 0; left > 0; at += 1 + random.nextInt(3)) {
                int some = Math.min(left, 1 + random.nextInt(64));
                server.sides[i].bag[at] = new ItemStack(kinds[i], some);
                left -= some;
            }
            List<ItemStack> pile = new ArrayList<>();
            for (int all = counts[i]; all > 0; all -= 64) pile.add(new ItemStack(kinds[i], Math.min(64, all)));
            piles.add(pile);
        }
        for (int i = 0; i < 3; i++) server.box[random.nextInt(27)] = new ItemStack(Items.DIRT, 5);
        for (int i = 0; i < 2; i++) server.sides[i].swap = new Swap(server.sides[i], server.sides[i], i == 0, piles.get(i), piles.get(1 - i));
        return server;
    }

    private static void run(Server server, int ticks) {
        for (int i = 0; i < ticks; i++) {
            server.tick();
            boolean over = true;
            for (Side side : server.sides) over &= side.quit || side.swap.step.over();
            if (over && server.later.isEmpty()) break;
        }
        for (int i = 0; i < 100; i++) server.tick();
    }

    private static void whole(Server server, String what) {
        for (Item item : new Item[]{Items.DIAMOND, Items.EMERALD})
            assertEquals(100, server.sides[0].has(item) + server.sides[1].has(item) + boxed(server, item), what + ": " + item + " got lost or doubled");
    }

    @Test
    void works() {
        for (int seed = 0; seed < 1500; seed++) {
            Random random = new Random(seed);
            int diamonds = random.nextInt(101), emeralds = random.nextInt(101);
            Server server = fresh(random, random.nextInt(8), random.nextInt(45), diamonds, emeralds);
            run(server, 3000);
            String what = "seed " + seed + " " + diamonds + "/" + emeralds + " " + server.sides[0].swap.step + " " + server.sides[0].swap.why + " " + server.sides[1].swap.step + " " + server.sides[1].swap.why;
            whole(server, what);
            assertEquals(Swap.Step.DONE, server.sides[0].swap.step, what);
            assertEquals(Swap.Step.DONE, server.sides[1].swap.step, what);
            assertEquals(emeralds, server.sides[0].has(Items.EMERALD), what);
            assertEquals(diamonds, server.sides[1].has(Items.DIAMOND), what);
            assertEquals(0, boxed(server, Items.DIAMOND) + boxed(server, Items.EMERALD), what);
            assertFalse(server.sides[0].noted || server.sides[1].noted, what);
        }
    }

    /** Whoever's game ends in the middle of it: the other one never has both. */
    @Test
    void quits() {
        int went = 0, back = 0, left = 0;
        for (int seed = 0; seed < 3000; seed++) {
            Random random = new Random(seed);
            int diamonds = 1 + random.nextInt(100), emeralds = 1 + random.nextInt(100);
            Server server = fresh(random, random.nextInt(8), random.nextInt(45), diamonds, emeralds);
            int who = random.nextInt(2), when = 1 + random.nextInt(160);
            for (int i = 0; i < when; i++) server.tick();
            boolean noted = server.sides[who].noted;
            server.sides[who].leave();
            run(server, 3000);
            String what = "seed " + seed + " quits " + who + " at " + when + ", the other: " + server.sides[1 - who].swap.step;
            whole(server, what);
            Item mine = who == 0 ? Items.EMERALD : Items.DIAMOND, theirs = who == 0 ? Items.DIAMOND : Items.EMERALD;
            Side stays = server.sides[1 - who];
            assertTrue(stays.swap.step.over(), what);
            int kept = stays.has(mine), got = stays.has(theirs);
            assertFalse(kept == 100 && got > 0, what + " has both");
            // What the one who's gone has given is only gone for good if something's there for it.
            int given = who == 0 ? diamonds : emeralds;
            if (got > 0) {
                assertEquals(given, got, what);
                went++;
            } else back++;
            if (boxed(server, theirs) > 0) {
                assertTrue(noted, what + " doesn't know that something's left");
                left++;
            }
        }
        System.out.println("quits: went through " + went + ", went back " + back + ", something left inside for the one who's gone " + left);
        assertTrue(went > 100 && back > 100);
    }

    /** Somebody with other plans takes things out, closes the container, or doesn't put in what they've promised. */
    @Test
    void cheats() {
        int done = 0;
        for (int seed = 0; seed < 3000; seed++) {
            Random random = new Random(seed);
            int diamonds = 1 + random.nextInt(100), emeralds = 1 + random.nextInt(100);
            Server server = fresh(random, random.nextInt(8), random.nextInt(45), diamonds, emeralds);
            int kind = random.nextInt(4), when = 5 + random.nextInt(200);
            Side bad = server.sides[random.nextInt(2)], good = server.sides[1 - bad.me];
            // Fewer than promised, which only they know.
            if (kind == 0) for (int i = 0; i < 36; i++) if (!bad.bag[i].isEmpty()) bad.bag[i] = new ItemStack(Items.DIRT, bad.bag[i].getCount());
            if (kind == 3) bad.refuses = true;
            for (int i = 0; i < when; i++) server.tick();
            if (kind == 1) for (Side side : server.sides) side.shut();
            // A third one takes a stack.
            boolean stolen = false;
            if (kind == 2) for (int i = 0; i < 27; i++) if (!stolen && !server.box[i].isEmpty() && !server.box[i].isOf(Items.DIRT)) {
                server.box[i] = ItemStack.EMPTY;
                stolen = true;
            }
            run(server, 3000);
            String what = "seed " + seed + " kind " + kind + " at " + when + " " + good.swap.step + "/" + bad.swap.step;
            Item own = good.me == 0 ? Items.DIAMOND : Items.EMERALD, other = good.me == 0 ? Items.EMERALD : Items.DIAMOND;
            if (kind != 2 && kind != 0) whole(server, what);
            assertTrue(good.swap.step.over() && bad.swap.step.over(), what);
            if (kind == 0 || kind == 3) {
                assertEquals(100, good.has(own), what + " lost something for nothing");
                assertEquals(0, good.has(other), what);
            }
            if (kind == 1) {
                // Opened again, and it goes on.
                boolean both = good.has(own) == 100 && good.has(other) > 0;
                assertFalse(both, what);
                if (good.swap.step == Swap.Step.DONE) {
                    done++;
                    assertEquals(good.me == 0 ? emeralds : diamonds, good.has(other), what);
                }
            }
        }
        System.out.println("cheats: closed in the middle and still done " + done);
        assertTrue(done > 300);
    }

    /** Not more clicks at once than a server puts up with. */
    @Test
    void slowly() {
        Random random = new Random(3);
        Server server = fresh(random, 0, 0, 0, 0);
        Side one = server.sides[0], two = server.sides[1];
        List<ItemStack> give = new ArrayList<>();
        Arrays.fill(server.box, ItemStack.EMPTY);
        // Many halves of stacks, which takes the most clicks there can be.
        for (int i = 0; i < 24; i++) {
            ItemStack all = new ItemStack(Items.PAPER, 64);
            all.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME, net.minecraft.text.Text.literal("Page " + i));
            one.bag[i] = all;
            give.add(all.copyWithCount(31));
        }
        one.swap = new Swap(one, one, true, give, List.of());
        two.swap = new Swap(two, two, false, List.of(), give);
        int before = 0, week = 0;
        List<Integer> each = new ArrayList<>();
        for (int i = 0; i < 2000 && !two.swap.step.over(); i++) {
            server.tick();
            each.add(one.clicks - before);
            before = one.clicks;
        }
        for (int i = 0; i + 140 < each.size(); i += 5) week = Math.max(week, each.subList(i, i + 140).stream().mapToInt(n -> n).sum());
        assertEquals(Swap.Step.DONE, two.swap.step);
        assertEquals(24 * 31, two.has(Items.PAPER));
        // Common servers send somebody away who does more than 500 things in 7 seconds.
        assertTrue(week < 330, "clicks in 7 seconds: " + week);
        System.out.println("slowly: " + one.clicks + " clicks in " + each.size() + " ticks, at most " + week + " in 7 seconds");
    }
}
