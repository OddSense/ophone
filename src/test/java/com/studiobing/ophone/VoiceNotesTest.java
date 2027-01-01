package com.studiobing.ophone;

import com.studiobing.ophone.MessagesTest.Scene;
import com.studiobing.ophone.far.Far;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.far.Side;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Voice messages: what they're made of, how they're recorded and heard, and every way they get to somebody. */
class VoiceNotesTest {
    /** Where the button for them is, which is also the one that stops and the one that sends. */
    static final double BUTTON = -8.5, LOW = -7;

    /** Something like talking, as another phone would have it. */
    static short[] words(double seconds) {
        short[] all = new short[(int) (seconds * Packed.RATE)];
        for (int i = 0; i < all.length; i++) all[i] = MemosTest.Talk.word(i, Packed.RATE);
        return all;
    }

    static Path packed(Path folder, String name, double seconds) throws Exception {
        short[] sound = words(seconds);
        return Files.write(folder.resolve(name), Packed.pack(sound, sound.length));
    }

    static byte[] waves(double seconds) {
        return Packed.waves(Packed.levels(words(seconds)));
    }

    /** Something that always understands the same, and never anything real. */
    static final class Knows implements Voices.Ear {
        final List<Integer> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        volatile boolean there = true;
        final String says;

        Knows(String says) {
            this.says = says;
        }

        @Override
        public boolean there() {
            return there;
        }

        @Override
        public String hear(float[] sound) {
            asked.add(sound.length);
            return says;
        }
    }

    // ---------------------------------------------------------------- the sound itself

    @Test
    void packs() {
        for (int count : new int[]{1, 2, 3, 1023, 1024, 1025, 1026, 2048, 40_001}) {
            short[] sound = java.util.Arrays.copyOf(words(3), count);
            byte[] packed = Packed.pack(sound, count);
            assertEquals(Packed.size(count), packed.length, count + " samples");
            short[] back = Packed.open(packed, 5);
            assertNotNull(back, count + " samples");
            assertEquals(count, back.length);
        }
        short[] sound = words(60);
        byte[] packed = Packed.pack(sound, sound.length);
        assertTrue(packed.length < 500_000, packed.length + " bytes for a minute");
        short[] back = Packed.open(packed, Packed.NOTE);
        double loud = 0, off = 0;
        for (int i = 0; i < sound.length; i++) {
            loud += (double) sound[i] * sound[i];
            off += Math.pow(sound[i] - back[i], 2);
        }
        double clean = 10 * Math.log10(loud / off);
        System.out.printf("VOICE %d bytes for a minute, the rest is %.1f dB below the voice%n", packed.length, clean);
        assertTrue(clean > 22, "it hisses: " + clean);
        // The loudest there can be doesn't turn over.
        short[] hard = new short[8000];
        for (int i = 0; i < hard.length; i++) hard[i] = i / 40 % 2 == 0 ? Short.MAX_VALUE : Short.MIN_VALUE;
        short[] still = Packed.open(Packed.pack(hard, hard.length), 1);
        int wrong = 0;
        for (int i = 0; i < hard.length; i++) if (Math.abs(hard[i] - still[i]) > 40_000 && i % 40 > 12) wrong++;
        assertEquals(0, wrong);
        assertFalse(Packed.says(Packed.levels(new short[Packed.RATE * 5])));
        assertTrue(Packed.says(Packed.levels(words(2))));
        short[] click = new short[Packed.RATE * 5];
        for (int i = 0; i < 300; i++) click[40_000 + i] = 20_000;
        assertFalse(Packed.says(Packed.levels(click)), "a click is nothing anybody has said");
    }

