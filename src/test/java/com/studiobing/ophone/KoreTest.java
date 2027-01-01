package com.studiobing.ophone;

import com.sun.net.httpserver.HttpServer;
import net.minecraft.client.sound.AudioStream;
import net.minecraft.client.sound.TickableSoundInstance;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Siri's new voice. Nothing's said out loud: what would be heard is only counted, or written into files. */
class KoreTest {
    // ---------------------------------------------------------------- words

    @Test
    void numbers() {
        for (Object[] one : new Object[][]{{0L, "zero"}, {21L, "twenty-one"}, {100L, "one hundred"}, {481L, "four hundred eighty-one"}, {29032L, "twenty-nine thousand thirty-two"}, {1_000_001L, "one million one"},
            {-59L, "minus fifty-nine"}}) assertEquals(one[1], Numerals.words((long) one[0]));
        assertEquals("one point five", Numerals.any("1.5"));
        assertEquals("zero point one five", Numerals.any("0.15"));
        assertEquals("two thousand thirty-one", Numerals.any("2,031"));
        assertEquals("zero zero seven", Numerals.any("007"));
        assertEquals("nineteen sixty-nine", Numerals.year(1969));
        assertEquals("two thousand nine", Numerals.year(2009));
        assertEquals("nineteen oh five", Numerals.year(1905));
        assertEquals("twenty twenty-six", Numerals.year(2026));
        assertEquals("nineteen hundred", Numerals.year(1900));
        for (String[] one : new String[][]{{"1", "first"}, {"2", "second"}, {"12", "twelfth"}, {"20", "twentieth"}, {"23", "twenty-third"}, {"30", "thirtieth"}, {"101", "one hundred first"}}) assertEquals(one[1], Numerals.ordinal(Long.parseLong(one[0])));
        assertFalse(Numerals.words(Long.MAX_VALUE).isEmpty());
    }

