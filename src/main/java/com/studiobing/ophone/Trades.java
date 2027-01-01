package com.studiobing.ophone;

import com.mojang.serialization.DynamicOps;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtElement;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Trades between two players on the same server, which doesn't need to know about it. Both phones agree on a container and on what goes over, and any
 * change takes back what both have said yes to. Once both have authorized it, the games do the rest on their own in a {@link Swap}, and nobody can stop,
 * change or keep anything on the way.
 */
final class Trades {
    static final String TOPIC = "Trade";
    private static final int ALL = 8, PAST = 60, ANSWERS = 120_000, SAYS = 700, ENDS = 45_000, LOCKED = 600_000, SOON = 60_000;

    /** A container that both of them use. */
    record Spot(String map, BlockPos pos, String name, ItemStack look) {
        String at() {
            return map + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
        }

        Places.Place place() {
            return new Places.Place(name, map, pos.getX(), pos.getZ(), pos.getY());
        }
    }

    enum Stage {
        /** This player has asked, or was asked. */
        ASKING, ASKED, OPEN, RUNS, DONE, ENDED;

        boolean over() {
            return this == DONE || this == ENDED;
        }
    }

    /** The world around the player, so that a test can have its own. */
    interface Market {
        String me();

        /** Whether that player is on the server with a phone. */
        boolean reaches(String player);

        /** The containers close by, the one that's looked at first. */
        List<Spot> near();

        @Nullable Spot spot(String map, BlockPos pos);

        /** What's in the way of it right now, as the key of a text, or null. */
        @Nullable String trouble(Deal deal);

        /** The 36 places of the inventory. */
        List<ItemStack> bag();

        Swap.Table table(BlockPos pos);

        @Nullable DynamicOps<NbtElement> ops();

        /** Whether the player is looking at this trade on the phone. */
        boolean looks(Deal deal);

        /** Nobody's hands are on the keys while the game trades on its own. */
        void still();

        /** Whether that's part of the same container in the player's world. */
        boolean same(Spot spot, BlockPos pos);
    }

    final class Deal {
        final String id, with;
        /** Whether it was this player's idea. That one also leads later. */
        final boolean mine;
        Stage stage;
        long since = System.currentTimeMillis();
        @Nullable Spot place;
        List<ItemStack> give = List.of(), get = List.of();
        String gives = Parcel.NONE, gets = Parcel.NONE;
        /** Counts what has changed, so nobody says yes to something that's old already. */
        int placed, giveNumber, getNumber;
        boolean yes, theirYes, pays, theirPay;
        /** What the other phone has said about the exchange before this one has even heard that it starts. */
        private final List<String[]> early = new ArrayList<>();
        /** Something has come that this phone can't read. */
        boolean strange;
        /** When the other phone has to be told about what's been picked. */
        private long say;
        @Nullable Swap swap;
        /** Why it's over, or what went wrong with the last try. */
        @Nullable String why;

        Deal(String id, String with, boolean mine, Stage stage) {
            this.id = id;
            this.with = with;
            this.mine = mine;
            this.stage = stage;
        }

        private void changed() {
            yes = theirYes = pays = theirPay = false;
            early.clear();
        }

        /** What both have to have the same of, or it doesn't start. */
        private String seal() {
            String all = id + "|" + (mine ? gives + "|" + gets : gets + "|" + gives) + "|" + (place == null ? "" : place.at());
            try {
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(all.getBytes(StandardCharsets.UTF_8)), 0, 12);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        boolean sent() {
            return say == 0;
        }

        /** What keeps both from going on, as the key of a text, or null. */
        @Nullable String trouble() {
            if (place == null) return "trade_no_place";
            if (strange) return "trade_strange";
            return market.trouble(this);
        }
    }

    /** One that's over, as it's saved. */
    static final class Receipt {
        String with = "", gave = Parcel.NONE, got = Parcel.NONE, place = "";
        long time;
    }

    /** What this player has put into a container. It's written down before that happens, in case the game ends in the middle of it. */
    static final class Stuck {
        String id = "", with = "", map = "", name = "", gave = Parcel.NONE;
        int x, y, z;
    }

