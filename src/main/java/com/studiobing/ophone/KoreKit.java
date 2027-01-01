package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * What Kore needs on the computer. None of it is part of oPhone: everything comes from where its makers have put it, only once somebody wants the voice, and is
 * only used when it's exactly what oPhone was made with.
 * <ul>
 * <li>Kokoro, the model that speaks, by hexgrad (Apache 2.0), with its numbers packed into bytes by the makers of sherpa-onnx</li>
 * <li>misaki's lists of how English words sound, also by hexgrad (Apache 2.0)</li>
 * <li>ONNX Runtime, which calculates it, by Microsoft (MIT). Its file has the parts for all systems, so only the ones for this computer are taken out of it</li>
 * </ul>
 * Other programs that speak with Kokoro use eSpeak for words that aren't in the lists. That's GPL, so there's none of it here, see {@link Spelling}.
 */
final class KoreKit {
    static final String MODEL = "kore.onnx", VOICE = "kore.bin", WORDS = "words.txt", NATIVE = "native", CODE = "program", TEMP = "temp";
    private static final String KOKORO = "https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/d384ef19c482b7ada4a247f3441a652c9c3a7c87/",
        LISTS = "https://raw.githubusercontent.com/hexgrad/misaki/fba1236595f2d2bf21d414ba6e57d25256afada3/misaki/data/",
        // The last one that still has a part for Macs with an Intel processor.
        RUNTIME = "https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime/1.23.2/onnxruntime-1.23.2.jar";
    /** Another number means that everything's downloaded again. */
    private static final String VERSION = "1", READY = "ready.txt";
    private static final int TRIES = 4, STUCK = 30_000;

    /** A piece of a file on the internet, and what it has to be. */
    record Part(String name, String url, long from, int size, String print) {
    }

    private static final List<Part> ALL = List.of(
        new Part("model", KOKORO + "model.int8.onnx", 0, 114_260_535, "6bd8278f9da7ef00b4efba1478b05a8d284187dc3de441685ffe23e96c13ec61"),
        // 53 voices are in there, and Kore is the sixth.
        new Part("voice", KOKORO + "voices.bin", 2_611_200, 522_240, "9be5221b6a941c04b561959b8ff0b06e809444dcc4ab7e75a7b23606f691819e"),
        new Part("silver", LISTS + "us_silver.json", 0, 3_099_517, "de8f67be911bb6c659187b4a65fd966b6a30e56350e0f790d763210b053ac475"),
        new Part("gold", LISTS + "us_gold.json", 0, 3_000_469, "dc414872a49a28ae6c141463d502fd945f3b2fde040484fdc47d00cc4612686f"),
        new Part("code-1", RUNTIME, 78, 881, "bde92f01a034f8014e7e4e3c30b8b9882f3015f98f76ebf677bd58ea6e5a5647"),
        new Part("code-2", RUNTIME, 75_100_974, 104_141, "2677ebd7490c93828ae8c098a188a1b666e9b73542522fa063148e0bff12429e"));

    /** What's different on every kind of computer. Anything else keeps the voice it has. */
    enum Computer {
        MAC_ARM(new Part("native-1", RUNTIME, 14_851_824, 9_600_719, "dafc5f04b837d647eb278b5dfffda11c46653110bcdfa347e0629d2f1074fdeb"), new Part("native-2", RUNTIME, 41_891_056, 20_117, "7a63dc45e467c871349b63ffeeec69928b863fa27e80401fff1f0ea1863a4d3c")),
        MAC_INTEL(new Part("native-1", RUNTIME, 41_915_844, 10_927_151, "8bada20a5baeaee3ba3fad2873edc0734e574cd273a3760dd4c2f8dab68ddf0d"), new Part("native-2", RUNTIME, 69_790_266, 20_539, "5c5d91203dc7dd5982b79d36be60c281b7c07456ec4e008ef13061ec348c4053")),
        WINDOWS(new Part("native-1", RUNTIME, 69_815_403, 5_285_571, "b94645459f867405b15ff9e43e81dff679cf4cd3247909f2dc319fe928a87186")),
        LINUX(new Part("native-1", RUNTIME, 6_909_624, 7_942_136, "6c625fa45c1cfaa41c09535fc3d7c9685cf5fbae69ff9b112064e8aed6f61a73")),
        LINUX_ARM(new Part("native-1", RUNTIME, 1_077, 6_908_485, "73895cadaed04bfba294e6dc9fd1a31855328253d7fef3914f6a45c00165014c"));

        final List<Part> parts;

        Computer(Part... own) {
            parts = new ArrayList<>(ALL);
            parts.addAll(List.of(own));
        }

