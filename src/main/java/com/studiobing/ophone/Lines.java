package com.studiobing.ophone;

import com.studiobing.ophone.far.Letter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What apps on different phones tell each other that isn't a message, like where somebody is or what's in a trade. On the same server it goes over the
 * server if that has oPhone too, and as hidden private messages if it doesn't, a longer one in several parts. To friends anywhere else it goes the way
 * their messages do. Who has said something is always what the server or the letter says, never what's in the text.
 */
final class Lines {
    /** What's for one app. */
    interface Ear {
        /** @param from the player's name
         *  @param here whether they said it on this server, or from somewhere else, which only contacts can */
        void hear(String from, String text, boolean here);
    }

    /** The way to a phone on the same server. */
    interface Post {
        /** Whether that player is here with a phone. */
        boolean reaches(String player);

        /** Whether the server passes on what phones have for each other, which has more room and is there at once. */
        boolean straight(String player);

        void straight(String player, String text);

        /** One after the other, so the server doesn't mind. */
        void whisper(String player, List<String> texts);

        /** The same, but before everything that's still waiting. */
        default void rush(String player, List<String> texts) {
            whisper(player, texts);
        }
    }

    static final String START = "[oPhone] ";
    /** What fits into one private message next to its command, a name and what says which part it is. */
    static final int PART = 190, PARTS = 24;
    private static final Pattern LINE = Pattern.compile("^\\[oPhone] (\\w{3,12})(?: ([0-9a-f]{4}):(\\d{1,2})/(\\d{1,2}))? (.+)$", Pattern.DOTALL);
    private static final int PATIENCE = 60_000;

    private static final class Half {
        final String[] parts;
        final long since = System.currentTimeMillis();

        Half(int parts) {
            this.parts = new String[parts];
        }
    }

    private final Phone phone;
    Post post;
    private final Map<String, Ear> ears = new HashMap<>();
    private final Map<String, Half> halves = new LinkedHashMap<>();

    Lines(Phone phone) {
        this.phone = phone;
        post = new Game(phone);
    }

    /** @param topic one word that all of an app's lines start with */
    void listen(String topic, Ear ear) {
        ears.put(topic, ear);
    }

    /** Whether something can be told to that player on this server. */
    boolean reaches(String player) {
        return post.reaches(player);
    }

    /** Whether it's there at once, and doesn't have to be short. */
    boolean straight(String player) {
        return post.reaches(player) && post.straight(player);
    }

    /** @return false if they aren't here with a phone, or it's too long */
    boolean tell(String player, String topic, String text) {
        return tell(player, topic, text, false);
    }

    /** @param now for what can't wait until everything else has been said */
    boolean tell(String player, String topic, String text, boolean now) {
        if (!post.reaches(player) || text.isEmpty()) return false;
        if (post.straight(player)) {
            post.straight(player, START + topic + " " + text);
            return true;
        }
        if (text.length() <= PART) {
            List<String> one = List.of(START + topic + " " + text);
            if (now) post.rush(player, one);
            else post.whisper(player, one);
            return true;
        }
        int count = (text.length() + PART - 1) / PART;
        if (count > PARTS) return false;
        String id = Letter.newId().substring(0, 4);
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            // A space at an end would get lost on the way.
            String part = text.substring(i * PART, Math.min(text.length(), (i + 1) * PART));
            parts.add(START + topic + " " + id + ":" + (i + 1) + "/" + count + " <" + part + ">");
        }
        post.whisper(player, parts);
        return true;
    }

    /** To a friend who's somewhere else, whose messages come from anywhere. @return false if messages don't go anywhere from here */
    boolean far(UUID player, String topic, String text) {
        if (!phone.look().anywhere || !phone.chats.far.able()) return false;
        phone.chats.far.sign(player, topic + " " + text);
        return true;
    }

    /** @return whether it's something between two phones, and no message */
    boolean signal(boolean mine, String from, String text) {
        Matcher all = LINE.matcher(text.strip());
        if (!all.matches() || !ears.containsKey(all.group(1))) return false;
        if (mine || phone.chats.contacts.blocks(from)) return true;
        String what = all.group(5);
        if (all.group(2) != null) what = whole(from, all.group(1) + all.group(2), Integer.parseInt(all.group(3)), Integer.parseInt(all.group(4)), what);
        if (what != null) ears.get(all.group(1)).hear(from, what, true);
        return true;
    }

    private @Nullable String whole(String from, String id, int at, int count, String part) {
        halves.values().removeIf(half -> System.currentTimeMillis() - half.since > PATIENCE);
        if (count < 2 || count > PARTS || at < 1 || at > count || !part.startsWith("<") || !part.endsWith(">") || halves.size() > 50) return null;
        String key = from + " " + id;
        Half half = halves.computeIfAbsent(key, one -> new Half(count));
        if (half.parts.length != count) return null;
        half.parts[at - 1] = part.substring(1, part.length() - 1);
        for (String one : half.parts) if (one == null) return null;
        halves.remove(key);
        return String.join("", half.parts);
    }

    /** From a friend who's somewhere else. */
    void letter(String from, Letter letter) {
        int end = letter.text().indexOf(' ');
        Ear ear = end < 0 ? null : ears.get(letter.text().substring(0, end));
        if (ear != null) ear.hear(from, letter.text().substring(end + 1), false);
    }

    /** Another world. */
    void clear() {
        halves.clear();
    }

    private record Game(Phone phone) implements Post {
        @Override
        public boolean reaches(String player) {
            return phone.chats.phones.here().contains(player);
        }

        @Override
        public boolean straight(String player) {
            return phone.chats.handoff.reaches(player);
        }

        @Override
        public void straight(String player, String text) {
            phone.chats.handoff.tell(player, text, new byte[0]);
        }

        @Override
        public void whisper(String player, List<String> texts) {
            phone.chats.phones.whisper(player, texts, false);
        }

        @Override
        public void rush(String player, List<String> texts) {
            phone.chats.phones.whisper(player, texts, true);
        }
    }
}
