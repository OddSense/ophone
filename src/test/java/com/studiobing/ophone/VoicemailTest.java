package com.studiobing.ophone;

import com.studiobing.ophone.MessagesTest.Scene;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.far.Side;
import net.minecraft.client.MinecraftClient;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Voicemail, from both sides: whoever calls and nobody picks up, and whoever finds it on their phone afterwards. */
class VoicemailTest {
    /** Where the button to hang up is, and the one with the number sign. */
    private static final double DOWN = 130, LEFT = -13, HASH = 13;

    private static Voices.Take take(Phone phone, double seconds) throws Exception {
        Path file = phone.settings.folder().resolve("said " + Letter.newId() + ".wav");
        Packed.write(file, VoiceNotesTest.words(seconds));
        return new Voices.Take(file, VoiceNotesTest.waves(seconds), seconds, true);
    }

    /** One of them says no. */
    private static void declined(Pair pair) throws Exception {
        pair.until("the last one's over", () -> pair.phone.calls.state() == Calls.State.NONE && pair.kai.phone.calls.state() == Calls.State.NONE);
        pair.phone.call("Kai");
        pair.until("it rings", () -> pair.kai.phone.calls.state() == Calls.State.RINGING);
        assertFalse(pair.phone.beep.on());
        pair.kai.phone.calls.hangUp();
        pair.until("nobody has picked up", () -> pair.phone.beep.on());
    }