    /** Whatever another phone sends, it's either right or nothing. */
    @Test
    void broken() {
        Random random = new Random(7);
        short[] sound = words(2);
        byte[] packed = Packed.pack(sound, sound.length);
        for (int i = 0; i < 3000; i++) {
            byte[] some = new byte[random.nextInt(3000)];
            random.nextBytes(some);
            assertNull(Packed.open(some, 300));
            byte[] one = packed.clone();
            one[random.nextInt(i % 2 == 0 ? 40 : one.length)] = (byte) random.nextInt();
            short[] back = Packed.open(one, 300);
            // The last byte has room for one more.
            if (back != null) assertEquals(sound.length, back.length, 1);
        }
        assertNull(Packed.open(new byte[0], 300));
        for (int cut : new int[]{1, 7, 8, 500, packed.length - 1}) assertNull(Packed.open(java.util.Arrays.copyOf(packed, cut), 300));
        assertNull(Packed.open(java.util.Arrays.copyOf(packed, packed.length + 1), 300));
        // One that says it's longer than anything could be.
        for (int count : new int[]{0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE}) assertNull(Packed.open(ByteBuffer.wrap(packed.clone()).putInt(4, count).array(), 300));
        short[] nothing = new short[Packed.RATE * 122];
        assertNull(Packed.open(Packed.pack(nothing, nothing.length), Packed.MAIL), "too long for that");
        assertNotNull(Packed.open(Packed.pack(nothing, nothing.length), Packed.NOTE));
        assertTrue(Packed.most(Packed.NOTE) < 2_600_000);
    }

    // ---------------------------------------------------------------- on the same server

