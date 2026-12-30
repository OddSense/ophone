package com.studiobing.ophone.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Finds newer versions of this mod on GitHub, and puts one next to the running one when the player wants it. With two in the folder, Fabric takes the
 * newer one by itself, so there's never a moment in which the game couldn't start. The old one is deleted when the game closes, or, where a file that's
 * in use can't be deleted, when the new one starts.
 */
public final class Updater {
    private static final Logger LOG = LoggerFactory.getLogger("oPhone");
    private static final String ID = "ophone", LATEST = "https://api.github.com/repos/OddSense/ophone/releases/latest", FROM = "https://github.com/OddSense/ophone/releases/download/";
    private static final long PAUSE = Duration.ofHours(4).toNanos(), SOON = Duration.ofSeconds(20).toNanos();

    /** RESTS before it has looked, or when it couldn't. */
    public enum State { RESTS, LOOKS, CURRENT, THERE, LOADS, READY, FAILED }

    /**
     * What's running.
     *
     * @param jar      its file, or null if it isn't an ordinary one in a folder
     * @param versions the version of any other mod, of the game, and of Java, or null if there's none
     */
    public record Installed(String version, @Nullable Path jar, Function<String, @Nullable String> versions) {
        public static Installed now() {
            FabricLoader loader = FabricLoader.getInstance();
            Function<String, @Nullable String> versions = id -> loader.getModContainer(id).map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse(null);
            ModContainer own = loader.getModContainer(ID).orElseThrow();
            Path jar = null;
            if (own.getOrigin().getKind() == ModOrigin.Kind.PATH && own.getOrigin().getPaths().size() == 1) {
                Path at = own.getOrigin().getPaths().getFirst().toAbsolutePath();
                if (Files.isRegularFile(at) && at.toString().endsWith(".jar")) jar = at;
            }
            return new Installed(own.getMetadata().getVersion().getFriendlyString(), jar, versions);
        }
    }

    private final Installed installed;
    /** What to delete after a new version was installed. */
    private final Path memory;
    private final String latest, from;
    private volatile State state = State.RESTS;
    private volatile @Nullable Release release;
    private volatile float part;
    private volatile long looked;
    private volatile @Nullable Path old;

    public Updater(Installed installed, Path memory) {
        this(installed, memory, LATEST, FROM);
    }

    Updater(Installed installed, Path memory, String latest, String from) {
        this.installed = installed;
        this.memory = memory;
        this.latest = latest;
        this.from = from;
    }

    public State state() {
        return state;
    }

    /** The newer version, also while it's being installed and after that. */
    public @Nullable Release release() {
        return release;
    }

    public String version() {
        return installed.version;
    }

    /** From 0 to 1, how much of it has been downloaded. */
    public float part() {
        return part;
    }

    /** Whether the player should do something about it. */
    public boolean waits() {
        return release != null && state != State.LOADS;
    }

    // ---------------------------------------------------------------- looking

    /** Whenever the player presses for it. */
    public void again() {
        look();
    }

    /** Every few hours. */
    public void tick() {
        if (looked == 0 || System.nanoTime() - looked > PAUSE) look();
    }

    /** When somebody opens the page about it, but not again and again. */
    public void ask() {
        if (looked == 0 || System.nanoTime() - looked > SOON) look();
    }

    private synchronized void look() {
        if (state == State.LOOKS || state == State.LOADS || state == State.READY) return;
        looked = System.nanoTime();
        State before = state;
        // What's been found stays there meanwhile.
        if (release == null) state = State.LOOKS;
        thread(() -> {
            try {
                Release found = found();
                synchronized (this) {
                    // The player was faster.
                    if (state == State.LOADS || state == State.READY) return;
                    release = found;
                    state = found == null ? State.CURRENT : State.THERE;
                }
            } catch (IOException | RuntimeException e) {
                LOG.info("oPhone couldn't look for a newer version: {}", e.toString());
                if (state == State.LOOKS) state = before == State.CURRENT ? State.CURRENT : State.RESTS;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private @Nullable Release found() throws IOException, InterruptedException {
        try (HttpClient web = web()) {
            HttpResponse<String> answer = web.send(request(latest).header("Accept", "application/vnd.github+json").timeout(Duration.ofSeconds(20)).build(), HttpResponse.BodyHandlers.ofString());
            // There's no release yet.
            if (answer.statusCode() == 404) return null;
            if (answer.statusCode() != 200) throw new IOException("GitHub says " + answer.statusCode());
            Release found = Release.read(JsonParser.parseString(answer.body()).getAsJsonObject(), from, String.valueOf(installed.versions.apply("minecraft")));
            return found != null && Release.newer(found.version(), installed.version) ? found : null;
        }
    }

    private static HttpClient web() {
        return HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15)).build();
    }

    private static HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "oPhone");
    }

    private static void thread(Runnable what) {
        Thread thread = new Thread(what, "oPhone update");
        thread.setDaemon(true);
        thread.start();
    }

    // ---------------------------------------------------------------- installing

