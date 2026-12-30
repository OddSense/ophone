package com.studiobing.ophone;

import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.far.Side;
import com.studiobing.ophone.far.TestAccount;
import com.studiobing.ophone.far.TestRelay;
import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Messages as a player uses it, with other phones that are somewhere else, over a made-up relay on this computer. */
class MessagesTest {
    private static final long HOUR = 60 * 60 * 1000;

    /** A server where some have a phone, and that passes things on or doesn't. */
    static final class Server implements Everyone.Post, Handoff.Wire {
        final List<String> whispers = new java.util.ArrayList<>();
        final List<byte[]> passed = new java.util.ArrayList<>();
        boolean relays;

        @Override
        public boolean relays() {
            return relays;
        }

        @Override
        public void relay(String text) {
            whispers.add("*: " + text);
        }

        @Override
        public void whisper(String to, String text) {
            whispers.add(to + ": " + text);
        }

        @Override
        public java.util.Collection<String> online() {
            return Chats.others().stream().map(one -> one.getProfile().name()).toList();
        }

        @Override
        public boolean reaches(String player) {
            return relays;
        }

        @Override
        public void send(String player, byte[] what) {
            passed.add(what);
        }
    }

    /** This phone and what's around it. */
    static final class Scene implements AutoCloseable {
        final Shots shots;
        final Phone phone;
        final Finger finger;
        final Chats chats;
        final TestRelay relay = new TestRelay();
        final Server server = new Server();
        /** Never the name of the player in the test, so nothing about anybody real could ever be in a claim. */
        final TestAccount account = new TestAccount("Test");

        Scene(String name) throws Exception {
            shots = new Shots(name);
            phone = shots.phone;
            finger = shots.finger;
            chats = phone.chats;
            // Without this file it would use the real relays.
            Path ways = phone.settings.folder().resolve("messages/ways.json");
            Kept.write(ways, Far.Ways.of(List.of(relay.address()), List.of(relay.place())));
            String said = Files.readString(ways);
            assertTrue(said.contains(relay.address()) && !said.contains("wss:") && !said.contains("https:"), "only the made-up relay");
            chats.connect(account);
            TestWorld.putAny(Everyone.class, chats.everyone, "post", server);
            chats.hands(server);
        }

        void ticks() throws Exception {
            chats.tick(MinecraftClient.getInstance());
        }

        void until(String what, java.util.function.BooleanSupplier done) throws Exception {
            finger.until(what, 25, () -> {
                chats.tick(MinecraftClient.getInstance());
                return done.getAsBoolean();
            });
        }

        void on() {
            // Nobody's in the list of all players unless a test is about that.
            phone.look().anywhere = phone.look().invited = phone.look().toldListed = true;
            phone.look().listed = false;
            chats.meet();
        }

        Side friend(String name) {
            Side side = new Side(new TestAccount(name), relay);
            side.knows(account.id());
            chats.contacts.add(side.id(), name);
            return side;
        }

        MessagesPage page() {
            return (MessagesPage) phone.page();
        }

        @Override
        public void close() throws Exception {
            shots.close();
            chats.close();
            relay.close();
        }
    }

