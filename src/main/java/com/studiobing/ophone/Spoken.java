package com.studiobing.ophone;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What Siri says out loud. Its answers are written for the eye, like "HT2", "1.5 s", or "xX_Kai_Xx", and a voice would read them letter by letter or leave them
 * out. What's on the screen never changes, only what's heard.
 */
final class Spoken {
    /** @param pause whether more than a comma ends it */
    record Piece(String text, boolean pause) {
    }

    /**
     * How many letters are said in one go. The first ones are shorter, as nothing's heard until all of it is ready. Kore's voice also gets lower in something long,
     * so a sentence that nobody can take a breath in is only cut when it's as long as the last one.
     */
    private static final int FIRST = 70, MOST = 120, LONGEST = 170, SOON = 60;

    private static final String NUMBER = "(?:\\d[\\d,]*)?\\.?\\d+", START = "(?<![\\w.,])", END = "(?![\\w])";
    /** What stands behind a number, for one of it and for more. */
    private static final Map<String, String[]> UNITS = Map.ofEntries(unit("s", "second"), unit("sec", "second"), unit("secs", "second"), unit("ms", "millisecond"), unit("min", "minute"), unit("mins", "minute"),
        unit("h", "hour"), unit("hr", "hour"), unit("hrs", "hour"), unit("m", "meter"), unit("km", "kilometer"), unit("cm", "centimeter"), unit("mm", "millimeter"), unit("mi", "mile"), unit("yd", "yard"),
        Map.entry("ft", new String[]{"foot", "feet"}), unit("kg", "kilogram"), unit("g", "gram"), unit("mg", "milligram"), unit("lb", "pound"), unit("lbs", "pound"), unit("oz", "ounce"), unit("L", "liter"),
        unit("mL", "milliliter"), unit("ml", "milliliter"), unit("KB", "kilobyte"), unit("kB", "kilobyte"), unit("MB", "megabyte"), unit("GB", "gigabyte"), unit("TB", "terabyte"), same("Hz", "hertz"),
        same("kHz", "kilohertz"), same("MHz", "megahertz"), same("GHz", "gigahertz"), same("%", "percent"), same("mph", "miles per hour"), same("km/h", "kilometers per hour"), same("kph", "kilometers per hour"),
        same("m/s", "meters per second"), same("b/s", "blocks per second"), same("fps", "frames per second"), same("FPS", "frames per second"), same("°C", "degrees Celsius"), same("°F", "degrees Fahrenheit"),
        same("°", "degrees"), same("km²", "square kilometers"), same("m²", "square meters"), same("sq mi", "square miles"), same("XP", "experience"), unit("tsp", "teaspoon"),
        unit("tbsp", "tablespoon"));
    private static final Pattern UNIT = Pattern.compile(START + "(-?" + NUMBER + ")(?: ?| )(km/h|m/s|b/s|km²|m²|sq mi|°C|°F|°|%|secs?|ms|mins?|hrs?|km|cm|mm|mi|yd|ft|kg|mg|lbs?|oz|m[lL]|[kKMGT]B|[kMG]?Hz|mph|kph|tsp|tbsp|fps|FPS|XP|s|h|m|g|L)" + "(?![\\w/'])");
    /** What a number in Roman letters stands behind. Alone, "I" and "V" and "X" could be anything. */
    private static final String LEVELS = "Sharpness|Smite|Arthropods|Protection|Efficiency|Unbreaking|Looting|Fortune|Power|Punch|Thorns|Respiration|Strider|Walker|Falling|Aspect|Knockback|Edge|Lure|Sea|Loyalty|"
        + "Impaling|Riptide|Piercing|Charge|Speed|Sneak|Density|Breach|Burst|Lunge|Strength|Haste|Slowness|Fatigue|Boost|Regeneration|Resistance|Poison|Weakness|Wither|Absorption|Saturation|Luck|Omen|Village|"
        + "Levitation|Health|Damage|Healing|Harming|Leaping|Swiftness|Master|Decay|Level|Tier|Part|Chapter|Act|Volume|War|Type|Phase|Stage|Class|Mark";
    private static final Pattern ROMAN = Pattern.compile("\\b([A-Z][a-z]+) ([IVX]{2,5}|[IVX](?<=\\b(?:" + LEVELS + ") [IVX]))\\b(?!['’.]\\w)");
    /** After these it's not the second one but the one before the third. */
    private static final Set<String> RULERS = Set.of("Elizabeth", "Charles", "George", "Henry", "Louis", "William", "Edward", "Richard", "James", "Paul", "Philip", "Napoleon", "Nicholas", "Catherine", "Francis", "Pius",
        "Benedict", "Leo", "Alexander", "Frederick", "Wilhelm", "Peter", "Mary", "Ramesses", "Cleopatra", "Ivan", "Otto", "Gustav", "Christian");
    private static final Map<String, String> SHORT = Map.ofEntries(Map.entry("e.g.", "for example"), Map.entry("i.e.", "that is"), Map.entry("vs.", "versus"), Map.entry("vs", "versus"), Map.entry("Mr.", "Mister"),
        Map.entry("Mrs.", "Missus"), Map.entry("Ms.", "Miz"), Map.entry("Dr.", "Doctor"), Map.entry("Prof.", "Professor"), Map.entry("Jr.", "Junior"), Map.entry("Sr.", "Senior"), Map.entry("approx.", "approximately"),
        Map.entry("ca.", "around"), Map.entry("c.", "around"), Map.entry("est.", "established"), Map.entry("incl.", "including"), Map.entry("max.", "maximum"), Map.entry("min.", "minimum"), Map.entry("Inc.", "Incorporated"),
        Map.entry("Ltd.", "Limited"), Map.entry("Co.", "Company"), Map.entry("Mt.", "Mount"), Map.entry("Ft.", "Fort"), Map.entry("w/", "with"), Map.entry("w/o", "without"), Map.entry("a.k.a.", "also known as"),
        Map.entry("aka", "also known as"), Map.entry("feat.", "featuring"), Map.entry("ft.", "featuring"));
    private static final String MONTHS = "January|February|March|April|May|June|July|August|September|October|November|December";

