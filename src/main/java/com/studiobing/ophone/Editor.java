package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Writes in a note: many lines, each with its own look, and everything keys usually do. */
final class Editor {
    /** Longer than anybody writes on a phone, but short enough to stay quick. */
    private static final int MOST = 20_000, STEPS = 100;
    private static final float LEFT = Canvas.X + 5;
    private static float WIDE;

    static {
        Canvas.fit(() -> WIDE = Canvas.WIDTH - 10);
    }

    /** A place in the text. */
    record Spot(int line, int at) implements Comparable<Spot> {
        @Override
        public int compareTo(Spot other) {
            return line != other.line ? Integer.compare(line, other.line) : Integer.compare(at, other.at);
        }
    }

    /** One line on the screen, which is a part of one in the note. */
    private record Row(int line, int from, int to, float x, float y, float high) {
    }

    private record Step(List<Notes.Line> lines, Spot caret) {
    }

    private final Notes notes;
    final Notes.Note note;
    boolean focused;
    private Spot caret, anchor;
    private final List<Row> rows = new ArrayList<>();
    private boolean fresh;
    private final Canvas.Width width = new Canvas.Width();
    private float high;
    /** Where up and down stay in a line, or -1. */
    private float goal = -1;
    private final Deque<Step> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private String lastEdit = "";
    private long lastTime, blink;
    /** The caret has moved, so it has to be in sight. */
    boolean moved;

    Editor(Notes notes, Notes.Note note) {
        this.notes = notes;
        this.note = note;
        if (note.lines.isEmpty()) note.lines.add(new Notes.Line(Notes.Kind.TITLE, ""));
        caret = anchor = new Spot(note.lines.size() - 1, note.lines.getLast().text.length());
    }

    // ---------------------------------------------------------------- how it looks

    static float size(Notes.Kind kind) {
        return switch (kind) {
            case TITLE -> 0.74F;
            case HEADING -> 0.56F;
            default -> 0.46F;
        };
    }

    static Letters letters(Notes.Kind kind) {
        return kind == Notes.Kind.TITLE ? Letters.BOLD : kind == Notes.Kind.HEADING ? Letters.SEMIBOLD : Letters.REGULAR;
    }

    private static float indent(Notes.Kind kind) {
        return switch (kind) {
            case BULLET -> 4.5F;
            case NUMBER -> 5.5F;
            case OPEN, DONE -> 7;
            default -> 0;
        };
    }

    private void layout() {
        if (!width.changed() && fresh) return;
        fresh = true;
        rows.clear();
        float y = 0;
        for (int i = 0; i < note.lines.size(); i++) {
            Notes.Line line = note.lines.get(i);
            float size = size(line.kind), indent = indent(line.kind), each = size * 11.8F;
            if (i > 0) y += line.kind == Notes.Kind.HEADING ? 2.5F : line.kind.list() ? 1 : 0.4F;
            for (int[] row : letters(line.kind).rows(line.text, (WIDE - indent) / size)) {
                rows.add(new Row(i, row[0], row[1], LEFT + indent, y, each));
                y += each;
            }
        }
        high = y;
    }

    float high() {
        layout();
        return high;
    }

