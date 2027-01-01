package com.studiobing.ophone;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.studiobing.ophone.far.Letter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Something that everybody in a conversation can choose from. Nobody counts for the others: each phone tells the others what its player has chosen, and
 * everybody who gets that comes to the same. Anybody can add a choice later, which has a number that no other one can have, so it doesn't matter who was first.
 */
final class Poll {
    static final int MOST = 12, LONGEST = 60;
    private static final Pattern ID = Pattern.compile("\\d{1,2}|[0-9a-f]{8}");

    static final class Choice {
        String id;
        String text;

        Choice(String id, String text) {
            this.id = id;
            this.text = text;
        }
    }

    /** What it's about, which can be empty. */
    String title;
    List<Choice> choices = new ArrayList<>();
    /** What everybody has chosen, by their names. The player's own ones have no name. */
    Map<String, List<String>> votes = new LinkedHashMap<>();

    Poll(String title, List<String> choices) {
        this.title = title;
        for (String one : choices) this.choices.add(new Choice(String.valueOf(this.choices.size()), one));
    }

    /** What phones show that don't know what this is. */
    String text() {
        StringBuilder all = new StringBuilder(Canvas.say("poll")).append(": ").append(title);
        for (int i = 0; i < choices.size(); i++) all.append(all.charAt(all.length() - 1) == ' ' ? "" : " ").append(i + 1).append(". ").append(choices.get(i).text);
        return all.toString();
    }

    String words() {
        return title.isEmpty() ? Canvas.say("poll") : title;
    }

    List<String> who(Choice choice) {
        List<String> who = new ArrayList<>();
        votes.forEach((name, chosen) -> {
            if (chosen.contains(choice.id)) who.add(name);
        });
        return who;
    }

    int voters() {
        return (int) votes.values().stream().filter(one -> !one.isEmpty()).count();
    }

    boolean mine(Choice choice) {
        return votes.getOrDefault("", List.of()).contains(choice.id);
    }

    /** The player chooses something, or not anymore. More than one is fine. */
    void toggle(Choice choice) {
        List<String> mine = new ArrayList<>(votes.getOrDefault("", List.of()));
        if (!mine.remove(choice.id)) mine.add(choice.id);
        votes.put("", mine);
    }

    String chosen() {
        return String.join(",", votes.getOrDefault("", List.of()));
    }

    /** What somebody else has chosen. It may be something that's only going to be there in a moment. */
    void vote(String who, String chosen) {
        List<String> all = new ArrayList<>();
        for (String one : chosen.split(",")) if (ID.matcher(one).matches() && all.size() < MOST && !all.contains(one)) all.add(one);
        votes.put(who, all);
    }

    @Nullable Choice add(String text) {
        String clean = Letter.clean(text);
        return clean.isEmpty() ? null : add(Letter.newId().substring(0, 8), clean);
    }

    @Nullable Choice add(String id, String text) {
        if (choices.size() >= MOST || !ID.matcher(id).matches() || text.isEmpty() || text.length() > LONGEST || choices.stream().anyMatch(one -> one.id.equals(id))) return null;
        Choice choice = new Choice(id, text);
        choices.add(choice);
        return choice;
    }

    /** The file can be from another version or changed by hand. */
    boolean broken() {
        if (title == null || choices == null || votes == null) return true;
        choices.removeIf(one -> one == null || one.id == null || one.text == null);
        votes.values().removeIf(java.util.Objects::isNull);
        return choices.isEmpty();
    }

    JsonObject json() {
        JsonObject json = new JsonObject();
        if (!title.isEmpty()) json.addProperty("title", title);
        JsonArray all = new JsonArray();
        for (Choice one : choices) all.add(one.text);
        json.add("choices", all);
        return json;
    }

    static @Nullable Poll read(JsonObject json) {
        List<String> all = new ArrayList<>();
        for (JsonElement one : json.getAsJsonArray("choices")) {
            String text = Letter.clean(one.getAsString());
            if (text.isEmpty() || text.length() > LONGEST || all.size() >= MOST) return null;
            all.add(text);
        }
        String title = json.has("title") ? Letter.clean(json.get("title").getAsString()) : "";
        return all.size() < 2 || title.length() > 2 * LONGEST ? null : new Poll(title, all);
    }
}
