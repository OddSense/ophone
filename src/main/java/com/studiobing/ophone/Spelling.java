package com.studiobing.ophone;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How a word sounds that's in no list, from its letters alone, like the names that players give themselves. The rules are a small set of our own for American
 * English. They're wrong now and then, as English is, but it's always something that can be said.
 */
final class Spelling {
    private static final String VOWELS = "AIOWYæɑəɛɜɪiɔʊuʌᵊᵻɐ", LETTERS = "aeiouy";
    /**
     * What's before it, the letters, what's after it, and how they sound. The first one that fits counts, so the longest are first. Before and after: # is the
     * edge of the word, V any vowel, C any other letter, E one of e, i, and y, S a single consonant and then a vowel, which makes the vowel before it long, M a
     * vowel anywhere before it, and anything else is just that. A small letter o in front of a sound means that it's never stressed.
     */
    private static final String[][] RULES = {
        // Endings.
        {"M", "tions", "#", "ʃoənz"}, {"M", "tion", "#", "ʃoən"}, {"M", "sion", "#", "ʒoən"}, {"M", "cian", "#", "ʃoən"}, {"M", "tial", "#", "ʃoəl"}, {"M", "cial", "#", "ʃoəl"}, {"M", "tious", "#", "ʃoəs"}, {"M", "cious", "#", "ʃoəs"},
        {"M", "ture", "#", "ʧoəɹ"}, {"M", "sure", "#", "ʒoəɹ"}, {"M", "ous", "#", "oəs"}, {"M", "ism", "#", "ɪzoəm"}, {"M", "age", "#", "oɪʤ"}, {"M", "less", "#", "loəs"}, {"M", "ness", "#", "noəs"}, {"M", "ment", "#", "moənt"},
        {"M", "able", "#", "oəboəl"}, {"M", "ible", "#", "oəboəl"}, {"MC", "le", "#", "oəl"}, {"MC", "les", "#", "oəlz"}, {"M", "ing", "#", "oɪŋ"}, {"M", "ings", "#", "oɪŋz"}, {"M", "er", "#", "oəɹ"}, {"M", "ers", "#", "oəɹz"}, {"M", "or", "#", "oəɹ"}, {"M", "ors", "#", "oəɹz"},
        {"M", "ar", "#", "oəɹ"}, {"Mt", "ed", "#", "oᵻd"}, {"Md", "ed", "#", "oᵻd"}, {"M", "ed", "#", "d"}, {"M", "en", "#", "oən"}, {"M", "on", "#", "oən"}, {"M", "an", "#", "oən"}, {"M", "in", "#", "oɪn"}, {"M", "al", "#", "oəl"}, {"M", "el", "#", "oəl"}, {"M", "il", "#", "oəl"},
        {"M", "ique", "#", "ik"}, {"M", "igue", "#", "iɡ"}, {"M", "ine", "#", "in"}, {"M", "ive", "#", "oɪv"}, {"M", "ite", "#", "It"}, {"M", "ity", "#", "oəɾoi"}, {"M", "ia", "#", "oioə"}, {"M", "io", "#", "oiO"}, {"M", "ius", "#", "oioəs"}, {"M", "us", "#", "oəs"}, {"M", "um", "#", "oəm"},
        {"M", "a", "#", "oə"}, {"M", "ah", "#", "oə"}, {"M", "ie", "#", "oi"}, {"M", "ies", "#", "oiz"}, {"M", "ey", "#", "oi"}, {"M", "eys", "#", "oiz"}, {"M", "y", "#", "oi"}, {"M", "i", "#", "oi"}, {"M", "o", "#", "O"}, {"M", "os", "#", "Oz"}, {"M", "e", "#", ""}, {"M", "es", "#", "z"},
        // At the start.
        {"#", "kn", "", "n"}, {"#", "gn", "", "n"}, {"#", "wr", "", "ɹ"}, {"#", "ps", "", "s"}, {"#", "pn", "", "n"}, {"#", "wh", "o", "h"}, {"#", "wh", "", "w"}, {"#", "x", "C", "ɛks"}, {"#", "x", "", "z"}, {"#", "mc", "", "moək"}, {"#", "tz", "", "z"}, {"#", "ts", "", "s"}, {"#", "ng", "", "oəŋɡ"},
        // More than one letter for one sound.
        {"", "tch", "", "ʧ"}, {"", "sch", "", "ʃ"}, {"", "dge", "", "ʤ"}, {"", "dg", "E", "ʤ"}, {"", "ght", "", "t"}, {"", "ngue", "#", "ŋ"}, {"", "chr", "", "kɹ"}, {"", "ch", "", "ʧ"}, {"", "ck", "", "k"}, {"", "sh", "", "ʃ"}, {"", "ph", "", "f"}, {"", "th", "", "θ"},
        {"", "gh", "#", ""}, {"", "gh", "C", ""}, {"", "gh", "", "ɡ"}, {"", "ng", "#", "ŋ"}, {"", "ng", "E", "nʤ"}, {"", "ng", "V", "ŋɡ"}, {"", "ngl", "", "ŋɡl"}, {"", "ngr", "", "ŋɡɹ"}, {"", "ng", "", "ŋ"}, {"", "nk", "", "ŋk"}, {"", "nx", "", "ŋks"}, {"", "nq", "", "ŋk"},
        {"", "sci", "", "sI"}, {"", "sc", "E", "s"}, {"", "ss", "", "s"}, {"", "zz", "", "z"}, {"", "qu", "e#", "k"}, {"", "qu", "", "kw"}, {"", "q", "", "k"}, {"", "x", "", "ks"}, {"", "cc", "E", "ks"}, {"", "cc", "", "k"}, {"", "mb", "#", "m"}, {"", "mn", "#", "m"}, {"", "tz", "", "ts"},
        {"", "kh", "", "k"}, {"", "rh", "", "ɹ"}, {"", "bh", "", "b"}, {"", "dh", "", "d"}, {"", "zh", "", "ʒ"}, {"", "wh", "", "w"},
        // Vowels before an r.
        {"", "eer", "", "ɪɹ"}, {"", "ear", "C", "ɜɹ"}, {"", "ear", "", "ɪɹ"}, {"", "air", "", "ɛɹ"}, {"", "ayr", "", "ɛɹ"}, {"", "are", "#", "ɛɹ"}, {"", "ere", "#", "ɪɹ"}, {"", "ire", "#", "Iəɹ"}, {"", "yre", "#", "Iəɹ"}, {"", "ore", "", "ɔɹ"}, {"", "oar", "", "ɔɹ"}, {"", "oor", "", "ɔɹ"}, {"", "our", "", "Wəɹ"}, {"", "ure", "#", "jʊɹ"},
        {"w", "ar", "", "ɔɹ"}, {"w", "or", "", "ɜɹ"}, {"", "arr", "V", "ɛɹ"}, {"", "err", "V", "ɛɹ"}, {"", "irr", "V", "ɪɹ"}, {"", "orr", "V", "ɔɹ"}, {"", "ar", "V", "ɛɹ"}, {"", "ar", "", "ɑɹ"}, {"", "er", "V", "ɛɹ"}, {"", "er", "", "ɜɹ"}, {"", "ir", "V", "ɪɹ"}, {"", "ir", "", "ɜɹ"}, {"", "yr", "V", "Iɹ"}, {"", "yr", "", "ɜɹ"}, {"", "or", "", "ɔɹ"}, {"", "ur", "V", "ʊɹ"}, {"", "ur", "", "ɜɹ"},
        // Two vowels or more.
        {"", "eigh", "", "A"}, {"", "igh", "", "I"}, {"", "augh", "", "ɔ"}, {"", "ough", "t", "ɔ"}, {"", "ough", "", "O"}, {"", "eau", "", "O"}, {"", "aii", "", "I"}, {"#C", "ai", "#", "I"}, {"#CC", "ai", "#", "I"}, {"", "ai", "", "A"}, {"", "ay", "", "A"}, {"", "au", "", "ɔ"}, {"", "aw", "", "ɔ"}, {"", "aa", "", "ɑ"}, {"", "ae", "", "A"}, {"", "ao", "", "W"},
        {"", "eau", "", "O"}, {"", "ea", "", "i"}, {"", "ee", "", "i"}, {"", "ei", "", "A"}, {"", "eu", "", "u"}, {"", "ew", "", "u"}, {"", "ey", "", "A"}, {"", "eo", "", "iO"}, {"", "ia", "", "iə"}, {"C", "ie", "#", "I"}, {"", "ie", "", "i"}, {"", "io", "", "iO"}, {"", "iu", "", "iu"}, {"", "ii", "", "i"},
        {"", "oa", "", "O"}, {"", "oe", "", "O"}, {"", "oi", "", "Y"}, {"", "oy", "", "Y"}, {"", "ook", "", "ʊk"}, {"", "oo", "", "u"}, {"", "ou", "", "W"}, {"", "ow", "#", "O"}, {"", "ow", "", "W"}, {"g", "ue", "#", ""}, {"", "ue", "", "u"}, {"", "ui", "", "u"}, {"q", "u", "V", "w"}, {"g", "u", "V", "w"}, {"", "uy", "", "I"}, {"", "ye", "#", "I"},
        // One vowel, short or long.
        {"", "all", "", "ɔl"}, {"", "alk", "", "ɔk"}, {"", "ald", "", "ɔld"}, {"w", "a", "C", "ɑ"}, {"", "ange", "", "Anʤ"}, {"", "old", "", "Old"}, {"", "olt", "", "Olt"}, {"", "oll", "#", "Ol"}, {"", "ind", "#", "Ind"}, {"", "ild", "#", "Ild"},
        {"", "a", "S", "A"}, {"", "e", "S", "i"}, {"", "i", "S", "I"}, {"", "o", "S", "O"}, {"j", "u", "S", "u"}, {"r", "u", "S", "u"}, {"l", "u", "S", "u"}, {"", "u", "S", "u"}, {"", "y", "S", "I"},
        {"#C", "a", "#", "ɑ"}, {"", "a", "#", "ə"}, {"#C", "e", "#", "i"}, {"", "e", "#", "i"}, {"#C", "i", "#", "I"}, {"#CC", "i", "#", "I"}, {"", "i", "#", "i"}, {"", "o", "#", "O"}, {"", "u", "#", "u"}, {"#C", "y", "#", "I"}, {"#CC", "y", "#", "I"}, {"", "y", "#", "i"}, {"", "y", "V", "j"},
        {"", "i", "V", "i"}, {"", "e", "V", "i"}, {"", "a", "", "æ"}, {"", "e", "", "ɛ"}, {"", "i", "", "ɪ"}, {"", "o", "", "ɑ"}, {"", "u", "", "ʌ"}, {"", "y", "", "ɪ"},
        // Everything else.
        {"", "bb", "", "b"}, {"", "b", "", "b"}, {"", "c", "E", "s"}, {"", "c", "", "k"}, {"", "dd", "", "d"}, {"", "d", "", "d"}, {"", "ff", "", "f"}, {"", "f", "", "f"}, {"", "gg", "", "ɡ"}, {"V", "g", "e", "ʤ"}, {"#", "g", "y", "ʤ"}, {"", "g", "", "ɡ"},
        {"", "h", "V", "h"}, {"", "h", "", ""}, {"", "jj", "", "ʤ"}, {"", "j", "", "ʤ"}, {"", "kk", "", "k"}, {"", "k", "", "k"}, {"", "ll", "", "l"}, {"", "l", "", "l"}, {"", "mm", "", "m"}, {"", "m", "", "m"}, {"", "nn", "", "n"}, {"", "n", "", "n"}, {"", "pp", "", "p"}, {"", "p", "", "p"},
        {"", "rr", "", "ɹ"}, {"", "r", "", "ɹ"}, {"C", "s", "#", "s"}, {"V", "s", "e", "z"}, {"", "s", "", "s"}, {"", "tt", "", "t"}, {"", "t", "", "t"}, {"", "vv", "", "v"}, {"", "v", "", "v"}, {"", "ww", "", "w"}, {"", "w", "V", "w"}, {"", "w", "", ""}, {"", "z", "", "z"}
    };
    /** What a word can start and end with, so there's no sound that nobody could make. */
    private static final int LUMP = 4;

