package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * What has been put into the calculator, understood: what it comes to, and how it's written. It's kept as a line of single signs, where a letter stands
 * for a function or a constant, and any line can be read, also one that isn't complete yet.
 */
final class Formula {
    /** In front of a number below zero, in place of the last result, and between a number and its power of ten. */
    static final char NEGATIVE = '-', LAST = '#', TENS = 'E';
    static final char PI = 'p', EULER = 'e';
    /** Behind a number: times itself, times itself twice, and one divided by it. */
    static final char SQUARE = '²', CUBE = '³', INVERSE = '¹', FACTORIAL = '!';
    /** Between two: to the power, which root of it, what to the power of it, and which logarithm of it. */
    static final char POWER = '^', ROOT = 'R', BASE = 'Y', LOG = 'L';
    static final char SIN = 's', COS = 'c', TAN = 't', ASIN = 'S', ACOS = 'C', ATAN = 'T', SINH = 'h', COSH = 'k', TANH = 'u', ASINH = 'H', ACOSH = 'K', ATANH = 'U';
    static final char LN = 'l', LOG_10 = 'g', LOG_2 = 'b', SQUARE_ROOT = 'r', CUBE_ROOT = 'q';
    /** Each is followed by what's in its parentheses. */
    static final String FUNCTIONS = "sctSCThkuHKUlgbrq", BETWEEN = "^RYL", BEHIND = "%²³¹!";

    static final MathContext EXACT = new MathContext(40, RoundingMode.HALF_EVEN);
    private static final BigDecimal E = new BigDecimal("2.718281828459045235360287471352662497757247"), P = new BigDecimal("3.141592653589793238462643383279502884197169");
    private static final BigDecimal TURN = BigDecimal.valueOf(360);

