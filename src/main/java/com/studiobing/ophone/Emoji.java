package com.studiobing.ophone;

import net.minecraft.text.OrderedText;
import org.jspecify.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Every emoji. Most are several characters for a computer, which the game's text would take apart, so on the phone each one is a single letter that
 * nothing else uses. The phone's fonts have room for those, and {@link Paint} puts the pictures there. Whatever leaves the phone has the real ones.
 */
final class Emoji {
    /** Where the letters start, in a part of Unicode that's left for things like this. */
    static final char FIRST = '\uE000';
    /** How many characters the longest ones are made of, without the ones that only say how to draw it. */
    private static final int MOST = 10;
    private static final int LOOKS = 0xFE0F, PLAIN = 0xFE0E, JOINS = 0x200D;

    /**
     * @param glyph what Apple's font calls the picture, or nothing
     * @param group where it is in the menu, or -1 for one with another skin
     */
    record One(char letter, String text, String glyph, int group, String name, String words) {
    }

    /** Read once, when the first text is drawn. */
    private static final class All {
        static final List<One> ALL = new ArrayList<>();
        static final Map<String, One> BY = new HashMap<>();
        static final Set<Integer> STARTS = new HashSet<>();
        /** The five skins of each one that has them, from light to dark. */
        static final Map<String, One[]> SKINS = new HashMap<>();

        static {
            for (String[] line : lines("list")) add(line[1], line[2], Integer.parseInt(line[0]), line[3], line.length > 4 ? line[4] : "");
            for (String[] line : lines("tones")) {
                One one = add(line[0], line[1], -1, "", "");
                int[] tones = one.text.codePoints().filter(Emoji::tone).distinct().toArray();
                if (tones.length == 1) SKINS.computeIfAbsent(bare(one.text, true), text -> new One[5])[tones[0] - 0x1F3FB] = one;
            }
            SKINS.values().removeIf(skins -> Arrays.stream(skins).anyMatch(one -> one == null));
        }

        private static One add(String codes, String glyph, int group, String name, String words) {
            StringBuilder text = new StringBuilder();
            for (String code : codes.split(" ")) text.appendCodePoint(Integer.parseInt(code, 16));
            One one = new One((char) (FIRST + ALL.size()), text.toString(), glyph, group, name, words);
            ALL.add(one);
            BY.put(bare(one.text, false), one);
            STARTS.add(one.text.codePointAt(0));
            return one;
        }

        private static List<String[]> lines(String name) {
            try (var in = Emoji.class.getResourceAsStream("/assets/ophone/emoji/" + name + ".txt")) {
                if (in == null) throw new IOException("It isn't there");
                return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().map(line -> line.split("\t", -1)).toList();
            } catch (IOException e) {
                throw new IllegalStateException("oPhone's emoji are missing", e);
            }
        }
    }

    private Emoji() {
    }

    private static boolean tone(int letter) {
        return letter >= 0x1F3FB && letter <= 0x1F3FF;
    }

    /** Without what only says how to draw it, which some computers leave out, and maybe without its skin. */
    private static String bare(String text, boolean any) {
        StringBuilder bare = new StringBuilder();
        text.codePoints().filter(one -> one != LOOKS && !(any && tone(one))).forEach(bare::appendCodePoint);
        return bare.toString();
    }

    static List<One> all() {
        return All.ALL;
    }

    /** Reads them ahead of time. */
    static void load() {
        all();
    }

    static boolean is(int letter) {
        return letter >= FIRST && letter < FIRST + All.ALL.size();
    }

    static One of(char letter) {
        return All.ALL.get(letter - FIRST);
    }

    /** By how it's really written. */
    static @Nullable One of(String text) {
        return All.BY.get(bare(text, false));
    }

    /** The five skins it can have, or nothing. */
    static One @Nullable [] skins(One one) {
        return All.SKINS.get(bare(one.text, true));
    }

    // ---------------------------------------------------------------- there and back

    /** Whether there could be one, which is quick to say no to for nearly every text. */
    private static boolean maybe(String text) {
        for (int i = 0; i < text.length(); i++) {
            char one = text.charAt(i);
            if (one >= 0x203C && (one < FIRST || one > 0xF8FF) || one == 0x20E3 || one == LOOKS) return true;
        }
        return false;
    }

    /** What the phone draws. */
    static String show(String text) {
        return maybe(text) ? show(text, null) : text;
    }

    /** Where each letter of what's drawn is in the text itself, and the end. */
    static int[] places(String text) {
        List<Integer> places = new ArrayList<>();
        show(text, places);
        places.add(text.length());
        return places.stream().mapToInt(Integer::intValue).toArray();
    }

