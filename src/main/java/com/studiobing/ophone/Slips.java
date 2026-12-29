package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What phones say to each other in the server's private messages, where only so much fits into one of them: taken apart, and put together again. */
final class Slips {
    /** A whole command may have 256 letters, and the name of the player is one of them. */
    private static final int PART = 190, SENDERS = 16;
    private final String word;
    private final int most;
    private final Pattern look;
    /** What's here of something that isn't all here yet, by who it's from. */
    private final Map<String, String[]> parts = new HashMap<>();

    /** @param word what the server's own log shows
     *  @param most how many of them something can be */
    Slips(String word, int most) {
        this.word = "[oPhone] " + word;
        this.most = most;
        look = Pattern.compile("^" + Pattern.quote(this.word) + "(?: (\\d{1,2})/(\\d{1,2}))? \\(([\\w-]{1," + PART + "})\\)$");
    }

    /** Nothing if it's too long for them. */
    List<String> cut(byte[] what) {
        String all = Base64.getUrlEncoder().withoutPadding().encodeToString(what);
        if (all.length() <= PART) return List.of(word + " (" + all + ")");
        int count = (all.length() + PART - 1) / PART;
        if (count > most) return List.of();
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < count; i++) texts.add(word + " " + (i + 1) + "/" + count + " (" + all.substring(i * PART, Math.min(all.length(), (i + 1) * PART)) + ")");
        return texts;
    }

    boolean is(String text) {
        return look.matcher(text.strip()).matches();
    }

    /** @return all of it, once the last part is here */
    byte @Nullable [] add(String from, String text) {
        Matcher found = look.matcher(text.strip());
        if (!found.matches()) return null;
        String data = found.group(3);
        if (found.group(1) != null) {
            int at = Integer.parseInt(found.group(1)) - 1, count = Integer.parseInt(found.group(2));
            if (count > most || at < 0 || at >= count) return null;
            if (parts.size() > SENDERS) parts.clear();
            // They come in order, so the first one is the start of something new.
            String[] all = parts.compute(from, (one, before) -> before == null || before.length != count || at == 0 ? new String[count] : before);
            all[at] = data;
            if (Arrays.asList(all).contains(null)) return null;
            parts.remove(from);
            data = String.join("", all);
        }
        try {
            return Base64.getUrlDecoder().decode(data);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    void clear() {
        parts.clear();
    }
}
