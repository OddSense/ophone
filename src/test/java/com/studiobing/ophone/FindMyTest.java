package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.HorseEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.DyeColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Two friends who share where they are, and everything that belongs to one of them. */
@EnabledIfSystemProperty(named = "behind", matches = ".+")
class FindMyTest {
    private static final long HOUR = 3_600_000;

    /** Everything can be said again right away, as if enough time had gone by. */
    private static void later(Couple.Side side) throws Exception {
        for (FindMy.Friend one : side.phone.findmy.friends()) for (String field : new String[]{"asked", "answered", "told", "noticed"}) {
            var at = FindMy.Friend.class.getDeclaredField(field);
            at.setAccessible(true);
            at.setLong(one, Math.max(0, at.getLong(one) - HOUR));
        }
    }

    private static FindMy.Friend friend(Couple.Side side) {
        return side.phone.findmy.of(side.other.uuid);
    }

    /** Looks at the map for a moment. */
    private static void looks(Couple c, Couple.Side side) throws Exception {
        later(side);
        later(side.other);
        side.phone.findmy.looks(friend(side));
        c.ticks(5);
        c.ticks(5);
    }

    private static boolean share(Couple.Side side, long until) throws Exception {
        boolean[] worked = {false};
        side.turn(() -> worked[0] = side.phone.findmy.share(side.other.name, until));
        return worked[0];
    }

    private static List<String> notices(Phone phone) {
        return phone.notices.all().stream().filter(one -> one.app() == App.FINDMY).map(one -> one.title() + ": " + one.text()).toList();
    }

    @Test
    void shares() throws Exception {
        Couple c = new Couple("findmy-shares");
        FindMy mine = c.me.phone.findmy, theirs = c.kai.phone.findmy;
        // Nobody finds out anything by asking.
        c.me.turn(() -> assertTrue(mine.ask("Kai")));
        c.arrives();
        assertEquals(List.of("OddSense_: Asks to follow location"), notices(c.kai.phone));
        assertFalse(friend(c.me).theirs);
        c.kai.phone.lines.signal(false, "OddSense_", "[oPhone] Find where");
        c.kai.phone.lines.signal(false, "Noor", "[oPhone] Find where");
        c.arrives();
        assertTrue(c.kai.said.stream().noneMatch(one -> one.contains("Find at")), c.kai.said::toString);

        assertTrue(share(c.kai, FindMy.FOREVER));
        assertFalse(friend(c.kai).asks);
        c.arrives();
        FindMy.Friend kai = friend(c.me);
        assertTrue(kai.theirs);
        assertEquals(List.of("Kai: Shared a location"), notices(c.me.phone));
        assertFalse(mine.placed(kai));
        // Nobody looks, so nobody asks.
        int before = c.kai.said.size();
        c.ticks(100);
        assertEquals(before, c.kai.said.size());
        looks(c, c.me);
        assertEquals("[oPhone] Find at 30.5 " + c.kai.y + " 26.5 minecraft:overworld", c.kai.said.getLast());
        assertTrue(mine.live(kai));
        assertArrayEquals(new double[]{30.5, c.kai.y, 26.5}, mine.at(kai));
        assertEquals("minecraft:overworld", mine.place(kai).world());
        // It goes along with them.
        c.kai.at(44.5, 20.5, 0);
        looks(c, c.me);
        assertEquals(44.5, kai.x);
        // The other way around nothing's shared, and asking anyway only gets told that.
        c.me.said.clear();
        c.me.phone.lines.signal(false, "Kai", "[oPhone] Find where");
        c.arrives();
        assertEquals(List.of("[oPhone] Find stop"), c.me.said);
        assertTrue(kai.theirs);

        // It's over for both of them at once.
        c.kai.turn(() -> theirs.stop(friend(c.kai)));
        c.arrives();
        assertFalse(kai.theirs);
        assertFalse(mine.placed(kai));
        assertEquals(List.of(), mine.friends());
        looks(c, c.me);
        assertFalse(mine.placed(kai));

        // Once with an end.
        assertTrue(share(c.kai, System.currentTimeMillis() + HOUR));
        c.arrives();
        assertTrue(kai.theirs);
        looks(c, c.me);
        assertTrue(mine.live(kai));
        friend(c.kai).mine = System.currentTimeMillis() - 1;
        c.ticks(5);
        assertFalse(friend(c.kai).follows());
        assertFalse(kai.theirs);
        // And if the other phone's away by then, this one knows it by itself.
        assertTrue(share(c.kai, System.currentTimeMillis() + HOUR));
        c.arrives();
        kai.until = System.currentTimeMillis() - 1;
        c.me.ticks(5);
        assertFalse(kai.theirs);
        long day = FindMy.endOfDay() - System.currentTimeMillis();
        assertTrue(day > 0 && day <= 25 * HOUR);
        c.close();
    }

