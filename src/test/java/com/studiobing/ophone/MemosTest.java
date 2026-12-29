package com.studiobing.ophone;

import net.minecraft.client.sound.AudioStream;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Records from a microphone that's made up and plays to nobody. The computer's own microphone and speakers are never used. */
class MemosTest {
    /** Says what it's told to, on the thread of the test. */
    static final class Talk implements Microphone {
        Ear ear;
        int rate, opened;
        long said;
        boolean broken;

        @Override
        public Open listen(int rate, Ear ear) {
            opened++;
            this.rate = rate;
            if (broken) {
                ear.gone();
                return () -> {
                };
            }
            this.ear = ear;
            return () -> {
                if (this.ear == ear) this.ear = null;
            };
        }

        /** Something like words: a few tones that swell and stop. */
        static short word(long at, int rate) {
            double time = (double) at / rate, loud = Math.pow(Math.max(0, Math.sin(time * 7.3) * 0.6 + Math.sin(time * 1.9 + 1) * 0.5), 1.4);
            return (short) (loud * 9000 * (Math.sin(time * 1130) + 0.6 * Math.sin(time * 2270 + 1) + 0.4 * Math.sin(time * 4400)));
        }

        void say(double seconds) {
            say(seconds, false);
        }

        void say(double seconds, boolean nothing) {
            short[] some = new short[rate / 25];
            for (int i = 0; i < Math.round(seconds * 25); i++) {
                for (int j = 0; j < some.length; j++) some[j] = nothing ? 0 : word(said + j, rate);
                said += some.length;
                if (ear != null) ear.heard(some, some.length);
            }
        }
    }

    private Shots shots;
    private Phone phone;
    private Finger finger;
    private Talk talk;
    private MusicTest.Quiet quiet;

    private void open(String name) throws Exception {
        shots = new Shots(name);
        phone = shots.phone;
        finger = shots.finger;
        phone.memos.recorder.microphone = talk = new Talk();
        phone.music.speaker = quiet = new MusicTest.Quiet();
        phone.home();
    }

    private MemosPage page() {
        return (MemosPage) phone.page();
    }

    /** Lets time pass like in the game, with somebody talking all the time or not. */
    private void pass(double seconds, boolean talks) throws Exception {
        for (int i = 0; i < Math.round(seconds * 25); i++) {
            if (talks) talk.say(0.04);
            finger.pause(40);
            phone.memos.tick(true, false, 1);
        }
    }

    private Memos.Memo record(double seconds) throws Exception {
        phone.memos.start();
        finger.pause(60);
        talk.say(seconds);
        Memos.Memo memo = phone.memos.stop();
        assertNotNull(memo);
        return memo;
    }

    private void loaded() throws Exception {
        finger.until("the recording is there", 10, () -> phone.memos.player.tape() != null);
        finger.pause(500);
    }

    // ---------------------------------------------------------------- the sound itself

    private static short[] tone(double height, int rate, double seconds) {
        short[] all = new short[(int) (rate * seconds)];
        for (int i = 0; i < all.length; i++) all[i] = (short) (12000 * Math.sin(2 * Math.PI * height * i / rate));
        return all;
    }

    private static short[] turned(short[] in, int from, int to) {
        Resampler turns = new Resampler(from, to);
        List<Short> out = new ArrayList<>();
        // In odd pieces, as microphones do.
        for (int at = 0, some = 997; at < in.length; at += some) {
            short[] piece = java.util.Arrays.copyOfRange(in, at, Math.min(in.length, at + some));
            int count = turns.pass(piece, piece.length);
            for (int i = 0; i < count; i++) out.add(turns.out[i]);
        }
        short[] all = new short[out.size()];
        for (int i = 0; i < all.length; i++) all[i] = out.get(i);
        return all;
    }

    /** How strong one tone is in it, leaving out both ends. */
    private static double strength(short[] in, double height, int rate) {
        double a = 0, b = 0;
        int from = in.length / 10, to = in.length * 9 / 10;
        for (int i = from; i < to; i++) {
            double turn = 2 * Math.PI * height * i / rate, soft = 1 - Math.cos(2 * Math.PI * (i - from) / (to - from));
            a += in[i] * Math.cos(turn) * soft;
            b += in[i] * Math.sin(turn) * soft;
        }
        return 2 * Math.hypot(a, b) / (to - from);
    }

