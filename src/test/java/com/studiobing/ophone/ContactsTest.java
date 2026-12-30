package com.studiobing.ophone;

import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The address book, its app, and everything else that calls players what they're called in there. */
class ContactsTest {
    private static final UUID STEVE = UUID.fromString("8667ba71-b85a-4004-af54-457a9734eed7");

    /** Skins and accounts without asking anybody for them. */
    private static final class Made implements Faces.Source {
        final List<String> asked = new ArrayList<>();

        @Override
        public CompletableFuture<Faces.@Nullable Look> look(@Nullable UUID uuid, String name) {
            asked.add(name);
            return CompletableFuture.completedFuture(switch (name) {
                case "Alexandra", "Ari", "Steve_1" -> new Faces.Look(Identifier.ofVanilla("textures/entity/player/slim/ari.png"), true);
                default -> null;
            });
        }

        @Override
        public CompletableFuture<Faces.@Nullable Account> account(String name) {
            return CompletableFuture.completedFuture(name.equalsIgnoreCase("steve_1") ? new Faces.Account(STEVE, "Steve_1") : null);
        }
    }

    private static Shots shots(String name) throws Exception {
        Shots shots = new Shots(name);
        shots.phone.contacts.faces.source = new Made();
        return shots;
    }

    private static void fill(Phone phone) {
        Contacts contacts = phone.contacts;
        for (String one : new String[]{"Kai", "Noor", "Zuri"}) contacts.add(Chats.player(one).getProfile().id(), one);
        for (String one : new String[]{"Alexandra", "BlockBuilder99", "Creeper_Carl", "DiamondDana", "EnderEmil", "Ari", "RedstoneRita", "Mushroom_Max", "PixelPia", "3DGamer"}) contacts.add(null, one);
        Contacts.Contact kai = contacts.of("Kai"), carl = contacts.of("Creeper_Carl"), dana = contacts.of("DiamondDana");
        kai.nickname = "Kai the Builder";
        kai.note = "Lives in the brick house at the lake. Owes me 12 diamonds.";
        kai.month = 4;
        kai.day = 17;
        kai.favorite = true;
        dana.favorite = true;
        carl.nickname = "Carl Creeper";
        carl.seen = System.currentTimeMillis() - 26 * 60 * 60_000;
        carl.where = "Odd Arcade";
        contacts.changed();
    }