    /** Turned off, nothing leaves the phone, whoever may see it otherwise. */
    @Test
    void hides() throws Exception {
        Couple c = new Couple("findmy-hides");
        FindMy mine = c.me.phone.findmy;
        assertTrue(share(c.kai, FindMy.FOREVER));
        c.arrives();
        FindMy.Friend kai = friend(c.me);
        looks(c, c.me);
        assertTrue(mine.live(kai));
        c.kai.phone.look().findMe = false;
        looks(c, c.me);
        assertEquals("[oPhone] Find none", c.kai.said.getLast());
        assertFalse(mine.placed(kai));
        assertEquals(FindMy.Where.HIDDEN, kai.where);
        c.kai.phone.look().findMe = true;
        looks(c, c.me);
        assertTrue(mine.live(kai));
        // Without any signal there's no answer, and the last place stays.
        c.kai.phone.look().airplane = true;
        int said = c.kai.said.size();
        looks(c, c.me);
        assertEquals(said, c.kai.said.size());
        kai.seen -= 60_000;
        assertFalse(mine.live(kai));
        assertTrue(mine.placed(kai));
        c.kai.phone.look().airplane = false;
        // Somebody who's blocked isn't told anything anymore, and doesn't get through either.
        c.kai.phone.contacts.block(c.kai.phone.contacts.of(c.me.uuid), true);
        c.kai.ticks(5);
        c.arrives();
        assertNull(friend(c.kai));
        assertFalse(kai.theirs);
        c.kai.said.clear();
        c.me.turn(() -> mine.ask("Kai"));
        c.arrives();
        assertNull(friend(c.kai));
        assertEquals(List.of(), c.kai.said);
        c.kai.phone.contacts.block(c.kai.phone.contacts.of(c.me.uuid), false);
        // Requests can be turned off.
        c.kai.phone.look().findAsks = false;
        c.me.turn(() -> mine.ask("Kai"));
        c.arrives();
        assertNull(friend(c.kai));
        // What isn't a place or an address doesn't do anything.
        assertTrue(share(c.kai, FindMy.FOREVER));
        c.arrives();
        looks(c, c.me);
        for (String odd : new String[]{"at 1 2", "at 99999999999 1 1 minecraft:overworld", "at NaN 1 1 a:b", "on localhost", "on evil address", "share -5", "share", "none of it", "§4 hello"}) {
            c.me.phone.lines.signal(false, "Kai", "[oPhone] Find " + odd);
            assertEquals(30.5, kai.x, odd);
            assertNull(kai.address, odd);
            assertTrue(kai.theirs, odd);
            kai.where = FindMy.Where.ONLINE;
            kai.world = "minecraft:overworld";
        }
        c.close();
    }

    /** Where phones only have private messages for each other, there are few of them. */
    @Test
    void whispers() throws Exception {
        Couple c = new Couple("findmy-whispers");
        c.me.straight = c.kai.straight = false;
        assertTrue(share(c.kai, FindMy.FOREVER));
        c.arrives();
        looks(c, c.me);
        FindMy.Friend kai = friend(c.me);
        assertTrue(c.me.phone.findmy.live(kai));
        c.me.said.clear();
        c.kai.said.clear();
        long end = System.nanoTime() + 9_000_000_000L;
        while (System.nanoTime() < end) {
            c.me.phone.findmy.looks(kai);
            c.ticks(5);
            Thread.sleep(50);
        }
        assertTrue(c.me.said.size() >= 2 && c.me.said.size() <= 3, c.me.said::toString);
        assertEquals(c.me.said.size(), c.kai.said.size());
        // With a server that passes it on, it's as good as live.
        c.me.straight = c.kai.straight = true;
        c.me.said.clear();
        end = System.nanoTime() + 3_200_000_000L;
        while (System.nanoTime() < end) {
            c.me.phone.findmy.looks(kai);
            c.ticks(5);
            Thread.sleep(50);
        }
        assertTrue(c.me.said.size() >= 3 && c.me.said.size() <= 4, c.me.said::toString);
        c.close();
    }

