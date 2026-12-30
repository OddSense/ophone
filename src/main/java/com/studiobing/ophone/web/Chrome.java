package com.studiobing.ophone.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

        /** A tab that one of the pages has opened wants to go there. */
        default void popup(String opener, String url) {
        }
    }

    /** Twice as many pixels as the page is wide, like on a real phone, and the most that a tab can ask for. */
    static final int SHARPNESS = 2, SHARPEST = 4;
    /** How long it may take to start itself again, in seconds. */
    static final int RESTART = 15;
    private static final List<String> ALWAYS = List.of("--no-first-run", "--no-default-browser-check", "--disable-sync", "--disable-background-mode",
        "--disable-search-engine-choice-screen");
    /** Turning off all updates of its parts would also take away the one for protected videos, so only the large ones nobody needs here are off. */
    private static final List<String> HIDDEN = List.of("--headless=new", "--force-device-scale-factor=" + SHARPEST, "--hide-scrollbars", "--disable-extensions",
        "--disable-background-networking", "--disable-default-apps", "--disable-breakpad", "--no-pings", "--deny-permission-prompts",
        "--autoplay-policy=no-user-gesture-required", "--disable-background-timer-throttling", "--disable-renderer-backgrounding",
        "--disable-backgrounding-occluded-windows", "--disable-features=Translate,MediaRouter,HardwareMediaKeyHandling,GlobalMediaControls,CalculateNativeWinOcclusion,"
            + "OptimizationHints,OptimizationGuideModelDownloading,OptimizationGuideOnDeviceModel");

    /** Not always the one that was started: {@link Lock}. */
    private final ProcessHandle program;
    private final AutoCloseable leash;
    private final Map<Integer, CompletableFuture<JsonObject>> waiting = new ConcurrentHashMap<>();
    private final AtomicInteger ids = new AtomicInteger();
    final List<Events> listeners = new CopyOnWriteArrayList<>();
    private final Wire wire;
    private volatile boolean gone;
    private JsonObject itself;
    /** Such as 159, the number websites go by. */
    final String version;

    Chrome(Path program, Path profile, List<String> more) throws IOException {
        this(program, profile, more, Web.WINDOWS);
    }

    /** @param socket whether to talk to it over a socket, the way it has to be on Windows */
    Chrome(Path file, Path profile, List<String> more, boolean socket) throws IOException {
        Files.createDirectories(profile);
        List<String> command = new ArrayList<>(List.of(file.toString(), "--user-data-dir=" + profile));
        command.addAll(ALWAYS);
        command.addAll(HIDDEN);
        command.addAll(more);
        command.addAll(keys());
        Process process;
        if (socket) {
            // It would only open another window there and end.
            if (!free(profile)) throw new IOException("Something else uses the browser's folder, like another game or a window to sign in with");
            Path address = profile.resolve("DevToolsActivePort");
            Files.deleteIfExists(address);
            command.add("--remote-debugging-port=0");
            command.add("about:blank");
            process = clean(new ProcessBuilder(command)).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            AutoCloseable first = Web.WINDOWS ? Leash.on(process.pid()) : () -> {
            };
            wire = Wire.socket(address(address, process, profile), this::message, this::gone);
            ProcessHandle now = process.toHandle();
            if (!process.isAlive()) {
                now = restarted();
                Web.LOG.info("oPhone's browser started itself again, which it does when the game runs as an administrator");
                if (Web.WINDOWS) first = both(first, Leash.on(now.pid()));
            }
            program = now;
            leash = first;
        } else {
            command.add("--remote-debugging-pipe");
            command.add("about:blank");
            // Chrome wants its two pipes at places 3 and 4, and Java can only give out 0 and 1.
            command.addAll(0, List.of("/bin/sh", "-c", "exec \"$0\" \"$@\" 3<&0 4>&1 </dev/null >/dev/null 2>&1"));
            process = clean(new ProcessBuilder(command)).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            leash = () -> {
            };
            wire = Wire.pipe(process.getInputStream(), process.getOutputStream(), this::message, this::gone);
            program = process.toHandle();
        }
        try {
            String product = ask(null, "Browser.getVersion", new JsonObject(), 40).get("product").getAsString();
            version = product.replaceFirst(".*/(\\d+)\\..*", "$1");
            JsonArray pages = new JsonArray();
            pages.add(Tab.json("type", "page"));
            // Every new page waits until it's clear whether it belongs here.
            ask(null, "Target.setAutoAttach", Tab.json("autoAttach", true, "waitForDebuggerOnStart", true, "flatten", true, "filter", pages), 20);
        } catch (IOException | RuntimeException e) {
            // Nobody else knows about it yet.
            program.destroyForcibly();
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

    /**
     * What it says about itself in a window. An answer that a site got there only counts for the browser that gave it, so the phone may not call itself
     * anything else afterwards. Null if it doesn't tell.
     */
    synchronized JsonObject itself() {
        if (itself != null) return itself;
        String target = null;
        try {
            target = page(true, 10);
            String session = ask(null, "Target.attachToTarget", Tab.json("targetId", target, "flatten", true), 10).get("sessionId").getAsString();
            // One of its own pages, as it only tells the ones that nobody else can read.
            ask(session, "Page.navigate", Tab.json("url", "chrome://version/"), 10);
            for (int i = 0; i < 40; i++) {
                JsonObject result = ask(session, "Runtime.evaluate", Tab.json("awaitPromise", true, "returnByValue", true, "expression", """
                    (async () => navigator.userAgentData ? JSON.stringify({userAgent: navigator.userAgent, platform: navigator.platform, userAgentMetadata:
                        await navigator.userAgentData.getHighEntropyValues(['architecture', 'bitness', 'model', 'platformVersion', 'fullVersionList', 'wow64', 'formFactors'])}) : '')()"""), 10).getAsJsonObject("result");
                String said = result.has("value") ? result.get("value").getAsString() : "";
                if (!said.isEmpty()) {
                    JsonObject is = JsonParser.parseString(said).getAsJsonObject();
                    is.addProperty("userAgent", is.get("userAgent").getAsString().replace("HeadlessChrome", "Chrome"));
                    return itself = is;
                }
                pause(50);
            }
            Web.LOG.warn("oPhone's browser doesn't say what it is");
        } catch (IOException | RuntimeException e) {
            Web.LOG.warn("oPhone's browser doesn't say what it is", e);
        } finally {
            if (target != null) send(null, "Target.closeTarget", Tab.json("targetId", target));
        }
        return null;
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

    private static boolean free(Path profile) {
        try {
            return Lock.free(profile, 3);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** The one that answers, by its own word. */
    private ProcessHandle restarted() throws IOException {
        for (com.google.gson.JsonElement one : ask(null, "SystemInfo.getProcessInfo", new JsonObject(), 20).getAsJsonArray("processInfo")) {
            JsonObject about = one.getAsJsonObject();
            if (about.get("type").getAsString().equals("browser")) return ProcessHandle.of(about.get("id").getAsLong()).orElseThrow(() -> new IOException("The browser is gone"));
        }
        throw new IOException("The browser is gone");
    }

    private static AutoCloseable both(AutoCloseable one, AutoCloseable other) {
        return () -> {
            one.close();
            other.close();
        };
    }

    /** Where to talk to it. The program that was started may end before that, as long as another one goes on with the folder. */
    private static URI address(Path file, Process process, Path profile) throws IOException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(40), ended = 0;
        while (System.nanoTime() < end) {
            if (!process.isAlive()) {
                if (process.exitValue() != 0) break;
                if (ended == 0) ended = System.nanoTime();
                if (System.nanoTime() - ended > TimeUnit.SECONDS.toNanos(RESTART) && !Lock.used(profile)) break;
            }
            if (Files.isRegularFile(file)) {
                List<String> lines = Files.readAllLines(file);
                if (lines.size() >= 2) return URI.create("ws://127.0.0.1:" + Integer.parseInt(lines.get(0).trim()) + lines.get(1).trim());
            }
            pause(30);
        }
        String why = process.isAlive() ? "" : ", it ended with " + process.exitValue();
        process.destroyForcibly();
        ProcessHandle.of(Lock.owner(profile)).ifPresent(ProcessHandle::destroyForcibly);
        throw new IOException("The browser didn't start" + why);
    }

    /** What the phone's own pages start with, so they can be told from the ones that websites open. */
    private static final String OWN = "about:blank#ophone";
    /** Empty tabs that websites have opened: which one has, by the session. The oldest one is first. */
    private final Map<String, String[]> empty = new LinkedHashMap<>();

    /** A new page of the phone's own. @return its number */
    String page(boolean background, int seconds) throws IOException {
        return ask(null, "Target.createTarget", Tab.json("url", OWN, "background", background), seconds).get("targetId").getAsString();
    }

    /**
     * Nobody would ever see a tab that a website opens, but it would go on in there, and Roblox for one only plays in a single tab. So it's closed before
     * it has loaded anything, and {@link Tab} goes where it would have gone.
     */
    private void opened(JsonObject params) {
        JsonObject about = params.getAsJsonObject("targetInfo");
        if (!about.get("type").getAsString().equals("page") || !params.get("waitingForDebugger").getAsBoolean()) return;
        String its = params.get("sessionId").getAsString(), target = about.get("targetId").getAsString(), url = about.get("url").getAsString();
        if (url.equals(OWN)) {
            send(its, "Runtime.runIfWaitingForDebugger", new JsonObject());
            send(null, "Target.detachFromTarget", Tab.json("sessionId", its));
            return;
        }
        if (about.has("openerId") && (url.isEmpty() || url.equals("about:blank"))) {
            // Some open an empty one first, and only then say where it goes.
            JsonArray all = new JsonArray();
            all.add(Tab.json("urlPattern", "*"));
            send(its, "Fetch.enable", Tab.json("patterns", all));
            send(its, "Runtime.runIfWaitingForDebugger", new JsonObject());
            empty.put(its, new String[]{about.get("openerId").getAsString(), target});
            if (empty.size() > 4) send(null, "Target.closeTarget", Tab.json("targetId", empty.remove(empty.keySet().iterator().next())[1]));
        } else send(null, "Target.closeTarget", Tab.json("targetId", target));
    }

    /** @return whether that was about a tab that a website has opened */
    private boolean opened(String session, String method, JsonObject params) {
        if (session.isEmpty() && method.equals("Target.attachedToTarget")) {
            opened(params);
            return true;
        }
        if (session.isEmpty() && method.equals("Target.detachedFromTarget")) empty.remove(params.get("sessionId").getAsString());
        if (!method.equals("Fetch.requestPaused")) return false;
        String[] one = empty.remove(session);
        if (one == null) return false;
        send(null, "Target.closeTarget", Tab.json("targetId", one[1]));
        String url = params.getAsJsonObject("request").get("url").getAsString();
        for (Events listener : listeners) listener.popup(one[0], url);
        return true;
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
        try {
            if (opened(session, method, params)) return;
        } catch (RuntimeException e) {
            Web.LOG.warn("oPhone couldn't handle a new tab", e);
        }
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
        return !gone && program.isAlive();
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
            if (!ended(4)) wire.close();
            if (!ended(2)) {
                program.descendants().forEach(ProcessHandle::destroyForcibly);
                program.destroyForcibly();
            }
        } catch (InterruptedException e) {
            program.destroyForcibly();
            Thread.currentThread().interrupt();
        }
        wire.close();
        try {
            leash.close();
        } catch (Exception ignored) {
        }
    }

    private boolean ended(int seconds) throws InterruptedException {
        try {
            program.onExit().get(seconds, TimeUnit.SECONDS);
            return true;
        } catch (TimeoutException | java.util.concurrent.ExecutionException e) {
            return !program.isAlive();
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