    /** From the first question to a conversation of them, between two phones. */
    @Test
    void here() throws Exception {
        try (Pair pair = new Pair("voice")) {
            Phone phone = pair.phone;
            Finger finger = pair.finger;
            Pair.One me = pair.me, kai = pair.kai;
            Chats.Talk talk = me.talk();
            double x = Canvas.RIGHT + BUTTON, y = Canvas.END + LOW;
            phone.open(App.MESSAGES);
            ((MessagesPage) phone.page()).show("Kai");
            pair.pause(700);
            pair.shots.take("empty field");
            finger.click(x, y);
            assertNotNull(phone.question(), "it asks first");
            assertEquals(0, me.talk.opened);
            pair.pause(200);
            pair.shots.take("asks");
            phone.answer(false);
            assertFalse(phone.voices.recorder.on());
            assertEquals(0, me.talk.opened, "nobody listens after a no");
            finger.click(x, y);
            assertNotNull(phone.question());
            phone.answer(true);
            assertTrue(phone.voices.recorder.records() && phone.hears());
            pair.talks(3.2);
            pair.shots.take("records");
            pair.shots.large("records");
            finger.click(x, y);
            assertFalse(phone.voices.recorder.on() || phone.hears());
            assertNull(me.talk.ear, "the microphone is closed");
            pair.pause(200);
            pair.shots.take("to listen to");
            pair.shots.large("listen");
            finger.click(Canvas.X + 21, y);
            pair.until("it plays", () -> phone.voices.player.playing() && phone.voices.player.at() > 0.8);
            pair.shots.take("plays");
            assertTrue(talk.lines.isEmpty(), "nothing goes anywhere before that");
            finger.click(Canvas.X + 8.5, y);
            assertFalse(phone.voices.player.playing());
            pair.pause(300);
            pair.shots.take("thrown away");
            Path unsent = phone.settings.folder().resolve("messages/unsent");
            pair.until("nothing's left of it", () -> unsent.toFile().list().length == 0);

            finger.click(x, y);
            assertNull(phone.question(), "only once");
            pair.talks(4.6);
            finger.key(GLFW.GLFW_KEY_ENTER);
            assertFalse(phone.voices.recorder.on());
            finger.click(x, y);
            assertEquals(1, talk.lines.size());
            Chats.Line line = talk.lines.getFirst();
            assertEquals("Voice message", Chats.words(line));
            pair.until("Kai has it", () -> !kai.talk().lines.isEmpty() && kai.last().shot.file != null);
            pair.until("that's known", () -> line.state == Far.State.ARRIVED);
            assertEquals(Media.Speech.NOTE, kai.last().shot.speech);
            assertEquals(5, kai.last().shot.seconds, 1);
            assertEquals("Voice message", kai.phone.notices.all().getFirst().text());
            assertEquals("Alex", kai.phone.notices.all().getFirst().title());
            Tape there = Tape.read(kai.phone.chats.media.file(kai.last().shot.file));
            assertEquals(4.6, there.seconds(), 0.3);
            assertTrue(me.sent < 60_000, me.sent + " bytes");
            pair.pause(300);
            pair.shots.take("sent");

            // Kai has to say something to that, twice.
            for (double seconds : new double[]{7.4, 2.2}) {
                int before = talk.lines.size();
                Media.Shot shot = new Media.Shot();
                shot.speech = Media.Speech.NOTE;
                shot.seconds = (int) Math.round(seconds);
                kai.phone.chats.handoff.send("Alex", Letter.newId(), Packed.pack(words(seconds), (int) (seconds * Packed.RATE)), shot, waves(seconds));
                pair.until("it's here", () -> talk.lines.size() == before + 1 && talk.lines.getLast().shot.file != null);
            }
            Chats.Line first = talk.lines.get(1), second = talk.lines.get(2);
            assertFalse(first.shot.heard || second.shot.heard);
            pair.pause(500);
            pair.shots.take("two of them");
            pair.shots.large("dark");
            phone.look().dark = !phone.look().dark;
            pair.pause(100);
            pair.shots.take("light");
            pair.shots.large("light");
            phone.look().dark = !phone.look().dark;

            // The second one follows on its own.
            phone.chats.listen(talk, first);
            assertTrue(first.shot.heard && !second.shot.heard);
            pair.until("it plays", () -> phone.voices.player.at() > 2);
            pair.shots.take("plays the first");
            pair.shots.large("plays");
            assertEquals(1, phone.voices.player.speed());
            phone.voices.player.speed(2);
            phone.voices.seek(phone.chats.media.file(first.shot.file), 6);
            pair.pause(120);
            pair.shots.take("twice as fast");
            pair.until("the next one", () -> phone.voices.plays(phone.chats.media.file(second.shot.file)));
            assertTrue(second.shot.heard);
            pair.until("and nothing after that", () -> !phone.voices.player.playing());
            phone.voices.player.speed(1);

            // Songs wait, and another recording stops it.
            phone.chats.listen(talk, first);
            pair.until("it plays", () -> phone.voices.player.playing());
            ((MessagesPage) phone.page()).speak();
            assertTrue(phone.voices.recorder.records() && !phone.voices.player.playing());
            pair.talks(1);
            assertTrue(((MessagesPage) phone.page()).back());
            assertFalse(phone.voices.recorder.records());
            pair.pause(200);
            assertEquals(App.MESSAGES, phone.page().app);
            finger.click(Canvas.X + 8.5, y);

            // What was said, but only once this phone can do that.
            Knows knows = new Knows("the ship is at the harbor, meet me by the lighthouse before the storm");
            phone.voices.ear = knows;
            pair.until("the words", () -> first.shot.said != null && second.shot.said != null && line.shot.said != null);
            assertEquals(3, knows.asked.size());
            pair.pause(400);
            pair.shots.take("words");
            pair.shots.large("words");
            phone.look().dark = !phone.look().dark;
            pair.pause(100);
            pair.shots.take("words, light");
            phone.look().dark = !phone.look().dark;

            int memos = phone.memos.shown().size();
            phone.memos.bring(phone.chats.media.file(first.shot.file), "Kai");
            pair.until("it's one of the memos", () -> phone.memos.shown().size() == memos + 1);
            Path gone = phone.chats.media.file(first.shot.file);
            phone.chats.remove(talk, first);
            pair.until("deleted", () -> !Files.exists(gone));
            assertEquals(2, talk.lines.size());
        }
    }