    /** On two servers: only which one it is, and only if they want that. */
    @Test
    void elsewhere() throws Exception {
        Couple c = new Couple("findmy-elsewhere");
        FindMy mine = c.me.phone.findmy, theirs = c.kai.phone.findmy;
        assertTrue(share(c.kai, FindMy.FOREVER));
        c.arrives();
        looks(c, c.me);
        FindMy.Friend kai = friend(c.me);
        assertTrue(mine.live(kai));
        assertEquals(List.of(), c.kai.wrote);
        c.apart = true;
        c.kai.server = "play.example.net:25570";
        PictureTest.set(theirs, FindMy.class, "entered", System.currentTimeMillis() - 9000);
        c.kai.ticks(5);
        assertEquals(List.of("online"), c.kai.wrote);
        c.arrives();
        assertEquals(FindMy.Where.ONLINE, kai.where);
        assertNull(kai.address);
        c.me.turn(() -> assertFalse(mine.live(kai)));
        assertEquals(30.5, kai.x, "where they were last on this server");
        // The same again isn't news, however often it's looked at.
        PictureTest.set(friend(c.kai), FindMy.Friend.class, "told", System.currentTimeMillis() - 60_000);
        c.kai.ticks(20);
        assertEquals(1, c.kai.wrote.size());

        c.kai.phone.look().findServer = true;
        c.kai.ticks(5);
        c.arrives();
        assertEquals("on play.example.net:25570", c.kai.wrote.getLast());
        assertEquals("play.example.net:25570", kai.address);
        c.me.turn(() -> mine.copy(kai));
        assertEquals(List.of("play.example.net:25570"), c.copied);

        // Somebody who looks asks once in a while, and an old question isn't answered.
        looks(c, c.me);
        assertTrue(c.me.wrote.getLast().matches("where \\d+"), c.me.wrote::toString);
        assertEquals(3, c.kai.wrote.size());
        c.me.phone.findmy.looks(kai);
        c.ticks(50);
        assertEquals(3, c.kai.wrote.size());
        later(c.kai);
        c.kai.turn(() -> c.kai.phone.lines.letter("OddSense_", letter(c, "where " + (System.currentTimeMillis() / 1000 - 400))));
        assertEquals(3, c.kai.wrote.size());

        // A world of their own stays one.
        c.kai.server = "192.168.1.20";
        looks(c, c.me);
        assertEquals("own", c.kai.wrote.getLast());
        assertNull(kai.address);
        assertEquals(FindMy.Where.OWN, kai.where);
        c.kai.server = null;
        looks(c, c.me);
        assertEquals("own", c.kai.wrote.getLast());
        assertTrue(c.kai.wrote.stream().noneMatch(one -> one.contains("192")));
        c.kai.phone.look().findMe = false;
        looks(c, c.me);
        assertEquals("none", c.kai.wrote.getLast());
        assertFalse(mine.placed(kai));
        c.kai.phone.look().findMe = true;

        // Somebody far away can be shared with too, but only if they're in the address book.
        c.kai.turn(() -> theirs.stop(friend(c.kai)));
        c.arrives();
        assertFalse(kai.theirs);
        c.me.turn(() -> {
            assertTrue(mine.share("Kai", FindMy.FOREVER));
            assertFalse(mine.share("Milo", FindMy.FOREVER));
        });
        c.arrives();
        assertTrue(friend(c.kai).theirs);
        c.close();
    }

    private static com.studiobing.ophone.far.Letter letter(Couple c, String text) {
        return new com.studiobing.ophone.far.Letter("2", System.currentTimeMillis(), c.me.uuid, c.kai.uuid, com.studiobing.ophone.far.Letter.Kind.SIGN, "Find " + text, null, null, List.of());
    }