    /** Only ever when the player has asked for it. */
    public synchronized void install() {
        Release wanted = release;
        if (wanted == null || state != State.THERE && state != State.FAILED) return;
        part = 0;
        state = State.LOADS;
        thread(() -> {
            try {
                put(wanted);
                part = 1;
                state = State.READY;
                LOG.info("oPhone {} is installed and starts next time", wanted.version());
            } catch (IOException | RuntimeException | NoSuchAlgorithmException e) {
                LOG.warn("oPhone couldn't install version {}", wanted.version(), e);
                state = State.FAILED;
            }
        });
    }

    private void put(Release wanted) throws IOException, NoSuchAlgorithmException {
        Path jar = installed.jar;
        if (jar == null) throw new IOException("the running version isn't a jar in a folder");
        // Fabric only looks at files that end with .jar, so half of one does no harm.
        Path next = jar.resolveSibling(wanted.file() + ".part"), to = jar.resolveSibling(wanted.file());
        if (to.equals(jar)) throw new IOException("the running version has that name already");
        try {
            load(wanted, next);
            fits(next, wanted);
            // First what to delete later, or a stop right here would leave the old one there forever.
            JsonObject note = new JsonObject();
            note.addProperty("old", jar.getFileName().toString());
            Files.createDirectories(memory.getParent());
            Files.writeString(memory, note.toString());
            try {
                Files.move(next, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(next, to, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(next);
        }
        old = jar;
        Runtime.getRuntime().addShutdownHook(new Thread(this::clear, "oPhone update"));
    }

    private void load(Release wanted, Path to) throws IOException, NoSuchAlgorithmException {
        MessageDigest sum = MessageDigest.getInstance("SHA-256");
        long had = 0;
        // The newer way to load something waits forever when the internet is gone in the middle of it.
        HttpURLConnection web = (HttpURLConnection) URI.create(wanted.url()).toURL().openConnection();
        web.setConnectTimeout(15_000);
        web.setReadTimeout(30_000);
        web.setRequestProperty("User-Agent", "oPhone");
        try (InputStream in = web.getInputStream(); OutputStream out = Files.newOutputStream(to)) {
            if (web.getResponseCode() != 200) throw new IOException("GitHub says " + web.getResponseCode());
            byte[] some = new byte[1 << 16];
            for (int count; (count = in.read(some)) >= 0; ) {
                had += count;
                if (had > wanted.size()) throw new IOException("there's more than there should be");
                out.write(some, 0, count);
                sum.update(some, 0, count);
                part = (float) had / wanted.size() * 0.98F;
            }
        } finally {
            web.disconnect();
        }
        if (had != wanted.size() || !HexFormat.of().formatHex(sum.digest()).equals(wanted.sha256())) throw new IOException("it isn't what GitHub says it is");
    }

    /** A version that needs something that isn't here would keep the whole game from starting. */
    private void fits(Path file, Release wanted) throws IOException {
        JsonObject about = about(file);
        if (!about.get("id").getAsString().equals(ID) || !about.get("version").getAsString().equals(wanted.version())) throw new IOException("it's another mod or another version");
        for (Map.Entry<String, JsonElement> needs : about.has("depends") ? about.getAsJsonObject("depends").entrySet() : Set.<Map.Entry<String, JsonElement>>of()) {
            String has = installed.versions.apply(needs.getKey());
            List<String> any = new ArrayList<>();
            if (needs.getValue() instanceof JsonArray all) for (JsonElement one : all) any.add(one.getAsString());
            else any.add(needs.getValue().getAsString());
            try {
                boolean fine = false;
                if (has != null) for (VersionPredicate one : VersionPredicate.parse(any)) fine |= one.test(Version.parse(has));
                if (!fine) throw new IOException("it needs " + needs.getKey() + " " + any + ", and here's " + has);
            } catch (VersionParsingException e) {
                throw new IOException(e);
            }
        }
    }

    private static JsonObject about(Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null) throw new IOException("it isn't a mod");
            return JsonParser.parseString(new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            throw new IOException(e);
        }
    }

    // ---------------------------------------------------------------- what's left of the old one

    /** The version that's been replaced, until it's gone. */
    public @Nullable Path old() {
        return old;
    }

    /** When the game closes. Not earlier, because it's still running from that file. */
    void clear() {
        Path gone = old;
        if (gone != null) gone.toFile().delete();
    }

    /** When the game starts: whatever couldn't be deleted at the end. */
    public void tidy() {
        Path jar = installed.jar;
        if (jar == null) return;
        try {
            // From a download that the game was closed in the middle of.
            try (Stream<Path> all = Files.list(jar.getParent())) {
                for (Path one : all.filter(at -> at.getFileName().toString().matches("ophone-.*\\.jar\\.part")).toList()) Files.deleteIfExists(one);
            }
            if (!Files.isRegularFile(memory)) return;
            String name = JsonParser.parseString(Files.readString(memory)).getAsJsonObject().get("old").getAsString();
            Path before = jar.resolveSibling(Path.of(name).getFileName());
            if (!before.equals(jar) && Files.isRegularFile(before)) {
                JsonObject about = about(before);
                // Still the old one runs, or somebody has put something else there.
                if (!about.get("id").getAsString().equals(ID) || !Release.newer(installed.version, about.get("version").getAsString())) return;
                Files.delete(before);
            }
            Files.delete(memory);
        } catch (IOException | RuntimeException e) {
            LOG.warn("oPhone couldn't delete its old version: {}", e.toString());
        }
    }
}
