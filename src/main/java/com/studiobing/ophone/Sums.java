package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * What the calculator is working on, key by key. Times and divided by come before plus and minus. A percentage behind a plus or a minus is one of
 * what's in front of it, so 200 + 10% is 220. What it comes to is up to {@link Formula}.
 */
final class Sums {
    static final char PLUS = '+', MINUS = '−', TIMES = '×', DIVIDE = '÷', PERCENT = '%';
    private static final char NEGATIVE = Formula.NEGATIVE, LAST = Formula.LAST, TENS = Formula.TENS;
    private static final int DIGITS = 15, SHOWN = 10, LONGEST = 120;

    /** One that's done. */
    static final class Past {
        String text;
        @Nullable String last;
        /** Null when there is no result. */
        @Nullable String result;
        long time;
    }

    private String text = "";
    private @Nullable BigDecimal last;
    private @Nullable Past done;
    /** Whether angles are in radians, and not in degrees. */
    boolean radians;

    /** Whether the result shows, and not what's being put in. */
    boolean done() {
        return done != null;
    }

    boolean empty() {
        return text.isEmpty();
    }

    // ---------------------------------------------------------------- the keys

    void digit(char digit) {
        fresh();
        String number = number();
        int tens = number.indexOf(TENS);
        if (tens >= 0 ? number.substring(tens).chars().filter(Character::isDigit).count() >= 4 : number.chars().filter(Character::isDigit).count() >= DIGITS) return;
        if (number.equals("0") || number.equals("-0")) text = text.substring(0, text.length() - 1);
        // Behind something that's complete, it's the next number.
        else if (complete()) text += TIMES;
        put(digit);
    }

    void point() {
        fresh();
        if (number().indexOf('.') >= 0 || number().indexOf(TENS) >= 0) return;
        if (complete()) text += TIMES;
        if (text.isEmpty() || !Character.isDigit(end())) put('0');
        put('.');
    }

    /** Another one right behind it takes its place. */
    void sign(char sign) {
        again();
        finish();
        if (text.isEmpty()) text = "0";
        if (signs(end())) text = text.substring(0, text.length() - 1);
        else if (!whole()) {
            // Nothing's there yet that could be added to, but a number below zero can start there.
            if (sign == MINUS && end() != NEGATIVE) put(NEGATIVE);
            return;
        }
        put(sign);
    }

    void percent() {
        behind(PERCENT);
    }

    /** Above or below zero, for the number that's being put in. */
    void turn() {
        again();
        int tens = number().indexOf(TENS), from = tens >= 0 ? text.length() - number().length() + tens + 1 : whole() ? first(false) : text.length();
        // A power that's being put in, and not everything with it.
        int power = text.length() - number().length();
        if (tens < 0 && !number().isEmpty() && power > 0 && Formula.BETWEEN.indexOf(text.charAt(power - 1)) >= 0) from = power;
        String number = text.substring(from);
        text = text.substring(0, from) + (number.isEmpty() ? tens >= 0 ? "-" : "-0" : number.charAt(0) == NEGATIVE ? number.substring(1) : NEGATIVE + number);
    }

    /** Something right behind a number, like a percent sign or a square. */
    void behind(char sign) {
        again();
        finish();
        if (text.isEmpty() && sign != PERCENT) text = "0";
        if (text.isEmpty() || !whole()) return;
        if (sign != PERCENT) hold();
        else if (between(first(true))) hold();
        put(sign);
    }

    /** Between two numbers, of which the second one comes next: a power, a root, or a logarithm. */
    void between(char sign) {
        again();
        finish();
        if (text.isEmpty()) text = "0";
        if (!whole()) return;
        hold();
        put(sign);
    }

    /** Of the number that has just been put in, or of what's next. */
    void function(char function) {
        again();
        finish();
        if (!whole()) {
            put(function);
            put('(');
            return;
        }
        int from = first(false);
        String of = text.substring(from);
        put(from, function + (grouped(of) ? of : "(" + of + ")"));
    }

    /** That number to the power of the one that has just been put in, or of the next one. */
    void powerOf(String base) {
        again();
        finish();
        if (!whole()) {
            for (char one : (base + Formula.POWER).toCharArray()) put(one);
            return;
        }
        int from = first(false);
        String of = text.substring(from);
        put(from, base + Formula.POWER + (grouped(of) ? of : "(" + of + ")"));
    }

    void constant(char constant) {
        fresh();
        finish();
        if (number().equals("0") || number().equals("-0")) text = text.substring(0, text.length() - 1);
        put(constant);
    }

    void open() {
        fresh();
        finish();
        if (number().equals("0")) text = text.substring(0, text.length() - 1);
        put('(');
    }

    void close() {
        if (done != null || opened() == 0) return;
        finish();
        if (whole()) put(')');
    }

    /** How many parentheses are still open. */
    private int opened() {
        return (int) (text.chars().filter(one -> one == '(').count() - text.chars().filter(one -> one == ')').count());
    }