    @Test
    void turning() {
        for (int[] way : new int[][]{{48_000, 44_100}, {48_000, 16_000}, {44_100, 16_000}, {16_000, 44_100}, {96_000, 44_100}, {8_000, 16_000}}) {
            short[] out = turned(tone(440, way[0], 1), way[0], way[1]);
            assertEquals(way[1], out.length, way[1] / 100.0, way[0] + " to " + way[1]);
            assertEquals(12000, strength(out, 440, way[1]), 200, way[0] + " to " + way[1]);
        }
        // What 16,000 a second can't hold would come back as 4,000.
        short[] high = turned(tone(12_000, 48_000, 1), 48_000, 16_000);
        assertTrue(strength(high, 4_000, 16_000) < 20, "it whistles");
    }

    @Test
    void cutting() throws Exception {
        Path folder = Files.createTempDirectory("memo"), file = folder.resolve("one.wav");
        short[] sound = new short[44_100 * 3];
        for (int i = 0; i < sound.length; i++) sound[i] = (short) (i / 10);
        try (Wav out = new Wav(file, 44_100)) {
            out.write(sound, 50_000);
            // As it would be after a crash.
            try (FileChannel in = FileChannel.open(file)) {
                assertEquals(50_000, Wav.read(in).count());
            }
            short[] rest = java.util.Arrays.copyOfRange(sound, 50_000, sound.length);
            out.write(rest, rest.length);
        }
        assertEquals(44 + sound.length * 2, Files.size(file));
        // Java's own reader finds the same.
        try (var in = javax.sound.sampled.AudioSystem.getAudioInputStream(file.toFile())) {
            assertEquals(sound.length, in.getFrameLength());
            assertEquals(44_100, in.getFormat().getSampleRate());
            assertEquals(1, in.getFormat().getChannels());
        }
        Tape tape = Tape.read(file);
        assertEquals(3, tape.seconds(), 1e-6);
        Tape cut = tape.without(1, 2).keep(0.5, 1.5);
        assertEquals(1, cut.seconds(), 1e-6);
        Path other = folder.resolve("two.wav");
        cut.write(other);
        Tape two = Tape.read(other);
        assertEquals(44_100, two.length());
        short[] got = new short[44_100];
        try (FileChannel in = FileChannel.open(other)) {
            assertEquals(44_100, two.read(in, 0, got, got.length));
        }
        assertEquals(sound[22_050], got[0]);
        assertEquals(sound[44_099], got[22_049]);
        assertEquals(sound[88_200], got[22_050]);
        Files.writeString(folder.resolve("bad.wav"), "RIFFxxxxWAVEno");
        assertNull(Tape.read(folder.resolve("bad.wav")));
    }

    @Test
    void speeds() throws Exception {
        Path file = Files.createTempDirectory("memo").resolve("tone.wav");
        short[] sound = tone(300, 44_100, 4);
        try (Wav out = new Wav(file, 44_100)) {
            out.write(sound, sound.length);
        }
        Tape tape = Tape.read(file);
        for (float speed : new float[]{1, 0.5F, 1.25F, 2}) {
            long begun = System.nanoTime();
            short[] all = heard(new TapeStream(tape, 0, speed));
            double took = (System.nanoTime() - begun) / 1e6;
            System.out.printf("%s times: %.2f s, strength %.0f, took %.0f ms%n", speed, all.length / 44_100.0, strength(all, 300, 44_100), took);
            assertEquals(4 / speed, all.length / 44_100.0, 0.06, "how long at " + speed);
            // As high as before, and as loud.
            assertEquals(12_000, strength(all, 300, 44_100), 1500, "at " + speed);
        }
        assertEquals(1, heard(new TapeStream(tape, 3, 1)).length / 44_100.0, 0.05);
    }

    private static short[] heard(AudioStream stream) throws Exception {
        List<ByteBuffer> pieces = new ArrayList<>();
        for (ByteBuffer one = stream.read(88_200); one != null; one = stream.read(88_200)) pieces.add(one);
        stream.close();
        short[] all = new short[pieces.stream().mapToInt(one -> one.remaining() / 2).sum()];
        int at = 0;
        for (ByteBuffer one : pieces) while (one.hasRemaining()) all[at++] = one.getShort();
        return all;
    }

    // ---------------------------------------------------------------- recording