    /** What ends a recording, and a phone from before there were any. */
    @Test
    void ends() throws Exception {
        try (Pair pair = new Pair("voice-ends")) {
            Phone phone = pair.phone;
            Pair.One me = pair.me, kai = pair.kai;
            phone.look().speaksMessages = true;
            phone.open(App.MESSAGES);
            MessagesPage page = (MessagesPage) phone.page();
            page.show("Kai");
            pair.pause(500);
            double x = Canvas.RIGHT + BUTTON, y = Canvas.END + LOW;
            // Only a press by mistake.
            page.speak();
            me.talk.say(0.1);
            finger(pair, x, y);
            assertFalse(phone.voices.recorder.on());
            pair.shots.take("too short");
            finger(pair, x, y);
            assertTrue(phone.voices.recorder.on(), "the button's there again");
            // Five minutes, and not a moment more.
            me.talk.say(200);
            pair.pause(200);
            assertTrue(phone.voices.recorder.on());
            pair.shots.take("long");
            me.talk.say(120);
            pair.until("that's all", () -> !phone.voices.recorder.on());
            pair.pause(200);
            pair.shots.take("five minutes");
            finger(pair, x, y);
            pair.until("it's there", () -> !kai.talk().lines.isEmpty() && kai.last().shot.file != null);
            assertEquals(Packed.NOTE, kai.last().shot.seconds);
            assertEquals(Packed.NOTE, Tape.read(kai.phone.chats.media.file(kai.last().shot.file)).seconds(), 0.01);

            // The phone's put away in the middle of it: no red anywhere, so nobody listens.
            page.speak();
            me.talk.say(2);
            pair.pause(100);
            Thread.sleep(1300);
            pair.ticks(1);
            assertFalse(phone.voices.recorder.on(), "nothing says that it records");
            pair.pause(100);
            pair.shots.take("still there afterwards");
            assertEquals(1, me.talk().lines.size(), "and it wasn't sent");
            finger(pair, Canvas.X + 8.5, y);

            // No microphone at all.
            me.talk.broken = true;
            page.speak();
            pair.ticks(1);
            assertFalse(phone.voices.recorder.on());
            pair.pause(300);
            pair.shots.take("no microphone");
            me.talk.broken = false;

            // Kai's phone is an old one and doesn't take it.
            pair.pause(200);
            kai.old = true;
            int count = kai.talk().lines.size();
            Path file = phone.settings.folder().resolve("said.wav");
            Packed.write(file, words(3));
            phone.chats.speak(me.talk(), file, 3, waves(3));
            pair.until("it's on its way", () -> me.last().shot.file != null);
            pair.pause(500);
            pair.ticks(650);
            assertEquals(Far.State.LOST, me.last().state);
            assertEquals(count, kai.talk().lines.size());
            pair.pause(300);
            pair.shots.take("not delivered");
            // It has a newer version now.
            kai.old = false;
            phone.chats.again(me.talk(), me.last());
            pair.until("it's there now", () -> kai.talk().lines.size() == count + 1 && kai.last().shot.file != null);
        }
    }

    private static void finger(Pair pair, double x, double y) throws Exception {
        pair.finger.click(x, y);
        pair.pause(60);
    }

    /** A phone that sends anything but what it should. */
    @Test
    void nonsense() throws Exception {
        try (Pair pair = new Pair("voice-nonsense")) {
            Pair.One me = pair.me, kai = pair.kai;
            Media.Shot shot = new Media.Shot();
            shot.speech = Media.Speech.NOTE;
            shot.seconds = 3;
            // It isn't talking at all.
            byte[] nothing = new byte[4000];
            new Random(3).nextBytes(nothing);
            kai.phone.chats.handoff.send("Alex", Letter.newId(), nothing, shot, waves(3));
            pair.until("it came", () -> !me.talk().lines.isEmpty());
            pair.pause(300);
            assertNull(me.last().shot.file, "nothing to listen to");
            // Larger than five minutes can be, longer than it may be, and a kind that doesn't exist.
            int count = me.talk().lines.size();
            kai.phone.chats.handoff.send("Alex", Letter.newId(), new byte[Packed.most(Packed.NOTE) + 1], shot, new byte[0]);
            Media.Shot endless = new Media.Shot();
            endless.speech = Media.Speech.NOTE;
            endless.seconds = 100_000;
            kai.phone.chats.handoff.send("Alex", Letter.newId(), new byte[500], endless, new byte[0]);
            for (int length = 0; length < 60; length++) {
                byte[] some = new byte[length];
                new Random(length).nextBytes(some);
                if (length > 0) some[0] = 5;
                me.phone.chats.handoff.hear("Kai", some);
            }
            pair.ticks(80);
            pair.pause(300);
            assertEquals(count, me.talk().lines.size());
            // Nobody has called, so there's nothing to greet anybody with.
            shot.speech = Media.Speech.GREETING;
            shot.seconds = 2;
            byte[] fine = Packed.pack(words(2), 32_000);
            kai.phone.chats.handoff.send("Alex", Letter.newId(), fine, shot, new byte[0]);
            pair.ticks(40);
            pair.pause(300);
            assertEquals(count, me.talk().lines.size());
            assertTrue(me.phone.voicemail.all().isEmpty());
            assertFalse(me.phone.voices.player.playing());
        }
    }

