package com.studiobing.ophone;

import net.minecraft.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The exchange itself. The server knows nothing about it: both games open the same container, each puts in exactly what was promised, each looks at what
 * the other one has really put in, and only when both have said that it's right does each take the other's pile. Nobody has a hand in it, so there's no
 * moment where somebody could keep theirs.
 * <p>
 * Whoever isn't sure takes their own pile back. That's only done after asking, once the other one may already be taking it, and a pile that's gone means
 * that the trade went through. So however it ends, nobody ends up with both.
 */
final class Swap {
    /** The container, and what a player can do with it. */
    interface Table {
        /** Asks the server to open it. */
        void open();

        /** Whether it's open and what's in it is known. */
        boolean ready();

        /** How many places the container has. After those come the 36 of the player, in the order of the inventory. */
        int size();

        ItemStack at(int slot);

        void left(int slot);

        void right(int slot);

        /** Moves all of it to the other side. */
        void quick(int slot);

        void close();
    }

    enum Step {
        OPENING, PUTTING, CHECKING, WAITING, TAKING, BACK, DONE, FAILED;

        boolean over() {
            return this == DONE || this == FAILED;
        }
    }

    /** How it goes on without the server: what's told to the other phone, and what's written down in case the game ends. */
    interface Mate {
        void tell(String what);

        /** @param put whether something of this player's may be in the container from now on */
        void note(boolean put);

        /** Whether they're still on the server. */
        boolean there();
    }

    /** In ticks. A server that doesn't have oPhone passes on what phones tell each other only slowly. */
    private static final int OPENS = 160, AGAIN = 50, SETTLES = 8, SURE = 24, CHECKS = 400, WAITS = 400, ASKS = 120, TAKES = 80;
    private static final int CLICKS = 2;

    private final Table table;
    private final Mate mate;
    /** Whether this one says which places are used. */
    private final boolean leads;
    final List<ItemStack> give, get;
    private int[] mine = {}, theirs = {};
    Step step = Step.OPENING;
    /** Why it didn't work, for the texts. */
    @Nullable String why;
    /** Whether something of this player's is still in there. */
    boolean left;
    /** Whether something that belongs to the other one is still in there. */
    boolean behind;
    private int since, lost, opens;
    private boolean asked, sawIt, said, backs, backed, taken, robbed;
    /** Ticks until the next click, as servers don't like too many at once. */
    private int rest;
    private @Nullable String layout;

    Swap(Table table, Mate mate, boolean leads, List<ItemStack> give, List<ItemStack> get) {
        this.table = table;
        this.mate = mate;
        this.leads = leads;
        this.give = List.copyOf(give);
        this.get = List.copyOf(get);
    }

    /** How far it is, from 0 to 1. */
    float part() {
        return switch (step) {
            case OPENING -> 0.08F;
            case PUTTING -> 0.15F + 0.3F * done(mine, give) / Math.max(1, give.size());
            case CHECKING -> 0.55F;
            case WAITING -> 0.7F;
            case TAKING -> 0.85F;
            case DONE -> 1;
            case BACK, FAILED -> 0;
        };
    }

    // ---------------------------------------------------------------- what the other one says

    void hear(String word, String rest) {
        switch (word) {
            case "go" -> {
                if (!leads && layout == null) layout = rest;
            }
            case "seen" -> sawIt = true;
            case "done" -> taken = true;
            case "back" -> {
                backs = true;
                // They want to know whether it's gone already.
                if (step == Step.TAKING || step == Step.DONE) mate.tell("done");
            }
            default -> {
            }
        }
    }

    // ---------------------------------------------------------------- one after the other

    void tick() {
        if (step.over()) return;
        since++;
        if (!table.ready()) {
            opening();
            return;
        }
        lost = 0;
        switch (step) {
            case OPENING -> begin();
            case PUTTING -> put();
            case CHECKING -> check();
            case WAITING -> await();
            case TAKING -> take();
            case BACK -> back();
            default -> {
            }
        }
    }

    /** Nothing more can be done from here. */
    void stop() {
        if (step.over()) return;
        mate.tell("back");
        left = mine.length > 0 && step != Step.TAKING;
        why = "other";
        table.close();
        go(Step.FAILED);
    }

