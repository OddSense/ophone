package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The keys of the scientific calculator. */
class ScienceTest {
    /** Each word is a key. */
    static void press(Sums sums, String keys) {
        for (String key : keys.strip().split(" +")) {
            switch (key) {
                case "+" -> sums.sign(Sums.PLUS);
                case "-" -> sums.sign(Sums.MINUS);
                case "*" -> sums.sign(Sums.TIMES);
                case "/" -> sums.sign(Sums.DIVIDE);
                case "=" -> sums.equal();
                case "n" -> sums.turn();
                case "<" -> sums.erase();
                case "%" -> sums.percent();
                case "(" -> sums.open();
                case ")" -> sums.close();
                case "sq" -> sums.behind(Formula.SQUARE);
                case "cu" -> sums.behind(Formula.CUBE);
                case "inv" -> sums.behind(Formula.INVERSE);
                case "!" -> sums.behind(Formula.FACTORIAL);
                case "^" -> sums.between(Formula.POWER);
                case "root" -> sums.between(Formula.ROOT);
                case "yx" -> sums.between(Formula.BASE);
                case "logy" -> sums.between(Formula.LOG);
                case "ex" -> sums.powerOf("e");
                case "10x" -> sums.powerOf("10");
                case "2x" -> sums.powerOf("2");
                case "sin" -> sums.function(Formula.SIN);
                case "cos" -> sums.function(Formula.COS);
                case "tan" -> sums.function(Formula.TAN);
                case "asin" -> sums.function(Formula.ASIN);
                case "atan" -> sums.function(Formula.ATAN);
                case "cosh" -> sums.function(Formula.COSH);
                case "acosh" -> sums.function(Formula.ACOSH);
                case "ln" -> sums.function(Formula.LN);
                case "log" -> sums.function(Formula.LOG_10);
                case "log2" -> sums.function(Formula.LOG_2);
                case "sqrt" -> sums.function(Formula.SQUARE_ROOT);
                case "cbrt" -> sums.function(Formula.CUBE_ROOT);
                case "pi" -> sums.constant(Formula.PI);
                case "e" -> sums.constant(Formula.EULER);
                case "EE" -> sums.tens();
                case "rad" -> sums.radians = true;
                default -> {
                    for (char one : key.toCharArray()) if (one == '.') sums.point();
                    else sums.digit(one);
                }
            }
        }
    }

    /** What's small and high is in [ ], and what's low in { }. */
    private static String seen(String text) {
        StringBuilder all = new StringBuilder();
        String ends = "";
        for (char one : text.toCharArray()) switch (one) {
            case Script.RAISE -> {
                all.append('[');
                ends += "]";
            }
            case Script.LOWER -> {
                all.append('{');
                ends += "}";
            }
            case Script.END -> {
                all.append(ends.charAt(ends.length() - 1));
                ends = ends.substring(0, ends.length() - 1);
            }
            case Script.EMPTY -> all.append('_');
            default -> all.append(one);
        }
        return all.toString();
    }

    private static void is(String keys, String shown) {
        Sums sums = new Sums();
        press(sums, keys);
        assertEquals(shown.equals("Undefined") ? Canvas.say("undefined") : shown, seen(sums.shown()), keys);
    }

    @Test
    void results() {
        String[][] all = {{"30 sin =", "0.5"}, {"sin 30 =", "0.5"}, {"60 cos =", "0.5"}, {"45 tan =", "1"}, {"90 tan =", "Undefined"}, {"180 sin =", "0"}, {"rad pi sin =", "0"}, {"rad pi cos =", "-1"}, {"rad pi / 6 = sin =", "0.5"},
            {"45 sin =", "0.707106781"}, {"1 n cos =", "0.999847695"}, {"0.5 asin =", "30"}, {"2 asin =", "Undefined"}, {"1 atan =", "45"}, {"rad 1 atan * 4 =", "3.141592654"},
            {"5 sq =", "25"}, {"2 cu =", "8"}, {"4 inv =", "0.25"}, {"0 inv =", "Undefined"}, {"5 n sq =", "25"}, {"2 + 3 sq =", "11"}, {"2 ^ 10 =", "1,024"}, {"2 ^ 3 n =", "0.125"}, {"2 ^ 0.5 =", "1.414213562"}, {"2 * 3 ^ 2 =", "18"},
            {"2 ^ 3 ^ 2 =", "64"}, {"0 ^ 0 =", "Undefined"}, {"8 n ^ 0.5 =", "Undefined"}, {"9 sqrt =", "3"}, {"2 sqrt sq =", "2"}, {"1 n sqrt =", "Undefined"}, {"27 cbrt =", "3"}, {"27 n cbrt =", "-3"}, {"81 root 4 =", "3"}, {"2 yx 10 =", "100"}, {"8 logy 2 =", "3"},
            {"1 ex =", "2.718281828"}, {"ex 0 =", "1"}, {"3 10x =", "1,000"}, {"10 2x =", "1,024"}, {"100 log =", "2"}, {"1024 log2 =", "10"}, {"e ln =", "1"}, {"10 ln =", "2.302585093"}, {"0 ln =", "Undefined"},
            {"5 ! =", "120"}, {"0 ! =", "1"}, {"0.5 ! =", "0.886226925"}, {"20 ! =", "2.432902e18"}, {"1000 ! =", "4.023873e2567"}, {"5 n ! =", "Undefined"},
            {"2 pi =", "6.283185307"}, {"2 ( 3 + 4 ) =", "14"}, {"( 1 + 2 ) * 3 =", "9"}, {"( 1 + 2 * 3 =", "7"}, {"( ( 1 + 2 ) * ( 3 + 4 =", "21"}, {"2 EE 3 =", "2,000"}, {"2 EE 3 n =", "0.002"}, {"1.5 EE 3 + 1 =", "1,501"}, {"6 / 2 ( 1 + 2 ) =", "9"},
            {"2 cosh =", "3.762195691"}, {"2 cosh acosh =", "2"}, {"100 + 10 % =", "110"}, {"( 100 + 10 % ) * 2 =", "220"}, {"9 EE 999 sq =", "8.1e1999"}, {"10 ^ 9998 =", "1e9998"}, {"10 ^ 99999 =", "Undefined"}, {"1.000001 ^ 1000000 =", "2.718280469"},
            {"5 sq = =", "25"}, {"5 + ( 1 + 1 ) = =", "9"}, {"0.1 + 0.2 - 0.3 =", "0"}, {"2 ^ 3 ! =", "40,320"}, {"5 % sq =", "0.0025"}, {"1 / 3 = inv =", "3"}, {"10 n log =", "Undefined"}};
        for (String[] one : all) is(one[0], one[1]);
    }

