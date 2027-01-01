package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.CubitTest;
import com.studiobing.ophone.far.GalleryTest;
import com.studiobing.ophone.far.Side;
import com.studiobing.ophone.far.TestAccount;
import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** The pictures that players choose for themselves, wherever they're seen, over a made-up relay on this computer. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class ProfilesTest {
    /** One of the wallpapers, as a picture of somebody. */
    private static byte[] some(String wall) throws Exception {
        try (var in = Objects.requireNonNull(ProfilesTest.class.getResourceAsStream("/assets/ophone/textures/gui/wall/" + wall + ".jpg"))) {
            var all = Prints.read(in.readAllBytes(), 1200);
            int side = Math.min(all.getWidth(), all.getHeight());
            var out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(all.getSubimage((all.getWidth() - side) / 2, (all.getHeight() - side) / 2, side, side), "png", out);
            return Prints.jpeg(Prints.read(out.toByteArray(), 256), 14_000);
        }
    }

    static final class Scene implements AutoCloseable {
        final MessagesTest.Scene it;
        final Phone phone;
        final Finger finger;
        final Shots shots;
        final List<AutoCloseable> others = new ArrayList<>();

        Scene(String name) throws Exception {
            it = new MessagesTest.Scene(name);
            phone = it.phone;
            finger = it.finger;
            shots = it.shots;
            phone.feed.connect(it.account, CubitTest.BOSS.id());
        }

        void until(String what, BooleanSupplier done) throws Exception {
            finger.until(what, 40, () -> {
                phone.chats.tick(MinecraftClient.getInstance());
                phone.feed.tick();
                phone.profiles.tick();
                return done.getAsBoolean();
            });
        }

        void wait(int milliseconds) throws Exception {
            long end = System.nanoTime() + milliseconds * 1_000_000L;
            until("time passes", () -> System.nanoTime() > end);
        }

        GalleryTest.Someone other(String name, String wall) throws Exception {
            GalleryTest.Someone one = new GalleryTest.Someone(name, it.relay);
            others.add(one);
            if (wall != null) one.shows(wall, some(wall));
            return one;
        }

        /** A picture of this player, as the address book keeps it. */
        String own(String wall) throws Exception {
            String name = phone.contacts.faces.keep(Prints.image(Prints.read(some(wall), 256)));
            Path file = phone.settings.folder().resolve("contact photos").resolve(name);
            until("it's saved", () -> Files.exists(file) && file.toFile().length() > 0);
            wait(200);
            return name;
        }

        /** Whether a phone that asks now gets a picture of this player. */
        boolean seen(boolean there) throws Exception {
            try (GalleryTest.Someone one = new GalleryTest.Someone("Asks", it.relay)) {
                one.gallery.want(it.account.id());
                long end = System.nanoTime() + 1_200_000_000L;
                until("an answer", () -> System.nanoTime() > end || there && !one.files.getOrDefault(it.account.id(), "").isEmpty());
                return !one.files.getOrDefault(it.account.id(), "").isEmpty();
            }
        }

        void seen() throws Exception {
            for (int i = 0; i < 8; i++) if (seen(true)) return;
            fail("others never see it");
        }

        void gone() throws Exception {
            for (int i = 0; i < 8; i++) if (!seen(false)) return;
            fail("others still see it");
        }

        @Override
        public void close() throws Exception {
            for (AutoCloseable one : others) one.close();
            phone.profiles.close();
            phone.feed.close();
            it.close();
        }
    }

    /** What others look like in Messages, in the list of all players, and in Cubit. */
    @Test
    void others() throws Exception {
        String[] names = {"Ava", "Ari", "Creeper_Carl", "Fern", "GoldenGus", "Hazel_", "Milo"}, walls = {"cherry", "aurora", "nether", null, "desert", "ocean", "deepdark"};
        try (Scene scene = new Scene("profile-pictures")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = phone.chats;
            for (int i = 0; i < names.length; i++) {
                Side side = new Side(new TestAccount(names[i]), scene.it.relay);
                scene.others.add(side);
                side.knows(scene.it.account.id());
                side.far.listed(true);
                scene.other(names[i], walls[i]);
            }
            scene.it.on();
            phone.look().cubit = true;
            UUID ava = TestAccount.number("Ava"), milo = TestAccount.number("Milo"), fern = TestAccount.number("Fern");
            phone.contacts.add(ava, "Ava");
            phone.contacts.add(milo, "Milo");
            phone.contacts.add(fern, "Fern");
            String[] said = {"see you at the farm", "ok bring the pickaxe", "who took my cow"}, who = {"Ava", "Milo", "Fern"};
            for (int i = 0; i < who.length; i++) chats.add(chats.talk(who[i]), new Chats.Line(false, who[i], said[i], System.currentTimeMillis() - (i + 1) * 600_000L));
            scene.until("connected", () -> chats.far.connected() && phone.feed.cubit.connected());

            phone.open(App.MESSAGES);
            scene.until("their pictures", () -> phone.profiles.of(phone.contacts.of("Ava")) != null && phone.profiles.of(phone.contacts.of("Milo")) != null);
            assertNull(phone.profiles.of(phone.contacts.of("Fern")), "somebody without one still has their skin");
            scene.wait(900);
            scene.shots.take("messages");
            scene.shots.large("messages");

            // The list of all players, where nobody is a contact.
            scene.until("all players", () -> phone.roster.all().size() == names.length);
            finger.click(Canvas.MIDDLE, Canvas.LARGE + 7);
            scene.wait(600);
            scene.until("everybody who has one", () -> phone.roster.all().stream().filter(one -> phone.profiles.of(one) != null).count() == names.length - 1);
            scene.wait(700);
            scene.shots.take("all players");
            scene.shots.large("all players");

            // A conversation, and the card behind it.
            phone.talk("Ava");
            scene.wait(900);
            scene.shots.take("a conversation");
            scene.shots.large("conversation");
            phone.contact("Ava");
            scene.wait(900);
            scene.shots.take("her card");
            scene.shots.large("card");

            // Another picture that this player has given her is the one that counts here.
            String mine = scene.own("bluesilk");
            phone.contacts.photo(phone.contacts.of("Ava"), mine);
            phone.open(App.MESSAGES);
            scene.wait(900);
            scene.shots.take("my own picture of her");
            phone.contacts.photo(phone.contacts.of("Ava"), null);

            // The same in Cubit.
            CubitTest.Someone posts = new CubitTest.Someone("Milo", scene.it.relay);
            scene.others.add(posts);
            Path photo = MessagesTest.photo(Files.createTempDirectory("ophone-post"), "post.jpg", 900, 1200), small = MessagesTest.photo(Files.createTempDirectory("ophone-post"), "small.jpg", 300, 400);
            String id = posts.post("The barn at noon", small, photo, 900, 1200, 0, new byte[]{1, 2, 3}, List.of());
            scene.until("the post", () -> phone.feed.post(id) != null);
            phone.open(App.CUBIT);
            scene.until("its picture", () -> phone.feed.shot(phone.feed.post(id), true).file != null);
            scene.wait(900);
            scene.shots.take("cubit");
            scene.shots.large("cubit");
            CubitPage page = (CubitPage) phone.page();
            page.person(milo);
            scene.wait(900);
            scene.shots.take("profile");
            scene.shots.large("profile");

            // Somebody blocked has none, and neither has anybody once nothing comes in anymore.
            phone.contacts.block(phone.contacts.of("Ava"), true);
            assertNull(phone.profiles.of(phone.contacts.of("Ava")));
            phone.contacts.block(phone.contacts.of("Ava"), false);
            assertNotNull(phone.profiles.of(phone.contacts.of("Ava")));
            phone.look().cubit = phone.look().anywhere = false;
            assertNull(phone.profiles.of(phone.contacts.of("Ava")));
        }
    }

    /** What others get to see of this player, and that it's never anything nobody has said yes to. */
    @Test
    void own() throws Exception {
        try (Scene scene = new Scene("profile-own")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Contacts.Contact me = phone.contacts.me();
            // From before others could see it.
            phone.contacts.photo(me, scene.own("aurora"));
            scene.it.on();
            scene.until("connected", phone.chats.far::connected);
            scene.wait(600);
            assertFalse(scene.seen(false), "nobody has said yes yet");
            phone.open(App.MESSAGES);
            scene.wait(900);
            scene.shots.take("asks once");
            scene.shots.large("asks");
            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 12);
            scene.wait(500);
            assertTrue(phone.look().toldPhoto && me.photo == null);
            assertFalse(scene.seen(false), "the answer was no");
            phone.home();
            phone.open(App.MESSAGES);
            scene.wait(700);
            scene.shots.take("doesn't ask again");

            // On the card of this player.
            phone.contact(me.name);
            scene.wait(700);
            scene.shots.take("my card");
            phone.page().wheel(new org.joml.Vector2f(Canvas.MIDDLE, 100), 40);
            scene.wait(500);
            scene.shots.take("no switch");

            // Another one takes its place, and the skin does too.
            phone.contacts.photo(me, scene.own("cherry"));
            scene.wait(500);
            scene.seen();
            phone.contacts.photo(me, null);
            scene.wait(500);
            scene.gone();

            // Whoever turns everything off takes it along.
            phone.contacts.photo(me, scene.own("ocean"));
            scene.wait(500);
            scene.seen();
            phone.look().anywhere = false;
            phone.chats.meet();
            scene.wait(1500);
            scene.gone();
            scene.until("nobody's connected anymore", () -> scene.it.relay.guests.isEmpty());
        }
    }

    /** Choosing a new one says right there that others see it, and nobody asks again. */
    @Test
    void chosen() throws Exception {
        try (Scene scene = new Scene("profile-chosen")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Contacts.Contact me = phone.contacts.me();
            scene.it.on();
            scene.until("connected", phone.chats.far::connected);
            phone.contact(me.name);
            scene.wait(500);
            scene.shots.take("without one");
            finger.click(Canvas.RIGHT - 9, Canvas.TOP + 5.5F);
            scene.wait(600);
            finger.click(Canvas.MIDDLE, 48);
            scene.wait(900);
            finger.click(39, 60);
            scene.wait(900);
            finger.click(58, Canvas.END - 8);
            scene.wait(1200);
            scene.shots.take("says it");
            scene.shots.large("says it");
            assertNull(me.photo);
            assertFalse(scene.seen(false), "not before it's done");
            finger.click(Canvas.RIGHT - 8.4F, 25);
            scene.wait(600);
            assertNotNull(me.photo);
            assertTrue(phone.profiles.shown());
            scene.shots.take("done");
            scene.seen();
            phone.open(App.MESSAGES);
            scene.wait(900);
            scene.shots.take("no question");
        }
    }

    /** With only Cubit, it's Cubit that asks. */
    @Test
    void cubit() throws Exception {
        try (Scene scene = new Scene("profile-cubit")) {
            Phone phone = scene.phone;
            phone.contacts.photo(phone.contacts.me(), scene.own("aurora"));
            phone.look().cubit = true;
            phone.open(App.CUBIT);
            scene.until("connected", phone.feed.cubit::connected);
            scene.wait(900);
            scene.shots.take("asks");
            assertFalse(scene.seen(false));
            scene.finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 23);
            scene.wait(500);
            assertTrue(phone.profiles.shown());
            scene.seen();
            scene.shots.take("answered");
        }
    }

    /** One that shouldn't be there: gone for whoever reports it, and for everybody after three of them. */
    @Test
    void reports() throws Exception {
        try (Scene scene = new Scene("profile-reports")) {
            Phone phone = scene.phone;
            scene.other("Milo", "nether");
            scene.other("Ava", "cherry");
            scene.it.on();
            phone.look().cubit = true;
            UUID milo = TestAccount.number("Milo"), ava = TestAccount.number("Ava");
            phone.contacts.add(milo, "Milo");
            phone.contacts.add(ava, "Ava");
            scene.until("connected", () -> phone.chats.far.connected() && phone.feed.cubit.connected());
            scene.until("both pictures", () -> phone.profiles.of(phone.contacts.of("Milo")) != null && phone.profiles.of(phone.contacts.of("Ava")) != null);
            phone.contact("Milo");
            scene.wait(900);
            phone.page().wheel(new org.joml.Vector2f(Canvas.MIDDLE, 100), 40);
            scene.wait(500);
            scene.shots.take("his card");
            scene.shots.large("report");
            Bit his = phone.profiles.bit(milo), hers = phone.profiles.bit(ava);
            phone.profiles.report(phone.contacts.of("Milo"), "rude");
            assertNull(phone.profiles.of(phone.contacts.of("Milo")), "gone right away here");
            assertNotNull(phone.profiles.of(phone.contacts.of("Ava")));
            scene.wait(500);
            scene.shots.take("his skin again");

            // Three others don't want to see hers.
            phone.open(App.CUBIT);
            CubitPage page = (CubitPage) phone.page();
            page.person(ava);
            scene.wait(700);
            scene.shots.take("her profile");
            String about = "photo " + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.nio.ByteBuffer.allocate(16).putLong(ava.getMostSignificantBits()).putLong(ava.getLeastSignificantBits()).array()) + " unsafe";
            for (String name : new String[]{"Kai", "Noor", "Zuri"}) {
                assertNotNull(phone.profiles.of(phone.contacts.of("Ava")));
                CubitTest.Someone one = new CubitTest.Someone(name, scene.it.relay);
                scene.others.add(one);
                scene.until("they're connected", one.cubit::connected);
                one.cubit.say(Bit.Kind.REPORT, hers.id(), null, true, about);
                int count = scene.others.size() - 2;
                scene.until("report " + count, () -> phone.feed.reported(hers.id()) == count);
            }
            assertNull(phone.profiles.of(phone.contacts.of("Ava")));
            scene.wait(400);
            scene.shots.take("her skin again");
            assertEquals(1, phone.feed.reported(his.id()), "the others can tell");
        }
        // Whoever decides about it sees what it is, and for everybody it's over then.
        try (Scene scene = new Scene("profile-review")) {
            Phone phone = scene.phone;
            phone.feed.connect(CubitTest.BOSS, CubitTest.BOSS.id());
            scene.other("Ava", "cherry");
            phone.look().cubit = true;
            UUID ava = TestAccount.number("Ava");
            phone.contacts.add(ava, "Ava");
            scene.until("connected", phone.feed.cubit::connected);
            scene.until("the picture", () -> phone.profiles.bit(ava) != null);
            assertEquals("Ava", phone.feed.person(ava).name());
            Bit hers = phone.profiles.bit(ava);
            CubitTest.Someone one = new CubitTest.Someone("Kai", scene.it.relay);
            scene.others.add(one);
            scene.until("they're connected", one.cubit::connected);
            one.cubit.say(Bit.Kind.REPORT, hers.id(), null, true, "photo " + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.nio.ByteBuffer.allocate(16).putLong(ava.getMostSignificantBits()).putLong(ava.getLeastSignificantBits()).array()) + " unsafe");
            phone.open(App.CUBIT);
            scene.until("one to decide about", () -> phone.feed.judged().size() == 1);
            CubitPage page = (CubitPage) phone.page();
            page.go(new ReviewView(page));
            scene.wait(900);
            scene.shots.take("review");
            scene.shots.large("review");
            phone.feed.rule(hers.id(), Bit.REMOVED);
            scene.wait(600);
            assertNull(phone.profiles.of(phone.contacts.of("Ava")));
            assertTrue(phone.feed.judged().isEmpty());
        }
    }
}