    /** A container with something of somebody who lost the connection in the middle of it. */
    private record Lock(String id, String with, Spot spot, long until) {
    }

    private static final class Saved {
        List<Receipt> past = new ArrayList<>();
        @Nullable Stuck stuck;
    }

    private final Phone phone;
    Market market;
    final List<Deal> deals = new ArrayList<>();
    private Saved saved = new Saved();
    private final java.util.Map<String, List<ItemStack>> opened = new java.util.HashMap<>();
    private final List<Lock> locks = new ArrayList<>();
    private @Nullable Path file;
    private int tells;

    Trades(Phone phone) {
        this.phone = phone;
        market = new Bazaar(phone);
        phone.lines.listen(TOPIC, this::hear);
    }

    // ---------------------------------------------------------------- remembering

    void enter(@Nullable Path world) {
        deals.clear();
        locks.clear();
        opened.clear();
        file = world == null ? null : world.resolve("trades.json");
        Saved before = file == null ? null : Kept.read(file, Saved.class);
        saved = before == null ? new Saved() : before;
        if (saved.past == null) saved.past = new ArrayList<>();
        saved.past.removeIf(one -> one == null || one.with == null || one.gave == null || one.got == null);
        // The player isn't there yet, and would miss it.
        tells = saved.stuck == null ? 0 : 60;
    }

    private void save() {
        if (file != null) Kept.write(file, saved);
    }

    List<Receipt> past() {
        return saved.past;
    }

    /** What's in one of those lists, once it's been read. */
    List<ItemStack> items(String all) {
        return opened.computeIfAbsent(all, text -> {
            var ops = market.ops();
            List<ItemStack> read = ops == null ? null : Parcel.open(text, ops);
            return read == null ? List.of() : read;
        });
    }

    void forget(Receipt one) {
        if (saved.past.remove(one)) save();
    }

    /** What may still be in a container from the last time. */
    @Nullable Stuck stuck() {
        return saved.stuck;
    }

    void found() {
        // Nobody has to look after it anymore.
        if (saved.stuck != null) phone.lines.tell(saved.stuck.with, TOPIC, "free " + saved.stuck.id);
        saved.stuck = null;
        save();
    }

    /**
     * Somebody's things can still be in a container after they've lost the connection. The other one stands right in front of it, so their game leaves
     * it alone until its owner had the time to come back.
     *
     * @return whose things are in there, or null
     */
    @Nullable String lock(BlockPos pos) {
        if (locks.isEmpty() || busy()) return null;
        long now = System.currentTimeMillis();
        locks.removeIf(one -> now > one.until);
        for (Lock one : locks) if (market.same(one.spot, pos)) return one.with;
        return null;
    }

    // ---------------------------------------------------------------- what the player does

    @Nullable Deal with(String player) {
        for (Deal one : deals) if (one.with.equals(player) && !one.stage.over()) return one;
        return null;
    }

    /** Whether the games are doing it right now, so nothing on the phone can be pressed. */
    boolean busy() {
        for (Deal one : deals) if (one.stage == Stage.RUNS) return true;
        return false;
    }

    @Nullable Deal ask(String player) {
        Deal there = with(player);
        if (there != null) {
            if (there.stage == Stage.ASKED) accept(there);
            return there;
        }
        if (deals.stream().filter(one -> !one.stage.over()).count() >= ALL) return null;
        Deal one = new Deal(com.studiobing.ophone.far.Letter.newId().substring(0, 6), player, true, Stage.ASKING);
        if (!tell(one, "ask", "")) return null;
        deals.addFirst(one);
        return one;
    }

    void accept(Deal one) {
        if (one.stage != Stage.ASKED) return;
        one.stage = Stage.OPEN;
        phone.notices.remove(App.WALLET, one.with);
        tell(one, "yes", "");
    }

    /** Says no to it, or stops it. */
    void end(Deal one) {
        if (one.stage.over() || one.stage == Stage.RUNS) return;
        tell(one, one.stage == Stage.ASKED ? "no" : "end", "");
        phone.notices.remove(App.WALLET, one.with);
        deals.remove(one);
    }

    void drop(Deal one) {
        if (one.stage.over()) deals.remove(one);
    }

