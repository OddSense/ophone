package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What the player owns of the things that count as money, as a stack of cards, and all trades. A trade is one page from the first question to the last
 * item: at its bottom there's always one button, and that's the next thing to do.
 */
final class WalletPage extends Page {
    private static final float LEFT = Rows.LEFT, PEEK = 13, FACE = 17, BAR = 24, GAP = 1.6F;
    private static float WIDE, RIGHT, CARD, TILE;
    /** How many items are next to each other. */
    private static int ACROSS;

    static {
        Canvas.fit(() -> {
            WIDE = Rows.WIDE;
            RIGHT = Rows.RIGHT;
            CARD = Math.min(WIDE, 104) * 0.6F;
            ACROSS = Canvas.columns(5);
            TILE = (WIDE - 6 - (ACROSS - 1) * GAP) / ACROSS;
        });
    }

    private static final DateTimeFormatter TODAY = DateTimeFormatter.ofPattern("h:mm a"), OTHER = DateTimeFormatter.ofPattern("MMM d");

    /** Something that's worth something, with the block that's made of it. The one in front is what villagers take. */
    private record Money(String key, Item one, @Nullable Item block, int light, int dark) {
    }

    private static List<Money> money() {
        return List.of(new Money("netherite", Items.NETHERITE_INGOT, Items.NETHERITE_BLOCK, 0xFF6B5F66, 0xFF272125), new Money("gold", Items.GOLD_INGOT, Items.GOLD_BLOCK, 0xFFFFD84D, 0xFFC98512),
            new Money("diamonds", Items.DIAMOND, Items.DIAMOND_BLOCK, 0xFF55DCE8, 0xFF137F9E), new Money("emeralds", Items.EMERALD, Items.EMERALD_BLOCK, 0xFF2FCB6B, 0xFF0B7A3B));
    }

    private enum Place { CARDS, PLAYERS, TRADE, ITEMS, CONTAINERS, RECEIPT }

    private Place place = Place.CARDS, before = Place.CARDS;
    private final Slide slide = new Slide();
    private final Scroll trade = new Scroll(), items = new Scroll(), list = new Scroll();
    private Trades.@Nullable Deal deal;
    private Trades.@Nullable Receipt receipt;
    /** How many of each place of the inventory go over, and which one was picked last. */
    private final Map<Integer, Integer> picked = new TreeMap<>();
    private int last = -1;
    private final Slider amount = new Slider();
    private boolean full;
    /** What's looked at more closely, and its words. */
    private ItemStack look = ItemStack.EMPTY;
    private List<OrderedText> words = List.of();
    private boolean looks;
    private final Pull glass = new Pull(), pay = new Pull();
    private boolean pays;
    private long drawn, finished;
    /** Items of trades that are over, which are saved as text. */

    WalletPage(Phone phone) {
        super(phone, App.WALLET);
    }

    private Trades trades() {
        return phone.trades;
    }

    // ---------------------------------------------------------------- getting around

    @Override
    void opened() {
        slide.stop();
        if (place != Place.TRADE || deal == null || !trades().deals.contains(deal)) before = place = Place.CARDS;
        looks = false;
    }

    @Override
    void closed() {
        looks = pays = false;
        if (deal != null) trades().unpay(deal);
        if (place == Place.ITEMS) keep();
        if (deal != null && deal.stage.over()) leave();
    }

    @Override
    void start(String how) {
        if (how.startsWith("trade:")) for (Trades.Deal one : trades().deals) if (one.id.equals(how.substring(6))) show(one);
        if (how.startsWith("with:")) ask(how.substring(5));
        if (how.equals("stuck")) go(Place.CARDS, false);
    }

    private void go(Place to, boolean deeper) {
        if (to == place) return;
        before = place;
        place = to;
        slide.go(deeper);
    }

    private void show(Trades.Deal one) {
        deal = one;
        trade.at = 0;
        finished = 0;
        pays = looks = false;
        go(Place.TRADE, true);
    }

    /** Whether this trade is what the player sees, so nobody has to tell them about it. */
    boolean shows(Trades.Deal one) {
        return deal == one && (place == Place.TRADE || place == Place.ITEMS || place == Place.CONTAINERS);
    }

    private void ask(String player) {
        Trades.Deal one = trades().ask(player);
        if (one != null) show(one);
    }

    private void leave() {
        if (deal != null) trades().drop(deal);
        deal = null;
        pays = false;
        go(Place.CARDS, false);
    }

    @Override
    boolean back() {
        if (looks) looks = false;
        else if (pays && deal != null) {
            pays = false;
            trades().unpay(deal);
        } else if (place == Place.ITEMS) {
            keep();
            go(Place.TRADE, false);
        } else if (place == Place.CONTAINERS) go(Place.TRADE, false);
        else if (place == Place.TRADE && deal != null && deal.stage.over()) leave();
        else if (place != Place.CARDS) go(Place.CARDS, false);
        else return false;
        return true;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        return place == Place.ITEMS && !looks && amount.has(at);
    }

    @Override
    void down(Vector2f at) {
        if (touches(at)) set(amount.grab(at, part()));
    }

    @Override
    void drag(Vector2f at) {
        if (amount.held()) set(amount.to(at));
    }

    @Override
    void up(Vector2f at) {
        amount.let();
    }

    @Override
    void slide(float by) {
        if (looks || pays) return;
        switch (place) {
            case CARDS, RECEIPT -> scroll.by(by);
            case TRADE -> trade.by(by);
            case ITEMS -> items.by(by);
            case PLAYERS, CONTAINERS -> list.by(by);
        }
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (pays && deal != null && deal.stage != Trades.Stage.RUNS && down > 0 && from.y > PAY) return Page.sheet(pay, Canvas.BOTTOM - PAY, open -> {
            pays = open;
            if (!open && deal != null) trades().unpay(deal);
        });
        return null;
    }

