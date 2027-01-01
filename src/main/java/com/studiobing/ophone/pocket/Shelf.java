package com.studiobing.ophone.pocket;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The newest release of Minecraft, for the phone. It comes straight from Mojang onto this computer, like with any launcher: nothing of it is in oPhone. All
 * profiles share it, and what this game here already has isn't downloaded again.
 */
final class Shelf implements Second.Start {
    /** Who plays. */
    record Player(String name, String id) {
    }

    /** Where everything comes from. */
    record Source(URI releases, URI javas, String assets, Predicate<URI> trusted) {
        static final Source MOJANG = new Source(URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"),
            URI.create("https://piston-meta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json"), "https://resources.download.minecraft.net/",
            from -> "https".equals(from.getScheme()) && from.getHost() != null && (from.getHost().endsWith(".mojang.com") || from.getHost().endsWith(".minecraft.net")));
    }

    private record Need(Path to, String print, long size, URI from, boolean runs) {
    }

    private static final Logger LOG = LoggerFactory.getLogger("oPhone");
    private static final String SYSTEM = System.getProperty("os.name").toLowerCase(Locale.ROOT), CHIP = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
    private static final boolean MAC = SYSTEM.contains("mac"), WINDOWS = SYSTEM.contains("win"), ARM = CHIP.contains("aarch64") || CHIP.contains("arm64");
    /** The one this was made with. If the newest one is too different one day, and no other has ever worked here, it's this one. */
    static final String KNOWN = "26.4.1";
    private static final String DONE = "done", WORKS = "works.txt", BAD = "bad.txt";
    /** How many files come at the same time, how often each is tried, and how often a release may not start before it's another one's turn. */
    private static final int MANY = 10, TRIES = 3, STRIKES = 2;
    /** Milliseconds without a single byte until a line counts as broken, and how many bytes are worth a word. */
    private static final int STUCK = 30_000, SMALL = 3_000_000;
    private static final long GIGA = 1L << 30;

    private final Path folder;
    private final @Nullable Path assets;
    private final Source source;
    private final @Nullable Player player;
    private final String mine;
    private final AtomicLong have = new AtomicLong();
    private final Set<InputStream> open = ConcurrentHashMap.newKeySet();
    private volatile long all = -1, moved;
    private volatile String now = "";

    /**
     * @param assets where this game here has its sounds and languages
     * @param mine   the version of oPhone. A newer one gives every release another chance.
     */
    Shelf(Path folder, @Nullable Path assets, Source source, @Nullable Player player, String mine) {
        this.folder = folder;
        this.assets = assets;
        this.source = source;
        this.player = player;
        this.mine = mine;
    }

    @Override
    public Second.Load gets() {
        long most = all;
        return most < 0 ? Second.Load.NOTHING : new Second.Load(Math.min(have.get(), most), most);
    }

    // ---------------------------------------------------------------- which one

    @Override
    public List<String> command(Path home, int wide, int high) throws IOException, InterruptedException {
        Files.createDirectories(folder);
        try (HttpClient web = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build()) {
            JsonObject releases = null;
            try {
                releases = read(web, source.releases, Duration.ofSeconds(8));
            } catch (IOException e) {
                // Without internet, or while Mojang has a bad day, it's the one that's here.
                LOG.info("oPhone couldn't ask for the newest Minecraft: {}", e.toString());
            }
            String id = releases == null ? here() : choose(text(releases.getAsJsonObject("latest"), "release"));
            now = id;
            Path own = folder.resolve("versions").resolve(name(id)), list = own.resolve("version.json");
            String print = releases == null ? null : offer(releases, id);
            boolean whole = Files.isRegularFile(own.resolve(DONE)) && Files.isRegularFile(list) && (print == null || Files.readString(own.resolve(DONE)).equals(print));
            if (!whole) {
                if (releases == null) throw new IOException("There's no Minecraft on this computer yet");
                all = 0;
                have.set(0);
                get(web, List.of(new Need(list, print, 0, URI.create(address(releases, id)), false)));
            }
            JsonObject version = JsonParser.parseString(Files.readString(list)).getAsJsonObject();
            List<Path> libraries = new ArrayList<>();
            List<Need> needs = new ArrayList<>(files(version, own, libraries));
            Path java = java(web, version, whole, needs);
            if (!whole) {
                needs.addAll(sounds(web, version));
                get(web, needs);
                finish(version);
                Files.writeString(own.resolve(DONE), print == null ? "" : print);
                LOG.info("oPhone has Minecraft {} for the phone", id);
            }
            Path window = Patch.write(libraries, major(version), own);
            return start(version, id, java, window, libraries, own, home, wide, high);
        } catch (JsonParseException | IllegalStateException | IllegalArgumentException | NullPointerException | ClassCastException | UnsupportedOperationException e) {
            throw new IOException("Mojang's list looks different than expected: " + e, e);
        } finally {
            all = -1;
        }
    }