    @Test
    void recording() throws Exception {
        open("memos-recording");
        try {
            finger.icon(App.MEMOS);
            finger.pause(500);
            shots.take("nothing yet");
            finger.click(Canvas.MIDDLE, 144);
            assertTrue(phone.memos.recorder.records());
            pass(4, true);
            shots.take("recording");
            shots.large("recording");
            finger.click(Canvas.MIDDLE, 143);
            assertFalse(phone.memos.recorder.records());
            assertNull(talk.ear, "the microphone is still open");
            double before = phone.memos.recorder.take().seconds();
            pass(0.4, true);
            shots.take("paused");
            assertEquals(before, phone.memos.recorder.take().seconds());
            finger.click(Canvas.MIDDLE, 143);
            assertTrue(phone.memos.recorder.records());
            pass(1, true);
            // Down with the sheet, and it goes on in the bar.
            finger.drag(20, 56, 20, 120, 0);
            pass(0.8, true);
            shots.take("small");
            assertTrue(phone.memos.recorder.records());
            finger.click(Canvas.X + 8, Canvas.TOP + 6);
            pass(0.4, true);
            shots.take("folders");
            finger.line();
            pass(0.6, true);
            shots.take("home");
            pass(0.4, true);
            finger.lock();
            pass(1, true);
            shots.take("locked");
            shots.large("locked");
            phone.unlock();
            pass(0.4, true);
            // Everything about it, held open.
            finger.pull(Canvas.MIDDLE - 8, Canvas.Y + 5, Canvas.MIDDLE - 8, Canvas.Y + 5);
            pass(0.8, true);
            finger.release(Canvas.MIDDLE - 8, Canvas.Y + 5);
            pass(0.3, true);
            shots.take("island");
            phone.island.shut();
            double seconds = phone.memos.recorder.take().seconds();
            assertTrue(seconds > 8, seconds + " seconds");
            Path file = phone.memos.recorder.take().file();
            phone.open(App.MEMOS);
            pass(0.4, true);
            finger.click(Canvas.X + 30, 144);
            pass(0.6, true);
            seconds = phone.memos.recorder.take().seconds();
            finger.click(Canvas.RIGHT - 12, 143);
            assertFalse(phone.memos.recorder.on());
            loaded();
            shots.take("done");
            assertEquals(1, phone.memos.shown().size());
            assertEquals(seconds, phone.memos.player.tape().seconds(), 0.001);
            assertEquals(file, phone.memos.player.tape().file);
            assertEquals(shots.folder.resolve("memos"), file.getParent());
        } finally {
            shots.close();
        }
    }

    /** Without a red sign that somebody could see, nothing's written. */
    @Test
    void sign() throws Exception {
        open("memos-sign");
        try {
            phone.memos.start();
            finger.pause(100);
            talk.say(1);
            assertEquals(1, phone.memos.recorder.take().seconds(), 0.01);
            finger.set("where", Phone.Where.AWAY);
            finger.pause(1500);
            talk.say(1);
            assertEquals(2, phone.memos.recorder.take().seconds(), 0.01, "the phone is away, but there's a sign in the corner");
            var image = finger.draw("away");
            int red = 0;
            for (int x = 0; x < 600; x++) for (int y = image.getHeight() - 150; y < image.getHeight(); y++) {
                int color = image.getRGB(x, y);
                if ((color >> 16 & 255) > 200 && (color >> 8 & 255) < 110 && (color & 255) < 110) red++;
            }
            assertTrue(red > 200, "only " + red + " red pixels");
            // The game doesn't draw anything, like behind a loading screen or without its surface.
            Thread.sleep(1200);
            talk.say(3);
            assertEquals(2, phone.memos.recorder.take().seconds(), 0.01, "it went on without a sign");
            finger.pause(100);
            talk.say(1);
            assertEquals(3, phone.memos.recorder.take().seconds(), 0.01);
            // Somebody calls.
            phone.memos.tick(true, true, 1);
            assertFalse(phone.memos.recorder.records());
            assertNull(talk.ear);
            phone.memos.recorder.resume();
            talk.say(0.2);
            phone.enter(null);
            assertFalse(phone.memos.recorder.on());
            assertNull(talk.ear);
            assertEquals(1, phone.memos.shown().size());
        } finally {
            shots.close();
        }
    }