    /** What comes next is a power of ten for the number. */
    void tens() {
        if (done != null) again();
        finish();
        String number = number();
        if (!number.isEmpty() && number.indexOf(TENS) < 0) put(TENS);
    }

    /** What's there is worth, or null when it can't be told. */
    @Nullable BigDecimal value() {
        if (done != null) return done.result == null ? null : new BigDecimal(done.result);
        String whole = trimmed();
        return whole.isEmpty() ? BigDecimal.ZERO : new Formula(whole, last, radians).value();
    }

    /** A number from somewhere else, in place of the one that's being put in. */
    void put(BigDecimal value) {
        fresh();
        value = value.round(new MathContext(DIGITS, RoundingMode.HALF_EVEN)).stripTrailingZeros();
        int whole = value.precision() - value.scale();
        // Only as a power of ten when it would be too long otherwise.
        String number = value.signum() == 0 ? "0" : whole > DIGITS || whole < -7 ? value.toString().replace("E+", "E") : value.toPlainString();
        String before = text.substring(0, text.length() - number().length());
        if (number().isEmpty() && complete()) before += TIMES;
        if (before.length() + number.length() <= LONGEST) text = before + number;
    }

    void erase() {
        // What was put in is still there to change.
        if (done != null) done = null;
        else if (!text.isEmpty()) {
            boolean opens = end() == '(';
            text = text.substring(0, text.length() - 1);
            // The name of a function goes with it.
            if (opens && !text.isEmpty() && Formula.FUNCTIONS.indexOf(end()) >= 0) text = text.substring(0, text.length() - 1);
        }
        if (!text.isEmpty() && end() == NEGATIVE) text = text.substring(0, text.length() - 1);
    }

    void clear() {
        text = "";
        done = null;
        last = null;
    }

    /** @return what's for the history, or null if there was nothing to do */
    @Nullable Past equal() {
        if (done != null) {
            // Once more the same, like + 5 and again + 5.
            int from = text.length(), deep = 0;
            for (; from > 0; from--) {
                char one = text.charAt(from - 1);
                if (one == ')') deep++;
                if (one == '(') deep--;
                if (deep == 0 && signs(one)) break;
            }
            if (done.result == null || from == 0) return null;
            String more = text.substring(from - 1);
            again();
            text += more;
        }
        text = trimmed();
        if (text.isEmpty()) return null;
        // A number on its own is its own result.
        boolean alone = text.chars().allMatch(one -> Character.isDigit(one) || one == '.' || one == NEGATIVE || one == LAST);
        BigDecimal result = new Formula(text, last, radians).value();
        done = new Past();
        done.text = text;
        done.last = last == null ? null : last.toString();
        done.result = result == null ? null : result.toString();
        done.time = System.currentTimeMillis();
        return alone ? null : done;
    }

    /** Goes back to an earlier one. */
    void take(Past past) {
        text = past.text;
        last = past.last == null ? null : new BigDecimal(past.last);
        done = past;
    }

    private void put(char one) {
        if (text.length() < LONGEST) text += one;
    }

    private void put(int from, String more) {
        if (from + more.length() <= LONGEST) text = text.substring(0, from) + more;
    }

    private char end() {
        return text.charAt(text.length() - 1);
    }

    /** What's being put in, with nothing yet behind a sign. */
    private String number() {
        int from = text.length();
        while (from > 0 && (Character.isDigit(text.charAt(from - 1)) || text.charAt(from - 1) == '.' || text.charAt(from - 1) == NEGATIVE || text.charAt(from - 1) == TENS)) from--;
        return text.substring(from);
    }

    /** Whether the last thing is something that no digit can be added to. */
    private boolean complete() {
        return !text.isEmpty() && (")#pe".indexOf(end()) >= 0 || Formula.BEHIND.indexOf(end()) >= 0);
    }

    /** Whether there's a number at the end, or something that stands for one. */
    private boolean whole() {
        return !text.isEmpty() && (complete() || Character.isDigit(end()) || end() == '.');
    }

    /**
     * Where the last number starts, with everything that belongs to it, like what's in its parentheses.
     *
     * @param tight whether it's only the part that a square behind it would be of
     */
    private int first(boolean tight) {
        int at = text.length();
        while (at > 0) {
            while (at > 0 && Formula.BEHIND.indexOf(text.charAt(at - 1)) >= 0) at--;
            int from = at;
            if (at > 0 && text.charAt(at - 1) == ')') {
                int deep = 0;
                do {
                    at--;
                    deep += text.charAt(at) == ')' ? 1 : text.charAt(at) == '(' ? -1 : 0;
                } while (at > 0 && deep > 0);
                if (at > 0 && Formula.FUNCTIONS.indexOf(text.charAt(at - 1)) >= 0) at--;
            } else if (at > 0 && "#pe".indexOf(text.charAt(at - 1)) >= 0) at--;
            else while (at > 0 && (Character.isDigit(text.charAt(at - 1)) || text.charAt(at - 1) == '.' || text.charAt(at - 1) == TENS || text.charAt(at - 1) == NEGATIVE && at > 1 && text.charAt(at - 2) == TENS)) at--;
            if (at == from) break;
            char before = at == 0 ? 0 : text.charAt(at - 1);
            // A power may be below zero.
            int sign = before == NEGATIVE && at > 1 && Formula.BETWEEN.indexOf(text.charAt(at - 2)) >= 0 ? 2 : before != 0 && Formula.BETWEEN.indexOf(before) >= 0 ? 1 : 0;
            if (sign > 0) at -= sign;
            // Without a sign in between it's still the same one, like 2π.
            else if (tight || before == 0 || !Character.isDigit(before) && ")#pe".indexOf(before) < 0 && Formula.BEHIND.indexOf(before) < 0) break;
        }
        return at > 0 && text.charAt(at - 1) == NEGATIVE ? at - 1 : at;
    }