    // ---------------------------------------------------------------- from anywhere

    @Test
    void anywhere() throws Exception {
        try (Scene scene = new Scene("voice-far"); Side milo = scene.friend("Milo"); Side ava = scene.friend("Ava")) {
            Phone phone = scene.phone;
            Chats chats = scene.chats;
            MemosTest.Talk talks = new MemosTest.Talk();
            phone.voices.recorder.microphone = phone.memos.recorder.microphone = talks;
            phone.music.speaker = new MusicTest.Quiet();
            scene.on();
            phone.look().speaksMessages = true;
            Chats.Talk talk = chats.talk("Milo");
            phone.open(App.MESSAGES);
            scene.page().show(talk);
            scene.finger.pause(500);
            scene.page().speak();
            assertTrue(phone.voices.recorder.records());
            talks.say(5);
            scene.finger.pause(100);
            scene.finger.click(Canvas.RIGHT + BUTTON, Canvas.END + LOW);
            scene.finger.click(Canvas.RIGHT + BUTTON, Canvas.END + LOW);
            scene.until("Milo gets it", () -> milo.letters.stream().anyMatch(one -> one.kind() == Letter.Kind.PARCEL));
            Letter came = milo.letters.stream().filter(one -> one.kind() == Letter.Kind.PARCEL).findFirst().orElseThrow();
            assertEquals(Letter.Parcel.Sort.VOICE, came.parcel().sort());
            assertEquals(Packed.WAVES, came.parcel().look().length);
            assertEquals(5, came.parcel().seconds());
            Path to = scene.shots.folder.resolve("came");
            boolean[] fine = {false};
            milo.far.fetch(came, to, yes -> fine[0] = yes);
            scene.until("and can open it", () -> fine[0]);
            assertEquals(5 * Packed.RATE, Packed.open(Files.readAllBytes(to), Packed.NOTE).length, 100);
            scene.until("that's known", () -> talk.lines.getFirst().state == Far.State.ARRIVED);

            // Back from there, one that nobody could have said, and one that's too long.
            milo.far.parcel(scene.account.id(), packed(scene.shots.folder, "fine", 6), Letter.Parcel.Sort.VOICE, 1, 1, 6, waves(6));
            scene.until("it's here", () -> talk.lines.size() == 2 && talk.lines.getLast().shot.file != null);
            assertEquals(6, Tape.read(chats.media.file(talk.lines.getLast().shot.file)).seconds(), 0.01);
            byte[] noise = new byte[9000];
            new Random(1).nextBytes(noise);
            milo.far.parcel(scene.account.id(), Files.write(scene.shots.folder.resolve("noise"), noise), Letter.Parcel.Sort.VOICE, 1, 1, 6, waves(6));
            scene.until("it's in there", () -> talk.lines.size() == 3);
            scene.until("but there's nothing in it", () -> talk.lines.getLast().shot.gone);
            assertNull(talk.lines.getLast().shot.file);
            milo.far.parcel(scene.account.id(), Files.write(scene.shots.folder.resolve("large"), new byte[Packed.most(Packed.NOTE) + 4000]), Letter.Parcel.Sort.VOICE, 1, 1, 6, waves(6));
            milo.far.text(scene.account.id(), "did you get it?", null);
            scene.until("the one after it", () -> talk.lines.getLast().text.equals("did you get it?"));
            assertEquals(4, talk.lines.size());
            scene.finger.pause(400);
            scene.shots.take("conversation");
            scene.shots.large("conversation");

            // With several.
            Chats.Talk crew = chats.groups.start(List.of("Milo", "Ava"));
            chats.send(crew, "test", null);
            Path file = scene.shots.folder.resolve("said.wav");
            Packed.write(file, words(4));
            scene.page().show(crew);
            chats.speak(crew, file, 4, waves(4));
            for (Side side : List.of(milo, ava)) scene.until("everybody gets it", () -> side.letters.stream().anyMatch(one -> one.kind() == Letter.Kind.PARCEL && one.group() != null && one.parcel().sort() == Letter.Parcel.Sort.VOICE));
            Letter one = ava.letters.stream().filter(some -> some.kind() == Letter.Kind.TEXT).findFirst().orElseThrow();
            ava.far.group(List.of(scene.account.id()), Letter.newId(), System.currentTimeMillis(), packed(scene.shots.folder, "ava", 9), Letter.Parcel.Sort.VOICE, 1, 1, 9, waves(9), one.group());
            scene.until("Ava's is in the group", () -> crew.lines.getLast().shot != null && !crew.lines.getLast().mine && crew.lines.getLast().shot.file != null);
            scene.finger.pause(500);
            scene.shots.take("in a group");
            scene.shots.large("group");
            chats.listen(crew, crew.lines.getLast());
            long end = System.nanoTime() + 1_800_000_000L;
            scene.until("it plays", () -> {
                phone.voices.tick(true, false, 1);
                return System.nanoTime() > end;
            });
            scene.shots.take("plays in a group");
        }
    }

