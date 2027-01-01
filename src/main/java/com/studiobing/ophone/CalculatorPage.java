package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** The calculator, with round keys, with smaller ones for everything scientific, with units, and with a list of what it has done before. */
final class CalculatorPage extends Page {
    private static final int GRAY = 0xFF333336, LIGHT = 0xFF5E5E61, ORANGE = 0xFFFF9500, MOST = 60;
    /** The keys, by the middle of the first one. */
    private static final float SIZE = 15.6F, ACROSS = 17.1F, DOWN = 16, FIRST = Canvas.BOTTOM - 17 - 4 * DOWN;
    private static float LEFT;

    static {
        Canvas.fit(() -> LEFT = Canvas.MIDDLE - 1.5F * ACROSS);
    }

    private static final float LIST = 62;
    /** The same with the small ones above them. */
    private static final float PILL = 15.5F, FLAT = 9.3F, NEXT = 10.35F, UPPER = 101;
    private static final int HOLD = 450;
    private static final String[] KEYS = {"<±%÷", "789×", "456−", "123+", "M0.="};

    private enum Mode { BASIC, SCIENTIFIC, CONVERT }

    /** How it was left. */
    private static final class Kind {
        @Nullable Mode mode = Mode.BASIC;
        boolean radians;
        @Nullable String from, to;
    }

    private final Sums sums = new Sums();
    private final Path kindFile;
    private final Kind kind;
    private final ScienceKeys science = new ScienceKeys(this::keep);
    private final Converter converter;
    private boolean menu;
    private final Bloom bloom = new Bloom();
    /** When the finger came down on the key that takes the last one away, or 0. */
    private long erases;
    private final Path file;
    private final List<Sums.Past> past = new ArrayList<>();
    private boolean looking;
    private final Pull list = new Pull();
    private long drawn;

    CalculatorPage(Phone phone) {
        super(phone, App.CALCULATOR);
        file = phone.settings.folder().resolve("calculator.json");
        kindFile = phone.settings.folder().resolve("calculator-kind.json");
        Kind was = Kept.read(kindFile, Kind.class);
        kind = was == null ? new Kind() : was;
        if (kind.mode == null) kind.mode = Mode.BASIC;
        sums.radians = kind.radians;
        converter = new Converter(kind.from, kind.to, this::keep);
        Sums.Past[] read = Kept.read(file, Sums.Past[].class);
        if (read != null) for (Sums.Past one : read) if (one != null && one.text != null && !one.text.isEmpty()) past.add(one);
    }

    private void keep() {
        kind.radians = sums.radians;
        if (converter != null) {
            kind.from = converter.unit(0);
            kind.to = converter.unit(1);
        }
        Saver.write(kindFile, kind);
    }

    private void mode(Mode mode) {
        kind.mode = mode;
        keep();
    }

    /** What the keys are for. */
    private Sums now() {
        return kind.mode == Mode.CONVERT ? converter.sums : sums;
    }

    @Override
    boolean back() {
        if (converter.back()) return true;
        if (!looking && !menu) return false;
        looking = menu = false;
        return true;
    }

    @Override
    void closed() {
        menu = false;
        erases = 0;
        converter.rest();
    }

    // ---------------------------------------------------------------- the key that can be held

    private boolean flat() {
        return kind.mode == Mode.SCIENTIFIC;
    }

    private boolean erases(@Nullable Vector2f at) {
        return at != null && Math.abs(at.x - LEFT) < ACROSS / 2 && Math.abs(at.y - (flat() ? UPPER : FIRST)) < (flat() ? NEXT : DOWN) / 2;
    }

    @Override
    boolean touches(Vector2f at) {
        return !looking && !menu && !converter.shows() && list.part == 0 && erases(at);
    }

    @Override
    void down(Vector2f at) {
        erases = Util.getMeasuringTimeMs();
    }

    @Override
    void up(Vector2f at) {
        if (erases != 0 && erases(at)) press('<');
        erases = 0;
    }