    @Test
    void puttingIn() {
        String[][] all = {{"30 sin", "sin(30)"}, {"sin", "sin("}, {"sin 30 + 5 )", "sin(30+5)"}, {"5 + 30 cos", "5+cos(30)"}, {"5 sq", "5[2]"}, {"5 n sq", "(-5)[2]"}, {"4 inv", "4[-1]"}, {"2 ^", "2[_]"}, {"2 ^ 10", "2[10]"}, {"2 ^ 3 n", "2[-3]"},
            {"8 root", "[_]√(8)"}, {"8 root 3", "[3]√(8)"}, {"8 logy 2", "log{2}(8)"}, {"8 logy", "log{_}(8)"}, {"2 yx", "_[2]"}, {"2 yx 3", "3[2]"}, {"5 ex", "e[5]"}, {"ex", "e[_]"}, {"( 1 + 2 ) ex", "e[1+2]"}, {"2 10x", "10[2]"},
            {"27 cbrt", "[3]√(27)"}, {"5 asin", "sin[-1](5)"}, {"5 log", "log{10}(5)"}, {"2 pi", "2π"}, {"2 pi sin", "sin(2π)"}, {"2 pi sq", "2π[2]"}, {"pi 2", "π×2"}, {"5 ( 3", "5(3"}, {"( 5 ) 3", "(5)×3"}, {"( - 5", "(-5"}, {"( +", "("}, {"sin <", "0"}, {"2 * sin <", "2×"},
            {"5 sq <", "5"}, {"2 EE", "2E"}, {"2 EE 12345", "2E1234"}, {"2 EE n 12345", "2E-1234"}, {"1234 EE 5 n", "1,234E-5"}, {"2 EE + 1", "2+1"}, {"2 ^ 3 sq", "(2[3])[2]"}, {"2 ^ 3 n sq", "(2[-3])[2]"}, {"2 ^ + 5", "2[5]"}, {"2 ^ - 5", "2[-5]"}, {")", "0"}, {"5 )", "5"}, {"( )", "("},
            {"3 - 8 = sq", "(-5)[2]"}, {"3 - 8 = sin", "sin(-5)"}, {"5 = pi", "π"}, {"5 = (", "("}, {"9 sqrt sqrt", "√(√(9))"}, {"( 1 + 2 ) sqrt", "√(1+2)"}, {"5 ! !", "5!!"}, {"5 + sin 30 n", "5+sin(-30"}};
        for (String[] one : all) is(one[0], one[1]);
        Sums sums = new Sums();
        press(sums, "5 +");
        sums.put(new BigDecimal("0.123456789012345678"));
        assertEquals("5+0.123456789012346", sums.shown());
        sums.put(new BigDecimal("1E+30"));
        assertEquals("5+1E30", sums.shown());
        press(sums, "=");
        assertEquals("1e30", sums.shown());
        assertEquals("5+1E30", sums.of());
        sums.clear();
        press(sums, "( 1 + 2");
        assertEquals(0, sums.value().compareTo(new BigDecimal(3)));
        press(sums, "=");
        assertEquals("(1+2)", sums.of());
    }

    /** What this test has used of the processor, as other things run next to it. */
    private static long now() {
        return java.lang.management.ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
    }

    /** Whatever's pressed in whatever order, there's always something to show, and it never takes long. */
    @Test
    void anything() {
        // Everything that's only slow the first time.
        press(new Sums(), "30 sin / 0 =");
        Canvas.say("undefined");
        Random random = new Random(7);
        String[] all = "+ - * / = n < % ( ) sq cu inv ! ^ root yx logy ex 10x 2x sin cos tan asin atan cosh acosh ln log log2 sqrt cbrt pi e EE 1 2 3 7 0 . 5 9 0 .".split(" ");
        long longest = 0;
        for (int i = 0; i < 6000; i++) {
            Sums sums = new Sums();
            sums.radians = random.nextBoolean();
            StringBuilder pressed = new StringBuilder();
            for (int j = 0; j < 30; j++) {
                String key = all[random.nextInt(all.length)];
                if (key.equals("=") && random.nextInt(3) > 0) key = "4";
                pressed.append(key).append(' ');
                long from = now();
                try {
                    press(sums, key);
                    assertFalse(sums.shown().isEmpty());
                    sums.of();
                    if (j % 9 == 0) sums.value();
                } catch (RuntimeException | AssertionError e) {
                    throw new AssertionError(pressed.toString(), e);
                }
                longest = Math.max(longest, now() - from);
            }
        }
        assertTrue(longest < 30_000_000, "takes long: " + longest);
    }
}