    void place(Deal one, Spot spot) {
        if (one.stage != Stage.OPEN || one.place != null && one.place.at().equals(spot.at())) return;
        one.place = spot;
        one.placed++;
        one.why = null;
        one.changed();
        tell(one, "place", one.placed + " " + spot.at());
    }

    /** @return false if it's more than one trade can have */
    boolean give(Deal one, List<ItemStack> give) {
        if (one.stage != Stage.OPEN || give.size() > Parcel.MOST) return false;
        DynamicOps<NbtElement> ops = market.ops();
        String packed = ops == null ? null : Parcel.pack(give, ops);
        if (packed == null) return false;
        if (packed.equals(one.gives)) return true;
        one.give = give.stream().map(ItemStack::copy).toList();
        one.gives = packed;
        one.giveNumber++;
        one.why = null;
        one.changed();
        // More may be picked right after this.
        one.say = System.currentTimeMillis() + SAYS;
        return true;
    }

    boolean ready(Deal one) {
        return one.stage == Stage.OPEN && one.sent() && (!one.give.isEmpty() || !one.get.isEmpty()) && one.trouble() == null;
    }

    void confirm(Deal one) {
        if (one.yes || !ready(one)) return;
        one.yes = true;
        one.why = null;
        tell(one, "ok", one.giveNumber + " " + one.getNumber + " " + one.placed);
    }

    void revoke(Deal one) {
        if (one.stage != Stage.OPEN || !one.yes) return;
        one.changed();
        tell(one, "wait", "");
    }

    void pay(Deal one) {
        if (one.pays || !one.yes || !one.theirYes || !ready(one)) return;
        one.pays = true;
        tell(one, "pay", one.seal());
        if (one.theirPay) start(one);
    }

    void unpay(Deal one) {
        if (one.stage != Stage.OPEN || !one.pays) return;
        one.pays = false;
        tell(one, "unpay", "");
    }

    // ---------------------------------------------------------------- what the other one says

    private boolean tell(Deal one, String word, String more) {
        // What has to go together while both have the container open can't wait behind long lists of items.
        return phone.lines.tell(one.with, TOPIC, word + " " + one.id + (more.isEmpty() ? "" : " " + more), one.stage == Stage.RUNS || word.equals("pay"));
    }

    private void hear(String from, String text, boolean here) {
        String[] all = text.split(" ", 3);
        if (!here || all.length < 2 || !all[1].matches("[0-9a-f]{6}")) return;
        String word = all[0], id = all[1], rest = all.length < 3 ? "" : all[2];
        Deal one = null;
        for (Deal any : deals) if (any.id.equals(id) && any.with.equals(from)) one = any;
        if (word.equals("ask")) {
            if (one == null) asked(from, id);
            return;
        }
        if (word.equals("free")) {
            locks.removeIf(lock -> lock.id.equals(id) && lock.with.equals(from));
            return;
        }
        if (one == null) {
            // They still have one that this phone doesn't know about anymore.
            if (!word.equals("end") && !word.equals("no")) phone.lines.tell(from, TOPIC, "end " + id);
            return;
        }
        if (one.swap != null && one.stage == Stage.RUNS) {
            one.swap.hear(word.equals("unpay") || word.equals("end") ? "back" : word, rest);
            return;
        }
        if (one.stage.over()) {
            // Theirs isn't over yet, and it wants to know.
            if (one.swap != null) one.swap.hear(word, rest);
            return;
        }
        switch (word) {
            case "yes" -> {
                if (one.stage != Stage.ASKING) return;
                one.stage = Stage.OPEN;
                notice(one, "trade_accepted");
            }
            case "no", "end" -> {
                boolean asked = one.stage == Stage.ASKED;
                over(one, Stage.ENDED, word.equals("no") ? "trade_declined" : "trade_canceled");
                phone.notices.remove(App.WALLET, one.with);
                if (asked) deals.remove(one);
                else notice(one, one.why);
            }
            case "place" -> placed(one, rest);
            case "offer" -> offered(one, rest);
            case "ok" -> {
                if (one.stage != Stage.OPEN || !rest.equals(one.getNumber + " " + one.giveNumber + " " + one.placed) || !one.sent()) return;
                one.theirYes = true;
                if (!one.yes) notice(one, "trade_confirmed");
            }
            case "wait" -> one.changed();
            case "pay" -> {
                if (one.stage != Stage.OPEN || !one.yes || !one.theirYes || !rest.equals(one.seal())) return;
                one.theirPay = true;
                if (one.pays) start(one);
                else notice(one, "trade_authorized");
            }
            case "unpay" -> {
                one.theirPay = false;
                one.early.clear();
            }
            case "go", "seen", "done", "back" -> {
                if (one.pays && one.early.size() < 8) one.early.add(new String[]{word, rest});
            }
            default -> {
            }
        }
    }