    // ---------------------------------------------------------------- picking items

    private List<ItemStack> bag() {
        return trades().market.bag();
    }

    private void pick() {
        if (deal == null) return;
        picked.clear();
        last = -1;
        full = false;
        // What's been picked before is only a list of items, and those may have moved.
        List<ItemStack> bag = bag();
        for (ItemStack one : deal.give) {
            int left = one.getCount();
            for (int i = 0; i < bag.size() && left > 0; i++) {
                int there = bag.get(i).getCount() - picked.getOrDefault(i, 0);
                if (there <= 0 || !ItemStack.areItemsAndComponentsEqual(bag.get(i), one)) continue;
                int some = Math.min(left, there);
                picked.merge(i, some, Integer::sum);
                left -= some;
            }
        }
        items.at = 0;
        go(Place.ITEMS, true);
    }

    private void toggle(int slot) {
        ItemStack there = bag().get(slot);
        full = false;
        if (picked.containsKey(slot) && last == slot) {
            picked.remove(slot);
            last = -1;
        } else {
            if (!picked.containsKey(slot)) {
                if (picked.size() >= Parcel.MOST) {
                    full = true;
                    return;
                }
                picked.put(slot, there.getCount());
            }
            last = slot;
        }
        keep();
    }

    private float part() {
        List<ItemStack> bag = bag();
        int all = last < 0 || last >= bag.size() ? 1 : bag.get(last).getCount();
        return all < 2 ? 1 : (picked.getOrDefault(last, 1) - 1F) / (all - 1);
    }

    private void set(float part) {
        List<ItemStack> bag = bag();
        if (last < 0 || last >= bag.size() || !picked.containsKey(last)) return;
        int now = 1 + Math.round(part * (bag.get(last).getCount() - 1));
        if (picked.put(last, now) != now) keep();
    }

    /** Tells the trade about it. */
    private void keep() {
        if (deal == null) return;
        List<ItemStack> bag = bag(), give = new ArrayList<>();
        for (var one : picked.entrySet()) {
            ItemStack there = one.getKey() < bag.size() ? bag.get(one.getKey()) : ItemStack.EMPTY;
            if (!there.isEmpty()) give.add(there.copyWithCount(Math.min(one.getValue(), there.getCount())));
        }
        if (!trades().give(deal, give)) full = true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        float seconds = Math.min((now - drawn) / 1000F, 0.1F);
        drawn = now;
        if (deal != null && !trades().deals.contains(deal) && !deal.stage.over()) leave();
        if (deal != null && deal.stage == Trades.Stage.RUNS) pays = true;
        else if (deal != null && deal.stage == Trades.Stage.OPEN && pays && (!deal.yes || !deal.theirYes)) pays = false;
        if (deal != null && deal.stage == Trades.Stage.DONE && finished == 0) finished = now;
        // A moment to see that it worked.
        if (finished != 0 && now - finished > 1500 && pays) pays = false;
        glass.go(looks, seconds * 17);
        pay.go(pays, seconds * 14);
        if (slide.moves()) slide.draw(c, () -> page(c, before), () -> page(c, place));
        else page(c, place);
        if (pay.part > 0.004F && deal != null) Sheets.draw(c, pay.part, PAY, () -> back(), () -> authorize(c, deal, now));
        if (glass.part > 0.02F) details(c);
    }

    private void page(Canvas c, Place what) {
        c.grouped();
        switch (what) {
            case CARDS -> cards(c);
            case PLAYERS -> players(c);
            case TRADE -> {
                if (deal != null) trade(c, deal);
            }
            case ITEMS -> items(c);
            case CONTAINERS -> containers(c);
            case RECEIPT -> receipt(c);
        }
    }

    // ---------------------------------------------------------------- the cards

    private void cards(Canvas c) {
        c.clip(Canvas.LARGE, Canvas.BOTTOM);
        float y = Canvas.LARGE + 2 - scroll.at, first = y;
        Trades.Stuck stuck = trades().stuck();
        if (stuck != null && !trades().busy()) y = stuck(c, stuck, y);
        y = stack(c, y) + 6;
        c.button(Canvas.say("new_trade"), y, Canvas.BLUE, this::fresh);
        Rows rows = new Rows(c, y + 17);
        List<Trades.Deal> open = trades().deals.stream().filter(one -> !one.stage.over()).toList();
        if (!open.isEmpty()) {
            rows.head(Canvas.say("trades")).tall(open.size() * 15);
            for (int i = 0; i < open.size(); i++) {
                Trades.Deal one = open.get(i);
                row(c, rows.y + i * 15, one.with, Canvas.say(state(one)), one.stage == Trades.Stage.ASKED ? Canvas.BLUE : Canvas.SOFT, List.of(), "", i + 1 < open.size(), () -> show(one));
            }
            rows.end();
        }
        List<Trades.Receipt> past = trades().past();
        if (!past.isEmpty()) {
            rows.head(Canvas.say("latest_trades")).tall(past.size() * 15);
            for (int i = 0; i < past.size(); i++) {
                Trades.Receipt one = past.get(i);
                float at = rows.y + i * 15;
                if (at < Canvas.BOTTOM && at > Canvas.LARGE - 16) row(c, at, one.with, count(one), Canvas.SOFT, read(one.got), time(one.time), i + 1 < past.size(), () -> {
                    receipt = one;
                    go(Place.RECEIPT, true);
                });
            }
            rows.end();
        }
        scroll.fit(rows.y + 2 - first + Pose.HOME, Canvas.BOTTOM - Canvas.LARGE);
        c.clip();
        c.large(app.title());
    }