    private String choose(String newest) {
        if (strikes(newest) < STRIKES) return newest;
        String works = line(WORKS);
        if (!works.isEmpty() && !works.equals(newest)) return works;
        return strikes(KNOWN) < STRIKES ? KNOWN : newest;
    }

    /** The last one that has worked, or any other that's complete. */
    private String here() throws IOException {
        String works = line(WORKS);
        if (!works.isEmpty() && Files.exists(folder.resolve("versions").resolve(works).resolve(DONE))) return works;
        try (Stream<Path> versions = Files.list(Files.createDirectories(folder.resolve("versions")))) {
            return versions.filter(one -> Files.exists(one.resolve(DONE))).map(one -> one.getFileName().toString()).findFirst().orElseThrow(() -> new IOException("There's no Minecraft on this computer yet"));
        }
    }

    private String line(String file) {
        try {
            return Files.readString(folder.resolve(file)).strip();
        } catch (IOException e) {
            return "";
        }
    }

    private int strikes(String id) {
        return (int) line(BAD).lines().filter((id + " " + mine)::equals).count();
    }

    @Override
    public void works() {
        try {
            Files.writeString(folder.resolve(WORKS), now);
            Files.deleteIfExists(folder.resolve(BAD));
            tidy(now);
        } catch (IOException | RuntimeException e) {
            LOG.warn("oPhone couldn't tidy up after Minecraft: {}", e.toString());
        }
    }

