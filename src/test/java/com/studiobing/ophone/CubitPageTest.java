package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.CubitTest;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.TestAccount;
import com.studiobing.ophone.far.TestRelay;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** Cubit as a player uses it, with made-up players over a made-up relay on this computer. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class CubitPageTest {
    /** Where the bar's places are. */
    private static final double BAR = CubitPage.BAR + 6;

    private static double tab(CubitPage.Tab tab) {
        return Canvas.X + 4 + (tab.ordinal() + 0.5) * (Canvas.WIDTH - 8) / 5;
    }

    static final class Scene implements AutoCloseable {
        final Shots shots;
        final Phone phone;
        final Finger finger;
        final Feed feed;
        final TestRelay relay = new TestRelay();
        final List<CubitTest.Someone> others = new ArrayList<>();

        /** @param account whose phone it is, never the name of the player in the test */
        Scene(String name, TestAccount account) throws Exception {
            shots = LibraryTest.prepared(name);
            phone = shots.phone;
            finger = shots.finger;
            feed = phone.feed;
            // Without this file it would use the real relays.
            Path ways = phone.settings.folder().resolve("messages/ways.json");
            Kept.write(ways, Far.Ways.of(List.of(relay.address()), List.of(relay.place())));
            String said = Files.readString(ways);
            assertTrue(said.contains(relay.address()) && !said.contains("wss:") && !said.contains("https:"), "only the made-up relay");
            feed.connect(account, CubitTest.BOSS.id());
        }

        /** The hidden browser that lives need. Its microphone is made up, and nobody hears it. */
        void browser() throws Exception {
            Files.createSymbolicLink(shots.folder.resolve("chrome"), Path.of(System.getProperty("live"), "chrome"));
            assertTrue(phone.web.ready());
        }

        CubitPage page() {
            return (CubitPage) phone.page();
        }

        void until(String what, BooleanSupplier done) throws Exception {
            finger.until(what, 40, () -> {
                feed.tick();
                phone.lives();
                phone.cameras.tick();
                return done.getAsBoolean();
            });
        }

        void wait(int milliseconds) throws Exception {
            long end = System.nanoTime() + milliseconds * 1_000_000L;
            until("time passes", () -> System.nanoTime() > end);
        }

        CubitTest.Someone other(String name) throws Exception {
            CubitTest.Someone one = new CubitTest.Someone(name, relay);
            others.add(one);
            return one;
        }

        /** One of the photos of this phone, as if somebody else had taken it. */
        String post(CubitTest.Someone who, int photo, String text) throws Exception {
            return post(who, phone.photos.all().get(photo), text, List.of());
        }

        String post(CubitTest.Someone who, Path from, String text, List<Bit.Tag> tags) throws Exception {
            Path small = Files.createTempFile("ophone", ".jpg"), large = Files.createTempFile("ophone", ".jpg");
            Media.Ready[] ready = {null};
            boolean[] there = {false};
            byte[][] look = {null};
            feed.media.prepare(from, one -> {
                ready[0] = one;
                feed.media.blur(one.shot(), blur -> look[0] = blur);
                feed.media.small(one.shot(), small, 40_000, (wide, high) -> there[0] = true);
            });
            until("ready", () -> there[0] && look[0] != null);
            Files.copy(ready[0].send(), large, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            Media.Shot shot = ready[0].shot();
            return who.post(text, small, large, shot.wide, shot.high, shot.video ? Math.max(1, shot.seconds) : 0, look[0], tags);
        }

        void tap(CubitPage.Tab tab) throws Exception {
            finger.click(tab(tab), BAR);
            wait(400);
        }

        /** Presses what's there, wherever it is on the glass right now. */
        void press(double x, double y) throws Exception {
            finger.click(x, y);
            wait(350);
        }

        @Override
        public void close() throws Exception {
            shots.close();
            for (CubitTest.Someone one : others) one.close();
            feed.close();
            phone.chats.close();
            relay.close();
        }
    }

    @Test
    void looks() throws Exception {
        try (Scene scene = new Scene("cubit", new TestAccount("Robin"))) {
            Feed feed = scene.feed;
            Finger finger = scene.finger;
            Shots shots = scene.shots;
            shots.take("home screen");
            finger.icon(App.CUBIT);
            scene.wait(900);
            assertFalse(scene.phone.look().cubit);
            assertFalse(feed.cubit.connected(), "nothing goes anywhere before somebody said yes");
            shots.take("welcome");
            shots.large("welcome");
            finger.click(39, Canvas.BOTTOM - 24);
            assertTrue(scene.phone.look().cubit);
            scene.until("connected", feed.cubit::connected);
            scene.until("it knows there's nothing", () -> !feed.fresh());
            shots.take("nothing yet");

            // Others post, and it's there without anybody doing anything.
            CubitTest.Someone alex = scene.other("Alex"), milo = scene.other("Milo"), zuri = scene.other("Zuri");
            String first = scene.post(milo, 6, "The barn at noon");
            String video = scene.post(zuri, 1, "Elytra run through the canyon, took me nine tries and most of my rockets but it was so worth it. Next time without the wall");
            String wide = scene.post(alex, 3, "The new storage room is finally done");
            scene.until("three posts", () -> feed.newest().size() == 3);
            assertEquals(List.of(wide, video, first), feed.newest().stream().map(Bit::id).toList());
            until(alex, first);
            alex.cubit.say(Bit.Kind.LIKE, first, milo.account.id(), true, "");
            zuri.cubit.say(Bit.Kind.LIKE, first, milo.account.id(), true, "");
            alex.cubit.comment(first, milo.account.id(), "This is unreal");
            zuri.cubit.comment(first, milo.account.id(), "Coordinates please, I need to see this for myself. Is it near the village?");
            alex.cubit.say(Bit.Kind.FOLLOW, zuri.account.id().toString(), zuri.account.id(), true, "");
            scene.until("the picture's there", () -> feed.shot(feed.post(wide), true).file != null);
            shots.take("home");
            shots.large("home");
            finger.drag(39, 110, 39, 50, 0);
            scene.until("likes and comments of the ones in sight", () -> feed.shot(feed.post(video), true).file != null);
            finger.pause(900);
            shots.take("a video");
            finger.drag(39, 120, 39, 30, 0);
            scene.until("likes", () -> feed.likes(first) == 2 && feed.comments(first).size() == 2);
            finger.drag(39, 120, 39, 40, 0);
            finger.pause(700);
            shots.take("the last one");

            // Twice on a picture is a heart.
            scene.page().post(feed.post(first));
            scene.wait(500);
            twice(scene, 39, 70);
            assertTrue(feed.liked(first));
            finger.pause(180);
            shots.take("a heart");
            scene.until("it's there for the others", () -> milo.count(Bit.Kind.LIKE, first) == 3);
            assertEquals(3, feed.likes(first));
            finger.pause(800);
            shots.large("post");

            // Saying something.
            scene.page().talk(feed.post(first));
            scene.wait(500);
            shots.take("comments");
            finger.type("Found the same one!");
            finger.pause(200);
            shots.take("writing");
            shots.large("comments");
            finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
            scene.until("everybody can read it", () -> feed.comments(first).size() == 3 && milo.count(Bit.Kind.COMMENT, first) == 3);
            scene.wait(300);
            shots.take("said");
            scene.phone.back();
            scene.wait(500);

            // To somebody in Messages.
            scene.phone.contacts.add(TestAccount.number("Kai"), "Kai");
            scene.phone.contacts.add(TestAccount.number("Noor"), "Noor");
            scene.page().share(feed.post(first));
            scene.wait(500);
            shots.take("sharing");
            finger.click(Canvas.X + 3 + 16.5 * 1.5, 72 + 8);
            scene.wait(300);
            shots.take("somebody chosen");
            shots.large("sharing");
            scene.phone.back();
            scene.wait(400);
            scene.phone.back();
            scene.wait(400);

            // What comes along in Messages, and leads back here.
            Chats.Talk talk = scene.phone.chats.talk("Kai");
            scene.phone.chats.add(talk, new Chats.Line(false, "Kai", "have you seen this?", System.currentTimeMillis()));
            scene.phone.chats.add(talk, new Chats.Line(false, "Kai", feed.link(feed.post(first)), System.currentTimeMillis()));
            assertEquals("Post by Milo", Chats.words(talk.lines.getLast()));
            scene.phone.talk("Kai");
            scene.until("the small picture", () -> feed.shot(feed.post(first), false).file != null);
            scene.wait(700);
            shots.take("in Messages");
            shots.large("messages");
            finger.click(Canvas.X + 24, Canvas.Y + 84);
            scene.wait(700);
            assertEquals(App.CUBIT, finger.app());
            shots.take("and back");
            scene.phone.back();
            scene.wait(400);

            scene.tap(CubitPage.Tab.EXPLORE);
            scene.until("small pictures", () -> feed.newest().stream().allMatch(post -> feed.shot(post, false).file != null));
            shots.take("explore");
            shots.large("explore");
            finger.click(35, Canvas.TOP + 5);
            finger.type("mil");
            scene.wait(700);
            shots.take("a search");
            assertEquals("Milo", feed.found("mil").getFirst().name());
            finger.click(30, Canvas.TOP + 21);
            scene.wait(700);
            shots.take("somebody");
            shots.large("somebody");
            // Follow.
            float follow = Canvas.LIST + 1 + 18 + 4 + 5;
            finger.click(20, follow);
            assertTrue(feed.follows(milo.account.id()));
            scene.until("they know", () -> milo.count(Bit.Kind.FOLLOW, milo.account.id().toString()) == 1);

            scene.tap(CubitPage.Tab.REELS);
            scene.wait(1200);
            assertEquals(1, feed.videos().size());
            shots.take("reels");
            shots.large("reels");
            scene.tap(CubitPage.Tab.NEW);
            scene.wait(600);
            shots.take("new post");
        }
    }

    private static void until(CubitTest.Someone who, String post) throws Exception {
        long end = System.nanoTime() + 20_000_000_000L;
        while (who.post(post) == null) {
            assertTrue(System.nanoTime() < end, "never came");
            Thread.sleep(20);
        }
    }

    static void twice(Scene scene, double x, double y) throws Exception {
        scene.finger.pause(300);
        for (int i = 0; i < 2; i++) {
            scene.finger.button(x, y, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT, true);
            scene.finger.button(x, y, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT, false);
        }
    }

    /** From the camera roll to everybody, with what others then do, and back out again. */
    @Test
    void posting() throws Exception {
        try (Scene scene = new Scene("cubit-posting", new TestAccount("Robin"))) {
            Feed feed = scene.feed;
            Finger finger = scene.finger;
            Shots shots = scene.shots;
            scene.phone.look().cubit = true;
            CubitTest.Someone alex = scene.other("Alex");
            finger.icon(App.CUBIT);
            scene.until("connected", feed.cubit::connected);

            // Only what was made in the game.
            Path photo = scene.phone.photos.all().get(3), brought = scene.phone.photos.all().get(2), screen = scene.phone.photos.all().get(4);
            scene.phone.photos.facts.of(brought).imported = true;
            scene.phone.photos.facts.of(screen).screen = true;
            assertTrue(feed.game(photo));
            assertFalse(feed.game(brought));
            assertFalse(feed.game(screen));
            feed.post(brought, "never", List.of());
            assertTrue(feed.sending().isEmpty());

            scene.tap(CubitPage.Tab.NEW);
            scene.wait(500);
            shots.take("choosing");
            finger.click(Canvas.X + 13, Canvas.LARGE + 1 + PostGrid.TALL * 1.5);
            scene.wait(600);
            finger.type("First light at the farm");
            scene.wait(200);
            shots.take("a caption");
            shots.large("caption");
            finger.click(Canvas.RIGHT - 9, Canvas.TOP + 5.6);
            scene.wait(60);
            shots.take("on its way");
            scene.until("it's out", () -> feed.sending().isEmpty() && feed.newest().size() == 1);
            Bit post = feed.newest().getFirst();
            assertEquals("First light at the farm", post.text());
            assertTrue(feed.mine(post) && feed.own(post));
            until(alex, post.id());
            scene.until("its picture", () -> feed.shot(post, true).file != null);
            shots.take("there it is");

            // What others do shows up at the top of the glass, and with the app open only behind the heart.
            alex.cubit.say(Bit.Kind.LIKE, post.id(), feed.me(), true, "");
            scene.until("a heart", () -> feed.unread() == 1);
            assertEquals(0, scene.phone.notices.count(App.CUBIT));
            finger.line();
            scene.wait(500);
            alex.cubit.comment(post.id(), feed.me(), "Love that red barn");
            alex.cubit.say(Bit.Kind.FOLLOW, feed.me().toString(), feed.me(), true, "");
            scene.until("two more", () -> feed.unread() == 3 && scene.phone.notices.count(App.CUBIT) == 2);
            finger.pause(400);
            shots.take("a banner");
            shots.large("banner");
            assertEquals(3, scene.phone.unread(App.CUBIT));
            // It's right on top of the icon.
            scene.until("the banner goes", () -> scene.phone.notices.banner() == null);
            finger.icon(App.CUBIT);
            scene.wait(500);
            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6);
            scene.wait(700);
            assertEquals(0, feed.unread());
            shots.take("notifications");
            shots.large("notifications");
            scene.tap(CubitPage.Tab.PROFILE);
            scene.wait(500);
            shots.take("own profile");
            shots.large("profile");
            finger.click(39, Canvas.LARGE + 1 + 18 + 4 + 4.7);
            scene.wait(500);
            finger.type("Builder of small farms");
            scene.wait(200);
            shots.take("a bio");
            finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
            // Others see it once they look at this player.
            scene.wait(300);
            for (int i = 0; i < 20 && !"Builder of small farms".equals(alex.bios.get(feed.me())); i++) {
                alex.cubit.who(feed.me(), () -> {
                });
                scene.wait(300);
            }
            assertEquals("Builder of small farms", alex.bios.get(feed.me()));
            scene.wait(500);
            assertEquals("Builder of small farms", feed.person(feed.me()).bio());
            shots.take("with it");
            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6);
            scene.wait(600);
            shots.take("options");

            // Gone for everybody.
            feed.remove(post);
            assertTrue(feed.newest().isEmpty());
            scene.until("for the others too", () -> alex.post(post.id()) == null);
            scene.page().turn(false);
            scene.wait(300);
            assertFalse(feed.cubit.connected());
        }
    }

    /** Three reports hide something, blocked players are gone, and the one who decides can take things away or give them back. */
    /** What was put together in Clips can be a reel too, as long as all of it is from the game. */
    @Test
    void clips() throws Exception {
        try (Scene scene = new Scene("cubit-clips", new TestAccount("Robin"))) {
            Phone phone = scene.phone;
            Feed feed = scene.feed;
            Finger finger = scene.finger;
            Photos photos = phone.photos;
            phone.look().cubit = true;
            CubitTest.Someone alex = scene.other("Alex");
            finger.icon(App.CUBIT);
            scene.until("connected", feed.cubit::connected);

            List<Path> videos = photos.all().stream().filter(Photos::video).toList();
            Path video = videos.get(0), other = videos.get(1), still = photos.all().stream().filter(one -> !Photos.video(one)).findFirst().orElseThrow();
            assertTrue(feed.game(video) && feed.game(other) && feed.game(still));
            Bit.Tag kai = new Bit.Tag(UUID.nameUUIDFromBytes("Kai".getBytes()), "Kai", -1, -1), zuri = new Bit.Tag(UUID.nameUUIDFromBytes("Zuri".getBytes()), "Zuri", 0.4F, 0.6F);
            photos.facts.mine(video).seen = new ArrayList<>(List.of(kai));
            photos.facts.mine(still).seen = new ArrayList<>(List.of(zuri, kai));
            Montage montage = new Montage();
            montage.id = montage.name = "one";
            for (Path one : List.of(video, still)) montage.pieces.add(Cutting.piece(one));
            for (Montage.Piece piece : montage.pieces) piece.to = Math.min(piece.to, 1.2);
            Path made = made(scene, montage);
            Facts.Fact fact = photos.facts.of(made);
            assertTrue(feed.game(made));
            assertEquals(List.of("Kai", "Zuri"), fact.tags().stream().map(Bit.Tag::name).toList());
            assertTrue(fact.tags().stream().noneMatch(Bit.Tag::placed));
            assertFalse(fact.placed(), "it isn't from one place");

            // Something from outside in it, even if it's only what it sounds like.
            photos.facts.mine(other).imported = true;
            Montage mixed = montage.copy();
            mixed.id = "two";
            mixed.pieces.add(Cutting.piece(other));
            mixed.pieces.getLast().to = 0.5;
            assertFalse(feed.game(made(scene, mixed)));
            Montage heard = montage.copy();
            heard.id = "three";
            Montage.Song song = new Montage.Song();
            song.path = other.getFileName().toString();
            song.video = true;
            song.to = song.whole = 1;
            heard.songs.add(song);
            assertFalse(feed.game(made(scene, heard)));
            photos.refresh();
            scene.until("all of them", () -> photos.all().contains(made));

            // The finished one is in the list like any other, and becomes a reel.
            scene.tap(CubitPage.Tab.NEW);
            scene.wait(600);
            scene.shots.take("in the list");
            scene.shots.large("list");
            finger.click(Canvas.X + PostGrid.WIDE * 2.5 + 2 * PostGrid.GAP, Canvas.LARGE + 1 + PostGrid.TALL / 2);
            scene.wait(600);
            assertEquals(made, LibraryTest.get(scene.page().view(), "photo"));
            finger.type("My first edit");
            scene.wait(200);
            scene.shots.take("a caption");
            scene.shots.large("caption");
            // That the video is done may just have been said, right above the button.
            scene.phone.notices.hide();
            scene.wait(500);
            finger.click(Canvas.RIGHT - 9, Canvas.TOP + 5.6);
            scene.until("it's out", () -> feed.sending().isEmpty() && feed.videos().size() == 1);
            Bit post = feed.videos().getFirst();
            assertEquals("My first edit", post.text());
            until(alex, post.id());
            assertTrue(alex.post(post.id()).shot().video());
            assertEquals(2, alex.post(post.id()).shot().tags().size());
            scene.until("the video", () -> feed.shot(post, true).file != null);
            scene.tap(CubitPage.Tab.REELS);
            scene.wait(900);
            scene.shots.take("a reel");
            scene.shots.large("reel");
        }
    }

    private static Path made(Scene scene, Montage montage) throws Exception {
        Exporter exporter = scene.phone.films.exporter;
        exporter.start(montage);
        scene.until("it's exported", () -> !exporter.works());
        assertFalse(exporter.failed);
        return java.util.Objects.requireNonNull(exporter.made);
    }

    @Test
    void reports() throws Exception {
        try (Scene scene = new Scene("cubit-reports", CubitTest.BOSS)) {
            Feed feed = scene.feed;
            Finger finger = scene.finger;
            Shots shots = scene.shots;
            scene.phone.look().cubit = true;
            CubitTest.Someone alex = scene.other("Alex"), milo = scene.other("Milo"), zuri = scene.other("Zuri"), kai = scene.other("Kai");
            finger.icon(App.CUBIT);
            scene.until("connected", feed.cubit::connected);
            String bad = scene.post(kai, 7, "Something that nobody should see"), fine = scene.post(alex, 5, "A quiet morning");
            scene.until("two", () -> feed.newest().size() == 2);
            for (CubitTest.Someone one : List.of(alex, milo, zuri)) {
                until(one, bad);
                assertTrue(feed.post(bad) != null);
                one.cubit.say(Bit.Kind.REPORT, bad, null, true, one == zuri ? "spam" : "rude");
            }
            scene.until("three reports hide it", () -> feed.reported(bad) == 3);
            assertEquals(List.of(fine), feed.newest().stream().map(Bit::id).toList());
            milo.cubit.say(Bit.Kind.REPORT, fine, null, true, "rude");
            scene.until("one doesn't", () -> feed.reported(fine) == 1);
            assertEquals(1, feed.newest().size());
            assertTrue(feed.cubit.decides());
            assertEquals(2, feed.judged().size());
            scene.wait(300);
            shots.take("something to look at");
            finger.click(Canvas.RIGHT - 20, Canvas.TOP + 5.6);
            scene.until("their pictures", () -> feed.shot(feed.post(bad), false).file != null && feed.shot(feed.post(fine), false).file != null);
            scene.wait(300);
            shots.take("reviews");
            shots.large("reviews");
            // The first one goes, the second one stays.
            finger.click(39, Canvas.LIST + 1 + 34);
            scene.wait(500);
            shots.take("sure");
            finger.click(39 + 13, 78 + 9);
            scene.until("removed", () -> feed.judged().size() == 1);
            feed.rule(fine, Bit.KEPT);
            assertTrue(feed.judged().isEmpty());
            scene.until("the others know", () -> alex.bits.values().stream().filter(bit -> bit.kind() == Bit.Kind.RULE).count() == 2);
            assertEquals(List.of(fine), feed.newest().stream().map(Bit::id).toList());

            // Blocked by this player only.
            feed.block(alex.account.id(), true);
            assertTrue(feed.newest().isEmpty());
            feed.block(alex.account.id(), false);
            assertEquals(1, feed.newest().size());
            // Banned for everybody.
            feed.rule(alex.account.id().toString(), Bit.BANNED);
            assertTrue(feed.newest().isEmpty() && feed.banned().contains(alex.account.id()));
            feed.rule(alex.account.id().toString(), Bit.KEPT);
            assertEquals(1, feed.newest().size());

            // The menu, and what can be reported.
            scene.phone.back();
            scene.wait(400);
            scene.page().more(feed.post(fine), Canvas.RIGHT - 4, 45);
            scene.wait(400);
            shots.take("three dots");
            shots.large("dots");
            scene.phone.back();
            scene.wait(300);
            scene.page().person(alex.account.id());
            scene.wait(600);
            shots.take("somebody's profile");
        }
    }

    /** A post in a message is a card that opens it. */
    @Test
    void links() {
        assertNull(Feed.linked("Cubit post by Alex"));
        assertNull(Feed.linked("look at Cubit post by Alex #" + "A".repeat(43)));
        String[] link = Feed.linked("Cubit post by Alex_1 #" + "_".repeat(42) + "8");
        assertNotNull(link);
        assertEquals("Alex_1", link[0]);
        assertEquals(64, link[1].length());
        assertTrue(link[1].matches("[0-9a-f]{64}"));
        assertEquals("1.2K", Feed.count(1290));
        assertEquals("999", Feed.count(999));
        assertEquals("12K", Feed.count(12_040));
        assertEquals("340K", Feed.count(340_000));
    }
}