    /** A group on a server that has oPhone. */
    @Test
    void several() throws Exception {
        try (Scene scene = new Scene("voice-group")) {
            Chats chats = scene.chats;
            scene.phone.look().invited = true;
            scene.server.relays = true;
            for (String name : List.of("Kai", "Noor")) {
                chats.phones.knows(name, true);
                chats.contacts.add(java.util.UUID.nameUUIDFromBytes(name.getBytes()), name);
            }
            chats.phones.told(List.of("Kai", "Noor"));
            Chats.Talk talk = chats.groups.start(List.of("Kai", "Noor"));
            List<Letter> said = new java.util.ArrayList<>();
            java.util.Map<String, Media.Shot> got = new java.util.HashMap<>();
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
                    if (text.equals(Groups.OVER)) said.add(Groups.open(look, new java.util.UUID(0, 0), new java.util.UUID(0, 1)));
                }

                @Override
                public void got(String player, String id, Media.Shot shot, byte[] what) {
                    assertNotNull(Packed.open(what, Packed.NOTE));
                    got.put(id, shot);
                }

                @Override
                public void over(String player, String id, boolean fine) {
                }
            });
            Path file = scene.shots.folder.resolve("said.wav");
            Packed.write(file, words(4));
            chats.speak(talk, file, 4, waves(4));
            int[] at = {0};
            scene.until("it's there", () -> {
                while (at[0] < scene.server.passed.size()) there.hear("Test", scene.server.passed.get(at[0]++));
                there.tick();
                return !got.isEmpty() && said.stream().anyMatch(one -> one.kind() == Letter.Kind.COMING && got.containsKey(one.id()));
            });
            assertEquals(Media.Speech.NOTE, got.values().iterator().next().speech);
            // One from Kai lands in the group and not in the conversation with Kai.
            String next = Letter.newId();
            Letter.Group group = said.getFirst().group();
            there.tell("Test", Groups.OVER, Groups.pack(new Letter(next, 0, new java.util.UUID(0, 0), new java.util.UUID(0, 0), Letter.Kind.COMING, "", null, null, List.of(), new Letter.Group(group.id(), "", 1, List.of()))));
            Media.Shot shot = new Media.Shot();
            shot.speech = Media.Speech.NOTE;
            shot.seconds = 3;
            there.send("Test", next, Packed.pack(words(3), 3 * Packed.RATE), shot, waves(3));
            scene.until("it's in the group", () -> {
                there.tick();
                return talk.lines.size() == 2 && talk.lines.getLast().shot != null && talk.lines.getLast().shot.file != null;
            });
            assertEquals("Kai", talk.lines.getLast().from);
            assertTrue(chats.talk("Kai").lines.isEmpty());
        }
    }

    private static List<String> single(String said) {
        return List.of(said.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").strip().split("\\s+"));
    }

    /** With real talking and the real model, where both are there: it's understood as well as before it was made small, also when it's longer than half a minute. */
    @Test
    void understands() throws Exception {
        Path live = System.getProperty("live") == null ? null : Path.of(System.getProperty("live"));
        if (live == null || !Files.isDirectory(live.resolve("speech")) || !Ears.there(live.resolve("voice"))) return;
        List<Path> files;
        try (var all = Files.list(live.resolve("speech"))) {
            files = all.filter(f -> f.toString().endsWith(".wav")).sorted().filter(f -> Tape.read(f) != null && Tape.read(f).head.rate() == Packed.RATE).toList();
        }
        try (Pair pair = new Pair("voice-words")) {
            Voices voices = pair.phone.voices;
            assertFalse(voices.ear.there(), "it isn't on this phone yet");
            assertEquals("", voices.ear.hear(new float[Packed.RATE]), "and nobody gets it for that");
            Files.createDirectories(pair.phone.settings.folder());
            Files.createSymbolicLink(pair.phone.settings.folder().resolve("voice"), live.resolve("voice"));
            assertTrue(voices.ear.there());
            java.io.ByteArrayOutputStream together = new java.io.ByteArrayOutputStream();
            List<String> before = new java.util.ArrayList<>();
            int same = 0, words = 0, seconds = 0;
            for (int i = 0; seconds < 45 && i < files.size(); i += Math.max(1, files.size() / 24)) {
                short[] sound = Packed.read(files.get(i), 20);
                short[] small = Packed.open(Packed.pack(sound, sound.length), 20);
                assertNotNull(small);
                float[] a = new float[sound.length], b = new float[sound.length];
                for (int at = 0; at < a.length; at++) {
                    a[at] = sound[at] / 32768F;
                    b[at] = small[at] / 32768F;
                }
                List<String> first = single(voices.ear.hear(a)), then = single(voices.ear.hear(b));
                for (String one : first) if (then.contains(one)) same++;
                words += first.size();
                before.addAll(first);
                seconds += sound.length / Packed.RATE + 1;
                ByteBuffer raw = ByteBuffer.allocate(sound.length * 2 + Packed.RATE);
                for (short one : small) raw.putShort(one);
                together.write(raw.array());
            }
            System.out.printf("VOICE %d of %d words are the same after making it small%n", same, words);
            assertTrue(same > words * 0.85, same + " of " + words);
            ByteBuffer raw = ByteBuffer.wrap(together.toByteArray());
            short[] all = new short[raw.capacity() / 2];
            raw.asShortBuffer().get(all);
            Path file = pair.shots.folder.resolve("long.wav");
            Packed.write(file, all);
            String[] said = {null};
            pair.until("it's looked for the model again", () -> {
                voices.understand(file, what -> said[0] = what);
                return said[0] != null;
            });
            System.out.println("VOICE " + all.length / Packed.RATE + " seconds: " + said[0]);
            List<String> heard = single(said[0]);
            long found = before.stream().filter(heard::contains).count();
            assertTrue(all.length > 30 * Packed.RATE && found > before.size() * 0.75, found + " of " + before.size());
        }
    }
}