    private boolean between(int from) {
        int deep = 0;
        for (int i = from; i < text.length(); i++) {
            char one = text.charAt(i);
            deep += one == '(' ? 1 : one == ')' ? -1 : 0;
            if (deep == 0 && Formula.BETWEEN.indexOf(one) >= 0) return true;
        }
        return false;
    }

    /** Whether one pair of parentheses is around all of it. */
    private static boolean grouped(String text) {
        if (text.isEmpty() || text.charAt(0) != '(') return false;
        int deep = 0;
        for (int i = 0; i < text.length(); i++) {
            deep += text.charAt(i) == '(' ? 1 : text.charAt(i) == ')' ? -1 : 0;
            if (deep == 0) return i == text.length() - 1;
        }
        return false;
    }

    /** Puts parentheses around the last number if what comes behind it would only be for a part of it. */
    private void hold() {
        int from = first(true);
        boolean below = text.charAt(from) == NEGATIVE || text.charAt(from) == LAST && last != null && last.signum() < 0;
        if (below || between(from)) put(from, "(" + text.substring(from) + ")");
    }

    /** Without what's not complete at its end, and with all parentheses closed. */
    private String trimmed() {
        String whole = text;
        while (!whole.isEmpty()) {
            char end = whole.charAt(whole.length() - 1);
            if (!signs(end) && ".-(E".indexOf(end) < 0 && Formula.BETWEEN.indexOf(end) < 0 && Formula.FUNCTIONS.indexOf(end) < 0) break;
            whole = whole.substring(0, whole.length() - 1);
        }
        int open = 0;
        for (char one : whole.toCharArray()) open += one == '(' ? 1 : one == ')' ? -1 : 0;
        return whole + ")".repeat(Math.max(0, open));
    }

    /** "5." is only 5. */
    private void finish() {
        while (!text.isEmpty() && (end() == '.' || end() == TENS || end() == NEGATIVE && text.length() > 1 && text.charAt(text.length() - 2) == TENS)) text = text.substring(0, text.length() - 1);
    }

    /** A new number after a result has nothing to do with it. */
    private void fresh() {
        if (done != null) clear();
    }

    /** Goes on with the result. */
    private void again() {
        if (done == null) return;
        String result = done.result;
        clear();
        if (result == null) return;
        last = new BigDecimal(result);
        text = String.valueOf(LAST);
    }

    static boolean signs(char one) {
        return one == PLUS || one == MINUS || one == TIMES || one == DIVIDE;
    }

    // ---------------------------------------------------------------- how it's written

    /** What's being put in, or the result. */
    String shown() {
        if (done != null) return done.result == null ? Canvas.say("undefined") : write(new BigDecimal(done.result));
        return text.isEmpty() ? "0" : write(text, last);
    }

    /** What the result is of. */
    String of() {
        return done == null ? "" : write(done);
    }

    static String write(Past past) {
        return write(past.text, past.last == null ? null : new BigDecimal(past.last));
    }

    private static String write(String text, @Nullable BigDecimal last) {
        return new Formula(text, last, false).write();
    }

    /** As many digits as fit, and as a power of ten when that's not enough. */
    static String write(BigDecimal value) {
        if (value.signum() == 0) return "0";
        int before = value.precision() - value.scale();
        if (before > DIGITS || before < -7) {
            BigDecimal short_ = value.round(new MathContext(7, RoundingMode.HALF_UP)).stripTrailingZeros();
            int power = short_.precision() - short_.scale() - 1;
            return short_.movePointLeft(power).stripTrailingZeros().toPlainString() + "e" + power;
        }
        BigDecimal shown = value.setScale(Math.max(0, SHOWN - Math.max(before, 1)), RoundingMode.HALF_UP).stripTrailingZeros();
        return group(shown.toPlainString());
    }

    /** A comma after every three digits. */
    static String group(String number) {
        boolean negative = number.startsWith("-");
        if (negative) number = number.substring(1);
        int point = number.indexOf('.');
        String whole = point < 0 ? number : number.substring(0, point);
        return (negative ? "-" : "") + whole.replaceAll("(?<=\\d)(?=(\\d{3})+$)", ",") + (point < 0 ? "" : number.substring(point));
    }
}