    @Override
    public boolean failed() {
        try {
            String before = line(BAD);
            Files.writeString(folder.resolve(BAD), (before.isEmpty() ? "" : before + "\n") + now + " " + mine);
            // Maybe one of its files is damaged, so they're all looked at again.
            Files.deleteIfExists(folder.resolve("versions").resolve(now).resolve(DONE));
            return strikes(now) < STRIKES || !choose(now).equals(now);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- what's in it

    private static JsonObject release(JsonObject releases, String id) throws IOException {
        for (JsonElement one : releases.getAsJsonArray("versions")) if (text(one.getAsJsonObject(), "id").equals(id)) return one.getAsJsonObject();
        throw new IOException("Mojang doesn't have Minecraft " + id);
    }

    private static String offer(JsonObject releases, String id) throws IOException {
        return text(release(releases, id), "sha1");
    }

    private static String address(JsonObject releases, String id) throws IOException {
        return text(release(releases, id), "url");
    }

    private static String text(JsonObject from, String name) {
        return from.get(name).getAsString();
    }

    private static String name(String name) throws IOException {
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9._+-]*")) throw new IOException("A strange name");
        return name;
    }

    /** Never outside of that folder. */
    private static Path inside(Path folder, String path) throws IOException {
        Path to = folder.resolve(path).normalize();
        if (!to.startsWith(folder.normalize()) || to.equals(folder.normalize())) throw new IOException("A strange path");
        return to;
    }

    private static Need need(Path to, JsonObject from) {
        return new Need(to, text(from, "sha1"), from.get("size").getAsLong(), URI.create(text(from, "url")), false);
    }

    private static int major(JsonObject version) {
        return version.getAsJsonObject("javaVersion").get("majorVersion").getAsInt();
    }

    /** The game itself is the last of them. */
    private List<Need> files(JsonObject version, Path own, List<Path> libraries) throws IOException {
        List<Need> needs = new ArrayList<>();
        for (JsonElement each : version.getAsJsonArray("libraries")) {
            JsonObject one = each.getAsJsonObject();
            if (!allowed(one.getAsJsonArray("rules")) || !one.getAsJsonObject("downloads").has("artifact")) continue;
            JsonObject file = one.getAsJsonObject("downloads").getAsJsonObject("artifact");
            needs.add(need(inside(folder.resolve("libraries"), text(file, "path")), file));
        }
        needs.add(need(own.resolve("client.jar"), version.getAsJsonObject("downloads").getAsJsonObject("client")));
        for (Need need : needs) libraries.add(need.to);
        return needs;
    }

    static boolean allowed(@Nullable JsonArray rules) {
        if (rules == null) return true;
        boolean is = false;
        for (JsonElement each : rules) {
            JsonObject rule = each.getAsJsonObject(), os = rule.getAsJsonObject("os");
            // None of what a launcher could do extra.
            if (rule.has("features")) continue;
            if (os != null && os.has("name") && !text(os, "name").equals(MAC ? "osx" : WINDOWS ? "windows" : "linux")) continue;
            if (os != null && os.has("arch") && !text(os, "arch").equals(ARM ? "arm64" : CHIP.contains("64") ? "x86_64" : "x86")) continue;
            is = text(rule, "action").equals("allow");
        }
        return is;
    }

    private Path index(JsonObject version) throws IOException {
        return folder.resolve("assets").resolve("indexes").resolve(name(text(version.getAsJsonObject("assetIndex"), "id")) + ".json");
    }

    private List<Need> sounds(HttpClient web, JsonObject version) throws IOException, InterruptedException {
        Path list = index(version);
        JsonObject from = version.getAsJsonObject("assetIndex");
        get(web, List.of(need(list, from)));
        Map<String, Need> needs = new LinkedHashMap<>();
        for (var one : JsonParser.parseString(Files.readString(list)).getAsJsonObject().getAsJsonObject("objects").entrySet()) {
            String print = text(one.getValue().getAsJsonObject(), "hash");
            if (!print.matches("[0-9a-f]{40}")) throw new IOException("A strange name");
            String path = print.substring(0, 2) + "/" + print;
            needs.put(print, new Need(folder.resolve("assets").resolve("objects").resolve(path), print, one.getValue().getAsJsonObject().get("size").getAsLong(), URI.create(source.assets + path), false));
        }
        return List.copyOf(needs.values());
    }

    // ---------------------------------------------------------------- its Java

    private static String platform() {
        if (MAC) return ARM ? "mac-os-arm64" : "mac-os";
        if (WINDOWS) return ARM ? "windows-arm64" : CHIP.contains("64") ? "windows-x64" : "windows-x86";
        return ARM ? "linux-arm64" : CHIP.contains("64") ? "linux" : "linux-i386";
    }

    private static Path program(Path home) {
        return home.resolve("bin").resolve(WINDOWS ? "javaw.exe" : "java");
    }

    /** Where Java is, or will be. What's missing of it is added to the others. */
    private Path java(HttpClient web, JsonObject version, boolean whole, List<Need> needs) throws IOException, InterruptedException {
        Path mine = program(Path.of(System.getProperty("java.home")));
        if (Runtime.version().feature() == major(version) && Files.isExecutable(mine)) return mine;
        String name = name(text(version.getAsJsonObject("javaVersion"), "component"));
        Path home = folder.resolve("java").resolve(name), list = home.resolve("files.json"), files = home.resolve("files");
        Path program = program(MAC ? files.resolve("jre.bundle").resolve("Contents").resolve("Home") : files);
        if (whole && Files.isExecutable(program)) return program;
        JsonObject platform = read(web, source.javas, Duration.ofSeconds(20)).getAsJsonObject(platform());
        JsonArray offers = platform == null ? null : platform.getAsJsonArray(name);
        if (offers == null || offers.isEmpty()) throw new IOException("There's no " + name + " for this computer");
        JsonObject from = offers.get(0).getAsJsonObject().getAsJsonObject("manifest");
        get(web, List.of(need(list, from)));
        for (var one : JsonParser.parseString(Files.readString(list)).getAsJsonObject().getAsJsonObject("files").entrySet()) {
            JsonObject file = one.getValue().getAsJsonObject();
            if (!text(file, "type").equals("file")) continue;
            Need need = need(inside(files, one.getKey()), file.getAsJsonObject("downloads").getAsJsonObject("raw"));
            needs.add(new Need(need.to, need.print, need.size, need.from, file.has("executable") && file.get("executable").getAsBoolean()));
        }
        return program;
    }

    /** Java also has files that are only signs to others. */
    private void finish(JsonObject version) throws IOException {
        Path home = folder.resolve("java").resolve(text(version.getAsJsonObject("javaVersion"), "component")), list = home.resolve("files.json"), files = home.resolve("files");
        if (!Files.isRegularFile(list)) return;
        for (var one : JsonParser.parseString(Files.readString(list)).getAsJsonObject().getAsJsonObject("files").entrySet()) {
            JsonObject file = one.getValue().getAsJsonObject();
            Path to = inside(files, one.getKey());
            if (text(file, "type").equals("directory")) Files.createDirectories(to);
            if (!text(file, "type").equals("link") || Files.exists(to)) continue;
            Path target = Path.of(text(file, "target"));
            if (target.isAbsolute() || !to.resolveSibling(target).normalize().startsWith(files.normalize())) throw new IOException("A strange path");
            Files.createDirectories(to.getParent());
            Files.deleteIfExists(to);
            Files.createSymbolicLink(to, target);
        }
    }

    // ---------------------------------------------------------------- getting it

    private JsonObject read(HttpClient web, URI from, Duration most) throws IOException, InterruptedException {
        trust(from);
        HttpResponse<String> said = web.send(HttpRequest.newBuilder(from).timeout(most).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (said.statusCode() != 200) throw new IOException(from.getHost() + " answered with " + said.statusCode());
        return JsonParser.parseString(said.body()).getAsJsonObject();
    }

    private void trust(URI from) throws IOException {
        if (!source.trusted.test(from)) throw new IOException("That's not from Mojang");
    }

    private static ExecutorService workers() {
        return Executors.newFixedThreadPool(MANY, what -> {
            Thread thread = new Thread(what, "oPhone Minecraft download");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
    }

    private interface Work {
        void on(Need need) throws IOException, InterruptedException;
    }

    /** Many at the same time. The first one that doesn't work ends it. */
    private static void each(Collection<Need> needs, Work work) throws IOException, InterruptedException {
        ExecutorService workers = workers();
        try {
            ExecutorCompletionService<Void> done = new ExecutorCompletionService<>(workers);
            for (Need need : needs) done.submit(() -> {
                work.on(need);
                return null;
            });
            for (int i = 0; i < needs.size(); i++) done.take().get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException cause) throw cause;
            throw new IOException(e.getCause());
        } finally {
            workers.shutdownNow();
        }
    }

    private void get(HttpClient web, List<Need> needs) throws IOException, InterruptedException {
        Map<Path, Need> missing = new ConcurrentHashMap<>();
        each(needs, need -> {
            trust(need.from);
            if (!fine(need.to, need) && !borrow(need)) missing.put(need.to, need);
        });
        long size = missing.values().stream().mapToLong(Need::size).sum();
        have.set(0);
        // The lists are nothing that anybody has to wait for.
        all = size < SMALL ? 0 : size;
        if (size > 0 && Files.getFileStore(folder).getUsableSpace() < size + GIGA / 2) throw new IOException("There's not enough room on this computer");
        Thread watch = new Thread(this::watch, "oPhone Minecraft download watch");
        watch.setDaemon(true);
        moved = System.currentTimeMillis();
        watch.start();
        try {
            each(missing.values(), need -> load(web, need));
        } finally {
            watch.interrupt();
        }
        for (Need need : needs) if (need.runs && !need.to.toFile().setExecutable(true)) throw new IOException("Java can't be started");
    }

    /** A line that nothing comes out of anymore isn't told as broken by itself. */
    private void watch() {
        try {
            while (true) {
                Thread.sleep(2000);
                if (System.currentTimeMillis() - moved < STUCK) continue;
                moved = System.currentTimeMillis();
                for (InputStream one : open) one.close();
            }
        } catch (InterruptedException | IOException e) {
            // It's done.
        }
    }

    /** The same file is often in this game here as well. */
    private boolean borrow(Need need) throws IOException {
        if (assets == null || !need.to.startsWith(folder.resolve("assets").resolve("objects"))) return false;
        Path from = assets.resolve("objects").resolve(need.print.substring(0, 2)).resolve(need.print);
        if (!fine(from, need)) return false;
        Files.createDirectories(need.to.getParent());
        Files.deleteIfExists(need.to);
        try {
            // Takes no room.
            Files.createLink(need.to, from);
        } catch (IOException | UnsupportedOperationException e) {
            Files.copy(from, need.to, StandardCopyOption.REPLACE_EXISTING);
        }
        return true;
    }

    private void load(HttpClient web, Need need) throws IOException, InterruptedException {
        for (int tried = 1; ; tried++) {
            long got = 0;
            Files.createDirectories(need.to.getParent());
            Path half = Files.createTempFile(need.to.getParent(), "get", ".part");
            try {
                HttpResponse<InputStream> file = web.send(HttpRequest.newBuilder(need.from).timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream in = file.body(); OutputStream out = Files.newOutputStream(half)) {
                    if (file.statusCode() != 200) throw new IOException(need.from.getHost() + " answered with " + file.statusCode());
                    byte[] some = new byte[1 << 16];
                    open.add(in);
                    for (int n; (n = in.read(some)) >= 0; ) {
                        if (Thread.interrupted()) throw new InterruptedException();
                        out.write(some, 0, n);
                        got += n;
                        have.addAndGet(n);
                        moved = System.currentTimeMillis();
                    }
                    open.remove(in);
                }
                if (!fine(half, need)) throw new IOException(need.to.getFileName() + " was damaged on the way");
                Files.move(half, need.to, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                have.addAndGet(-got);
                if (tried == TRIES) throw e;
                Thread.sleep(700L * tried);
            } finally {
                Files.deleteIfExists(half);
            }
        }
    }

    private static boolean fine(Path file, Need need) throws IOException {
        if (!Files.isRegularFile(file) || need.size > 0 && Files.size(file) != need.size) return false;
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest whole = MessageDigest.getInstance("SHA-1");
            byte[] some = new byte[1 << 16];
            for (int n; (n = in.read(some)) > 0; ) whole.update(some, 0, n);
            return HexFormat.of().formatHex(whole.digest()).equals(need.print);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    // ---------------------------------------------------------------- tidying up

    /** Only what belongs to the one that works stays. */
    private void tidy(String id) throws IOException {
        Path versions = folder.resolve("versions"), own = versions.resolve(id);
        List<Path> others;
        try (Stream<Path> all = Files.list(versions)) {
            others = all.filter(one -> !one.equals(own)).toList();
        }
        if (others.isEmpty()) return;
        JsonObject version = JsonParser.parseString(Files.readString(own.resolve("version.json"))).getAsJsonObject();
        Set<Path> stays = new HashSet<>();
        for (Need need : files(version, own, new ArrayList<>())) stays.add(need.to);
        stays.add(index(version));
        for (var one : JsonParser.parseString(Files.readString(index(version))).getAsJsonObject().getAsJsonObject("objects").entrySet()) {
            String print = text(one.getValue().getAsJsonObject(), "hash");
            stays.add(folder.resolve("assets").resolve("objects").resolve(print.substring(0, 2)).resolve(print));
        }
        for (Path other : others) delete(other);
        delete(folder.resolve("natives"), one -> !one.startsWith(folder.resolve("natives").resolve(id)));
        for (String part : List.of("libraries", "assets")) delete(folder.resolve(part), one -> !stays.contains(one));
        Path java = folder.resolve("java");
        delete(java, one -> !one.startsWith(java.resolve(text(version.getAsJsonObject("javaVersion"), "component"))));
        LOG.info("oPhone has tidied up after older Minecrafts");
    }

    private static void delete(Path folder) {
        delete(folder, one -> true);
    }

    private static void delete(Path folder, Predicate<Path> which) {
        if (!Files.exists(folder)) return;
        try (Stream<Path> all = Files.walk(folder)) {
            for (Path one : all.sorted(Comparator.reverseOrder()).toList()) {
                boolean is = Files.isDirectory(one, LinkOption.NOFOLLOW_LINKS);
                if (is || which.test(one)) try {
                    // Folders only go once they're empty.
                    Files.delete(one);
                } catch (IOException e) {
                    // Still has something in it, or somebody uses it.
                }
            }
        } catch (IOException e) {
            LOG.debug("oPhone couldn't tidy up", e);
        }
    }

    /** The app is gone from the phone. Its worlds aren't here, and stay. */
    static void clear(Path folder) {
        delete(folder);
    }

    // ---------------------------------------------------------------- how it's started

    private List<String> start(JsonObject version, String id, Path java, Path window, List<Path> libraries, Path own, Path home, int wide, int high) throws IOException {
        List<String> files = new ArrayList<>(List.of(window.toString()));
        for (Path library : libraries) files.add(library.toString());
        String main = text(version, "mainClass");
        long room = ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean system ? system.getTotalMemorySize() : 8 * GIGA;
        Map<String, String> words = new LinkedHashMap<>();
        words.put("natives_directory", folder.resolve("natives").resolve(id).toString());
        words.put("launcher_name", "oPhone");
        words.put("launcher_version", mine);
        words.put("classpath", String.join(File.pathSeparator, files));
        words.put("auth_player_name", player == null ? "Player" : player.name);
        words.put("version_name", id);
        words.put("game_directory", home.toString());
        words.put("assets_root", folder.resolve("assets").toString());
        words.put("assets_index_name", text(version.getAsJsonObject("assetIndex"), "id"));
        words.put("auth_uuid", player == null ? "00000000000000000000000000000000" : player.id);
        // It never signs in, because it only ever plays its own worlds.
        words.put("auth_access_token", "0");
        words.put("clientid", "");
        words.put("auth_xuid", "");
        words.put("version_type", text(version, "type"));

        List<String> all = new ArrayList<>(List.of(java.toString(), "-Xmx" + (room >= 15 * GIGA ? 2048 : 1536) + "M", "-XX:+IgnoreUnrecognizedVMOptions", "-XX:+UseCompactObjectHeaders", "-Djava.awt.headless=true"));
        JsonObject arguments = version.getAsJsonObject("arguments");
        all.addAll(words(arguments.getAsJsonArray("jvm"), words));
        all.addAll(List.of("com.studiobing.ophone.pocket.Inside", main, wide + "x" + high));
        all.addAll(words(arguments.getAsJsonArray("game"), words));
        all.addAll(List.of("--width", String.valueOf(wide), "--height", String.valueOf(high), "--disableMultiplayer", "--graphicsBackend", "opengl"));
        return all;
    }

    static List<String> words(JsonArray from, Map<String, String> words) {
        List<String> all = new ArrayList<>();
        for (JsonElement one : from) {
            JsonElement value = one;
            if (one.isJsonObject()) {
                if (!allowed(one.getAsJsonObject().getAsJsonArray("rules"))) continue;
                value = one.getAsJsonObject().get("value");
            }
            if (value.isJsonArray()) for (JsonElement each : value.getAsJsonArray()) all.add(each.getAsString());
            else all.add(value.getAsString());
        }
        all.replaceAll(one -> {
            for (var word : words.entrySet()) one = one.replace("${" + word.getKey() + "}", word.getValue());
            return one;
        });
        return all;
    }
}