    private void go(Step next) {
        step = next;
        since = 0;
    }

    private void fail(String why) {
        this.why = this.why == null ? why : this.why;
        left = mine.length > 0 && done(mine, give) > 0;
        if (!left) mate.note(false);
        behind = theirs.length > 0 && table.ready() && !none(theirs);
        table.close();
        go(Step.FAILED);
    }

    /** It isn't open yet, or the server has closed it. */
    private void opening() {
        if (lost++ % AGAIN == 0) {
            if (opens++ > 4) {
                // What's in there can't be reached, so this can't say any more about it.
                if (step != Step.OPENING) mate.tell("back");
                left = step != Step.OPENING && step != Step.TAKING;
                why = why == null ? "open" : why;
                table.close();
                go(Step.FAILED);
                return;
            }
            table.open();
        }
        if (step == Step.OPENING && (since > OPENS || backs)) {
            mate.tell("back");
            fail(backs ? "other" : "open");
        }
    }

    private void begin() {
        if (backs) {
            fail("other");
            return;
        }
        if (leads) {
            List<Integer> free = new ArrayList<>();
            for (int i = 0; i < table.size(); i++) if (table.at(i).isEmpty()) free.add(i);
            if (free.size() < give.size() + get.size()) {
                mate.tell("back");
                fail("full");
                return;
            }
            mine = take(free, give.size());
            theirs = take(free, get.size());
            mate.tell("go " + bits(mine) + " " + bits(theirs));
        } else {
            if (layout == null) {
                if (since > OPENS) {
                    mate.tell("back");
                    fail("other");
                }
                return;
            }
            String[] two = layout.split(" ");
            theirs = slots(two.length > 0 ? two[0] : "");
            mine = slots(two.length > 1 ? two[1] : "");
            if (!fine()) {
                mine = theirs = new int[0];
                mate.tell("back");
                fail("full");
                return;
            }
        }
        if (mine.length > 0) mate.note(true);
        go(Step.PUTTING);
    }

    private static int[] take(List<Integer> free, int count) {
        int[] some = new int[count];
        for (int i = 0; i < count; i++) some[i] = free.removeFirst();
        return some;
    }

    /** Whether what the other one says about the places makes sense. */
    private boolean fine() {
        if (mine.length != give.size() || theirs.length != get.size()) return false;
        for (int one : theirs) {
            if (one >= table.size()) return false;
            for (int other : mine) if (one == other) return false;
        }
        for (int one : mine) if (one >= table.size() || !table.at(one).isEmpty()) return false;
        return true;
    }

    private static String bits(int[] slots) {
        long all = 0;
        for (int slot : slots) all |= 1L << slot;
        return Long.toHexString(all);
    }

    private static int[] slots(String bits) {
        try {
            long all = Long.parseUnsignedLong(bits, 16);
            int[] slots = new int[Long.bitCount(all)];
            for (int i = 0, at = 0; i < 64; i++) if ((all >> i & 1) == 1) slots[at++] = i;
            return slots;
        } catch (NumberFormatException e) {
            return new int[0];
        }
    }

    static boolean same(ItemStack one, ItemStack other) {
        return one.getCount() == other.getCount() && ItemStack.areItemsAndComponentsEqual(one, other);
    }

    private int done(int[] slots, List<ItemStack> all) {
        int count = 0;
        if (table.ready()) for (int i = 0; i < Math.min(slots.length, all.size()); i++) if (same(table.at(slots[i]), all.get(i))) count++;
        return count;
    }

    private boolean none(int[] slots) {
        for (int slot : slots) if (!table.at(slot).isEmpty()) return false;
        return true;
    }

    // ---------------------------------------------------------------- putting it in

