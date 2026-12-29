package com.studiobing.ophone;

import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.TestAccount;
import com.studiobing.ophone.far.TestRelay;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Two phones next to each other, with and without oPhone on the server. */
@EnabledIfSystemProperty(named = "behind", matches = ".+")
class AirDropTest {
    /** One of the two, and how it gets to the other one. */
    private static final class Side implements AirDrop.Air, Handoff.Wire {
        final Phone phone;
        final String name;
        final List<String> said = new ArrayList<>();
        final TestAccount account;
        final Deque<Runnable> way = new ArrayDeque<>();
        Side other;
        boolean straight = true;
        double far = 6;
        /** Others who are there too. */
        List<String> more = List.of();

        Side(Phone phone, String name) {
            this.phone = phone;
            this.name = name;
            account = new TestAccount(name);
            phone.airdrop = new AirDrop(phone, this);
            phone.chats.hands(this);
        }

        @Override
        public List<String> near(double reach) {
            List<String> all = new ArrayList<>();
            if (far <= reach) all.add(other.name);
            all.addAll(more);
            return all;
        }

        @Override
        public boolean straight(String player) {
            return straight;
        }

        @Override
        public void tell(String player, String text, byte[] look) {
            if (more.contains(player)) {
                // They're there as well, but nobody takes anything.
                String answer = text.endsWith("search") ? "[oPhone] AirDrop here" : text.contains("(") && player.equals("Milo") ? "[oPhone] AirDrop declined " + text.substring(text.indexOf('(')) : null;
                if (answer != null) way.add(() -> phone.airdrop.signal(false, player, answer, new byte[0]));
                return;
            }
            said.add(text);
            assertTrue(text.length() <= Chats.LONGEST);
            if (straight) phone.chats.handoff.tell(player, text, look);
            else way.add(() -> other.phone.airdrop.signal(false, name, text, new byte[0]));
        }

        @Override
        public UUID account(String player) {
            return other.name.equals(player) ? other.account.id() : null;
        }

        @Override
        public boolean reaches(String player) {
            return straight;
        }

        @Override
        public void send(String player, byte[] what) {
            assertTrue(what.length <= Relay.Pass.LARGEST);
            way.add(() -> other.phone.chats.handoff.hear(name, what));
        }

        void step() {
            for (int i = way.size(); i > 0; i--) way.poll().run();
            phone.chats.handoff.tick();
            phone.airdrop.tick();
        }
    }

    private static Phone second(Shots shots) throws Exception {
        Path folder = shots.folder.resolve("second"), photos = folder.resolve("photos");
        Files.createDirectories(photos);
        Settings settings = new Settings(folder.resolve("ophone.json"));
        return new Phone(settings, new Web(folder, settings, List.of()), new Photos(photos), new PictureTest.CallsPictures());
    }

    private static void both(Side one, Side other) {
        one.other = other;
        other.other = one;
    }

    private static void until(Shots shots, String what, Side one, Side other, java.util.function.BooleanSupplier done) throws Exception {
        shots.finger.until(what, 25, () -> {
            one.step();
            other.step();
            return done.getAsBoolean();
        });
    }