    @Override
    void slide(float by) {
        if (converter.shows()) converter.slide(by);
        else super.slide(by);
    }

    // ---------------------------------------------------------------- the keys

    private void press(char key) {
        Sums sums = now();
        switch (key) {
            case 'M' -> menu = true;
            case '<' -> {
                // With a result there's nothing to take back, so it starts again.
                if (sums.done()) sums.clear();
                else sums.erase();
            }
            case 'C' -> sums.clear();
            case '±' -> sums.turn();
            case '%' -> sums.percent();
            case '.' -> sums.point();
            case '=' -> {
                Sums.Past one = sums.equal();
                if (one == null || sums != this.sums) return;
                past.addFirst(one);
                while (past.size() > MOST) past.removeLast();
                Saver.write(file, past);
            }
            case Sums.PLUS, Sums.MINUS, Sums.TIMES, Sums.DIVIDE -> sums.sign(key);
            default -> sums.digit(key);
        }
    }

    @Override
    boolean hears(String text) {
        boolean heard = false;
        for (char one : text.toCharArray()) {
            char key = switch (one) {
                case '-' -> Sums.MINUS;
                case '*' -> Sums.TIMES;
                case '/' -> Sums.DIVIDE;
                case ',' -> '.';
                default -> one;
            };
            if (looking || menu || converter.shows()) continue;
            if (flat() && "()^!".indexOf(key) >= 0) {
                switch (key) {
                    case '(' -> sums.open();
                    case ')' -> sums.close();
                    case '^' -> sums.between(key);
                    default -> sums.behind(key);
                }
            } else if ("0123456789.%+−×÷=".indexOf(key) >= 0) press(key);
            else continue;
            heard = true;
        }
        return heard;
    }

    @Override
    boolean key(KeyInput input) {
        if (looking || menu || converter.shows()) return false;
        if (input.isEnter()) press('=');
        else if (input.key() == GLFW.GLFW_KEY_BACKSPACE) press('<');
        else if (input.key() == GLFW.GLFW_KEY_DELETE) press('C');
        else if (input.isCopy()) MinecraftClient.getInstance().keyboard.setClipboard(Script.plain(now().shown()).replace(",", ""));
        else if (input.isPaste()) hears(MinecraftClient.getInstance().keyboard.getClipboard().replace(",", ""));
        else return false;
        return true;
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (converter.shows()) return converter.sheet(from, down);
        if (!looking || down < 0 || from.y < LIST || from.y > LIST + 13 && scroll.at > 0) return null;
        return sheet(list, Canvas.BOTTOM - LIST, open -> looking = open);
    }

    // ---------------------------------------------------------------- how it looks

    @Override
    boolean night() {
        return true;
    }