    /** Two phones on the same server. */
    @Test
    void here() throws Exception {
        try (Pair pair = new Pair("voicemail")) {
            Phone phone = pair.phone, there = pair.kai.phone;
            Beep beep = phone.beep;
            declined(pair);
            assertEquals(Beep.State.ASKS, beep.state());
            pair.pause(500);
            pair.shots.take("asks");
            assertEquals(0, pair.me.talk.opened);
            phone.answer(false);
            pair.until("that's all", () -> !beep.on());

            declined(pair);
            phone.answer(true);
            pair.until("the usual words", () -> beep.state() == Beep.State.GREETS);
            assertFalse(beep.own());
            pair.pause(300);
            pair.shots.take("greeting");
            pair.shots.large("greeting");
            pair.until("the beep", () -> beep.state() == Beep.State.BEEPS);
            assertEquals(0, pair.me.talk.opened, "nobody listens before it");
            pair.until("and then it records", () -> beep.state() == Beep.State.RECORDS && pair.me.talk.ear != null);
            assertTrue(phone.hears());
            pair.talks(3.4);
            pair.shots.take("records");
            pair.shots.large("records");
            // Somewhere else on the phone it's in the island, and it goes on.
            phone.home();
            pair.talks(1.6);
            assertEquals(Beep.State.RECORDS, beep.state());
            pair.shots.take("in the island");
            phone.island.show();
            pair.talks(0.8);
            pair.shots.take("the island, open");
            phone.open(App.CALLS);
            pair.talks(0.6);
            pair.finger.click(Canvas.MIDDLE + HASH, DOWN);
            assertEquals(Beep.State.OVER, beep.state());
            assertEquals("message_sent", beep.reason());
            assertNull(pair.me.talk.ear);
            pair.pause(200);
            pair.shots.take("sent");
            pair.until("Kai has it", () -> there.voicemail.all().size() == 1 && there.voicemail.all().getFirst().shot.file != null);
            Voicemail.Mail mail = there.voicemail.all().getFirst();
            assertEquals("Alex", mail.name);
            assertEquals(6.4, Tape.read(there.voicemail.file(mail)).seconds(), 1.2);
            assertEquals(1, there.voicemail.unheard());
            assertTrue(there.notices.all().stream().anyMatch(one -> one.app() == App.CALLS && one.text().equals("Voicemail") && one.title().equals("Alex")));
            assertTrue(there.chats.talk("Alex").lines.isEmpty(), "it's no message");
            pair.until("nothing's left here", () -> phone.settings.folder().resolve("voicemail").toFile().list() == null || phone.settings.folder().resolve("voicemail").toFile().list().length == 0);

            // Nobody says anything, so nothing's sent.
            declined(pair);
            pair.until("the usual words", () -> beep.state() == Beep.State.GREETS);
            assertTrue(phone.page().hears("#"));
            pair.until("it records", () -> beep.state() == Beep.State.RECORDS);
            pair.me.talk.say(0.5, true);
            pair.pause(300);
            pair.finger.click(Canvas.MIDDLE + LEFT, DOWN);
            assertEquals("no_message", beep.reason());
            pair.pause(200);
            pair.shots.take("nothing");
            pair.until("that's all", () -> !beep.on());
            pair.ticks(60);
            assertEquals(1, there.voicemail.all().size());

            // With Kai's own words before it.
            there.voicemail.greet(take(there, 4));
            pair.until("Kai has a greeting", () -> there.voicemail.greeting() != null);
            declined(pair);
            pair.until("it's here and plays", () -> beep.state() == Beep.State.GREETS && phone.voices.player.at() > 1.2);
            assertTrue(beep.own());
            pair.shots.take("Kai's own");
            pair.shots.large("own");
            pair.until("to the end", () -> beep.state() == Beep.State.BEEPS);
            pair.until("it records", () -> beep.state() == Beep.State.RECORDS);
            pair.talks(1.2);
            // Hanging up is enough, and so is putting the phone away.
            pair.finger.click(Canvas.MIDDLE + LEFT, DOWN);
            assertEquals("message_sent", beep.reason());
            pair.until("the second one", () -> there.voicemail.all().size() == 2);

            // Whoever hangs up before anything's said only has called.
            pair.until("that's over", () -> !beep.on());
            pair.until("the line's free", () -> phone.calls.state() == Calls.State.NONE);
            phone.call("Kai");
            pair.until("it rings", () -> there.calls.state() == Calls.State.RINGING);
            phone.calls.hangUp();
            pair.pause(300);
            assertFalse(beep.on());

            there.look().voicemail = false;
            declined(pair);
            pair.until("Kai has none", () -> beep.state() == Beep.State.OVER);
            assertEquals("no_voicemail", beep.reason());
            pair.pause(200);
            pair.shots.take("no voicemail");
            pair.until("that's all", () -> !beep.on());
            // A phone that says one thing and takes another anyway.
            phone.voicemail.send("Kai", take(phone, 2));
            pair.pause(1500);
            assertEquals(2, there.voicemail.all().size());
            there.look().voicemail = true;

            // Nobody picks up at all.
            pair.until("the line's free", () -> phone.calls.state() == Calls.State.NONE && there.calls.state() == Calls.State.NONE);
            phone.call("Kai");
            pair.until("it rings", () -> there.calls.state() == Calls.State.RINGING);
            for (int i = 0; i < 2000 && !beep.on(); i++) pair.ticks(1);
            assertTrue(beep.on(), "after a while it's over");
            beep.hangUp();
            // And the other way around: Kai calls while something's said.
            pair.until("the line's free", () -> phone.calls.state() == Calls.State.NONE && there.calls.state() == Calls.State.NONE);
            beep.begin("Kai");
            assertTrue(beep.on());
            there.call("Alex");
            pair.until("a call is more important", () -> phone.calls.state() == Calls.State.RINGING);
            pair.ticks(2);
            assertFalse(beep.on());
            there.calls.hangUp();
            pair.ticks(5);

            // Groups have none, and neither has anybody without a phone.
            beep.begin(Groups.MARK + Letter.newId());
            assertFalse(beep.on());
            pair.kai.here = pair.me.here = false;
            beep.begin("Kai");
            assertFalse(beep.on());
        }
    }

    private static Media.Shot shot(int seconds, double length) {
        Media.Shot shot = new Media.Shot();
        shot.speech = Media.Speech.MAIL;
        shot.wide = shot.high = 1;
        shot.seconds = seconds;
        shot.look = java.util.Base64.getEncoder().encodeToString(VoiceNotesTest.waves(length));
        return shot;
    }

    private static void leave(Phone phone, String from, double seconds) {
        short[] sound = VoiceNotesTest.words(seconds);
        assertTrue(phone.voicemail.takes(from, Letter.newId(), shot((int) Math.round(seconds), seconds), Packed.pack(sound, sound.length)));
    }