    private void put() {
        if (backs) {
            go(Step.BACK);
            return;
        }
        if (rest-- > 0) return;
        while (true) {
            int next = -1;
            for (int i = 0; i < mine.length && next < 0; i++) if (!same(table.at(mine[i]), give.get(i))) next = i;
            if (next < 0) {
                go(Step.CHECKING);
                return;
            }
            int used = move(give.get(next), mine[next]);
            if (used == 0) {
                // It isn't in the inventory anymore, or something else is in its place.
                why = "gone";
                go(Step.BACK);
                return;
            }
            rest = used / CLICKS;
            if (rest > 0) return;
        }
    }

    /** Moves as much of it as one stack in the inventory has. @return how many clicks that took */
    private int move(ItemStack what, int to) {
        ItemStack there = table.at(to);
        int need = what.getCount() - there.getCount(), from = -1;
        if (need <= 0 || !there.isEmpty() && !ItemStack.areItemsAndComponentsEqual(there, what)) return 0;
        for (int i = table.size(); i < table.size() + 36; i++) {
            if (!ItemStack.areItemsAndComponentsEqual(table.at(i), what)) continue;
            // The one that's exactly right is best, then the smallest, so there's little left of it lying around.
            int count = table.at(i).getCount();
            if (from < 0 || count == need || table.at(from).getCount() != need && count < table.at(from).getCount()) from = i;
        }
        if (from < 0) return 0;
        int has = table.at(from).getCount();
        table.left(from);
        if (has <= need) {
            table.left(to);
            return 2;
        }
        if (need <= has / 2) {
            for (int i = 0; i < need; i++) table.right(to);
            table.left(from);
            return need + 2;
        }
        for (int i = 0; i < has - need; i++) table.right(from);
        table.left(to);
        return has - need + 2;
    }

    // ---------------------------------------------------------------- looking at it

    private void check() {
        if (backs) {
            go(Step.BACK);
            return;
        }
        // The server says no a moment later, if it does.
        if (since < SETTLES) return;
        if (done(mine, give) < give.size()) {
            why = "gone";
            go(Step.BACK);
            return;
        }
        if (done(theirs, get) == get.size()) {
            said = true;
            mate.tell("seen");
            go(sawIt ? Step.TAKING : Step.WAITING);
        } else if (since > CHECKS || !mate.there() && since > 40) {
            why = "other";
            go(Step.BACK);
        }
    }

    /** This one is sure. Now it depends on the other one. */
    private void await() {
        if (sawIt || taken || !give.isEmpty() && none(mine)) {
            go(Step.TAKING);
        } else if (backs || since > WAITS || !mate.there() && since > 40 || done(theirs, get) < get.size()) {
            why = "other";
            go(Step.BACK);
        }
    }

    private void take() {
        if (since == 1 && !get.isEmpty() && done(theirs, get) < get.size()) {
            // It was there, and now it isn't. Only somebody who's in the way does that.
            why = "other";
            if (!give.isEmpty() && none(mine)) fail("other");
            else {
                robbed = true;
                go(Step.BACK);
            }
            return;
        }
        if (none(theirs)) {
            // The game shows it right away, but only the server knows, and it may have closed the container just before.
            if (since < SURE) return;
            mate.note(false);
            mate.tell("done");
            behind = !none(mine);
            table.close();
            go(Step.DONE);
            return;
        }
        if (since % 20 == 1) for (int slot : theirs) if (!table.at(slot).isEmpty()) table.quick(slot);
        if (since > TAKES) {
            // What's in there now belongs to this player, and has to be fetched by hand.
            why = "room";
            left = true;
            mate.tell("done");
            table.close();
            go(Step.FAILED);
        }
    }

    // ---------------------------------------------------------------- and back again

    private void back() {
        if (!backed) {
            backed = true;
            mate.tell("back");
        }
        // They may be taking it right now.
        if (said && !asked) {
            if (!robbed && (taken || !give.isEmpty() && none(mine))) {
                why = null;
                go(Step.TAKING);
                return;
            }
            if (!backs && !robbed && since < ASKS) return;
            asked = true;
            since = 1;
        }
        if (since % 20 == 1) for (int i = 0; i < mine.length; i++) if (ItemStack.areItemsAndComponentsEqual(table.at(mine[i]), give.get(i))) table.quick(mine[i]);
        if (since >= SURE && none(mine) || since > TAKES) fail("other");
    }
}