    @Test
    void trouble() throws Exception {
        open("memos-trouble");
        try {
            talk.broken = true;
            phone.open(App.MEMOS, "new");
            finger.pause(200);
            phone.memos.tick(true, false, 1);
            finger.pause(500);
            assertTrue(phone.memos.trouble());
            assertFalse(phone.memos.recorder.on());
            assertTrue(phone.memos.shown().isEmpty());
            shots.take("none");
            finger.click(Canvas.MIDDLE, 90);
            assertFalse(phone.memos.trouble());
            talk.broken = false;
            phone.open(App.MEMOS, "new");
            assertTrue(phone.memos.recorder.records());
            for (int i = 0; i < 30; i++) {
                talk.say(0.04, true);
                finger.pause(40);
            }
            assertTrue(phone.memos.recorder.take().silent());
            finger.pause(400);
            shots.take("silent");
            pass(0.3, true);
            assertFalse(phone.memos.recorder.take().silent());
            // Pulled out in the middle of it: what's there is kept.
            talk.ear.gone();
            phone.memos.tick(true, false, 1);
            assertEquals(1, phone.memos.shown().size());
            assertTrue(phone.memos.trouble());
        } finally {
            shots.close();
        }
    }

    // ---------------------------------------------------------------- the list

    @Test
    void list() throws Exception {
        for (boolean dark : new boolean[]{false, true}) {
            open(dark ? "memos-dark" : "memos-light");
            try {
                phone.look().dark = dark;
                phone.look().automatic = false;
                double[] lengths = {75, 8, 31, 192};
                for (int i = 0; i < lengths.length; i++) {
                    Memos.Memo memo = record(lengths[i]);
                    memo.made = System.currentTimeMillis() - new long[]{40, 26, 3, 0}[i] * 3_600_000L;
                }
                assertEquals(4, phone.memos.shown().stream().map(memo -> memo.title).distinct().count());
                phone.open(App.MEMOS);
                finger.pause(400);
                shots.take("list");
                float first = Canvas.LIST + 12;
                finger.click(30, first + 14.5F * 2 + 10);
                loaded();
                Memos.Memo memo = phone.memos.open();
                assertEquals(8, memo.seconds, 0.01);
                shots.take("open");
                shots.large("open");
                float top = first + 14.5F * 2;
                long since = System.nanoTime();
                finger.click(Canvas.MIDDLE, top + 36.4F);
                assertTrue(phone.memos.player.playing());
                assertNotNull(quiet.now);
                pass(1.2, false);
                double at = phone.memos.player.at(), passed = (System.nanoTime() - since) / 1e9;
                assertTrue(at > 0.8 && at < passed + 0.3, "at " + at + " after " + passed);
                // The finger takes it somewhere else, and it goes on there.
                finger.drag(Canvas.X + 14, top + 18, Canvas.X + 4 + 32, top + 18, 0);
                assertEquals(4, phone.memos.player.at(), 0.5);
                assertTrue(phone.memos.player.playing());
                shots.take("playing");
                finger.click(Canvas.MIDDLE + 14, top + 36.4F);
                pass(0.2, false);
                assertFalse(phone.memos.player.playing(), "it's over");
                assertEquals(0, phone.memos.player.at(), 0.01);
                finger.click(Canvas.X + 7, top + 36.4F);
                finger.pause(500);
                shots.take("speed");
                finger.drag(Canvas.X + 4 + 9 + 46F / 3, 140, Canvas.RIGHT - 4 - 9, 140, 0);
                assertEquals(2, phone.memos.player.speed());
                finger.click(30, 60);
                finger.pause(400);
                finger.click(Canvas.RIGHT - 7, top + 5);
                finger.pause(300);
                shots.take("menu");
                String was = memo.title;
                finger.click(Canvas.RIGHT - 30, top + 10 + 5);
                assertTrue(page().typing());
                finger.type("Creeper noises");
                finger.pause(200);
                shots.take("rename");
                finger.key(GLFW.GLFW_KEY_ENTER);
                assertNotEquals(was, memo.title);
                assertEquals("Creeper noises", memo.title);
                finger.until("the file has the new name", 5, () -> memo.file.equals("Creeper noises.wav") && phone.memos.player.tape() != null && phone.memos.player.tape().file.endsWith("Creeper noises.wav"));
                assertTrue(Files.exists(shots.folder.resolve("memos/Creeper noises.wav")));
                finger.click(Canvas.RIGHT - 7, top + 5);
                finger.click(Canvas.RIGHT - 30, top + 10 + 11.5F + 5);
                assertTrue(memo.favorite);
                List<Path> shown = new ArrayList<>();
                phone.memos.shows = shown::add;
                finger.click(Canvas.RIGHT - 7, top + 5);
                finger.click(Canvas.RIGHT - 30, top + 10 + 3 * 11.5F + 5);
                assertEquals(List.of(shots.folder.resolve("memos/Creeper noises.wav")), shown);

                // To the side, and gone.
                finger.click(30, first + 10);
                loaded();
                finger.drag(60, first + 14.5F + 31 + 6, 42, first + 14.5F + 31 + 6, 0);
                finger.pause(200);
                shots.take("swiped");
                finger.click(Canvas.RIGHT - 6, first + 14.5F + 31 + 6);
                assertEquals(3, phone.memos.shown().size());
                assertEquals(1, phone.memos.deleted().size());
                finger.click(Canvas.X + 8, Canvas.TOP + 6);
                finger.pause(400);
                shots.take("folders");
                finger.click(30, Canvas.LARGE + 2 + 11.6F * 1.5F);
                finger.pause(400);
                shots.take("favorites");
                finger.click(Canvas.X + 8, Canvas.TOP + 6);
                finger.pause(400);
                finger.click(30, Canvas.LARGE + 2 + 11.6F * 2.5F);
                finger.pause(400);
                finger.click(30, first + 10);
                loaded();
                shots.take("deleted");
                finger.click(Canvas.RIGHT - 7, first + 36.4F);
                finger.pause(400);
                shots.take("for good");
                finger.click(Canvas.MIDDLE, 135);
                finger.pause(300);
                assertEquals(0, phone.memos.deleted().size());
                Chores.finish();
                try (var files = Files.list(shots.folder.resolve("memos"))) {
                    assertEquals(3, files.count());
                }

                // A file from somewhere else, and one that's gone.
                Files.move(shots.folder.resolve("memos/Creeper noises.wav"), shots.folder.resolve("memos/From a friend.wav"));
                phone.memos.refresh();
                finger.until("it's found", 5, () -> phone.memos.shown().stream().anyMatch(one -> one.title.equals("From a friend")));
                assertEquals(3, phone.memos.shown().size());
                Chores.finish();
                assertEquals(3, new Memos(phone, phone.settings.folder().resolve("memos.json"), shots.folder.resolve("memos")).shown().size());
            } finally {
                shots.close();
            }
        }
    }

