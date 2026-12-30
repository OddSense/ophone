package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.CubitTest;
import com.studiobing.ophone.far.TestAccount;
import net.minecraft.client.render.RenderTickCounter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** Players in photos of a made-up world, and the popups in Cubit that point at them. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class TagsTest {
    private static Path photo(Shots shots, Viewfinder finder, boolean selfie) throws Exception {
        Facts.Fact fact = Facts.here(selfie, finder.zoom());
        fact.home = "Rounds Server";
        fact.seen.addAll(finder.players(Photos.SHAPE));
        float crop = finder.crop();
        Path[] made = {null};
        finder.take(image -> shots.phone.photos.save(image, crop, 0, fact, file -> made[0] = file));
        shots.finger.until("saved", 20, () -> made[0] != null);
        return made[0];
    }

    private static List<String> names(Phone phone, Path photo) {
        return phone.photos.facts.of(photo).tags().stream().map(Bit.Tag::name).sorted().collect(Collectors.toList());
    }

    @Test
    void popups() throws Exception {
        try (CubitPageTest.Scene scene = new CubitPageTest.Scene("cubit-tags", new TestAccount("Robin"))) {
            Phone phone = scene.phone;
            Feed feed = scene.feed;
            Finger finger = scene.finger;
            Shots shots = scene.shots;
            Studio.put("renderTickCounter", RenderTickCounter.ONE);
            Stage stage = shots.stage;
            double x = 12, z = 14, yaw = Math.toRadians(200), ax = -Math.sin(yaw), az = Math.cos(yaw), rx = -az, rz = ax;
            stage.move(x, Stage.ground(12, 14) + 1, z, 200);
            stage.visit("Kai", x + ax * 4.2 + rx * -1.1, z + az * 4.2 + rz * -1.1, 30);
            stage.visit("Noor", x + ax * 5 + rx * 0.35, z + az * 5 + rz * 0.35, 10);
            stage.visit("Zuri", x + ax * 9 + rx * 2.4, z + az * 9 + rz * 2.4, 60);
            // Under the ground, on nobody's list, and hidden by the server.
            var under = stage.visit("Sunny", x + ax * 6, z + az * 6, 0);
            under.setPos(under.getX(), under.getY() - 5, under.getZ());
            var unseen = stage.visit("Makena", x + ax * 7 + rx * -1.5, z + az * 7 + rz * -1.5, 0);
            unseen.setInvisible(true);
            Lens back = new Lens(new Scenery());
            for (int i = 0; i < 300; i++) {
                back.film(stage.player, false, 972, 1296);
                Thread.sleep(32);
            }
            BufferedImage picture = Studio.read(back.picture()), group = new BufferedImage(972, 1296, BufferedImage.TYPE_INT_RGB);
            group.createGraphics().drawImage(picture, 0, 0, null);
            Studio.save(group, new File(System.getProperty("pictures"), "tags-group.png"));
            Facts.Fact fact = new Facts.Fact();
            fact.dimension = "minecraft:overworld";
            fact.home = "Rounds Server";
            fact.width = 972;
            fact.height = 1296;
            fact.seen.addAll(new Sight(back.eye, back.turned, back.through, 0.75F).players(1, Photos.SHAPE, false));
            assertEquals(List.of("Kai", "Noor", "Zuri"), fact.tags().stream().map(Bit.Tag::name).toList(), "the closest first, and nobody who can't be seen");
            Path together = phone.photos.folder().resolve(LocalDateTime.now().minusMinutes(3).format(Photos.NAME) + ".png");
            javax.imageio.ImageIO.write(group, "png", together.toFile());
            phone.photos.facts.put(together, fact);

            // A selfie with the phone in the hand is what its own camera sees, not what the player does.
            Viewfinder finder = new Viewfinder(phone);
            stage.visit("Efe", x - ax * 0.4 + rx * 0.75, z - az * 0.4 + rz * 0.75, 200);
            finger.set("where", Phone.Where.HAND);
            for (int i = 0; i < 200; i++) {
                finder.look(true, 0.04F);
                Thread.sleep(32);
            }
            Path selfie = photo(shots, finder, true);
            finger.set("where", Phone.Where.CLOSE);
            Studio.save(javax.imageio.ImageIO.read(selfie.toFile()), new File(System.getProperty("pictures"), "tags-selfie.png"));
            assertEquals(List.of("Efe", "OddSense_"), names(phone, selfie));
            assertEquals(0.75, (double) phone.photos.facts.of(selfie).width / phone.photos.facts.of(selfie).height, 0.01);
            phone.photos.refresh();
            finger.until("both are there", 20, () -> phone.photos.all().contains(selfie) && phone.photos.all().contains(together));

            // Somebody else posts the first one.
            phone.look().cubit = true;
            CubitTest.Someone alex = scene.other("Alex"), zuri = scene.other("Zuri");
            String post = scene.post(alex, together, "Whole team at the lake", fact.tags());
            String own = scene.post(zuri, selfie, "", phone.photos.facts.of(selfie).tags());
            finger.icon(App.CUBIT);
            scene.until("posts", () -> feed.newest().size() == 2);
            assertEquals("Kai", feed.person(feed.post(post).shot().tags().getFirst().player()).name(), "somebody who isn't in it yet");
            // When both come in at once, only the upper one loads its picture. The other one waits until somebody scrolls to it.
            scene.page().post(feed.post(post));
            scene.until("its picture", () -> feed.shot(feed.post(post), true).file != null);
            scene.wait(700);
            shots.take("a post");
            double middle = Canvas.LIST + 1 + 11.5 + 48;
            finger.click(39, middle - 40);
            finger.pause(330);
            shots.take("coming");
            scene.wait(500);
            shots.take("popups");
            shots.large("popups");
            // Twice is still a heart, and changes nothing about them.
            CubitPageTest.twice(scene, 39, middle - 40);
            assertTrue(feed.liked(post));
            scene.wait(1200);
            shots.take("a heart");
            List<NameTags.Place> places = NameTags.lay(feed.tags(feed.post(post)), name -> Letters.SEMIBOLD.width(name) * 0.42F + 3.8F, Canvas.X, Canvas.LIST + 1 + 11.5F, Canvas.WIDTH, 96);
            NameTags.Place kai = places.stream().filter(one -> one.tag().name().equals("Kai")).findFirst().orElseThrow();
            finger.click(kai.left() + kai.wide() / 2, kai.top() + 3.4);
            scene.wait(700);
            assertInstanceOf(ProfileView.class, scene.page().view());
            shots.take("Kai's profile");
            phone.back();
            scene.wait(600);
            shots.take("still there");
            finger.click(39, middle - 40);
            scene.wait(900);
            shots.take("away again");
            finger.click(Canvas.X + 6, middle + 48 - 6);
            scene.wait(600);
            shots.take("in this photo");
            shots.large("sheet");
            finger.click(Canvas.RIGHT - 14, Canvas.BOTTOM - 5 - 3 - 2.5 * CubitPage.ROW);
            scene.wait(300);
            assertTrue(feed.follows(fact.seen.getFirst().player()));
            shots.take("following");
            phone.back();
            scene.wait(400);
            feed.block(fact.seen.get(1).player(), true);
            assertEquals(2, feed.tags(feed.post(post)).size(), "nobody who's blocked");
            feed.block(fact.seen.get(1).player(), false);

            scene.page().post(feed.post(own));
            scene.until("its picture", () -> feed.shot(feed.post(own), true).file != null);
            scene.wait(600);
            finger.click(39, middle - 40);
            scene.wait(900);
            shots.take("a selfie");
            shots.large("selfie");

            // This player's own one, without somebody who doesn't want to be named.
            phone.look().dark = true;
            phone.look().automatic = false;
            Canvas.dress(true);
            phone.open(App.CUBIT, "new:" + together.getFileName());
            scene.wait(800);
            shots.take("new post");
            shots.large("compose");
            assertInstanceOf(ComposeView.class, scene.page().view());
            @SuppressWarnings("unchecked") List<Bit.Tag> left = (List<Bit.Tag>) LibraryTest.get(scene.page().view(), "tags");
            assertEquals(3, left.size());
            left.removeIf(one -> one.name().equals("Noor"));
            scene.wait(200);
            shots.take("without Noor");
            finger.click(Canvas.RIGHT - 9, Canvas.TOP + 5.6);
            scene.until("it's out", () -> feed.sending().isEmpty() && feed.newest().size() == 3);
            assertEquals(List.of("Kai", "Zuri"), feed.newest().getFirst().shot().tags().stream().map(Bit.Tag::name).toList());
            long end = System.nanoTime() + 20_000_000_000L;
            while (alex.post(feed.newest().getFirst().id()) == null && System.nanoTime() < end) Thread.sleep(20);
            assertEquals(2, alex.post(feed.newest().getFirst().id()).shot().tags().size());

            // A video has the names, but nowhere to point.
            Path video = phone.photos.all().stream().filter(Photos::video).findFirst().orElseThrow();
            String reel = scene.post(zuri, video, "Took me nine tries", fact.seen.stream().map(one -> one.at(-1, -1)).toList());
            scene.until("a video", () -> feed.post(reel) != null);
            phone.look().dark = false;
            Canvas.dress(false);
            scene.page().post(feed.post(reel));
            scene.until("it's here", () -> feed.shot(feed.post(reel), true).file != null);
            scene.wait(900);
            shots.take("a video");
            scene.tap(CubitPage.Tab.REELS);
            scene.wait(1200);
            shots.take("reels");
            shots.large("reels");
            scene.page().tags(feed.post(reel));
            scene.wait(600);
            shots.take("in this reel");

            // Where it was.
            phone.photo(together);
            scene.wait(900);
            shots.take("the server's name");
            shots.large("place");
            finder.close();
        }
    }
}