        static @Nullable Computer of(String system, String processor) {
            String os = system.toLowerCase(Locale.ROOT), chip = processor.toLowerCase(Locale.ROOT);
            boolean arm = chip.equals("aarch64") || chip.equals("arm64"), intel = chip.equals("amd64") || chip.equals("x86_64");
            if (!arm && !intel) return null;
            if (os.contains("mac")) return arm ? MAC_ARM : MAC_INTEL;
            if (os.contains("win")) return arm ? null : WINDOWS;
            return os.contains("linux") ? arm ? LINUX_ARM : LINUX : null;
        }
    }

    final @Nullable Computer computer;
    private final Path folder;
    private final List<Part> parts;
    private final long size;
    private volatile @Nullable Thread worker;
    private volatile @Nullable InputStream open;
    private volatile long have, moved;
    private volatile boolean there, failed;
    /** While it's being deleted, nothing new may come in. */
    private volatile boolean leaves;
    /** Whether there's anything of it on the disk. */
    private volatile boolean some;

    KoreKit(Path folder) {
        this(folder, Computer.of(System.getProperty("os.name", ""), System.getProperty("os.arch", "")));
    }

    KoreKit(Path folder, @Nullable Computer computer) {
        this(folder, computer, computer == null ? List.of() : computer.parts);
    }

    KoreKit(Path folder, @Nullable Computer computer, List<Part> parts) {
        this.folder = folder;
        this.computer = computer;
        this.parts = parts;
        size = parts.stream().mapToLong(Part::size).sum();
        there = computer != null && whole();
        some = there || Files.isDirectory(folder);
    }

    Path folder() {
        return folder;
    }

    /** How large the download is, in millions of bytes as every store counts them. */
    int megabytes() {
        return Math.round(size / 1e6F);
    }

    /** Whether everything's ready to talk. */
    boolean there() {
        return there;
    }

    /** Whether there's something to delete. */
    boolean any() {
        return some;
    }

    /** From 0 to 1 while it's on its way, or -1. */
    float part() {
        return worker == null ? -1 : Math.min(1, (float) have / size);
    }

    /** Whether the last try didn't work. */
    boolean failed() {
        return failed;
    }

