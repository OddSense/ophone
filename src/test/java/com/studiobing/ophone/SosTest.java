package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Somebody who needs help, and somebody who can come. */
@EnabledIfSystemProperty(named = "behind", matches = ".+")
class SosTest {
    private static Couple couple(String name) throws Exception {
        Couple c = new Couple(name);
        c.me.phone.sos.choose(c.me.phone.contacts.of(c.kai.uuid));
        return c;
    }

    private static void set(Sos sos, String field, Object value) throws Exception {
        PictureTest.set(sos, Sos.class, field, value);
    }

    private static List<Sos.How> how(Couple.Side side) {
        return side.phone.sos.helpers().stream().map(one -> one.how).toList();
    }

    private static void call(Couple c, Couple.Side side) throws Exception {
        side.turn(side.phone.sos::call);
        c.arrives();
    }

    private static float[] lock() {
        for (Handset.Key key : Handset.PRO_16.keys(false)) if (key.press() == Handset.Press.LOCK) return new float[]{key.edge() == Handset.Edge.LEFT ? Pose.LEFT - 3 : Pose.right() + 3, key.from() + key.length() / 2};
        throw new AssertionError();
    }

    /** Holds the key on the side for that long. */
    private static void holds(Finger finger, int milliseconds) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        finger.until("the key is held", 30, () -> {
            finger.screens();
            return System.nanoTime() > end;
        });
    }

    /** The key on the side: a click still locks, and holding it calls for help. */
    @Test
    void held() throws Exception {
        Couple c = couple("sos-held");
        Phone phone = c.me.phone;
        Finger finger = c.shots.finger;
        float[] key = lock();
        finger.press(key[0], key[1]);
        holds(finger, 900);
        assertEquals(Sos.State.SLIDES, phone.sos.state());
        c.shots.take("held");
        holds(finger, 800);
        c.shots.take("held for longer");
        c.shots.large("slider");
        holds(finger, 1600);
        assertEquals(Sos.State.COUNTS, phone.sos.state());
        c.shots.take("counts down");
        c.shots.large("counts");
        finger.release(key[0], key[1]);
        finger.screens();
        assertEquals(Phone.Where.CLOSE, finger.where(), "it wasn't locked");
        finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 27);
        assertEquals(Sos.State.NONE, phone.sos.state());
        assertEquals(List.of(), c.me.said);

        // Let go early, the slider stays, and can be slid.
        finger.press(key[0], key[1]);
        holds(finger, 900);
        finger.release(key[0], key[1]);
        finger.screens();
        assertEquals(Sos.State.SLIDES, phone.sos.state());
        float y = Canvas.TOP + 21 + 8, x = Canvas.MIDDLE - Math.min(Canvas.WIDTH - 10, 80) / 2 + 8;
        finger.drag(x, y, x + 25, y, 0);
        assertEquals(Sos.State.SLIDES, phone.sos.state(), "not far enough");
        finger.pause(500);
        finger.pull(x, y, x + 34, y);
        c.shots.take("slid");
        finger.release(x + 34, y);
        finger.pause(500);
        finger.drag(x, y, x + 90, y, 0);
        assertEquals(Sos.State.ON, phone.sos.state());
        c.arrives();
        c.me.turn(phone.sos::safe);
        c.arrives();

        // Escape ends it too, and a short press is what it always was.
        finger.press(key[0], key[1]);
        holds(finger, 900);
        finger.release(key[0], key[1]);
        finger.screens();
        finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        assertEquals(Sos.State.NONE, phone.sos.state());
        phone.look().sosHold = false;
        finger.press(key[0], key[1]);
        holds(finger, 900);
        assertEquals(Sos.State.NONE, phone.sos.state(), "turned off");
        finger.release(key[0], key[1]);
        assertEquals(Phone.Where.AWAY, finger.where());
        c.close();
    }

    /** Everything from the call until it's over, on both phones. */
    @Test
    void helps() throws Exception {
        Couple c = couple("sos-helps");
        Sos mine = c.me.phone.sos, theirs = c.kai.phone.sos;
        c.shots.finger.set("where", Phone.Where.AWAY);
        PictureTest.set(c.kai.phone, Phone.class, "where", Phone.Where.AWAY);
        c.stage.player.setHealth(7);
        c.me.turn(mine::call);
        assertEquals(Sos.State.ON, mine.state());
        assertEquals(List.of(Sos.How.SENT), how(c.me));
        c.arrives();
        Sos.Alarm alarm = theirs.alarm();
        assertNotNull(alarm);
        assertEquals("OddSense_", alarm.from);
        assertEquals("3.5", alarm.hearts());
        assertEquals(6, alarm.z);
        assertEquals("minecraft:overworld", alarm.world);
        assertEquals(List.of(Sos.How.SEEN), how(c.me));
        assertEquals(List.of("OddSense_: Needs help"), c.kai.phone.notices.all().stream().map(one -> one.title() + ": " + one.text()).toList());
        assertEquals(Phone.Where.AWAY, c.kai.phone.where(), "the phone doesn't come up by itself");
        c.kai.ticks(1);
        assertEquals(List.of("Kai"), c.sirens);

        // It goes along.
        c.stage.player.setHealth(4);
        c.me.at(-8.5, 12.5, 0);
        PictureTest.set(mine.helpers().getFirst(), Sos.Helper.class, "told", 0L);
        c.ticks(1);
        assertEquals("2", alarm.hearts());
        assertEquals(-9, alarm.x);
        c.kai.turn(() -> {
            Toward way = alarm.way();
            assertEquals(Math.hypot(30.5 + 8.5, 26.5 - 12.5), way.far(), 3);
        });

        // Somebody's coming, and that's heard on the way.
        c.kai.turn(() -> theirs.goes(alarm));
        c.arrives();
        assertEquals(List.of(Sos.How.COMING), how(c.me));
        assertEquals(-9, c.kai.phone.places.target().x());
        assertFalse(alarm.loud);
        c.sirens.clear();
        c.kai.ticks(1);
        assertEquals(List.of(), c.sirens);

        c.me.turn(mine::safe);
        assertEquals(Sos.State.NONE, mine.state());
        c.arrives();
        assertEquals(Sos.End.SAFE, alarm.end);
        assertEquals(List.of(), c.kai.phone.notices.all().stream().filter(one -> one.title().equals("OddSense_")).toList());
        alarm.ended -= 60_000;
        c.kai.ticks(1);
        assertNull(theirs.alarm());

        // Dying ends it as well.
        call(c, c.me);
        c.stage.player.setHealth(0);
        c.me.ticks(1);
        c.arrives();
        assertEquals(Sos.State.NONE, mine.state());
        assertEquals(Sos.End.DIED, theirs.alarm().end);
        c.stage.player.setHealth(20);

        // Without a word for long, it says so, and is back with the next one.
        call(c, c.me);
        Sos.Alarm quiet = theirs.alarm();
        assertNull(quiet.end);
        quiet.heard -= 50_000;
        c.kai.ticks(1);
        assertEquals(Sos.End.LOST, quiet.end);
        PictureTest.set(mine.helpers().getFirst(), Sos.Helper.class, "told", 0L);
        c.me.ticks(1);
        c.arrives();
        assertNull(theirs.alarm().end);
        // Not forever.
        set(mine, "since", System.currentTimeMillis() - 11 * 60_000);
        c.me.ticks(1);
        c.arrives();
        assertEquals(Sos.End.OVER, theirs.alarm().end);
        c.close();
    }

    /** Only in the same world, and only for those who were chosen. */
    @Test
    void nobody() throws Exception {
        Couple c = new Couple("sos-nobody");
        Sos mine = c.me.phone.sos;
        assertFalse(mine.ready(), "nobody was chosen");
        c.shots.finger.press(lock()[0], lock()[1]);
        holds(c.shots.finger, 900);
        assertEquals(Sos.State.NONE, mine.state());
        mine.choose(c.me.phone.contacts.of(c.kai.uuid));
        assertTrue(mine.ready());
        c.apart = true;
        c.me.turn(mine::call);
        assertEquals(Sos.State.NOBODY, mine.state());
        assertEquals(List.of(), c.me.said);
        assertEquals(List.of(), c.me.wrote);
        c.shots.finger.pause(300);
        c.shots.take("nobody here");
        c.shots.large("nobody");
        mine.cancel();
        c.apart = false;

        // Without a phone, only as an ordinary message, and only if that's allowed.
        c.me.reaches = false;
        c.me.turn(mine::call);
        assertEquals(Sos.State.NOBODY, mine.state());
        assertEquals(List.of(), c.texts);
        mine.cancel();
        c.me.phone.look().sosTexts = true;
        c.me.turn(mine::call);
        assertEquals(Sos.State.ON, mine.state());
        assertEquals(List.of(Sos.How.TEXTED), how(c.me));
        assertEquals(1, c.texts.size());
        assertTrue(c.texts.getFirst().matches("Kai: SOS! Help needed at .+"), c.texts::toString);
        c.me.ticks(20);
        c.me.turn(mine::safe);
        assertEquals(2, c.texts.size());
        assertEquals("Kai: Safe now", c.texts.getLast());
        assertEquals(List.of(), c.me.said);
        c.close();
    }

    /** With few hearts, once each time it gets that bad. */
    @Test
    void automatic() throws Exception {
        Couple c = couple("sos-automatic");
        Sos mine = c.me.phone.sos;
        c.shots.finger.set("where", Phone.Where.AWAY);
        c.me.ticks(2);
        c.stage.player.setHealth(4);
        c.me.ticks(2);
        assertEquals(Sos.State.NONE, mine.state(), "it's off until somebody turns it on");
        c.stage.player.setHealth(20);
        c.me.phone.look().sosLow = true;
        c.me.ticks(2);
        c.stage.player.setHealth(7);
        c.me.ticks(2);
        assertEquals(Sos.State.NONE, mine.state());
        c.stage.player.setHealth(6);
        c.me.ticks(2);
        assertEquals(Sos.State.COUNTS, mine.state());
        assertEquals(5, mine.count());
        assertEquals(List.of(), c.me.said, "nobody hears about it yet");
        // The phone's key stops it instead of taking the phone out.
        assertTrue(mine.key());
        assertEquals(Sos.State.NONE, mine.state());
        c.me.ticks(5);
        assertEquals(Sos.State.NONE, mine.state(), "not again right away");
        c.stage.player.setHealth(20);
        c.me.ticks(1);
        c.stage.player.setHealth(3);
        c.me.ticks(1);
        assertEquals(Sos.State.NONE, mine.state(), "and not within a minute");
        set(mine, "calmed", System.currentTimeMillis() - 61_000);
        c.me.ticks(1);
        assertEquals(Sos.State.COUNTS, mine.state());
        set(mine, "since", System.currentTimeMillis() - 5001);
        c.me.ticks(1);
        assertEquals(Sos.State.ON, mine.state());
        c.arrives();
        assertNotNull(c.kai.phone.sos.alarm());
        c.me.turn(mine::safe);
        c.arrives();
        // Nobody who could come, so there's nothing to count down.
        c.stage.player.setHealth(20);
        set(mine, "calmed", 0L);
        c.me.ticks(1);
        c.apart = true;
        c.stage.player.setHealth(3);
        c.me.ticks(3);
        assertEquals(Sos.State.NONE, mine.state());
        // Dying during the countdown calls nobody.
        c.apart = false;
        c.stage.player.setHealth(20);
        c.me.ticks(1);
        c.stage.player.setHealth(3);
        c.me.ticks(1);
        assertEquals(Sos.State.COUNTS, mine.state());
        c.stage.player.setHealth(0);
        int said = c.me.said.size();
        c.me.ticks(1);
        assertEquals(Sos.State.NONE, mine.state());
        assertEquals(said, c.me.said.size());
        c.close();
    }

    /** Nobody can be bothered with it again and again. */
    @Test
    void limits() throws Exception {
        Couple c = couple("sos-limits");
        Phone kai = c.kai.phone;
        PictureTest.set(kai, Phone.class, "where", Phone.Where.AWAY);
        for (int i = 0; i < 5; i++) {
            call(c, c.me);
            Sos.Alarm alarm = kai.sos.alarm();
            if (i > 2) assertNull(alarm, "one too many");
            else assertEquals(i == 0, alarm.loud, "only the first one's loud");
            c.me.turn(c.me.phone.sos::safe);
            c.arrives();
            if (alarm == null) continue;
            assertEquals(Sos.End.SAFE, alarm.end);
            alarm.ended -= 60_000;
            c.kai.ticks(1);
        }
        // Turned off.
        String help = "[oPhone] Sos help 12ab 10 70 10 minecraft:overworld 5 20 e:minecraft:zombie";
        kai.look().sosAlerts = false;
        c.kai.said.clear();
        kai.lines.signal(false, "Noor", help);
        assertNull(kai.sos.alarm());
        assertEquals(List.of(), c.kai.said, "and nobody's told that it was seen");
        kai.look().sosAlerts = true;
        // Somebody unknown can be seen but not heard, if unknown players may write at all.
        kai.lines.signal(false, "Noor", help);
        assertNotNull(kai.sos.alarm());
        assertFalse(kai.sos.alarm().loud);
        assertEquals("Zombie", kai.sos.alarm().attacker());
        kai.lines.signal(false, "Noor", "[oPhone] Sos over 12ab");
        kai.sos.alarm().ended -= 60_000;
        c.kai.ticks(1);
        kai.look().unknownMessages = false;
        kai.lines.signal(false, "Zuri", help);
        assertNull(kai.sos.alarm());
        kai.look().unknownMessages = true;
        // Blocked players never get through.
        kai.contacts.block(kai.contacts.of(c.me.uuid), true);
        call(c, c.me);
        assertNull(kai.sos.alarm());
        assertEquals(List.of(Sos.How.SENT), how(c.me), "and don't find that out");
        kai.contacts.block(kai.contacts.of(c.me.uuid), false);
        // Another place in the text than the one from the server, or anything that isn't one.
        for (String odd : new String[]{"help 12ab", "help 12ab NaN 1 1 a:b 5 20", "help 12abc 1 1 1 a:b 5 20", "help 12ab 1 1 1 a:b 5 20 x:y", "at 9999 1 1 1 a:b 5 20", "safe", "got 12ab", "§c"}) kai.lines.signal(false, "Efe", "[oPhone] Sos " + odd);
        assertNull(kai.sos.alarm());
        // Only from this server.
        kai.lines.letter("OddSense_", new com.studiobing.ophone.far.Letter("3", 0, c.me.uuid, c.kai.uuid, com.studiobing.ophone.far.Letter.Kind.SIGN, help.substring(9), null, null, List.of()));
        assertNull(kai.sos.alarm());
        c.close();
    }

    /** It works without any signal, as it doesn't leave the server, but not without a battery. */
    @Test
    void always() throws Exception {
        Couple c = couple("sos-always");
        c.me.phone.look().airplane = c.kai.phone.look().airplane = true;
        c.kai.phone.settings.muted(true);
        PictureTest.set(c.kai.phone, Phone.class, "where", Phone.Where.AWAY);
        call(c, c.me);
        assertNotNull(c.kai.phone.sos.alarm());
        c.kai.ticks(1);
        assertEquals(List.of("Kai"), c.sirens);
        // The phone in the hand is enough to have heard it.
        PictureTest.set(c.kai.phone, Phone.class, "where", Phone.Where.CLOSE);
        c.kai.ticks(2);
        assertEquals(1, c.sirens.size());
        c.close();
    }

    // ---------------------------------------------------------------- what it looks like

    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void looks() throws Exception {
        Couple c = couple("sos");
        Phone phone = c.me.phone;
        Shots shots = c.shots;
        for (String one : new String[]{"Noor", "Zuri"}) phone.sos.choose(phone.contacts.add(UUID.nameUUIDFromBytes(one.getBytes()), one));
        call(c, c.me);
        shots.finger.pause(400);
        shots.take("alerted");
        c.kai.turn(() -> c.kai.phone.sos.goes(c.kai.phone.sos.alarm()));
        c.arrives();
        shots.finger.pause(2600);
        shots.take("on the way");
        shots.large("active");
        shots.finger.click(Canvas.RIGHT - 9, Canvas.TOP + 5);
        shots.finger.pause(700);
        shots.take("in the island");
        assertFalse(phone.sos.opened());
        assertEquals(Sos.State.ON, phone.sos.state());
        phone.sos.opened(true);
        shots.finger.pause(300);
        shots.finger.click(Canvas.MIDDLE, Canvas.END - 11);
        assertEquals(Sos.State.NONE, phone.sos.state());
        c.arrives();
        // Now somebody else, with the phone out.
        phone.lines.signal(false, "Kai", "[oPhone] Sos help 12ab -34 82 41 minecraft:overworld 5 20 e:minecraft:creeper");
        shots.finger.pause(400);
        shots.take("somebody else");
        shots.large("alarm");
        phone.lines.signal(false, "Kai", "[oPhone] Sos at 12ab -34 82 41 minecraft:the_nether 3 20 p:Noor");
        shots.finger.pause(400);
        shots.take("in the Nether");
        phone.lines.signal(false, "Kai", "[oPhone] Sos safe 12ab");
        shots.finger.pause(400);
        shots.take("safe");
        phone.sos.dismiss(phone.sos.alarm());
        phone.look().sosTo.clear();
        for (String one : new String[]{"server_play.example.net", "world_Castle"}) Files.createDirectories(phone.settings.folder().resolve(one));
        phone.look().placeNames.put("server_play.example.net", "Example SMP");
        phone.sos.enter(phone.settings.folder().resolve("server_play.example.net"));
        phone.open(App.SETTINGS, "sos");
        shots.finger.pause(700);
        shots.take("settings");
        for (String one : new String[]{"Kai", "Noor"}) phone.sos.choose(phone.contacts.of(UUID.nameUUIDFromBytes(one.getBytes())));
        phone.look().sosLow = true;
        shots.finger.pause(300);
        shots.take("set up");
        shots.large("settings");
        shots.finger.scroll(Canvas.MIDDLE, 120, -8);
        shots.finger.pause(500);
        shots.take("further down");
        phone.look().dark = true;
        shots.finger.pause(300);
        shots.take("dark");
        phone.look().dark = false;
        shots.finger.scroll(Canvas.MIDDLE, 120, 20);
        shots.finger.pause(400);
        // The first row is the server the player's on.
        shots.finger.click(Canvas.MIDDLE, Canvas.LIST + 3 + 6.4F + Rows.ROW / 2);
        shots.finger.pause(600);
        shots.take("contacts of a server");
        shots.finger.click(Canvas.MIDDLE, Canvas.LIST + 3 + Rows.ROW + 5 + 6.4F + Rows.ROW / 2);
        shots.finger.pause(300);
        assertTrue(phone.sos.own("server_play.example.net"));
        shots.take("its own contacts");
        shots.large("contacts of a server");
        phone.back();
        shots.finger.pause(600);
        shots.take("more places");
        phone.open(App.SETTINGS, "battery");
        phone.look().charge = 42;
        shots.finger.pause(700);
        shots.take("battery");
        shots.large("battery");
        shots.close();
    }

    /** Every server and world can have contacts of its own, and all others share the usual ones. */
    @Test
    void places() throws Exception {
        Couple c = new Couple("sos-places");
        Phone phone = c.me.phone;
        Sos sos = phone.sos;
        Contacts.Contact kai = phone.contacts.of(c.kai.uuid);
        Path folder = phone.settings.folder();
        for (String one : new String[]{"server_play.example.net", "server_10.0.0.5_25570", "world_Castle", "messages"}) Files.createDirectories(folder.resolve(one));
        sos.enter(folder.resolve("server_play.example.net"));
        sos.look();
        assertEquals("server_play.example.net", sos.here());
        assertEquals(Set.of("server_10.0.0.5_25570", "world_Castle"), Set.copyOf(sos.places().stream().filter(one -> !one.equals("world")).toList()));
        assertEquals("10.0.0.5:25570", sos.title("server_10.0.0.5_25570"));
        assertEquals("Castle", sos.title("world_Castle"));
        assertFalse(sos.anybody());

        // Only there.
        sos.choose("world_Castle", kai);
        assertTrue(sos.anybody());
        assertFalse(sos.ready(), "nobody was chosen for this server");
        sos.enter(folder.resolve("world_Castle"));
        assertEquals(List.of(kai), sos.chosen());
        assertTrue(sos.ready());

        // The usual ones are for everywhere else.
        sos.choose(null, kai);
        sos.enter(folder.resolve("server_play.example.net"));
        assertEquals(List.of(kai), sos.chosen());
        assertFalse(sos.own("server_play.example.net"));
        // Whoever takes somebody off here still has them everywhere else.
        sos.choose("server_play.example.net", kai);
        assertTrue(sos.own("server_play.example.net"));
        assertEquals(List.of(), sos.chosen());
        assertEquals(List.of(kai), sos.chosen(null));
        assertEquals(List.of(kai), sos.chosen("server_10.0.0.5_25570"));
        sos.usual("server_play.example.net");
        assertEquals(List.of(kai), sos.chosen());

        // It's still like that after the game was closed, also when somebody has changed the file.
        Look look = new com.google.gson.Gson().fromJson(new com.google.gson.Gson().toJson(phone.look()), Look.class).mended();
        assertEquals(List.of(c.kai.uuid.toString()), look.sosPlaces.get("world_Castle"));
        look = new com.google.gson.Gson().fromJson("{\"sosPlaces\":{\"a\":null,\"b\":[null,\"x\",\"x\"]},\"placeNames\":null,\"saver\":true,\"controls\":[{\"what\":\"LOW_POWER\"}],\"left\":\"LOW_POWER\"}", Look.class).mended();
        assertEquals(java.util.Map.of("b", List.of("x")), look.sosPlaces);
        assertEquals(List.of(), look.controls, "the switch for low power is gone");
        assertEquals(Control.FLASHLIGHT, look.left);
    }

    /** The red banner over the game, with the phone away. */
    @Test
    @EnabledIfSystemProperty(named = "pictures", matches = ".+")
    void banner() throws Exception {
        Couple c = couple("sosbanner");
        Phone phone = c.me.phone;
        int w = 1920, h = 1080, scale = 3;
        BufferedImage world = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = world.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(javax.imageio.ImageIO.read(new File(System.getProperty("behind"))), 0, 0, w, h, null);
        g.dispose();
        GpuTexture texture = RenderSystem.getDevice().createTexture("world", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, w, h, 1, 1);
        try (NativeImage image = new NativeImage(w, h, false)) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) image.setColorArgb(x, h - 1 - y, world.getRGB(x, y) | 0xFF000000);
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image);
        }
        Studio.behind = () -> RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(texture, MinecraftClient.getInstance().getFramebuffer().getColorAttachment(), 0, 0, 0, 0, 0, w, h);
        try {
            c.shots.finger.set("where", Phone.Where.AWAY);
            c.shots.finger.set("close", 0F);
            show(phone, 900, null);
            phone.lines.signal(false, "Kai", "[oPhone] Sos help 12ab -34 82 41 minecraft:overworld 5 20 e:minecraft:creeper");
            show(phone, 900, "help");
            assertEquals(Phone.Where.AWAY, phone.where());
            phone.notices.post(App.MESSAGES, "Noor", "Noor", "did you hear that?", () -> {
            });
            show(phone, 900, "with a message");
            phone.lines.signal(false, "Kai", "[oPhone] Sos at 12ab -34 82 41 minecraft:the_nether 3 20 p:Noor");
            show(phone, 300, "nether");
            phone.lines.signal(false, "Kai", "[oPhone] Sos safe 12ab");
            show(phone, 300, "safe");
            phone.sos.dismiss(phone.sos.alarm());
            phone.notices.clear();
            show(phone, 900, null);
            c.me.turn(() -> phone.sos.count(true));
            show(phone, 1200, "counts");
            c.me.turn(phone.sos::call);
            show(phone, 500, "called");
        } finally {
            Studio.behind = null;
            texture.close();
        }
        c.close();
    }

    private static void show(Phone phone, int milliseconds, String name) throws Exception {
        long end = System.nanoTime() + milliseconds * 1_000_000L;
        while (System.nanoTime() < end) {
            Studio.show(640, 360, 3, context -> phone.draw(context, -1, -1));
            Thread.sleep(8);
        }
        if (name != null) Studio.save(Studio.draw(640, 360, 3, 0xFF000000, context -> phone.draw(context, -1, -1)), new File(System.getProperty("pictures"), "sosbanner-" + name.replace(' ', '-') + ".png"));
    }
}