    @Override
    void draw(Canvas c) {
        long now = System.nanoTime();
        float seconds = Math.min((now - drawn) / 1e9F, 0.1F);
        list.go(looking, seconds * 15);
        drawn = now;
        if (erases != 0 && Util.getMeasuringTimeMs() - erases > HOLD) {
            now().clear();
            erases = 0;
        }
        c.back();
        if (kind.mode != Mode.CONVERT) {
            boolean lit = c.lit(c.spot(Canvas.X + 1, Canvas.TOP, 12, 12, () -> {
                looking = true;
                scroll.at = 0;
            }));
            c.glass(Canvas.X + 3, Canvas.TOP + 1, 8.5F, 8.5F, 4.25F, Canvas.bar(lit));
            c.mark(Canvas.Mark.HISTORY, Canvas.X + 4.5F, Canvas.TOP + 2.5F, 5.5F, Canvas.WHITE);
        }

        float right = LEFT + 3 * ACROSS + SIZE / 2 - 1, wide = right - Canvas.X - 4;
        if (kind.mode == Mode.CONVERT) converter.draw(c);
        else if (flat()) {
            fit(c, sums.shown(), right, ScienceKeys.FIRST - 9.4F, 1.45F, 0.62F, wide, Canvas.WHITE);
            fit(c, sums.of(), right, ScienceKeys.FIRST - 23.4F, 0.62F, 0.44F, wide - 9, 0xFF8E8E93);
            science.draw(c, sums);
        } else {
            fit(c, sums.shown(), right, FIRST - SIZE / 2 - 4.5F, 1.75F, 0.72F, wide, Canvas.WHITE);
            fit(c, sums.of(), right, FIRST - SIZE / 2 - 20.5F, 0.72F, 0.5F, wide, 0xFF8E8E93);
        }

        boolean flat = flat();
        for (int row = 0; row < KEYS.length; row++) {
            for (int i = 0; i < 4; i++) {
                char key = KEYS[row].charAt(i);
                float x = LEFT + i * ACROSS, y = flat ? UPPER + row * NEXT : FIRST + row * DOWN, high = flat ? FLAT : SIZE, across = flat ? PILL : SIZE;
                int color = i == 3 ? ORANGE : row == 0 ? LIGHT : GRAY;
                // The first one can be held, so it isn't an ordinary button.
                boolean on = key == '<' ? erases(c.mouse) : c.lit(c.spot(x - ACROSS / 2, y - (flat ? NEXT : DOWN) / 2, ACROSS, flat ? NEXT : DOWN, () -> press(key)));
                c.box(x - across / 2, y - high / 2, across, high, high / 2, on ? Canvas.mix(color, Canvas.WHITE, 0.22F) : color);
                c.rim(x - across / 2, y - high / 2, across, high, high / 2, 0.45F);
                sign(c, key, x, y, flat ? 0.78F : 1);
            }
        }
        if (bloom.go(menu)) {
            float low = flat ? UPPER + 4 * NEXT : FIRST + 4 * DOWN, across = flat ? PILL : SIZE, high = flat ? FLAT : SIZE;
            Pieces.menu(c, bloom, new Bloom.Plate(LEFT - across / 2, low - high / 2, across, high, high / 2), List.of(new Pieces.Choice(Canvas.Mark.CALCULATOR, Canvas.say("calculator.basic"), kind.mode == Mode.BASIC, () -> mode(Mode.BASIC)),
                new Pieces.Choice(Canvas.Mark.KEYPAD, Canvas.say("calculator.scientific"), flat, () -> mode(Mode.SCIENTIFIC)),
                new Pieces.Choice(Canvas.Mark.SORT, Canvas.say("calculator.convert"), kind.mode == Mode.CONVERT, () -> mode(Mode.CONVERT))), LEFT - SIZE / 2, low - SIZE / 2 - 39, 45, () -> menu = false);
        }
        converter.above(c, seconds);
        if (list.part > 0) history(c);
    }

    /** On the right, smaller when it's long, and without its start when that isn't enough. */
    private static void fit(Canvas c, String text, float right, float low, float size, float least, float wide, int color) {
        if (text.isEmpty()) return;
        size = Math.max(least, Math.min(size, wide / Math.max(1, Script.width(c, text))));
        Script.right(c, Script.end(c, text, (wide + 0.1F) / size), right, low - 7 * size, size, color);
    }

