package com.studiobing.ophone;

import com.studiobing.ophone.MessagesTest.Scene;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.far.Side;
import com.studiobing.ophone.far.TestAccount;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Conversations of several players, with other phones that are somewhere else, on the same server with the mod on it, or on one without it. */
class GroupsTest {
    private static Letter.Member who(Side side) {
        return new Letter.Member(side.id(), side.account.name());
    }

    private static Letter.Member me(Scene scene) {
        return new Letter.Member(scene.account.id(), scene.account.name());
    }

    private static List<Letter> of(Side side, Letter.Kind kind) {
        return side.letters.stream().filter(one -> one.kind() == kind).toList();
    }

    private static List<String> notes(Chats.Talk talk) {
        return talk.lines.stream().filter(line -> line.note).map(line -> line.text).toList();
    }

    /** From the first message to leaving, with two who are somewhere else. */
    @Test
    @EnabledIfSystemProperty(named = "behind", matches = ".+")
    void anywhere() throws Exception {
        try (Scene scene = new Scene("group"); Side milo = scene.friend("Milo"); Side ava = scene.friend("Ava"); Side juno = scene.friend("Juno")) {
            Phone phone = scene.phone;
            Finger finger = scene.finger;
            Chats chats = scene.chats;
            scene.on();
            phone.open(App.MESSAGES);
            finger.pause(600);
            finger.click(Canvas.RIGHT - 9, Canvas.END - 7);
            finger.pause(500);
            finger.type("mil");
            finger.pause(100);
            scene.shots.take("circles");
            finger.click(Canvas.RIGHT - 7.5, 58);
            finger.type("ava");
            finger.pause(100);
            finger.click(Canvas.X + 20, 58);
            finger.pause(200);
            scene.shots.take("two chosen");
            scene.shots.large("new-group");
            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 5.6);
            finger.pause(500);
            Chats.Talk talk = chats.groups().getFirst();
            assertEquals(List.of("Ava", "Milo"), talk.group.members.stream().map(Letter.Member::name).sorted().toList());
            finger.type("party at the castle tonight ");
            finger.type("\uD83C\uDF89");
            scene.shots.take("writes");
            finger.key(GLFW.GLFW_KEY_ENTER);
            String text = "party at the castle tonight \uD83C\uDF89";
            scene.until("both have it", () -> milo.texts().contains(text) && ava.texts().contains(text));
            Letter first = of(milo, Letter.Kind.TEXT).getFirst();
            assertEquals(3, first.group().members().size());
            assertEquals(first.id(), of(ava, Letter.Kind.TEXT).getFirst().id(), "the same message for everybody");
            Chats.Line line = talk.lines.getFirst();
            scene.until("both phones say so", () -> line.state == Far.State.ARRIVED);

            // The others write to everybody, too.
            Letter.Group group = first.group();
            milo.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "I'll bring the fireworks", null, group);
            scene.until("Milo answers", () -> talk.lines.size() == 2);
            ava.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.REACTION, "heart", line.id, group);
            scene.until("Ava likes it", () -> line.taps != null && line.taps.get("Ava") == Chats.Tap.HEART);
            ava.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "can Juno come?", line.id, group);
            scene.until("Ava asks", () -> talk.lines.size() == 3);
            assertEquals(line.id, talk.lines.getLast().about);
            finger.pause(400);
            scene.shots.take("conversation");
            scene.shots.large("group");

            // Its card, with a name and somebody else.
            finger.click(Canvas.MIDDLE, Canvas.TOP + 8);
            finger.pause(500);
            scene.shots.take("everything about it");
            finger.click(Canvas.MIDDLE, LINK);
            finger.pause(500);
            scene.shots.take("name and photo");
            finger.click(Canvas.MIDDLE, 88);
            finger.type("Castle Party");
            finger.pause(100);
            // A picture of their own for it, of which a part goes into the circle.
            finger.click(Canvas.MIDDLE, 50);
            finger.pause(700);
            scene.shots.take("which photo");
            finger.click(Canvas.X + 10, Canvas.TOP + 26);
            finger.pause(600);
            finger.wheel(Canvas.MIDDLE, 75, 3);
            finger.drag(Canvas.MIDDLE, 75, Canvas.MIDDLE - 8, 75, 0);
            finger.pause(200);
            scene.shots.take("move and scale");
            finger.click(Canvas.RIGHT - 20, Canvas.END - 8);
            finger.pause(900);
            scene.shots.take("has both");
            scene.shots.large("group-form");
            assertNull(talk.group.photo, "not before it's done");
            finger.click(Canvas.RIGHT - 8.4, 25);
            scene.until("both know the name and have the photo", () -> sees(milo).size() == 1 && sees(ava).size() == 1);
            assertEquals("Castle Party", of(milo, Letter.Kind.GROUP).getFirst().group().title());
            assertEquals("", of(milo, Letter.Kind.GROUP).getFirst().group().photo() == null ? "" : "?", "one after the other");
            Letter seen = sees(milo).getFirst();
            assertEquals(talk.group.photo, seen.group().photo());
            assertEquals(seen.group().photo(), GroupPhotos.id(seen.view()));
            assertTrue(seen.view().length <= Letter.LOOK && Prints.read(seen.view(), 500).getWidth() > 180, seen.view().length + " bytes");
            assertEquals(List.of("Group named \"Castle Party\"", "Group photo changed"), notes(talk));
            try (var files = Files.list(phone.settings.folder().resolve("contact photos"))) {
                finger.pause(300);
                assertEquals(0, files.count(), "nothing's left of choosing it");
            }
            finger.pause(200);
            scene.shots.take("has a name");
            chats.groups.add(talk, List.of("Juno"));
            scene.until("Juno hears of it", () -> sees(juno).size() == 1);
            assertEquals(4, of(juno, Letter.Kind.GROUP).getFirst().group().members().size());
            assertArrayEquals(seen.view(), sees(juno).getFirst().view(), "and gets the photo too");
            finger.pause(200);
            scene.shots.take("one more");
            scene.shots.large("group-info");
            phone.look().dark = !phone.look().dark;
            finger.pause(100);
            scene.shots.take("other look");
            scene.shots.large("group-info-light");
            phone.look().dark = !phone.look().dark;
            finger.rightClick();
            finger.pause(400);

            // A photo for everybody is brought away once.
            int before = scene.relay.uploads.size();
            Path file = MessagesTest.photo(scene.shots.folder, "castle.jpg", 1200, 900);
            chats.send(talk, file);
            scene.until("all have the photo", () -> List.of(milo, ava, juno).stream().allMatch(one -> of(one, Letter.Kind.PARCEL).size() == 1));
            assertEquals(1, scene.relay.uploads.size() - before);
            Path to = scene.shots.folder.resolve("came.jpg");
            boolean[] fine = {false};
            juno.far.fetch(of(juno, Letter.Kind.PARCEL).getFirst(), to, yes -> fine[0] = yes);
            scene.until("it can be opened", () -> fine[0]);
            Letter.Group now = of(juno, Letter.Kind.PARCEL).getFirst().group();
            milo.far.group(List.of(scene.account.id(), ava.id(), juno.id()), Letter.newId(), System.currentTimeMillis(), file, Letter.Parcel.Sort.PHOTO, 1200, 900, 0, Files.readAllBytes(MessagesTest.photo(scene.shots.folder, "look.jpg", 120, 90)), now);
            scene.until("one comes back", () -> talk.lines.getLast().shot != null && !talk.lines.getLast().mine && talk.lines.getLast().shot.file != null);
            finger.pause(400);
            scene.shots.take("photos");

            // Somebody changes it, and somebody goes.
            Letter.Group renamed = new Letter.Group(now.id(), "Castle", now.stamp() + 1, now.members());
            milo.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, renamed);
            scene.until("another name", () -> talk.group.title.equals("Castle"));
            assertEquals(seen.group().photo(), talk.group.photo, "whose phone is from before photos, so it can't have removed it");
            Letter.Group without = new Letter.Group(now.id(), "Castle", now.stamp() + 2, now.members().stream().filter(one -> !one.name().equals("Ava")).toList());
            ava.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, without);
            scene.until("Ava's gone", () -> talk.group.members.size() == 2);
            System.out.println("LIVE notes " + notes(talk));
            assertTrue(notes(talk).getLast().contains("Ava left"));
            // Whoever isn't in it anymore can't write to it, and old news don't change anything.
            int count = talk.lines.size();
            ava.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "still here", null, without);
            juno.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "hi all", null, now);
            scene.until("Juno writes", () -> talk.lines.size() == count + 1);
            assertEquals("hi all", talk.lines.getLast().text);
            assertEquals("Castle", talk.group.title);
            assertEquals(2, talk.group.members.size());
            finger.pause(400);
            scene.shots.take("notes");

            chats.groups.leave(talk);
            scene.until("the others hear", () -> of(juno, Letter.Kind.GROUP).getLast().group().members().size() == 2);
            finger.pause(300);
            scene.shots.take("left");
            finger.rightClick();
            finger.pause(400);
            scene.shots.take("list");
            // It's still known after the game was closed.
            chats.save();
            Path saved = phone.settings.folder().resolve("messages/talks/group-" + talk.group.id + ".json");
            scene.until("it's saved", () -> Files.isRegularFile(saved));
        }
    }

    /** Where the way to change it is. */
    private static final double LINK = Canvas.TOP + 54.5;

    /** What has come with a picture of the group. */
    private static List<Letter> sees(Side side) {
        return of(side, Letter.Kind.GROUP).stream().filter(one -> one.view() != null).toList();
    }

    private static byte[] picture(Scene scene, String name, String kind, int side) throws Exception {
        var image = javax.imageio.ImageIO.read(MessagesTest.photo(scene.shots.folder, name + ".jpg", side, side).toFile());
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, kind, out);
        return kind.equals("jpg") ? Prints.jpeg(image, Letter.LOOK) : out.toByteArray();
    }

    /** One that somebody else has chosen, in every way it can come, and what isn't one. */
    @Test
    void photos() throws Exception {
        try (Scene scene = new Scene("group-photos"); Side milo = scene.friend("Milo"); Side ava = scene.friend("Ava"); Side eve = scene.friend("Eve")) {
            Chats chats = scene.chats;
            scene.on();
            UUID us = scene.account.id();
            Path folder = scene.phone.settings.folder().resolve("messages/groups");
            List<Letter.Member> all = List.of(me(scene), who(milo), who(ava));
            String id = Letter.newId();
            byte[] first = picture(scene, "one", "jpg", 200), other = picture(scene, "two", "jpg", 180);
            String one = GroupPhotos.id(first), two = GroupPhotos.id(other);
            milo.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "we have a photo", null, new Letter.Group(id, "", 1, all, one));
            scene.until("the group", () -> chats.groups().size() == 1);
            Chats.Talk talk = chats.groups().getFirst();
            Group group = talk.group;
            assertEquals(one, group.photo);

            // It didn't come, so the phone asks for it. What isn't it doesn't count.
            scene.ticks();
            assertTrue(of(milo, Letter.Kind.GROUP).isEmpty(), "not right away");
            group.again = 1;
            scene.until("Milo gets asked", () -> of(milo, Letter.Kind.GROUP).stream().anyMatch(ask -> GroupPhotos.ASKS.equals(ask.more())));
            milo.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 1, all, one), other, null);
            eve.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 9, all, two), other, null);
            milo.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "that wasn't it", null, new Letter.Group(id, "", 1, all, one));
            scene.until("the next message", () -> talk.lines.size() == 2);
            assertFalse(Files.exists(folder));
            assertEquals(one, group.photo);
            milo.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 1, all, one), first, null);
            scene.until("the photo", () -> Boolean.TRUE.equals(group.there));
            assertArrayEquals(first, Files.readAllBytes(folder.resolve("group-" + one + ".jpg")));
            assertEquals(List.of(), notes(talk), "nothing has changed");

            // Now somebody else asks this phone, and only whoever's in it gets it, and not over and over.
            for (Side side : List.of(eve, ava, ava)) side.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 1, all, one), null, GroupPhotos.ASKS);
            scene.until("Ava has it", () -> !sees(ava).isEmpty());
            assertArrayEquals(first, sees(ava).getFirst().view());

            // Another one, from somebody else in it.
            ava.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 2, all, two), other, null);
            scene.until("another photo", () -> two.equals(group.photo) && Boolean.TRUE.equals(group.there));
            scene.until("the old one is gone", () -> !Files.exists(folder.resolve("group-" + one + ".jpg")));
            assertEquals(List.of("Ava changed the group photo"), notes(talk));
            assertEquals(1, sees(ava).size(), "once");
            assertTrue(sees(eve).isEmpty());

            // Two at the same moment: whoever's comes last, all phones have the same one then.
            ava.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 3, all, one), first, null);
            scene.until("the first of two", () -> group.stamp == 3);
            milo.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 3, all, two), other, null);
            milo.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "mine's better", null, new Letter.Group(id, "", 3, all, two));
            scene.until("the second", () -> talk.lines.getLast().text.equals("mine's better"));
            assertEquals(one.compareTo(two) > 0 ? one : two, group.photo);

            // None of these can be shown, and nobody asks for them again.
            int stamp = 3;
            for (byte[] bad : List.of("this isn't a photo at all".getBytes(), java.util.Arrays.copyOf(first, 300), large())) {
                assertTrue(bad.length <= Letter.LOOK);
                milo.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", ++stamp, all, GroupPhotos.id(bad)), bad, null);
                scene.until("one that's broken", () -> GroupPhotos.id(bad).equals(group.photo) && group.again == Long.MAX_VALUE);
                assertEquals(Boolean.FALSE, group.there);
                assertFalse(Files.exists(folder.resolve("group-" + GroupPhotos.id(bad) + ".jpg")));
            }

            // Somebody who's blocked doesn't change anything, and then it's taken away again.
            ava.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 7, all, two), other, null);
            scene.until("a good one again", () -> Boolean.TRUE.equals(group.there));
            chats.contacts.block(milo.id(), "Milo");
            scene.ticks();
            milo.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 8, all, one), first, null);
            ava.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "who's that?", null, new Letter.Group(id, "", 7, all, two));
            scene.until("Ava's message", () -> talk.lines.getLast().text.equals("who's that?"));
            assertEquals(two, group.photo);
            ava.far.group(us, Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 9, all, ""));
            scene.until("none anymore", () -> group.photo.isEmpty());
            assertEquals("Ava removed the group photo", notes(talk).getLast());
            scene.until("nothing's left of it", () -> {
                try (var files = Files.list(folder)) {
                    return files.findAny().isEmpty();
                } catch (java.io.IOException e) {
                    return false;
                }
            });
        }
    }

    /** A small file with far too many pixels in it. */
    private static byte[] large() throws Exception {
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(3000, 3000, java.awt.image.BufferedImage.TYPE_BYTE_BINARY), "png", out);
        return out.toByteArray();
    }

    /** Two change it at the same moment, and somebody unknown starts one. */
    @Test
    void both() throws Exception {
        try (Scene scene = new Scene("groups"); Side milo = scene.friend("Milo"); Side eve = new Side(new TestAccount("Eve"), scene.relay)) {
            Chats chats = scene.chats;
            scene.on();
            eve.knows(scene.account.id());
            String id = Letter.newId();
            UUID kim = UUID.nameUUIDFromBytes("Kim".getBytes()), lou = UUID.nameUUIDFromBytes("Lou".getBytes());
            List<Letter.Member> all = List.of(me(scene), who(milo), new Letter.Member(kim, "Kim"));
            milo.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "hey you two", null, new Letter.Group(id, "", 1, all));
            scene.until("it's there", () -> chats.groups().size() == 1);
            Chats.Talk talk = chats.groups().getFirst();
            assertFalse(talk.stranger());
            assertEquals(1, chats.unread());
            assertEquals(Groups.MARK + id, talk.name);
            assertEquals("Milo & Kim", Groups.title(talk.name));
            // This phone gives it a name while Milo's adds somebody.
            chats.groups.rename(talk, "Trio");
            assertEquals(2, talk.group.stamp);
            List<Letter.Member> more = new ArrayList<>(all);
            more.add(new Letter.Member(lou, "Lou"));
            milo.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.GROUP, "", null, new Letter.Group(id, "", 2, more));
            scene.until("both count", () -> talk.group.members.size() == 3);
            assertEquals("Trio", talk.group.title);

            // Nobody can say that somebody else has written it, or put themselves into one.
            int count = talk.lines.size();
            eve.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "let me in", null, new Letter.Group(id, "Eve's", 9, List.of(me(scene), who(eve))));
            String own = Letter.newId();
            eve.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "buy my maps", null, new Letter.Group(own, "Maps", 1, List.of(me(scene), who(eve), new Letter.Member(kim, "Kim"))));
            scene.until("only as somebody unknown", () -> chats.strangers().size() == 1);
            assertEquals(count, talk.lines.size());
            assertEquals("Trio", talk.group.title);
            assertEquals(2, chats.unread(), "like from anybody else");
            scene.phone.look().unknownMessages = false;
            assertEquals(1, chats.unread(), "doesn't count");
            Chats.Talk maps = chats.strangers().getFirst();
            assertTrue(maps.stranger() && maps.group != null);
            scene.phone.open(App.MESSAGES);
            scene.page().show(maps);
            scene.finger.pause(500);
            scene.shots.take("from somebody unknown");
            Chats.Talk mine = chats.accept(maps);
            assertFalse(mine.stranger());
            assertTrue(chats.strangers().isEmpty());
            assertNotNull(chats.contacts.of("Eve"));

            // Too many of them, and one without the player.
            List<Letter.Member> crowd = new ArrayList<>(List.of(who(milo)));
            crowd.add(new Letter.Member(kim, "Kim"));
            int had = chats.groups().size();
            milo.far.group(scene.account.id(), Letter.newId(), System.currentTimeMillis(), Letter.Kind.TEXT, "not for you", null, new Letter.Group(Letter.newId(), "", 1, crowd));
            milo.far.text(scene.account.id(), "done", null);
            scene.until("the one after it", () -> !chats.talk("Milo").lines.isEmpty());
            assertEquals(had, chats.groups().size());
        }
    }

    /** What the others on this server get, as their phones would read it. */
    private static List<Letter> read(Scene scene, String name) {
        Slips slips = new Slips(Groups.WORD, 12);
        List<Letter> all = new ArrayList<>();
        for (String text : List.copyOf(scene.server.whispers)) {
            assertTrue(text.length() - name.length() - 2 <= 256 - 5 - 16, "it fits into a command");
            if (!text.startsWith(name + ": ") || !slips.is(text.substring(name.length() + 2))) continue;
            byte[] whole = slips.add("Test", text.substring(name.length() + 2));
            if (whole != null) all.add(Groups.open(whole, new UUID(0, 0), new UUID(0, 1)));
        }
        return all;
    }

    /** On a server without the mod, in private messages, and on one that has it. */
    @Test
    void here() throws Exception {
        try (Scene scene = new Scene("group-here")) {
            Chats chats = scene.chats;
            scene.phone.look().invited = true;
            chats.phones.knows("Kai", true);
            chats.phones.knows("Noor", true);
            assertFalse(chats.groups.can("Zuri"), "no phone");
            assertTrue(chats.groups.can("Kai"));
            Chats.Talk talk = chats.groups.start(List.of("Kai", "Noor"));
            assertEquals(talk, chats.groups.start(List.of("Noor", "Kai")), "the same again");
            chats.send(talk, "meet at spawn \uD83D\uDC4D\uD83C\uDFFD", null);
            scene.until("both get it", () -> read(scene, "Kai").size() == 1 && read(scene, "Noor").size() == 1);
            Letter first = read(scene, "Kai").getFirst();
            assertEquals("meet at spawn \uD83D\uDC4D\uD83C\uDFFD", first.text());
            assertEquals(3, first.group().members().size());
            assertEquals(Far.State.ARRIVED, talk.lines.getFirst().state);
            int whispers = scene.server.whispers.size();
            chats.send(talk, "hurry", null);
            scene.until("the next one", () -> read(scene, "Kai").size() == 2 && read(scene, "Noor").size() == 2);
            assertTrue(read(scene, "Kai").getLast().group().members().isEmpty(), "they know who's in it by now");
            assertEquals(2, scene.server.whispers.size() - whispers, "so it's short");

            // What Kai's phone sends back.
            Letter back = new Letter(Letter.newId(), 0, new UUID(0, 0), new UUID(0, 0), Letter.Kind.TEXT, "on my way", null, talk.lines.getFirst().id, List.of(), new Letter.Group(first.group().id(), "", 1, List.of()));
            for (String text : new Slips(Groups.WORD, 12).cut(Groups.pack(back))) assertTrue(chats.groups.signal(false, "Kai", text));
            assertEquals("on my way", talk.lines.getLast().text);
            assertEquals("Kai", talk.lines.getLast().from);
            // Zuri isn't in it.
            for (String text : new Slips(Groups.WORD, 12).cut(Groups.pack(back))) chats.groups.signal(false, "Zuri", text);
            assertEquals(3, talk.lines.size());
            assertFalse(chats.shows(talk), "no photos in private messages");
            // So the others only hear that there's another one.
            byte[] ours = picture(scene, "ours", "jpg", 200);
            chats.groups.photos.choose(talk, javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(ours)));
            scene.until("both hear of the photo", () -> read(scene, "Kai").getLast().kind() == Letter.Kind.GROUP && read(scene, "Noor").getLast().kind() == Letter.Kind.GROUP);
            assertEquals(talk.group.photo, read(scene, "Kai").getLast().group().photo());
            assertNull(read(scene, "Kai").getLast().view());

            // Now with the mod on the server, which passes them on.
            scene.server.relays = true;
            chats.phones.told(List.of("Kai", "Noor", "Zuri"));
            assertTrue(chats.shows(talk));
            List<Letter> got = new ArrayList<>();
            List<String> photos = new ArrayList<>();
            List<byte[]> pictures = new ArrayList<>();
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
                public void words(String player, String text, byte[] look) {
                    if (text.equals(Groups.OVER)) got.add(Groups.open(look, new UUID(0, 0), new UUID(0, 1)));
                    else if (text.equals(Groups.PHOTO + talk.group.id)) pictures.add(look);
                }

                @Override
                public void got(String player, String id, Media.Shot shot, byte[] what) {
                    photos.add(id);
                }

                @Override
                public void over(String player, String id, boolean fine) {
                }
            });
            int[] at = {0};
            // Now there's room for the picture of the group, and Kai's phone asks for it.
            there.tell("Test", Groups.OVER, Groups.pack(new Letter(Letter.newId(), 0, new UUID(0, 0), new UUID(0, 0), Letter.Kind.GROUP, "", null, null, List.of(), new Letter.Group(first.group().id(), "", 1, List.of()), null, GroupPhotos.ASKS)));
            scene.until("Kai has it", () -> {
                while (at[0] < scene.server.passed.size()) there.hear("Test", scene.server.passed.get(at[0]++));
                return !pictures.isEmpty();
            });
            assertEquals(talk.group.photo, GroupPhotos.id(pictures.getFirst()));
            // And one that Kai has chosen comes the same way.
            byte[] theirs = picture(scene, "theirs", "jpg", 150);
            there.tell("Test", Groups.OVER, Groups.pack(new Letter(Letter.newId(), 0, new UUID(0, 0), new UUID(0, 0), Letter.Kind.GROUP, "", null, null, List.of(), new Letter.Group(first.group().id(), "", 20, first.group().members(), GroupPhotos.id(theirs)))));
            there.tell("Test", Groups.PHOTO + talk.group.id, theirs);
            scene.until("the one from Kai", () -> GroupPhotos.id(theirs).equals(talk.group.photo) && Boolean.TRUE.equals(talk.group.there));
            assertEquals("Kai changed the group photo", notes(talk).getLast());
            chats.send(talk, "server has oPhone now", null);
            Path file = MessagesTest.photo(scene.shots.folder, "spawn.jpg", 900, 700);
            chats.send(talk, file);
            scene.until("a photo for the group", () -> {
                while (at[0] < scene.server.passed.size()) there.hear("Test", scene.server.passed.get(at[0]++));
                there.tick();
                return !photos.isEmpty() && got.stream().anyMatch(one -> one.kind() == Letter.Kind.COMING);
            });
            assertTrue(got.stream().anyMatch(one -> one.text().equals("server has oPhone now")));
            String id = got.stream().filter(one -> one.kind() == Letter.Kind.COMING).findFirst().orElseThrow().id();
            assertTrue(photos.contains(id));
            // One from Kai lands in the group and not in the conversation with Kai.
            String next = Letter.newId();
            byte[] picture = Files.readAllBytes(file);
            there.tell("Test", Groups.OVER, Groups.pack(new Letter(next, 0, new UUID(0, 0), new UUID(0, 0), Letter.Kind.COMING, "", null, null, List.of(), new Letter.Group(first.group().id(), "", 1, List.of()))));
            there.send("Test", next, picture, talk.lines.getLast().shot, new byte[0]);
            int count = talk.lines.size();
            scene.until("it's in the group", () -> {
                there.tick();
                return talk.lines.size() == count + 1 && talk.lines.getLast().shot != null;
            });
            assertTrue(chats.talk("Kai").lines.isEmpty());
        }
    }

    /** Whatever comes in, nothing breaks. */
    @Test
    void nonsense() {
        Random random = new Random(4);
        UUID nobody = new UUID(0, 0);
        List<Letter.Member> many = new ArrayList<>();
        for (int i = 0; i < Letter.Group.MOST; i++) many.add(new Letter.Member(UUID.randomUUID(), "Player_Number_" + (char) ('a' + i)));
        Letter whole = new Letter(Letter.newId(), 0, nobody, nobody, Letter.Kind.TEXT, "a long one ".repeat(20).strip(), null, null, List.of(), new Letter.Group(Letter.newId(), "All of us", 3, many, Letter.newId()));
        byte[] packed = Groups.pack(whole);
        Letter back = Groups.open(packed, nobody, nobody);
        assertNotNull(back);
        assertEquals(whole.group(), back.group());
        assertEquals(whole.text(), back.text());
        Slips slips = new Slips(Groups.WORD, 12);
        List<String> texts = slips.cut(packed);
        assertFalse(texts.isEmpty(), "even the largest group fits");
        byte[] all = null;
        for (String text : texts) all = slips.add("Kai", text);
        assertArrayEquals(packed, all);
        assertNull(slips.add("Kai", "[oPhone] Group 3/2 (abc)"));
        assertNull(slips.add("Kai", "[oPhone] Group 1/99 (abc)"));
        assertFalse(slips.is("[oPhone] Group hello"));
        for (int i = 0; i < 4000; i++) {
            byte[] broken = i % 2 == 0 ? packed.clone() : new byte[random.nextInt(200)];
            if (i % 2 == 0) for (int j = 0; j <= random.nextInt(4); j++) broken[random.nextInt(broken.length)] = (byte) random.nextInt();
            else random.nextBytes(broken);
            Groups.open(broken, nobody, nobody);
        }
    }
}