    private Spoken() {
    }

    private static Map.Entry<String, String[]> unit(String sign, String one) {
        return Map.entry(sign, new String[]{one, one + "s"});
    }

    private static Map.Entry<String, String[]> same(String sign, String all) {
        return Map.entry(sign, new String[]{all, all});
    }

    private static String each(String text, Pattern what, Function<MatchResult, String> to) {
        Matcher found = what.matcher(text);
        StringBuilder all = new StringBuilder();
        while (found.find()) found.appendReplacement(all, Matcher.quoteReplacement(to.apply(found.toMatchResult())));
        return found.appendTail(all).toString();
    }

    private static String each(String text, String what, Function<MatchResult, String> to) {
        return each(text, Pattern.compile(what), to);
    }

    // ---------------------------------------------------------------- for any voice

    /** The same answer for the ear, still with numbers in it. That's enough for the computer's own voice. */
    static String plain(String text) {
        String all = clean(text);
        // Addresses.
        all = each(all, "https?://(?:www\\.)?([\\w.-]*\\w)[^\\s,;)]*?(?=[.!?]?(?:[\\s,;)]|$))", at -> at.group(1));
        all = each(all, "(?<![\\w.])(?:[A-Za-z0-9-]+\\.)+(?:com|net|org|io|gg|tv|gov|edu|uk|us|app|dev|fun|me|co)(?:/[\\w/-]*)?\\b", at -> at.group().replaceAll("/.*", "").replaceFirst("^www\\.", "").replace(".", " dot "));
        for (String one : List.of("e.g.", "i.e.", "a.k.a.", "vs.", "Mrs.", "Mr.", "Ms.", "Dr.", "Prof.", "Jr.", "Sr.", "approx.", "ca.", "c.", "est.", "incl.", "max.", "min.", "Inc.", "Ltd.", "Co.", "Mt.", "Ft.", "feat.", "w/o", "w/", "vs", "aka"))
            all = all.replaceAll("(?<![\\w.])" + Pattern.quote(one) + "(?=[\\s,)]|$)(?!$)", SHORT.get(one));
        all = all.replaceAll("\\bSt\\. (?=[A-Z])", "Saint ").replaceAll("\\betc\\.(?=\\s+[a-z]|,)", "et cetera").replaceAll("\\betc\\b", "et cetera").replaceAll("\\b[Nn]o\\. (?=\\d)(?<=[a-z] [Nn]o\\. )", "number ");
        all = each(all, "(?<=\\d) ?([AaPp])\\.? ?[Mm]\\b(?:(\\.(?=\\s+\\p{Lu}[\\p{Ll}' ]|\\s*$))|\\.)?", at -> " " + at.group(1).toUpperCase(Locale.ROOT) + "M" + (at.group(2) == null ? "" : "."));
        all = each(all, "\\b(?:[A-Z]\\.){2,}(?:(?<=(\\.))(?=\\s*$))?", at -> at.group().replace(".", "") + (at.group(1) == null ? "" : "."));
        all = each(all, "\\b(Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sept?|Oct|Nov|Dec)\\b(?:\\.(?= ))?(?=,? \\d)|(?<=\\d )(Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sept?|Oct|Nov|Dec)\\b\\.?", at -> month(at.group()));
        // Tiers.
        all = each(all, "\\b(R?)([HL])T([1-5])\\b", at -> (at.group(1).isEmpty() ? "" : "retired ") + (at.group(2).equals("H") ? "high" : "low") + " tier " + at.group(3));
        all = all.replaceAll("\\bMCTiers\\b", "MC Tiers").replaceAll("\\bPvPTiers\\b", "PvP Tiers").replaceAll("\\bP[vV]P(?=s?\\b)", "PVP").replaceAll("\\bP[vV]E\\b", "PVE");
        all = each(all, ROMAN, at -> at.group(1) + " " + (RULERS.contains(at.group(1)) ? "the " + Numerals.ordinal(roman(at.group(2))) : roman(at.group(2))));
        // A stopwatch.
        all = each(all, START + "(\\d+):(\\d\\d)\\.(\\d+)" + END, at -> (at.group(1).matches("0+") ? "" : at.group(1) + (at.group(1).equals("1") ? " minute " : " minutes ")) + Integer.parseInt(at.group(2)) + "." + at.group(3) + " seconds");
        // Places, which are three numbers in a row.
        all = each(all, START + "(-?\\d+(?:\\.\\d+)?),? (~|-?\\d+(?:\\.\\d+)?),? (-?\\d+(?:\\.\\d+)?)" + END + "(?!,\\d)", at -> at.group(1) + ", " + at.group(2).replace("~", "any height") + ", " + at.group(3));
        // "1980s" and "the 80s" are years, but "30s" is half a minute.
        all = each(all, "\\b(\\d{3}0|(?<=[Tt]he |')\\d0)s\\b", at -> at.group(1) + "'s");
        all = each(all, UNIT, at -> at.group(1) + " " + UNITS.get(at.group(2))[Numerals.one(at.group(1)) ? 0 : 1]);
        all = all.replaceAll("(?<=^|[\\s(\\[])-(?=\\.?\\d)", "minus ");
        all = each(all, "([$€£¥])(" + NUMBER + ")(?: (million|billion|trillion|thousand))?", at -> money(at.group(1), at.group(2), at.group(3)));
        all = all.replaceAll("(?<=\\d) (?=(?:1/[234]|[23]/[34])\\b)", " and ").replaceAll("#(?=\\d)", "number ").replaceAll("\\b24/7\\b", "24 7").replaceAll(START + "(\\d+)[x×](\\d+)" + END, "$1 by $2").replaceAll(START + "(\\d+)[x×](?=[\\s.,]|$)", "$1 times");
        all = all.replaceAll("(?<=\\d) ?[×*] ?(?=-?\\d)", " times ").replaceAll("(?<=\\d) ?÷ ?(?=-?\\d)", " divided by ").replaceAll("(?<=\\w) \\+ (?=\\w)|(?<=\\d)\\+(?=\\d)", " plus ").replaceAll("(?<=\\d) - (?=\\d)", " minus ")
            .replaceAll(" ?= ?", " equals ").replaceAll("(?<=\\s)-(?=\\.?\\d)", "minus ").replaceAll("(?<=\\d)\\+", " plus").replaceAll("(?<=\\d)-(?=\\d)", " to ").replaceAll(" ?[≈~](?=\\d)", " about ").replaceAll("±(?=\\d)", "plus or minus ").replaceAll("√(?=\\d)", "the square root of ")
            .replaceAll("(?<=\\d)²", " squared").replaceAll("(?<=\\d)³", " cubed").replaceAll(" ?& ?", " and ").replaceAll("(?<=[a-z])/(?=[a-z])", " or ").replace("@", " at ").replaceAll(" ?(→|->|=>) ?", " to ");
        all = names(all);
        return all.replaceAll("[*_|~^<>\\[\\]{}\\\\]+", " ").replaceAll("\\s+", " ").replaceAll(" (?=[.,!?;:])", "").trim();
    }