    private void asked(String from, String id) {
        Deal there = with(from);
        if (there != null) {
            if (there.stage != Stage.ASKING) {
                // Theirs has ended without this phone hearing about it.
                if (there.stage == Stage.RUNS) return;
                deals.remove(there);
            } else if (market.me().compareTo(from) < 0) {
                // Both have asked at the same time. Both phones keep the same one.
                there.stage = Stage.OPEN;
                return;
            } else {
                deals.remove(there);
                deals.addFirst(new Deal(id, from, false, Stage.OPEN));
                return;
            }
        }
        Deal one = new Deal(id, from, false, Stage.ASKED);
        if (deals.stream().filter(any -> !any.stage.over()).count() >= ALL) {
            tell(one, "no", "");
            return;
        }
        deals.addFirst(one);
        notice(one, "trade_asks");
    }

    private void placed(Deal one, String rest) {
        String[] all = rest.split(" ");
        if (one.stage != Stage.OPEN || all.length != 5) return;
        try {
            int number = Integer.parseInt(all[0]);
            // When both have set one at the same time, the one who asked is right.
            if (number < one.placed || number == one.placed && one.mine) return;
            Spot spot = market.spot(all[1], new BlockPos(Integer.parseInt(all[2]), Integer.parseInt(all[3]), Integer.parseInt(all[4])));
            if (spot == null) return;
            one.placed = number;
            one.place = spot;
            one.why = null;
            one.changed();
        } catch (NumberFormatException e) {
            OPhone.LOG.debug("Not a place: {}", rest);
        }
    }

    private void offered(Deal one, String rest) {
        String[] all = rest.split(" ");
        DynamicOps<NbtElement> ops = market.ops();
        if (one.stage != Stage.OPEN || all.length != 2 || ops == null || !all[0].matches("\\d{1,6}")) return;
        int number = Integer.parseInt(all[0]);
        if (number <= one.getNumber) return;
        List<ItemStack> get = Parcel.open(all[1], ops);
        one.getNumber = number;
        one.strange = get == null;
        one.get = get == null ? List.of() : get;
        one.gets = all[1];
        one.why = null;
        one.changed();
    }

    /** For when nobody's looking at it. */
    private void notice(Deal one, String key) {
        if (market.looks(one)) return;
        phone.notices.remove(App.WALLET, one.with);
        phone.notices.post(App.WALLET, one.with, Contacts.name(one.with), Canvas.say(key), () -> phone.open(App.WALLET, "trade:" + one.id));
    }

    private void over(Deal one, Stage stage, @Nullable String why) {
        one.stage = stage;
        one.why = why;
        one.since = System.currentTimeMillis();
    }

    // ---------------------------------------------------------------- and then the games do it

    private void start(Deal one) {
        if (one.stage != Stage.OPEN || busy() || one.place == null) return;
        String trouble = market.trouble(one);
        if (trouble != null || !market.looks(one)) {
            one.changed();
            one.why = trouble;
            tell(one, "wait", "");
            return;
        }
        Spot place = one.place;
        one.stage = Stage.RUNS;
        one.since = System.currentTimeMillis();
        one.swap = new Swap(market.table(place.pos), new Swap.Mate() {
            @Override
            public void tell(String what) {
                String[] two = what.split(" ", 2);
                Trades.this.tell(one, two[0], two.length < 2 ? "" : two[1]);
            }

            @Override
            public void note(boolean put) {
                if (put) {
                    Stuck stuck = saved.stuck = new Stuck();
                    stuck.id = one.id;
                    stuck.with = one.with;
                    stuck.map = place.map;
                    stuck.name = place.name;
                    stuck.x = place.pos.getX();
                    stuck.y = place.pos.getY();
                    stuck.z = place.pos.getZ();
                    stuck.gave = one.gives;
                } else saved.stuck = null;
                save();
            }

            @Override
            public boolean there() {
                return market.reaches(one.with);
            }
        }, one.mine, one.give, one.get);
        for (String[] word : one.early) one.swap.hear(word[0], word[1]);
        one.early.clear();
    }

