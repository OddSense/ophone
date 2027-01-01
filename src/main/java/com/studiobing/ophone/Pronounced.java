package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which sounds every word has, in the signs that Kore reads. Most are in a list of 180,000 words. Another word gets its sounds from the one it's made of, from two
 * words written together, or from its letters, so nothing's ever left out. Only what no mouth could say is spelled out.
 */
final class Pronounced {
    private static final String VOWELS = "AIOWYæɑəɛɜɪiɔʊuʌᵊᵻɐ", STRESS = "ˈˌ";
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}]+(?:'[\\p{L}\\p{M}]+)*|[.,!?;:()\"]");
    /** The names of the letters. */
    private static final Map<Character, String> LETTERS = Map.ofEntries(Map.entry('a', "ˈA"), Map.entry('b', "bˈi"), Map.entry('c', "sˈi"), Map.entry('d', "dˈi"), Map.entry('e', "ˈi"), Map.entry('f', "ˈɛf"), Map.entry('g', "ʤˈi"),
        Map.entry('h', "ˈAʧ"), Map.entry('i', "ˈI"), Map.entry('j', "ʤˈA"), Map.entry('k', "kˈA"), Map.entry('l', "ˈɛl"), Map.entry('m', "ˈɛm"), Map.entry('n', "ˈɛn"), Map.entry('o', "ˈO"), Map.entry('p', "pˈi"), Map.entry('q', "kjˈu"),
        Map.entry('r', "ˈɑɹ"), Map.entry('s', "ˈɛs"), Map.entry('t', "tˈi"), Map.entry('u', "jˈu"), Map.entry('v', "vˈi"), Map.entry('w', "dˈʌbᵊlju"), Map.entry('x', "ˈɛks"), Map.entry('y', "wˈI"), Map.entry('z', "zˈi"));
    /** What the list doesn't have or has in another way: the game's words, a few names, and small words that are weak in a sentence. */
    private static final Map<String, String> OWN = new HashMap<>();

    static {
        String[] all = {"kai kˈI", "kore kˈɔɹA", "ophone ˈOfˌOn", "iphone ˈIfˌOn", "ipad ˈIpˌæd", "wifi wˈIfˌI", "minecraft mˈInkɹˌæft", "netherite nˈɛðəɹˌIt", "ender ˈɛndəɹ", "enderman ˈɛndəɹmˌæn", "endermen ˈɛndəɹmˌɛn",
            "ghast ɡˈæst", "ghastling ɡˈæstlɪŋ", "shulker ʃˈʌlkəɹ", "piglin pˈɪɡlɪn", "hoglin hˈɑɡlɪn", "zoglin zˈɑɡlɪn", "sculk skˈʌlk", "prismarine pɹˈɪzməɹˌin", "deepslate dˈipslˌAt", "endermite ˈɛndəɹmˌIt", "herobrine hˈɛɹəbɹˌIn",
            "axolotl ˈæksəlˌɑɾᵊl", "allay əlˈA", "vex vˈɛks", "wither wˈɪðəɹ", "illager ˈɪləʤəɹ", "pillager pˈɪləʤəɹ", "ravager ɹˈævəʤəɹ", "evoker ɪvˈOkəɹ", "vindicator vˈɪndəkˌAɾəɹ", "bogged bˈɑɡd", "copper kˈɑpəɹ",
            "lapis lˈæpɪs", "lazuli lˈæzəli", "purpur pˈɜɹpəɹ", "chorus kˈɔɹəs", "elytra ɪlˈItɹə", "smite smˈIt", "netherrack nˈɛðəɹɹˌæk", "bastion bˈæsʧən", "mojang mˈOʤˌæŋ", "hypixel hˈIpˌɪksᵊl", "modrinth mˈɑdɹɪnθ", "cubit kjˈubɪt",
            "tiktok tˈɪktˌɑk", "youtube jˈutˌub", "shazam ʃəzˈæm", "spotify spˈɑɾəfˌI", "airdrop ˈɛɹdɹˌɑp", "facetime fˈAstˌIm", "app ˈæp", "apps ˈæps", "emoji ɪmˈOʤi", "emojis ɪmˈOʤiz", "selfie sˈɛlfi", "screenshot skɹˈinʃˌɑt",
            "itz ˈɪts", "xbox ˈɛksbˌɑks", "playstation plˈAstˌAʃən", "discord dˈɪskˌɔɹd", "twitch twˈɪʧ", "mrbeast mˈɪstəɹ bˈist", "noob nˈub", "steve stˈiv", "xp ˌɛkspˈi", "am-letters ˌAˈɛm", "pm-letters pˌiˈɛm", "ok ˌOkˈA", "okay ˌOkˈA", "respawn ɹispˈɔn", "nametag nˈAmtˌæɡ", "unbreaking ˌʌnbɹˈAkɪŋ", "mending mˈɛndɪŋ", "vanilla vənˈɪlə",
            "miz mˈɪz", "missus mˈɪsɪz", "doctor dˈɑktəɹ", "sword sˈɔɹd", "swords sˈɔɹdz", "a ɐ", "an ɐn", "i ˌI", "o'clock əklˈɑk", "gonna ɡˈʌnə", "wanna wˈɑnə", "gotta ɡˈɑɾə", "lol lˈɑl", "smp ˌɛsˌɛmpˈi",
            "it's ɪts", "that's ðæts", "i'm ˌIm", "i'll ˌIl", "i've ˌIv", "i'd ˌId", "you're jʊɹ", "you'll jul", "you've juv", "you'd jud", "we're wɪɹ", "they're ðɛɹ", "there's ðɛɹz", "here's hˈɪɹz", "what's wˌʌts", "who's hˌuz", "where's wˌɛɹz",
            "how's hˌWz", "he's hiz", "she's ʃiz", "let's lˈɛts", "aren't ˈɑɹnt", "weren't wˈɜɹnt", "wasn't wˈʌzᵊnt", "won't wˈOnt", "can't kˈænt", "don't dˈOnt", "doesn't dˈʌzᵊnt", "didn't dˈɪdᵊnt", "haven't hˈævᵊnt", "hasn't hˈæzᵊnt",
            "couldn't kˈʊdᵊnt", "wouldn't wˈʊdᵊnt", "shouldn't ʃˈʊdᵊnt", "ain't ˈAnt", "minutes mˈɪnəts",
            // Names that aren't said the way they're written.
            "patricia pətɹˈɪʃə", "matthew mˈæθju", "anthony ˈænθəni", "margaret mˈɑɹɡɹət", "donald dˈɑnəld", "kimberly kˈɪmbəɹli", "emily ˈɛməli", "michelle mɪʃˈɛl", "kenneth kˈɛnəθ", "kevin kˈɛvɪn",
            "amanda əmˈændə", "brian bɹˈIən", "ryan ɹˈIən", "dorothy dˈɔɹəθi", "ronald ɹˈɑnəld", "stephanie stˈɛfəni", "rebecca ɹəbˈɛkə", "kathleen kæθlˈin", "angela ˈænʤələ", "pamela pˈæmələ", "nicole nɪkˈOl",
            "katherine kˈæθɹɪn", "catherine kˈæθɹɪn", "christine kɹɪstˈin", "debra dˈɛbɹə", "raymond ɹˈAmənd", "carolyn kˈɛɹəlɪn", "janet ʤˈænɪt", "jerry ʤˈɛɹi", "diane dIˈæn", "jose hOzˈA", "douglas dˈʌɡləs",
            "olivia əlˈɪviə", "zachary zˈækəɹi", "evelyn ˈɛvəlɪn", "jeremy ʤˈɛɹəmi", "megan mˈAɡən", "cheryl ʃˈɛɹəl", "keith kˈiθ", "andrea ˈændɹiə", "gerald ʤˈɛɹəld", "jacqueline ʤˈækwəlɪn", "sean ʃˈɔn",
            "teresa təɹˈisə", "theresa təɹˈisə", "janice ʤˈænɪs", "dylan dˈɪlən", "denise dənˈis", "juan wˈɑn", "marilyn mˈɛɹəlɪn", "danielle dænjˈɛl", "sophia sOfˈiə", "marie məɹˈi", "natalie nˈætəli",
            "neil nˈil", "lucas lˈukəs", "chloe klˈOi", "zoe zˈOi", "hugo hjˈuɡO", "microsoft mˈIkɹəsˌɔft", "wikipedia wˌɪkəpˈidiə", "pokemon pˈOkimˌɑn", "valorant vˈæləɹənt", "luigi luˈiʤi",
            "beethoven bˈAtˌOvən", "mozart mˈOtsɑɹt", "redstone ɹˈɛdstˌOn"};
        for (String one : all) OWN.put(one.substring(0, one.indexOf(' ')), one.substring(one.indexOf(' ') + 1));
    }

    /** Short words that somebody may write in capitals without meaning the letters. */
    private static final Set<String> SHORT = Set.of("a", "i", "an", "as", "at", "be", "by", "do", "go", "he", "if", "in", "is", "it", "me", "my", "no", "of", "oh", "on", "or", "so", "to", "up", "us", "we", "ok", "the", "and", "are", "but", "can", "did", "for", "get", "had", "has",
        "her", "him", "his", "how", "its", "let", "may", "new", "not", "now", "old", "one", "our", "out", "own", "say", "see", "she", "two", "use", "was", "way", "who", "why", "yes", "yet", "you", "all", "any", "big", "bad", "day", "end", "far", "fun", "got", "hey", "hit", "hot", "kai", "low", "man",
        "off", "put", "red", "ron", "run", "sir", "ten", "top", "try", "win", "won", "wow");
    private static final Set<String> COUNTS = Set.of("no", "of", "many", "hundred", "thousand", "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten");
    private static final Set<String> PLACES = Set.of("in", "at", "on", "near", "under", "with", "there", "here", "inside", "underwater", "together", "for");

    private final UnaryOperator<@Nullable String> list;

    /** @param list the sounds of a word, or null if it isn't in there. Big and small letters count. */
    Pronounced(UnaryOperator<@Nullable String> list) {
        this.list = list;
    }

    /** Whether it's one word although there are capitals in the middle, like "oPhone". */
    static boolean knows(String word) {
        return OWN.containsKey(word.toLowerCase(Locale.ROOT));
    }

    /** The sounds of a whole sentence that has nothing but words in it, with a space between two of them. */
    String of(String text) {
        java.util.List<String> tokens = new java.util.ArrayList<>();
        Matcher found = WORD.matcher(Spoken.bare(text).replace('-', ' '));
        while (found.find()) tokens.add(found.group());
        // Somebody shouts, so capitals don't mean letters.
        long large = text.chars().filter(Character::isUpperCase).count(), small = text.chars().filter(Character::isLowerCase).count();
        boolean shouts = large > 12 && large > small * 2;
        String[] said = new String[tokens.size()];
        for (int i = tokens.size() - 1; i >= 0; i--) {
            String token = tokens.get(i), next = "", before = i == 0 ? "" : tokens.get(i - 1).toLowerCase(Locale.ROOT);
            for (int j = i + 1; j < said.length && next.isEmpty() && Character.isLetter(tokens.get(j).charAt(0)); j++) next = said[j];
            said[i] = Character.isLetter(token.charAt(0)) ? word(shouts ? token.toLowerCase(Locale.ROOT) : token, before, i + 1 < tokens.size() ? tokens.get(i + 1).toLowerCase(Locale.ROOT) : "", next) : token;
        }
        StringBuilder all = new StringBuilder();
        boolean open = false;
        for (int i = 0; i < said.length; i++) {
            String now = said[i];
            boolean quote = now.equals("\""), starts = now.equals("(") || quote && !open;
            if (quote) {
                now = open ? "”" : "“";
                open = !open;
            }
            boolean sign = !Character.isLetter(tokens.get(i).charAt(0));
            if (!all.isEmpty() && (!sign || starts) && "(“".indexOf(all.charAt(all.length() - 1)) < 0) all.append(' ');
            all.append(now);
        }
        return all.toString();
    }

    /** @param next the sounds that come after it, as some words depend on that */
    private String word(String word, String before, String after, String next) {
        String low = word.toLowerCase(Locale.ROOT);
        boolean vowel = !next.isEmpty() && VOWELS.indexOf(next.charAt(STRESS.indexOf(next.charAt(0)) >= 0 && next.length() > 1 ? 1 : 0)) >= 0;
        switch (low) {
            case "the" -> {
                return vowel ? "ði" : "ðə";
            }
            case "to" -> {
                return next.isEmpty() ? "tu" : vowel ? "tʊ" : "tə";
            }
            case "a" -> {
                // Also a letter, like in "vitamin A" and at the end.
                return next.isEmpty() || word.equals("A") && !before.isEmpty() && Character.isLetter(before.charAt(0)) ? "ˈA" : "ɐ";
            }
            case "live", "lives" -> {
                if (PLACES.contains(after)) return low.equals("live") ? "lˈɪv" : "lˈɪvz";
            }
            case "uses" -> {
                if (after.equals("left") || COUNTS.contains(before)) return "jˈusᵻz";
            }
            case "use" -> {
                if (before.equals("no") || before.equals("of") || before.equals("in")) return "jˈus";
            }
            case "close" -> {
                if (after.equals("the") || after.equals("your") || after.equals("it")) return "klˈOz";
            }
            case "am", "pm" -> {
                if (word.equals("PM") || word.equals("AM") && !before.equals("i")) return OWN.get(low + "-letters");
            }
            default -> {
            }
        }
        String all = word.length() == 1 && !low.equals("i") ? LETTERS.get(low.charAt(0)) : known(word);
        if (all == null) all = capitals(word);
        if (all == null) all = made(low);
        // Somebody's name was taken already, so "Dark" is written with a q.
        String other = MASKED.matcher(low).replaceAll("a");
        if (all == null && !other.equals(low)) return word(other, before, after, next);
        if (all == null) all = Spelling.sound(low);
        return all != null ? all : spelled(low);
    }

    private static final Pattern MASKED = Pattern.compile("(?<=[b-df-hj-np-tv-xz])q(?=[b-df-hj-np-tv-xz])");

    private @Nullable String known(String word) {
        String low = word.toLowerCase(Locale.ROOT);
        if (word.equals("US") || word.equals("IT")) return null;
        // NASA is a word and NPC isn't. Words that are only like the letters, like "us", don't count.
        boolean large = word.length() > 1 && word.equals(word.toUpperCase(Locale.ROOT));
        if (large && word.length() <= 3 && !SHORT.contains(low)) return OWN.get(low);
        String all = OWN.get(low);
        if (all == null) all = list.apply(word);
        if (all == null) all = list.apply(low);
        if (all == null) all = list.apply(Character.toUpperCase(low.charAt(0)) + low.substring(1));
        return all;
    }

    /** Letters that people say one by one: "TNT", "NPCs", and "PVP". */
    private static @Nullable String capitals(String word) {
        boolean more = word.length() > 2 && word.endsWith("s"), whose = word.endsWith("'s") && word.length() > 3;
        String plain = whose ? word.substring(0, word.length() - 2) : more ? word.substring(0, word.length() - 1) : word;
        if (plain.length() < 2 || !plain.equals(plain.toUpperCase(Locale.ROOT)) || plain.contains("'")) return null;
        if (plain.length() > 3 && Spelling.sound(plain) != null) return null;
        String all = spelled(plain);
        return more || whose ? all + ending(all) : all;
    }

    /** Only the last letter is as loud as a word. */
    private static String spelled(String word) {
        StringBuilder all = new StringBuilder();
        String letters = word.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        for (int i = 0; i < letters.length(); i++) {
            String one = LETTERS.get(letters.charAt(i));
            all.append(i + 1 < letters.length() ? one.replace('ˈ', 'ˌ') : one);
        }
        // Another alphabet, which can't be said at all. There's at least a breath.
        return all.isEmpty() ? "…" : all.toString();
    }

    /** From the word that's in it: "endermen's", "blackstone", "waxed", or "unwaxed". */
    private @Nullable String made(String word) {
        if (word.endsWith("'s")) {
            String of = simple(word.substring(0, word.length() - 2));
            return of + ending(of);
        }
        if (word.endsWith("s'")) return simple(word.substring(0, word.length() - 1));
        if (word.contains("'")) {
            // Like in "rock'n'roll" and "D'Angelo".
            StringBuilder all = new StringBuilder();
            for (String part : word.split("'")) if (!part.isEmpty()) all.append(simple(part));
            return all.toString();
        }
        String all = ended(word);
        if (all != null) return all;
        for (String[] start : new String[][]{{"un", "ˌʌn"}, {"re", "ɹi"}, {"non", "nˌɑn"}, {"pre", "pɹi"}, {"anti", "ˌænti"}, {"super", "sˌupəɹ"}, {"mini", "mˌɪni"}, {"mega", "mˌɛɡə"}, {"over", "ˌOvəɹ"}, {"under", "ˌʌndəɹ"}, {"inter", "ˌɪntəɹ"}, {"multi", "mˌʌlti"}})
            if (word.length() > start[0].length() + 2 && word.startsWith(start[0])) {
                String rest = known(word.substring(start[0].length()));
                if (rest == null) rest = ended(word.substring(start[0].length()));
                if (rest != null) return start[1] + rest;
            }
        return two(word);
    }

    /** One part of it, whatever it takes. */
    private String simple(String word) {
        String all = word.length() == 1 ? LETTERS.get(word.charAt(0)) : known(word);
        if (all == null) all = made(word);
        if (all == null) all = Spelling.sound(word);
        return all != null ? all : spelled(word);
    }

    private @Nullable String ended(String word) {
        int most = word.length();
        if (most > 3 && word.endsWith("s") && !word.endsWith("ss")) {
            String of = stem(word.substring(0, most - 1));
            if (of == null && word.endsWith("es")) of = stem(word.substring(0, most - 2));
            if (of == null && word.endsWith("ies")) of = stem(word.substring(0, most - 3) + "y");
            if (of != null) return of + ending(of);
        }
        if (most > 4 && word.endsWith("ed")) {
            String of = root(word.substring(0, most - 2));
            if (of != null) return switch (of.charAt(of.length() - 1)) {
                case 't', 'd' -> soft(of) + "ᵻd";
                case 'p', 'k', 'f', 'θ', 'ʃ', 's', 'ʧ' -> of + "t";
                default -> of + "d";
            };
        }
        for (String[] end : new String[][]{{"ing", "ɪŋ"}, {"ings", "ɪŋz"}, {"er", "əɹ"}, {"ers", "əɹz"}, {"est", "ɪst"}, {"y", "i"}, {"ish", "ɪʃ"}, {"able", "əbᵊl"}, {"en", "ən"}, {"ity", "əɾi"}, {"ist", "ɪst"}, {"ists", "ɪsts"}, {"ism", "ˌɪzəm"}})
            if (most > end[0].length() + 2 && word.endsWith(end[0])) {
                String of = root(word.substring(0, most - end[0].length()));
                if (of != null) return soft(of) + end[1];
            }
        for (String[] end : new String[][]{{"ly", "li"}, {"less", "ləs"}, {"ness", "nəs"}, {"ful", "fᵊl"}, {"ment", "mənt"}, {"ments", "mənts"}, {"ship", "ʃˌɪp"}, {"ite", "ˌIt"}, {"craft", "kɹˌæft"}, {"man", "mˌæn"}, {"men", "mˌɛn"}, {"like", "lˌIk"}, {"ville", "vˌɪl"}, {"zilla", "zˌɪlə"}, {"o", "O"}, {"z", "z"}, {"x", "ks"}})
            if (most > end[0].length() + 2 && word.endsWith(end[0])) {
                String of = stem(word.substring(0, most - end[0].length()));
                if (of != null) return of + end[1];
            }
        return null;
    }

    private @Nullable String stem(String word) {
        return word.length() < 3 ? null : known(word);
    }

    /** Before an ending, a silent e is gone and the last letter may be there twice. */
    private @Nullable String root(String word) {
        String all = stem(word);
        if (all != null && !(word.length() > 2 && VOWELLESS.matcher(word).find())) return all;
        String with = stem(word + "e");
        if (with != null) return with;
        if (all != null) return all;
        int last = word.length() - 1;
        if (last > 2 && word.charAt(last) == word.charAt(last - 1)) return stem(word.substring(0, last));
        return word.endsWith("i") ? stem(word.substring(0, last) + "y") : null;
    }

    /** "hop" and "hope" both make "hoping", if only one p is there. */
    private static final Pattern VOWELLESS = Pattern.compile("[^aeiou][aeiou][^aeiouwxy]$");

    private static String soft(String of) {
        // A t between two vowels is as soft as a d.
        return of.endsWith("t") && of.length() > 1 && (VOWELS + "ɹ").indexOf(of.charAt(of.length() - 2)) >= 0 ? of.substring(0, of.length() - 1) + "ɾ" : of;
    }

    private static String ending(String of) {
        return switch (of.charAt(of.length() - 1)) {
            case 's', 'z', 'ʃ', 'ʒ', 'ʧ', 'ʤ' -> "ᵻz";
            case 'p', 't', 'k', 'f', 'θ' -> "s";
            default -> "z";
        };
    }

    /** Two words in one, where the second one is less loud: "glowstone". The more alike in length, the better, or a "s" would make a word of anything. */
    private @Nullable String two(String word) {
        String best = null;
        int most = 0;
        for (int at = 3; at <= word.length() - 3; at++) {
            int good = Math.min(at, word.length() - at);
            if (good <= most) continue;
            String one = part(word.substring(0, at)), other = part(word.substring(at));
            if (one == null || other == null) continue;
            most = good;
            best = one + other.replace("ˌ", "").replace('ˈ', 'ˌ');
        }
        return best;
    }

    private @Nullable String part(String word) {
        // Short ones have to be real words, as the list also knows a lot of names and foreign ones.
        if (word.length() == 3 && !SHORT.contains(word) && !PARTS.contains(word)) return null;
        String all = known(word);
        return all != null ? all : word.length() > 4 && word.endsWith("s") && known(word.substring(0, word.length() - 1)) instanceof String of ? of + ending(of) : null;
    }

    private static final Set<String> PARTS = Set.of("ice", "axe", "bow", "cat", "dog", "fox", "bat", "bee", "pig", "cow", "sky", "sun", "sea", "mud", "map", "net", "egg", "god", "pro", "box", "bot", "boy", "car", "cut", "fire", "fly", "gun", "gem", "ink", "jar", "key", "log", "oak", "ore", "pan", "pie", "pop", "pot",
        "rod", "row", "saw", "set", "sad", "tag", "tea", "tip", "toe", "toy", "war", "web", "wet", "zap", "zoo", "air", "arm", "art", "bug", "bus", "cup", "ear", "eye", "hat", "jam", "jet", "leg", "lip", "mad", "nut", "odd", "pet", "raw", "sit", "tnt");
}