    /** Without anything that can't be heard: colors, small pictures, and the ends of lines. */
    private static String clean(String text) {
        String all = text.replaceAll("§.", "").replaceAll("\\b([A-G])[#♯](?!\\w)", "$1 sharp").replaceAll("\\b([A-G])♭", "$1 flat").replace("½", " 1/2").replace("¼", " 1/4").replace("¾", " 3/4").replace("²", "²").replaceAll("[‘’ʼ`´]", "'").replaceAll("[“”„«»]", "\"").replaceAll("[   ]", " ").replace('−', '-');
        all = all.replaceAll("(?<=\\d) ?[–—] ?(?=\\d)", " to ").replaceAll("\\s*[–—]\\s*|\\s+-{1,2}\\s+(?=[A-Za-z])", ", ").replaceAll("(?m)^\\s*[-•·*▪]\\s+", "").replaceAll("\\s*[•·]\\s*", ", ");
        // The end of a line is the end of what somebody says.
        all = all.replaceAll("(?<=[^\\s.!?:,;])[ \\t]*\\R+", ". ").replaceAll("\\R", " ");
        StringBuilder out = new StringBuilder();
        all.codePoints().forEach(one -> {
            int kind = Character.getType(one);
            if (kind == Character.FORMAT || kind == Character.CONTROL || kind == Character.SURROGATE || kind == Character.PRIVATE_USE || kind == Character.UNASSIGNED || kind == Character.OTHER_SYMBOL && one != '°' && one != '©'
                || one >= 0xFE00 && one <= 0xFE0F || kind == Character.MODIFIER_SYMBOL && one > 0x1F000) out.append(' ');
            else out.appendCodePoint(one);
        });
        return out.toString().replaceAll("[©®™]", " ").replaceAll("[ \\t]+", " ").trim();
    }