    static Path photo(Path folder, String name, int wide, int high) throws Exception {
        BufferedImage image = new BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(0xFFB36B), 0, high, new java.awt.Color(0x3B5BA9)));
        g.fillRect(0, 0, wide, high);
        g.setColor(new java.awt.Color(0xFFF3D6));
        g.fillOval(wide / 2 - high / 8, high / 5, high / 4, high / 4);
        g.setColor(new java.awt.Color(0x2E4636));
        g.fillPolygon(new int[]{0, wide / 3, wide * 2 / 3, wide, wide, 0}, new int[]{high * 3 / 4, high / 2, high * 4 / 5, high * 3 / 5, high, high}, 6);
        g.dispose();
        Path file = folder.resolve(name);
        javax.imageio.ImageIO.write(image, "jpg", file.toFile());
        return file;
    }

    /** From the question at the start to a conversation with a photo, reactions and an answer. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void anywhere() throws Exception {
        try (Scene scene = new Scene("anywhere"); Side milo = scene.friend("Milo")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            phone.open(App.MESSAGES);
            finger.pause(900);
            scene.shots.take("asks");
            assertFalse(phone.look().anywhere, "off until it's turned on");
            assertTrue(scene.relay.guests.size() <= 1 && !chats.far.connected(), "nothing goes out before, only Milo's is there");
            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 23);
            assertTrue(phone.look().anywhere);
            finger.pause(500);
            scene.shots.take("empty");

            finger.click(Canvas.RIGHT - 9, Canvas.END - 7);
            finger.pause(500);
            scene.shots.take("new message");
            finger.type("mil");
            scene.shots.take("found");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(400);
            Chats.Talk talk = chats.talk("Milo");
            finger.type("the ship is done, come and look at it when youre back");
            scene.shots.take("writes");
            finger.key(GLFW.GLFW_KEY_ENTER);
            scene.until("it's there", () -> milo.texts().contains("the ship is done, come and look at it when youre back"));
            Chats.Line first = talk.lines.getFirst();
            scene.until("both know", () -> first.state == Far.State.ARRIVED);
            assertEquals(Chats.Way.FAR, first.way);
            scene.shots.take("delivered");
            milo.far.read(scene.account.id(), List.of(first.id));
            scene.until("read", () -> first.state == Far.State.READ);
            milo.far.react(scene.account.id(), first.id, "heart");
            scene.until("loved", () -> first.taps != null && first.taps.get("Milo") == Chats.Tap.HEART);
            milo.far.text(scene.account.id(), "no way", null);
            scene.until("the answer", () -> talk.lines.size() == 2);
            milo.far.text(scene.account.id(), "is that the one from the drowned monument? wait for me at the harbor", first.id);
            scene.until("the answer", () -> talk.lines.size() == 3);
            assertEquals(first.id, talk.lines.getLast().about);
            finger.pause(400);
            scene.shots.take("answers");

            // A photo from there.
            Path file = photo(scene.shots.folder, "far.jpg", 1200, 900);
            milo.far.parcel(scene.account.id(), file, Letter.Parcel.Sort.PHOTO, 1200, 900, 0, Files.readAllBytes(photo(scene.shots.folder, "look.jpg", 120, 90)));
            scene.until("the photo", () -> talk.lines.size() == 4 && talk.lines.getLast().shot.file != null);
            finger.pause(400);
            scene.shots.take("photo");
            Chats.Line shot = talk.lines.getLast();
            assertTrue(Files.isRegularFile(chats.media.file(shot.shot.file)));

            // And one from here, chosen from the ones on the phone.
            finger.click(Canvas.X + 8, Canvas.END - 7);
            finger.pause(400);
            scene.shots.take("more");
            finger.click(Canvas.X + 18, Canvas.END - 34);
            finger.pause(700);
            scene.shots.take("photos");
            finger.click(Canvas.X + 12, 90);
            finger.click(Canvas.X + 36, 90);
            finger.pause(200);
            scene.shots.take("chosen");
            finger.click(Canvas.RIGHT - 8.5, Canvas.BOTTOM - 98 + 7.5);
            finger.pause(500);
            finger.type("look");
            scene.shots.take("with photos");
            finger.key(GLFW.GLFW_KEY_ENTER);
            scene.until("photos arrive", () -> milo.letters.stream().filter(one -> one.kind() == Letter.Kind.PARCEL).count() == 2);
            scene.until("both are there", () -> talk.lines.stream().filter(one -> one.mine && one.shot != null).allMatch(one -> one.state == Far.State.ARRIVED));
            scene.until("and the words after them", () -> milo.texts().contains("look") && talk.lines.getLast().text.equals("look"));
            scene.shots.take("sent photos");
            scene.shots.large("conversation");
            Letter came = milo.letters.stream().filter(one -> one.kind() == Letter.Kind.PARCEL).findFirst().orElseThrow();
            Path to = scene.shots.folder.resolve("came.jpg");
            boolean[] fine = {false};
            milo.far.fetch(came, to, yes -> fine[0] = yes);
            scene.until("it can be opened", () -> fine[0]);
            assertTrue(Files.size(to) < 260_000 && Prints.read(Files.readAllBytes(to), 2000).getHeight() == came.parcel().high());
        }
    }

    /** Where somebody is: a card with a map, and a button that makes a waypoint out of it. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void places() throws Exception {
        assertEquals(new Pin(12, 64, -33, Pin.OVERWORLD), Pin.read("X 12, Y 64, Z -33"));
        for (String world : List.of(Pin.OVERWORLD, Pin.NETHER, Pin.END, "some_mod:deep/dark")) {
            Pin pin = new Pin(-120, 11, 30_000_000, world);
            assertEquals(pin, Pin.read(pin.text()));
        }
        for (String not : List.of("X 12, Y 64", "I'm at X 12, Y 64, Z -33", "X 12, Y 64, Z -33 come here", "X 999999999999, Y 1, Z 1", "")) assertNull(Pin.read(not), not);
        // One from the map has a name, and maybe no height.
        for (Pin pin : List.of(new Pin(1, 2, 3, Pin.NETHER, "Dropped Pin"), new Pin(-7, null, 9, Pin.OVERWORLD, "Noor's Farm"), new Pin(-7, null, 9, "some_mod:deep"))) assertEquals(pin, Pin.read(pin.text()), pin.text());
        assertEquals("Dropped Pin: X 1, Y 2, Z 3 in the Nether", new Pin(1, 2, 3, Pin.NETHER, "Dropped Pin").text());
        assertEquals("Base 2: X 1, Z 3", new Pin(1, null, 3, Pin.OVERWORLD, ": Base: 2").text().replace("  ", " "));
        assertEquals("X 1, Z 3", new Pin(1, null, 3, Pin.OVERWORLD, " : ").text());

        try (Scene scene = new Scene("location"); Side milo = scene.friend("Milo")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            scene.on();
            Chats.Talk talk = chats.talk("Milo");
            phone.talk("Milo");
            finger.pause(1500);
            // From here, with more words.
            finger.click(Canvas.X + 8, Canvas.END - 7);
            finger.pause(400);
            scene.shots.take("more");
            finger.click(Canvas.X + 18, Canvas.END - 23);
            finger.pause(500);
            Pin here = Pin.here();
            finger.type("the base is here");
            scene.shots.take("writes");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(300);
            scene.until("both are there", () -> milo.letters.size() == 2);
            Letter came = milo.letters.stream().filter(one -> one.view() != null).findFirst().orElseThrow();
            assertEquals(here, Pin.read(came.text()));
            assertTrue(came.view().length > 2000 && came.view().length <= 8000, came.view().length + " bytes");
            Files.write(scene.shots.folder.resolve("map.jpg"), came.view());
            // Smaller where there's more to see on it, or it would take too long.
            assertTrue(Prints.read(came.view(), 2000).getWidth() >= 300);
            assertTrue(milo.texts().contains("the base is here"));
            scene.shots.take("sent");
            assertEquals("Location", Chats.words(talk.lines.getFirst()));

            // From somebody who's somewhere this phone has never been, once with their map and once without.
            Pin there = new Pin(-4210, 71, 880, Pin.OVERWORLD);
            milo.far.text(scene.account.id(), there.text(), null, came.view());
            scene.until("theirs", () -> talk.lines.size() == 3);
            assertNotNull(talk.lines.getLast().map());
            finger.pause(500);
            scene.shots.take("theirs");
            scene.shots.large("location");
            milo.far.text(scene.account.id(), new Pin(301, 40, -99, Pin.NETHER).text(), null);
            scene.until("another one", () -> talk.lines.size() == 4);
            finger.pause(500);
            scene.shots.take("no map");

            // The button asks for a name.
            int before = phone.places.all().size();
            finger.click(Canvas.X + 28, Canvas.END - 17);
            finger.pause(600);
            scene.shots.take("asks");
            scene.shots.large("waypoint");
            assertTrue(phone.page().typing());
            finger.type("Milo's Fortress");
            scene.shots.take("named");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(500);
            assertEquals(before + 1, phone.places.all().size());
            assertEquals(new Places.Place("Milo's Fortress", Pin.NETHER, 301, -99, 40), phone.places.all().getLast());
            scene.shots.take("saved");
            assertEquals(4, talk.lines.size());

            // Now it leads to the map.
            finger.click(Canvas.X + 28, Canvas.END - 17);
            finger.pause(700);
            assertEquals(App.MAPS, finger.app());
            scene.shots.take("on the map");
            phone.look().dark = true;
            phone.place(here.place("Base"));
            finger.pause(700);
            scene.shots.take("here");
            phone.talk("Milo");
            finger.pause(600);
            scene.shots.take("dark");
        }
    }

    /** A pin from the map, for somebody from the last conversations and for somebody who's chosen in Messages. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void placesFromMaps() throws Exception {
        try (Scene scene = new Scene("share-place"); Side milo = scene.friend("Milo"); Side juno = scene.friend("Juno")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            scene.on();
            milo.far.text(scene.account.id(), "where's the village", null);
            Chats.Talk talk = chats.talk("Milo");
            scene.until("there's a conversation", () -> talk.lines.size() == 1);
            phone.notices.hide();
            phone.open(App.MAPS);
            finger.pause(900);
            // Drops one, and there's a button for it on its card.
            finger.click(Canvas.X + 22, Canvas.Y + 62);
            finger.pause(500);
            scene.shots.take("dropped");
            scene.shots.large("card");
            float share = Canvas.RIGHT - 18.5F, card = Canvas.BOTTOM - 43 + 8.5F;
            finger.click(share, card);
            finger.pause(600);
            scene.shots.take("sheet");
            scene.shots.large("sheet");
            // Away again without anything, by a press on the map.
            finger.click(Canvas.MIDDLE, Canvas.Y + 45);
            finger.pause(400);
            assertEquals(App.MAPS, finger.app());
            scene.shots.take("closed");
            finger.click(share, card);
            finger.pause(500);
            // To the last one there was a conversation with.
            finger.click(Canvas.X + 3 + (Canvas.WIDTH - 6) / 8F, Canvas.BOTTOM - 90 + 28);
            finger.pause(900);
            assertEquals(App.MESSAGES, finger.app());
            assertTrue(milo.letters.isEmpty(), "nothing goes out before it's sent");
            scene.shots.take("waits");
            finger.type("dig here");
            finger.key(GLFW.GLFW_KEY_ENTER);
            scene.until("both are there", () -> milo.letters.size() == 2);
            Letter came = milo.letters.stream().filter(one -> one.view() != null).findFirst().orElseThrow();
            Pin pin = Pin.read(came.text());
            assertNotNull(pin);
            assertEquals("Dropped Pin", pin.name());
            assertTrue(came.text().startsWith("Dropped Pin: X "), came.text());
            // It's on a house, so that's its roof.
            assertEquals(phone.atlas.top(pin.x(), pin.z()) + 1, pin.y());
            assertTrue(pin.y() > Stage.ground(pin.x(), pin.z()) + 3, pin.text());
            assertEquals("Dropped Pin", Chats.words(talk.lines.get(1)));
            finger.pause(400);
            scene.shots.take("sent");
            scene.shots.large("sent");

            // One with a name from them, which the map and a waypoint keep.
            milo.far.text(scene.account.id(), new Pin(pin.x() + 9, 70, pin.z() - 4, pin.world(), "Milo's Farm").text(), null, came.view());
            scene.until("theirs", () -> talk.lines.size() == 4);
            finger.pause(500);
            scene.shots.take("theirs");
            finger.click(Canvas.X + 28, Canvas.END - 17);
            finger.pause(600);
            scene.shots.take("asks");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(500);
            assertEquals("Milo's Farm", phone.places.all().getLast().name());

            // A saved one to somebody else, who's chosen in Messages.
            phone.look().dark = true;
            phone.place(phone.places.all().getLast());
            finger.pause(900);
            scene.shots.take("saved");
            finger.click(share, card);
            finger.pause(600);
            scene.shots.take("dark");
            finger.click(Canvas.X + 3 + (Canvas.WIDTH - 6) / 8F, Canvas.BOTTOM - 90 + 21 + 22 + 8);
            finger.pause(900);
            assertEquals(App.MESSAGES, finger.app());
            scene.shots.take("to whom");
            finger.type("Juno");
            finger.pause(300);
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(700);
            scene.shots.take("for Juno");
            finger.key(GLFW.GLFW_KEY_ENTER);
            scene.until("Juno has it", () -> !juno.letters.isEmpty());
            assertEquals("Milo's Farm", Pin.read(juno.texts().getFirst()).name());
            finger.pause(400);
            scene.shots.take("Juno");
        }
    }

    /** On the same server, the words go as a private message and the picture of the map over the server's own way. */
    @Test
    void placesHere() throws Exception {
        try (Scene scene = new Scene("location-here")) {
            Chats chats = scene.chats;
            Chats.Talk talk = chats.talk("Kai");
            Pin there = new Pin(5, 70, 9, Pin.OVERWORLD);
            byte[] map = {1, 2, 3};
            Handoff[] theirs = {null};
            byte[] sent;
            chats.show("Kai", there.text(), map);
            assertTrue(scene.server.passed.isEmpty(), "there's no way for it");
            scene.server.relays = true;
            chats.show("Kai", there.text(), map);
            sent = scene.server.passed.getLast();
            // First the words, and then the picture, and the other way around.
            chats.add(talk, new Chats.Line(false, "Kai", there.text(), System.currentTimeMillis()));
            chats.handoff.hear("Kai", sent);
            assertEquals(3, talk.lines.getLast().map().length);
            chats.handoff.hear("Kai", sent);
            chats.add(talk, new Chats.Line(false, "Kai", there.text(), System.currentTimeMillis()));
            assertEquals(3, talk.lines.getLast().map().length);
            chats.add(talk, new Chats.Line(false, "Kai", there.text(), System.currentTimeMillis()));
            assertNull(talk.lines.getLast().map(), "only once");
        }
    }

    /** Somebody who isn't a contact. */
    @Test
    void unknown() throws Exception {
        try (Scene scene = new Scene("unknown"); Side ava = new Side(new TestAccount("Ava"), scene.relay)) {
            ava.knows(scene.account.id());
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            scene.on();
            ava.far.text(scene.account.id(), "hey, do you still sell those maps?", null);
            Path file = photo(scene.shots.folder, "map.jpg", 800, 800);
            ava.far.parcel(scene.account.id(), file, Letter.Parcel.Sort.PHOTO, 800, 800, 0, Files.readAllBytes(photo(scene.shots.folder, "look.jpg", 90, 90)));
            scene.until("both are there", () -> scene.relay.events.size() >= 2);
            scene.until("it's there", () -> chats.strangers().size() == 1 && chats.strangers().getFirst().lines.size() == 2);
            assertEquals(2, chats.unread());
            assertEquals(2, phone.notices.all().size(), "it says so, like for anybody else");
            assertTrue(chats.all().stream().anyMatch(talk -> talk.stranger()));
            phone.look().unknownMessages = false;
            assertEquals(0, chats.unread(), "doesn't count anymore");
            assertTrue(chats.all().stream().noneMatch(talk -> talk.stranger()));
            phone.notices.clear();
            ava.far.text(scene.account.id(), "the old ones", null);
            scene.until("one more", () -> chats.strangers().getFirst().lines.size() == 3);
            assertTrue(phone.notices.all().isEmpty(), "and doesn't say anything");
            phone.open(App.MESSAGES);
            finger.pause(500);
            scene.shots.take("a dot");
            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6);
            finger.pause(400);
            scene.shots.take("filters");
            finger.click(Canvas.RIGHT - 20, Canvas.TOP + 40);
            finger.pause(300);
            scene.shots.take("unknown senders");
            finger.click(Canvas.MIDDLE, Canvas.LARGE + 9);
            finger.pause(500);
            scene.shots.take("hidden");
            Chats.Line sent = chats.strangers().getFirst().lines.stream().filter(line -> line.shot != null).findFirst().orElseThrow();
            assertNull(sent.shot.file, "nothing's fetched by itself");
            // Without making a contact of her.
            finger.click(Canvas.MIDDLE, Canvas.END - 7);
            finger.type("sure, come by");
            finger.pause(200);
            scene.shots.take("writing back");
            finger.key(GLFW.GLFW_KEY_ENTER);
            assertTrue(chats.strangers().isEmpty());
            Chats.Talk talk = chats.talk("Ava");
            assertNull(chats.contacts.of("Ava"), "nobody's added by themselves");
            scene.until("she gets it", () -> ava.texts().contains("sure, come by"));
            scene.until("the photo comes", () -> sent.shot.file != null);
            scene.shots.take("answered");
            finger.click(Canvas.MIDDLE, 4);
            phone.home();
            ava.far.text(scene.account.id(), "see you at eight", null);
            scene.until("she may answer", () -> talk.lines.getLast().text.equals("see you at eight"));
            assertEquals(1, phone.notices.all().size(), "and that's no message from anybody unknown");
            assertEquals(1, chats.unread());
            phone.talk("Ava");
            finger.pause(400);
            chats.block(talk);
            assertFalse(chats.all().contains(talk));
            ava.far.text(scene.account.id(), "hello?", null);
            for (int i = 0; i < 40; i++) {
                scene.ticks();
                finger.pause(20);
            }
            assertTrue(chats.strangers().isEmpty() && chats.all().size() == 1);
        }
    }

    /** Everybody with a phone, wherever they are. */
    @Test
    void players() throws Exception {
        String[] names = {"BlockBuilder99", "Ari", "Creeper_Carl", "DiamondDana", "Fern", "GoldenGus", "Hazel_", "Ivo", "Luma", "Mushroom_Max", "Otis", "PixelPia", "RedstoneRita", "Soren", "Tilda", "Vex_Vera", "WarpedWill", "Yuna"};
        try (Scene scene = new Scene("players"); Side ava = new Side(new TestAccount("Ava"), scene.relay)) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            List<Side> all = new java.util.ArrayList<>();
            for (String name : names) all.add(new Side(new TestAccount(name), scene.relay));
            all.add(ava);
            all.forEach(side -> side.far.listed(true));
            finger.until("they're all in the list", 25, () -> all.stream().allMatch(side -> scene.relay.events.toString().contains(side.id().toString())));

            // Somebody who had said yes to messages from anywhere before there was a list.
            phone.look().anywhere = phone.look().invited = true;
            chats.meet();
            scene.until("it's connected", () -> chats.far.connected());
            phone.open(App.MESSAGES);
            finger.pause(900);
            scene.shots.take("asks about the list");
            assertFalse(scene.relay.events.toString().contains(scene.account.id().toString()), "not in it before that's answered");
            finger.click(Canvas.MIDDLE, Canvas.BOTTOM - 23);
            assertTrue(phone.look().toldListed && phone.look().listed);
            scene.until("in it now", () -> scene.relay.events.toString().contains(scene.account.id().toString()));
            // Somebody on the same server who only looks like they had a phone. Nobody's in the list because of that.
            chats.everyone.knows("Kai", true);
            assertTrue(chats.everyone.phones().contains("Kai"));
            scene.until("all of them", () -> phone.roster.all().size() == all.size());
            finger.pause(700);
            assertEquals(all.size(), phone.roster.all().size());
            assertTrue(phone.roster.all().stream().noneMatch(one -> one.name.equals("Kai")), "being on the same server isn't enough");
            finger.pause(500);
            scene.shots.take("the way there");
            finger.click(Canvas.MIDDLE, Canvas.LARGE + ROW / 2);
            finger.pause(600);
            scene.shots.take("everybody");
            phone.page().wheel(new org.joml.Vector2f(Canvas.MIDDLE, 90), 6);
            finger.pause(300);
            scene.shots.take("farther down");
            phone.page().wheel(new org.joml.Vector2f(Canvas.MIDDLE, 90), -20);
            finger.click(Canvas.MIDDLE, Canvas.END - 7);
            finger.type("ava");
            finger.pause(300);
            scene.shots.take("looked for");
            finger.click(Canvas.MIDDLE, Canvas.LIST + 7);
            finger.pause(600);
            scene.shots.take("her card");
            assertNull(chats.contacts.of("Ava"));

            // The first of the three buttons on it.
            finger.click(Canvas.X + 14, 72);
            finger.pause(600);
            finger.type("hey, found you in the list");
            finger.key(GLFW.GLFW_KEY_ENTER);
            scene.until("she gets it", () -> ava.texts().contains("hey, found you in the list"));
            finger.pause(400);
            scene.shots.take("written to");
            assertNull(chats.contacts.of("Ava"), "that doesn't make a contact of her");
            assertEquals(ava.id(), chats.talk("Ava").uuid);
            assertFalse(chats.taken(ava.id(), "Ava"));
            assertTrue(chats.taken(UUID.randomUUID(), "Ava"), "somebody else who says they're Ava isn't shown before Mojang says so");
            ava.far.text(scene.account.id(), "oh hi", null);
            scene.until("she answers", () -> chats.talk("Ava").lines.getLast().text.equals("oh hi"));
            assertTrue(chats.strangers().isEmpty());
            finger.rightClick();
            finger.pause(600);
            scene.shots.take("back at her card");
            finger.rightClick();
            finger.pause(600);
            finger.rightClick();
            finger.pause(300);
            finger.rightClick();
            finger.pause(600);
            scene.shots.take("back at the list");

            // Two who aren't contacts write by themselves.
            phone.home();
            all.get(0).far.text(scene.account.id(), "wanna trade?", null);
            scene.until("a notification", () -> phone.notices.banner() != null);
            assertEquals("BlockBuilder99", phone.notices.banner().title());
            finger.pause(400);
            scene.shots.take("somebody unknown");
            phone.look().unknownMessages = false;
            all.get(1).far.text(scene.account.id(), "psst", null);
            scene.until("without one", () -> chats.strangers().size() == 2);
            assertEquals("BlockBuilder99", phone.notices.all().getFirst().title());

            phone.look().unknownMessages = true;
            scene.until("the notification goes away", () -> phone.notices.banner() == null);
            phone.open(App.SETTINGS, "messages");
            finger.pause(600);
            scene.shots.take("settings for messages");
            var type = Class.forName("com.studiobing.ophone.SettingsPage$Part");
            @SuppressWarnings({"unchecked", "rawtypes"}) Object which = Enum.valueOf((Class) type, "NOTICES");
            var jump = SettingsPage.class.getDeclaredMethod("jump", type);
            jump.setAccessible(true);
            jump.invoke(phone.page(), which);
            finger.pause(600);
            phone.page().wheel(new org.joml.Vector2f(Canvas.MIDDLE, 90), 40);
            finger.pause(300);
            scene.shots.take("settings for notifications");

            // Out of the list again.
            phone.look().listed = false;
            scene.until("gone", () -> !scene.relay.events.toString().contains(scene.account.id().toString()));
            for (Side side : all) if (side != ava) side.close();
        }
    }

    /** What the way to all players takes up above the conversations. */
    private static final int ROW = 14;

    /** A lot of conversations, and everything that can be done with them. */
    @Test
    void list() throws Exception {
        try (Scene scene = new Scene("messages")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            scene.on();
            long now = System.currentTimeMillis();
            String[][] said = {{"Kai", "ok meet you at the portal in five, bring blaze rods and the good pickaxe please", "n"}, {"Noor", "can I borrow your trident", "u"}, {"Zuri", "Liked: the bridge", "n"}, {"Sunny", "gg", "m"}, {"Makena", "that creeper owes me a barn", "n"}, {"Efe", "did you see the new snapshot? copper everything", "u"}, {"Milo", "the ship is done", "n"}};
            for (int i = 0; i < said.length; i++) {
                Chats.Talk talk = chats.talk(said[i][0]);
                Chats.Line line = new Chats.Line(i % 3 == 2, said[i][0], said[i][1], now - i * i * 5 * HOUR - 60_000);
                line.way = Chats.Way.PHONE;
                talk.lines.add(line);
                if (said[i][2].equals("u")) talk.unread = 1;
                talk.muted = said[i][2].equals("m");
            }
            Chats.Line all = new Chats.Line(false, "Kai", "who's up for the dragon?", now - 120_000);
            chats.talk(Chats.EVERYONE).lines.add(all);
            chats.contacts.add(UUID.nameUUIDFromBytes("Milo".getBytes()), "Milo");
            phone.open(App.MESSAGES);
            finger.pause(500);
            scene.shots.take("list");
            finger.drag(Canvas.MIDDLE + 20, Canvas.LARGE + ROW + 30, Canvas.MIDDLE - 12, Canvas.LARGE + ROW + 30, 0);
            finger.pause(300);
            scene.shots.take("swiped left");
            finger.click(Canvas.RIGHT - 20, Canvas.LARGE + ROW + 30);
            assertTrue(chats.talk("Kai").muted);
            finger.drag(Canvas.MIDDLE - 20, Canvas.LARGE + ROW + 30, Canvas.MIDDLE + 12, Canvas.LARGE + ROW + 30, 0);
            finger.pause(300);
            scene.shots.take("swiped right");
            finger.click(Canvas.X + 20, Canvas.LARGE + ROW + 30);
            assertTrue(chats.talk("Kai").pinned);
            chats.pin(chats.talk("Noor"));
            finger.pause(200);
            scene.shots.take("pinned");
            scene.shots.large("list");
            finger.pull(Canvas.MIDDLE + 20, Canvas.LARGE + ROW + 80, Canvas.MIDDLE + 20, Canvas.LARGE + ROW + 80);
            finger.pause(600);
            finger.release(Canvas.MIDDLE + 20, Canvas.LARGE + ROW + 80);
            finger.pause(200);
            scene.shots.take("held");
            finger.rightClick();
            finger.click(Canvas.MIDDLE - 10, Canvas.END - 7);
            finger.type("the");
            finger.pause(200);
            scene.shots.take("search");
            finger.click(Canvas.MIDDLE, Canvas.LARGE + 9);
            finger.pause(400);
            scene.shots.take("search opened");
            phone.look().dark = !phone.look().dark;
            finger.rightClick();
            finger.pause(500);
            scene.shots.take("other look");
        }
    }

    /** With players on the same server: some without a phone, and photos that the server passes on in pieces. */
    @Test
    void here() throws Exception {
        try (Scene scene = new Scene("here")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            long now = System.currentTimeMillis();
            phone.look().invited = true;
            Chats.Talk kai = chats.talk("Kai");
            Object[][] said = {{false, "are you on tonight?", 26 * HOUR, Chats.Way.TEXT}, {true, "yes", 26 * HOUR - 60_000, Chats.Way.TEXT}, {true, "bringing the elytra too", 26 * HOUR - 90_000, Chats.Way.TEXT},
                {false, "nice", HOUR / 2, Chats.Way.PHONE}, {false, "I got one of those phones now", HOUR / 2 - 5000, Chats.Way.PHONE}, {true, "finally", HOUR / 3, Chats.Way.PHONE}};
            for (Object[] one : said) {
                Chats.Line line = new Chats.Line((boolean) one[0], (boolean) one[0] ? "OddSense_" : "Kai", (String) one[1], now - (long) one[2]);
                line.way = (Chats.Way) one[3];
                line.sure = true;
                kai.lines.add(line);
            }
            phone.talk("Kai");
            finger.pause(500);
            scene.shots.take("green and blue");
            assertEquals(Chats.Way.TEXT, chats.way(kai));
            chats.everyone.knows("Kai", true);
            assertEquals(Chats.Way.PHONE, chats.way(kai));
            kai.types = System.currentTimeMillis();
            finger.pull(60, 100, 40, 100);
            scene.shots.take("times and typing");
            finger.release(40, 100);

            // Held for what can be done with it.
            Chats.Line far = kai.lines.get(5);
            far.way = Chats.Way.FAR;
            far.id = Letter.newId();
            finger.pause(200);
            scene.shots.large("talk");
            float y = 0;
            for (float at = 114; at < 140 && y == 0; at += 2) {
                finger.pull(60, at, 60, at);
                finger.pause(480);
                finger.release(60, at);
                finger.pause(250);
                if (text(phone, "popup")) y = at;
            }
            assertTrue(y > 0, "a menu for the last one");
            scene.shots.take("held");
            scene.shots.large("held");
            phone.look().dark = !phone.look().dark;
            scene.shots.take("held light");
            scene.shots.large("held-light");
            phone.look().dark = !phone.look().dark;
            finger.rightClick();
            finger.pause(300);
            far.taps = new java.util.LinkedHashMap<>(java.util.Map.of("", Chats.Tap.HAHA));
            kai.lines.get(4).taps = new java.util.LinkedHashMap<>(java.util.Map.of("Kai", Chats.Tap.UP));
            kai.version++;
            scene.shots.take("taps");

            // The server has the mod, so photos go from phone to phone in pieces.
            scene.server.relays = true;
            chats.everyone.told(List.of("Kai", "Noor"));
            List<byte[]> got = new java.util.ArrayList<>();
            boolean[] typed = {false};
            Handoff[] there = {null};
            there[0] = new Handoff(new Handoff.Wire() {
                @Override
                public boolean reaches(String player) {
                    return true;
                }

                @Override
                public void send(String player, byte[] what) {
                    chats.handoff.hear("Kai", what);
                }
            }, new Handoff.Ear() {
                @Override
                public void types(String player) {
                    typed[0] = true;
                }

                @Override
                public void got(String player, String id, Media.Shot shot, byte[] what) {
                    got.add(what);
                }

                @Override
                public void over(String player, String id, boolean fine) {
                }
            });
            Path file = photo(scene.shots.folder, "here.jpg", 900, 1200);
            assertTrue(chats.shows(kai));
            chats.send(kai, file);
            int[] at = {0};
            boolean[] half = {false};
            scene.until("it's there", () -> {
                while (at[0] < scene.server.passed.size()) there[0].hear("Test", scene.server.passed.get(at[0]++));
                there[0].tick();
                float part = kai.lines.getLast().shot == null ? -1 : chats.part(kai.lines.getLast());
                half[0] |= part > 0.05F && part < 0.95F;
                return !got.isEmpty() && kai.lines.getLast().state == Far.State.ARRIVED;
            });
            assertTrue(half[0], "it says how far it is");
            assertTrue(scene.server.passed.stream().allMatch(piece -> piece.length <= Relay.Pass.LARGEST));
            assertEquals(1200, Prints.read(got.getFirst(), 4000).getHeight());
            // Writing to Kai has made him a contact.
            if (phone.contacts.of("Kai") != null) phone.contacts.remove(phone.contacts.of("Kai"));
            there[0].send("Test", Letter.newId(), got.getFirst(), kai.lines.getLast().shot, new byte[0]);
            scene.until("one comes back", () -> {
                there[0].tick();
                return !kai.lines.getLast().mine && kai.lines.getLast().shot != null;
            });
            assertTrue(kai.lines.getLast().shot.hidden, "not a contact");

            // Without anything that could take it.
            scene.server.relays = false;
            chats.everyone.told(List.of());
            assertFalse(chats.shows(kai));
            chats.talk("Milo").lines.add(new Chats.Line(false, "Milo", "back later", now - HOUR));
            Chats.Talk milo = chats.talk("Milo");
            chats.send(milo, "are you there?", null);
            chats.send(milo, file);
            scene.until("both are in there", () -> milo.lines.size() == 3);
            assertTrue(milo.lines.get(1).failed() && milo.lines.getLast().failed());
            phone.talk("Milo");
            finger.pause(500);
            scene.shots.take("not delivered");
            finger.click(60, 60);
            finger.pause(300);
            scene.shots.take("try again");
            scene.shots.large("failed");
        }
    }

    /** A video goes from one phone to another one over the server, comes back, and gets played from the conversation. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void films() throws Exception {
        try (Scene scene = new Scene("films")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            phone.look().invited = true;
            phone.music.speaker = new MusicTest.Quiet();
            scene.server.relays = true;
            chats.everyone.told(List.of("Kai"));
            Chats.Talk kai = chats.talk("Kai");
            List<byte[]> got = new java.util.ArrayList<>();
            List<Media.Shot> shots = new java.util.ArrayList<>();
            Handoff there = new Handoff(new Handoff.Wire() {
                @Override
                public boolean reaches(String player) {
                    return true;
                }

                @Override
                public void send(String player, byte[] what) {
                    chats.handoff.hear("Kai", what);
                }
            }, new Handoff.Ear() {
                @Override
                public void types(String player) {
                }

                @Override
                public void got(String player, String id, Media.Shot shot, byte[] what) {
                    got.add(what);
                    shots.add(shot);
                }

                @Override
                public void over(String player, String id, boolean fine) {
                }
            });
            Path film = LibraryTest.film(scene.shots.folder.resolve("dragon.mov"), 4, 3);
            chats.send(kai, film);
            int[] at = {0};
            scene.until("it's there", () -> {
                while (at[0] < scene.server.passed.size()) there.hear("Test", scene.server.passed.get(at[0]++));
                there.tick();
                return !got.isEmpty() && kai.lines.getLast().state == Far.State.ARRIVED;
            });
            assertTrue(shots.getFirst().video);
            System.out.println("LIVE a video of " + Files.size(film) / 1000 + " kB is sent as " + got.getFirst().length / 1000 + " kB");
            there.send("Test", Letter.newId(), got.getFirst(), shots.getFirst(), new byte[0]);
            scene.until("one comes back", () -> {
                there.tick();
                return kai.lines.size() == 2 && kai.lines.getLast().shot != null && kai.lines.getLast().shot.file != null && Files.isRegularFile(chats.media.file(kai.lines.getLast().shot.file));
            });
            Media.Shot back = kai.lines.getLast().shot;
            assertTrue(back.video && !back.hidden);
            try (Reel reel = Reel.open(chats.media.file(back.file))) {
                assertEquals(4, reel.seconds(), 0.2);
                assertTrue(reel.samples > 0, "with its sound");
            }
            phone.talk("Kai");
            finger.pause(900);
            scene.shots.take("in the conversation");
            finger.click(25, 115);
            finger.pause(500);
            scene.shots.take("open");
            finger.click(Canvas.MIDDLE, 74);
            finger.pause(900);
            assertEquals(App.PHOTOS, finger.app());
            scene.shots.take("plays");
            phone.back();
            finger.pause(1200);
            assertEquals(App.MESSAGES, finger.app());
            scene.shots.take("back");
        }
    }

    /** Whether something's open over the conversation. */
    private static boolean text(Phone phone, String field) throws Exception {
        var talk = MessagesPage.class.getDeclaredField("talk");
        talk.setAccessible(true);
        var held = TalkView.class.getDeclaredField(field);
        held.setAccessible(true);
        return ((Popup) held.get(talk.get(phone.page()))).isOpen();
    }

    /** Everyone, a photo as large as the glass, and a long message, in both looks. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void large() throws Exception {
        try (Scene scene = new Scene("large")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            long now = System.currentTimeMillis();
            phone.look().invited = true;
            phone.photos.refresh();
            Chats.Talk all = chats.talk(Chats.EVERYONE);
            String[][] said = {{"Kai", "who's up for the dragon?"}, {"Kai", "we have like nine beds"}, {"Noor", "me"}, {"", "give me ten minutes"}, {"Efe", "I'm still at the mesa, somebody bring me arrows"}, {"", "on it"}};
            for (int i = 0; i < said.length; i++) all.lines.add(new Chats.Line(said[i][0].isEmpty(), said[i][0], said[i][1], now - (9 - i) * 60_000));
            phone.talk(Chats.EVERYONE);
            finger.pause(500);
            scene.shots.take("everyone");
            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 6);
            finger.pause(400);
            scene.shots.take("who");
            finger.rightClick();
            finger.pause(400);
            finger.type("this is a much longer message that goes on over more rows than there is room for in the field so the first ones are gone while the last ones can be seen and everything still works like it should");
            scene.shots.take("long");
            finger.key(GLFW.GLFW_KEY_ENTER);
            finger.pause(400);

            Path one = photo(scene.shots.folder, "wide.jpg", 1600, 900), two = photo(scene.shots.folder, "high.jpg", 700, 1200);
            Chats.Talk kai = chats.talk("Kai");
            for (Path file : List.of(one, two)) chats.media.prepare(file, ready -> {
                Chats.Line line = new Chats.Line(file == two, "Kai", "", System.currentTimeMillis());
                line.shot = ready.shot();
                kai.lines.add(line);
                kai.version++;
            });
            scene.until("both", () -> kai.lines.size() == 2);
            phone.talk("Kai");
            finger.pause(600);
            scene.shots.take("two photos");
            finger.click(20, 60);
            finger.pause(500);
            scene.shots.take("large");
            scene.shots.large("photo");
            finger.drag(60, 80, 20, 80, 0);
            finger.pause(400);
            scene.shots.take("next");
            finger.drag(40, 60, 40, 110, 0);
            finger.pause(300);
            scene.shots.take("closed again");
            phone.look().dark = !phone.look().dark;
            scene.shots.take("light");
            phone.talk(Chats.EVERYONE);
            finger.pause(400);
            scene.shots.take("everyone light");
            scene.shots.large("everyone-light");
            phone.open(App.MESSAGES, "send:" + phone.photos.all().getFirst().getFileName());
            finger.pause(400);
            scene.shots.take("shared");
        }
    }

    /** An answer by swiping, a photo straight from the camera, and what's still there after the game was closed. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void kept() throws Exception {
        try (Scene scene = new Scene("kept"); Side milo = scene.friend("Milo")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            scene.on();
            Path old = scene.shots.folder.resolve("world");
            Files.createDirectories(old);
            long now = System.currentTimeMillis();
            Files.writeString(old.resolve("messages.json"), "{\"Noor\":{\"lines\":[{\"mine\":false,\"from\":\"Noor\",\"text\":\"from before\",\"time\":" + (now - HOUR) + "}],\"unread\":1},\"Kai\":{\"lines\":null}}");
            chats.enter(old);
            chats.enter(null);
            chats.enter(old);
            assertEquals(1, chats.talk("Noor").lines.size(), "once, however often that world is joined");

            Chats.Talk talk = chats.talk("Milo");
            scene.until("found", () -> chats.shows(talk));
            milo.far.text(scene.account.id(), "red or blue sails", null);
            scene.until("asked", () -> talk.lines.size() == 1);
            phone.talk("Milo");
            finger.pause(500);
            finger.pull(20, 51, 34, 51);
            scene.shots.take("swiped");
            finger.release(34, 51);
            finger.pause(300);
            finger.type("red");
            scene.shots.take("answers");
            finger.key(GLFW.GLFW_KEY_ENTER);
            scene.until("the answer", () -> milo.texts().contains("red"));
            assertEquals(talk.lines.getFirst().id, milo.letters.stream().filter(one -> "red".equals(one.text())).findFirst().orElseThrow().about());
            finger.pause(300);
            scene.shots.take("answered");

            scene.page().camera(talk);
            finger.pause(400);
            assertTrue(phone.page() instanceof CameraPage);
            Path newest = phone.photos.all().getFirst();
            Files.copy(newest, newest.resolveSibling("2027-01-01_12.00.00.png"));
            phone.photos.refresh();
            for (int i = 0; i < 20; i++) scene.ticks();
            finger.pause(600);
            assertTrue(phone.page() instanceof MessagesPage && chats.waits == null, "back with the photo");
            scene.shots.take("from the camera");
            finger.key(GLFW.GLFW_KEY_ENTER);
            scene.until("the photo", () -> milo.letters.stream().anyMatch(one -> one.kind() == Letter.Kind.PARCEL));
            scene.until("it's there", () -> talk.lines.getLast().state == Far.State.ARRIVED);

            phone.open(App.SETTINGS, "messages");
            finger.pause(600);
            scene.shots.take("settings");
            finger.click(Canvas.RIGHT - 12, Canvas.LIST + 5);
            scene.ticks();
            assertFalse(phone.look().anywhere);
            scene.until("nothing goes out anymore", () -> !chats.far.connected());
            scene.shots.take("settings off");

            // Another start of the game.
            chats.save();
            chats.close();
            Chats again = new Chats(phone, scene.server, scene.server);
            try {
                assertEquals(1, again.talk("Noor").lines.size());
                Chats.Talk back = again.talk("Milo");
                assertEquals(talk.lines.size(), back.lines.size());
                for (int i = 0; i < back.lines.size(); i++) {
                    assertEquals(talk.lines.get(i).text, back.lines.get(i).text);
                    assertEquals(talk.lines.get(i).state, back.lines.get(i).state);
                    assertEquals(talk.lines.get(i).about, back.lines.get(i).about);
                }
                assertTrue(Files.isRegularFile(again.media.file(back.lines.getLast().shot.file)));
                again.enter(old);
                assertEquals(1, again.talk("Noor").lines.size());
            } finally {
                again.close();
            }
        }
    }
}
