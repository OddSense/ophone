package com.studiobing.ophone.web;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/** Knows everything Google does: looks a question up out of sight and gives back what it says, in a sentence or two. */
public final class Oracle {
    public enum Kind {
        /** Written by Google's AI. */
        AI,
        /** What Google puts above the results. */
        SNIPPET,
        /** What the first website says about itself. */
        RESULT,
        /** Google wants to know whether that's a person, which only a person can answer, in the Google app. */
        ROBOT_CHECK,
        /** Nothing was found, there's no internet, or it took too long. */
        NOTHING
    }

    /** @param source the website it's from, or an empty text */
    public record Answer(Kind kind, String text, String source) {
        private static final Answer NOTHING = new Answer(Kind.NOTHING, "", "");
    }

    private static final int MOST_SECONDS = 15, WORDS = 60;
    /** How long to wait for an answer that hasn't started, and for one that has stopped growing, in milliseconds. */
    private static final int START = 3500, STILL = 1200, PACE = 250;
    private static final String READ = Tab.read("oracle.js");

    private final Web web;
    private final String search;

    public Oracle(Web web) {
        this(web, "https://www.google.com/search?hl=en&q=");
    }

    Oracle(Web web, String search) {
        this.web = web;
        this.search = search;
    }

    /** Returns right away. The answer comes on a thread of its own, after 15 seconds at the latest. */
    public void ask(String question, Consumer<Answer> then) {
        Web.thread("oPhone oracle", () -> {
            Answer answer = Answer.NOTHING;
            try {
                answer = look(question.strip());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | ExecutionException | TimeoutException | RuntimeException e) {
                // Never what was asked.
                Web.LOG.info("oPhone got no answer: {}", e.getClass().getSimpleName());
            }
            then.accept(answer);
        });
    }

    private Answer look(String question) throws IOException, InterruptedException, ExecutionException, TimeoutException {
        if (question.isEmpty()) return Answer.NOTHING;
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(MOST_SECONDS) - TimeUnit.MILLISECONDS.toNanos(500);
        Chrome chrome = web.browser().get(left(end), TimeUnit.MILLISECONDS);
        String target = chrome.ask(null, "Target.createTarget", Tab.json("url", "about:blank"), seconds(end)).get("targetId").getAsString();
        try {
            String session = chrome.ask(null, "Target.attachToTarget", Tab.json("targetId", target, "flatten", true), seconds(end)).get("sessionId").getAsString();
            chrome.send(session, "Emulation.setDeviceMetricsOverride", Tab.json("width", Tab.WIDTH, "height", Tab.HEIGHT, "deviceScaleFactor", 1, "mobile", true));
            Tab.pretend(chrome, session, false);
            chrome.send(session, "Page.navigate", Tab.json("url", search + URLEncoder.encode(question, StandardCharsets.UTF_8)));
            return read(chrome, session, end);
        } finally {
            chrome.send(null, "Target.closeTarget", Tab.json("targetId", target));
            web.front();
        }
    }

    private static Answer read(Chrome chrome, String session, long end) throws InterruptedException {
        JsonObject page = new JsonObject();
        String last = "";
        long loaded = 0, grown = 0;
        while (left(end) > PACE) {
            Thread.sleep(PACE);
            try {
                JsonObject result = chrome.ask(session, "Runtime.evaluate", Tab.json("expression", READ, "returnByValue", true), Math.min(3, seconds(end))).getAsJsonObject("result");
                if (!result.has("value") || !result.get("value").isJsonObject()) continue;
                page = result.getAsJsonObject("value");
            } catch (IOException e) {
                // The page before it has just gone.
                if (!chrome.running()) break;
                continue;
            }
            if (is(page, "robot")) return new Answer(Kind.ROBOT_CHECK, "", "");
            long now = System.nanoTime();
            if (is(page, "loaded") && loaded == 0) loaded = now;
            String ai = text(page, "ai");
            if (!ai.equals(last)) {
                last = ai;
                grown = now;
            }
            if (!ai.isEmpty() && !is(page, "busy") && now - grown > TimeUnit.MILLISECONDS.toNanos(STILL)) break;
            // It isn't going to say anything, or it hasn't even started.
            if (loaded != 0 && ai.isEmpty() && (is(page, "none") || !is(page, "busy") && now - loaded > TimeUnit.MILLISECONDS.toNanos(START))) break;
        }
        return best(page);
    }

    static Answer best(JsonObject page) {
        String ai = text(page, "ai"), snippet = text(page, "snippet"), result = text(page, "result");
        if (!ai.isEmpty()) return new Answer(Kind.AI, shorten(ai), "");
        if (!snippet.isEmpty()) return new Answer(Kind.SNIPPET, shorten(snippet), "");
        return result.isEmpty() ? Answer.NOTHING : new Answer(Kind.RESULT, shorten(result), text(page, "source"));
    }

    /** The first paragraph, or as many whole sentences of it as aren't too long to listen to. */
    static String shorten(String text) {
        StringBuilder all = new StringBuilder();
        for (String line : text.split("\n")) {
            if (!all.isEmpty() && all.toString().split(" ").length >= WORDS / 3) break;
            // What leads to a list is nothing without it.
            if (!line.isBlank()) all.append(all.isEmpty() ? "" : " ").append(line.strip());
        }
        String[] words = all.toString().split("\\s+");
        if (words.length <= WORDS) return all.toString().strip();
        String cut = String.join(" ", java.util.Arrays.copyOf(words, WORDS));
        String ended = cut + " ";
        int stop = Math.max(ended.lastIndexOf(". "), Math.max(ended.lastIndexOf("! "), ended.lastIndexOf("? ")));
        return stop > cut.length() / 3 ? cut.substring(0, stop + 1) : cut.replaceFirst("[,;:.]$", "") + "...";
    }

    private static boolean is(JsonObject page, String name) {
        return page.has(name) && page.get(name).getAsBoolean();
    }

    private static String text(JsonObject page, String name) {
        return page.has(name) ? page.get(name).getAsString().strip() : "";
    }

    private static long left(long end) {
        return Math.max(1, TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime()));
    }

    private static int seconds(long end) {
        return (int) Math.max(1, left(end) / 1000);
    }
}