    /** The row a place is in. Between two of them, it's the later one. */
    private int row(Spot spot) {
        layout();
        int in = 0;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.line == spot.line && row.from <= spot.at) in = i;
        }
        return in;
    }

    private float x(Row row, int at) {
        Notes.Line line = note.lines.get(row.line);
        return row.x + letters(line.kind).width(line.text.substring(row.from, Within.of(at, row.from, line.text.length()))) * size(line.kind);
    }

    /** From the top of the text to where the writing goes on, and how high that is. */
    float[] caretAt() {
        Row row = rows.get(row(caret));
        return new float[]{row.y, row.high};
    }

    /** The closest place between two letters. */
    private Spot nearest(Row row, float x) {
        Notes.Line line = note.lines.get(row.line);
        int best = row.from;
        float least = Float.MAX_VALUE;
        for (int i = row.from; ; i = line.text.offsetByCodePoints(i, 1)) {
            // Behind the space at its end is already the next row.
            if (i == row.to && i > row.from && i < line.text.length()) break;
            float away = Math.abs(x(row, i) - x);
            if (away < least) {
                least = away;
                best = i;
            }
            if (i >= row.to) break;
        }
        return new Spot(row.line, best);
    }

    private Spot under(float x, float y) {
        layout();
        Row in = rows.getFirst();
        for (Row row : rows) if (row.y <= y) in = row;
        return nearest(in, x);
    }

    void draw(Canvas c, float top) {
        layout();
        Spot from = first(), to = last();
        int[] numbers = numbers();
        for (Row row : rows) {
            Notes.Line line = note.lines.get(row.line);
            float y = top + row.y, size = size(line.kind);
            if (y > Canvas.BOTTOM || y + row.high < Canvas.TOP) continue;
            if (focused && !from.equals(to) && row.line >= from.line && row.line <= to.line) {
                int start = row.line == from.line ? Math.max(from.at, row.from) : row.from, end = row.line == to.line ? Math.min(to.at, row.to) : row.to;
                boolean through = row.line < to.line && row.to >= line.text.length();
                if (start < end || through && start <= row.to) {
                    float left = x(row, start);
                    c.rect(left, y - 0.9F, Math.max(0.8F, x(row, end) - left + (through ? 1.2F : 0)), row.high, 0x73FFD60A);
                }
            }
            if (row.from == 0) sign(c, line.kind, numbers[row.line], y, size);
            String text = line.text.substring(row.from, row.to).stripTrailing();
            c.text(letters(line.kind).of(text), row.x, y, size, line.kind == Notes.Kind.DONE ? Canvas.SOFT : Canvas.INK);
        }
        if (focused && from.equals(to) && (Util.getMeasuringTimeMs() - blink) / 530 % 2 == 0) {
            Row row = rows.get(row(caret));
            c.rect(x(row, caret.at) - 0.2F, top + row.y - 0.9F, 0.6F, size(note.lines.get(row.line).kind) * 10, Canvas.YELLOW);
        }
    }

    private int[] numbers() {
        int[] numbers = new int[note.lines.size()];
        for (int i = 0; i < numbers.length; i++) if (note.lines.get(i).kind == Notes.Kind.NUMBER) numbers[i] = i == 0 ? 1 : numbers[i - 1] + 1;
        return numbers;
    }

    private static void sign(Canvas c, Notes.Kind kind, int number, float y, float size) {
        switch (kind) {
            case BULLET -> c.disc(LEFT + 1.7F, y + 3.6F * size, 0.75F, Canvas.INK);
            case NUMBER -> c.right(number + ".", LEFT + 4.6F, y, size, Canvas.INK);
            case OPEN -> c.mark(Canvas.Mark.CIRCLE, LEFT - 0.6F, y - 1.5F, 6, Canvas.SOFT);
            case DONE -> c.mark(Canvas.Mark.CHECKED, LEFT - 0.6F, y - 1.5F, 6, Canvas.YELLOW);
            default -> {
            }
        }
    }

    // ---------------------------------------------------------------- the finger

    /** @param y from the top of the text */
    boolean check(float x, float y) {
        layout();
        if (x > LEFT + 6.5F) return false;
        for (Row row : rows) {
            if (row.from != 0 || y < row.y - 1 || y >= row.y + row.high) continue;
            Notes.Line line = note.lines.get(row.line);
            if (line.kind != Notes.Kind.OPEN && line.kind != Notes.Kind.DONE) return false;
            keep("check");
            line.kind = line.kind == Notes.Kind.OPEN ? Notes.Kind.DONE : Notes.Kind.OPEN;
            edited();
            return true;
        }
        return false;
    }

    void put(float x, float y, boolean select) {
        go(under(x, y), select);
        goal = -1;
    }

    /** All of the word that was tapped twice. */
    void word(float x, float y) {
        Spot at = under(x, y);
        String text = note.lines.get(at.line).text;
        int from = at.at, to = at.at;
        while (from > 0 && Character.isLetterOrDigit(text.charAt(from - 1))) from--;
        while (to < text.length() && Character.isLetterOrDigit(text.charAt(to))) to++;
        go(new Spot(at.line, from), false);
        go(new Spot(at.line, to), true);
    }

    private void go(Spot to, boolean select) {
        caret = to;
        if (!select) anchor = to;
        moved = true;
        blink = Util.getMeasuringTimeMs();
        lastEdit = "";
    }

    // ---------------------------------------------------------------- writing

    private Spot first() {
        return caret.compareTo(anchor) < 0 ? caret : anchor;
    }

    private Spot last() {
        return caret.compareTo(anchor) < 0 ? anchor : caret;
    }

    private int length() {
        int length = note.lines.size();
        for (Notes.Line line : note.lines) length += line.text.length();
        return length;
    }

    private Step now() {
        return new Step(new ArrayList<>(note.lines.stream().map(Notes.Line::copy).toList()), caret);
    }

    /** Remembers how it was. Letters that are typed one after the other are one step. */
    private void keep(String edit) {
        long time = Util.getMeasuringTimeMs();
        if (!edit.equals(lastEdit) || time - lastTime > 1200) {
            undo.push(now());
            while (undo.size() > STEPS) undo.removeLast();
        }
        redo.clear();
        lastEdit = edit;
        lastTime = time;
    }

    private void edited() {
        fresh = false;
        moved = true;
        goal = -1;
        blink = Util.getMeasuringTimeMs();
        notes.touch(note);
    }

    boolean canUndo() {
        return !undo.isEmpty();
    }

    void undo(boolean forward) {
        Deque<Step> from = forward ? redo : undo, to = forward ? undo : redo;
        if (from.isEmpty()) return;
        to.push(now());
        Step step = from.pop();
        note.lines = new ArrayList<>(step.lines);
        caret = anchor = step.caret;
        lastEdit = "";
        edited();
    }

    private void cut() {
        Spot from = first(), to = last();
        if (from.equals(to)) return;
        Notes.Line line = note.lines.get(from.line);
        line.text = line.text.substring(0, from.at) + note.lines.get(to.line).text.substring(to.at);
        for (int i = to.line; i > from.line; i--) note.lines.remove(i);
        caret = anchor = from;
    }

    String selected() {
        Spot from = first(), to = last();
        if (from.line == to.line) return note.lines.get(from.line).text.substring(from.at, to.at);
        StringBuilder text = new StringBuilder(note.lines.get(from.line).text.substring(from.at));
        for (int i = from.line + 1; i < to.line; i++) text.append('\n').append(note.lines.get(i).text);
        return text.append('\n').append(note.lines.get(to.line).text, 0, to.at).toString();
    }

    /** Also many lines at once, from somewhere else. */
    void type(String more) {
        String clean = more.replace("\r", "").replace('\t', ' ').replaceAll("[\\p{Cntrl}§&&[^\n]]+", "");
        clean = clean.substring(0, Math.min(clean.length(), Math.max(0, MOST - length())));
        if (clean.isEmpty()) return;
        keep(clean.length() > 2 ? "paste" : "type");
        cut();
        String[] parts = clean.split("\n", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) split();
            Notes.Line line = note.lines.get(caret.line);
            line.text = line.text.substring(0, caret.at) + parts[i] + line.text.substring(caret.at);
            caret = anchor = new Spot(caret.line, caret.at + parts[i].length());
        }
        if (clean.equals(" ")) starts();
        edited();
    }

    /** A line that starts like a list becomes one. */
    private void starts() {
        Notes.Line line = note.lines.get(caret.line);
        if (line.kind != Notes.Kind.BODY) return;
        String start = line.text.substring(0, caret.at);
        Notes.Kind to = switch (start) {
            case "- ", "* " -> Notes.Kind.BULLET;
            case "1. " -> Notes.Kind.NUMBER;
            case "[] ", "[ ] " -> Notes.Kind.OPEN;
            default -> null;
        };
        if (to == null) return;
        line.kind = to;
        line.text = line.text.substring(caret.at);
        caret = anchor = new Spot(caret.line, 0);
    }

    private void split() {
        Notes.Line line = note.lines.get(caret.line);
        Notes.Kind next = line.kind == Notes.Kind.DONE ? Notes.Kind.OPEN : line.kind.list() ? line.kind : Notes.Kind.BODY;
        note.lines.add(caret.line + 1, new Notes.Line(next, line.text.substring(caret.at)));
        line.text = line.text.substring(0, caret.at);
        caret = anchor = new Spot(caret.line + 1, 0);
    }

    private void enter() {
        if (length() >= MOST) return;
        keep("enter");
        cut();
        Notes.Line line = note.lines.get(caret.line);
        // Twice ends a list.
        if (line.kind.list() && line.text.isEmpty()) line.kind = Notes.Kind.BODY;
        else split();
        edited();
    }

    private void erase(boolean forward, boolean word) {
        if (!caret.equals(anchor)) {
            keep("cut");
            cut();
            edited();
            return;
        }
        Notes.Line line = note.lines.get(caret.line);
        if (!forward && caret.at == 0 && line.kind != Notes.Kind.BODY && (line.kind.list() || caret.line == 0 && line.text.isEmpty() && line.kind != Notes.Kind.TITLE)) {
            keep("kind");
            line.kind = Notes.Kind.BODY;
            edited();
            return;
        }
        Spot to = step(caret, forward, word);
        if (to.equals(caret)) return;
        keep("erase");
        anchor = to;
        cut();
        edited();
    }

    /** One letter or one word further, also into the next line. */
    private Spot step(Spot from, boolean forward, boolean word) {
        String text = note.lines.get(from.line).text;
        if (forward) {
            if (from.at == text.length()) return from.line + 1 < note.lines.size() ? new Spot(from.line + 1, 0) : from;
            int at = text.offsetByCodePoints(from.at, 1);
            if (word) {
                while (at < text.length() && text.charAt(at) == ' ') at++;
                while (at < text.length() && text.charAt(at) != ' ') at++;
            }
            return new Spot(from.line, at);
        }
        if (from.at == 0) return from.line > 0 ? new Spot(from.line - 1, note.lines.get(from.line - 1).text.length()) : from;
        int at = text.offsetByCodePoints(from.at, -1);
        if (word) {
            while (at > 0 && text.charAt(at) == ' ') at--;
            while (at > 0 && text.charAt(at - 1) != ' ') at--;
        }
        return new Spot(from.line, at);
    }

    /** The look that every selected line has, or null if they're different. */
    Notes.@Nullable Kind kind() {
        Notes.Kind kind = note.lines.get(first().line).kind;
        for (int i = first().line; i <= last().line; i++) if (note.lines.get(i).kind != kind) return null;
        return kind;
    }

    /** Again puts it back to how text usually looks. */
    void kind(Notes.Kind to) {
        keep("kind");
        Notes.Kind next = kind() == to || to == Notes.Kind.OPEN && kind() == Notes.Kind.DONE ? Notes.Kind.BODY : to;
        for (int i = first().line; i <= last().line; i++) note.lines.get(i).kind = next;
        lastEdit = "";
        edited();
    }

    boolean key(KeyInput input) {
        var keyboard = MinecraftClient.getInstance().keyboard;
        boolean command = input.hasCtrlOrCmd(), word = (input.modifiers() & (GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_CONTROL)) != 0, all = (input.modifiers() & GLFW.GLFW_MOD_SUPER) != 0;
        boolean select = input.hasShift();
        if (input.isSelectAll()) {
            go(new Spot(0, 0), false);
            go(new Spot(note.lines.size() - 1, note.lines.getLast().text.length()), true);
            moved = false;
        } else if (input.isPaste()) type(keyboard.getClipboard());
        else if (input.isCopy() || input.isCut()) {
            if (caret.equals(anchor)) return true;
            keyboard.setClipboard(selected());
            if (input.isCut()) erase(false, false);
        } else if (command && input.key() == GLFW.GLFW_KEY_Z) undo(select);
        else if (command && input.key() == GLFW.GLFW_KEY_Y) undo(true);
        else if (input.isEnter()) enter();
        else {
            switch (input.key()) {
                case GLFW.GLFW_KEY_BACKSPACE -> erase(false, word || all);
                case GLFW.GLFW_KEY_DELETE -> erase(true, word || all);
                case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT -> {
                    boolean right = input.key() == GLFW.GLFW_KEY_RIGHT;
                    if (all) edge(right, select);
                    else if (!select && !caret.equals(anchor)) go(right ? last() : first(), false);
                    else go(step(caret, right, word), select);
                    goal = -1;
                }
                case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> {
                    boolean down = input.key() == GLFW.GLFW_KEY_DOWN;
                    int row = row(caret), to = row + (down ? 1 : -1);
                    if (goal < 0) goal = x(rows.get(row), caret.at);
                    float keep = goal;
                    if (all || to < 0 || to >= rows.size()) go(down ? new Spot(note.lines.size() - 1, note.lines.getLast().text.length()) : new Spot(0, 0), select);
                    else go(nearest(rows.get(to), goal), select);
                    goal = keep;
                }
                case GLFW.GLFW_KEY_HOME -> edge(false, select);
                case GLFW.GLFW_KEY_END -> edge(true, select);
                default -> {
                    return false;
                }
            }
        }
        return true;
    }

    /** To the start or the end of the row. */
    private void edge(boolean end, boolean select) {
        Row row = rows.get(row(caret));
        go(end ? nearest(row, Float.MAX_VALUE / 4) : new Spot(row.line, row.from), select);
        goal = -1;
    }
}