    private void fresh() {
        list.at = 0;
        go(Place.PLAYERS, true);
    }

    private static String time(long time) {
        var at = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault());
        return (at.toLocalDate().equals(java.time.LocalDate.now()) ? TODAY : OTHER).format(at);
    }

    private String count(Trades.Receipt one) {
        int gave = read(one.gave).stream().mapToInt(ItemStack::getCount).sum(), got = read(one.got).stream().mapToInt(ItemStack::getCount).sum();
        return Canvas.say("trade_counts", gave, got);
    }

    private List<ItemStack> read(String all) {
        return trades().items(all);
    }

    private void row(Canvas c, float y, String player, String text, int color, List<ItemStack> some, String when, boolean line, Runnable action) {
        boolean lit = c.lit(c.spot(LEFT, y, WIDE, 15, action));
        if (lit) c.box(LEFT + 1, y + 1, WIDE - 2, 13, 4.6F, Canvas.FILL);
        Contacts.face(c, player, LEFT + 2.8F, y + 2.8F, 9.4F);
        float x = LEFT + 15, end = RIGHT - 6.6F;
        if (!when.isEmpty()) {
            c.right(when, end, y + 3.4F, 0.32F, Canvas.SOFT);
            for (int i = 0; i < Math.min(3, some.size()); i++) c.item(some.get(i), end - 5.4F - i * 4.4F, y + 7, 5.4F);
        }
        c.bold(c.boldFit(Contacts.name(player), 0.43F, end - x - (when.isEmpty() ? 0 : 14)), x, y + 3.2F, 0.43F, Canvas.INK);
        c.text(c.fit(text, 0.36F, end - x - Math.min(3, some.size()) * 4.6F - 1), x, y + 8.4F, 0.36F, color);
        c.mark(Canvas.Mark.NEXT, RIGHT - 5.8F, y + 5.5F, 4, Canvas.FAINT);
        if (line) c.rect(x, y + 14.88F, RIGHT - x, 0.24F, Canvas.LINE);
    }

    /** One behind the other, and only the front one all the way, like in a real wallet. */
    private float stack(Canvas c, float y) {
        Map<Item, Integer> all = new HashMap<>();
        for (ItemStack one : bag()) all.merge(one.getItem(), one.getCount(), Integer::sum);
        List<Money> some = new ArrayList<>();
        for (Money one : money()) if (amount(all, one) > 0) some.add(one);
        if (some.isEmpty()) some.add(money().getLast());
        for (int i = 0; i < some.size(); i++) {
            Money one = some.get(i);
            float top = y + i * PEEK, wide = Math.min(WIDE, 104), x = Canvas.MIDDLE - wide / 2;
            // Its shadow on the one behind.
            if (i > 0) c.free(x, top - 1.4F, wide, 8, 6, 0x00000000, 0x30000000);
            c.fade(x, top, wide, CARD, 6, one.light, one.dark);
            c.item(new ItemStack(one.one), x + wide - 22, top + CARD - 22, 17, 235);
            c.rim(x, top, wide, CARD, 6, 0.55F);
            c.bold(Canvas.say("wallet_" + one.key), x + 4.4F, top + 4, 0.48F, Canvas.WHITE);
            String number = FitnessPage.number(amount(all, one));
            c.boldRight(number, x + wide - 4.4F, top + 3.4F, 0.6F, Canvas.WHITE);
            if (i == some.size() - 1) {
                c.text(Canvas.say("wallet_balance"), x + 4.4F, top + CARD - 14, 0.36F, 0xC0FFFFFF);
                c.bold(number, x + 4.4F, top + CARD - 9.4F, 0.72F, Canvas.WHITE);
            }
        }
        return y + (some.size() - 1) * PEEK + CARD;
    }

    private static int amount(Map<Item, Integer> all, Money of) {
        return all.getOrDefault(of.one, 0) + (of.block == null ? 0 : 9 * all.getOrDefault(of.block, 0));
    }

    /** A trade was cut off while something of this player's was in the container. */
    private float stuck(Canvas c, Trades.Stuck stuck, float y) {
        var lines = c.wrap(Canvas.say("trade_left", stuck.name.toLowerCase(java.util.Locale.ROOT)), 0.38F, WIDE - 19);
        float high = 23 + lines.size() * 4.4F;
        c.box(LEFT, y, WIDE, high, Rows.ROUND, Canvas.CARD);
        c.mark(Canvas.Mark.WARNING, LEFT + 3.4F, y + 3.6F, 8, Canvas.ORANGE);
        c.bold(Canvas.say("trade_interrupted"), LEFT + 14, y + 3.6F, 0.42F, Canvas.INK);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), LEFT + 14, y + 8.6F + i * 4.4F, 0.38F, Canvas.SOFT);
        float half = (WIDE - 9) / 2;
        c.button(Canvas.say("directions"), LEFT + 3, y + high - 12, half, 9.4F, Canvas.BLUE, () -> phone.place(new Places.Place(stuck.name, stuck.map, stuck.x, stuck.z, stuck.y)));
        c.button(Canvas.say("done"), LEFT + 6 + half, y + high - 12, half, 9.4F, Canvas.GRAY, trades()::found);
        return y + high + 5;
    }

    // ---------------------------------------------------------------- with whom

    private void players(Canvas c) {
        MinecraftClient client = MinecraftClient.getInstance();
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        List<String> all = phone.chats.phones.here().stream().filter(one -> !phone.chats.contacts.blocks(one)).toList();
        float y = Canvas.LIST + 3 - list.at;
        if (all.isEmpty()) {
            c.centered(Canvas.say("trade_nobody"), Canvas.MIDDLE, 74, 0.44F, Canvas.SOFT);
        } else {
            c.box(LEFT, y, WIDE, all.size() * 13, Rows.ROUND, Canvas.CARD);
            for (int i = 0; i < all.size(); i++) {
                String one = all.get(i);
                float at = y + i * 13;
                if (at > Canvas.BOTTOM || at < Canvas.LIST - 14) continue;
                if (c.lit(c.spot(LEFT, at, WIDE, 13, () -> ask(one)))) c.box(LEFT + 1, at + 1, WIDE - 2, 11, 4.6F, Canvas.FILL);
                Contacts.face(c, one, LEFT + 2.8F, at + 2, 9);
                String far = near(client, one);
                c.text(c.fit(Contacts.name(one), 0.43F, WIDE - 22 - c.width(far) * 0.36F), LEFT + 14.6F, at + 5, 0.43F, Canvas.INK);
                c.right(far, RIGHT - 7, at + 5.3F, 0.36F, Canvas.SOFT);
                c.mark(Canvas.Mark.NEXT, RIGHT - 5.8F, at + 4.5F, 4, Canvas.FAINT);
                if (i + 1 < all.size()) c.rect(LEFT + 14.6F, at + 12.88F, WIDE - 14.6F, 0.24F, Canvas.LINE);
            }
        }
        list.fit(all.size() * 13 + 6 + Pose.HOME, Canvas.BOTTOM - Canvas.LIST);
        c.clip();
        c.title(Canvas.say("new_trade"), this::back);
    }

    /** How far away they are, but never of somebody who's hiding. */
    private static String near(MinecraftClient client, String player) {
        if (client.world == null || client.player == null) return "";
        for (AbstractClientPlayerEntity one : client.world.getPlayers()) if (one.getGameProfile().name().equals(player) && !one.isInvisible() && !one.isSpectator() && !one.isSneaking())
            return Canvas.say("blocks_away", Math.round(one.distanceTo(client.player)));
        return "";
    }

    // ---------------------------------------------------------------- one trade

    private static String state(Trades.Deal one) {
        return switch (one.stage) {
            case ASKING -> "trade_waiting";
            case ASKED -> "trade_asks";
            case OPEN -> one.place == null ? "trade_no_place" : one.yes && one.theirYes ? "trade_authorize" : one.theirYes ? "trade_confirmed" : "trade_choosing";
            case RUNS -> "trade_running";
            case DONE -> "trade_done";
            case ENDED -> one.why == null ? "trade_canceled" : one.why;
        };
    }

    private void trade(Canvas c, Trades.Deal one) {
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        float y = Canvas.LIST + 3 - trade.at, first = y;
        faces(c, one, y);
        y += FACE + 11;
        String name = Contacts.name(one.with);
        if (one.stage == Trades.Stage.OPEN || one.stage == Trades.Stage.RUNS) {
            y = place(c, one, y) + 5;
            y = pile(c, Canvas.say("trade_giving"), one.give, one.stage == Trades.Stage.OPEN ? this::pick : null, "", y) + 5;
            y = pile(c, Canvas.say("trade_getting"), one.get, null, Canvas.say(one.strange ? "trade_strange" : "trade_nothing", name), y) + 5;
        } else if (one.stage == Trades.Stage.DONE) {
            y = pile(c, Canvas.say("trade_gave"), one.give, null, Canvas.say("trade_nothing"), y) + 5;
            y = pile(c, Canvas.say("trade_got"), one.get, null, Canvas.say("trade_nothing"), y) + 5;
        }
        trade.fit(y - first + BAR + Pose.HOME, Canvas.BOTTOM - Canvas.LIST);
        c.clip();
        c.title(Canvas.say("trade"), this::back);
        if (!one.stage.over() && one.stage != Trades.Stage.RUNS && one.stage != Trades.Stage.ASKED) c.titleButton(Canvas.Mark.CROSS, true, () -> {
            ask = Ask.sure(Canvas.say("trade_cancel"), "", Canvas.say("trade_cancel_yes"), () -> {
                trades().end(one);
                deal = null;
                go(Place.CARDS, false);
            });
        });
        next(c, one, name);
        if (ask != null) {
            ask.draw(c, 1 / 60F);
            if (ask.gone()) ask = null;
        }
    }

    private @Nullable Ask ask;

    /** Both of them, with a check for who has said yes to it. */
    private void faces(Canvas c, Trades.Deal one, float y) {
        float left = Canvas.MIDDLE - 25, right = Canvas.MIDDLE + 25 - FACE;
        phone.contacts.faces.portrait(c, phone.contacts.me(), left, y, FACE);
        Contacts.face(c, one.with, right, y, FACE);
        c.mark(Canvas.Mark.TRADE, Canvas.MIDDLE - 5, y + FACE / 2 - 5, 10, one.stage == Trades.Stage.DONE ? Canvas.GREEN : Canvas.SOFT);
        if (one.yes || one.stage == Trades.Stage.DONE) check(c, left + FACE - 3, y + FACE - 3);
        if (one.theirYes || one.stage == Trades.Stage.DONE) check(c, right + FACE - 3, y + FACE - 3);
        c.boldCentered(Canvas.say("me"), left + FACE / 2, y + FACE + 2.6F, 0.4F, Canvas.INK);
        c.boldCentered(c.boldFit(Contacts.name(one.with), 0.4F, 34), right + FACE / 2, y + FACE + 2.6F, 0.4F, Canvas.INK);
    }

    private static void check(Canvas c, float x, float y) {
        c.disc(x, y, 3.6F, Canvas.CARD);
        c.disc(x, y, 3, Canvas.GREEN);
        c.mark(Canvas.Mark.CHECK, x - 1.9F, y - 1.9F, 3.8F, Canvas.WHITE);
    }

    private float place(Canvas c, Trades.Deal one, float y) {
        Trades.Spot spot = one.place;
        boolean may = one.stage == Trades.Stage.OPEN;
        boolean lit = may && c.lit(c.spot(LEFT, y, WIDE, 14, () -> {
            list.at = 0;
            go(Place.CONTAINERS, true);
        }));
        c.box(LEFT, y, WIDE, 14, Rows.ROUND, lit ? Canvas.mix(Canvas.CARD, Canvas.INK, 0.08F) : Canvas.CARD);
        if (spot == null || spot.look().isEmpty()) {
            c.box(LEFT + 3, y + 2.4F, 9.2F, 9.2F, 2.6F, Canvas.BLUE);
            c.mark(Canvas.Mark.CHEST, LEFT + 4.8F, y + 4.2F, 5.6F, Canvas.WHITE);
        } else c.item(spot.look(), LEFT + 2.6F, y + 2, 10);
        float x = LEFT + 15;
        if (spot == null) c.bold(Canvas.say("trade_set"), x, y + 5.4F, 0.43F, Canvas.BLUE);
        else {
            c.bold(c.boldFit(spot.name(), 0.42F, RIGHT - x - 9), x, y + 3, 0.42F, Canvas.INK);
            c.text(c.fit(spot.place().at(), 0.35F, RIGHT - x - 9), x, y + 8, 0.35F, Canvas.SOFT);
        }
        if (may) c.mark(Canvas.Mark.NEXT, RIGHT - 5.8F, y + 5, 4, Canvas.FAINT);
        return y + 14;
    }

    private static final int SHOWN = 27;

    /** @param more adds something to it, or null if this player can't
     *  @param none what's there instead of items */
    private float pile(Canvas c, String head, List<ItemStack> all, @Nullable Runnable more, String none, float y) {
        c.bold(head, LEFT + 3.4F, y + 1, 0.38F, Canvas.SOFT);
        y += 6.4F;
        int count = Math.min(SHOWN, all.size()) + (more == null ? 0 : 1), rows = Math.max(1, (count + ACROSS - 1) / ACROSS);
        float high = count == 0 ? 12 : 6 + rows * TILE + (rows - 1) * GAP;
        c.box(LEFT, y, WIDE, high, Rows.ROUND, Canvas.CARD);
        if (count == 0) c.text(c.fit(none, 0.4F, WIDE - 7), LEFT + 3.6F, y + 4.7F, 0.4F, Canvas.SOFT);
        for (int i = 0; i < count; i++) {
            float x = LEFT + 3 + i % ACROSS * (TILE + GAP), top = y + 3 + i / ACROSS * (TILE + GAP);
            if (i < all.size()) {
                ItemStack one = all.get(i);
                tile(c, one, one.getCount(), x, top, TILE, c.lit(c.spot(x, top, TILE, TILE, () -> look(one))), false);
            } else {
                boolean lit = c.lit(c.spot(x, top, TILE, TILE, more));
                c.box(x, top, TILE, TILE, 3, lit ? Canvas.GRAY : Canvas.FILL);
                c.mark(all.isEmpty() ? Canvas.Mark.PLUS : Canvas.Mark.PENCIL, x + TILE * 0.28F, top + TILE * 0.28F, TILE * 0.44F, Canvas.BLUE);
            }
        }
        return y + high;
    }

    private static void tile(Canvas c, ItemStack one, int count, float x, float y, float size, boolean lit, boolean picked) {
        c.box(x, y, size, size, 3, lit ? Canvas.GRAY : Canvas.FILL);
        c.item(one, x + size * 0.13F, y + size * 0.1F, size * 0.74F);
        if (picked) {
            c.disc(x + size - 2.6F, y + 2.6F, 2.3F, Canvas.BLUE);
            c.mark(Canvas.Mark.CHECK, x + size - 4, y + 1.2F, 2.8F, Canvas.WHITE);
        }
        if (count < 2 && !(picked && one.getCount() > 1)) return;
        String number = String.valueOf(count);
        float wide = c.boldWidth(number) * 0.34F + 2.2F;
        c.box(x + size - wide - 0.7F, y + size - 4.8F, wide, 4.1F, 2, 0xB0000000);
        c.boldCentered(number, x + size - wide / 2 - 0.7F, y + size - 3.9F, 0.34F, Canvas.WHITE);
    }

    /** The one button for what comes next, and a line about what it's waiting for. */
    private void next(Canvas c, Trades.Deal one, String name) {
        if (one.stage == Trades.Stage.RUNS || pays) return;
        float top = Canvas.BOTTOM - Pose.HOME - BAR + 4, wide = WIDE - 6, x = LEFT + 3;
        c.fade(Canvas.X, top - 9, Canvas.WIDTH, 9, 0, Canvas.GROUND & 0xFFFFFF, Canvas.GROUND);
        c.rect(Canvas.X, top - 0.1F, Canvas.WIDTH, Canvas.BOTTOM - top + 0.1F, Canvas.GROUND);
        String trouble = one.stage == Trades.Stage.OPEN ? one.trouble() : null, say = one.why != null ? one.why : trouble;
        Runnable action = null;
        String button;
        switch (one.stage) {
            case ASKED -> {
                c.centered(c.fit(Canvas.say("trade_asks_you", name), 0.42F, WIDE), Canvas.MIDDLE, top - 1, 0.42F, Canvas.SOFT);
                float half = (wide - 3) / 2;
                c.button(Canvas.say("decline"), x, top + 6, half, 12, Canvas.GRAY, () -> {
                    trades().end(one);
                    deal = null;
                    go(Place.CARDS, false);
                });
                c.button(Canvas.say("accept"), x + half + 3, top + 6, half, 12, Canvas.BLUE, () -> trades().accept(one));
                return;
            }
            case ASKING -> {
                button = "trade_waiting";
                say = null;
            }
            case OPEN -> {
                if (one.place == null) {
                    button = "trade_set";
                    say = one.why;
                    action = () -> {
                        list.at = 0;
                        go(Place.CONTAINERS, true);
                    };
                } else if (one.yes && one.theirYes) {
                    button = "trade_authorize";
                    if (trouble == null) action = () -> pays = true;
                } else if (one.yes) {
                    button = "trade_change";
                    say = trouble == null ? "trade_waiting_for" : say;
                    action = () -> trades().revoke(one);
                } else {
                    button = "trade_confirm";
                    if (trades().ready(one)) action = () -> trades().confirm(one);
                    if (say == null && one.theirYes) say = "trade_they_confirmed";
                    else if (say == null && one.give.isEmpty() && !one.get.isEmpty()) say = "trade_no_give";
                    else if (say == null && one.get.isEmpty() && !one.give.isEmpty()) say = "trade_no_get";
                }
            }
            default -> {
                button = "done";
                say = one.stage == Trades.Stage.DONE ? "trade_done" : say;
                action = this::leave;
            }
        }
        boolean bad = say != null && (one.why != null || trouble != null) && one.stage != Trades.Stage.DONE;
        if (say != null) c.centered(c.fit(Canvas.say(say, name), 0.4F, WIDE), Canvas.MIDDLE, top - 1, 0.4F, bad ? Canvas.ORANGE : Canvas.SOFT);
        Runnable does = action;
        if (does != null) c.button(Canvas.say(button), x, top + 6, wide, 12, one.yes && !one.theirYes ? Canvas.GRAY : Canvas.BLUE, does);
        else {
            c.box(x, top + 6, wide, 12, 6, Canvas.FILL);
            c.boldCentered(Canvas.say(button), Canvas.MIDDLE, top + 10.2F, 0.52F, Canvas.FAINT);
        }
    }

    // ---------------------------------------------------------------- choosing

    private void items(Canvas c) {
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        List<ItemStack> bag = bag();
        List<Integer> some = new ArrayList<>();
        // The hotbar first, like it's closest at hand.
        for (int i = 0; i < bag.size(); i++) if (!bag.get(i).isEmpty()) some.add(i);
        boolean counts = last >= 0 && last < bag.size() && picked.containsKey(last) && bag.get(last).getCount() > 1;
        float y = Canvas.LIST + 3 - items.at, first = y, bar = counts || full ? 21 : 0;
        if (some.isEmpty()) c.centered(Canvas.say("trade_empty"), Canvas.MIDDLE, 74, 0.44F, Canvas.SOFT);
        else {
            int rows = (some.size() + ACROSS - 1) / ACROSS;
            float high = 6 + rows * TILE + (rows - 1) * GAP;
            c.box(LEFT, y, WIDE, high, Rows.ROUND, Canvas.CARD);
            for (int i = 0; i < some.size(); i++) {
                int slot = some.get(i);
                float x = LEFT + 3 + i % ACROSS * (TILE + GAP), top = y + 3 + i / ACROSS * (TILE + GAP);
                boolean is = picked.containsKey(slot);
                if (is) c.box(x - 0.7F, top - 0.7F, TILE + 1.4F, TILE + 1.4F, 3.6F, slot == last ? Canvas.BLUE : Canvas.mix(Canvas.CARD, Canvas.BLUE, 0.5F));
                tile(c, bag.get(slot), is ? Math.min(picked.get(slot), bag.get(slot).getCount()) : bag.get(slot).getCount(), x, top, TILE, c.lit(c.spot(x, top, TILE, TILE, () -> toggle(slot))), is);
            }
            y += high;
        }
        items.fit(y - first + 8 + bar + Pose.HOME, Canvas.BOTTOM - Canvas.LIST);
        c.clip();
        if (counts || full) {
            float top = Canvas.BOTTOM - Pose.HOME - 17;
            c.glass(LEFT, top, WIDE, 16, 8, Canvas.sheet());
            if (full) {
                amount.gone();
                c.centered(Canvas.say("trade_full"), Canvas.MIDDLE, top + 6.6F, 0.42F, Canvas.ORANGE);
            } else {
                int is = Math.min(picked.get(last), bag.get(last).getCount());
                c.item(bag.get(last), LEFT + 3, top + 3, 10);
                String number = is + " / " + bag.get(last).getCount();
                float wide = c.boldWidth(number) * 0.4F;
                c.boldRight(number, RIGHT - 4, top + 6.7F, 0.4F, Canvas.INK);
                amount.draw(c, LEFT + 19, top + 8, WIDE - 30 - wide, part(), Canvas.BLUE);
            }
        } else amount.gone();
        c.title(Canvas.say("trade_items"), this::back);
        c.titleButton(Canvas.Mark.CHECK, true, this::back);
    }

    private void containers(Canvas c) {
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        List<Trades.Spot> all = trades().market.near();
        MinecraftClient client = MinecraftClient.getInstance();
        float y = Canvas.LIST + 3 - list.at;
        if (all.isEmpty()) {
            c.mark(Canvas.Mark.CHEST, Canvas.MIDDLE - 8, 54, 16, Canvas.FAINT);
            c.centered(Canvas.say("trade_none_near"), Canvas.MIDDLE, 74, 0.44F, Canvas.SOFT);
        } else {
            c.box(LEFT, y, WIDE, all.size() * 14, Rows.ROUND, Canvas.CARD);
            for (int i = 0; i < all.size(); i++) {
                Trades.Spot one = all.get(i);
                float at = y + i * 14;
                boolean is = deal != null && deal.place != null && deal.place.at().equals(one.at());
                if (c.lit(c.spot(LEFT, at, WIDE, 14, () -> {
                    if (deal != null) trades().place(deal, one);
                    go(Place.TRADE, false);
                }))) c.box(LEFT + 1, at + 1, WIDE - 2, 12, 4.6F, Canvas.FILL);
                c.item(one.look(), LEFT + 2.6F, at + 2, 10);
                String far = client.player == null ? "" : Canvas.say("blocks_away", Math.round(Math.sqrt(one.pos().getSquaredDistance(client.player.getEyePos()))));
                c.bold(c.boldFit(one.name(), 0.42F, WIDE - 26), LEFT + 15, at + 3, 0.42F, Canvas.INK);
                c.text(far, LEFT + 15, at + 8, 0.35F, Canvas.SOFT);
                if (is) c.mark(Canvas.Mark.CHECK, RIGHT - 9, at + 4.5F, 5, Canvas.BLUE);
                if (i + 1 < all.size()) c.rect(LEFT + 15, at + 13.88F, WIDE - 15, 0.24F, Canvas.LINE);
            }
        }
        list.fit(all.size() * 14 + 6 + Pose.HOME, Canvas.BOTTOM - Canvas.LIST);
        c.clip();
        c.title(Canvas.say("trade_container"), this::back);
    }

    // ---------------------------------------------------------------- a closer look

    private void look(ItemStack one) {
        MinecraftClient client = MinecraftClient.getInstance();
        look = one;
        List<Text> lines;
        try {
            lines = lines(one, client.player);
        } catch (RuntimeException e) {
            // Without the player it only leaves out how strong they are themselves.
            try {
                lines = lines(one, null);
            } catch (RuntimeException again) {
                // Other mods add their own lines, for menus of the game.
                OPhone.LOG.warn("oPhone has no words for {}", one.getItem(), again);
                lines = List.of();
            }
        }
        List<OrderedText> all = new ArrayList<>();
        for (int i = 1; i < Math.min(lines.size(), 14); i++) all.addAll(Letters.REGULAR.wrap(lines.get(i).getString(), 52 / 0.38F));
        words = all.subList(0, Math.min(all.size(), 16));
        looks = true;
    }

    private static List<Text> lines(ItemStack one, @Nullable PlayerEntity player) {
        return one.getTooltip(Item.TooltipContext.create(MinecraftClient.getInstance().world.getRegistryManager()), player, TooltipType.BASIC);
    }

    /** What the inventory says about it when the mouse is on it. Two swords can look the same and not be worth the same. */
    private void details(Canvas c) {
        float part = glass.part, wide = 62, high = 36 + words.size() * 4.6F, x = Canvas.MIDDLE - wide / 2, y = 80 - high / 2, size = 1.12F - 0.12F * part;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x59 * part) << 24);
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> looks = false);
        Paint.Shift was = c.paint.shift();
        c.paint.shift(new Paint.Shift(was.x() + was.size() * Canvas.MIDDLE * (1 - size), was.y() + was.size() * (y + high / 2) * (1 - size), was.size() * size));
        c.paint.strong(part);
        c.glass(x, y, wide, high, 8, Canvas.sheet());
        c.item(look, Canvas.MIDDLE - 9, y + 4, 18);
        String name = look.getName().getString() + (look.getCount() > 1 ? " \u00d7" + look.getCount() : "");
        c.boldCentered(c.boldFit(name, 0.46F, wide - 6), Canvas.MIDDLE, y + 25.5F, 0.46F, Canvas.INK);
        for (int i = 0; i < words.size(); i++) c.centered(words.get(i), Canvas.MIDDLE, y + 32.4F + i * 4.6F, 0.38F, Canvas.SOFT);
        c.paint.shift(was);
        c.paint.strong(1);
    }

    // ---------------------------------------------------------------- the last yes

    private static final float PAY = 62;

    private void authorize(Canvas c, Trades.Deal one, long now) {
        boolean done = one.stage == Trades.Stage.DONE, runs = one.stage == Trades.Stage.RUNS;
        String name = Contacts.name(one.with);
        c.boldCentered(Canvas.say("trade"), Canvas.MIDDLE, PAY + 5, 0.52F, Canvas.INK);
        float y = PAY + 14;
        y = line(c, Canvas.say("trade_giving"), one.give, y);
        y = line(c, Canvas.say("trade_getting"), one.get, y);
        Contacts.face(c, one.with, LEFT + 4, y + 2, 8);
        c.text(c.fit(name, 0.42F, WIDE - 40), LEFT + 15, y + 4.6F, 0.42F, Canvas.INK);
        if (one.place != null) c.right(c.fit(one.place.name(), 0.38F, 32), RIGHT - 4, y + 4.8F, 0.38F, Canvas.SOFT);
        float middle = Canvas.BOTTOM - Pose.HOME - 21;
        if (done) {
            float part = Math.min(1, (now - finished) / 260F), big = 9 * (1 - (1 - part) * (1 - part));
            c.ring(Canvas.MIDDLE, middle, 9, 1, 1, Canvas.GREEN);
            c.mark(Canvas.Mark.CHECK, Canvas.MIDDLE - big * 0.6F, middle - big * 0.6F, big * 1.2F, Canvas.GREEN);
            c.boldCentered(Canvas.say("done"), Canvas.MIDDLE, middle + 13, 0.44F, Canvas.GREEN);
        } else if (runs && one.swap != null) {
            float at = now % 1100 / 1100F;
            c.ring(Canvas.MIDDLE, middle, 9, 1, 1, Canvas.LINE);
            if (one.swap.step == Swap.Step.BACK) c.arc(Canvas.MIDDLE, middle, 9, 1, at, at + 0.25F, Canvas.ORANGE, Canvas.ORANGE);
            else {
                shown = Phone.toward(shown, one.swap.part(), 0.12F);
                c.ring(Canvas.MIDDLE, middle, 9, 1, Math.max(0.02F, shown), Canvas.BLUE);
            }
            c.mark(Canvas.Mark.TRADE, Canvas.MIDDLE - 4.6F, middle - 4.6F, 9.2F, Canvas.INK);
            c.boldCentered(Canvas.say("trade_step_" + one.swap.step.name().toLowerCase(java.util.Locale.ROOT)), Canvas.MIDDLE, middle + 13, 0.44F, Canvas.SOFT);
        } else if (one.pays) {
            float at = now % 1100 / 1100F;
            c.ring(Canvas.MIDDLE, middle, 9, 1, 1, Canvas.LINE);
            c.arc(Canvas.MIDDLE, middle, 9, 1, at, at + 0.25F, Canvas.BLUE, Canvas.BLUE);
            c.mark(Canvas.Mark.CHECK, Canvas.MIDDLE - 4.4F, middle - 4.4F, 8.8F, Canvas.BLUE);
            c.boldCentered(c.boldFit(Canvas.say("trade_waiting_for", name), 0.44F, WIDE), Canvas.MIDDLE, middle + 13, 0.44F, Canvas.SOFT);
        } else {
            shown = 0;
            String trouble = one.trouble();
            if (trouble != null) c.centered(c.fit(Canvas.say(trouble, name), 0.4F, WIDE), Canvas.MIDDLE, middle - 7, 0.4F, Canvas.ORANGE);
            else if (one.theirPay) c.centered(c.fit(Canvas.say("trade_they_authorized", name), 0.4F, WIDE), Canvas.MIDDLE, middle - 7, 0.4F, Canvas.SOFT);
            c.button(Canvas.say("trade_authorize"), LEFT + 3, middle, WIDE - 6, 13, trouble == null ? Canvas.BLUE : Canvas.GRAY, () -> trades().pay(one));
        }
    }

    private float shown;

    private float line(Canvas c, String text, List<ItemStack> all, float y) {
        c.text(text, LEFT + 4, y + 4.4F, 0.42F, Canvas.SOFT);
        int most = (int) ((WIDE - 30) / 9.4F), count = Math.min(all.size(), all.size() > most ? most - 1 : most);
        float x = RIGHT - 4;
        if (all.isEmpty()) c.right(Canvas.say("trade_none"), x, y + 4.4F, 0.42F, Canvas.INK);
        if (count < all.size()) {
            String more = "+" + (all.size() - count);
            c.boldRight(more, x, y + 4.4F, 0.4F, Canvas.INK);
            x -= 9.4F;
        }
        for (int i = count - 1; i >= 0; i--) {
            x -= 8.6F;
            c.item(all.get(i), x, y + 1, 8.6F);
            if (all.get(i).getCount() > 1) {
                String number = String.valueOf(all.get(i).getCount());
                c.boldRight(number, x + 9.2F, y + 7.4F, 0.3F, 0xC0000000);
                c.boldRight(number, x + 9, y + 7.2F, 0.3F, Canvas.WHITE);
            }
            x -= 0.8F;
        }
        c.rect(LEFT + 4, y + 11.4F, WIDE - 8, 0.24F, Canvas.LINE);
        return y + 11.6F;
    }

    // ---------------------------------------------------------------- one that's over

    private void receipt(Canvas c) {
        Trades.Receipt one = receipt;
        if (one == null) return;
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        float y = Canvas.LIST + 4;
        Contacts.face(c, one.with, Canvas.MIDDLE - FACE / 2, y, FACE);
        c.boldCentered(c.boldFit(Contacts.name(one.with), 0.52F, WIDE), Canvas.MIDDLE, y + FACE + 3, 0.52F, Canvas.INK);
        var at = Instant.ofEpochMilli(one.time).atZone(ZoneId.systemDefault());
        c.centered(DateTimeFormatter.ofPattern("MMMM d, h:mm a").format(at), Canvas.MIDDLE, y + FACE + 9, 0.38F, Canvas.SOFT);
        y += FACE + 16;
        y = pile(c, Canvas.say("trade_gave"), read(one.gave), null, Canvas.say("trade_nothing"), y) + 5;
        y = pile(c, Canvas.say("trade_got"), read(one.got), null, Canvas.say("trade_nothing"), y) + 5;
        Rows rows = new Rows(c, y).card(1).act(Canvas.say("delete_trade"), Canvas.RED, () -> {
            trades().forget(one);
            go(Place.CARDS, false);
        }).end();
        c.clip();
        c.title(Canvas.say("trade"), this::back);
    }
}
