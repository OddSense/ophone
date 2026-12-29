package com.studiobing.ophone;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SumsTest {
    /** Presses keys. An "n" is the one for above and below zero, a "&lt;" takes the last one away, and a "C" everything. */
    private static Sums press(Sums sums, String keys) {
        for (char key : keys.toCharArray()) {
            switch (key) {
                case 'n' -> sums.turn();
                case '<' -> sums.erase();
                case 'C' -> sums.clear();
                case '%' -> sums.percent();
                case '.' -> sums.point();
                case '=' -> sums.equal();
                case '+' -> sums.sign(Sums.PLUS);
                case '-' -> sums.sign(Sums.MINUS);
                case '*' -> sums.sign(Sums.TIMES);
                case '/' -> sums.sign(Sums.DIVIDE);
                default -> sums.digit(key);
            }
        }
        return sums;
    }

    private static void is(String keys, String shown) {
        assertEquals(shown, press(new Sums(), keys).shown(), keys);
    }

    @Test
    void results() {
        String[][] all = {{"2+3*4=", "14"}, {"12/4-1=", "2"}, {"1/3=", "0.333333333"}, {"1/3=*3=", "1"}, {"2/3=", "0.666666667"}, {"0.1+0.2=", "0.3"}, {"200+10%=", "220"}, {"200-10%=", "180"},
            {"200*10%=", "20"}, {"50%=", "0.5"}, {"100+50+10%=", "165"}, {"5+2%*100=", "7"}, {"5+3=", "8"}, {"5+3==", "11"}, {"5+3===", "14"}, {"2*3==", "18"}, {"5n+3=", "-2"}, {"5-3n=", "8"}, {"9-10=n", "1"},
            {"64*27=", "1,728"}, {"1234567*1000=", "1,234,567,000"}, {"1000000*1000000*1000000=", "1e18"}, {"1/1000000000=", "1e-9"}, {"7+=", "7"}, {"8*=", "8"}, {"10-2-3=", "5"}, {"100/10/2=", "5"}, {"2-3*4+5=", "-5"}, {"9=", "9"}};
        for (String[] one : all) is(one[0], one[1]);
    }

    @Test
    void puttingIn() {
        String[][] all = {{"", "0"}, {"0005", "5"}, {"12345", "12,345"}, {"1234.5678", "1,234.5678"}, {".5", "0.5"}, {"1..5", "1.5"}, {"5+*", "5×"}, {"5+-", "5−"}, {"+", "0+"}, {"5.+", "5+"}, {"n5", "-5"}, {"5n", "-5"}, {"5nn", "5"},
            {"5*n3", "5×-3"}, {"5*3n", "5×-3"}, {"123<", "12"}, {"1<", "0"}, {"5n<", "0"}, {"5+3<", "5+"}, {"5+3<<", "5"}, {"5+3=<", "5+3"}, {"5+3=7", "7"}, {"5+3=*2", "8×2"}, {"5+3=C", "0"}, {"5%3", "5%×3"}, {"%", "0"}, {"5+%", "5+"},
            {"5+3=%", "8%"}, {"5+3=n", "-8"}, {"3-8=n", "5"}, {"3-8=*2", "-5×2"}, {"1234567890123456789", "123,456,789,012,345"}, {"5+3=.5", "0.5"}, {"0n5", "-5"}, {"5%%", "5%%"}};
        for (String[] one : all) is(one[0], one[1]);
        Sums sums = press(new Sums(), "2+3*4=");
        assertEquals("2+3×4", sums.of());
        press(sums, "*2=");
        assertEquals("14×2", sums.of());
        assertEquals("28", sums.shown());
        assertEquals("", press(sums, "5").of());
    }

    @Test
    void earlier() {
        Sums sums = press(new Sums(), "1/3=");
        press(sums, "*6");
        Sums.Past past = sums.equal();
        assertNotNull(past);
        assertEquals("0.333333333×6", Sums.write(past));
        sums.clear();
        assertNull(sums.equal(), "nothing to do");
        sums.take(past);
        assertEquals("2", sums.shown());
        assertEquals("2×2", press(sums, "*2").shown());
        assertEquals("4", press(sums, "=").shown());
    }

    /** Whatever's pressed in whatever order, there's always something to show. */
    @Test
    void anything() {
        Random random = new Random(5);
        String keys = "0123456789.+-*/%n<C=";
        for (int i = 0; i < 4000; i++) {
            Sums sums = new Sums();
            StringBuilder pressed = new StringBuilder();
            for (int j = 0; j < 40; j++) {
                // Everything's only cleared now and then.
                char key = keys.charAt(random.nextInt(random.nextInt(10) == 0 ? keys.length() : keys.length() - 2));
                pressed.append(key);
                try {
                    press(sums, String.valueOf(key));
                    if (random.nextInt(8) == 0) press(sums, "=");
                    assertEquals(false, sums.shown().isEmpty());
                    sums.of();
                } catch (RuntimeException e) {
                    throw new AssertionError(pressed.toString(), e);
                }
            }
        }
    }
}
