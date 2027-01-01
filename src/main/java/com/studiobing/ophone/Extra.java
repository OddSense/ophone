package com.studiobing.ophone;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

/**
 * What a message has besides its words: how it comes in, or something that's more than words. It goes along as a text that phones from before leave out, so
 * they still show the words.
 *
 * @param sticker whether its picture is a sticker, with nothing around it
 * @param on      where that is on another message, or null if it isn't on one
 */
record Extra(@Nullable Effect effect, @Nullable Poll poll, @Nullable Match match, boolean sticker, @Nullable Spot on) {
    /**
     * Where on a bubble a sticker is.
     *
     * @param x    how far to the right its middle is from the middle of the bubble, in the phone's own pixels
     * @param y    the same from above
     * @param size how large it is
     * @param turn in degrees
     */
    record Spot(float x, float y, float size, float turn) {
        private static @Nullable Spot of(JsonArray all) {
            float[] in = new float[4];
            for (int i = 0; i < 4; i++) {
                in[i] = all.get(i).getAsFloat();
                if (!Float.isFinite(in[i])) return null;
            }
            return new Spot(Math.clamp(in[0], -60, 60), Math.clamp(in[1], -80, 80), Math.clamp(in[2], 4, 30), in[3] % 360);
        }
    }

    private static final Extra NONE = new Extra(null, null, null, false, null);

    /** What a message has, as a text, or null if it's only words. */
    static @Nullable String text(Chats.Line line) {
        return text(line, null);
    }

    static @Nullable String text(Chats.Line line, @Nullable Spot on) {
        JsonObject json = new JsonObject();
        if (line.effect != null) json.addProperty("effect", line.effect.id());
        if (line.poll != null) json.add("poll", line.poll.json());
        if (line.match != null) json.add("match", line.match.json());
        if (line.shot != null && line.shot.sticker) {
            JsonArray where = new JsonArray();
            if (on != null) for (float one : new float[]{on.x, on.y, on.size, on.turn}) where.add(Math.round(one * 10) / 10F);
            json.add("sticker", where);
        }
        return json.isEmpty() ? null : json.toString();
    }

    /** From another phone, which could send anything. */
    static Extra read(@Nullable String text) {
        if (text == null) return NONE;
        try {
            JsonObject json = JsonParser.parseString(text).getAsJsonObject();
            Match match = json.has("match") ? Match.read(json.getAsJsonObject("match")) : null;
            JsonArray sticker = json.has("sticker") ? json.getAsJsonArray("sticker") : null;
            return new Extra(json.has("effect") ? Effect.of(json.get("effect").getAsString()) : null, json.has("poll") ? Poll.read(json.getAsJsonObject("poll")) : null,
                match != null && MatchCard.fine(match) ? match : null, sticker != null, sticker == null || sticker.size() != 4 ? null : Spot.of(sticker));
        } catch (RuntimeException e) {
            return NONE;
        }
    }

    void into(Chats.Line line) {
        line.effect = effect;
        line.poll = poll;
        line.match = match;
        if (line.shot != null) line.shot.sticker = sticker;
    }
}
