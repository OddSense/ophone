package com.studiobing.ophone.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * What packs a live into pieces, or plays the ones of somebody else, as only a browser has what that takes. Like {@link Telephone} it's on a page of our own
 * that never touches the internet, in a browser of its own that goes away with it. It either goes out or comes in, never both.
 */
public final class Broadcast implements Chrome.Events {
    /** Always on another thread than the game's own. */
    public interface Ear {
        /** The next few seconds of what goes out. */
        default void piece(int number, int milliseconds, byte[] what) {
        }

        /** What somebody else's live looks like now, as a JPEG. */
        default void picture(byte[] jpeg) {
        }

        /** Whether it can hear the player. */
        default void microphone(boolean there) {
        }

        /** It won't work anymore. */
        void broken();
    }

    private interface Job {
        void run() throws IOException;
    }

    private static final String PLACE = "https://live.invalid/", PAGE = "<!doctype html><meta charset=\"utf-8\"><script>" + Tab.hearing("live.js") + "</script>";
    /** Two browsers can't have the same folder, and one takes a moment to go away. So they take turns with two of them, and nobody has to wait. */
    private static final Map<Path, Broadcast> LAST = new ConcurrentHashMap<>();
    private static int turn;

    private final Path folder, profile;
    private final List<String> more;
    private final Ear ear;
    private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "oPhone live");
        thread.setDaemon(true);
        return thread;
    });
    private Broadcast before;
    private final CountDownLatch gone = new CountDownLatch(1);
    private volatile Chrome chrome;
    private volatile String session = "";
    private volatile boolean over, failed;
    private volatile float volume = -1;
    private volatile boolean ready;

    Broadcast(Path folder, List<String> more, Ear ear) {
        this.folder = folder;
        this.more = more;
        this.ear = ear;
        synchronized (LAST) {
            profile = folder.resolve(turn++ % 2 == 0 ? "live" : "live-2");
        }
        before = LAST.put(profile, this);
        run(this::open);
    }

    private void run(Job job) {
        try {
            work.execute(() -> {
                if (over || failed) return;
                try {
                    job.run();
                } catch (IOException | RuntimeException e) {
                    if (over) return;
                    failed = true;
                    Web.LOG.warn("oPhone couldn't go on with a live: {} at {}", e.getClass().getSimpleName(), e.getStackTrace()[0]);
                    ear.broken();
                }
            });
        } catch (RejectedExecutionException ignored) {
            // It's over.
        }
    }

    private void open() throws IOException {
        Path program = Download.find(folder);
        if (program == null) throw new IOException("There's no Chrome");
        if (before != null) try {
            before.gone.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
        before = null;
        chrome = new Chrome(program, profile, more);
        // It was closed while that started.
        if (over) {
            chrome.close();
            return;
        }
        for (String what : List.of("camera", "microphone")) {
            JsonObject may = Tab.json("setting", what.equals("camera") ? "denied" : "granted");
            if (what.equals("microphone")) may.addProperty("origin", PLACE.substring(0, PLACE.length() - 1));
            may.add("permission", Tab.json("name", what));
            chrome.ask(null, "Browser.setPermission", may, 10);
        }
        String target = chrome.page(false, 20);
        session = chrome.ask(null, "Target.attachToTarget", Tab.json("targetId", target, "flatten", true), 20).get("sessionId").getAsString();
        chrome.listeners.add(this);
        JsonArray all = new JsonArray();
        all.add(Tab.json("urlPattern", "*"));
        chrome.ask(session, "Fetch.enable", Tab.json("patterns", all), 10);
        chrome.ask(session, "Runtime.enable", new JsonObject(), 10);
        for (String name : List.of("phoneLive", "phoneFilm")) chrome.ask(session, "Runtime.addBinding", Tab.json("name", name), 10);
        chrome.ask(session, "Page.navigate", Tab.json("url", PLACE), 20);
        long end = System.nanoTime() + 10_000_000_000L;
        while (!ask("typeof live", 10).get("value").getAsString().equals("object")) {
            if (System.nanoTime() > end) throw new IOException("The page didn't open");
            Chrome.pause(15);
        }
    }

    private JsonObject ask(String code, int seconds) throws IOException {
        JsonObject answer = chrome.ask(session, "Runtime.evaluate", Tab.json("expression", code, "awaitPromise", true, "returnByValue", true), seconds);
        if (answer.has("exceptionDetails")) throw new IOException("The page couldn't do that");
        return answer.getAsJsonObject("result");
    }

    @Override
    public void on(String from, String method, JsonObject params) {
        if (over || !from.equals(session)) return;
        if (method.equals("Fetch.requestPaused")) {
            String id = params.get("requestId").getAsString();
            if (!params.getAsJsonObject("request").get("url").getAsString().equals(PLACE)) {
                chrome.send(session, "Fetch.failRequest", Tab.json("requestId", id, "errorReason", "BlockedByClient"));
                return;
            }
            JsonArray heads = new JsonArray();
            heads.add(Tab.json("name", "Content-Type", "value", "text/html; charset=utf-8"));
            chrome.send(session, "Fetch.fulfillRequest", Tab.json("requestId", id, "responseCode", 200, "responseHeaders", heads, "body", Base64.getEncoder().encodeToString(PAGE.getBytes(StandardCharsets.UTF_8))));
            return;
        }
        if (!method.equals("Runtime.bindingCalled")) return;
        String what = params.get("payload").getAsString();
        if (params.get("name").getAsString().equals("phoneFilm")) {
            ear.picture(Base64.getDecoder().decode(what));
            return;
        }
        JsonObject said = JsonParser.parseString(what).getAsJsonObject();
        if (said.has("piece")) ear.piece(said.get("piece").getAsInt(), said.get("long").getAsInt(), Base64.getDecoder().decode(said.get("data").getAsString()));
        if (said.has("microphone")) {
            boolean there = said.get("microphone").getAsBoolean();
            if (!there) Web.LOG.info("oPhone can't use the microphone in a live: {}", said.get("why").getAsString());
            ear.microphone(there);
        }
        // Only that part of it, and the next piece starts over.
        if (said.has("broken")) Web.LOG.info("oPhone had a problem with a live: {}", said.get("broken").getAsString());
    }

    /** Without waiting for it. */
    private void say(String code) {
        run(() -> chrome.send(session, "Runtime.evaluate", Tab.json("expression", code)));
    }

    private static String quoted(byte[] what) {
        return "'" + Base64.getEncoder().encodeToString(what) + "'";
    }

    // ---------------------------------------------------------------- going out

    /** @param rate pictures a second, @param bits how much a second of them may take */
    public void begin(int wide, int high, int rate, int bits) {
        run(() -> {
            ask("live.begin(" + wide + "," + high + "," + rate + "," + bits + ")", 20);
            ready = true;
        });
    }

    /** Whether pictures and sounds can go out, which takes a moment. */
    public boolean ready() {
        return ready;
    }

    /** @param time since the start, in milliseconds */
    public void show(byte[] jpeg, long time) {
        say("live.show(" + quoted(jpeg) + "," + time + ")");
    }

    /**
     * What the game sounded like.
     *
     * @param samples both ears after one another, 44,100 a second, or null if there was nothing to hear
     */
    public void sound(long time, int milliseconds, short[] samples) {
        String data = "null";
        if (samples != null) {
            ByteBuffer raw = ByteBuffer.allocate(samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            raw.asShortBuffer().put(samples);
            data = quoted(raw.array());
        }
        say("live.sound(" + time + "," + milliseconds + "," + data + ")");
    }

    /** Opens the microphone. Only once the player is live. */
    public void listen() {
        say("live.listen(" + Web.which() + ")");
    }

    public void mute(boolean is) {
        say("live.mute(" + is + ")");
    }

    /** Nothing is seen or heard while it rests. */
    public void rest(boolean is) {
        say("live.rest(" + is + ")");
    }

    // ---------------------------------------------------------------- coming in

    public void take(byte[] piece) {
        say("live.take(" + quoted(piece) + ")");
    }

    /** From 0 to 1. It can be told all the time. */
    public void loud(float to) {
        if (Math.abs(to - volume) < 0.004F) return;
        volume = to;
        say("live.volume(" + to + ")");
    }

    /** Only for tests. */
    JsonObject facts() throws Exception {
        return work.submit(() -> ask("live.facts()", 10).getAsJsonObject("value")).get(15, TimeUnit.SECONDS);
    }

    /** Only for tests. */
    double level() throws Exception {
        return work.submit(() -> ask("live.level()", 10).get("value").getAsDouble()).get(15, TimeUnit.SECONDS);
    }

    /** Right away. Nothing is filmed or heard from then on. */
    public void close() {
        if (over) return;
        over = true;
        try {
            // Not on the game's own thread, as that can take a moment.
            work.execute(() -> {
                if (chrome != null) chrome.close();
                gone.countDown();
                LAST.remove(profile, this);
            });
            work.shutdown();
        } catch (RejectedExecutionException ignored) {
            gone.countDown();
        }
    }

    /** For when the game closes. */
    public void cut() {
        over = true;
        Chrome was = chrome;
        if (was != null) was.close();
        gone.countDown();
        work.shutdownNow();
    }
}