    /** The list of them, as it's used. */
    @Test
    void list() throws Exception {
        try (Pair pair = new Pair("voicemail-list")) {
            Phone phone = pair.phone;
            Finger finger = pair.finger;
            Voicemail voicemail = phone.voicemail;
            finger.icon(App.CALLS);
            pair.pause(800);
            float tab = Canvas.MIDDLE + 12.5F, bar = Canvas.END - 7;
            finger.click(tab, bar);
            pair.pause(300);
            pair.shots.take("none");
            for (String name : List.of("Kai", "Noor", "Zuri", "Efe", "Milo")) phone.contacts.add(UUID.nameUUIDFromBytes(name.getBytes()), name);
            Object[][] all = {{"Noor", 12.0, 60 * 24 * 40}, {"Efe", 44.0, 60 * 24 * 3}, {"Milo", 71.0, 60 * 26}, {"Zuri", 9.0, 180}, {"Kai", 23.0, 6}};
            for (Object[] one : all) {
                leave(phone, (String) one[0], (double) one[1]);
                voicemail.all().stream().filter(mail -> mail.name.equals(one[0])).findFirst().orElseThrow().time -= (int) one[2] * 60_000L;
            }
            pair.until("they're all here", () -> voicemail.all().stream().allMatch(mail -> mail.shot.file != null));
            for (String name : List.of("Noor", "Milo")) voicemail.heard(voicemail.all().stream().filter(mail -> mail.name.equals(name)).findFirst().orElseThrow());
            assertEquals(3, voicemail.unheard());
            assertNull(phone.notices.banner(), "it can be seen right there");
            pair.pause(300);
            pair.shots.take("list");
            pair.shots.large("dark");
            Voicemail.Mail kai = voicemail.all().getFirst(), zuri = voicemail.all().get(1);
            VoiceNotesTest.Knows knows = new VoiceNotesTest.Knows("Hey, it's Kai. The bridge is finished, but we still need two stacks of lanterns. Call me back when the server's up again.");
            float row = Canvas.LARGE + 7.7F;
            finger.click(Canvas.MIDDLE, row);
            pair.pause(500);
            pair.shots.take("open");
            pair.shots.large("open");
            assertFalse(kai.shot.heard, "looking at it isn't listening");
            phone.voices.ear = knows;
            pair.until("what it says", () -> kai.shot.said != null);
            assertNull(zuri.shot.said, "only the one that's open");
            pair.pause(300);
            pair.shots.take("words");
            MailView view = (MailView) get(phone.page(), "mail");
            assertTrue(view.play());
            pair.until("it plays", () -> phone.voices.player.at() > 3);
            assertTrue(kai.shot.heard);
            assertEquals(2, voicemail.unheard());
            pair.shots.take("plays");
            pair.shots.large("plays");
            phone.look().dark = !phone.look().dark;
            pair.pause(100);
            pair.shots.take("light");
            pair.shots.large("light");
            Slider slider = (Slider) get(view, "slider");
            float y = (float) get(slider, "y"), x = (float) get(slider, "x"), wide = (float) get(slider, "wide");
            double at = phone.voices.player.at();
            finger.drag(x + wide * at / 23, y, x + wide * 0.8, y, 60);
            assertEquals(0.8 * 23, phone.voices.player.at(), 1);
            assertTrue(phone.voices.player.playing(), "it goes on from there");
            pair.pause(200);
            pair.shots.take("further");
            finger.click(Canvas.MIDDLE, row);
            assertFalse(phone.voices.player.playing());
            pair.pause(300);

            // Away with one, and back again.
            finger.drag(Canvas.RIGHT - 8, row + 15.4, Canvas.RIGHT - 26, row + 15.4, 0);
            pair.pause(200);
            pair.shots.take("swiped");
            finger.click(Canvas.RIGHT - 6, row + 15.4);
            assertEquals(4, voicemail.all().size());
            assertEquals(zuri, voicemail.deleted().getFirst());
            pair.pause(200);
            pair.shots.take("deleted");
            finger.click(Canvas.MIDDLE, Canvas.LARGE + 4 * 15.4 + 6);
            pair.pause(300);
            finger.click(Canvas.MIDDLE, Canvas.LIST + 8);
            pair.pause(400);
            pair.shots.take("recently deleted");
            pair.shots.large("bin");
            voicemail.recover(zuri);
            assertEquals(5, voicemail.all().size());
            Path file = voicemail.file(zuri);
            voicemail.delete(zuri);
            pair.pause(200);
            finger.click(Canvas.RIGHT - 8, Canvas.TOP + 6);
            pair.pause(400);
            pair.shots.take("sure");
            assertTrue(((CallsPage) phone.page()).back());
            pair.pause(300);
            voicemail.clear();
            pair.until("it's really gone", () -> !Files.exists(file));
            assertTrue(voicemail.deleted().isEmpty());
            pair.pause(100);
            ((CallsPage) phone.page()).back();
            pair.pause(300);

            // Everything's still there the next time.
            pair.until("it's written", () -> {
                Voicemail again = new Voicemail(phone, phone.settings.folder().resolve("voicemail.json"), phone.settings.folder().resolve("voicemail"));
                return again.all().size() == 4 && again.deleted().isEmpty() && again.all().getFirst().shot.heard;
            });

            // What others hear.
            finger.click(Canvas.RIGHT - 10, Canvas.TOP + 6);
            pair.pause(500);
            pair.shots.take("greeting");
            pair.shots.large("greeting");
            phone.look().greets = true;
            phone.look().speaksCalls = true;
            pair.pause(100);
            pair.shots.take("custom");
            float record = Canvas.RIGHT - 4 - 6.4F;
            Beside spot = new Beside(finger, record);
            spot.press();
            assertTrue(phone.voices.recorder.records());
            pair.talks(3);
            pair.shots.take("records a greeting");
            spot.press();
            pair.until("it's the new one", () -> voicemail.greeting() != null);
            pair.pause(200);
            pair.shots.take("own greeting");
            pair.shots.large("custom");
            phone.look().dark = !phone.look().dark;
            pair.pause(100);
            pair.shots.take("own greeting, dark");
            Path first = voicemail.media.file(voicemail.greeting().file);
            spot.press();
            pair.talks(1);
            phone.look().voicemail = false;
            phone.voices.stop();
            pair.until("only the last one's kept", () -> !Files.exists(first));
            pair.pause(200);
            pair.shots.take("off");
        }
    }

