package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.function.Predicate;

/** Asks for a passcode of four digits on top of a page: four dots, and round keys like the ones of the lock screen. The computer's own keys work too. */
final class Keypad {
    private static final int LONG = 4, SHAKE = 420, TRIES = 5;
    private static final float RADIUS = 8.7F, ACROSS = 21.6F, DOWN = 19.6F, LAST = Canvas.END - 12, DOTS = LAST - 3 * DOWN - 22;
    private static final String[] LETTERS = {"", "", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ"};
    private final Pull pull = new Pull();
    private final StringBuilder digits = new StringBuilder();
    private String title = "", hint = "";
    private @Nullable Predicate<String> then;
    /** For somebody who doesn't know it anymore, after a few tries. */
    private @Nullable Runnable forgot;
    private int wrong;
    private long shook = -SHAKE;

    /** @param then gets the digits, and says whether that's right */
    void open(String title, String hint, @Nullable Runnable forgot, Predicate<String> then) {
        this.title = title;
        this.hint = hint;
        this.forgot = forgot;
        this.then = then;
        digits.setLength(0);
        wrong = 0;
    }

    /** What it says below the dots instead. */
    void hint(String hint) {
        this.hint = hint;
    }

    boolean close() {
        boolean was = then != null;
        then = null;
        return was;
    }

    /** Right away. */
    void gone() {
        then = null;
        pull.to(0);
    }

    boolean isOpen() {
        return then != null;
    }

    void type(String text) {
        for (char letter : text.toCharArray()) if (letter >= '0' && letter <= '9') add(letter);
    }

    boolean key(KeyInput input) {
        if (then == null) return false;
        if (input.key() == GLFW.GLFW_KEY_BACKSPACE) erase();
        return true;
    }

    private void erase() {
        if (!digits.isEmpty()) digits.setLength(digits.length() - 1);
    }

    private void add(char digit) {
        if (then == null || digits.length() >= LONG) return;
        digits.append(digit);
        if (digits.length() < LONG) return;
        Predicate<String> asked = then;
        String all = digits.toString();
        digits.setLength(0);
        then = null;
        // Whoever gets it can ask for one more, like the same one again.
        if (asked.test(all)) return;
        then = asked;
        wrong++;
        shook = Util.getMeasuringTimeMs();
    }

    void draw(Canvas c, float seconds) {
        pull.go(then != null, seconds * 13);
        if (pull.part == 0) return;
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> {
        });
        c.lower((1 - pull.part) * Canvas.HEIGHT, () -> all(c));
        if (then == null) c.cover();
    }

    private void all(Canvas c) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.GROUND);
        c.boldCentered(c.boldFit(title, 0.5F, Canvas.WIDTH - 8), Canvas.MIDDLE, DOTS - 13, 0.5F, Canvas.INK);
        float since = (Util.getMeasuringTimeMs() - shook) / (float) SHAKE, aside = since < 1 ? (float) Math.sin(since * Math.PI * 6) * 3.4F * (1 - since) : 0;
        for (int i = 0; i < LONG; i++) {
            float x = Canvas.MIDDLE + (i - (LONG - 1) / 2F) * 6.6F + aside;
            c.disc(x, DOTS, 1.55F, Canvas.INK);
            if (i >= digits.length()) c.disc(x, DOTS, 1.2F, Canvas.GROUND);
        }
        if (!hint.isEmpty()) c.centered(c.fit(hint, 0.36F, Canvas.WIDTH - 6), Canvas.MIDDLE, DOTS + 5.4F, 0.36F, Canvas.SOFT);
        for (int digit = 0; digit <= 9; digit++) key(c, digit);
        float side = ACROSS, y = LAST - 3.5F * 0.44F;
        c.link(Canvas.say("cancel"), Canvas.MIDDLE - side - c.width(Canvas.say("cancel")) * 0.22F, y, 0.44F, Canvas.INK, this::close);
        if (!digits.isEmpty()) c.link(Canvas.say("delete"), Canvas.MIDDLE + side - c.width(Canvas.say("delete")) * 0.22F, y, 0.44F, Canvas.INK, this::erase);
        else if (forgot != null && wrong >= TRIES) {
            String text = Canvas.say("screentime.forgot");
            float size = Math.min(0.4F, (Canvas.WIDTH - 8) / c.width(text));
            c.link(text, Canvas.MIDDLE - c.width(text) * size / 2, DOTS + 11.4F, size, Canvas.BLUE, forgot);
        }
    }

    private void key(Canvas c, int digit) {
        float x = Canvas.MIDDLE + (digit == 0 ? 0 : (digit - 1) % 3 - 1) * ACROSS, y = LAST - (digit == 0 ? 0 : 3 - (digit - 1) / 3) * DOWN;
        boolean lit = c.lit(c.spot(x - RADIUS, y - RADIUS, 2 * RADIUS, 2 * RADIUS, () -> add((char) ('0' + digit))));
        c.disc(x, y, RADIUS, lit ? Canvas.GRAY : Canvas.isDark() ? Canvas.FILL : Canvas.WHITE);
        c.rim(x - RADIUS, y - RADIUS, 2 * RADIUS, 2 * RADIUS, RADIUS, 0.35F);
        boolean letters = !LETTERS[digit].isEmpty();
        c.centered(String.valueOf(digit), x, y - (letters ? 4.7F : 3.4F), 0.94F, Canvas.INK);
        if (letters) c.boldCentered(LETTERS[digit], x, y + 3.1F, 0.23F, Canvas.INK);
    }
}