    @Test
    void addresses() {
        for (String open : new String[]{"play.example.net", "example.net:25570", "mc.example.co.uk.", "93.184.216.34", "93.184.216.34:25566", "[2606:2800:220:1::1]:25565", "172.32.0.1", "100.128.0.1"}) assertTrue(FindMy.open(open), open);
        for (String own : new String[]{null, "", "localhost", "localhost:25565", "127.0.0.1", "10.0.0.4", "192.168.0.7:25565", "172.16.4.4", "172.31.0.1", "169.254.1.1", "100.101.102.103", "0.0.0.0", "computer", "computer.local", "LOCALHOST.",
            "nas.lan", "my-box.fritz.home", "abc.e4mc.link", "x.essential.gg", "2.tcp.ngrok.io:1234", "host.tail1234.ts.net", "[::1]", "[fe80::1]:25565", "[fd12::1]", "999", "1.2.3", "bad address", "a.b\nc", "239.1.1.1", "[::ffff:192.168.0.1]"})
            assertFalse(FindMy.open(own), String.valueOf(own));
    }

    /** It's still there after the game was closed. */
    @Test
    void remembers() throws Exception {
        Couple c = new Couple("findmy-remembers");
        FindMy mine = c.me.phone.findmy;
        assertTrue(share(c.kai, FindMy.FOREVER));
        assertTrue(share(c.me, System.currentTimeMillis() + HOUR));
        c.arrives();
        looks(c, c.me);
        c.me.phone.enter(c.shots.folder.resolve("world"));
        FindMy again = new FindMy(c.me.phone, c.shots.settings.folder().resolve("findmy.json"));
        again.enter(c.shots.folder.resolve("world"));
        FindMy.Friend kai = again.of(c.kai.uuid);
        assertTrue(kai.theirs && kai.follows());
        assertTrue(again.placed(kai));
        assertEquals(30.5, kai.x);
        // In another world that place doesn't mean anything.
        again.enter(c.shots.folder.resolve("other"));
        assertFalse(again.placed(kai));
        assertNotNull(mine);
        c.close();
    }

    /** A notification once somebody's close, and only once. */
    @Test
    void near() throws Exception {
        Couple c = new Couple("findmy-near");
        FindMy mine = c.me.phone.findmy;
        c.kai.at(190.5, 26.5, 0);
        assertTrue(share(c.kai, FindMy.FOREVER));
        c.arrives();
        c.me.phone.notices.clear();
        FindMy.Friend kai = friend(c.me);
        mine.tells(kai, true);
        for (int i = 0; i < 2; i++) {
            later(c.me);
            later(c.kai);
            c.ticks(10);
        }
        assertEquals(190.5, kai.x);
        assertEquals(List.of(), notices(c.me.phone));
        c.kai.at(20.5, 26.5, 0);
        later(c.me);
        later(c.kai);
        c.ticks(10);
        assertEquals(List.of("Kai: Nearby now"), notices(c.me.phone));
        assertFalse(kai.tells);
        // Directions follow whoever they lead to.
        c.me.turn(() -> mine.guide(() -> mine.place(kai)));
        assertEquals(20, c.me.phone.places.target().x());
        c.kai.at(26.5, 40.5, 0);
        looks(c, c.me);
        c.ticks(10);
        assertEquals(40, c.me.phone.places.target().z());
        c.me.phone.places.go(null);
        c.kai.at(70.5, 40.5, 0);
        looks(c, c.me);
        c.ticks(10);
        assertNull(c.me.phone.places.target());
        c.close();
    }

    // ---------------------------------------------------------------- pets

    static <T extends MobEntity> T put(Stage stage, T one, String name, double x, double z) {
        double y = Stage.ground((int) Math.floor(x), (int) Math.floor(z)) + 1;
        one.setPos(x, y, z);
        one.lastX = one.lastRenderX = x;
        one.lastY = one.lastRenderY = y;
        one.lastZ = one.lastRenderZ = z;
        if (name != null) one.setCustomName(Text.literal(name));
        if (one instanceof TameableEntity tame) {
            tame.setTamed(true, true);
            tame.setOwner(stage.player);
        }
        one.setHealth(one.getMaxHealth());
        stage.world.everybody().add(one);
        return one;
    }

    private static void data(Entity one, Class<?> type, String field, Object value) throws Exception {
        var f = type.getDeclaredField(field);
        f.setAccessible(true);
        @SuppressWarnings("unchecked") var key = (net.minecraft.entity.data.TrackedData<Object>) f.get(null);
        one.getDataTracker().set(key, value);
    }