    /** The button for a greeting, wherever it is. */
    private record Beside(Finger finger, float x) {
        void press() throws Exception {
            finger.click(x, 119);
        }
    }

    static Object get(Object from, String field) throws Exception {
        var found = from.getClass().getDeclaredField(field);
        found.setAccessible(true);
        return found.get(from);
    }

    /** Who may leave how much. */
    @Test
    void limits() throws Exception {
        try (Pair pair = new Pair("voicemail-limits")) {
            Phone phone = pair.phone;
            Voicemail voicemail = phone.voicemail;
            for (int i = 0; i < 6; i++) leave(phone, "Stranger", 1);
            assertEquals(Voicemail.UNKNOWN_SOON, voicemail.all().size(), "somebody unknown");
            assertEquals(3, voicemail.unheard());
            phone.look().unknownCalls = false;
            assertEquals(0, voicemail.unheard(), "only in the list");
            leave(phone, "Another", 1);
            pair.until("it's here", () -> voicemail.all().getFirst().shot.file != null);
            pair.pause(300);
            assertTrue(phone.notices.all().stream().noneMatch(one -> one.title().equals("Another")));
            phone.look().unknownCalls = true;
            for (Voicemail.Mail mail : voicemail.all()) mail.time -= 2 * 60 * 60_000L;
            for (int i = 0; i < 6; i++) leave(phone, "Stranger", 1);
            assertEquals(Voicemail.UNKNOWN + 1, voicemail.all().size(), "also not much later");

            for (int i = 0; i < 12; i++) leave(phone, "Kai", 1);
            assertEquals(Voicemail.SOON, voicemail.all().stream().filter(mail -> mail.name.equals("Kai")).count());
            // The same one twice, one for something else, and one that's nothing.
            int count = voicemail.all().size();
            for (Voicemail.Mail mail : voicemail.all()) mail.time -= 2 * 60 * 60_000L;
            String id = Letter.newId();
            byte[] packed = Packed.pack(VoiceNotesTest.words(1), Packed.RATE);
            for (int i = 0; i < 2; i++) voicemail.takes("Kai", id, shot(1, 1), packed);
            assertEquals(count + 1, voicemail.all().size());
            byte[] noise = new byte[3000];
            new Random(5).nextBytes(noise);
            voicemail.takes("Kai", Letter.newId(), shot(1, 1), noise);
            pair.until("nothing was in it", () -> voicemail.all().size() == count + 1 && voicemail.all().stream().allMatch(mail -> mail.shot.file != null));
            byte[] long_ = Packed.pack(new short[Packed.RATE * 200], Packed.RATE * 200);
            voicemail.takes("Kai", Letter.newId(), shot(1, 1), long_);
            pair.until("too long", () -> voicemail.all().size() == count + 1);
            Media.Shot note = shot(1, 1);
            note.speech = Media.Speech.NOTE;
            assertFalse(voicemail.takes("Kai", Letter.newId(), note, packed));

            // The blocked ones never get that far.
            phone.contacts.block(phone.contacts.of("Kai") == null ? null : contact(phone, "Kai"), true);
            phone.chats.handoff.hear("Kai", new byte[]{5});
            pair.kai.phone.voicemail.send("Alex", take(pair.kai.phone, 2));
            pair.pause(1500);
            assertEquals(count + 1, voicemail.all().size());
        }
    }