    private void finished(Deal one, Swap swap) {
        // The other one still has to get at it. Usually that takes them a moment, and then they say so.
        if (swap.behind && !swap.left && one.place != null) locks.add(new Lock(one.id, one.with, one.place, System.currentTimeMillis() + (market.reaches(one.with) ? SOON : LOCKED)));
        if (!swap.left) phone.lines.tell(one.with, TOPIC, "free " + one.id);
        if (swap.step == Swap.Step.DONE) {
            Receipt receipt = new Receipt();
            receipt.with = one.with;
            receipt.gave = one.gives;
            receipt.got = one.gets;
            receipt.place = one.place == null ? "" : one.place.name;
            receipt.time = System.currentTimeMillis();
            saved.past.addFirst(receipt);
            while (saved.past.size() > PAST) saved.past.removeLast();
            save();
            over(one, Stage.DONE, null);
            Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.6F, 0.6F);
            return;
        }
        String why = "trade_fail_" + (swap.why == null ? "other" : swap.why);
        if (swap.left) over(one, Stage.ENDED, why);
        else {
            // Nothing has happened, so it can be tried again.
            one.stage = Stage.OPEN;
            one.changed();
            one.why = why;
        }
        one.swap = null;
        Notices.sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.8F, 0.6F);
    }

    void tick(MinecraftClient client) {
        long now = System.currentTimeMillis();
        if (tells > 0 && client.player != null && --tells == 0 && saved.stuck != null)
            phone.notices.post(App.WALLET, "stuck", Canvas.say("trade_interrupted"), Canvas.say("trade_left", saved.stuck.name.toLowerCase(java.util.Locale.ROOT)), () -> phone.open(App.WALLET, "stuck"));
        for (Deal one : List.copyOf(deals)) {
            if (one.stage == Stage.RUNS && one.swap != null) {
                market.still();
                if (client.player != null && client.player.isDead()) one.swap.stop();
                one.swap.tick();
                if (one.swap.step.over()) finished(one, one.swap);
                continue;
            }
            if (one.stage.over()) {
                if (now - one.since > ENDS && !market.looks(one)) deals.remove(one);
                continue;
            }
            if (!market.reaches(one.with)) {
                phone.notices.remove(App.WALLET, one.with);
                if (one.stage == Stage.ASKED) deals.remove(one);
                else over(one, Stage.ENDED, "trade_gone");
                continue;
            }
            if ((one.stage == Stage.ASKING || one.stage == Stage.ASKED) && now - one.since > ANSWERS) {
                if (one.stage == Stage.ASKING) {
                    tell(one, "end", "");
                    over(one, Stage.ENDED, "trade_no_answer");
                } else deals.remove(one);
                phone.notices.remove(App.WALLET, one.with);
                continue;
            }
            if (one.say > 0 && now >= one.say) {
                one.say = 0;
                tell(one, "offer", one.giveNumber + " " + one.gives);
            }
            // Whoever puts the phone away isn't there anymore when it starts.
            if (one.pays && !market.looks(one)) unpay(one);
            else if (one.pays && client.player != null && client.player.age % 10 == 0) {
                String trouble = one.trouble();
                if (trouble != null) {
                    unpay(one);
                    one.why = trouble;
                }
            }
        }
    }

    /** The container's own menu would take the phone away, and so would its end. @return whether the game shouldn't show that */
    boolean catches(@Nullable Screen screen) {
        // After dying, it has to be possible to come back.
        return busy() && (screen instanceof HandledScreen<?> || screen == null && MinecraftClient.getInstance().currentScreen instanceof PhoneScreen);
    }
}