    static UUID populate(Shots shots) throws Exception {
        Stage stage = shots.stage;
        WolfEntity wolf = put(stage, new WolfEntity(EntityType.WOLF, stage.world), "Biscuit", 14.5, 3.5);
        data(wolf, WolfEntity.class, "COLLAR_COLOR", DyeColor.LIGHT_BLUE.getIndex());
        wolf.setHealth(13);
        CatEntity cat = put(stage, new CatEntity(EntityType.CAT, stage.world), null, -12.5, 20.5);
        cat.setInSittingPose(true);
        ParrotEntity parrot = put(stage, new ParrotEntity(EntityType.PARROT, stage.world), "Pepper", -20.5, -8.5);
        data(parrot, ParrotEntity.class, "VARIANT", 2);
        return wolf.getUuid();
    }

    private static void ticks(Phone phone, int count) {
        for (int i = 0; i < count; i++) phone.findmy.tick(MinecraftClient.getInstance());
    }

    @Test
    void pets() throws Exception {
        Shots shots = new Shots("findmy-pets");
        Stage stage = shots.stage;
        Phone phone = shots.phone;
        Pets pets = phone.findmy.pets;
        List<Entity> heard = new java.util.ArrayList<>();
        pets.caller = heard::add;
        stage.player.setHealth(20);
        UUID wolf = populate(shots);
        // One without an owner, and one that belongs to somebody else.
        WolfEntity wild = new WolfEntity(EntityType.WOLF, stage.world);
        put(stage, wild, "Wild", 5.5, 5.5).setTamed(false, false);
        wild.setOwner((net.minecraft.entity.LivingEntity) null);
        WolfEntity other = put(stage, new WolfEntity(EntityType.WOLF, stage.world), "Other", 6.5, 5.5);
        other.setOwner(stage.visit("Kai", 8.5, 8.5, 0));
        HorseEntity horse = put(stage, new HorseEntity(EntityType.HORSE, stage.world), "Clover", 9.5, 9.5);
        horse.setTame(true);
        ticks(phone, 10);
        assertEquals(List.of("Biscuit", "Black Cat", "Pepper").stream().sorted().toList(), pets.all().stream().map(Pets.Pet::title).sorted().toList());
        Pets.Pet biscuit = pets.of(wolf);
        assertTrue(biscuit.here());
        assertEquals(13, biscuit.health);
        assertEquals(DyeColor.LIGHT_BLUE.getEntityColor(), biscuit.collar);
        assertEquals("Green Parrot", pets.all().stream().filter(one -> one.title().equals("Pepper")).findFirst().orElseThrow().what());
        assertTrue(pets.all().stream().filter(one -> one.kind.equals("minecraft:cat")).findFirst().orElseThrow().sits);

        // A horse only counts once it's been ridden.
        PictureTest.set(stage.player, Entity.class, "vehicle", horse);
        ticks(phone, 5);
        assertEquals("Clover", pets.of(horse.getUuid()).title());
        PictureTest.set(stage.player, Entity.class, "vehicle", null);
        horse.setPos(60, 70, 60);
        ticks(phone, 5);
        assertEquals(60, pets.of(horse.getUuid()).x);
        pets.remove(pets.of(horse.getUuid()));
        ticks(phone, 10);
        assertNull(pets.of(horse.getUuid()));
        PictureTest.set(stage.player, Entity.class, "vehicle", horse);
        ticks(phone, 5);
        assertNotNull(pets.of(horse.getUuid()));
        PictureTest.set(stage.player, Entity.class, "vehicle", null);

        // It's heard a few times, unless that's stopped.
        pets.play(biscuit);
        assertTrue(pets.plays(biscuit));
        ticks(phone, 200);
        assertEquals(5, heard.size());
        assertFalse(pets.plays(biscuit));
        pets.play(biscuit);
        ticks(phone, 1);
        pets.play(biscuit);
        assertFalse(pets.plays(biscuit));
        ticks(phone, 100);
        assertEquals(6, heard.size());

        // Out of sight, the last place stays, and there's a notification once it's back.
        Entity there = stage.world.everybody().stream().filter(one -> one.getUuid().equals(wolf)).findFirst().orElseThrow();
        stage.world.everybody().remove(there);
        there.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        ticks(phone, 5);
        assertFalse(biscuit.here());
        assertEquals(14.5, biscuit.x);
        pets.play(biscuit);
        assertFalse(pets.plays(biscuit));
        pets.tells(biscuit, true);
        biscuit.seen -= 60_000;
        WolfEntity back = put(stage, new WolfEntity(EntityType.WOLF, stage.world), "Biscuit", 22.5, 3.5);
        back.setUuid(wolf);
        ticks(phone, 5);
        assertEquals(List.of("Biscuit: Found"), notices(phone));
        assertEquals(22.5, biscuit.x);

        // Onto a shoulder and down again.
        ParrotEntity parrot = (ParrotEntity) stage.world.everybody().stream().filter(one -> one instanceof ParrotEntity).findFirst().orElseThrow();
        Pets.Pet pepper = pets.of(parrot.getUuid());
        parrot.setPos(stage.player.getX() + 1, stage.player.getY(), stage.player.getZ());
        ticks(phone, 5);
        stage.world.everybody().remove(parrot);
        parrot.setRemoved(Entity.RemovalReason.DISCARDED);
        shoulder(stage, Optional.of(ParrotEntity.Variant.GREEN));
        ticks(phone, 5);
        assertTrue(pepper.carried() && pepper.here());
        shoulder(stage, Optional.empty());
        ticks(phone, 5);
        assertFalse(pepper.here());

        // The game tells owners what happened, and a name tag that somebody else's wolf has too isn't enough.
        Text said = Text.translatable("death.attack.mob", Text.literal("Biscuit").setStyle(Style.EMPTY.withInsertion(wolf.toString())), Text.literal("Zombie"));
        phone.findmy.hears(Text.translatable("death.attack.mob", Text.literal("Biscuit").setStyle(Style.EMPTY.withInsertion(other.getUuidAsString())), Text.literal("Zombie")));
        phone.findmy.hears(Text.literal("Biscuit was slain by Zombie"));
        phone.findmy.hears(Text.translatable("chat.type.text", Text.literal("Biscuit").setStyle(Style.EMPTY.withInsertion(wolf.toString())), Text.literal("hi")));
        assertFalse(biscuit.dead);
        phone.notices.clear();
        phone.findmy.hears(said);
        assertTrue(biscuit.dead);
        stage.world.everybody().remove(back);
        back.setRemoved(Entity.RemovalReason.KILLED);
        ticks(phone, 20);
        assertEquals(1, notices(phone).size());
        assertTrue(notices(phone).getFirst().startsWith("Biscuit: Was slain by"), notices(phone)::toString);
        assertEquals("Biscuit", pets.all().getLast().title(), "below the living ones");

        // Each world has its own.
        phone.enter(shots.folder.resolve("elsewhere"));
        assertEquals(List.of(), pets.all());
        phone.enter(shots.folder.resolve("world"));
        assertEquals(4, pets.all().size());
        assertTrue(pets.of(wolf).dead);
        shots.close();
    }