    /** Signs are drawn, so they're all as thick and as wide. */
    private void sign(Canvas c, char key, float x, float y, float size) {
        float half = 2.9F * size, thick = 0.62F * (0.4F + 0.6F * size);
        int white = Canvas.WHITE;
        switch (key) {
            case '<' -> {
                if (now().done() || now().empty()) c.centered("AC", x, y - 2.45F * size, 0.7F * size, white);
                else c.mark(Canvas.Mark.ERASE, x - 3.7F * size, y - 3.5F * size, 7 * size, white);
            }
            case 'M' -> c.mark(Canvas.Mark.CALCULATOR, x - 3.5F * size, y - 3.5F * size, 7 * size, white);
            case Sums.PLUS, Sums.MINUS, Sums.TIMES, Sums.DIVIDE, '=' -> {
                float up = key == '=' ? 1.25F * size : 0, side = half * 0.74F;
                if (key == Sums.TIMES) {
                    c.line(x - side, y - side, x + side, y + side, thick, white);
                    c.line(x - side, y + side, x + side, y - side, thick, white);
                    return;
                }
                c.line(x - half, y - up, x + half, y - up, thick, white);
                if (key == '=') c.line(x - half, y + up, x + half, y + up, thick, white);
                if (key == Sums.PLUS) c.line(x, y - half, x, y + half, thick, white);
                if (key == Sums.DIVIDE) {
                    c.disc(x, y - 2.1F * size, 0.55F * size, white);
                    c.disc(x, y + 2.1F * size, 0.55F * size, white);
                }
            }
            case '±' -> {
                float thin = 0.5F * (0.4F + 0.6F * size);
                c.line(x - 3.1F * size, y - 1.6F * size, x - 0.7F * size, y - 1.6F * size, thin, white);
                c.line(x - 1.9F * size, y - 2.8F * size, x - 1.9F * size, y - 0.4F * size, thin, white);
                c.line(x + 1.5F * size, y - 3 * size, x - 1.5F * size, y + 3 * size, thin, white);
                c.line(x + 0.7F * size, y + 1.6F * size, x + 3.1F * size, y + 1.6F * size, thin, white);
            }
            case '.' -> c.disc(x, y + 1.9F * size, 0.6F, white);
            default -> c.centered(String.valueOf(key), x, y - 2.8F * size, 0.8F * size, white);
        }
    }

    private void history(Canvas c) {
        float y = Canvas.BOTTOM - (Canvas.BOTTOM - LIST) * list.part, from = y + 13, row = 15.5F, right = Canvas.RIGHT - 5;
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * list.part) << 24);
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> looking = false);
        c.spot(Canvas.X, y, Canvas.WIDTH, Canvas.BOTTOM - y, () -> {
        });
        c.box(Canvas.X, y, Canvas.WIDTH, Canvas.BOTTOM - y, Math.min(8, (Canvas.BOTTOM - y) / 2), 0xFF1C1C1E);
        if (y > Canvas.BOTTOM - 12) return;
        c.clip(from, Canvas.BOTTOM);
        float at = from + 1 - scroll.at, start = at;
        String before = "";
        LocalDate today = LocalDate.now();
        for (Sums.Past one : past) {
            String group = NotesPage.group(one.time, today);
            if (!group.equals(before)) {
                c.bold(group, Canvas.X + 5, at + 2, 0.42F, Canvas.SOFT);
                at += 8;
                before = group;
            }
            c.row(Canvas.X, at, Canvas.WIDTH, row, () -> {
                sums.take(one);
                looking = false;
            });
            Script.right(c, Script.start(c, Sums.write(one), (Canvas.WIDTH - 10) / 0.42F), right, at + 2.6F, 0.42F, Canvas.SOFT);
            c.right(one.result == null ? Canvas.say("undefined") : Sums.write(new java.math.BigDecimal(one.result)), right, at + 7.8F, 0.6F, Canvas.WHITE);
            c.rect(Canvas.X + 5, at + row - 0.25F, Canvas.WIDTH - 5, 0.25F, Canvas.LINE);
            at += row;
        }
        scroll.fit(at - start + Pose.HOME + 1, Canvas.BOTTOM - LIST - 13);
        c.clip();
        if (past.isEmpty()) c.lines(Canvas.say("no_history"), y + 42, 0.5F, Canvas.SOFT);
        c.box(Canvas.MIDDLE - 5, y + 1.6F, 10, 1, 0.5F, 0xFF6E6E73);
        c.boldCentered(Canvas.say("history"), Canvas.MIDDLE, y + 5, 0.5F, Canvas.WHITE);
        if (!past.isEmpty()) c.link(Canvas.say("clear"), Canvas.X + 5, y + 5.2F, 0.45F, ORANGE, () -> {
            past.clear();
            Saver.write(file, past);
        });
        c.round(Canvas.Mark.CROSS, Canvas.RIGHT - 8, y + 3, 8, Canvas.GRAY, Canvas.SOFT, () -> looking = false);
    }
}