    private static Contacts.Contact contact(Phone phone, String name) throws Exception {
        return ((java.util.Map<String, Contacts.Contact>) get(phone.contacts, "names")).get(name);
    }

    /** From and to somebody who's somewhere else, also while this phone is off. */
    @Test
    void anywhere() throws Exception {
        try (Scene scene = new Scene("voicemail-far"); Side milo = scene.friend("Milo")) {
            Phone phone = scene.phone;
            MemosTest.Talk talks = new MemosTest.Talk();
            phone.voices.recorder.microphone = phone.memos.recorder.microphone = talks;
            phone.music.speaker = new MusicTest.Quiet();
            phone.look().speaksCalls = true;
            Beep beep = phone.beep;
            // Left before this phone is on.
            milo.far.parcel(scene.account.id(), VoiceNotesTest.packed(scene.shots.folder, "early", 8), Letter.Parcel.Sort.VOICEMAIL, 1, 1, 8, VoiceNotesTest.waves(8));
            Thread.sleep(1500);
            assertTrue(phone.voicemail.all().isEmpty());
            scene.on();
            scene.until("it was kept", () -> phone.voicemail.all().size() == 1 && phone.voicemail.all().getFirst().shot.file != null);
            phone.voicemail.tick(MinecraftClient.getInstance());
            assertEquals("Milo", phone.voicemail.all().getFirst().name);
            assertTrue(phone.chats.talk("Milo").lines.isEmpty());
            assertEquals(1, phone.voicemail.unheard());

            // One that can't be opened, and one that's far too large.
            byte[] noise = new byte[5000];
            new Random(2).nextBytes(noise);
            milo.far.parcel(scene.account.id(), Files.write(scene.shots.folder.resolve("noise"), noise), Letter.Parcel.Sort.VOICEMAIL, 1, 1, 8, VoiceNotesTest.waves(8));
            milo.far.parcel(scene.account.id(), Files.write(scene.shots.folder.resolve("large"), new byte[Packed.most(Packed.MAIL) + 5000]), Letter.Parcel.Sort.VOICEMAIL, 1, 1, 8, VoiceNotesTest.waves(8));
            milo.far.parcel(scene.account.id(), VoiceNotesTest.packed(scene.shots.folder, "greet", 2), Letter.Parcel.Sort.GREETING, 1, 1, 2, VoiceNotesTest.waves(2), Letter.newId());
            milo.far.text(scene.account.id(), "hi", null);
            scene.until("the text after them", () -> !phone.chats.talk("Milo").lines.isEmpty());
            scene.finger.pause(800);
            scene.until("they've been looked at", () -> phone.voicemail.all().stream().allMatch(mail -> mail.shot.file != null || mail.shot.gone));
            assertEquals(1, phone.voicemail.all().stream().filter(mail -> mail.shot.file != null).count());
            assertTrue(phone.voicemail.all().size() <= 2);

            // This player calls, and Milo's phone doesn't say anything to it.
            phone.open(App.CALLS);
            beep.begin("Milo");
            assertEquals(Beep.State.WAITS, beep.state());
            until(scene, "the usual words", () -> beep.state() == Beep.State.GREETS);
            assertFalse(beep.own());
            until(scene, "it records", () -> beep.state() == Beep.State.RECORDS);
            talks.say(3);
            beep.hash();
            assertEquals("message_sent", beep.reason());
            until(scene, "Milo has it", () -> milo.letters.stream().anyMatch(one -> one.kind() == Letter.Kind.PARCEL));
            Letter came = milo.letters.stream().filter(one -> one.kind() == Letter.Kind.PARCEL).findFirst().orElseThrow();
            assertEquals(Letter.Parcel.Sort.VOICEMAIL, came.parcel().sort());
            Path to = scene.shots.folder.resolve("came");
            boolean[] fine = {false};
            milo.far.fetch(came, to, yes -> fine[0] = yes);
            until(scene, "and can open it", () -> fine[0]);
            assertEquals(3 * Packed.RATE, Packed.open(Files.readAllBytes(to), Packed.MAIL).length, 100);
            assertTrue(milo.letters.stream().anyMatch(one -> one.kind() == Letter.Kind.SIGN && one.text().equals("voicemail ?")));

            // With Milo's own words.
            until(scene, "that's over", () -> !beep.on());
            beep.begin("Milo");
            String own = Letter.newId();
            milo.far.sign(scene.account.id(), "voicemail own " + own);
            milo.far.parcel(scene.account.id(), VoiceNotesTest.packed(scene.shots.folder, "own", 3), Letter.Parcel.Sort.GREETING, 1, 1, 3, VoiceNotesTest.waves(3), own);
            until(scene, "they play", () -> beep.own() && phone.voices.player.at() > 0.5);
            beep.hangUp();
            assertFalse(beep.on() || phone.voices.player.playing());
            // The next time they're here already.
            beep.begin("Milo");
            milo.far.sign(scene.account.id(), "voicemail own " + own);
            until(scene, "at once", () -> beep.own());
            beep.hangUp();

            // And Milo asks for this player's.
            milo.far.sign(scene.account.id(), "voicemail ?");
            until(scene, "the usual one", () -> milo.letters.stream().anyMatch(one -> one.kind() == Letter.Kind.SIGN && one.text().equals("voicemail default")));
            phone.voicemail.greet(take(phone, 2));
            until(scene, "a new one", () -> phone.voicemail.greeting() != null);
            Thread.sleep(1600);
            milo.far.sign(scene.account.id(), "voicemail ?");
            String number = phone.voicemail.greeting().file.replace(".wav", "");
            until(scene, "its number", () -> milo.letters.stream().anyMatch(one -> one.kind() == Letter.Kind.SIGN && one.text().equals("voicemail own " + number)));
            until(scene, "and the sound", () -> milo.letters.stream().anyMatch(one -> one.kind() == Letter.Kind.PARCEL && one.parcel().sort() == Letter.Parcel.Sort.GREETING && number.equals(one.about())));
            assertNotNull(phone.voicemail.greeting(), "it's still here afterwards");
            assertTrue(Files.exists(phone.voicemail.media.file(phone.voicemail.greeting().file)));
        }
    }