    /** What's on the screen, what the computer's voice says, and what Kore says. */
    @Test
    void spoken() {
        String[][] all = {
            {"Kai is HT2 in Sword on MCTiers.", "Kai is high tier 2 in Sword on MC Tiers.", "Kai is high tier two in Sword on MC Tiers."},
            {"Noor is RLT4 in UHC on PvPTiers.", "Noor is retired low tier 4 in UHC on PVP Tiers.", "Noor is retired low tier four in UHC on PVP Tiers."},
            {"Stone takes 7.5 s with a fist.", "Stone takes 7.5 seconds with a fist.", "Stone takes seven point five seconds with a fist."},
            {"Kai has a ping of 1 ms.", "Kai has a ping of 1 millisecond.", "Kai has a ping of one millisecond."},
            {"Noor is at -3, 91, 12.", "Noor is at minus 3, 91, 12.", "Noor is at minus three, ninety-one, twelve."},
            {"3 72 -5 in Forest", "3, 72, minus 5 in Forest", "three, seventy-two, minus five in Forest"},
            {"Netherite Sword with Sharpness V and Looting III.", "Netherite Sword with Sharpness 5 and Looting 3.", "Netherite Sword with Sharpness five and Looting three."},
            {"When I win, I sing.", "When I win, I sing.", "When I win, I sing."},
            {"Queen Elizabeth II", "Queen Elizabeth the second", "Queen Elizabeth the second"},
            {"It's 11:45 PM.", "It's 11:45 PM.", "It's eleven forty-five PM."},
            {"It's 7:05 a.m.", "It's 7:05 AM.", "It's seven oh five AM."},
            {"Alarm set for 6:00 AM, Every Day.", "Alarm set for 6:00 AM, Every Day.", "Alarm set for six AM, Every Day."},
            {"18:45 or 15:00", "18:45 or 15:00", "eighteen forty-five or fifteen hundred"},
            {"Stopped at 0:12.34.", "Stopped at 12.34 seconds.", "Stopped at twelve point three four seconds."},
            {"The battery is at 40% and charging.", "The battery is at 40 percent and charging.", "The battery is at forty percent and charging."},
            {"Sunny and 60° in Forest.", "Sunny and 60 degrees in Forest.", "Sunny and sixty degrees in Forest."},
            {"Netherite Sword has 2,001 of 2,031 uses left.", "Netherite Sword has 2,001 of 2,031 uses left.", "Netherite Sword has two thousand one of two thousand thirty-one uses left."},
            {"The height is 29,032 feet (8,849 m), as of 2020.", "The height is 29,032 feet (8,849 meters), as of 2020.", "The height is twenty-nine thousand thirty-two feet ( eight thousand eight hundred forty-nine meters), as of twenty twenty."},
            {"On July 20, 1969, at 8:17 p.m. UTC.", "On July 20, 1969, at 8:17 PM UTC.", "On July twentieth, nineteen sixty-nine, at eight seventeen PM UTC."},
            {"Minecraft 1.21.11 is out.", "Minecraft 1.21.11 is out.", "Minecraft one point twenty-one point eleven is out."},
            {"The 1980s and the '90s, for 30s.", "The 1980's and the '90's, for 30 seconds.", null}, {"Harp on F#, 0:00", "Harp on F sharp, 0:00", "Harp on F sharp, midnight"},
            {"It costs $29.99, or €5.", "It costs 29 dollars and 99 cents, or 5 euros.", "It costs twenty-nine dollars and ninety-nine cents, or five euros."},
            {"Visit https://www.minecraft.net/en-us/article/foo for more.", "Visit minecraft dot net for more.", "Visit minecraft dot net for more."},
            {"50 + 25 = 75", "50 plus 25 equals 75", "fifty plus twenty-five equals seventy-five"},
            {"-6", "minus 6", "minus six"},
            {"Mix 1/2 cup for 5-10 min.", "Mix 1/2 cup for 5 to 10 minutes.", "Mix one half cup for five to ten minutes."},
            {"😀 §cKai:\nhey", "Kai: hey", "Kai: hey"}};
        List<String> wrong = new ArrayList<>();
        for (String[] one : all) {
            if (!Spoken.plain(one[0]).equals(one[1])) wrong.add(one[0] + "\n  plain " + Spoken.plain(one[0]) + "\n  wants " + one[1]);
            if (one[2] != null && !Spoken.words(one[0]).equals(one[2])) wrong.add(one[0] + "\n  words " + Spoken.words(one[0]) + "\n  wants " + one[2]);
            assertFalse(Spoken.words(one[0]).matches(".*[\\d%°$€#=+/_].*"), Spoken.words(one[0]));
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    @Test
    void names() {
        for (String[] one : new String[][]{{"xX_Kai_Xx", "Kai"}, {"OldSunny_", "Old Sunny"}, {"Mr_Efe", "Mr Efe"}, {"Zuriq__", "Zuriq"}, {"N0or", "Noor"}, {"Zur1el", "Zuriel"}, {"Sunny123", "Sunny 1 23"}, {"Kai007", "Kai 0 0 7"}, {"xMakena", "Makena"}, {"Noor2010", "Noor 20 10"},
            {"TheRealZuri", "The Real Zuri"}, {"_____", " "}, {"oPhone", "o Phone"}}) assertEquals(one[1], Spoken.name(one[0]), one[0]);
        assertEquals("Kai is on the oPhone.", Spoken.plain("xX_Kai_Xx is on the oPhone."));
    }

    /** Whatever's written, something's said for every word of it, and only with sounds that Kore knows. */
    @Test
    void nothing() {
        Pronounced words = new Pronounced(word -> Map.of("sun", "sˈʌn", "stone", "stˈOn", "box", "bˈɑks", "hop", "hˈɑp", "hope", "hˈOp", "NASA", "nˈæsə", "cat", "kˈæt").get(word));
        assertEquals("sˈʌnstˌOn", words.of("sunstone"));
        assertEquals("bˈɑksᵻz", words.of("boxes"));
        assertEquals("hˈOpɪŋ hˈɑpɪŋ", words.of("hoping hopping"));
        assertEquals("tˌiˌɛntˈi", words.of("TNT"));
        assertEquals("ˌɛnpˌisˈiz", words.of("NPCs"));
        assertEquals("nˈæsə", words.of("NASA"));
        assertEquals("ðə kˈæt, ði ˈɑks", words.of("the cat, the ox"));
        assertEquals("nˈɛðəɹˌIt", words.of("NETHERITE"));
        assertEquals("sˈɪks ˌAˈɛm", words.of("six AM"));
        for (String text : List.of("Kxqzt Zuriq Vrrrm qwrtz bcdfg A B C x", "déjà vu, façade & Žižek", "Dqrkfall Makena Efe Noor Zuri Tmpst Quackzy", "Привет 你好 مرحبا", "it's y'all's rock'n'roll D'Angelo's o'clock '", "a an the to", "ALL OF THIS IS SHOUTED VERY LOUDLY")) {
            String spoken = Spoken.words(text), sounds = words.of(spoken);
            int count = (int) Arrays.stream(spoken.replaceAll("[^\\p{L}\\p{M}' ]", "").split("\\s+")).filter(one -> one.matches(".*\\p{L}.*")).count();
            assertEquals(count, Arrays.stream(sounds.split(" ")).filter(one -> !one.isEmpty()).count(), text + " -> " + sounds);
            assertEquals(sounds.length(), KoreWords.numbers(sounds).length, "a sound that Kore doesn't know in " + sounds);
        }
        assertNull(Spelling.sound("qwrtz"), "nobody could say that");
        java.util.Random random = new java.util.Random(4);
        for (int i = 0; i < 20_000; i++) {
            StringBuilder name = new StringBuilder();
            for (int j = random.nextInt(12) + 1; j > 0; j--) name.append((char) ('a' + random.nextInt(26)));
            String sounds = words.of(name.toString());
            assertTrue(sounds.length() > 0 && KoreWords.numbers(sounds).length == sounds.length() && sounds.contains("ˈ") || name.toString().matches("a|i|an|.*(?:am|pm).*|to|the"), name + " -> " + sounds);
        }
    }

    @Test
    void pieces() {
        List<Spoken.Piece> all = Spoken.pieces("Yes. That's Kai.");
        assertEquals(List.of(new Spoken.Piece("Yes.", true), new Spoken.Piece("That's Kai.", true)), all, "every sentence on its own, as that's how the voice was chosen");
        String wiki = "Photosynthesis is the process by which green plants and certain other organisms transform light energy into chemical energy, during which water, carbon dioxide, and minerals are converted into oxygen. It was found in 1779. " + "word ".repeat(200) + "end.";
        all = Spoken.pieces(wiki);
        assertTrue(all.getFirst().text().length() <= 70, "the first one is quick: " + all.getFirst());
        for (Spoken.Piece one : all) assertTrue(one.text().length() <= 171, one.text());
        assertEquals(Spoken.words(wiki).replace(" ", ""), String.join("", all.stream().map(Spoken.Piece::text).toList()).replace(" ", ""), "nothing's missing");
        assertTrue(Spoken.pieces("😀 ... !").isEmpty());
    }

    // ---------------------------------------------------------------- sound

    @Test
    void soft() throws Exception {
        float[] made = new float[24_000];
        for (int i = 6000; i < 15_000; i++) made[i] = 0.9F * (float) Math.sin(i * 0.05);
        short[] sound = KoreSound.shape(made);
        assertTrue(sound.length > 9000 && sound.length < 12_000, "the silence is gone: " + sound.length);
        assertTrue(Math.abs(sound[0]) < 40 && Math.abs(sound[sound.length - 1]) < 40, "no click");
        int peak = 0;
        for (short one : sound) peak = Math.max(peak, Math.abs(one));
        assertTrue(peak > 27_000 && peak < 32_767, "loud, and not cut: " + peak);
        assertEquals(0, KoreSound.shape(new float[9000]).length);
        assertEquals(25_427, KoreSound.RATE, "a half step higher");
        KoreSound one = new KoreSound(sound, () -> 0.5);
        AudioStream stream = one.getAudioStream(null, null, false).join();
        int count = 0;
        for (ByteBuffer part; (part = stream.read(4001)) != null; ) count += part.remaining() / 2;
        assertEquals(sound.length, count);
        assertTrue(one.since > 0);
        assertEquals(0.5F, one.getVolume());
        one.done = true;
        assertEquals(0, one.getVolume());
    }

    /** Instead of the computer's speakers. */
    static final class Catch implements Music.Speaker {
        final List<KoreSound> heard = new ArrayList<>();
        final List<Long> when = new ArrayList<>();
        KoreSound now;

        @Override
        public InputStream open(Identifier file) throws IOException {
            throw new IOException("nothing's read here");
        }

        @Override
        public void play(TickableSoundInstance song) {
            assertNull(now, "one after the other");
            now = (KoreSound) song;
            try {
                now.getAudioStream(null, null, false).join().read(8000);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            heard.add(now);
            when.add(Util.getMeasuringTimeMs());
        }

        @Override
        public void stop(TickableSoundInstance song) {
            assertTrue(song.isDone());
            if (now == song) now = null;
        }

        @Override
        public boolean plays(TickableSoundInstance song) {
            return now == song;
        }
    }

    /** Instead of the computer's own voice. */
    private static final class Other implements Siri.Voice {
        final List<String> said = new ArrayList<>();
        int hushed;

        @Override
        public void say(String text, float loud) {
            said.add(text);
        }

        @Override
        public void hush() {
            hushed++;
        }
    }

    private static void set(Object in, String name, Object to) throws Exception {
        java.lang.reflect.Field field = in.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(in, to);
    }

    private static void until(Phone phone, long most, java.util.function.BooleanSupplier done) throws InterruptedException {
        for (long end = System.currentTimeMillis() + most; System.currentTimeMillis() < end && !done.getAsBoolean(); Thread.sleep(10)) phone.siri.kore.tick();
        assertTrue(done.getAsBoolean());
    }

    /** Without the download, and with one that's broken: the voice of today says it. */
    @Test
    void falls() throws Exception {
        Shots shots = new Shots("kore-falls");
        Phone phone = shots.phone;
        shots.finger.close();
        Other other = new Other();
        phone.music.speaker = new Catch();
        Kore kore = new Kore(phone, other);
        set(phone.siri, "kore", kore);
        phone.siri.voice = kore;
        kore.say("xX_Kai_Xx is HT2.", 0.4F);
        assertEquals(List.of("Kai is high tier 2."), other.said, "nothing's downloaded");
        assertTrue(kore.talks());
        kore.hush();
        assertFalse(kore.talks());
        assertEquals(1, other.hushed);
        // Everything seems to be there, but none of it works.
        Path folder = kore.kit().folder();
        assertEquals(shots.settings.folder().resolve("voice").resolve("kore"), folder);
        for (String one : List.of(KoreKit.NATIVE, KoreKit.CODE)) Files.createDirectories(folder.resolve(one));
        for (String one : List.of(KoreKit.MODEL, KoreKit.VOICE)) Files.writeString(folder.resolve(one), "nothing");
        Files.writeString(folder.resolve(KoreKit.WORDS), "kai\tkˈI\n");
        Files.writeString(folder.resolve("ready.txt"), "1 " + kore.kit().computer);
        assumeTrue(kore.kit().computer != null);
        kore = new Kore(phone, other);
        set(phone.siri, "kore", kore);
        phone.look().kore = true;
        assertTrue(kore.speaks());
        for (int i = 1; i <= 2; i++) {
            kore.say("Noor has 1.5 s left. That is all there is to say about it, and it was a lot.", 1);
            assertTrue(kore.talks());
            assertEquals(i, other.said.size());
            int now = i + 1;
            until(phone, 9000, () -> other.said.size() == now);
            assertEquals("Noor has 1.5 seconds left. That is all there is to say about it, and it was a lot.", other.said.getLast());
        }
        assertFalse(kore.speaks(), "it isn't tried forever");
        kore.say("Again.", 1);
        assertEquals("Again.", other.said.getLast());
        kore.choose(true);
        assertTrue(kore.speaks(), "somebody has chosen it again");
        // It's deleted for good.
        kore.choose(false);
        kore.kit().delete();
        Chores.finish();
        assertFalse(Files.exists(folder));
        assertFalse(kore.kit().any());
    }

    // ---------------------------------------------------------------- the download

    private static byte[] zip(String... names) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(all)) {
            for (String one : names) {
                out.putNextEntry(new ZipEntry(one));
                out.write(("this is " + one).getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return all.toByteArray();
    }

    private static KoreKit.Part part(String name, String url, byte[] file, int from, int size) throws Exception {
        return new KoreKit.Part(name, url + name, from, size, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Arrays.copyOfRange(file, from, from + size))));
    }

    /** One step as it's in a model's file. */
    private static byte[] step(String kind, List<String> in, List<String> out, byte... more) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (String one : in) field(all, 1, one.getBytes(StandardCharsets.UTF_8));
        for (String one : out) field(all, 2, one.getBytes(StandardCharsets.UTF_8));
        field(all, 3, (kind + "-1").getBytes(StandardCharsets.UTF_8));
        field(all, 4, kind.getBytes(StandardCharsets.UTF_8));
        all.writeBytes(more);
        return all.toByteArray();
    }

    private static void field(ByteArrayOutputStream to, int number, byte[] what) {
        to.write(number << 3 | 2);
        if (what.length > 127) to.write(what.length & 127 | 128);
        to.write(what.length > 127 ? what.length >> 7 : what.length);
        to.writeBytes(what);
    }

    private static byte[] model() {
        ByteArrayOutputStream graph = new ByteArrayOutputStream(), all = new ByteArrayOutputStream(), numbers = new ByteArrayOutputStream();
        field(graph, 1, step("DynamicQuantizeLinear", List.of("x"), List.of("xq", "xs", "xz")));
        field(graph, 1, step("ConvInteger", List.of("xq", "wq", "xz", "wz"), List.of("y"), (byte) (5 << 3 | 2), (byte) 3, (byte) (1 << 3 | 2), (byte) 1, (byte) 'g'));
        field(graph, 1, step("Cast", List.of("y"), List.of("yf")));
        field(graph, 1, step("Mul", List.of("xs", "ws"), List.of("s")));
        field(graph, 1, step("Mul", List.of("yf", "s"), List.of("z")));
        field(graph, 1, step("Relu", List.of("z"), List.of("out")));
        field(numbers, 8, "wq".getBytes(StandardCharsets.UTF_8));
        field(numbers, 9, new byte[300]);
        field(graph, 5, numbers.toByteArray());
        all.write(1 << 3);
        all.write(7);
        field(all, 7, graph.toByteArray());
        field(all, 8, new byte[]{2 << 3, 14});
        return all.toByteArray();
    }

    /** Stopping, going on, a file that's damaged on the way, and all of it put together, from this computer to itself. */
    @Test
    void downloads() throws Exception {
        byte[] lists = "{\"b\":\"bˈi\",\"a\":{\"DEFAULT\":\"ˈA\",\"NOUN\":null,\"VERB\":\"x\"},\"é\":\"i\",\"none\":{\"DEFAULT\":null}}".getBytes(StandardCharsets.UTF_8), gold = "{\"b\":\"better\"}".getBytes(StandardCharsets.UTF_8),
            code = zip("ai/onnxruntime/A.class", "ai/onnxruntime/platform/B.class", "evil/C.class"), lib = zip("ai/onnxruntime/native/some/libonnxruntime.so"), voice = new byte[900], model = model();
        Arrays.fill(voice, (byte) 7);
        AtomicInteger asked = new AtomicInteger();
        CountDownLatch slow = new CountDownLatch(1);
        List<String> ranges = java.util.Collections.synchronizedList(new ArrayList<>());
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", ask -> {
            String name = ask.getRequestURI().getPath().substring(1), range = ask.getRequestHeaders().getFirst("Range");
            byte[] file = Map.of("model", model, "voice", voice, "silver", lists, "gold", gold, "code-1", code, "native-1", lib).get(name);
            ranges.add(name + " " + range);
            int from = Integer.parseInt(range.replaceAll("bytes=(\\d+)-.*", "$1")), to = Integer.parseInt(range.replaceAll(".*-", ""));
            if (name.equals("gold")) {
                // One that doesn't cut anything.
                ask.sendResponseHeaders(200, file.length);
                ask.getResponseBody().write(file);
            } else {
                byte[] some = Arrays.copyOfRange(file, from, to + 1);
                ask.sendResponseHeaders(206, some.length);
                int now = asked.incrementAndGet();
                if (now == 1) {
                    // Half of it, and then nothing for a while.
                    ask.getResponseBody().write(some, 0, 100);
                    ask.getResponseBody().flush();
                    try {
                        slow.await(20, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    ask.close();
                    return;
                }
                if (name.equals("voice") && ranges.stream().filter(one -> one.startsWith("voice")).count() == 1) some[5]++;
                ask.getResponseBody().write(some);
            }
            ask.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            Path folder = Files.createTempDirectory("ophone-kore").resolve("kore");
            List<KoreKit.Part> parts = List.of(part("model", url, model, 0, model.length), part("voice", url, voice, 100, 500), part("silver", url, lists, 0, lists.length), part("gold", url, gold, 0, gold.length),
                part("code-1", url, code, 0, code.length), part("native-1", url, lib, 0, lib.length));
            KoreKit kit = new KoreKit(folder, KoreKit.Computer.LINUX, parts);
            assertFalse(kit.any() || kit.there() || kit.failed());
            assertEquals(-1, kit.part());
            kit.start();
            for (int i = 0; i < 500 && kit.part() * (model.length + 1000) < 90; i++) Thread.sleep(10);
            assertTrue(kit.part() > 0 && kit.part() < 0.5, "" + kit.part());
            kit.stop();
            assertEquals(-1, kit.part());
            assertTrue(kit.any() && !kit.there());
            slow.countDown();
            Thread.sleep(200);
            kit = new KoreKit(folder, KoreKit.Computer.LINUX, parts);
            assertTrue(kit.any() && !kit.there());
            kit.start();
            for (int i = 0; i < 1500 && kit.part() >= 0; i++) Thread.sleep(10);
            assertTrue(kit.there() && !kit.failed(), ranges.toString());
            assertTrue(ranges.contains("model bytes=100-" + (model.length - 1)), "it goes on where it was: " + ranges);
            assertEquals(2, ranges.stream().filter(one -> one.startsWith("voice")).count(), "the damaged one's fetched again");
            assertTrue(new KoreKit(folder, KoreKit.Computer.LINUX, parts).there(), "also the next time");
            assertFalse(new KoreKit(folder, KoreKit.Computer.WINDOWS, parts).there(), "a folder from another computer");
            try (var all = Files.walk(folder)) {
                assertEquals(List.of("kore.bin", "kore.onnx", "native/libonnxruntime.so", "program/ai/onnxruntime/A.class", "program/ai/onnxruntime/platform/B.class", "ready.txt", "words.txt"),
                    all.filter(Files::isRegularFile).map(one -> folder.relativize(one).toString().replace('\\', '/')).sorted().toList());
            }
            KoreWords words = new KoreWords(folder.resolve(KoreKit.WORDS));
            assertEquals("better", words.find("b"));
            assertEquals("ˈA", words.find("a"));
            assertEquals("i", words.find("é"));
            for (String none : List.of("none", "", "aa", "z", "A")) assertNull(words.find(none), none);
            // The slow step is gone, and the one after it doesn't notice.
            String now = new String(Files.readAllBytes(folder.resolve(KoreKit.MODEL)), StandardCharsets.ISO_8859_1);
            assertFalse(now.contains("ConvInteger") || now.contains("DynamicQuantizeLinear"));
            assertTrue(now.contains("Conv") && now.contains("Relu") && now.indexOf("quick0w") < now.indexOf("Relu"));
            assertEquals(1, KoreModel.quicken(write(folder, model), folder.resolve("again")));
            assertArrayEquals(Files.readAllBytes(folder.resolve(KoreKit.MODEL)), Files.readAllBytes(folder.resolve("again")));
            kit.delete();
            Chores.finish();
            assertFalse(Files.exists(folder));
        } finally {
            server.stop(0);
        }
    }

    private static Path write(Path folder, byte[] model) throws IOException {
        return Files.write(folder.resolve("old"), model);
    }

    @Test
    void computers() {
        assertEquals(KoreKit.Computer.MAC_ARM, KoreKit.Computer.of("Mac OS X", "aarch64"));
        assertEquals(KoreKit.Computer.MAC_INTEL, KoreKit.Computer.of("Mac OS X", "x86_64"));
        assertEquals(KoreKit.Computer.WINDOWS, KoreKit.Computer.of("Windows 11", "amd64"));
        assertNull(KoreKit.Computer.of("Windows 11", "aarch64"));
        assertEquals(KoreKit.Computer.LINUX, KoreKit.Computer.of("Linux", "amd64"));
        assertEquals(KoreKit.Computer.LINUX_ARM, KoreKit.Computer.of("Linux", "aarch64"));
        assertNull(KoreKit.Computer.of("Linux", "i386"));
        assertNull(KoreKit.Computer.of("FreeBSD", "amd64"));
        for (KoreKit.Computer one : KoreKit.Computer.values()) {
            int size = new KoreKit(Path.of("nowhere"), one).megabytes();
            System.out.println("KORE " + one + " " + size + " MB");
            assertTrue(size > 120 && size < 135, "about what it says: " + size);
        }
        for (int[] one : new int[][]{{1, 1}, {2, 1}, {4, 2}, {8, 4}, {32, 4}}) assertEquals(one[1], KoreLine.threads(one[0]));
    }

    // ---------------------------------------------------------------- how it looks

    /** Asked once on the home screen, and chosen, stopped and deleted in the settings. */
    @Test
    void look() throws Exception {
        Shots shots = new Shots("kore");
        Phone phone = shots.phone;
        Finger finger = shots.finger;
        phone.music.speaker = new Catch();
        Other other = new Other();
        Kore kore = new Kore(phone, other);
        set(phone.siri, "kore", kore);
        phone.siri.voice = kore;
        // Nothing's really downloaded here.
        Path folder = kore.kit().folder();
        KoreKit kit = new KoreKit(folder, KoreKit.Computer.MAC_ARM, List.of(new KoreKit.Part("model", "http://127.0.0.1:9/", 0, 130_600_000, "")));
        set(kore, "kit", kit);
        phone.look().siri = false;
        phone.look().meetsSiri = true;
        phone.siri.introduces = true;
        finger.close();
        finger.pause(600);
        assertEquals(Siri.State.WELCOME, phone.siri.state());
        shots.take("asked once");
        finger.click(Canvas.MIDDLE, 122);
        finger.pause(300);
        assertFalse(phone.siri.on());
        assertTrue(phone.look().meetsKore);
        assertFalse(phone.look().kore, "not now");
        set(phone.siri, "welcomed", false);
        finger.pause(300);
        assertFalse(phone.siri.on(), "only once");
        phone.look().meetsKore = false;
        finger.pause(300);
        assertTrue(phone.siri.on());
        finger.click(Canvas.MIDDLE, 110);
        assertTrue(phone.look().kore && phone.look().meetsKore);
        phone.siri.introduces = false;

        phone.open(App.SETTINGS, "siri");
        finger.pause(500);
        set(kit, "worker", new Thread());
        set(kit, "moved", Long.MAX_VALUE / 2);
        set(kit, "have", 55_000_000L);
        set(kit, "some", true);
        finger.pause(200);
        shots.take("on its way");
        assertTrue(kit.part() > 0.4);
        set(kit, "worker", null);
        set(kit, "failed", true);
        finger.pause(100);
        shots.take("failed");
        set(kit, "there", true);
        finger.pause(200);
        shots.take("there");
        phone.look().kore = false;
        set(kit, "there", false);
        set(kit, "some", false);
        finger.pause(200);
        shots.take("not there");
        phone.look().speaks = false;
        finger.pause(200);
        shots.take("silent");
        shots.save();
    }

    // ---------------------------------------------------------------- the real one

    /** Where the real download is, for whoever has it: an empty folder there is enough to get it. */
    private static final Path REAL = Path.of("").toAbsolutePath().resolveSibling("kore");

    private static void wav(Path file, List<short[]> all, int gap) throws IOException {
        int size = 0;
        for (short[] one : all) size += one.length + gap;
        ByteBuffer out = ByteBuffer.allocate(44 + size * 2).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes()).putInt(36 + size * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(KoreSound.RATE).putInt(KoreSound.RATE * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(size * 2);
        for (short[] one : all) {
            for (short sample : one) out.putShort(sample);
            for (int i = 0; i < gap; i++) out.putShort((short) 0);
        }
        Files.write(file, out.array());
    }

    /** All of it: the download, many answers one after the other into files, and three of them the way that Siri says them. */
    @Test
    void real() throws Exception {
        assumeTrue(Files.isDirectory(REAL), "without the download in " + REAL);
        KoreKit kit = new KoreKit(REAL);
        if (!kit.there()) {
            long start = System.currentTimeMillis();
            kit.start();
            while (kit.part() >= 0) Thread.sleep(50);
            System.out.println("KORE downloaded in " + (System.currentTimeMillis() - start) + " ms");
        }
        assertTrue(kit.there());
        KoreWords list = new KoreWords(REAL.resolve(KoreKit.WORDS));
        Pronounced words = new Pronounced(list::find);
        Path to = Path.of(System.getProperty("pictures", Files.createTempDirectory("ophone-kore").toString()));
        Files.createDirectories(to);

        // As fast as it can.
        List<String> texts = Files.exists(REAL.resolve("texts.txt")) ? Files.readAllLines(REAL.resolve("texts.txt")) : List.of("Kai is HT2 in Sword on MCTiers.", "Obsidian takes 9.4 seconds with a Diamond Pickaxe.");
        // Every sentence on its own, as Siri says it.
        texts = texts.stream().flatMap(one -> Spoken.pieces(one).stream().map(Spoken.Piece::text)).distinct().toList();
        Files.write(REAL.resolve("said.txt"), texts);
        var sounds = new java.util.concurrent.ConcurrentHashMap<Integer, float[]>();
        CountDownLatch ready = new CountDownLatch(1), all = new CountDownLatch(texts.size());
        long start = System.nanoTime();
        try (KoreLine line = new KoreLine(REAL, new KoreLine.Hears() {
            @Override
            public void ready() {
                ready.countDown();
            }

            @Override
            public void sound(int id, float[] sound) {
                sounds.put(id, sound);
                all.countDown();
            }

            @Override
            public void gone(String why) {
                System.out.println("KORE gone " + why);
            }
        })) {
            assertTrue(ready.await(30, TimeUnit.SECONDS));
            System.out.printf("KORE awake after %.0f ms%n", (System.nanoTime() - start) / 1e6);
            start = System.nanoTime();
            for (int i = 0; i < texts.size(); i++) line.say(i, KoreWords.numbers(words.of(Spoken.words(texts.get(i)))), (float) (1 / KoreSound.HIGHER));
            assertTrue(all.await(240, TimeUnit.SECONDS), "missing: " + all.getCount());
            double took = (System.nanoTime() - start) / 1e9, seconds = 0;
            for (float[] one : sounds.values()) seconds += (double) one.length / KoreSound.RATE;
            System.out.printf("KORE %d answers, %.1f s of talking in %.1f s%n", texts.size(), seconds, took);
            // What's forgotten isn't made anymore.
            line.say(1000, KoreWords.numbers(words.of("This is a very long sentence that nobody wants to hear, because somebody has asked for something else in the meantime.")), 1);
            line.say(1001, KoreWords.numbers(words.of("This one as well.")), 1);
            line.forget(1002);
            line.say(1002, KoreWords.numbers(words.of("Yes.")), 1);
            for (int i = 0; i < 500 && !sounds.containsKey(1002); i++) Thread.sleep(10);
            assertTrue(sounds.containsKey(1002) && !sounds.containsKey(1000) && !sounds.containsKey(1001));
        }
        Path each = Files.createDirectories(REAL.resolve("said"));
        for (int i = 0; i < texts.size(); i++) {
            short[] sound = KoreSound.shape(sounds.get(i));
            assertTrue(sound.length > KoreSound.RATE / 5, texts.get(i));
            assertTrue(Math.abs(sound[0]) < 60 && Math.abs(sound[sound.length - 1]) < 60, "a click in " + texts.get(i));
            wav(each.resolve(i + ".wav"), List.of(sound), 0);
        }

        // The way it's heard.
        Shots shots = new Shots("kore-real");
        Phone phone = shots.phone;
        Path own = shots.settings.folder().resolve("voice").resolve("kore");
        Files.createDirectories(own.getParent());
        Files.createSymbolicLink(own, REAL);
        set(phone.siri.kore, "kit", null);
        Other other = new Other();
        phone.siri.kore.other = other;
        phone.look().meetsSiri = phone.look().meetsKore = phone.look().kore = true;
        phone.look().siri = false;
        shots.finger.close();
        String[][] answers = {{"1 Tier and Mining", "Kai is HT2 in Sword on MCTiers. Obsidian takes 4 minutes 10 seconds with a fist. It drops nothing."},
            {"2 Weather and Timer", "Sunny and 60° in Forest. The rain stops in about 2 hours. Smelting timer set for 10 minutes. Next alarm at 6:30 AM."},
            {"3 Names and Facts", "Hi! What's up? Sunny_123 has 8.5 of 10 hearts and is at -204, 64, 91. Mount Everest is 29,032 feet (8,849 m) tall, as of 2020."}};
        for (int i = 0; i < answers.length; i++) {
            Catch speaker = new Catch();
            phone.music.speaker = speaker;
            if (i == 1) phone.siri.kore.wake();
            if (i == 1) Thread.sleep(1500);
            long asked = Util.getMeasuringTimeMs();
            phone.siri.kore.say(answers[i][1], 1);
            until(phone, 40_000, () -> !phone.siri.kore.talks());
            assertEquals(List.of(), other.said, "the computer's voice wasn't needed");
            long gaps = 0;
            for (int j = 1; j < speaker.heard.size(); j++) gaps = Math.max(gaps, speaker.when.get(j) - speaker.when.get(j - 1) - speaker.heard.get(j - 1).lasts());
            System.out.println("KORE first sound after " + (speaker.when.getFirst() - asked) + " ms, longest breath " + gaps + " ms, " + speaker.heard.size() + " pieces");
            List<short[]> heard = new ArrayList<>();
            for (int j = 0; j < speaker.heard.size(); j++) {
                heard.add(speaker.heard.get(j).sound);
                if (j + 1 < speaker.heard.size()) heard.add(new short[(int) Math.max(0, (speaker.when.get(j + 1) - speaker.when.get(j) - speaker.heard.get(j).lasts()) * KoreSound.RATE / 1000)]);
            }
            wav(to.resolve("Siri " + answers[i][0] + ".wav"), heard, 0);
        }
        // It's quiet right away, and somebody else's question is answered next.
        Catch speaker = new Catch();
        phone.music.speaker = speaker;
        phone.siri.kore.say("This is a long answer that nobody wants to hear until its end, because it goes on and on. And on. It never seems to stop, does it?", 1);
        until(phone, 8000, () -> speaker.now != null);
        assertTrue(phone.siri.kore.talks() && phone.siri.kore.level() >= 0);
        phone.siri.kore.hush();
        assertNull(speaker.now);
        assertFalse(phone.siri.kore.talks());
        int before = speaker.heard.size();
        phone.siri.kore.say("Yes.", 1);
        until(phone, 8000, () -> !phone.siri.kore.talks());
        assertEquals(before + 1, speaker.heard.size());
        // All of its memory is free after a while.
        KoreLine line = (KoreLine) LibraryTest.get(phone.siri.kore, "line");
        assertTrue(line.open());
        set(phone.siri.kore, "used", -100_000L);
        until(phone, 5000, () -> !line.open());
    }
}