    /** There's no such number, like after dividing by nothing. */
    private static final class Undefined extends ArithmeticException {
        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }
    }

    private sealed interface Part {
    }

    private record Number(String text) implements Part {
    }

    /** The last result, or a constant. */
    private record Known(char sign) implements Part {
    }

    private record Negative(Part of) implements Part {
    }

    private record Behind(Part of, char sign) implements Part {
    }

    private record Between(char sign, Part first, Part second) implements Part {
    }

    /** In parentheses, with what's done to it in front, or 0. */
    private record Group(char function, Chain inside, boolean closed) implements Part {
    }

    /** Still to come. */
    private record Missing() implements Part {
    }

    /** Signs, and what's between them. Two parts without a sign between them are multiplied. */
    private record Chain(List<Object> all) {
    }

    private final String text;
    private int at;
    private final Chain chain;
    private final @Nullable BigDecimal last;
    private final boolean radians;

    Formula(String text, @Nullable BigDecimal last, boolean radians) {
        this.text = text;
        this.last = last;
        this.radians = radians;
        Chain read = chain();
        while (at < text.length()) {
            // One that closes nothing.
            at++;
            read.all.addAll(chain().all);
        }
        chain = read;
    }

    // ---------------------------------------------------------------- reading

    private char next() {
        return at < text.length() ? text.charAt(at) : 0;
    }

    private Chain chain() {
        List<Object> all = new ArrayList<>();
        while (at < text.length() && next() != ')') {
            if (Sums.signs(next())) all.add(text.charAt(at++));
            else all.add(part());
        }
        return new Chain(all);
    }

    private Part part() {
        if (next() == NEGATIVE) {
            at++;
            return new Negative(at < text.length() && next() != ')' && !Sums.signs(next()) ? part() : new Missing());
        }
        Part part = behind(single());
        while (next() != 0 && BETWEEN.indexOf(next()) >= 0) {
            char sign = text.charAt(at++);
            part = behind(new Between(sign, part, power()));
        }
        return part;
    }

    private Part behind(Part part) {
        while (next() != 0 && BEHIND.indexOf(next()) >= 0) part = new Behind(part, text.charAt(at++));
        return part;
    }

    private Part power() {
        if (next() != NEGATIVE) return single();
        at++;
        return new Negative(single());
    }

    private Part single() {
        char next = next();
        if (next >= '0' && next <= '9' || next == '.' || next == TENS) {
            int from = at++;
            while (next() >= '0' && next() <= '9' || next() == '.' || next() == TENS || next() == NEGATIVE && text.charAt(at - 1) == TENS) at++;
            return new Number(text.substring(from, at));
        }
        if (next == LAST || next == PI || next == EULER) {
            at++;
            return new Known(next);
        }
        char function = 0;
        if (next != 0 && FUNCTIONS.indexOf(next) >= 0) {
            at++;
            function = next;
        }
        if (next() != '(') return new Missing();
        at++;
        Chain inside = chain();
        boolean closed = next() == ')';
        if (closed) at++;
        return new Group(function, inside, closed);
    }

    // ---------------------------------------------------------------- what it comes to

    /** Null when there's no such number. */
    @Nullable BigDecimal value() {
        try {
            BigDecimal value = value(chain);
            // Dividing by 3 and then times 3 is the same number again.
            return value.round(new MathContext(34, RoundingMode.HALF_EVEN)).stripTrailingZeros();
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }

    private BigDecimal value(Chain of) {
        List<Object> all = of.all;
        BigDecimal sum = BigDecimal.ZERO;
        char sign = Sums.PLUS;
        boolean first = true;
        for (int i = 0; i < all.size(); ) {
            if (all.get(i) instanceof Character one) {
                sign = one;
                i++;
                continue;
            }
            Part part = (Part) all.get(i++);
            BigDecimal value = value(part);
            boolean alone = i == all.size() || all.get(i) instanceof Character one && (one == Sums.PLUS || one == Sums.MINUS);
            // Of what's there so far.
            if (alone && !first && percent(part)) value = value.multiply(sum, EXACT);
            while (i < all.size()) {
                char times = all.get(i) instanceof Character one ? one : Sums.TIMES;
                if (times == Sums.PLUS || times == Sums.MINUS) break;
                if (all.get(i) instanceof Character) i++;
                if (i == all.size()) break;
                BigDecimal by = value((Part) all.get(i++));
                value = times == Sums.TIMES ? value.multiply(by, EXACT) : divide(value, by);
            }
            sum = small(sign == Sums.MINUS ? sum.subtract(value, EXACT) : sum.add(value, EXACT));
            first = false;
        }
        if (first) throw new Undefined();
        return sum;
    }

    private static boolean percent(Part part) {
        return part instanceof Behind behind && behind.sign == Sums.PERCENT || part instanceof Negative negative && percent(negative.of);
    }

    /** Nothing that big can be shown. */
    private static BigDecimal small(BigDecimal value) {
        if (value.signum() != 0 && Math.abs((long) value.precision() - value.scale()) > 9999) throw new Undefined();
        return value;
    }

    private static BigDecimal divide(BigDecimal value, BigDecimal by) {
        if (by.signum() == 0) throw new Undefined();
        return value.divide(by, EXACT);
    }

    private BigDecimal value(Part part) {
        return switch (part) {
            case Number number -> number(number.text);
            case Known known -> known.sign == PI ? P : known.sign == EULER ? E : last == null ? BigDecimal.ZERO : last;
            case Negative negative -> value(negative.of).negate();
            case Behind behind -> {
                BigDecimal value = value(behind.of);
                yield small(switch (behind.sign) {
                    case Sums.PERCENT -> value.movePointLeft(2);
                    case SQUARE -> value.multiply(value, EXACT);
                    case CUBE -> value.multiply(value, EXACT).multiply(value, EXACT);
                    case INVERSE -> divide(BigDecimal.ONE, value);
                    default -> factorial(value);
                });
            }
            case Between between -> {
                BigDecimal first = value(between.first), second = value(between.second);
                yield small(switch (between.sign) {
                    case POWER -> power(first, second);
                    case BASE -> power(second, first);
                    case ROOT -> root(first, second);
                    default -> divide(ln(first), ln(second)).round(new MathContext(15));
                });
            }
            case Group group -> group.function == 0 ? value(group.inside) : small(function(group.function, value(group.inside)));
            case Missing ignored -> throw new Undefined();
        };
    }

    private static BigDecimal number(String text) {
        int tens = text.indexOf(TENS);
        String number = tens < 0 ? text : text.substring(0, tens), power = tens < 0 ? "" : text.substring(tens + 1);
        BigDecimal value = number.isEmpty() || number.equals(".") ? BigDecimal.ONE : new BigDecimal(number);
        return power.isEmpty() || power.equals("-") ? value : small(value.scaleByPowerOfTen(Integer.parseInt(power)));
    }

    /** What the computer works out is a little off in its last digits. */
    private static BigDecimal of(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) throw new Undefined();
        return new BigDecimal(value).round(new MathContext(15, RoundingMode.HALF_EVEN));
    }

    private static @Nullable Integer whole(BigDecimal value) {
        try {
            return value.signum() == 0 ? 0 : value.stripTrailingZeros().intValueExact();
        } catch (ArithmeticException e) {
            return null;
        }
    }

    private static BigDecimal power(BigDecimal base, BigDecimal power) {
        Integer whole = whole(power);
        if (whole != null && Math.abs((long) whole) < 100_000_000) {
            if (base.signum() == 0) {
                if (whole <= 0) throw new Undefined();
                return BigDecimal.ZERO;
            }
            // Far too large or too small, which would take long to find out.
            if (Math.abs(whole * tens(base)) > 9999) throw new Undefined();
            BigDecimal value = base.pow(Math.abs(whole), new MathContext(50));
            return whole < 0 ? divide(BigDecimal.ONE, value) : value;
        }
        if (base.signum() < 0 || base.signum() == 0 && power.signum() < 0) throw new Undefined();
        return base.signum() == 0 ? BigDecimal.ZERO : tenTo(power.doubleValue() * tens(base));
    }

    /** The logarithm by 10 of how far it's from zero, also for what's too large for the computer's own numbers. */
    private static double tens(BigDecimal value) {
        int digits = value.precision() - value.scale() - 1;
        return digits + Math.log10(value.abs().movePointLeft(digits).doubleValue());
    }

    private static BigDecimal tenTo(double power) {
        if (Math.abs(power) > 9999) throw new Undefined();
        int whole = (int) Math.floor(power);
        return of(Math.pow(10, power - whole)).scaleByPowerOfTen(whole);
    }

    /** The one that this many of make the value when they're multiplied. */
    private static BigDecimal root(BigDecimal value, BigDecimal which) {
        if (which.signum() == 0) throw new Undefined();
        if (value.signum() == 0) return BigDecimal.ZERO;
        Integer whole = whole(which);
        if (whole == null || whole < 0 || whole > 999) return power(value, divide(BigDecimal.ONE, which));
        if (value.signum() < 0) {
            if (whole % 2 == 0) throw new Undefined();
            return root(value.negate(), which).negate();
        }
        if (whole == 1) return value;
        if (whole == 2) return value.sqrt(EXACT);
        // Starts close to it, and each step has twice as many right digits.
        BigDecimal root = tenTo(tens(value) / whole), n = BigDecimal.valueOf(whole);
        for (int i = 0; i < 3; i++) root = root.subtract(root.subtract(value.divide(root.pow(whole - 1, EXACT), EXACT), EXACT).divide(n, EXACT), EXACT);
        return root.round(new MathContext(36));
    }

    private static BigDecimal factorial(BigDecimal value) {
        Integer whole = whole(value);
        if (whole != null) {
            if (whole < 0 || whole > 3300) throw new Undefined();
            BigDecimal all = BigDecimal.ONE;
            for (int i = 2; i <= whole; i++) all = all.multiply(BigDecimal.valueOf(i), EXACT);
            return all;
        }
        double x = value.doubleValue();
        if (Math.abs(x) > 170) throw new Undefined();
        return of(gamma(x + 1));
    }

    /** The factorial between the whole numbers, by Lanczos. */
    private static double gamma(double x) {
        if (x < 0.5) return Math.PI / (Math.sin(Math.PI * x) * gamma(1 - x));
        double[] p = {676.5203681218851, -1259.1392167224028, 771.32342877765313, -176.61502916214059, 12.507343278686905, -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7};
        double sum = 0.99999999999980993, t = x + p.length - 1.5;
        for (int i = 0; i < p.length; i++) sum += p[i] / (x + i);
        return Math.sqrt(2 * Math.PI) * Math.pow(t, x - 0.5) * Math.exp(-t) * sum;
    }

    private static BigDecimal ln(BigDecimal value) {
        if (value.signum() <= 0) throw new Undefined();
        int digits = value.precision() - value.scale() - 1;
        // Close to 1, everything has to be in one step.
        if (digits == 0 || digits == -1) return of(Math.log(value.doubleValue()));
        return of(tens(value) * Math.log(10));
    }

    private BigDecimal function(char which, BigDecimal value) {
        double x = value.doubleValue();
        return switch (which) {
            case SQUARE_ROOT -> root(value, BigDecimal.TWO);
            case CUBE_ROOT -> root(value, BigDecimal.valueOf(3));
            case LN -> value.compareTo(E) == 0 ? BigDecimal.ONE : ln(value);
            case LOG_10 -> {
                if (value.signum() <= 0) throw new Undefined();
                yield of(tens(value));
            }
            case LOG_2 -> divide(ln(value), ln(BigDecimal.TWO)).round(new MathContext(14));
            case SIN, COS, TAN -> turned(which, value);
            case ASIN -> angle(Math.asin(x));
            case ACOS -> angle(Math.acos(x));
            case ATAN -> angle(Math.atan(x));
            case SINH -> of(Math.sinh(x));
            case COSH -> of(Math.cosh(x));
            case TANH -> of(Math.tanh(x));
            case ASINH -> of(Math.signum(x) * Math.log(Math.abs(x) + Math.sqrt(x * x + 1)));
            case ACOSH -> of(Math.log(x + Math.sqrt(x * x - 1)));
            default -> of(0.5 * Math.log((1 + x) / (1 - x)));
        };
    }

    private BigDecimal turned(char which, BigDecimal value) {
        if (!radians) {
            // Those that everybody knows are exact.
            BigDecimal turn = value.remainder(TURN);
            Integer whole = whole(turn);
            if (whole != null) {
                int degrees = Math.floorMod(whole, 360);
                if (which == TAN) {
                    if (degrees % 180 == 90) throw new Undefined();
                    if (degrees % 180 == 45) return BigDecimal.ONE;
                    if (degrees % 180 == 135) return BigDecimal.ONE.negate();
                }
                BigDecimal sine = sine(which == COS ? (degrees + 90) % 360 : degrees);
                if (sine != null && (which != TAN || sine.signum() == 0)) return sine;
            }
            value = turn.multiply(P, EXACT).divide(BigDecimal.valueOf(180), EXACT);
        } else if (value.abs().compareTo(BigDecimal.valueOf(1_000_000_000L)) < 0) value = value.remainder(P.multiply(BigDecimal.TWO));
        double x = value.doubleValue(), result = which == SIN ? Math.sin(x) : which == COS ? Math.cos(x) : Math.tan(x);
        if (Math.abs(result) > 1e14) throw new Undefined();
        return Math.abs(result) < 1e-14 && Math.abs(x) > 1e-10 ? BigDecimal.ZERO : of(result);
    }

    private static @Nullable BigDecimal sine(int degrees) {
        return switch (degrees) {
            case 0, 180 -> BigDecimal.ZERO;
            case 30, 150 -> new BigDecimal("0.5");
            case 90 -> BigDecimal.ONE;
            case 210, 330 -> new BigDecimal("-0.5");
            case 270 -> BigDecimal.ONE.negate();
            default -> null;
        };
    }

    private BigDecimal angle(double angle) {
        return radians ? of(angle) : of(Math.toDegrees(angle)).round(new MathContext(14));
    }

    // ---------------------------------------------------------------- how it's written

    /** With the signs of {@link Script} around what's smaller and higher, or lower. */
    String write() {
        StringBuilder all = new StringBuilder();
        write(all, chain);
        return all.toString();
    }

    private void write(StringBuilder to, Chain chain) {
        for (Object one : chain.all) {
            if (one instanceof Character sign) to.append(sign);
            else write(to, (Part) one);
        }
    }

    private void write(StringBuilder to, Part part) {
        switch (part) {
            case Number number -> {
                int tens = number.text.indexOf(TENS);
                to.append(tens < 0 ? Sums.group(number.text) : Sums.group(number.text.substring(0, tens)) + number.text.substring(tens));
            }
            case Known known -> to.append(known.sign == PI ? "π" : known.sign == EULER ? "e" : last == null ? "0" : Sums.write(last));
            case Negative negative -> {
                String of = write(negative.of);
                // Two in a row are none.
                if (of.startsWith("-")) to.append(of, 1, of.length());
                else to.append('-').append(of);
            }
            case Behind behind -> {
                write(to, behind.of);
                switch (behind.sign) {
                    case SQUARE -> raise(to, "2");
                    case CUBE -> raise(to, "3");
                    case INVERSE -> raise(to, "-1");
                    default -> to.append(behind.sign);
                }
            }
            case Between between -> {
                String first = write(between.first), second = bare(between.second);
                switch (between.sign) {
                    case POWER -> raise(to.append(first), second);
                    case BASE -> raise(to.append(between.second instanceof Group group && group.closed ? "(" + second + ")" : second), bare(between.first));
                    case ROOT -> {
                        raise(to, second);
                        to.append('√').append(held(between.first, first));
                    }
                    default -> to.append("log").append(Script.LOWER).append(second).append(Script.END).append(held(between.first, first));
                }
            }
            case Group group -> {
                name(to, group.function);
                to.append('(');
                write(to, group.inside);
                if (group.closed) to.append(')');
            }
            case Missing ignored -> to.append(Script.EMPTY);
        }
    }

    private String write(Part part) {
        StringBuilder all = new StringBuilder();
        write(all, part);
        return all.toString();
    }

    /** Smaller and higher, nobody needs parentheses to see what belongs together. */
    private String bare(Part part) {
        String text = write(part);
        return part instanceof Group group && group.function == 0 && group.closed ? text.substring(1, text.length() - 1) : text;
    }

    private static String held(Part part, String text) {
        return part instanceof Group group && group.function == 0 ? text : "(" + text + ")";
    }

    private static void raise(StringBuilder to, String text) {
        to.append(Script.RAISE).append(text).append(Script.END);
    }

    private static void name(StringBuilder to, char function) {
        if (function == 0) return;
        switch (function) {
            case SIN, ASIN -> to.append("sin");
            case COS, ACOS -> to.append("cos");
            case TAN, ATAN -> to.append("tan");
            case SINH, ASINH -> to.append("sinh");
            case COSH, ACOSH -> to.append("cosh");
            case TANH, ATANH -> to.append("tanh");
            case LN -> to.append("ln");
            case LOG_10 -> to.append("log").append(Script.LOWER).append("10").append(Script.END);
            case LOG_2 -> to.append("log").append(Script.LOWER).append("2").append(Script.END);
            case CUBE_ROOT -> raise(to, "3");
            default -> {
            }
        }
        if (function == SQUARE_ROOT || function == CUBE_ROOT) to.append('√');
        if ("SCTHKU".indexOf(function) >= 0) raise(to, "-1");
    }
}
