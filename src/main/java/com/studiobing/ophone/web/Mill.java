package com.studiobing.ophone.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.function.DoubleConsumer;

/**
 * Turns videos from one kind into another, as only a browser has what that takes. It's a page of our own that never touches the internet: its address
 * doesn't exist, and what's on it comes from here. All of this waits, so it's never for the game's own thread.
 */
public final class Mill implements Chrome.Events, AutoCloseable {
    private static final String PLACE = "https://films.invalid/", PAGE = "<!doctype html><meta charset=\"utf-8\"><input type=\"file\"><script>" + read() + "</script>";
    private static final int PIECE = 3 << 20, SOUND = 44_100 * 5, PATIENCE = 60;
    /** How long the longer side of a video from outside may be, and how many seconds of it. */
    private static final int LARGEST = 1280, LONGEST = 600;

    /** What another video is made of, in the order it's asked for: its size once, then sound and pictures. */
    public interface Taker {
        void shape(int width, int height) throws IOException;

        void picture(byte[] jpeg, int milliseconds) throws IOException;

        /** Both ears after one another. */
        void sound(short[] samples, int count) throws IOException;
    }

    private final Chrome chrome;
    private final String target, session;

    Mill(Chrome chrome) throws IOException {
        this.chrome = chrome;
        // In front it would push the site that's open aside, whose picture gets another shape then.
        target = chrome.ask(null, "Target.createTarget", Tab.json("url", "about:blank", "background", true), 20).get("targetId").getAsString();
        session = chrome.ask(null, "Target.attachToTarget", Tab.json("targetId", target, "flatten", true), 20).get("sessionId").getAsString();
        chrome.listeners.add(this);
        try {
            JsonArray all = new JsonArray();
            all.add(Tab.json("urlPattern", "*"));
            chrome.ask(session, "Fetch.enable", Tab.json("patterns", all), 10);
            chrome.ask(session, "Page.navigate", Tab.json("url", PLACE), 20);
            long end = System.nanoTime() + 10_000_000_000L;
            while (!run("typeof mill", 10).get("value").getAsString().equals("object")) {
                if (System.nanoTime() > end) throw new IOException("The page didn't open");
                Chrome.pause(20);
            }
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    @Override
    public void on(String from, String method, JsonObject params) {
        if (!from.equals(session) || !method.equals("Fetch.requestPaused")) return;
        String id = params.get("requestId").getAsString();
        if (!params.getAsJsonObject("request").get("url").getAsString().equals(PLACE)) {
            chrome.send(session, "Fetch.failRequest", Tab.json("requestId", id, "errorReason", "BlockedByClient"));
            return;
        }
        JsonArray heads = new JsonArray();
        heads.add(Tab.json("name", "Content-Type", "value", "text/html; charset=utf-8"));
        chrome.send(session, "Fetch.fulfillRequest", Tab.json("requestId", id, "responseCode", 200, "responseHeaders", heads, "body", Base64.getEncoder().encodeToString(PAGE.getBytes(StandardCharsets.UTF_8))));
    }

    private JsonObject run(String code, int seconds) throws IOException {
        JsonObject answer = chrome.ask(session, "Runtime.evaluate", Tab.json("expression", code, "awaitPromise", true, "returnByValue", true), seconds);
        if (!answer.has("exceptionDetails")) return answer.getAsJsonObject("result");
        JsonObject wrong = answer.getAsJsonObject("exceptionDetails");
        throw new IOException(wrong.has("exception") && wrong.getAsJsonObject("exception").has("description") ? wrong.getAsJsonObject("exception").get("description").getAsString() : wrong.get("text").getAsString());
    }

    private void file(Path video) throws IOException {
        String input = chrome.ask(session, "Runtime.evaluate", Tab.json("expression", "document.querySelector('input')"), 10).getAsJsonObject("result").get("objectId").getAsString();
        JsonArray files = new JsonArray();
        files.add(video.toAbsolutePath().toString());
        chrome.ask(session, "DOM.setFileInputFiles", Tab.json("files", files, "objectId", input), 20);
    }

    /**
     * Makes an .mp4 out of a video of the phone.
     *
     * @param index where everything is in it, as the page wants it
     * @param opus for the sound, which is what's left where there's no AAC
     */
    public void pack(Path video, String index, Path to, boolean opus, DoubleConsumer done) throws IOException {
        file(video);
        run("mill.pack(" + index + "," + opus + ")", 20);
        JsonObject state;
        while (true) {
            state = run("mill.state()", PATIENCE).getAsJsonObject("value");
            if (state.has("error")) throw new IOException(state.get("error").getAsString());
            done.accept(state.get("part").getAsDouble());
            if (state.has("size")) break;
            Chrome.pause(100);
        }
        if (state.has("quiet")) Web.LOG.warn("oPhone made a video without sound: {}", state.get("quiet").getAsString());
        long size = state.get("size").getAsLong();
        Files.createDirectories(to.toAbsolutePath().getParent());
        Path part = to.resolveSibling(to.getFileName() + ".part");
        try (OutputStream out = Files.newOutputStream(part)) {
            for (long at = 0; at < size; at += PIECE) out.write(Base64.getDecoder().decode(run("mill.piece(" + at + "," + PIECE + ")", PATIENCE).get("value").getAsString()));
        }
        Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Takes another video apart, for the phone's own kind. Returns how long it is, in milliseconds. */
    public int unpack(Path video, Taker taker, DoubleConsumer done) throws IOException {
        file(video);
        JsonObject about = run("mill.open(" + LARGEST + "," + LONGEST + ")", 180).getAsJsonObject("value");
        taker.shape(about.get("width").getAsInt(), about.get("height").getAsInt());
        int long_ = about.get("milliseconds").getAsInt(), samples = about.get("samples").getAsInt(), heard = 0;
        while (true) {
            JsonObject some = run("mill.frames()", PATIENCE).getAsJsonObject("value");
            JsonArray times = some.getAsJsonArray("times"), all = some.getAsJsonArray("all");
            if (times.isEmpty()) break;
            for (int i = 0; i < times.size(); i++) {
                int time = times.get(i).getAsInt();
                // The sound for it comes first, a few seconds at once.
                while (heard < samples && heard / 44.1 <= time) heard += sound(taker, heard);
                taker.picture(Base64.getDecoder().decode(all.get(i).getAsString()), time);
                done.accept(Math.min(1, (double) time / Math.max(1, long_)));
            }
        }
        while (heard < samples && heard / 44.1 <= long_) heard += sound(taker, heard);
        return long_;
    }

    private int sound(Taker taker, int from) throws IOException {
        byte[] data = Base64.getDecoder().decode(run("mill.heard(" + from + "," + SOUND + ")", PATIENCE).get("value").getAsString());
        short[] samples = new short[data.length / 2];
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
        taker.sound(samples, samples.length / 2);
        return SOUND;
    }

    @Override
    public void close() {
        chrome.listeners.remove(this);
        chrome.send(null, "Target.closeTarget", Tab.json("targetId", target));
    }

    private static String read() {
        try (InputStream in = Mill.class.getResourceAsStream("/assets/ophone/web/mill.js")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException | NullPointerException e) {
            throw new IllegalStateException("mill.js is missing", e);
        }
    }
}
