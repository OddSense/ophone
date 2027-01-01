package com.studiobing.ophone;

import java.math.BigDecimal;

/** Numbers the way somebody says them. */
final class Numerals {
    private static final String[] SMALL = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
        "eighteen", "nineteen"}, TENS = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"}, LARGE = {"", " thousand", " million", " billion", " trillion", " quadrillion"};
    /** More digits than this are a phone number or something like it, and nobody could follow that as one number. */
    private static final int MOST = 18;

    private Numerals() {
    }

    /** "one thousand two hundred thirty-four" */
    static String words(long number) {
        if (number < 0) return "minus " + words(-number);
        if (number < 1000) return below(number);
        StringBuilder all = new StringBuilder();
        for (int i = LARGE.length - 1; i >= 0; i--) {
            long size = pow(i), part = number / size;
            number %= size;
            if (part == 0) continue;
            if (!all.isEmpty()) all.append(' ');
            all.append(i == LARGE.length - 1 ? words(part) : below(part)).append(LARGE[i]);
        }
        return all.toString();
    }

    private static long pow(int thousands) {
        long all = 1;
        for (int i = 0; i < thousands; i++) all *= 1000;
        return all;
    }

    private static String below(long number) {
        if (number >= 100) return SMALL[(int) number / 100] + " hundred" + (number % 100 == 0 ? "" : " " + below(number % 100));
        if (number < 20) return SMALL[(int) number];
        return TENS[(int) number / 10] + (number % 10 == 0 ? "" : "-" + SMALL[(int) number % 10]);
    }

    /** One after the other: "four one eight" */
    static String digits(String digits) {
        StringBuilder all = new StringBuilder();
        for (char one : digits.toCharArray()) if (one >= '0' && one <= '9') all.append(all.isEmpty() ? "" : " ").append(SMALL[one - '0']);
        return all.toString();
    }

    /** Anything with digits, commas between them and one point: "minus one point five". */
    static String any(String number) {
        String plain = number.replace(",", "");
        if (plain.startsWith("-")) return "minus " + any(plain.substring(1));
        int point = plain.indexOf('.');
        String whole = point < 0 ? plain : plain.substring(0, point), rest = point < 0 ? "" : plain.substring(point + 1);
        // One that starts with zeros is a code.
        String said = whole.length() > MOST || whole.length() > 1 && whole.startsWith("0") ? digits(whole) : words(whole.isEmpty() ? 0 : Long.parseLong(whole));
        return rest.isEmpty() ? said : said + " point " + digits(rest);
    }

    /** "nineteen sixty-nine", "two thousand nine", "twenty twenty-six" */
    static String year(int year) {
        int first = year / 100, last = year % 100;
        if (last == 0) return year % 1000 == 0 ? words(year) : below(first) + " hundred";
        if (year >= 2000 && year < 2010) return words(year);
        return below(first) + " " + (last < 10 ? "oh " : "") + below(last);
    }

    /** "twenty-first" */
    static String ordinal(long number) {
        String all = words(number);
        int cut = Math.max(all.lastIndexOf(' '), all.lastIndexOf('-')) + 1;
        String last = all.substring(cut);
        return all.substring(0, cut) + switch (last) {
            case "one" -> "first";
            case "two" -> "second";
            case "three" -> "third";
            case "five" -> "fifth";
            case "eight" -> "eighth";
            case "nine" -> "ninth";
            case "twelve" -> "twelfth";
            default -> last.endsWith("y") ? last.substring(0, last.length() - 1) + "ieth" : last + "th";
        };
    }

    /** "seven thirty-two", "seven oh five", and a whole hour is only that. */
    static String time(int hour, int minute) {
        return below(hour) + (minute == 0 ? "" : minute < 10 ? " oh " + below(minute) : " " + below(minute));
    }

    /** "one half", "three quarters", or "seven out of ten" */
    static String part(long a, long b) {
        if (a > 0 && a < b) {
            if (b == 2) return "one half";
            if (b == 3 || b == 4) return words(a) + (b == 3 ? " third" : " quarter") + (a == 1 ? "" : "s");
        }
        return words(a) + " out of " + words(b);
    }

    static boolean one(String number) {
        try {
            return new BigDecimal(number.replace(",", "")).abs().compareTo(BigDecimal.ONE) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