    @Test
    void book() throws Exception {
        Shots shots = shots("contacts-book");
        Phone phone = shots.phone;
        Contacts contacts = phone.contacts;
        List<String> told = new ArrayList<>();
        contacts.listen((who, added) -> told.add((added ? "+" : "-") + who.name));
        fill(phone);
        assertEquals(13, contacts.all().size());
        assertEquals("+Kai", told.getFirst());
        assertEquals("3DGamer", contacts.all().getFirst().name, "sorted by what they're called");
        Contacts.Contact kai = contacts.of("kai");
        assertNotNull(kai, "however it's written");
        assertSame(kai, contacts.of(Chats.player("Kai").getProfile().id()));
        assertEquals("Kai the Builder", Contacts.name("Kai"));
        assertEquals("Efe", Contacts.name("Efe"), "not a contact");
        assertSame(kai, contacts.add(null, "Kai"), "nobody is in there twice");

        // A new name, seen on the server.
        String was = kai.name;
        kai.name = "OldKai";
        contacts.changed();
        contacts.enter(List.of());
        contacts.tick();
        assertEquals(was, kai.name);
        assertNull(contacts.of("OldKai"));
        assertTrue(kai.seen > 0);

        // Whoever's written to is added, but only once.
        assertNull(contacts.of("Efe"));
        contacts.met("Efe");
        assertNotNull(contacts.of("Efe"));
        contacts.remove(contacts.of("Efe"));
        contacts.met("Efe");
        assertNull(contacts.of("Efe"), "they were taken out of it");
        contacts.met("OddSense_");
        assertNull(contacts.of("OddSense_"), "nobody writes to themselves");
        assertEquals("-Efe", told.getLast());

        // Blocked, also after being deleted.
        Contacts.Contact zuri = contacts.of("Zuri");
        contacts.block(zuri, true);
        contacts.remove(zuri);
        assertNull(contacts.of("Zuri"));
        assertTrue(contacts.blocks("Zuri"));
        assertTrue(Contacts.blocked("zuri"));
        contacts.save();
        Chores.finish();

        // The same after starting the game again.
        Contacts again = new Contacts(phone.settings.folder().resolve("contacts.json"));
        assertEquals(12, again.all().size());
        assertEquals("Kai the Builder", again.of("Kai").title());
        assertEquals(17, again.of("Kai").day);
        assertTrue(again.blocks("Zuri"));
        assertNull(again.of("Zuri"));
        again.block(again.anybody("Zuri"), false);
        assertFalse(again.blocks("Zuri"));
        again.met("Efe");
        assertNull(again.of("Efe"));

        // Somebody has played around with the file.
        Files.writeString(phone.settings.folder().resolve("contacts.json"), "{\"contacts\": [null, {\"name\": \"bad name!\"}, {\"name\": \"Good\", \"month\": 40, \"nickname\": null}]}");
        Contacts odd = new Contacts(phone.settings.folder().resolve("contacts.json"));
        assertEquals(1, odd.all().size());
        assertFalse(odd.of("Good").birthday());
        Files.writeString(phone.settings.folder().resolve("contacts.json"), "{oops");
        assertEquals(0, new Contacts(phone.settings.folder().resolve("contacts.json")).all().size());
        shots.close();
    }

    @Test
    void letters() {
        assertEquals("K", Faces.letters("Kai"));
        assertEquals("KB", Faces.letters("Kai the Builder"));
        assertEquals("CC", Faces.letters("Creeper_Carl"));
        assertEquals("É", Faces.letters("élan"));
        assertEquals("", Faces.letters("__"));
    }

    @Test
    void app() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            Shots shots = shots("contacts-" + (dark ? "dark" : "light"));
            Phone phone = shots.phone;
            Finger finger = shots.finger;
            phone.look().dark = dark;
            phone.open(App.CONTACTS);
            finger.pause(400);
            shots.take("empty");
            fill(phone);
            phone.contacts.enter(List.of());
            phone.contacts.tick();
            shots.take("list");
            if (!dark) shots.large("list");
            finger.drag(40, 120, 40, 70, 0);
            shots.take("scrolled");
            // Along the letters at the side.
            finger.pull(Canvas.RIGHT - 2, 60, Canvas.RIGHT - 2, 110);
            shots.take("letters");
            finger.release(Canvas.RIGHT - 2, 110);
            finger.drag(40, 60, 40, 150, 0);
            finger.drag(40, 60, 40, 150, 0);
            finger.click(30, 145);
            finger.type("a");
            shots.take("search");
            finger.rightClick();
            finger.pause(200);