    private static String show(String text, @Nullable List<Integer> places) {
        StringBuilder shown = new StringBuilder();
        for (int i = 0; i < text.length(); ) {
            Found found = All.STARTS.contains(text.codePointAt(i)) ? find(text, i) : null;
            int end = found == null ? i + 1 : found.end;
            shown.append(found == null ? text.charAt(i) : found.one.letter);
            if (places != null) places.add(i);
            i = end;
        }
        return shown.toString();
    }

    private record Found(One one, int end) {
    }

    /** The longest one that starts there. */
    private static @Nullable Found find(String text, int from) {
        Found found = find(text, from, false);
        int next = found == null || found.end >= text.length() ? 0 : text.codePointAt(found.end);
        // There's no picture of some people with two skins, but one without them.
        if (next == JOINS || tone(next)) {
            Found any = find(text, from, true);
            if (any != null && any.end > found.end) return any;
        }
        return found;
    }

    private static @Nullable Found find(String text, int from, boolean any) {
        StringBuilder read = new StringBuilder();
        One one = null;
        int end = from, count = 0;
        // A sign like a heart is only a picture if it's asked for, but everything newer always is.
        boolean looks = false, asked = false;
        for (int i = from; i < text.length() && count < MOST; ) {
            int letter = text.codePointAt(i);
            i += Character.charCount(letter);
            if (letter == LOOKS) {
                asked = true;
                if (end == i - 1 && one != null) {
                    end = i;
                    looks = true;
                }
                continue;
            }
            if (any && tone(letter)) {
                if (end == i - 2 && one != null) end = i;
                continue;
            }
            read.appendCodePoint(letter);
            count++;
            asked |= letter >= 0x1F000;
            One next = All.BY.get(read.toString());
            if (next == null) continue;
            one = next;
            end = i;
            looks = asked;
        }
        if (one == null || !looks && one.text.indexOf(LOOKS) >= 0 || end < text.length() && text.charAt(end) == PLAIN) return null;
        return new Found(one, end);
    }

    /** What everybody else gets. */
    static String real(String shown) {
        StringBuilder real = null;
        for (int i = 0; i < shown.length(); i++) {
            char letter = shown.charAt(i);
            if (is(letter) && real == null) real = new StringBuilder(shown.substring(0, i));
            if (real == null) continue;
            if (is(letter)) real.append(of(letter).text);
            else real.append(letter);
        }
        return real == null ? shown : real.toString();
    }

    /** As much of a real text as fits, without cutting through anything. */
    static String cut(String real, int most) {
        if (real.length() <= most) return real;
        int[] places = places(real);
        int end = 0;
        for (int place : places) if (place <= most) end = place;
        if (end > 0 && Character.isHighSurrogate(real.charAt(end - 1))) end--;
        return real.substring(0, end);
    }

    /** How many there are if it has nothing else in it, and otherwise 0. */
    static int alone(String text) {
        if (!maybe(text)) return 0;
        int count = 0;
        for (char one : show(text).toCharArray()) {
            if (is(one)) count++;
            else if (one != ' ') return 0;
        }
        return count;
    }

    static boolean in(OrderedText text) {
        return !text.accept((at, style, letter) -> !is(letter));
    }

    // ---------------------------------------------------------------- the menu

    /** What an iPhone has there before anybody has used one. */
    private static final String USUAL = "😂 ❤️ 😍 🤣 😊 🙏 💕 😭 😘 👍 😅 👏 😁 🔥 🥰 💔 💖 💙 😢 🤔 😆 🙄 💪 😉 ☺️ 👌 🤗 💜 😔 😎";

    /** The ones that were used last, and the usual ones after those. */
    static List<One> recent(List<String> used, int most) {
        List<One> all = new ArrayList<>();
        for (List<String> some : List.of(used, Arrays.asList(USUAL.split(" ")))) {
            for (String text : some) {
                One one = of(text);
                if (one != null && !all.contains(one) && all.size() < most) all.add(one);
            }
        }
        return all;
    }

    /** By what they're called and what they stand for. The better one fits, the earlier it comes. */
    static List<One> find(String what) {
        String[] words = what.strip().toLowerCase(Locale.ROOT).split("\\s+");
        List<List<One>> found = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (One one : all()) {
            if (one.group < 0) continue;
            int worst = 0;
            for (String word : words) {
                String name = " " + one.name.toLowerCase(Locale.ROOT);
                worst = Math.max(worst, name.startsWith(" " + word) ? 0 : name.contains(" " + word) ? 1 : (" " + one.words.toLowerCase(Locale.ROOT)).contains(" " + word) ? 2 : 3);
            }
            if (worst < 3) found.get(worst).add(one);
        }
        List<One> all = new ArrayList<>();
        found.forEach(all::addAll);
        return all;
    }
}