    @Test
    void editing() throws Exception {
        open("memos-edit");
        try {
            record(24);
            phone.open(App.MEMOS);
            finger.pause(400);
            float first = Canvas.LIST + 12;
            finger.click(30, first + 10);
            loaded();
            finger.click(Canvas.RIGHT - 7, first + 5);
            finger.click(Canvas.RIGHT - 30, first + 10 + 2 * 11.5F + 5);
            finger.pause(600);
            shots.take("whole");
            finger.drag(50, 52, 30, 52, 0);
            assertEquals(20 / MemoWave.SECOND, phone.memos.player.at(), 0.1);
            // Both handles in.
            finger.drag(Canvas.X + 6, 104, Canvas.X + 6 + 14.5F, 104, 0);
            finger.drag(Canvas.RIGHT - 6, 104, Canvas.RIGHT - 6 - 14.5F, 104, 0);
            finger.pause(200);
            shots.take("chosen");
            shots.large("chosen");
            finger.click(20, 145);
            assertEquals(12, phone.memos.player.tape().seconds(), 0.2);
            finger.pause(200);
            shots.take("trimmed");
            finger.click(Canvas.X + 10, 122);
            assertEquals(24, phone.memos.player.tape().seconds(), 0.01);
            finger.drag(Canvas.X + 6, 104, Canvas.X + 6 + 29, 104, 0);
            finger.click(60, 145);
            assertEquals(12, phone.memos.player.tape().seconds(), 0.2);
            finger.click(Canvas.MIDDLE, 122);
            pass(0.5, false);
            shots.take("dark");
            finger.click(Canvas.RIGHT - 8.4F, 22);
            loaded();
            Memos.Memo memo = phone.memos.open();
            assertEquals(12, memo.seconds, 0.2);
            assertEquals(12, Tape.read(shots.folder.resolve("memos").resolve(memo.file)).seconds(), 0.2);
            shots.take("kept");
        } finally {
            shots.close();
        }
    }
}
