package com.studiobing.ophone;

import com.studiobing.ophone.far.Account;
import com.studiobing.ophone.far.CubitTest;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Gallery;
import com.studiobing.ophone.far.TestAccount;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

/** Everybody's own wallpaper on the phone in their hand. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class BackdropsTest {
    private static byte[] bytes(String word) {
        return word.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] pack(Phone phone, String what) throws Exception {
        Method pack = Backdrops.class.getDeclaredMethod("pack", String.class, Path.class, float.class);
        pack.setAccessible(true);
        return (byte[]) pack.invoke(phone.backdrops, what, Wallpaper.photo(what) ? phone.photos.named(what) : null, 72F / 156);
    }

    private static String mine(Phone phone) throws Exception {
        Method mine = Backdrops.class.getDeclaredMethod("mine");
        mine.setAccessible(true);
        return (String) mine.invoke(phone.backdrops);
    }

    /** What's said and what's believed. */
    @Test
    void words() throws Exception {
        try (Shots shots = new Shots("backdrop-words")) {
            Phone phone = shots.phone;
            UUID kai = TestAccount.number("Kai");
            assertSame(Backdrops.Theirs.USUAL, phone.backdrops.of(kai), "nobody knows yet");
            for (String own : Wallpaper.OWN) {
                phone.backdrops.told(kai, bytes(Wallpaper.of(own)));
                assertEquals(Wallpaper.of(own), phone.backdrops.of(kai).word);
            }
            for (String one : List.of(Wallpaper.COLOR + "3", Wallpaper.WEATHER)) {
                phone.backdrops.told(kai, bytes(one));
                assertEquals(one, phone.backdrops.of(kai).word);
            }
            for (String wrong : List.of("art:nothinglikethis", "art:../../secret", "color:-1", "color:999", "IMG_0001.png", "/etc/hosts", "x".repeat(900))) {
                phone.backdrops.told(kai, bytes(wrong));
                assertEquals(Wallpaper.of(Wallpaper.USUAL), phone.backdrops.of(kai).word, wrong);
            }

            // A photo from the game goes along, small. One from the computer doesn't.
            Path file = phone.photos.named("game.jpg");
            Files.createDirectories(file.getParent());
            MessagesTest.photo(file.getParent(), "game.jpg", 1920, 1080);
            MessagesTest.photo(file.getParent(), "brought.jpg", 1920, 1080);
            MessagesTest.photo(file.getParent(), "screen.jpg", 1920, 1080);
            phone.photos.refresh();
            shots.finger.until("they're found", 20, () -> phone.photos.all().containsAll(List.of(phone.photos.named("game.jpg"), phone.photos.named("brought.jpg"), phone.photos.named("screen.jpg"))));
            for (String one : List.of("game.jpg", "brought.jpg", "screen.jpg")) phone.photos.facts.mine(phone.photos.named(one)).dimension = "minecraft:overworld";
            phone.photos.facts.mine(phone.photos.named("brought.jpg")).imported = true;
            phone.photos.facts.mine(phone.photos.named("screen.jpg")).screen = true;
            for (String one : List.of("brought.jpg", "screen.jpg", "nobody-knows-this-one.jpg")) {
                phone.settings.wallpaper(one);
                assertEquals(Wallpaper.of(Wallpaper.USUAL), mine(phone), one);
            }
            phone.settings.wallpaper("game.jpg");
            assertEquals("game.jpg", mine(phone));
            byte[] packed = pack(phone, "game.jpg");
            assertNotNull(packed);
            BufferedImage small = Prints.read(packed, 2000);
            System.out.println("LIVE photo " + packed.length + " bytes, " + small.getWidth() + "x" + small.getHeight());
            assertTrue(packed.length <= 14_000 && packed[0] == (byte) 0xFF);
            assertEquals(72 / 156.0, (double) small.getWidth() / small.getHeight(), 0.02);
            phone.backdrops.told(kai, packed);
            shots.finger.until("the photo is read", 10, () -> phone.backdrops.of(kai).word == null);
            // Something that only begins like one changes nothing.
            packed[20] = packed[21] = 0;
            byte[] broken = java.util.Arrays.copyOf(packed, 40);
            phone.backdrops.told(kai, broken);
            shots.finger.pause(300);
            assertNull(phone.backdrops.of(kai).word);
            // In another world nobody has said anything.
            phone.backdrops.enter();
            assertSame(Backdrops.Theirs.USUAL, phone.backdrops.of(kai));
        }
    }

    /** Through a server with the mod: what goes in comes out, and nothing larger than a small photo gets through. */
    @Test
    void wire() {
        byte[] photo = new byte[Relay.Back.LARGEST];
        new java.util.Random(3).nextBytes(photo);
        UUID kai = TestAccount.number("Kai");
        for (byte[] what : List.of(bytes("art:reef"), photo)) {
            var to = io.netty.buffer.Unpooled.buffer();
            Relay.Back.CODEC.encode(to, new Relay.Back(what));
            Relay.Back back = Relay.Back.CODEC.decode(to);
            assertEquals(0, to.readableBytes());
            Relay.Backed.CODEC.encode(to, new Relay.Backed(kai, back.what()));
            Relay.Backed out = Relay.Backed.CODEC.decode(to);
            assertEquals(kai, out.who());
            assertArrayEquals(what, out.what());
            assertEquals(0, to.readableBytes());
        }
        assertThrows(RuntimeException.class, () -> Relay.Back.CODEC.encode(io.netty.buffer.Unpooled.buffer(), new Relay.Back(new byte[Relay.Back.LARGEST + 1])));
        // Somebody who changes it all the time is only heard a few times.
        Relay.Limit limit = new Relay.Limit(4, 50);
        int heard = 0;
        for (int tick = 1; tick <= 500; tick++) if (limit.allows(tick)) heard++;
        assertTrue(heard >= 10 && heard <= 15, "heard " + heard);
    }

    /** On a server without the mod. */
    @Test
    void relays() throws Exception {
        try (MessagesTest.Scene scene = new MessagesTest.Scene("backdrop-relays")) {
            Phone phone = scene.phone;
            TestAccount noor = new TestAccount("Noor");
            Path folder = Files.createTempDirectory("ophone-backdrop");
            Far.Shelf shelf = CubitTest.Someone.shelf(folder);
            shelf.write("ways", Far.Ways.of(List.of(scene.relay.address()), List.of()));
            Map<UUID, String> files = new ConcurrentHashMap<>();
            var game = java.util.concurrent.Executors.newSingleThreadExecutor();
            Gallery theirs = Gallery.backdrops((Account) noor, shelf, shelf, folder.resolve("players"), (player, time, file) -> files.put(player, file == null ? "" : file), game);
            theirs.on(true);
            theirs.mine("art:x", () -> bytes(Wallpaper.of("aurora")));
            phone.settings.wallpaper(Wallpaper.of("cherry"));
            phone.look().shown = true;
            scene.on();
            scene.until("theirs is out", () -> !scene.relay.events.isEmpty());
            scene.finger.until("this phone knows", 30, () -> {
                phone.chats.tick(MinecraftClient.getInstance());
                phone.backdrops.tick(MinecraftClient.getInstance());
                return Wallpaper.of("aurora").equals(phone.backdrops.of(noor.id()).word);
            });
            long[] last = new long[1];
            scene.finger.until("the other one knows", 30, () -> {
                phone.chats.tick(MinecraftClient.getInstance());
                phone.backdrops.tick(MinecraftClient.getInstance());
                // Otherwise it only asks once a minute.
                if (System.currentTimeMillis() - last[0] > 1500) {
                    last[0] = System.currentTimeMillis();
                    theirs.on(false);
                    theirs.on(true);
                    theirs.want(scene.account.id());
                }
                return !files.getOrDefault(scene.account.id(), "").isEmpty();
            });
            assertEquals(Wallpaper.of("cherry"), Files.readString(folder.resolve("players").resolve(files.get(scene.account.id()))));
            // As somebody who's blocked, they look like everybody else.
            phone.contacts.block(phone.contacts.add(noor.id(), "Noor"), true);
            assertSame(Backdrops.Theirs.USUAL, phone.backdrops.of(noor.id()));
            theirs.close();
            game.shutdown();
            phone.backdrops.close();
        }
    }

    private static final Handset[] PHONES = {Handset.PRO_16, Handset.THIRTEEN, Handset.SIX_S, Handset.ORIGINAL, Handset.TEN, Handset.DUO, Handset.AIR, Handset.FIVE_C};
    private static final String[] WALLS = {"art:reef", "art:aurora", "art:cherry", "color:3", "photo", "art:desert", "weather:", "art:ocean"};

    /** What they look like from the front, next to the one that's there until they're ready. */
    @Test
    void facades() throws Exception {
        try (Shots shots = new Shots("backdrop-facades")) {
            Phone phone = shots.phone;
            shots.take("own before");
            Path file = MessagesTest.photo(phone.settings.folder(), "game.jpg", 1920, 1080);
            byte[] photo = Prints.jpeg(Prints.shrink(Prints.read(Files.readAllBytes(file), 1280).getSubimage(390, 0, 500, 720), 520), 14_000);
            int count = PHONES.length + 2, wide = 520, high = 900;
            BufferedImage all = new BufferedImage(count / 2 * wide, 2 * high, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = all.createGraphics();
            g.setColor(new java.awt.Color(0xE9E9EF));
            g.fillRect(0, 0, all.getWidth(), all.getHeight());
            Turntable table = new Turntable();
            for (int i = 0; i < count; i++) {
                boolean bare = i == count - 1, open = i == count - 2;
                Handset what = open ? Handset.DUO : bare ? Handset.PRO_16 : PHONES[i];
                UUID who = TestAccount.number("Player" + i);
                Wear wear = new Wear(what, what.sold[0], open);
                if (!bare) phone.backdrops.told(who, open ? bytes("art:reef") : WALLS[i].equals("photo") ? photo : bytes(WALLS[i]));
                boolean reef = open || !bare && WALLS[i].equals("art:reef");
                Lit[] on = new Lit[1];
                if (!bare) shots.finger.until("phone " + i, 10, () -> {
                    on[0] = phone.facades.of(who, wear, open ? 1 : 0);
                    return on[0] != null && on[0].layer(0) != null && (reef || phone.backdrops.of(who) != Backdrops.Theirs.USUAL);
                });
                if (i == 0) {
                    // For tools/art/held.py, which makes the one that's built in out of it.
                    var screen = on[0].getClass().getDeclaredField("screen");
                    screen.setAccessible(true);
                    var frost = Screenful.class.getDeclaredField("frost");
                    frost.setAccessible(true);
                    var view = ((Frost) frost.get(screen.get(on[0]))).step(0);
                    Studio.save(Studio.draw(288, 624, 1, 0xFF000000, context -> {
                        Paint paint = new Paint(context, new Pose((Pose.MIDDLE_X - Canvas.X) * 4, (Pose.MIDDLE_Y - Canvas.Y) * 4, 4, 0, 0, 0));
                        new Canvas(paint, null).image(view, com.mojang.blaze3d.textures.FilterMode.NEAREST, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0, 1, 1, 0);
                        paint.finish();
                    }), new File(System.getProperty("pictures"), "facade-flat.png"));
                }
                table.draw(2 * wide, 2 * high, 0, 0, 0, 0.86F, wear, open ? 1 : 0, false, on[0]);
                g.drawImage(Studio.read(table.picture()).getScaledInstance(wide, high, java.awt.Image.SCALE_AREA_AVERAGING), i % (count / 2) * wide, i / (count / 2) * high, null);
            }
            g.dispose();
            table.close();
            Studio.save(all, new File(System.getProperty("pictures"), "facades.png"));
            shots.take("own after");
        }
    }

    /** In the hands of players, the way it was seen on a server. */
    @Test
    void hands() throws Exception {
        try (Shots shots = new Shots("backdrop-hands")) {
            Phone phone = shots.phone;
            PictureTest.set(null, OPhone.class, "phone", phone);
            var them = shots.stage.visit("Kai", 12, 14, 200);
            Lens lens = new Lens(new Scenery());
            for (int i = 0; i < 160; i++) {
                lens.film(them, false, 900, 900);
                Thread.sleep(12);
            }
            Method draw = Lens.class.getDeclaredMethod("draw", net.minecraft.client.world.ClientWorld.class, Vec3d.class, Vector3f.class, List.class, int.class, int.class, float.class);
            draw.setAccessible(true);
            String[] walls = {"art:aurora", "art:cherry", "art:nether"};
            Handset[] phones = {Handset.THIRTEEN, Handset.PRO_16, Handset.SIX_S};
            BufferedImage all = new BufferedImage(walls.length * 900, 900, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < walls.length; i++) {
                Look look = new Look();
                look.handset = phones[i];
                phone.signals.told(them.getUuid(), new Signals.State(true, Wear.number(look)));
                phone.backdrops.told(them.getUuid(), bytes(walls[i]));
                EntityRenderState[] state = new EntityRenderState[1];
                for (int j = 0; j < 40; j++) {
                    state[0] = MinecraftClient.getInstance().getEntityRenderDispatcher().getAndUpdateRenderState(them, 1);
                    Held held = state[0].getData(Held.KEY);
                    assertEquals(them.getUuid(), held.who());
                    phone.facades.of(held.who(), held.wear(), held.open());
                    shots.finger.pause(30);
                }
                state[0].displayName = null;
                state[0].shadowPieces.clear();
                double turn = Math.toRadians(them.getYaw() + 222), far = 1.35;
                Vec3d at = them.getEyePos().add(-Math.sin(turn) * far, 0.5, Math.cos(turn) * far), to = them.getEyePos().add(0, -0.35, 0).subtract(at).normalize();
                draw.invoke(lens, shots.stage.world, at, new Vector3f((float) to.x, (float) to.y, (float) to.z), List.of(state[0]), 900, 900, 1F);
                all.createGraphics().drawImage(Studio.read(lens.picture()), i * 900, 0, null);
            }
            Studio.save(all, new File(System.getProperty("pictures"), "backdrop-hands.png"));
            PictureTest.set(null, OPhone.class, "phone", null);
        }
    }
}
