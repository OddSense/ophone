package com.studiobing.ophone;

import com.google.gson.JsonObject;
import com.studiobing.ophone.far.Letter;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * A game between the player and somebody else, with one turn in every message. What's in a message is all of the game after that turn, so a phone never
 * needs anything but the newest one to go on, and it doesn't matter which way the messages went.
 */
final class Match {
    enum Kind {
        POOL, SEA, CHESS, FOUR;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        String title() {
            return Canvas.say("game." + id());
        }
    }

    /** How long a game can be as a text. */
    static final int LONGEST = 3600;

    Kind kind;
    /** The same in every message of one game. */
    String id;
    /** How many turns there were. Whoever began made the first, the third and so on. */
    int turn;
    /** Everything about the game, in its own way. */
    String state;
    /** For whoever has made the last turn: 1 if they've won, -1 if they've lost, 2 if nobody has, and 0 as long as it goes on. */
    int over;
    /** What the player has already done in a turn that isn't sent yet, so nobody gets to try again by closing the phone. Never sent. */
    @Nullable String begun;

    private Match() {
    }

    Match(Kind kind, String id, int turn, String state, int over) {
        this.kind = kind;
        this.id = id;
        this.turn = turn;
        this.state = state;
        this.over = over;
    }

    /** The first turn of a new one. */
    static Match first(Kind kind, String state) {
        return new Match(kind, Letter.newId(), 1, state, 0);
    }

    /** The same game after one more turn. */
    Match next(String state, int over) {
        return new Match(kind, id, turn + 1, state, over);
    }

    JsonObject json() {
        JsonObject json = new JsonObject();
        json.addProperty("kind", kind.id());
        json.addProperty("id", id);
        json.addProperty("turn", turn);
        json.addProperty("state", state);
        if (over != 0) json.addProperty("over", over);
        return json;
    }

    /** From another phone, which could send anything. Null if it isn't a game, and whether its state makes any sense is up to the game. */
    static @Nullable Match read(JsonObject json) {
        try {
            Match match = new Match(Kind.valueOf(json.get("kind").getAsString().toUpperCase(Locale.ROOT)), json.get("id").getAsString(), json.get("turn").getAsInt(), json.get("state").getAsString(), json.has("over") ? json.get("over").getAsInt() : 0);
            return match.id.matches("[0-9a-f]{32}") && match.turn > 0 && match.turn < 10_000 && match.state.length() <= LONGEST && match.over >= -1 && match.over <= 2 ? match : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