    private Spelling() {
    }

    /** How it sounds, or null if it can only be spelled out. */
    static String sound(String word) {
        String letters = word.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "").replaceAll("(.)\\1{2,}", "$1$1").replaceAll("([hjkqvwxy])\\1", "$1");
        if (letters.isEmpty() || !says(letters)) return null;
        String text = "#" + letters + "#";
        List<String> sounds = new ArrayList<>();
        for (int at = 1; at < text.length() - 1; ) {
            int next = at;
            for (String[] rule : RULES) {
                if (!text.startsWith(rule[1], at) || !before(text, at, rule[0]) || !after(text, at + rule[1].length(), rule[2])) continue;
                split(rule[3], sounds);
                next = at + rule[1].length();
                break;
            }
            at = next > at ? next : at + 1;
        }
        return stress(sounds);
    }

    /** Whether there are enough vowels between the other letters for a mouth. */
    private static boolean says(String letters) {
        int lump = 0;
        boolean vowel = false;
        for (int i = 0; i < letters.length(); i++) {
            if (LETTERS.indexOf(letters.charAt(i)) >= 0) {
                vowel = true;
                lump = 0;
            } else if (++lump > LUMP + (i + 1 == letters.length() ? 1 : 0)) return false;
        }
        return vowel;
    }

    private static boolean before(String text, int at, String what) {
        if (what.startsWith("M")) {
            if (!what.substring(1).isEmpty() && !before(text, at, what.substring(1))) return false;
            for (int i = 1; i < at; i++) if (LETTERS.indexOf(text.charAt(i)) >= 0) return true;
            return false;
        }
        for (int i = what.length() - 1, j = at - 1; i >= 0; i--, j--) if (j < 0 || !fits(text.charAt(j), what.charAt(i))) return false;
        return true;
    }

    private static boolean after(String text, int at, String what) {
        if (what.equals("S")) {
            // One consonant and a vowel that isn't the end of an ending, or two that belong together.
            if (at + 1 >= text.length() || !fits(text.charAt(at), 'C')) return false;
            if (text.charAt(at) == 'x') return false;
            int then = at + 1;
            if ("ptkbdgcf".indexOf(text.charAt(at)) >= 0 && (text.charAt(then) == 'l' || text.charAt(then) == 'r') || text.startsWith("th", at) || text.startsWith("sh", at) || text.startsWith("ph", at) || text.startsWith("ch", at)) then++;
            return then < text.length() && fits(text.charAt(then), 'V') && !text.startsWith("ic", then) && !text.startsWith("id#", then) && !text.startsWith("it#", then) && !text.startsWith("ity", then) && !text.startsWith("ish", then);
        }
        for (int i = 0; i < what.length(); i++) if (at + i >= text.length() || !fits(text.charAt(at + i), what.charAt(i))) return false;
        return true;
    }

    private static boolean fits(char letter, char what) {
        return switch (what) {
            case '#' -> letter == '#';
            case 'V' -> LETTERS.indexOf(letter) >= 0;
            case 'C' -> letter != '#' && LETTERS.indexOf(letter) < 0;
            case 'E' -> letter == 'e' || letter == 'i' || letter == 'y';
            default -> letter == what;
        };
    }

    private static void split(String sound, List<String> to) {
        for (int i = 0; i < sound.length(); i++) {
            if (sound.charAt(i) == 'o') {
                to.add("o" + sound.charAt(++i));
            } else to.add(sound.substring(i, i + 1));
        }
    }

    /** One vowel is the loudest. Short words have it at the front, and longer ones before their last or second to last vowel. */
    private static String stress(List<String> sounds) {
        List<Integer> vowels = new ArrayList<>();
        for (int i = 0; i < sounds.size(); i++) if (VOWELS.indexOf(sounds.get(i).charAt(sounds.get(i).length() - 1)) >= 0) vowels.add(i);
        if (vowels.isEmpty()) return null;
        int best;
        if (vowels.size() <= 2) best = vowels.getFirst();
        else {
            int near = vowels.get(vowels.size() - 2), far = vowels.get(vowels.size() - 3), last = vowels.getLast();
            // Heavy: long, or with two consonants behind it.
            boolean heavy = !weak(sounds.get(near)) && ("AIOWYiu".contains(sounds.get(near)) || last - near > 2);
            best = heavy ? near : far;
        }
        if (weak(sounds.get(best))) for (int one : vowels) if (!weak(sounds.get(one))) {
            best = one;
            break;
        }
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < sounds.size(); i++) {
            String sound = sounds.get(i);
            char now = sound.charAt(sound.length() - 1);
            // The same sound twice in a row is only once in the mouth.
            if (!all.isEmpty() && all.charAt(all.length() - 1) == now && VOWELS.indexOf(now) < 0) continue;
            if (i == best) all.append('ˈ');
            else if (vowels.size() > 2 && i < best && (now == 'æ' || now == 'ʌ') && vowels.getFirst() == i && i + 1 < best) now = 'ə';
            else if (vowels.size() > 3 && !weak(sound) && Math.abs(vowels.indexOf(i) - vowels.indexOf(best)) >= 2 && VOWELS.indexOf(now) >= 0) all.append('ˌ');
            all.append(now);
        }
        // Between two vowels, a t is as soft as a d.
        return all.toString().replaceAll("(?<=[" + VOWELS + "ɹ])t(?=[əiᵻɪO])", "ɾ");
    }

    private static boolean weak(String sound) {
        return sound.length() > 1 || sound.equals("ə");
    }
}