    /** Somebody gives a photo and a video away, and gets one. */
    @Test
    void gives() throws Exception {
        Shots shots = LibraryTest.prepared("airdrop");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        Side me = new Side(phone, "Alex"), kai = new Side(second(shots), "Kai");
        both(me, kai);
        finger.icon(App.PHOTOS);
        finger.pause(700);
        PhotosPage page = (PhotosPage) phone.page();
        List<Path> all = phone.photos.all();
        Path still = all.getFirst(), film = all.stream().filter(VideoLink::is).findFirst().orElseThrow();
        page.show(still);
        finger.pause(500);
        finger.click(13, 145);
        finger.pause(500);
        shots.take("share");
        shots.large("share");
        finger.click(Canvas.X + 13, Canvas.BOTTOM - 84);
        assertTrue(phone.drops.isOpen(), "the first one in the row");
        finger.pause(900);
        shots.take("looks around");
        me.more = List.of("Zuri", "Milo", "Noor");
        until(shots, "they answer", me, kai, () -> phone.airdrop.people().size() == 4);
        assertEquals("Kai", phone.airdrop.people().getFirst());
        shots.take("people");

        // Whoever isn't sure can take it back.
        phone.airdrop.give("Zuri", List.of(still));
        phone.airdrop.give("Milo", List.of(still));
        float first = Canvas.X + 4 + (Canvas.WIDTH - 8) / 6F;
        finger.click(first, Canvas.BOTTOM - 118 + 28);
        assertEquals(AirDrop.State.WAITING, phone.airdrop.gift("Kai").state);
        until(shots, "Kai's asked", me, kai, () -> kai.phone.airdrop.asks() != null && phone.airdrop.gift("Milo").state == AirDrop.State.DECLINED);
        assertNotNull(kai.phone.airdrop.asks().look.look, "it shows what it is");
        shots.take("waiting");
        shots.large("people");
        finger.click(first, Canvas.BOTTOM - 118 + 28);
        until(shots, "it's taken back", me, kai, () -> kai.phone.airdrop.asks() == null);
        assertNull(phone.airdrop.gift("Kai"));

        phone.airdrop.give("Kai", List.of(still, film));
        until(shots, "Kai's asked again", me, kai, () -> kai.phone.airdrop.asks() != null);
        AirDrop.Offer offer = kai.phone.airdrop.asks();
        assertEquals("Alex would like to share 2 items", AirDrop.words(offer));
        assertEquals(1, kai.phone.notices.all().size());
        assertFalse(kai.phone.airdrop.answer(offer, true));
        assertTrue(kai.phone.notices.all().isEmpty());
        boolean[] half = {false, false};
        until(shots, "both are there", me, kai, () -> {
            float part = phone.airdrop.part(phone.airdrop.gift("Kai")), there = kai.phone.airdrop.comes() == null ? 0 : kai.phone.airdrop.part(kai.phone.airdrop.comes());
            half[0] |= part > 0.05F && part < 0.95F;
            half[1] |= there > 0.05F && there < 0.95F;
            return phone.airdrop.gift("Kai").state == AirDrop.State.SENT && kai.phone.airdrop.comes() == null && kai.phone.photos.all().size() == 2;
        });
        assertTrue(half[0] && half[1], "both see how far it is");
        shots.take("sent");
        shots.large("sent");
        assertEquals(1, kai.phone.photos.all().stream().filter(VideoLink::is).count());
        assertEquals(800, Prints.read(Files.readAllBytes(kai.phone.photos.all().stream().filter(one -> !VideoLink.is(one)).findFirst().orElseThrow()), 4000).getHeight());
        until(shots, "a note", me, kai, () -> !kai.phone.notices.all().isEmpty());
        assertEquals("2 items from Alex", kai.phone.notices.all().getFirst().text());
        assertTrue(kai.phone.chats.talk("Alex").lines.isEmpty() && phone.chats.talk("Kai").lines.isEmpty(), "it's no message");
        // The sheet goes down with the finger.
        finger.drag(39, 60, 39, 140, 0);
        finger.pause(400);
        assertFalse(phone.drops.isOpen());

        // One comes back, and is asked for here.
        phone.home();
        finger.pause(500);
        int before = phone.photos.all().size();
        kai.phone.airdrop.give("Alex", List.of(kai.phone.photos.all().stream().filter(one -> !VideoLink.is(one)).findFirst().orElseThrow()));
        until(shots, "it's asked", me, kai, () -> phone.airdrop.asks() != null);
        assertTrue(phone.asked());
        finger.pause(500);
        shots.take("asked");
        shots.large("asked");
        phone.look().dark = !phone.look().dark;
        finger.pause(200);
        shots.take("asked, light");
        shots.large("asked-light");
        phone.look().dark = !phone.look().dark;
        finger.click(Canvas.MIDDLE + 14, find(phone));
        assertNotNull(phone.airdrop.comes(), "yes");
        until(shots, "it's there", me, kai, () -> phone.photos.all().size() == before + 1);
        until(shots, "Photos opens", me, kai, () -> phone.page() instanceof PhotosPage);
        finger.pause(600);
        shots.take("there");
        shots.close();
    }

    /** Where the buttons of the question are. */
    private static float find(Phone phone) throws Exception {
        for (float y = Canvas.Y + 40; y < Canvas.BOTTOM; y++) {
            float at = y;
            if (phone.spots.stream().anyMatch(spot -> spot.height() == 11 && spot.x() > Canvas.MIDDLE && at > spot.y() + 5 && at < spot.y() + 8)) return y;
        }
        throw new AssertionError("No buttons");
    }