    private static String month(String start) {
        for (String one : MONTHS.split("\\|")) if (one.startsWith(start.substring(0, 3))) return one;
        return start;
    }

    private static int roman(String number) {
        int all = 0, before = 0;
        for (int i = number.length() - 1; i >= 0; i--) {
            int now = switch (number.charAt(i)) {
                case 'I' -> 1;
                case 'V' -> 5;
                default -> 10;
            };
            all += now < before ? -now : now;
            before = Math.max(before, now);
        }
        return all;
    }

    private static String money(String sign, String much, String size) {
        String[] name = switch (sign) {
            case "€" -> new String[]{"euro", "euros"};
            case "£" -> new String[]{"pound", "pounds"};
            case "¥" -> new String[]{"yen", "yen"};
            default -> new String[]{"dollar", "dollars"};
        };
        if (size != null) return much + " " + size + " " + name[1];
        int point = much.indexOf('.');
        if (point < 0 || much.length() - point != 3 || sign.equals("¥")) return much + " " + name[Numerals.one(much) ? 0 : 1];
        String whole = much.substring(0, point), rest = much.substring(point + 1);
        int cents = Integer.parseInt(rest);
        String small = cents + (sign.equals("£") ? cents == 1 ? " penny" : " pence" : cents == 1 ? " cent" : " cents");
        if (whole.isEmpty() || whole.equals("0")) return small;
        return whole + " " + name[Numerals.one(whole) ? 0 : 1] + (cents == 0 ? "" : " and " + small);
    }

