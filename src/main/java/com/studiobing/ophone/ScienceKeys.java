package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.concurrent.ThreadLocalRandom;

/** The small keys above the others in the scientific calculator. */
final class ScienceKeys {
    static final float FIRST = 57.5F, DOWN = 8.3F;
    private static final float HIGH = 7.1F, WIDE = 66.8F, EACH = WIDE / 6;
    private static float LEFT;

    static {
        Canvas.fit(() -> LEFT = Canvas.MIDDLE - 33.4F);
    }

    private static final int COLOR = 0xFF222224, LIT = 0xFFD4D4D8;
    private static final String R = String.valueOf(Script.RAISE), L = String.valueOf(Script.LOWER), E = String.valueOf(Script.END);
    /** What's on them, and what each does, see {@link #press}. After the 2nd key some do the opposite. */
    private static final String[][] NAMES = {{"(", ")", "mc", "m+", "m−", "mr"},
        {"2" + R + "nd" + E, "x" + R + "2" + E, "x" + R + "3" + E, "x" + R + "y" + E, "e" + R + "x" + E, "10" + R + "x" + E},
        {R + "1" + E + "/" + L + "x" + E, "√x", R + "3" + E + "√x", R + "y" + E + "√x", "ln", "log" + L + "10" + E},
        {"x!", "sin", "cos", "tan", "e", "EE"}, {"Rand", "sinh", "cosh", "tanh", "π", "Rad"}};
    private static final String[] KEYS = {"()M+-m", "2²³^xX", "¹rqRlg", "!scteE", "?hkupD"}, SECOND = {"()M+-m", "2²³^Y2", "¹rqRLb", "!SCTeE", "?HKUpD"};

    private final Runnable changed;
    private boolean second;
    private @Nullable BigDecimal memory;

    /** @param changed told when angles are in something else now */
    ScienceKeys(Runnable changed) {
        this.changed = changed;
    }

    private String name(int row, int i, Sums sums) {
        if (row == 4 && i == 5) return sums.radians ? "Deg" : "Rad";
        if (!second) return NAMES[row][i];
        if (row == 1 && i == 4) return "y" + R + "x" + E;
        if (row == 1 && i == 5) return "2" + R + "x" + E;
        if (row == 2 && i == 4) return "log" + L + "y" + E;
        if (row == 2 && i == 5) return "log" + L + "2" + E;
        if (row > 2 && i > 0 && i < 4) return NAMES[row][i] + R + "−1" + E;
        return NAMES[row][i];
    }

    private void press(Sums sums, int row, int i) {
        char key = (second ? SECOND : KEYS)[row].charAt(i);
        if (row == 1 && i > 3 || row == 1 && i == 0) {
            if (i == 0) second = !second;
            else if (key == Formula.BASE) sums.between(key);
            else sums.powerOf(key == 'x' ? "e" : key == 'X' ? "10" : "2");
            return;
        }
        switch (key) {
            case '(' -> sums.open();
            case ')' -> sums.close();
            case 'M' -> memory = null;
            case '+', '-' -> {
                BigDecimal value = sums.value();
                if (value != null) memory = (memory == null ? BigDecimal.ZERO : memory).add(key == '+' ? value : value.negate(), Formula.EXACT);
            }
            case 'm' -> sums.put(memory == null ? BigDecimal.ZERO : memory);
            case Formula.SQUARE, Formula.CUBE, Formula.INVERSE, Formula.FACTORIAL -> sums.behind(key);
            case Formula.POWER, Formula.ROOT, Formula.LOG -> sums.between(key);
            case Formula.EULER, Formula.PI -> sums.constant(key);
            case 'E' -> sums.tens();
            case '?' -> sums.put(new BigDecimal(ThreadLocalRandom.current().nextDouble()).round(new MathContext(9)));
            case 'D' -> {
                sums.radians = !sums.radians;
                changed.run();
            }
            default -> sums.function(key);
        }
    }

    void draw(Canvas c, Sums sums) {
        for (int row = 0; row < KEYS.length; row++) for (int i = 0; i < 6; i++) {
            int line = row, one = i;
            float x = LEFT + (i + 0.5F) * EACH, y = FIRST + row * DOWN, wide = EACH - 1.2F;
            boolean lit = c.lit(c.spot(x - EACH / 2, y - DOWN / 2, EACH, DOWN, () -> press(sums, line, one)));
            // Those that are on stay light.
            boolean on = row == 1 && i == 0 && second;
            c.box(x - wide / 2, y - HIGH / 2, wide, HIGH, HIGH / 2, on ? LIT : lit ? Canvas.mix(COLOR, Canvas.WHITE, 0.2F) : COLOR);
            c.rim(x - wide / 2, y - HIGH / 2, wide, HIGH, HIGH / 2, 0.35F);
            // What's remembered can be seen on the key that brings it back.
            if (row == 0 && i == 5 && memory != null) ring(c, x, y, wide);
            String name = name(row, i, sums);
            float size = Math.min(0.42F, (wide - 1.6F) / Script.width(c, name));
            // Those three belong together.
            if (row > 2 && i > 0 && i < 4) for (int other = 1; other < 4; other++) size = Math.min(size, (wide - 1.6F) / Script.width(c, name(row, other, sums)));
            Script.centered(c, name, x, y - 3.5F * size, size, on ? Canvas.BLACK : Canvas.WHITE);
        }
        if (sums.radians) c.text("Rad", LEFT + 1, FIRST - 7.4F, 0.34F, 0xFF8E8E93);
    }

    private static void ring(Canvas c, float x, float y, float wide) {
        c.box(x - wide / 2, y - HIGH / 2, wide, HIGH, HIGH / 2, LIT);
        c.box(x - wide / 2 + 0.45F, y - HIGH / 2 + 0.45F, wide - 0.9F, HIGH - 0.9F, HIGH / 2 - 0.45F, COLOR);
    }
}