    /** Who doesn't get asked, and what goes wrong. */
    @Test
    void refuses() throws Exception {
        Shots shots = new Shots("airdrop-refuses");
        Phone phone = shots.phone;
        Side me = new Side(phone, "Alex"), kai = new Side(second(shots), "Kai");
        both(me, kai);
        phone.photos.refresh();
        shots.finger.until("photos", 20, () -> !phone.photos.all().isEmpty());
        Path photo = phone.photos.all().getFirst();
        // Too far away to be found, or found and gone too far.
        me.far = 20.5;
        phone.airdrop.look();
        assertTrue(phone.airdrop.people().isEmpty());
        me.far = 20;
        phone.airdrop.fresh();
        phone.airdrop.look();
        until(shots, "found", me, kai, () -> phone.airdrop.people().equals(List.of("Kai")));
        kai.far = 33;
        phone.airdrop.give("Kai", List.of(photo));
        until(shots, "too far", me, kai, () -> phone.airdrop.gift("Kai").state == AirDrop.State.DECLINED);
        kai.far = 6;
        // Off, or in airplane mode.
        kai.phone.look().airdrop = false;
        phone.airdrop.fresh();
        phone.airdrop.look();
        for (int i = 0; i < 5; i++) {
            me.step();
            kai.step();
        }
        assertTrue(phone.airdrop.people().isEmpty(), "nobody finds it");
        phone.airdrop.give("Kai", List.of(photo));
        until(shots, "off", me, kai, () -> phone.airdrop.gift("Kai").state == AirDrop.State.DECLINED);
        kai.phone.look().airdrop = true;
        kai.phone.look().airplane = true;
        assertFalse(kai.phone.airdrop.on());
        kai.phone.look().airplane = false;
        // Nothing gets in without a yes.
        kai.phone.airdrop.signal(false, "Alex", "[oPhone] AirDrop 1 photo (" + "a".repeat(30) + "00)", new byte[0]);
        assertFalse(kai.phone.airdrop.takes("Alex", "a".repeat(30) + "01", new Media.Shot(), new byte[10]));
        assertFalse(kai.phone.airdrop.takes("Noor", "a".repeat(30) + "01", new Media.Shot(), new byte[10]));
        AirDrop.Offer offer = kai.phone.airdrop.asks();
        kai.phone.airdrop.answer(offer, false);
        assertNull(kai.phone.airdrop.asks());
        // Something that's no photo at all doesn't end up in the library.
        kai.phone.airdrop.signal(false, "Alex", "[oPhone] AirDrop 1 photo (" + "b".repeat(30) + "00)", new byte[0]);
        kai.phone.airdrop.answer(kai.phone.airdrop.asks(), true);
        assertTrue(kai.phone.airdrop.takes("Alex", "b".repeat(30) + "01", new Media.Shot(), "#!/bin/sh".getBytes()));
        until(shots, "it's thrown away", me, kai, () -> kai.phone.airdrop.comes() == null);
        assertTrue(kai.phone.photos.all().isEmpty());
        // Ordinary words are ordinary words.
        for (String text : List.of("AirDrop me that", "[oPhone] AirDrop", "[oPhone] AirDrop 1 photo (xyz)", "[oPhone] Calling (abcd)")) assertFalse(phone.airdrop.signal(false, "Kai", text, new byte[0]));
        shots.close();
    }

    /** On a server that doesn't have the mod, it goes closed over a relay, here a made-up one. */
    @Test
    void anywhere() throws Exception {
        try (TestRelay relay = new TestRelay()) {
            Shots shots = new Shots("airdrop-anywhere");
            Side me = new Side(shots.phone, "Alex"), kai = new Side(second(shots), "Kai");
            both(me, kai);
            for (Side side : List.of(me, kai)) {
                side.straight = false;
                Path ways = side.phone.settings.folder().resolve("messages/ways.json");
                Kept.write(ways, Far.Ways.of(List.of(relay.address()), List.of(relay.place())));
                String said = Files.readString(ways);
                assertTrue(said.contains(relay.address()) && !said.contains("wss:") && !said.contains("https:"), "only the made-up relay");
                side.phone.chats.connect(side.account);
            }
            shots.phone.photos.refresh();
            shots.finger.until("photos", 20, () -> !shots.phone.photos.all().isEmpty());
            Path photo = shots.phone.photos.all().getFirst();
            assertEquals(List.of("Kai"), shots.phone.airdrop.people());
            assertTrue(shots.phone.airdrop.needsConsent("Kai"), "nothing goes there before that's allowed");
            shots.phone.look().anywhere = true;
            shots.phone.chats.meet();
            assertFalse(shots.phone.airdrop.needsConsent("Kai"));
            shots.phone.airdrop.give("Kai", List.of(photo));
            until(shots, "Kai's asked", me, kai, () -> kai.phone.airdrop.asks() != null);
            AirDrop.Offer offer = kai.phone.airdrop.asks();
            assertTrue(kai.phone.airdrop.answer(offer, true), "Kai hasn't allowed it either");
            assertNull(kai.phone.airdrop.comes());
            kai.phone.look().anywhere = true;
            kai.phone.chats.meet();
            assertFalse(kai.phone.airdrop.answer(offer, true));
            until(shots, "it's there", me, kai, () -> {
                kai.phone.chats.meet();
                shots.phone.chats.meet();
                return kai.phone.photos.all().size() == 1 && shots.phone.airdrop.gift("Kai").state == AirDrop.State.SENT;
            });
            assertTrue(kai.said.stream().allMatch(text -> text.startsWith("[oPhone] AirDrop ")));
            assertTrue(kai.phone.chats.strangers().isEmpty(), "it's no message from a stranger");
            for (Side side : List.of(me, kai)) side.phone.chats.close();
            shots.close();
        }
    }
}
