package com.studiobing.ophone.pocket;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Getting the newest release, from a made-up Mojang on this computer. */
class ShelfTest {
    private static final List<String> SYSTEMS = List.of("mac-os-arm64", "mac-os", "windows-x64", "windows-arm64", "windows-x86", "linux", "linux-i386", "linux-arm64");
    @TempDir
    Path folder;
    private HttpServer server;
    private final Map<String, byte[]> files = new ConcurrentHashMap<>();
    private final List<String> asked = new CopyOnWriteArrayList<>();
    /** These arrive damaged the first time. */
    private final Set<String> damaged = ConcurrentHashMap.newKeySet();
    private final List<Second.Load> loads = new CopyOnWriteArrayList<>();
    private Shelf shelf;
    private JsonArray versions;

    @BeforeEach
    void opens() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newCachedThreadPool(what -> {
            Thread thread = new Thread(what);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            asked.add(path);
            loads.add(shelf.gets());
            byte[] file = files.get(path);
            if (file == null) exchange.sendResponseHeaders(404, -1);
            else {
                if (damaged.remove(path)) {
                    file = file.clone();
                    file[0]++;
                }
                exchange.sendResponseHeaders(200, file.length);
                exchange.getResponseBody().write(file);
            }
            exchange.close();
        });
        server.start();
        versions = new JsonArray();
        shelf = shelf("1.0", URI.create(at("/releases.json")));
    }

    @AfterEach
    void closes() {
        server.stop(0);
    }

    private String at(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    private Shelf shelf(String version, URI releases) {
        return new Shelf(folder.resolve("shelf"), folder.resolve("launcher"), new Shelf.Source(releases, URI.create(at("/java.json")), at("/sounds/"), from -> "127.0.0.1".equals(from.getHost())),
            new Shelf.Player("Milo", "0123456789abcdef0123456789abcdef"), version);
    }

    private static String print(byte[] all) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(all));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private JsonObject put(String path, byte[] file) {
        files.put(path, file);
        JsonObject one = new JsonObject();
        one.addProperty("sha1", print(file));
        one.addProperty("size", file.length);
        one.addProperty("url", at(path));
        return one;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** A release with the real window library in it, and everything else made up. */
    private void release(String id, String... sounds) throws IOException {
        JsonObject version = JsonParser.parseString("""
            {"id": "%s", "type": "release", "mainClass": "net.minecraft.client.main.Main", "javaVersion": {"component": "java-runtime-omega", "majorVersion": 99},
             "arguments": {"jvm": [{"rules": [{"action": "allow", "os": {"name": "osx"}}], "value": ["-XstartOnFirstThread"]}, {"rules": [{"action": "allow", "os": {"name": "solaris"}}], "value": "-Dnever=1"},
               "-Djava.library.path=${natives_directory}/java", "-Dminecraft.launcher.brand=${launcher_name}", "-cp", "${classpath}"],
              "game": ["--username", "${auth_player_name}", "--version", "${version_name}", "--gameDir", "${game_directory}", "--assetsDir", "${assets_root}", "--assetIndex", "${assets_index_name}", "--uuid", "${auth_uuid}",
               "--accessToken", "${auth_access_token}", {"rules": [{"action": "allow", "features": {"is_demo_user": true}}], "value": "--demo"}]}}""".formatted(id)).getAsJsonObject();
        JsonArray libraries = new JsonArray();
        for (String file : System.getProperty("window").split(File.pathSeparator)) libraries.add(library("org/lwjgl/" + Path.of(file).getFileName(), Files.readAllBytes(Path.of(file)), null));
        libraries.add(library("extra/" + id + ".jar", bytes("only in " + id), null));
        libraries.add(library("solaris/never.jar", bytes("never"), "[{\"action\": \"allow\", \"os\": {\"name\": \"solaris\"}}]"));
        version.add("libraries", libraries);
        JsonObject client = new JsonObject();
        client.add("client", put("/" + id + "/client.jar", bytes("the game " + id)));
        version.add("downloads", client);
        JsonObject objects = new JsonObject();
        for (String sound : sounds) {
            byte[] what = bytes(sound);
            JsonObject one = new JsonObject();
            one.addProperty("hash", print(what));
            one.addProperty("size", what.length);
            objects.add("minecraft/sounds/" + sound, one);
            files.put("/sounds/" + print(what).substring(0, 2) + "/" + print(what), what);
        }
        JsonObject index = new JsonObject();
        index.add("objects", objects);
        JsonObject asset = put("/" + id + "/index.json", bytes(index.toString()));
        asset.addProperty("id", "index-" + id);
        version.add("assetIndex", asset);

        JsonObject java = new JsonObject(), all = new JsonObject();
        for (String program : List.of("bin/java", "bin/javaw.exe", "jre.bundle/Contents/Home/bin/java")) {
            JsonObject raw = new JsonObject(), one = new JsonObject();
            raw.add("raw", put("/java/" + program, bytes("java of " + program)));
            one.addProperty("type", "file");
            one.addProperty("executable", true);
            one.add("downloads", raw);
            all.add(program, one);
        }
        all.add("sign", JsonParser.parseString("{\"type\": \"link\", \"target\": \"bin/java\"}"));
        all.add("empty", JsonParser.parseString("{\"type\": \"directory\"}"));
        java.add("files", all);
        JsonObject systems = new JsonObject(), offer = new JsonObject(), component = new JsonObject();
        offer.add("manifest", put("/java/files.json", bytes(java.toString())));
        JsonArray offers = new JsonArray();
        offers.add(offer);
        component.add("java-runtime-omega", offers);
        for (String system : SYSTEMS) systems.add(system, component);
        files.put("/java.json", bytes(systems.toString()));
        list(id, version);
    }

    private JsonObject library(String path, byte[] file, String rules) {
        JsonObject artifact = put("/libraries/" + path, file), downloads = new JsonObject(), one = new JsonObject();
        artifact.addProperty("path", path);
        downloads.add("artifact", artifact);
        one.add("downloads", downloads);
        if (rules != null) one.add("rules", JsonParser.parseString(rules));
        return one;
    }

    private void list(String id, JsonObject version) {
        JsonObject one = put("/" + id + ".json", bytes(version.toString()));
        one.addProperty("id", id);
        versions.add(one);
        JsonObject latest = new JsonObject(), releases = new JsonObject();
        latest.addProperty("release", id);
        latest.addProperty("snapshot", "nobody wants that");
        releases.add("latest", latest);
        releases.add("versions", versions);
        files.put("/releases.json", bytes(releases.toString()));
    }

    private static String version(List<String> command) {
        return command.get(command.indexOf("--version") + 1);
    }

    private List<String> command(Shelf from) throws Exception {
        return from.command(folder.resolve("home"), 1000, 462);
    }

    @Test
    void gets() throws Exception {
        release("30.1", "click", "rain", "hello");
        // The launcher has one of them already, and another one that's broken.
        for (String one : List.of("rain", "hello")) {
            Path there = folder.resolve("launcher/objects/" + print(bytes(one)).substring(0, 2) + "/" + print(bytes(one)));
            Files.createDirectories(there.getParent());
            Files.writeString(there, one.equals("rain") ? one : "hallo");
        }
        damaged.add("/30.1/client.jar");
        List<String> command = command(shelf);
        String line = String.join(" ", command);
        Path own = folder.resolve("shelf"), version = own.resolve("versions/30.1");
        assertEquals("the game 30.1", Files.readString(version.resolve("client.jar")));
        assertEquals(2, asked.stream().filter("/30.1/client.jar"::equals).count(), "once more, as it was damaged");
        for (String one : List.of("click", "rain", "hello")) assertEquals(one, Files.readString(own.resolve("assets/objects/" + print(bytes(one)).substring(0, 2) + "/" + print(bytes(one)))));
        assertFalse(asked.stream().anyMatch(path -> path.endsWith(print(bytes("rain")))), "that one was here");
        assertTrue(asked.stream().anyMatch(path -> path.endsWith(print(bytes("hello")))), "that one was broken");
        assertFalse(asked.contains("/libraries/solaris/never.jar") || line.contains("never"), line);
        Path program = Path.of(command.get(0));
        assertTrue(Files.isExecutable(program) && Files.readString(program).startsWith("java of"), command.get(0));
        assertTrue(Files.isSymbolicLink(own.resolve("java/java-runtime-omega/files/sign")) && Files.isDirectory(own.resolve("java/java-runtime-omega/files/empty")));
        assertTrue(loads.stream().anyMatch(Second.Load::is), "there was something to wait for");
        assertEquals(Second.Load.NOTHING, shelf.gets());

        int main = command.indexOf("com.studiobing.ophone.pocket.Inside");
        assertEquals(List.of("net.minecraft.client.main.Main", "1000x462", "--username", "Milo", "--version", "30.1", "--gameDir", folder.resolve("home").toString(), "--assetsDir", own.resolve("assets").toString(), "--assetIndex", "index-30.1", "--uuid",
            "0123456789abcdef0123456789abcdef", "--accessToken", "0", "--width", "1000", "--height", "462", "--disableMultiplayer", "--graphicsBackend", "opengl"), command.subList(main + 1, command.size()));
        String[] path = command.get(command.indexOf("-cp") + 1).split(File.pathSeparator);
        assertTrue(path[0].contains("window-") && path[path.length - 1].endsWith("client.jar"), "the phone's changes first");
        for (String one : path) assertTrue(Files.isRegularFile(Path.of(one)), one);
        assertTrue(line.contains("-Djava.library.path=" + own.resolve("natives/30.1") + "/java") && line.contains("-Dminecraft.launcher.brand=oPhone") && !line.contains("--demo") && !line.contains("${"), line);

        // The next time there's nothing to get, except for the question whether there's a newer one.
        asked.clear();
        assertEquals(command, command(shelf));
        assertEquals(List.of("/releases.json"), asked);
        shelf.works();

        // A newer one. What both have stays.
        release("30.2", "click", "thunder");
        asked.clear();
        command = command(shelf);
        assertEquals("30.2", version(command));
        assertFalse(asked.contains("/libraries/org/lwjgl/" + Path.of(System.getProperty("window").split(File.pathSeparator)[0]).getFileName()) || asked.contains("/java/bin/java"), asked.toString());
        assertTrue(Files.exists(version), "until the new one has shown that it works");
        shelf.works();
        assertFalse(Files.exists(version) || Files.exists(own.resolve("libraries/extra/30.1.jar")) || Files.exists(own.resolve("assets/objects/" + print(bytes("rain")).substring(0, 2) + "/" + print(bytes("rain")))));
        assertEquals("rain", Files.readString(folder.resolve("launcher/objects/" + print(bytes("rain")).substring(0, 2) + "/" + print(bytes("rain")))), "the launcher keeps its own");
        asked.clear();
        assertEquals(command, command(shelf));
        assertEquals(List.of("/releases.json"), asked, "nothing that's needed is gone");

        // Without internet it's the one that's here.
        server.stop(0);
        assertEquals(command, command(shelf));
        Shelf.clear(own);
        assertFalse(Files.exists(own));
        IOException none = assertThrows(IOException.class, () -> command(shelf));
        assertTrue(none.getMessage().contains("no Minecraft on this computer"), none.getMessage());
    }

    @Test
    void fails() throws Exception {
        release("30.1", "click");
        command(shelf);
        shelf.works();
        release("30.2", "click");
        assertEquals("30.2", version(command(shelf)));
        assertTrue(shelf.failed(), "once more");
        asked.clear();
        assertEquals("30.2", version(command(shelf)));
        assertTrue(shelf.failed(), "there's the one from before");
        assertEquals("30.1", version(command(shelf)), "that one has worked");
        assertFalse(asked.contains("/30.2/client.jar"), "its files were fine");
        shelf.works();
        // A newer oPhone may know better, and so may a newer Minecraft.
        assertEquals("30.2", version(command(shelf("1.1", URI.create(at("/releases.json"))))));
        for (int i = 0; i < 2; i++) {
            command(shelf);
            shelf.failed();
        }
        release("30.3", "click");
        assertEquals("30.3", version(command(shelf)));

        // Nothing has ever worked here: it's the one that oPhone was made with.
        Shelf.clear(folder.resolve("shelf"));
        release(Shelf.KNOWN, "click");
        release("31.1", "click");
        for (int i = 0; i < 2; i++) {
            assertEquals("31.1", version(command(shelf)));
            assertTrue(shelf.failed());
        }
        assertEquals(Shelf.KNOWN, version(command(shelf)));
        assertTrue(shelf.failed());
        command(shelf);
        assertFalse(shelf.failed(), "there's nothing else to try");
    }

    /** Whatever a list says, nothing ends up outside of the folder, and nothing comes from anywhere else. */
    @Test
    void trusts() throws Exception {
        for (String bad : List.of("../../outside.jar", "/outside.jar", "a/../../../../outside.jar")) {
            release("30.1", "click");
            JsonObject version = JsonParser.parseString(new String(files.get("/30.1.json"), StandardCharsets.UTF_8)).getAsJsonObject();
            version.getAsJsonArray("libraries").add(library(bad, bytes("bad"), null));
            list("30.1b", version);
            assertThrows(IOException.class, () -> command(shelf), bad);
            versions = new JsonArray();
        }
        release("30.1", "click");
        JsonObject version = JsonParser.parseString(new String(files.get("/30.1.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        version.getAsJsonObject("downloads").getAsJsonObject("client").addProperty("url", "http://localhost:" + server.getAddress().getPort() + "/30.1/client.jar");
        list("30.1c", version);
        IOException other = assertThrows(IOException.class, () -> command(shelf));
        assertEquals("That's not from Mojang", other.getMessage());
        try (Stream<Path> all = Files.walk(folder)) {
            assertEquals(List.of(), all.filter(one -> one.getFileName().toString().equals("outside.jar")).toList());
        }
        for (String good : List.of("https://piston-data.mojang.com/a", "https://libraries.minecraft.net/a", "https://resources.download.minecraft.net/a")) assertTrue(Shelf.Source.MOJANG.trusted().test(URI.create(good)), good);
        for (String bad : List.of("http://piston-data.mojang.com/a", "https://mojang.com.example.com/a", "https://notmojang.com/a", "https://example.com/.mojang.com", "file:///a")) assertFalse(Shelf.Source.MOJANG.trusted().test(URI.create(bad)), bad);
    }

    @Test
    void rules() {
        List<String> all = new ArrayList<>(Shelf.words(JsonParser.parseString("[\"a ${b}\", {\"value\": [\"c\", \"${d}\"]}, {\"rules\": [{\"action\": \"allow\"}, {\"action\": \"disallow\", \"os\": {\"name\": \"solaris\"}}], \"value\": \"e\"}]").getAsJsonArray(), Map.of("b", "1", "d", "2")));
        assertEquals(List.of("a 1", "c", "2", "e"), all);
        assertTrue(Shelf.allowed(null));
        assertFalse(Shelf.allowed(JsonParser.parseString("[{\"action\": \"allow\", \"os\": {\"arch\": \"x86\"}}]").getAsJsonArray()) && !System.getProperty("os.arch").contains("86"));
    }
}