    private static long ticked;

    private static void until(Scene scene, String what, java.util.function.BooleanSupplier done) throws Exception {
        scene.until(what, () -> {
            long now = System.nanoTime();
            if (now - ticked > 50_000_000) {
                ticked = now;
                scene.phone.voices.tick(true, false, 1);
                scene.phone.beep.tick(true);
                scene.phone.voicemail.tick(MinecraftClient.getInstance());
            }
            return done.getAsBoolean();
        });
    }

    /** Broken files on the disk, and what Siri does with all of this. */
    @Test
    void asks() throws Exception {
        Path folder = Files.createTempDirectory("voicemail");
        try (Pair pair = new Pair("voicemail-siri")) {
            Phone phone = pair.phone;
            for (String what : new String[]{"", "[]", "{\"mails\":null}", "{\"mails\":[null,{}],\"going\":{\"a\":null},\"greeting\":{}}", "{\"mails\":[{\"id\":\"a\",\"name\":\"Kai\",\"shot\":{\"speech\":\"MAIL\",\"file\":\"../../ophone.json\"}}]}", "{\"greeting\":{\"speech\":\"GREETING\",\"file\":\"/etc/hosts\"}}"}) {
                Path file = Files.writeString(folder.resolve("voicemail.json"), what);
                Voicemail some = new Voicemail(phone, file, folder.resolve("voicemail"));
                assertTrue(some.all().isEmpty(), what);
                assertNull(some.greeting(), what);
                some.tick(MinecraftClient.getInstance());
            }
            phone.siri.voice = new Siri.Voice() {
                @Override
                public void say(String text, float loud) {
                }

                @Override
                public void hush() {
                }
            };
            phone.look().meetsSiri = phone.look().speaksMessages = true;
            phone.look().siri = false;
            phone.siri.ask("Play my voicemail");
            assertEquals("No voicemail.", phone.siri.text());
            phone.siri.stop();
            leave(phone, "Kai", 5);
            pair.until("it's here", () -> phone.voicemail.all().getFirst().shot.file != null);
            phone.siri.ask("Hey, play my voicemail");
            phone.siri.stop();
            phone.siri.ask("Play my voicemail.");
            pair.until("it plays", () -> phone.voices.player.playing());
            assertEquals(App.CALLS, phone.page().app);
            assertTrue(phone.voicemail.all().getFirst().shot.heard);
            pair.pause(400);
            pair.shots.take("Siri plays it");
            phone.siri.ask("send a voice message to Kai");
            pair.until("it records", () -> phone.voices.recorder.records());
            assertEquals(App.MESSAGES, phone.page().app);
            assertFalse(phone.voices.player.playing());
            pair.talks(1);
            pair.shots.take("Siri begins one");
            phone.voices.drop();
        }
    }