    private boolean whole() {
        try {
            if (!Files.readString(folder.resolve(READY)).equals(VERSION + " " + computer)) return false;
            for (String one : List.of(MODEL, VOICE, WORDS, NATIVE, CODE)) if (!Files.exists(folder.resolve(one))) return false;
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Something turned out to be wrong with it. */
    void check() {
        there = there && whole();
    }

    // ---------------------------------------------------------------- getting it

    synchronized void start() {
        if (there || leaves || worker != null || computer == null) return;
        failed = false;
        some = true;
        have = 0;
        moved = System.currentTimeMillis();
        Thread thread = new Thread(this::load, "oPhone Kore download");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        worker = thread;
        thread.start();
    }

    /** What's there already stays for the next time. */
    synchronized void stop() {
        Thread thread = worker;
        worker = null;
        if (thread == null) return;
        thread.interrupt();
        shut();
    }

    /** A line that nothing comes out of anymore isn't told as broken by itself. */
    void tick() {
        if (worker != null && System.currentTimeMillis() - moved > STUCK) {
            moved = System.currentTimeMillis();
            shut();
        }
    }

    private void shut() {
        InputStream in = open;
        open = null;
        if (in == null) return;
        // Closing can wait for the other end, too.
        Thread thread = new Thread(() -> {
            try {
                in.close();
            } catch (IOException e) {
                OPhone.LOG.debug("A download didn't close", e);
            }
        }, "oPhone Kore download");
        thread.setDaemon(true);
        thread.start();
    }

    private boolean wanted() {
        return worker == Thread.currentThread();
    }

    private void load() {
        for (int tried = 0; wanted(); tried++) {
            try {
                get();
                put();
                synchronized (this) {
                    if (!wanted()) return;
                    there = true;
                    worker = null;
                }
                return;
            } catch (IOException | RuntimeException | InterruptedException | OutOfMemoryError e) {
                if (!wanted()) return;
                OPhone.LOG.warn("oPhone couldn't download Siri's voice{}: {}", tried + 1 < TRIES ? " yet" : "", e.toString());
                try {
                    if (tried + 1 < TRIES) Thread.sleep(2000L << tried);
                } catch (InterruptedException stop) {
                    return;
                }
                if (tried + 1 < TRIES) continue;
                synchronized (this) {
                    if (!wanted()) return;
                    failed = true;
                    worker = null;
                }
            }
        }
    }

    private void get() throws IOException, InterruptedException {
        Files.createDirectories(folder);
        long before = 0;
        try (HttpClient web = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build()) {
            for (Part part : parts) {
                get(web, part, before);
                before += part.size;
                have = before;
            }
        }
    }

    /** Goes on where it stopped the last time. */
    private void get(HttpClient web, Part part, long before) throws IOException, InterruptedException {
        Path to = folder.resolve(part.name + ".raw"), half = folder.resolve(part.name + ".part");
        if (Files.isRegularFile(to) && Files.size(to) == part.size && fine(to, part.print)) return;
        long mine = Files.exists(half) ? Files.size(half) : 0;
        if (mine > part.size) mine = 0;
        have = before + mine;
        if (mine < part.size) {
            HttpRequest ask = HttpRequest.newBuilder(URI.create(part.url)).header("Range", "bytes=" + (part.from + mine) + "-" + (part.from + part.size - 1)).timeout(Duration.ofSeconds(60)).build();
            HttpResponse<InputStream> got = web.send(ask, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = got.body()) {
                open = in;
                if (got.statusCode() != 200 && got.statusCode() != 206) throw new IOException(part.name + " answered with " + got.statusCode());
                if (got.statusCode() == 200) {
                    // All of it from its start, as this one doesn't cut anything.
                    in.skipNBytes(part.from);
                    mine = 0;
                }
                try (OutputStream out = Files.newOutputStream(half, StandardOpenOption.CREATE, StandardOpenOption.WRITE, mine > 0 ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
                    byte[] some = new byte[1 << 16];
                    for (int n; mine < part.size && (n = in.read(some, 0, (int) Math.min(some.length, part.size - mine))) > 0; ) {
                        if (!wanted()) throw new InterruptedException();
                        out.write(some, 0, n);
                        mine += n;
                        have = before + mine;
                        moved = System.currentTimeMillis();
                    }
                }
            } finally {
                open = null;
            }
        }
        if (mine < part.size) throw new IOException(part.name + " ended too early");
        if (!fine(half, part.print)) {
            Files.delete(half);
            throw new IOException(part.name + " was damaged on the way");
        }
        Files.move(half, to, StandardCopyOption.REPLACE_EXISTING);
    }

    private static boolean fine(Path file, String print) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest all = MessageDigest.getInstance("SHA-256");
            byte[] some = new byte[1 << 16];
            for (int n; (n = in.read(some)) > 0; ) all.update(some, 0, n);
            return HexFormat.of().formatHex(all.digest()).equals(print);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    // ---------------------------------------------------------------- putting it together

    private void put() throws IOException {
        moved = Long.MAX_VALUE / 2;
        for (Part part : parts) {
            Path raw = folder.resolve(part.name + ".raw");
            if (part.name.startsWith("code") || part.name.startsWith("native")) unpack(raw);
        }
        KoreWords.write(List.of(folder.resolve("silver.raw"), folder.resolve("gold.raw")), folder.resolve(WORDS));
        Files.copy(folder.resolve("voice.raw"), folder.resolve(VOICE), StandardCopyOption.REPLACE_EXISTING);
        if (KoreModel.quicken(folder.resolve("model.raw"), folder.resolve(MODEL)) == 0) OPhone.LOG.warn("oPhone couldn't make Siri's voice faster");
        Files.writeString(folder.resolve(READY), VERSION + " " + computer);
        for (Part part : parts) Files.deleteIfExists(folder.resolve(part.name + ".raw"));
    }

    /** A piece out of the middle of a jar is a row of files as well, only without the list at its end. */
    private void unpack(Path raw) throws IOException {
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(raw))) {
            for (ZipEntry one; (one = in.getNextEntry()) != null; ) {
                String name = one.getName();
                if (one.isDirectory() || !name.startsWith("ai/onnxruntime/") || name.contains("..")) continue;
                Path to = name.endsWith(".class") ? folder.resolve(CODE).resolve(name) : folder.resolve(NATIVE).resolve(name.substring(name.lastIndexOf('/') + 1));
                Files.createDirectories(to.getParent());
                Files.copy(in, to, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** Nothing's left of it after this. */
    void delete() {
        stop();
        there = failed = some = false;
        leaves = true;
        Chores.later(() -> {
            clear(folder);
            leaves = false;
        });
    }

    private static void clear(Path gone) {
        // On Windows, a file is still held for a moment by a program that just ended.
        for (int i = 0; i < 10 && Files.isDirectory(gone); i++) {
            try {
                Files.walkFileTree(gone, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes about) throws IOException {
                        Files.delete(file);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult postVisitDirectory(Path one, @Nullable IOException e) throws IOException {
                        Files.delete(one);
                        return FileVisitResult.CONTINUE;
                    }
                });
            } catch (IOException e) {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException stop) {
                    return;
                }
            }
        }
    }
}
