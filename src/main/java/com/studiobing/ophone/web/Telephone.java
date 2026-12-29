package com.studiobing.ophone.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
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
 * The line to somebody in a call. It's on a page of our own in a browser of its own, which goes away with the call: signing in somewhere, or closing every
 * website, can't end it, and no website is anywhere near the microphone it uses. Two of these reach each other on their own once each has got the other one's
 * {@link Ear#ready pack}. With several others in the same call, all of the lines to them are in the same browser, see {@link #beside}.
 */
public final class Telephone {
    /** Whoever calls. Always on another thread than the game's own. */
    public interface Ear {
        /** How to reach this phone, for the other one. Nobody else should get to see it. */
        void ready(byte[] pack);

        void state(State state);

        /** Whether the other one can hear this player. */
        void microphone(boolean there);

        /** What the other phone says, which could be anything. */
        void said(String text);

        /** What the other phone films, as a JPEG. */
        void picture(byte[] jpeg);

        /** Whether the other one's talking right now. Only with several of them. */
        default void speaks(boolean on) {
        }
    }

    public enum State {
        CONNECTED,
        /** It broke off, but may come back by itself. */
        SHAKY,
        /** There's no way to the other one, or there isn't one anymore. */
        LOST,
        /** There's nothing here to make calls with. */
        NO_BROWSER
    }

    private static final String PLACE = "https://calls.invalid/", PAGE = "<!doctype html><meta charset=\"utf-8\"><script>" + Tab.read("call.js") + "</script>";
    /** They tell a phone what its address looks like from outside, and nothing else goes over them. */
    static final List<String> SERVERS = List.of("stun:stun.l.google.com:19302", "stun:stun.cloudflare.com:3478");

    /** The newest one for every folder. */
    private static final Map<Path, Host> LAST = new ConcurrentHashMap<>();

    private interface Job {
        void run() throws IOException;
    }

    /** The page said no, which only is about one line, and everything else goes on. */
    private static final class Refused extends IOException {
        private Refused() {
            super("The page couldn't do that");
        }
    }

    /** The browser with everybody's lines. */
    private static final class Host implements Chrome.Events {
        private final Path folder;
        private final List<String> more;
        private final String servers;
        private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "oPhone call");
            thread.setDaemon(true);
            return thread;
        });
        private final Map<Integer, Telephone> lines = new ConcurrentHashMap<>();
        private int count;
        private volatile Chrome chrome;
        private volatile String session = "";
        private volatile boolean over, failed;
        /** Whether it can hear the player, once that's known. */
        private volatile Boolean microphone;
        private volatile float volume = 1;
        /** The one of the call before, which has to be gone first, as they have the same folder. */
        private Host before;
        private final CountDownLatch gone = new CountDownLatch(1);

        private Host(Path folder, List<String> more, List<String> servers) {
            this.folder = folder;
            this.more = more;
            JsonArray all = new JsonArray();
            servers.forEach(all::add);
            this.servers = all.toString();
            before = LAST.put(folder, this);
        }

        /** One after the other, and nothing more once something has gone wrong. */
        private void run(Telephone line, Job job) {
            try {
                work.execute(() -> {
                    if (over || line.closed || line.failed) return;
                    if (failed) {
                        line.lose(chrome == null ? State.NO_BROWSER : State.LOST);
                        return;
                    }
                    try {
                        job.run();
                    } catch (Refused e) {
                        line.lose(State.LOST);
                    } catch (IOException | RuntimeException e) {
                        if (over) return;
                        failed = true;
                        // Never the message, as addresses could be in it.
                        Web.LOG.warn("oPhone couldn't make a call: {} at {}", e.getClass().getSimpleName(), e.getStackTrace()[0]);
                        lines.values().forEach(one -> one.lose(chrome == null ? State.NO_BROWSER : State.LOST));
                    }
                });
            } catch (RejectedExecutionException ignored) {
                // It's over.
            }
        }

        private void open() throws IOException {
            Path program = Download.find(folder);
            if (program == null) throw new IOException("There's no Chrome");
            if (before != null && (before.over || before.lines.isEmpty())) try {
                before.gone.await(6, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            before = null;
            chrome = new Chrome(program, folder.resolve("calls"), more);
            // It was cut off while that started.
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
            String target = chrome.ask(null, "Target.createTarget", Tab.json("url", "about:blank"), 20).get("targetId").getAsString();
            session = chrome.ask(null, "Target.attachToTarget", Tab.json("targetId", target, "flatten", true), 20).get("sessionId").getAsString();
            chrome.listeners.add(this);
            JsonArray all = new JsonArray();
            all.add(Tab.json("urlPattern", "*"));
            chrome.ask(session, "Fetch.enable", Tab.json("patterns", all), 10);
            chrome.ask(session, "Runtime.enable", new JsonObject(), 10);
            for (String name : List.of("phoneCall", "phoneFilm")) chrome.ask(session, "Runtime.addBinding", Tab.json("name", name), 10);
            chrome.ask(session, "Page.navigate", Tab.json("url", PLACE), 20);
            long end = System.nanoTime() + 10_000_000_000L;
            while (!ask("typeof call", 10).get("value").getAsString().equals("object")) {
                if (System.nanoTime() > end) throw new IOException("The page didn't open");
                Chrome.pause(15);
            }
        }

        private JsonObject ask(String code, int seconds) throws IOException {
            JsonObject answer = chrome.ask(session, "Runtime.evaluate", Tab.json("expression", code, "awaitPromise", true, "returnByValue", true), seconds);
            if (answer.has("exceptionDetails")) throw new Refused();
            return answer.getAsJsonObject("result");
        }

        @Override
        public void on(String from, String method, JsonObject params) {
            if (over || !from.equals(session)) return;
            switch (method) {
                case "Fetch.requestPaused" -> {
                    String id = params.get("requestId").getAsString();
                    if (!params.getAsJsonObject("request").get("url").getAsString().equals(PLACE)) {
                        chrome.send(session, "Fetch.failRequest", Tab.json("requestId", id, "errorReason", "BlockedByClient"));
                        return;
                    }
                    JsonArray heads = new JsonArray();
                    heads.add(Tab.json("name", "Content-Type", "value", "text/html; charset=utf-8"));
                    chrome.send(session, "Fetch.fulfillRequest", Tab.json("requestId", id, "responseCode", 200, "responseHeaders", heads, "body", Base64.getEncoder().encodeToString(PAGE.getBytes(StandardCharsets.UTF_8))));
                }
                case "Runtime.bindingCalled" -> {
                    String what = params.get("payload").getAsString();
                    if (params.get("name").getAsString().equals("phoneFilm")) {
                        int at = what.indexOf(':');
                        Telephone line = lines.get(Integer.parseInt(what.substring(0, at)));
                        if (line != null) line.ear.picture(Base64.getDecoder().decode(what.substring(at + 1)));
                        return;
                    }
                    JsonObject said = JsonParser.parseString(what).getAsJsonObject();
                    if (said.has("microphone")) {
                        boolean there = said.get("microphone").getAsBoolean();
                        if (!there) Web.LOG.info("oPhone can't use the microphone in a call: {}", said.get("why").getAsString());
                        microphone = there;
                        lines.values().forEach(one -> one.ear.microphone(there));
                    }
                    Telephone line = said.has("line") ? lines.get(said.get("line").getAsInt()) : null;
                    if (line == null) return;
                    if (said.has("said")) line.ear.said(said.get("said").getAsString());
                    if (said.has("speaks")) line.ear.speaks(said.get("speaks").getAsBoolean());
                    if (said.has("state")) switch (said.get("state").getAsString()) {
                        case "connected" -> line.ear.state(State.CONNECTED);
                        case "disconnected" -> line.ear.state(State.SHAKY);
                        case "failed", "closed" -> line.lose(State.LOST);
                        default -> {
                        }
                    }
                }
                default -> {
                }
            }
        }

        private void end() {
            if (over || !lines.isEmpty()) return;
            over = true;
            if (chrome != null) chrome.close();
            gone.countDown();
            work.shutdown();
        }
    }

    private final Host host;
    private final int number;
    private final Ear ear;
    private volatile boolean closed, failed;

    Telephone(Path folder, List<String> more, List<String> servers, Ear ear) {
        this(new Host(folder, more, servers), ear);
        host.run(this, host::open);
    }

    private Telephone(Host host, Ear ear) {
        this.host = host;
        this.ear = ear;
        number = host.count++;
        host.lines.put(number, this);
        if (host.microphone != null) ear.microphone(host.microphone);
    }

    /** Somebody else in the same call. The browser stays until the last line is closed. */
    public Telephone beside(Ear ear) {
        return new Telephone(host, ear);
    }

    private void lose(State how) {
        if (failed || closed) return;
        failed = true;
        ear.state(how);
    }

    private void run(Job job) {
        host.run(this, job);
    }

    /** Without waiting for it. */
    private void say(String code) {
        run(() -> host.chrome.send(host.session, "Runtime.evaluate", Tab.json("expression", code)));
    }

    private static String quoted(byte[] what) {
        return "'" + Base64.getEncoder().encodeToString(what) + "'";
    }

    // ---------------------------------------------------------------- what a call needs, in this order

    /** Before anything else: the other one never learns where this one is, so there's only the {@link #detour}. */
    public void hide() {
        run(() -> host.ask("call.hide(" + number + ")", 10));
    }

    /** The one who's called starts, and this can be done while it still rings. */
    public void offer() {
        run(() -> ear.ready(Base64.getDecoder().decode(host.ask("call.offer(" + number + "," + host.servers + ")", 20).get("value").getAsString())));
    }

    /** The other one answers to that. */
    public void answer(byte[] theirs) {
        run(() -> ear.ready(Base64.getDecoder().decode(host.ask("call.answer(" + number + "," + host.servers + "," + quoted(theirs) + ")", 20).get("value").getAsString())));
    }

    /** And then the first one knows everything too. */
    public void accept(byte[] theirs) {
        run(() -> host.ask("call.accept(" + number + "," + quoted(theirs) + ")", 20));
    }

    /** Opens the microphone, for everybody in the call. Never before the player has said yes to it. */
    public void listen() {
        say("call.listen()");
    }

    /** For everybody in the call. */
    public void mute(boolean is) {
        say("call.mute(" + is + ")");
    }

    /** @param volume of everybody in the call, from 0 to 1. It can be told all the time. */
    public void loud(float volume) {
        if (Math.abs(volume - host.volume) < 0.004F) return;
        host.volume = volume;
        say("call.loud(" + volume + ")");
    }

    /** Something for the other phone. */
    public void tell(String text) {
        say("call.tell(" + number + "," + new JsonPrimitive(text) + ")");
    }

    /** The next picture, for everybody who wants them. */
    public void show(byte[] jpeg) {
        say("call.show(" + quoted(jpeg) + ")");
    }

    /** Whether this one gets the pictures from here. */
    public void wants(boolean on) {
        say("call.wants(" + number + "," + on + ")");
    }

    /** Whether anybody looks at what the other phone films. */
    public void watch(boolean on) {
        say("call.asks(" + number + "," + on + ")");
    }

    /** One of this computer's own addresses that others on its network can see, or an empty one. */
    public void own(java.util.function.Consumer<String> then) {
        run(() -> then.accept(host.ask("call.own(" + number + ")", 10).get("value").getAsString()));
    }

    /** Another way to the other one, which is only used when there's no better one. */
    public void detour(String address, int port) {
        say("call.detour(" + number + ",'" + address + "'," + port + ")");
    }

    /** Only for tests. */
    JsonObject facts() throws Exception {
        return host.work.submit(() -> host.ask("call.facts(" + number + ")", 10).getAsJsonObject("value")).get(15, TimeUnit.SECONDS);
    }

    /** Ends it a moment later, so the last word still gets to the other one. */
    public void close() {
        if (closed || host.over) return;
        closed = true;
        host.lines.remove(number);
        boolean last = host.lines.isEmpty();
        try {
            // Neither a voice nor a picture is for anybody anymore.
            host.work.execute(() -> {
                if (host.over || host.failed || host.chrome == null) return;
                host.chrome.send(host.session, "Runtime.evaluate", Tab.json("expression", last ? "call.mute(true)" : "call.wants(" + number + ",false)"));
            });
            host.work.schedule(() -> {
                if (!last && !host.over && !host.failed && host.chrome != null) host.chrome.send(host.session, "Runtime.evaluate", Tab.json("expression", "call.shut(" + number + ")"));
                host.end();
            }, 300, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) {
        }
    }

    /** Right away and for everybody, for when the game closes. */
    public void cut() {
        host.over = true;
        Chrome was = host.chrome;
        if (was != null) was.close();
        host.gone.countDown();
        host.work.shutdownNow();
    }
}