    /** What players call themselves, and other words that are written together. */
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]*(?:_|[a-z][A-Z0-9]|[A-Z]{2}[a-z]|[0-9][A-Za-z]|[A-Za-z][0-9])[A-Za-z0-9_]*");

    private static String names(String text) {
        return each(text, NAME, at -> at.group().matches("\\d+(?:st|nd|rd|th|s)|[A-Z]{2,}s") || Pronounced.knows(at.group()) ? at.group() : name(at.group()));
    }

    /** "xX_Kai_Xx" is Kai, "OddSense_" is Odd Sense, and "Mr_C0pey" isn't a number. */
    static String name(String name) {
        String all = name.replaceAll("^_+|_+$", "");
        Matcher crossed = Pattern.compile("^[xX]{1,3}_?(?=.*[A-Za-z]{2})(.{2,}?)_?[xX]{1,3}$").matcher(all);
        if (crossed.matches() && (name.contains("_") || all.matches("^[xX]{2}.*[xX]{2}$"))) all = crossed.group(1);
        all = all.replaceAll("^x(?=[A-Z][a-z])|(?<=[a-z])X$", "");
        // Numbers that stand for letters.
        if (all.replaceAll("[^A-Za-z]", "").length() >= 3) all = each(all, "(?<=[a-z]|^[A-Za-z])[013457]+(?=[a-z])", at -> letters(at.group()));
        all = all.replace('_', ' ').replaceAll("(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z]{2})|(?<=[A-Za-z])(?=\\d)|(?<=\\d)(?=[A-Za-z])", " ").replaceAll("\\s+", " ").trim();
        // Behind a name, 123 is "one twenty-three" and 2010 is "twenty ten".
        all = each(all, "(?<= )\\d{3,}$", at -> {
            String digits = at.group();
            if (digits.length() > 4 || digits.matches("0.*|.*0.$")) return String.join(" ", digits.split(""));
            return digits.length() == 3 ? digits.charAt(0) + " " + digits.substring(1) : digits.substring(0, 2) + " " + digits.substring(2);
        });
        return all.isEmpty() ? " " : all;
    }

    private static String letters(String digits) {
        StringBuilder all = new StringBuilder();
        for (char one : digits.toCharArray()) all.append("oi?eas?t".charAt(one - '0'));
        return all.toString();
    }

    // ---------------------------------------------------------------- for a voice that knows nothing but words

    /** Only words and what's between them. */
    static String words(String text) {
        String all = plain(text);
        // The time.
        all = each(all, START + "(\\d{1,2}):(\\d\\d)(?::(\\d\\d))?( ?[AP]M)?" + END, at -> {
            int hour = Integer.parseInt(at.group(1)), minute = Integer.parseInt(at.group(2));
            String half = at.group(4) == null ? "" : " " + at.group(4).trim();
            if (at.group(3) != null) return Numerals.words(hour) + (hour == 1 ? " hour " : " hours ") + Numerals.words(minute) + (minute == 1 ? " minute " : " minutes ") + "and " + Numerals.any(at.group(3).replaceFirst("^0", "")) + " seconds";
            if (hour == 0 && minute == 0) return "midnight";
            return Numerals.time(hour, minute) + (minute > 0 || !half.isEmpty() ? half : hour > 12 ? " hundred" : " o'clock");
        });
        // Days and years.
        all = each(all, "\\b(" + MONTHS + ") (\\d{1,2})(?:st|nd|rd|th)?" + END + "(?!:|,\\d)", at -> at.group(1) + " " + Numerals.ordinal(Integer.parseInt(at.group(2))));
        all = each(all, START + "(\\d{1,2}) (" + MONTHS + ")\\b", at -> "the " + Numerals.ordinal(Integer.parseInt(at.group(1))) + " of " + at.group(2));
        all = each(all, "\\b(\\d*)(\\d)0'?s\\b", at -> decade(at.group(1), at.group(2)));
        all = each(all, "\\b(\\d[\\d,]*)(?:st|nd|rd|th)\\b", at -> Numerals.ordinal(Long.parseLong(at.group(1).replace(",", ""))));
        all = each(all, "(?<=\\b(?:[Mm]inecraft|[Vv]ersion|[Jj]ava|[Ff]abric|[Uu]pdate|[Rr]elease) )(\\d+(?:\\.\\d+)+)" + END + "|" + START + "(\\d+(?:\\.\\d+){2,})" + END, at -> version(at.group()));
        all = each(all, "(?<=\\b(?:[Ii]n|[Ss]ince|[Ff]rom|[Uu]ntil|[Bb]y|[Oo]f|[Yy]ear|[Tt]o|[Aa]nd|[Aa]round|[Ee]arly|[Ll]ate|" + MONTHS + "|th|st|nd|rd|copyright|[(]|,) ?)(1[1-9]\\d\\d|20\\d\\d)(?![\\w:%]|[.,]\\d| [a-z]+s\\b)",
            at -> Numerals.year(Integer.parseInt(at.group())));
        all = each(all, START + "(\\d+)/(\\d+)" + END + "(?!/)", at -> Numerals.part(small(at.group(1)), small(at.group(2))));
        // Whatever's left.
        all = each(all, "-?" + NUMBER, at -> {
            String number = at.group().startsWith("-") ? at.group().substring(1) : at.group();
            // Nobody can follow a long one without commas as one number.
            boolean code = number.matches("\\d{8,}");
            return " " + (code ? Numerals.digits(number) : Numerals.any(number)) + " ";
        });
        // Letters that people say one by one are left to the one who knows words. What's no letter at all by now is gone.
        return all.replaceAll("[^\\p{L}\\p{M}'.,!?;:()\"\\s-]", " ").replaceAll("\\s+", " ").replaceAll(" (?=[.,!?;:)])", "").replaceAll("(?<=[.,!?;:])(?=[\\p{L}])", " ").trim();
    }

    private static long small(String number) {
        return Long.parseLong(number.length() > MOST_DIGITS ? number.substring(0, MOST_DIGITS) : number);
    }

    private static final int MOST_DIGITS = 15;

    private static String decade(String before, String ten) {
        String last = Numerals.words(ten.charAt(0) == '0' ? 0 : Integer.parseInt(ten) * 10L);
        if (ten.equals("0")) return before.isEmpty() ? "zeros" : before.length() == 2 ? before.endsWith("0") ? Numerals.words(small(before) * 100) + "s" : Numerals.words(small(before)) + " hundreds" : Numerals.words(small(before + "00")) + "s";
        last = ten.equals("1") ? "tens" : last.substring(0, last.length() - 1) + "ies";
        return before.isEmpty() ? last : Numerals.words(small(before)) + " " + last;
    }

    /** "one point twenty-one point eleven" */
    private static String version(String number) {
        StringBuilder all = new StringBuilder();
        for (String part : number.split("\\.")) all.append(all.isEmpty() ? "" : " point ").append(Numerals.any(part));
        return all.toString();
    }

    // ---------------------------------------------------------------- in pieces

    /** What's said in one go, one after the other. Each of them can be prepared while the one before is heard. */
    static List<Piece> pieces(String text) {
        List<Piece> all = new ArrayList<>();
        int said = 0;
        for (String sentence : words(text).split("(?<=[.!?])(?<![.!?] )[\")]*\\s+")) {
            String left = sentence.trim();
            if (left.chars().noneMatch(Character::isLetter)) continue;
            for (int cut; (cut = cut(left, said < SOON ? FIRST : MOST)) > 0; left = left.substring(cut).trim()) {
                all.add(new Piece(left.substring(0, cut).trim(), false));
                said += cut;
            }
            all.add(new Piece(left, true));
            said += left.length();
        }
        return all;
    }

    /** Where it's cut, or -1 for not at all. */
    private static int cut(String text, int first) {
        for (int most : new int[]{first, MOST, LONGEST}) {
            if (text.length() <= most) return -1;
            int cut = breath(text, most);
            if (cut > 0) return cut;
        }
        int space = text.lastIndexOf(' ', LONGEST);
        return space > 0 ? space + 1 : LONGEST;
    }

    /** The last good place to take a breath before there, or -1. */
    private static int breath(String text, int most) {
        int best = -1;
        Matcher found = Pattern.compile("(?<!th|st|nd|rd|first|second|third)[,;:)] |(?= (?:and|but|which|because|while|so|or|where|when|if|with) )").matcher(text);
        // Not so close to one of the ends that a word is left alone.
        while (found.find() && found.start() < most) if (found.start() > 20 && found.start() < text.length() - 12) best = found.end();
        return best;
    }

    /** Without the small signs above and below letters, which the list of words doesn't have. */
    static String bare(String word) {
        return Normalizer.normalize(word, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace("ß", "ss").replace("æ", "ae").replace("œ", "oe").replace("ø", "o").replace("ł", "l").replace("đ", "d").replace("ð", "th").replace("þ", "th");
    }
}
