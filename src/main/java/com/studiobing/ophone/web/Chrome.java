package com.studiobing.ophone.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/** One running Chrome without a window. It has its own folder, so it never touches the Chrome someone uses. */
final class Chrome {
    interface Events {
        void on(String session, String method, JsonObject params);
    }

    /** Twice as many pixels as the page is wide, like on a real phone, and the most that a tab can ask for. */
    static final int SHARPNESS = 2, SHARPEST = 4;
    private static final List<String> ALWAYS = List.of("--no-first-run", "--no-default-browser-check", "--disable-sync", "--disable-background-mode",
        "--disable-search-engine-choice-screen");
    /** Turning off all updates of its parts would also take away the one for protected videos, so only the large ones nobody needs here are off. */
    private static final List<String> HIDDEN = List.of("--headless=new", "--force-device-scale-factor=" + SHARPEST, "--hide-scrollbars", "--disable-extensions",
        "--disable-background-networking", "--disable-default-apps", "--disable-breakpad", "--no-pings", "--deny-permission-prompts", "--block-new-web-contents",
        "--autoplay-policy=no-user-gesture-required", "--disable-background-timer-throttling", "--disable-renderer-backgrounding",
        "--disable-backgrounding-occluded-windows", "--disable-features=Translate,MediaRouter,HardwareMediaKeyHandling,GlobalMediaControls,CalculateNativeWinOcclusion,"
            + "OptimizationHints,OptimizationGuideModelDownloading,OptimizationGuideOnDeviceModel");

    private final Process process;
    private final AutoCloseable leash;
    private final Map<Integer, CompletableFuture<JsonObject>> waiting = new ConcurrentHashMap<>();
    private final AtomicInteger ids = new AtomicInteger();
    final List<Events> listeners = new CopyOnWriteArrayList<>();
    private final Wire wire;
    private volatile boolean gone;
    /** Such as 159, the number websites go by. */
    final String version;

    Chrome(Path program, Path profile, List<String> more) throws IOException {
        Files.createDirectories(profile);
        List<String> command = new ArrayList<>(List.of(program.toString(), "--user-data-dir=" + profile));
        command.addAll(ALWAYS);
        command.addAll(HIDDEN);
        command.addAll(more);
        command.addAll(keys());
        if (Web.WINDOWS) {
            Path address = profile.resolve("DevToolsActivePort");
            Files.deleteIfExists(address);
            command.add("--remote-debugging-port=0");
            command.add("about:blank");
            process = clean(new ProcessBuilder(command)).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            leash = Leash.on(process);
            wire = Wire.socket(address(address), this::message, this::gone);
        } else {
            command.add("--remote-debugging-pipe");
            command.add("about:blank");
            // Chrome wants its two pipes at places 3 and 4, and Java can only give out 0 and 1.
            command.addAll(0, List.of("/bin/sh", "-c", "exec \"$0\" \"$@\" 3<&0 4>&1 </dev/null >/dev/null 2>&1"));
            process = clean(new ProcessBuilder(command)).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            leash = () -> {
            };
            wire = Wire.pipe(process.getInputStream(), process.getOutputStream(), this::message, this::gone);
        }
        try {
            String product = ask(null, "Browser.getVersion", new JsonObject(), 40).get("product").getAsString();
            version = product.replaceFirst(".*/(\\d+)\\..*", "$1");
        } catch (IOException | RuntimeException e) {
            // Nobody else knows about it yet.
            process.destroyForcibly();
            throw e;
        }
    }

    /**
     * Opens an ordinary window to sign in with. It's a normal Chrome that the game has no connection to: it can't see what's typed there.
     */
    static Process window(Path program, Path profile, String url, List<String> before) throws IOException {
        Files.createDirectories(profile);
        List<String> command = new ArrayList<>(List.of(program.toString()));
        command.addAll(before);
        command.add("--user-data-dir=" + profile);
        command.addAll(ALWAYS);
        command.addAll(keys());
        command.add("--window-size=520,820");
        command.add("--new-window");
        command.add(url);
        return clean(new ProcessBuilder(command)).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    /** Otherwise macOS and Linux ask for a password before Chrome may remember anything. */
    private static List<String> keys() {
        return Web.MAC ? List.of("--use-mock-keychain") : Web.WINDOWS ? List.of() : List.of("--password-store=basic");
    }

    /** Launchers load their own things into the game, and those don't belong in a browser. */
    private static ProcessBuilder clean(ProcessBuilder builder) {
        builder.environment().keySet().removeIf(key -> key.startsWith("DYLD_") || key.equals("LD_PRELOAD") || key.equals("LD_LIBRARY_PATH") || key.equals("JAVA_TOOL_OPTIONS"));
        return builder;
    }

    private URI address(Path file) throws IOException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(40);
        while (System.nanoTime() < end && process.isAlive()) {
            if (Files.isRegularFile(file)) {
                List<String> lines = Files.readAllLines(file);
                if (lines.size() >= 2) return URI.create("ws://127.0.0.1:" + Integer.parseInt(lines.get(0).trim()) + lines.get(1).trim());
            }
            pause(30);
        }
        process.destroyForcibly();
        throw new IOException("The browser didn't start");
    }

    private void message(String text) {
        JsonObject message = JsonParser.parseString(text).getAsJsonObject();
        if (message.has("id")) {
            CompletableFuture<JsonObject> answer = waiting.remove(message.get("id").getAsInt());
            if (answer == null) return;
            if (message.has("error")) answer.completeExceptionally(new IOException(message.getAsJsonObject("error").get("message").getAsString()));
            else answer.complete(message.getAsJsonObject("result"));
            return;
        }
        String session = message.has("sessionId") ? message.get("sessionId").getAsString() : "";
        String method = message.get("method").getAsString();
        JsonObject params = message.getAsJsonObject("params");
        for (Events listener : listeners) {
            try {
                listener.on(session, method, params);
            } catch (RuntimeException e) {
                Web.LOG.warn("oPhone couldn't handle {}", method, e);
            }
        }
    }

    private void gone() {
        gone = true;
        waiting.values().forEach(answer -> answer.completeExceptionally(new IOException("The browser is gone")));
        waiting.clear();
    }

    boolean running() {
        return !gone && process.isAlive();
    }

    /** Doesn't wait for anything. */
    CompletableFuture<JsonObject> send(String session, String method, JsonObject params) {
        CompletableFuture<JsonObject> answer = new CompletableFuture<>();
        int id = ids.incrementAndGet();
        JsonObject message = new JsonObject();
        message.addProperty("id", id);
        message.addProperty("method", method);
        message.add("params", params);
        if (session != null) message.addProperty("sessionId", session);
        waiting.put(id, answer);
        try {
            if (gone) throw new IOException("The browser is gone");
            wire.send(message.toString());
        } catch (IOException e) {
            waiting.remove(id);
            answer.completeExceptionally(e);
        }
        return answer;
    }

    /** Waits for the answer, so never on the game's own thread. */
    JsonObject ask(String session, String method, JsonObject params, int seconds) throws IOException {
        try {
            return send(session, method, params).get(seconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new IOException("No answer to " + method, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IOException(method + ": " + e.getCause().getMessage(), e.getCause());
        }
    }

    /** Lets Chrome save its sign-ins before it goes. */
    void close() {
        if (running()) send(null, "Browser.close", new JsonObject());
        try {
            if (!process.waitFor(4, TimeUnit.SECONDS)) wire.close();
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
        wire.close();
        try {
            leash.close();
        } catch (Exception ignored) {
        }
    }

    static void pause(int milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