    /** The same on narrow, wide and old ones, and on the one that opens. */
    @Test
    void models() throws Exception {
        try (Pair pair = new Pair("voice-models")) {
            Phone phone = pair.phone;
            phone.look().speaksMessages = phone.look().speaksCalls = true;
            phone.voices.ear = new VoiceNotesTest.Knows("Meet me at the harbor before the storm.");
            for (String name : List.of("Noor", "Kai")) leave(phone, name, 14);
            Media.Shot note = shot(6, 6);
            note.speech = Media.Speech.NOTE;
            pair.kai.phone.chats.handoff.send("Alex", Letter.newId(), Packed.pack(VoiceNotesTest.words(6), 6 * Packed.RATE), note, VoiceNotesTest.waves(6));
            pair.until("everything's here", () -> phone.voicemail.all().stream().allMatch(mail -> mail.shot.file != null) && !pair.me.talk().lines.isEmpty() && pair.me.last().shot.file != null);
            for (Handset what : new Handset[]{Handset.SIX_S, Handset.ORIGINAL, Handset.DUO, Handset.DUO}) {
                boolean opened = phone.look().handset == Handset.DUO;
                String name = what.name().toLowerCase(java.util.Locale.ROOT) + (opened ? ", open" : "");
                phone.become(what);
                phone.look().opened = opened;
                pair.pause(900);
                phone.open(App.CALLS);
                pair.pause(500);
                assertTrue(((CallsPage) phone.page()).listen());
                pair.pause(700);
                pair.shots.take(name + ", voicemail");
                phone.beep.begin("Kai");
                pair.until("the usual words", () -> phone.beep.state() == Beep.State.GREETS);
                pair.shots.take(name + ", greeting");
                phone.beep.hash();
                pair.until("it records", () -> phone.beep.state() == Beep.State.RECORDS);
                pair.talks(1);
                pair.shots.take(name + ", message");
                phone.beep.hash();
                phone.beep.hangUp();
                assertFalse(phone.beep.on());
                phone.talk("Kai");
                pair.pause(500);
                ((MessagesPage) phone.page()).speak();
                pair.talks(1);
                pair.shots.take(name + ", voice message");
                phone.voices.stop();
                pair.pause(100);
                pair.finger.click(Canvas.X + 8.5, Canvas.END - 7);
            }
            phone.look().opened = false;
            phone.become(Handset.PRO_16);
            pair.pause(300);
        }
    }
}
