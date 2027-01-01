package com.studiobing.ophone;

import com.mojang.serialization.DynamicOps;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Two phones that trade with each other, from the first question to the receipt, and everything that can come up on the way. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class WalletTest {
    /** One of the two, with its own inventory, on a server that passes on what they say. */
    private static class Side implements Trades.Market, Lines.Post {
        final Phone phone;
        final String name;
        final SwapTest.Side box;
        final List<String> said = new ArrayList<>();
        Side other;
        /** What's still on its way. */
        List<String> holds;
        String trouble;
        boolean here = true, looks = true, straight = true;

        Side(Phone phone, String name, SwapTest.Side box) {
            this.phone = phone;
            this.name = name;
            this.box = box;
            phone.trades.market = this;
            phone.lines.post = this;
        }

        @Override
        public String me() {
            return name;
        }

        @Override
        public boolean reaches(String player) {
            return here && player.equals(other.name);
        }

        @Override
        public boolean straight(String player) {
            return straight;
        }

        @Override
        public void straight(String player, String text) {
            said.add(text);
            if (holds != null) holds.add(text);
            else assertTrue(other.phone.lines.signal(false, name, text), text);
        }

        @Override
        public void whisper(String player, List<String> texts) {
            for (String text : texts) {
                assertTrue(text.length() < 230, text);
                straight(player, text);
            }
        }

        private static Trades.Spot chest(int x) {
            return new Trades.Spot("minecraft:overworld", new BlockPos(x, 64, -20), x == 12 ? "Chest" : x == 13 ? "Barrel" : "Shulker Box", new ItemStack(x == 12 ? Items.CHEST : x == 13 ? Items.BARREL : Items.PURPLE_SHULKER_BOX));
        }

        @Override
        public List<Trades.Spot> near() {
            return List.of(chest(12), chest(13), chest(14));
        }

        @Override
        public Trades.Spot spot(String map, BlockPos pos) {
            return chest(pos.getX());
        }

        @Override
        public String trouble(Trades.Deal deal) {
            return trouble;
        }

        @Override
        public List<ItemStack> bag() {
            return Arrays.asList(box.bag);
        }

        @Override
        public Swap.Table table(BlockPos pos) {
            return box;
        }

        @Override
        public DynamicOps<NbtElement> ops() {
            return TestWorld.registries.getOps(NbtOps.INSTANCE);
        }

        @Override
        public boolean looks(Trades.Deal deal) {
            return looks;
        }

        @Override
        public void still() {
        }

        @Override
        public boolean same(Trades.Spot spot, BlockPos pos) {
            return spot.pos().equals(pos);
        }
    }

    private SwapTest.Server server;
    private Side me, kai;

    private static ItemStack sword() {
        ItemStack sword = new ItemStack(Items.NETHERITE_SWORD);
        var all = TestWorld.registries.getOrThrow(RegistryKeys.ENCHANTMENT);
        sword.addEnchantment(all.getOrThrow(Enchantments.SHARPNESS), 5);
        sword.addEnchantment(all.getOrThrow(Enchantments.LOOTING), 3);
        sword.addEnchantment(all.getOrThrow(Enchantments.MENDING), 1);
        sword.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Moonlight"));
        sword.set(DataComponentTypes.DAMAGE, 41);
        return sword;
    }

    private static ItemStack box() {
        ItemStack box = new ItemStack(Items.PURPLE_SHULKER_BOX);
        box.set(DataComponentTypes.CONTAINER, ContainerComponent.fromStacks(List.of(new ItemStack(Items.TNT, 64), new ItemStack(Items.ENDER_PEARL, 16), sword())));
        return box;
    }

    private void both(Phone mine, Path folder) throws Exception {
        server = new SwapTest.Server(new Random(4), 2, 4);
        for (int i = 0; i < 2; i++) server.sides[i] = new SwapTest.Side(server, i);
        Settings settings = new Settings(folder.resolve("kai.json"));
        Phone theirs = new Phone(settings, new Web(folder.resolve("kai"), settings, List.of()), new Photos(folder.resolve("kaiphotos")), Voice.NONE);
        theirs.trades.enter(folder.resolve("kaiworld"));
        me = new Side(mine, "OddSense_", server.sides[0]);
        kai = new Side(theirs, "Kai", server.sides[1]);
        me.other = kai;
        kai.other = me;
        ItemStack[] bag = me.box.bag;
        bag[0] = sword();
        bag[1] = new ItemStack(Items.DIAMOND, 23);
        bag[2] = new ItemStack(Items.COOKED_BEEF, 41);
        bag[4] = new ItemStack(Items.EMERALD, 64);
        bag[5] = new ItemStack(Items.EMERALD, 17);
        bag[8] = new ItemStack(Items.WATER_BUCKET);
        bag[12] = new ItemStack(Items.OAK_LOG, 64);
        bag[13] = new ItemStack(Items.EMERALD_BLOCK, 3);
        bag[14] = new ItemStack(Items.NETHERITE_INGOT, 2);
        bag[17] = new ItemStack(Items.GOLDEN_APPLE, 6);
        bag[20] = box();
        bag[30] = new ItemStack(Items.SPYGLASS);
        ItemStack[] his = kai.box.bag;
        his[0] = new ItemStack(Items.TRIDENT);
        his[3] = new ItemStack(Items.GOLD_INGOT, 60);
        his[9] = box();
        his[10] = new ItemStack(Items.ENDER_PEARL, 16);
    }

    private void tick(int times) {
        MinecraftClient client = MinecraftClient.getInstance();
        for (int i = 0; i < times; i++) {
            if (me.here) me.phone.trades.tick(client);
            if (kai.here) kai.phone.trades.tick(client);
            server.tick();
        }
    }

    /** What's been picked is told after a moment. */
    private void told() throws Exception {
        Thread.sleep(800);
        tick(1);
    }

    private static Trades.Deal deal(Side of) {
        return of.phone.trades.with(of.other.name);
    }

    private Trades.Deal open() {
        me.phone.trades.ask("Kai");
        kai.phone.trades.accept(deal(kai));
        me.phone.trades.place(deal(me), me.near().getFirst());
        return deal(me);
    }

    @Test
    void agrees() throws Exception {
        Studio.open();
        new Stage(null, false);
        Path folder = Files.createTempDirectory("ophone-wallet");
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new net.minecraft.client.option.KeyBinding("key.ophone.open", net.minecraft.client.util.InputUtil.Type.KEYSYM, 89, net.minecraft.client.option.KeyBinding.Category.MISC);
        Phone phone = new Phone(settings, new Web(folder, settings, List.of()), new Photos(folder.resolve("photos")), Voice.NONE);
        phone.trades.enter(folder.resolve("world"));
        both(phone, folder);
        me.looks = kai.looks = false;

        // Asked and answered.
        me.phone.trades.ask("Kai");
        assertEquals(Trades.Stage.ASKING, deal(me).stage);
        assertEquals(Trades.Stage.ASKED, deal(kai).stage);
        assertEquals("Wants to trade", kai.phone.notices.all().getFirst().text());
        kai.phone.trades.accept(deal(kai));
        assertEquals(Trades.Stage.OPEN, deal(me).stage);
        assertEquals("Accepted the trade", me.phone.notices.all().getFirst().text());
        assertEquals(0, kai.phone.notices.count(App.WALLET));
        me.looks = kai.looks = true;

        Trades.Deal mine = deal(me), his = deal(kai);
        assertFalse(me.phone.trades.ready(mine));
        me.phone.trades.place(mine, me.near().getFirst());
        assertEquals("Chest", his.place.name());
        // The other one can set it too.
        kai.phone.trades.place(his, kai.near().get(1));
        assertEquals("Barrel", mine.place.name());

        // Everything about an item gets there.
        assertTrue(me.phone.trades.give(mine, List.of(sword(), new ItemStack(Items.EMERALD, 40))));
        assertFalse(me.phone.trades.ready(mine), "The other phone doesn't know yet");
        kai.phone.trades.give(his, List.of(new ItemStack(Items.TRIDENT), box()));
        told();
        assertTrue(ItemStack.areEqual(sword(), his.get.getFirst()));
        assertTrue(ItemStack.areEqual(box(), mine.get.get(1)));

        me.phone.trades.confirm(mine);
        assertTrue(mine.yes && his.theirYes && !his.yes);
        // Any change takes it back, on both phones.
        kai.phone.trades.give(his, List.of(new ItemStack(Items.TRIDENT)));
        assertFalse(his.theirYes);
        kai.phone.trades.confirm(his);
        assertFalse(his.yes, "Not before the other phone knows about the change");
        told();
        assertFalse(mine.yes);
        assertEquals(1, mine.get.size());
        kai.phone.trades.confirm(his);
        assertTrue(mine.theirYes);
        kai.phone.trades.place(his, kai.near().getFirst());
        assertFalse(mine.theirYes || his.yes);
        kai.phone.trades.confirm(his);
        me.phone.trades.pay(mine);
        assertFalse(mine.pays, "Both have to confirm it first");
        me.phone.trades.confirm(mine);
        assertTrue(mine.yes && mine.theirYes && his.yes && his.theirYes);

        // Somebody comes too close.
        me.trouble = "trade_crowd";
        me.phone.trades.pay(mine);
        assertFalse(mine.pays);
        me.trouble = null;
        me.phone.trades.pay(mine);
        assertTrue(mine.pays && his.theirPay);
        // Whoever puts the phone away doesn't want it anymore.
        me.looks = false;
        tick(1);
        assertFalse(mine.pays || his.theirPay);
        me.looks = true;
        me.phone.trades.pay(mine);
        kai.phone.trades.pay(his);
        assertEquals(Trades.Stage.RUNS, mine.stage);
        assertEquals(Trades.Stage.RUNS, his.stage);
        assertTrue(me.phone.trades.busy() && kai.phone.trades.busy());
        assertTrue(me.phone.trades.catches(new net.minecraft.client.gui.screen.ingame.GenericContainerScreen(net.minecraft.screen.GenericContainerScreenHandler.createGeneric9x3(0, bagOf()), bagOf(), Text.empty())));
        me.phone.trades.end(mine);
        assertEquals(Trades.Stage.RUNS, mine.stage, "Nobody gets out of it now");
        boolean wrote = false;
        for (int i = 0; i < 600 && !(mine.stage.over() && his.stage.over()); i++) {
            tick(1);
            if (me.phone.trades.stuck() != null) wrote |= Files.readString(folder.resolve("world/trades.json")).contains("\"stuck\": {");
        }
        assertTrue(wrote, "Written down while something's inside");
        assertEquals(Trades.Stage.DONE, mine.stage);
        assertEquals(Trades.Stage.DONE, his.stage);
        assertNull(me.phone.trades.stuck());
        assertEquals(41, me.box.has(Items.EMERALD));
        assertEquals(40, kai.box.has(Items.EMERALD));
        assertEquals(1, me.box.has(Items.TRIDENT));
        assertEquals(0, me.box.has(Items.NETHERITE_SWORD));
        assertTrue(Arrays.stream(kai.box.bag).anyMatch(one -> ItemStack.areEqual(one, sword())));

        // It's still there after a restart.
        me.phone.trades.enter(folder.resolve("world"));
        assertEquals(1, me.phone.trades.past().size());
        assertEquals("Kai", me.phone.trades.past().getFirst().with);
        assertEquals(2, Parcel.open(me.phone.trades.past().getFirst().gave, me.ops()).size());

        // The game ends while something's inside.
        kai.phone.trades.deals.clear();
        Trades.Deal next = open(), hisNext = deal(kai);
        me.phone.trades.give(next, List.of(new ItemStack(Items.DIAMOND, 5)));
        told();
        me.phone.trades.confirm(next);
        kai.phone.trades.confirm(hisNext);
        me.phone.trades.pay(next);
        kai.phone.trades.pay(hisNext);
        for (int i = 0; i < 300 && me.phone.trades.stuck() == null; i++) tick(1);
        me.phone.trades.enter(null);
        me.phone.trades.enter(folder.resolve("world"));
        assertNotNull(me.phone.trades.stuck());
        assertEquals("Chest", me.phone.trades.stuck().name);
        assertEquals(12, me.phone.trades.stuck().x);
        me.phone.notices.clear();
        me.here = kai.here = true;
        for (int i = 0; i < 70; i++) me.phone.trades.tick(MinecraftClient.getInstance());
        assertEquals("Trade Interrupted", me.phone.notices.all().getFirst().title());
        me.phone.trades.found();

        // Both ask at the same moment.
        me.phone.trades.deals.clear();
        kai.phone.trades.deals.clear();
        List<String> held = new ArrayList<>();
        kai.phone.lines.post = new Lines.Post() {
            @Override
            public boolean reaches(String player) {
                return true;
            }

            @Override
            public boolean straight(String player) {
                return true;
            }

            @Override
            public void straight(String player, String text) {
                held.add(text);
            }

            @Override
            public void whisper(String player, List<String> texts) {
                held.addAll(texts);
            }
        };
        kai.phone.trades.ask("OddSense_");
        kai.phone.lines.post = kai;
        me.phone.trades.ask("Kai");
        for (String text : held) me.phone.lines.signal(false, "Kai", text);
        assertEquals(1, me.phone.trades.deals.size());
        assertEquals(1, kai.phone.trades.deals.size());
        assertEquals(deal(me).id, deal(kai).id);
        assertEquals(Trades.Stage.OPEN, deal(me).stage);
        assertEquals(Trades.Stage.OPEN, deal(kai).stage);
        assertNotEquals(deal(me).mine, deal(kai).mine);

        // Somebody who isn't in it can't do anything to it, and nonsense does nothing.
        String id = deal(me).id;
        for (String text : new String[]{"end " + id, "place " + id + " 9 minecraft:overworld 1 2 3"}) me.phone.lines.signal(false, "Zuri", "[oPhone] Trade " + text);
        assertEquals(Trades.Stage.OPEN, deal(me).stage);
        assertNull(deal(me).place);
        for (String text : new String[]{"offer " + id + " 5 !!!", "offer " + id + " 6 AAAA", "place " + id + " x y", "place " + id + " 99999999999 a 1 2 3", "ok " + id, "pay " + id + " abc", "go " + id + " ffff ffff",
            "seen", "offer " + id + " 7 " + "A".repeat(4000), "ask", "ask zzz"}) me.phone.lines.signal(false, "Kai", "[oPhone] Trade " + text);
        assertTrue(deal(me).strange);
        assertFalse(deal(me).theirYes || deal(me).theirPay);
        assertEquals("trade_no_place", deal(me).trouble());

        // They leave.
        me.here = false;
        me.phone.trades.tick(MinecraftClient.getInstance());
        assertNull(deal(me));
        assertEquals("trade_gone", me.phone.trades.deals.getFirst().why);
    }

    private Phone fresh(Path folder) throws Exception {
        Studio.open();
        new Stage(null, false);
        Settings settings = new Settings(folder.resolve("ophone.json"));
        OPhone.key = new net.minecraft.client.option.KeyBinding("key.ophone.open", net.minecraft.client.util.InputUtil.Type.KEYSYM, 89, net.minecraft.client.option.KeyBinding.Category.MISC);
        Phone phone = new Phone(settings, new Web(folder, settings, List.of()), new Photos(folder.resolve("photos")), Voice.NONE);
        phone.trades.enter(folder.resolve("world"));
        both(phone, folder);
        return phone;
    }

    /** Up to where both have authorized it. */
    private void pay(List<ItemStack> mine, List<ItemStack> his) throws Exception {
        open();
        me.phone.trades.give(deal(me), mine);
        kai.phone.trades.give(deal(kai), his);
        told();
        me.phone.trades.confirm(deal(me));
        kai.phone.trades.confirm(deal(kai));
        me.phone.trades.pay(deal(me));
        kai.phone.trades.pay(deal(kai));
    }

    /** One phone has started and says where everything goes before the other one knows that it's on. */
    @Test
    void early() throws Exception {
        fresh(Files.createTempDirectory("ophone-early"));
        open();
        me.phone.trades.give(deal(me), List.of(new ItemStack(Items.DIAMOND, 5)));
        kai.phone.trades.give(deal(kai), List.of(new ItemStack(Items.TRIDENT)));
        told();
        me.phone.trades.confirm(deal(me));
        kai.phone.trades.confirm(deal(kai));
        // Whoever says where everything goes gets both first.
        Side first = deal(me).mine ? me : kai, second = first == me ? kai : me;
        first.phone.trades.pay(deal(first));
        first.holds = new ArrayList<>();
        second.phone.trades.pay(deal(second));
        Trades.Deal one = deal(me), other = deal(kai);
        for (int i = 0; i < 20; i++) tick(1);
        List<String> late = first.holds;
        first.holds = null;
        for (String text : late) assertTrue(second.phone.lines.signal(false, first.name, text));
        for (int i = 0; i < 900 && !(one.stage.over() && other.stage.over()); i++) tick(1);
        assertEquals(Trades.Stage.DONE, one.stage, one.why);
        assertEquals(Trades.Stage.DONE, other.stage, other.why);
        assertEquals(1, me.box.has(Items.TRIDENT));
        assertEquals(5, kai.box.has(Items.DIAMOND));
    }

    /** Somebody loses the connection with their things in the container. The one who's still there can't get at them. */
    @Test
    void locked() throws Exception {
        Path folder = Files.createTempDirectory("ophone-locked");
        fresh(folder);
        pay(List.of(new ItemStack(Items.EMERALD, 40)), List.of(new ItemStack(Items.TRIDENT), new ItemStack(Items.GOLD_INGOT, 60)));
        Trades.Deal mine = deal(me);
        BlockPos chest = mine.place.pos();
        assertNull(me.phone.trades.lock(chest));
        for (int i = 0; i < 300 && kai.phone.trades.stuck() == null; i++) tick(1);
        // Until something of theirs is in there.
        for (int i = 0; i < 300 && kai.box.has(Items.TRIDENT) > 0; i++) tick(1);
        assertEquals(0, kai.box.has(Items.TRIDENT));
        kai.here = false;
        kai.phone.trades.enter(null);
        for (int i = 0; i < 1500 && mine.stage == Trades.Stage.RUNS; i++) tick(1);
        assertEquals(Trades.Stage.OPEN, mine.stage, "nothing has happened, so it can be tried again");
        assertEquals(81, me.box.has(Items.EMERALD), "everything's back");
        assertNull(me.phone.trades.stuck());
        assertEquals("Kai", me.phone.trades.lock(chest));
        assertNull(me.phone.trades.lock(chest.up()));
        // They're back and have looked after it.
        kai.here = true;
        kai.phone.trades.enter(folder.resolve("kaiworld"));
        assertNotNull(kai.phone.trades.stuck());
        assertNull(kai.phone.trades.lock(chest));
        kai.phone.trades.found();
        assertNull(me.phone.trades.lock(chest));

        // Now they're gone just before they'd take what's theirs.
        me.phone.trades.deals.clear();
        kai.phone.trades.deals.clear();
        both(me.phone, Files.createTempDirectory("ophone-locked"));
        pay(List.of(new ItemStack(Items.EMERALD, 40)), List.of(new ItemStack(Items.TRIDENT)));
        mine = deal(me);
        Swap his = deal(kai).swap;
        for (int i = 0; i < 600 && his.step != Swap.Step.WAITING && his.step != Swap.Step.TAKING; i++) tick(1);
        kai.here = false;
        kai.phone.trades.enter(null);
        for (int i = 0; i < 1500 && mine.stage == Trades.Stage.RUNS; i++) tick(1);
        assertEquals(Trades.Stage.DONE, mine.stage);
        assertEquals(1, me.box.has(Items.TRIDENT));
        assertEquals("Kai", me.phone.trades.lock(chest), "the emeralds are theirs now");
    }

    private static net.minecraft.entity.player.PlayerInventory bagOf() {
        return MinecraftClient.getInstance().player.getInventory();
    }

    /** Everything that fits, and what doesn't. */
    @Test
    void parcels() throws Exception {
        Studio.open();
        var ops = TestWorld.registries.getOps(NbtOps.INSTANCE);
        List<ItemStack> all = new ArrayList<>();
        for (int i = 0; i < 27; i++) all.add(box());
        String text = Parcel.pack(all, ops);
        assertNotNull(text);
        System.out.println("27 shulker boxes: " + text.length() + " letters, one sword: " + Parcel.pack(List.of(sword()), ops).length() + ", a stack of dirt: " + Parcel.pack(List.of(new ItemStack(Items.DIRT, 64)), ops).length());
        List<ItemStack> back = Parcel.open(text, ops);
        for (int i = 0; i < 27; i++) assertTrue(ItemStack.areEqual(all.get(i), back.get(i)));
        ItemStack book = new ItemStack(Items.PAPER);
        StringBuilder long1 = new StringBuilder();
        Random random = new Random(1);
        for (int i = 0; i < 9000; i++) long1.append((char) ('a' + random.nextInt(26)));
        book.set(DataComponentTypes.CUSTOM_NAME, Text.literal(long1.toString()));
        assertNull(Parcel.pack(List.of(book), ops));
        for (String bad : new String[]{"", "A", "####", "x".repeat(5000), text.substring(0, 60)}) assertNull(Parcel.open(bad, ops), bad.length() + "");
        List<ItemStack> bag = new ArrayList<>();
        for (int i = 0; i < 36; i++) bag.add(new ItemStack(Items.DIRT, 64));
        assertFalse(Parcel.fits(bag, List.of(), List.of(new ItemStack(Items.DIRT, 1))));
        assertTrue(Parcel.fits(bag, List.of(new ItemStack(Items.DIRT, 1)), List.of(new ItemStack(Items.DIRT, 1))));
        assertFalse(Parcel.fits(bag, List.of(new ItemStack(Items.DIRT, 1)), List.of(new ItemStack(Items.STONE, 1))));
        assertTrue(Parcel.fits(bag, List.of(new ItemStack(Items.DIRT, 64)), List.of(new ItemStack(Items.STONE, 64))));
        assertTrue(Parcel.has(bag, List.of(new ItemStack(Items.DIRT, 64), new ItemStack(Items.DIRT, 64))));
        assertFalse(Parcel.has(bag, List.of(new ItemStack(Items.STONE, 1))));
    }

    /** All of it with a finger, to look at. */
    @Test
    void looks() throws Exception {
        Shots shots = new Shots("wallet");
        shots.wide = 330;
        shots.across = 5;
        Phone phone = shots.phone;
        both(phone, shots.folder);
        Finger finger = shots.finger;
        // What the phone shows counts, like in the game.
        me = new Side(phone, "OddSense_", server.sides[0]) {
            @Override
            public boolean looks(Trades.Deal deal) {
                return phone.page() instanceof WalletPage page && page.shows(deal);
            }
        };
        me.other = kai;
        kai.other = me;
        phone.chats.phones.told(List.of("Kai", "Noor", "Zuri"));
        phone.open(App.WALLET);
        finger.pause(500);
        shots.take("Wallet");
        phone.home();
        kai.phone.trades.ask("OddSense_");
        finger.pause(400);
        shots.take("Asked");
        phone.notices.all().getFirst().open().run();
        finger.pause(500);
        shots.take("Accept or not");
        phone.trades.accept(deal(me));
        finger.pause(200);
        shots.take("No container yet");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - Pose.HOME - 8);
        finger.pause(500);
        shots.take("Containers");
        finger.click(Canvas.MIDDLE, Canvas.LIST + 9);
        finger.pause(500);
        assertEquals("Chest", deal(me).place.name());
        kai.phone.trades.give(deal(kai), List.of(new ItemStack(Items.TRIDENT), box(), new ItemStack(Items.ENDER_PEARL, 16)));
        told();
        shots.take("Their items");
        // The plus.
        finger.click(Rows.LEFT + 8, Canvas.LIST + 3 + 28 + 14 + 5 + 6.4F + 8);
        finger.pause(500);
        shots.take("Picking");
        finger.click(Rows.LEFT + 8, Canvas.LIST + 10);
        finger.click(Rows.LEFT + 8 + (Rows.WIDE - 6) / Canvas.columns(5) * 3, Canvas.LIST + 10);
        finger.pause(200);
        assertEquals(2, deal(me).give.size());
        shots.take("Picked");
        float y = Canvas.BOTTOM - Pose.HOME - 9;
        finger.carry(Rows.RIGHT - 25, y, Rows.LEFT + 32, y, 100);
        int some = deal(me).give.get(1).getCount();
        shots.take("Fewer of them");
        if (some == 64) shots.save();
        assertTrue(some > 3 && some < 60, "slid to " + some);
        finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6F);
        told();
        finger.pause(400);
        shots.take("Ready to confirm");
        finger.click(Rows.LEFT + 8, Canvas.LIST + 3 + 28 + 14 + 5 + 6.4F + 8);
        finger.pause(300);
        shots.take("A closer look");
        var words = WalletPage.class.getDeclaredField("words");
        words.setAccessible(true);
        assertTrue(((List<?>) words.get(phone.page())).size() >= 4, "Its enchantments");
        phone.back();
        finger.pause(300);
        me.trouble = "trade_hopper";
        shots.take("Something's in the way");
        me.trouble = null;
        kai.phone.trades.confirm(deal(kai));
        finger.pause(100);
        shots.take("They have confirmed");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - Pose.HOME - 8);
        finger.pause(200);
        assertTrue(deal(me).yes);
        shots.take("Both have");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - Pose.HOME - 8);
        finger.pause(600);
        shots.take("Authorize");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - Pose.HOME - 15);
        finger.pause(200);
        assertTrue(deal(me).pays);
        shots.take("Waiting for them");
        Trades.Deal one = deal(me);
        kai.phone.trades.pay(deal(kai));
        assertEquals(Trades.Stage.RUNS, one.stage);
        for (int i = 0; i < 16; i++) tick(1);
        finger.pause(100);
        shots.take("The games do it");
        // Nothing gets in its way now.
        finger.click(Canvas.X + 8, Canvas.TOP + 5.6F);
        phone.shade.over = Shade.Over.NONE;
        assertEquals(App.WALLET, finger.app());
        for (int i = 0; i < 400 && one.stage != Trades.Stage.DONE; i++) tick(1);
        assertEquals(Trades.Stage.DONE, one.stage);
        finger.pause(500);
        shots.take("Done");
        finger.pause(1900);
        shots.take("All of it");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - Pose.HOME - 8);
        finger.pause(500);
        phone.trades.past().add(copy(phone.trades.past().getFirst(), "Zuri", 90_000_000L));
        phone.trades.past().add(copy(phone.trades.past().getFirst(), "Noor", 400_000_000L));
        kai.phone.trades.ask("OddSense_");
        shots.take("Wallet later");
        phone.settings.look().dark = true;
        phone.settings.look().automatic = false;
        shots.take("In the dark");
        phone.trades.end(deal(me));
        finger.wheel(Canvas.MIDDLE, 120, 4);
        finger.pause(200);
        shots.take("Farther down");
        shots.save();
    }

    private static Trades.Receipt copy(Trades.Receipt of, String with, long ago) {
        Trades.Receipt one = new Trades.Receipt();
        one.with = with;
        one.gave = of.got;
        one.got = of.gave;
        one.place = of.place;
        one.time = of.time - ago;
        return one;
    }
}