            phone.contact("Kai");
            finger.pause(400);
            shots.take("card");
            if (!dark) shots.large("card");
            finger.drag(40, 120, 40, 60, 0);
            shots.take("card down");
            finger.drag(40, 100, 40, 40, 0);
            shots.take("card end");
            finger.rightClick();
            finger.pause(400);
            assertEquals(App.CONTACTS, finger.app());
            phone.contact("Creeper_Carl");
            finger.pause(300);
            shots.take("not here");
            phone.contact("Alexandra");
            finger.pause(300);
            shots.take("slim");
            phone.contact("Efe");
            finger.pause(300);
            shots.take("no contact");
            phone.open(App.CONTACTS, "me");
            finger.pause(300);
            shots.take("me");
            shots.close();
        }
    }

    /** By their texts: what's pressed is where they are now. */
    @Test
    void making() throws Exception {
        Shots shots = shots("contacts-making");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        phone.look().dark = false;
        fill(phone);
        phone.open(App.CONTACTS);
        finger.pause(400);
        finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6F);
        finger.pause(500);
        shots.take("new");
        finger.type("s");
        shots.take("suggested");
        finger.type("teve_1");
        finger.pause(900);
        shots.take("found");
        shots.large("found");
        finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
        finger.type("Stevie");
        finger.key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
        // The colors are above it.
        finger.click(30, 135);
        finger.pause(200);
        phone.page().slide(42);
        finger.pause(200);
        shots.take("birthday");
        finger.click(Rows.LEFT + 3 + 2.5F * (Rows.WIDE - 6) / 7, 113);
        shots.take("birthday picked");
        finger.click(Canvas.RIGHT - 8.4F, 25);
        finger.pause(500);
        shots.take("made");
        Contacts.Contact steve = phone.contacts.of("Steve_1");
        assertNotNull(steve);
        assertEquals("Stevie", steve.nickname);
        assertEquals(STEVE, steve.uuid);
        assertTrue(steve.birthday());

        // Changed, and then thrown away.
        finger.click(Canvas.RIGHT - 9, Canvas.TOP + 5.5F);
        finger.pause(500);
        shots.take("edit");
        finger.rightClick();
        finger.pause(300);
        finger.drag(40, 120, 40, 40, 0);
        finger.pause(200);
        shots.take("end of card");
        shots.close();
    }

    @Test
    void sharing() throws Exception {
        Shots shots = shots("contacts-sharing");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        fill(phone);
        for (boolean dark : new boolean[]{false, true}) {
            phone.look().dark = dark;
            phone.contact("Noor");
            finger.pause(400);
            press(shots, "share_contact");
            finger.pause(500);
            shots.take("share");
            finger.rightClick();
            finger.pause(300);
            press(shots, "block_contact");
            finger.pause(500);
            shots.take("block");
            finger.rightClick();
            finger.pause(300);
        }
        shots.close();
    }

    /** Any picture of the phone's instead of somebody's skin, everywhere on it. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void photos() throws Exception {
        Shots shots = shots("contacts-photo");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        fill(phone);
        phone.contacts.enter(List.of());
        phone.contacts.tick();
        java.nio.file.Path folder = phone.settings.folder().resolve("contact photos");
        Contacts.Contact kai = phone.contacts.of("Kai");
        phone.contact("Kai");
        finger.pause(400);
        shots.take("before");
        finger.click(Canvas.RIGHT - 9, Canvas.TOP + 5.5F);
        finger.pause(500);
        shots.take("edit");
        // On the face, which is the same as the words below it.
        finger.click(Canvas.MIDDLE, 48);
        finger.pause(900);
        shots.take("choose");
        finger.click(39, 60);
        finger.pause(900);
        shots.take("frame");
        finger.scroll(39, 75, 4);
        finger.pull(39, 75, 30, 68);
        finger.release(30, 68);
        finger.pause(200);
        shots.take("closer");
        shots.large("frame");
        finger.click(58, Canvas.END - 8);
        finger.pause(1200);
        shots.take("edit with it");
        assertNull(kai.photo, "only once it's done");
        assertEquals(1, Objects.requireNonNull(folder.toFile().list()).length);
        finger.click(Canvas.RIGHT - 8.4F, 25);
        finger.pause(500);
        assertNotNull(kai.photo);
        assertTrue(Files.isRegularFile(folder.resolve(kai.photo)));
        shots.take("card");
        shots.large("card");
        finger.rightClick();
        finger.pause(400);
        shots.take("list");
        phone.open(App.MESSAGES);
        phone.talk("Kai");
        finger.pause(500);
        shots.take("messages");

        // The same after starting again.
        phone.contacts.save();
        Chores.finish();
        assertEquals(kai.photo, new Contacts(phone.settings.folder().resolve("contacts.json")).of("Kai").photo);

        // One that's chosen and not wanted after all leaves nothing behind, and neither does the old one.
        String was = kai.photo;
        phone.contact("Kai");
        finger.pause(400);
        finger.click(Canvas.RIGHT - 9, Canvas.TOP + 5.5F);
        finger.pause(500);
        shots.take("edit again");
        finger.click(Canvas.MIDDLE, 48);
        finger.pause(500);
        finger.click(50, 60);
        finger.pause(500);
        finger.click(58, Canvas.END - 8);
        finger.pause(1000);
        assertEquals(2, Objects.requireNonNull(folder.toFile().list()).length);
        finger.click(Canvas.X + 8.4F, 25);
        finger.until("only the first one", 5, () -> Objects.requireNonNull(folder.toFile().list()).length == 1);
        assertEquals(was, kai.photo);
        phone.contacts.photo(kai, null);
        finger.until("none", 5, () -> Objects.requireNonNull(folder.toFile().list()).length == 0);
        shots.take("skin again");
        shots.close();
    }

    /** Somewhere on the page that does that, as the page says itself. */
    private static void press(Shots shots, String key) throws Exception {
        ContactsPage page = (ContactsPage) shots.phone.page();
        // All the way down, where these are.
        page.slide(200);
        shots.finger.pause(100);
        float y = switch (key) {
            case "share_contact" -> 105;
            case "block_contact" -> 133;
            default -> throw new IllegalArgumentException(key);
        };
        shots.finger.click(30, y);
    }

    @Test
    void phone() throws Exception {
        Shots shots = shots("contacts-phone");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        for (boolean dark : new boolean[]{false, true}) {
            phone.look().dark = dark;
            fill(phone);
            List<Calls.Past> past = phone.calls.past();
            past.clear();
            long now = System.currentTimeMillis(), minute = 60_000;
            past.add(new Calls.Past("Kai", now - 3 * minute, true, 312));
            past.add(new Calls.Past("Noor", now - 70 * minute, false, -1));
            past.add(new Calls.Past("Noor", now - 71 * minute, false, -1));
            past.add(new Calls.Past("DiamondDana", now - 200 * minute, false, 45));
            past.add(new Calls.Past("Creeper_Carl", now - 26 * 60 * minute, true, -1));
            past.add(new Calls.Past("Zuri", now - 50 * 60 * minute, false, 1230));
            phone.open(App.CALLS);
            finger.pause(400);
            shots.take("recents");
            if (!dark) shots.large("recents");
            finger.click(Canvas.X + 12, 147);
            shots.take("favorites");
            finger.click(Canvas.X + 40, 147);
            shots.take("contacts");
            finger.click(Canvas.RIGHT - 10, 147);
            finger.type("ka");
            shots.take("search");
            finger.click(30, 34);
            finger.pause(400);
            shots.take("card");
            assertEquals(App.CALLS, finger.app());
            finger.rightClick();
            finger.pause(400);
            finger.rightClick();
            finger.rightClick();
            finger.click(Canvas.X + 27, 147);
            phone.home();
            finger.pause(300);
        }
        shots.close();
    }

    @Test
    void blocked() throws Exception {
        Shots shots = shots("contacts-blocked");
        Phone phone = shots.phone;
        fill(phone);
        phone.contacts.block(phone.contacts.of("Noor"), true);
        Text said = Text.translatable("commands.message.display.incoming", "Noor", "hi there"), rings = Text.translatable("commands.message.display.incoming", "Noor", "[oPhone] Calling (abcdefgh)");
        assertTrue(phone.chats.heard(said), "not in the chat either");
        assertTrue(phone.chats.heard(rings));
        assertEquals(Calls.State.NONE, phone.calls.state());
        assertEquals(0, phone.chats.unread());
        assertTrue(phone.notices.all().isEmpty());
        assertFalse(phone.chats.heard(Text.translatable("commands.message.display.incoming", "Kai", "hello")));
        assertEquals("Kai the Builder", phone.notices.all().getFirst().title());
        phone.contacts.block(phone.contacts.of("Noor"), false);
        assertFalse(phone.chats.heard(said));
        shots.close();
    }
}
