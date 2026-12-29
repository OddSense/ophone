package com.studiobing.ophone;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What Wikipedia, or the Minecraft Wiki, says about something in two or three sentences. Siri uses it while Google wants to know first whether it's a person
 * asking, which only the person can answer.
 */
final class Wiki {
    /** Everything in a question that isn't what it's about. */
    private static final Pattern REST = Pattern.compile("\\b(?:what|who|whom|whose|which|where|when|why|how|is|are|was|were|am|be|been|do|does|did|can|could|will|would|should|may|might|must|has|have|had|a|an|the|this|that|these|those|of|in|on|at|for|to|from|with|by|about|into|"
        + "and|or|i|you|we|they|he|she|it|me|my|your|their|there|tell|explain|define|describe|meaning|mean|means|called|find|get|make|craft|build|use|work|works|happen|happened|tall|high|big|large|old|long|far|deep|fast|heavy|much|many|small|wide|located|born|die|died|"
        + "invented|discovered|created|made|minecraft|game|best|way|please|some|any|so|really|exactly|definition|biggest|world|now|today|'s)\\b");

    private Wiki() {
    }

    /** What a question's about. */
    static String subject(String question) {
        return REST.matcher(Orders.plain(question).replace("'s", "")).replaceAll(" ").replaceAll("[^a-z0-9 -]", " ").replaceAll("\\s+", " ").strip();
    }

    static boolean minecraft(String question) {
        return question.toLowerCase(Locale.ROOT).contains("minecraft");
    }

    /** Takes a moment, so it's never called on the game's thread. Null if there's nothing. */
    static Siri.@Nullable Answer ask(String question) {
        String subject = subject(question);
        if (subject.isEmpty()) return null;
        try (HttpClient web = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(5)).build()) {
            // Words like diamond mean something else in there.
            boolean game = minecraft(question);
            String text = look(web, game ? "https://minecraft.wiki/api.php" : "https://en.wikipedia.org/w/api.php", subject);
            if (text == null && game && subject.endsWith("s")) text = look(web, "https://minecraft.wiki/api.php", subject.substring(0, subject.length() - 1));
            return text == null ? null : new Siri.Answer(Siri.Kind.SNIPPET, text, game ? "Minecraft Wiki" : "Wikipedia");
        } catch (IOException | RuntimeException e) {
            OPhone.LOG.info("oPhone got no answer: {}", e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return null;
    }

    private static @Nullable String look(HttpClient web, String at, String subject) throws IOException, InterruptedException {
        String words = URLEncoder.encode(subject, StandardCharsets.UTF_8);
        HttpRequest ask = HttpRequest.newBuilder(URI.create(at + "?action=query&format=json&formatversion=2&generator=prefixsearch&gpslimit=1&prop=extracts&exintro=1&explaintext=1&exsentences=3&redirects=1&gpssearch=" + words))
            .timeout(Duration.ofSeconds(6)).header("User-Agent", "MinecraftMod/1.0").build();
        HttpResponse<String> got = web.send(ask, HttpResponse.BodyHandlers.ofString());
        return got.statusCode() == 200 ? read(got.body()) : null;
    }

    static @Nullable String read(String body) {
        JsonObject all = JsonParser.parseString(body).getAsJsonObject();
        if (!all.has("query")) return null;
        JsonArray pages = all.getAsJsonObject("query").getAsJsonArray("pages");
        if (pages == null || pages.isEmpty() || !pages.get(0).getAsJsonObject().has("extract")) return null;
        // How it's said, in signs nobody can read out loud.
        String text = pages.get(0).getAsJsonObject().get("extract").getAsString().replaceAll("\\s*\\([^()]*[^\\x00-\\x7F][^()]*\\)", "").replaceAll("\\s+", " ").strip();
        return text.length() < 20 || text.endsWith("refer to:") ? null : text;
    }
}