    private static void shoulder(Stage stage, Optional<ParrotEntity.Variant> variant) throws Exception {
        data(stage.player, net.minecraft.entity.player.PlayerEntity.class, "LEFT_SHOULDER_PARROT_VARIANT_ID", variant.map(one -> java.util.OptionalInt.of(one.getIndex())).orElse(java.util.OptionalInt.empty()));
    }

    // ---------------------------------------------------------------- Siri

    @Test
    void orders() throws Exception {
        Couple c = new Couple("findmy-orders");
        Phone phone = c.me.phone;
        UUID wolf = populate(c.shots);
        assertTrue(share(c.kai, FindMy.FOREVER));
        c.arrives();
        looks(c, c.me);
        c.me.turn(() -> {
            Orders siri = new Orders(phone);
            assertEquals("Biscuit is 15 blocks away, to the left.", siri.answer("Where's my dog?").text());
            assertEquals("Biscuit is 15 blocks away, to the left.", siri.answer("where is biscuit").text());
            assertTrue(siri.answer("where is my cat").text().startsWith("Black Cat is "));
            assertEquals("No pet found.", siri.answer("where is my horse").text());
            assertTrue(siri.answer("Where is Kai?").text().matches("Kai is \\d+ blocks away, .*"));
            assertEquals("No location found for Noor.", siri.answer("where is Noor").text());
            assertNull(siri.answer("where is paris"));
            assertNotNull(siri.answer("find my dog"));
            assertEquals(App.FINDMY, phone.page().app);
        });
        assertEquals(wolf, phone.findmy.pets.all().stream().filter(one -> one.title().equals("Biscuit")).findFirst().orElseThrow().uuid);
        c.close();
    }

