package com.studiobing.ophone.far;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/** What relays keep and pass on. It's what the Nostr protocol calls an event (NIP-01), and what's in it is always closed, see {@link Seal}. */
record Event(String id, String from, long time, int kind, List<List<String>> tags, String content, String signature) {
    static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final int TAGS = 20;

    static Event of(byte[] secret, long time, int kind, List<List<String>> tags, String content) {
        String from = HexFormat.of().formatHex(Curve.open(secret));
        byte[] id = id(from, time, kind, tags, content);
        return new Event(HexFormat.of().formatHex(id), from, time, kind, tags, content, HexFormat.of().formatHex(Curve.sign(secret, id)));
    }

    private static byte[] id(String from, long time, int kind, List<List<String>> tags, String content) {
        return Curve.sha().digest(GSON.toJson(List.of(0, from, time, kind, tags, content)).getBytes(StandardCharsets.UTF_8));
    }

    JsonObject json() {
        JsonObject json = new JsonObject();
        json.addProperty("id", id);
        json.addProperty("pubkey", from);
        json.addProperty("created_at", time);
        json.addProperty("kind", kind);
        json.add("tags", GSON.toJsonTree(tags));
        json.addProperty("content", content);
        json.addProperty("sig", signature);
        return json;
    }

    /** Anybody can send anything, so whatever isn't just right is nothing. */
    static @Nullable Event read(JsonObject json) {
        try {
            String id = json.get("id").getAsString(), from = json.get("pubkey").getAsString(), content = json.get("content").getAsString(), signature = json.get("sig").getAsString();
            JsonArray all = json.getAsJsonArray("tags");
            if (id.length() != 64 || from.length() != 64 || signature.length() != 128 || all.size() > TAGS) return null;
            List<List<String>> tags = new ArrayList<>();
            for (JsonElement one : all) {
                List<String> tag = new ArrayList<>();
                for (JsonElement part : one.getAsJsonArray()) if (tag.size() < TAGS) tag.add(part.getAsString());
                tags.add(List.copyOf(tag));
            }
            return new Event(id, from, json.get("created_at").getAsLong(), json.get("kind").getAsInt(), List.copyOf(tags), content, signature);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Whether it's what somebody with that key has signed. */
    boolean real() {
        try {
            byte[] own = id(from, time, kind, tags, content);
            return HexFormat.of().formatHex(own).equals(id) && Curve.verify(HexFormat.of().parseHex(from), own, HexFormat.of().parseHex(signature));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Nullable String tag(String name) {
        for (List<String> tag : tags) if (tag.size() > 1 && tag.getFirst().equals(name)) return tag.get(1);
        return null;
    }
}
