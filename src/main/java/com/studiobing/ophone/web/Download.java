package com.studiobing.ophone.web;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.DoubleConsumer;
import java.util.stream.Stream;

/**
 * Finds the Chrome that shows the websites. Windows and Linux use the one that's installed. On a Mac, links clicked in other programs would open in the
 * hidden one and never be seen, so it gets a separate copy that Google makes for programs like this one.
 */
final class Download {
    private static final URI LIST = URI.create("https://googlechromelabs.github.io/chrome-for-testing/last-known-good-versions-with-downloads.json");
    private static final String FROM = "https://storage.googleapis.com/chrome-for-testing-public/";
    private static final String DONE = "done", CHECKED = "checked";
    private static final int CHECK_DAYS = 14;

    /** Null if there's none yet. */
    static Path find(Path folder) {
        if (Web.MAC) return newest(folder.resolve("chrome"));
        if (Web.WINDOWS) {
            for (String place : List.of("Google\\Chrome\\Application\\chrome.exe", "Microsoft\\Edge\\Application\\msedge.exe", "BraveSoftware\\Brave-Browser\\Application\\brave.exe")) {
                for (String root : List.of("ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA")) {
                    String at = System.getenv(root);
                    if (at != null && Files.isRegularFile(Path.of(at, place))) return Path.of(at, place);
                }
            }
            return null;
        }
        String path = System.getenv("PATH");
        for (String name : List.of("google-chrome-stable", "google-chrome", "microsoft-edge-stable", "brave-browser-stable", "brave-browser", "chromium", "chromium-browser")) {
            for (String at : (path == null ? "/usr/bin" : path).split(":")) if (!at.isEmpty() && Files.isExecutable(Path.of(at, name))) return Path.of(at, name);
        }
        return null;
    }

    private static Path newest(Path folder) {
        try (Stream<Path> versions = Files.list(folder)) {
            return versions.filter(version -> Files.exists(version.resolve(DONE))).max(Comparator.comparing(Path::getFileName, Download::compare)).map(Download::program).orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static Path program(Path version) {
        return version.resolve(platform().equals("mac-arm64") ? "chrome-mac-arm64" : "chrome-mac-x64").resolve("Google Chrome for Testing.app/Contents/MacOS/Google Chrome for Testing");
    }

    /** By number, so 100 comes after 99. */
    static int compare(Path one, Path other) {
        return Arrays.compare(numbers(one), numbers(other));
    }

    private static int[] numbers(Path version) {
        return Arrays.stream(version.toString().split("\\.")).mapToInt(part -> part.matches("\\d{1,9}") ? Integer.parseInt(part) : -1).toArray();
    }

    private static String platform() {
        return System.getProperty("os.arch").contains("aarch64") ? "mac-arm64" : "mac-x64";
    }

    /** Gets the newest one from Google. The one before that stays until the new one is complete. */
    static void get(Path folder, DoubleConsumer progress) throws IOException, InterruptedException {
        Path all = folder.resolve("chrome");
        Files.createDirectories(all);
        HttpClient web = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
        HttpResponse<String> list = web.send(HttpRequest.newBuilder(LIST).timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
        if (list.statusCode() != 200) throw new IOException("Google said " + list.statusCode());
        JsonObject stable = JsonParser.parseString(list.body()).getAsJsonObject().getAsJsonObject("channels").getAsJsonObject("Stable");
        String version = stable.get("version").getAsString();
        String url = null;
        for (JsonElement one : stable.getAsJsonObject("downloads").getAsJsonArray("chrome")) {
            if (one.getAsJsonObject().get("platform").getAsString().equals(platform())) url = one.getAsJsonObject().get("url").getAsString();
        }
        if (url == null || !url.startsWith(FROM) || !version.matches("[0-9.]+")) throw new IOException("No Chrome for this computer");
        Files.writeString(all.resolve(CHECKED), version);
        Path home = all.resolve(version);
        if (Files.exists(home.resolve(DONE))) return;
        delete(home);
        Files.createDirectories(home);
        Path zip = home.resolve("chrome.zip");
        HttpResponse<InputStream> file = web.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofInputStream());
        long size = file.headers().firstValueAsLong("content-length").orElse(-1), got = 0;
        if (file.statusCode() != 200) throw new IOException("Google said " + file.statusCode());
        try (InputStream in = file.body(); OutputStream out = Files.newOutputStream(zip)) {
            byte[] part = new byte[1 << 16];
            for (int read; (read = in.read(part)) >= 0; ) {
                out.write(part, 0, read);
                got += read;
                if (size > 0) progress.accept((double) got / size);
            }
        }
        if (size > 0 && got != size) throw new IOException("The download stopped early");
        // Keeps the links and permissions inside, which Java would lose.
        Process unzip = new ProcessBuilder("/usr/bin/ditto", "-x", "-k", zip.toString(), home.toString()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        if (!unzip.waitFor(3, TimeUnit.MINUTES) || unzip.exitValue() != 0 || !Files.isExecutable(program(home))) throw new IOException("Couldn't unpack Chrome");
        Files.delete(zip);
        Files.writeString(home.resolve(DONE), version);
    }

    /** It has no updates of its own, and people sign in with it. */
    static boolean old(Path folder) {
        if (!Web.MAC) return false;
        try {
            return Files.getLastModifiedTime(folder.resolve("chrome").resolve(CHECKED)).toMillis() < System.currentTimeMillis() - TimeUnit.DAYS.toMillis(CHECK_DAYS);
        } catch (IOException e) {
            return true;
        }
    }

    /** Only while none of them is running. */
    static void tidy(Path folder) {
        Path newest = Web.MAC ? newest(folder.resolve("chrome")) : null;
        if (newest == null) return;
        try (Stream<Path> versions = Files.list(folder.resolve("chrome"))) {
            for (Path version : versions.filter(Files::isDirectory).toList()) if (!newest.startsWith(version)) delete(version);
        } catch (IOException ignored) {
        }
    }

    private static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) return;
        try (Stream<Path> all = Files.walk(folder)) {
            for (Path one : all.sorted(Comparator.reverseOrder()).toList()) Files.delete(one);
        }
    }

    private Download() {
    }
}