    // ---------------------------------------------------------------- what it looks like

    private static void page(Couple c, String how) throws Exception {
        c.me.phone.open(App.FINDMY, how);
        for (int i = 0; i < 12; i++) {
            c.ticks(5);
            c.shots.finger.pause(80);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void looks() throws Exception {
        Couple c = new Couple("findmy");
        Phone phone = c.me.phone;
        Shots shots = c.shots;
        for (int i = 0; i < 600; i++) phone.atlas.tick(MinecraftClient.getInstance());
        phone.look().dark = false;
        page(c, "people");
        shots.take("nobody");
        c.kai.at(24.5, 14.5, 90);
        assertTrue(share(c.kai, FindMy.FOREVER));
        phone.contacts.add(UUID.nameUUIDFromBytes("Noor".getBytes()), "Noor");
        phone.contacts.add(UUID.nameUUIDFromBytes("Zuri".getBytes()), "Zuri");
        phone.contacts.add(UUID.nameUUIDFromBytes("Efe".getBytes()), "Efe");
        for (String[] one : new String[][]{{"Noor", "share 0"}, {"Zuri", "share 0"}, {"Efe", "ask"}, {"Noor", "at -34.5 70 -12.5 minecraft:overworld"}}) phone.lines.signal(false, one[0], "[oPhone] Find " + one[1]);
        FindMy.Friend noor = phone.findmy.of(UUID.nameUUIDFromBytes("Noor".getBytes())), zuri = phone.findmy.of(UUID.nameUUIDFromBytes("Zuri".getBytes()));
        noor.seen -= 47 * 60_000;
        phone.notices.clear();
        UUID wolf = populate(shots);
        page(c, "people");
        // Zuri is the one who plays somewhere else.
        PlayerGone gone = new PlayerGone(c, "Zuri");
        phone.lines.letter("Zuri", letter(c, "on play.example.net"));
        shots.take("people");
        shots.large("people");
        // The tab that's open already makes the sheet smaller.
        shots.finger.click(Canvas.MIDDLE - 20, Canvas.BOTTOM - 12);
        for (int i = 0; i < 8; i++) {
            c.ticks(5);
            shots.finger.pause(80);
        }
        shots.take("more of the map");
        page(c, "friend:" + c.kai.uuid);
        shots.take("friend");
        shots.large("friend");
        shots.finger.scroll(Canvas.MIDDLE, 140, -6);
        shots.finger.pause(500);
        shots.take("friend, further down");
        page(c, "friend:" + zuri.uuid);
        shots.take("elsewhere");
        shots.finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 58);
        shots.finger.pause(300);
        shots.take("copied");
        assertEquals(List.of("play.example.net"), c.copied);
        gone.back();
        page(c, "pets");
        shots.take("pets");
        shots.large("pets");
        page(c, "pet:" + wolf);
        shots.take("pet");
        shots.large("pet");
        shots.finger.scroll(Canvas.MIDDLE, 140, -6);
        shots.finger.pause(500);
        shots.take("pet, further down");
        page(c, "me");
        shots.take("me");
        phone.look().dark = true;
        page(c, "people");
        shots.take("people, dark");
        page(c, "pet:" + wolf);
        shots.take("pet, dark");
        page(c, "me");
        shots.take("me, dark");
        shots.close();
    }

    /** On the smallest glass and on the widest. */
    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void sizes() throws Exception {
        for (Handset one : new Handset[]{Handset.ORIGINAL, Handset.DUO}) {
            Couple c = new Couple("findmy-" + one.name().toLowerCase(java.util.Locale.ROOT));
            Phone phone = c.me.phone;
            for (int i = 0; i < 600; i++) phone.atlas.tick(MinecraftClient.getInstance());
            c.shots.across = one == Handset.DUO ? 3 : 4;
            c.shots.wide = one == Handset.DUO ? 760 : 400;
            phone.become(one);
            if (one == Handset.DUO) {
                phone.fold();
                c.shots.finger.until("it's open", 5, () -> !phone.hinge.moves());
            }
            UUID wolf = populate(c.shots);
            c.kai.at(24.5, 14.5, 90);
            assertTrue(share(c.kai, FindMy.FOREVER));
            page(c, "people");
            phone.notices.clear();
            c.shots.take("people");
            page(c, "pet:" + wolf);
            c.shots.take("pet");
            page(c, "me");
            c.shots.take("me");
            Pets.Pet pet = phone.findmy.pets.of(wolf);
            Nearby near = new Nearby();
            near.open(new Nearby.Goal(pet.title(), () -> Toward.of(pet.nowX(), pet.nowY(), pet.nowZ()), () -> {
            }, () -> false));
            PictureTest.set(phone.page(), FindMyPage.class, "nearby", near);
            c.shots.finger.pause(700);
            c.shots.take("nearby");
            near.close();
            phone.sos.choose(phone.contacts.of(c.kai.uuid));
            phone.sos.holding(true);
            c.shots.finger.pause(1300);
            phone.sos.holding(true);
            c.shots.take("slider");
            phone.sos.count(false);
            c.shots.take("counts");
            c.me.turn(phone.sos::call);
            c.arrives();
            c.shots.take("active");
            c.me.turn(phone.sos::safe);
            phone.lines.signal(false, "Kai", "[oPhone] Sos help 12ab -34 82 41 minecraft:overworld 5 20 e:minecraft:creeper");
            c.shots.take("alarm");
            phone.sos.dismiss(phone.sos.alarm());
            c.close();
        }
    }

    /** Somebody who isn't on this server for a while. */
    private static final class PlayerGone {
        private final java.util.Map<UUID, net.minecraft.client.network.PlayerListEntry> listed;
        private final net.minecraft.client.network.PlayerListEntry one;

        @SuppressWarnings("unchecked")
        PlayerGone(Couple c, String name) throws Exception {
            var field = net.minecraft.client.network.ClientPlayNetworkHandler.class.getDeclaredField("playerListEntries");
            field.setAccessible(true);
            listed = (java.util.Map<UUID, net.minecraft.client.network.PlayerListEntry>) field.get(c.stage.server);
            one = listed.remove(UUID.nameUUIDFromBytes(name.getBytes()));
        }

        void back() {
            listed.put(one.getProfile().id(), one);
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void sheets() throws Exception {
        Couple c = new Couple("findmy-more");
        Phone phone = c.me.phone;
        Shots shots = c.shots;
        for (int i = 0; i < 600; i++) phone.atlas.tick(MinecraftClient.getInstance());
        UUID wolf = populate(shots);
        phone.contacts.add(UUID.nameUUIDFromBytes("Noor".getBytes()), "Noor");
        phone.contacts.add(UUID.nameUUIDFromBytes("Efe".getBytes()), "Efe");
        page(c, "people");
        // The plus, somebody, and for how long.
        shots.finger.click(Canvas.RIGHT - 9.5, Canvas.BOTTOM - 106 + 9);
        shots.finger.pause(700);
        shots.take("with whom");
        shots.finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 28);
        shots.finger.pause(700);
        shots.take("for how long");
        shots.large("invite");
        shots.finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 54);
        c.arrives();
        shots.finger.pause(300);
        shots.take("shared");
        assertEquals(1, phone.findmy.friends().size());

        page(c, "pet:" + wolf);
        shots.finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 49);
        shots.finger.pause(700);
        shots.take("find nearby");
        shots.large("nearby");
        Entity dog = c.stage.world.everybody().stream().filter(one -> one.getUuid().equals(wolf)).findFirst().orElseThrow();
        float way = (float) Math.toDegrees(Math.atan2(-(dog.getX() - c.me.x), dog.getZ() - c.me.z));
        c.me.at(c.me.x, c.me.z, way + 4);
        c.me.turn(() -> {
        });
        shots.finger.pause(900);
        shots.take("ahead");
        shots.large("ahead");
        c.me.at(dog.getX() + 1, dog.getZ() + 1, way + 4);
        c.me.turn(() -> {
        });
        shots.finger.pause(900);
        shots.take("here");
        shots.finger.click(Canvas.X + 13, Canvas.BOTTOM - 19);
        shots.finger.pause(700);
        shots.take("closed");
        shots.close();
    }
}
