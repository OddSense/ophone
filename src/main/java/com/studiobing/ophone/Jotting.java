package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;

/**
 * Writes on something on a board: words on any number of lines, with a caret and with some of them chosen. It knows nothing about how they look, only
 * where up and down is, which {@link Words} tells it.
 */
final class Jotting {
    /** Each emoji is one letter in here, so nothing can end up inside of one. */
    private String text;
    private int caret, other;

    Jotting(String real) {
        text = Emoji.show(real);
        caret = other = text.length();
    }

    /** What it says for everybody else. */
    String real() {
        return Emoji.real(text);
    }

    int caret() {
        return caret;
    }

    int from() {
        return Math.min(caret, other);
    }

    int to() {
        return Math.max(caret, other);
    }

    boolean chosen() {
        return caret != other;
    }

    /** @param more whether everything up to there is chosen */
    void put(int at, boolean more) {
        caret = Within.of(at, 0, text.length());
        if (!more) other = caret;
    }

    /** The word that's there. */
    void word(int at) {
        int from = Within.of(at, 0, text.length()), to = from;
        while (from > 0 && Character.isLetterOrDigit(text.charAt(from - 1))) from--;
        while (to < text.length() && Character.isLetterOrDigit(text.charAt(to))) to++;
        other = from;
        caret = to;
    }

    void all() {
        other = 0;
        caret = text.length();
    }

    void type(String more) {
        String clean = more.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ').replaceAll("[\\p{Cntrl}§&&[^\n]]+", "");
        String before = text.substring(0, from()), after = text.substring(to());
        // Some emoji come in pieces, which only are one together with what's there already.
        String start = Emoji.real(before), end = Emoji.real(after);
        clean = Emoji.cut(Emoji.real(clean), Math.max(0, Boards.WORDS - start.length() - end.length()));
        String shown = Emoji.show(start + clean);
        text = shown + after;
        caret = other = shown.length();
    }

    void erase() {
        if (!chosen()) other = Math.max(0, caret - 1);
        type("");
    }

    boolean key(KeyInput input, Words words) {
        var keyboard = MinecraftClient.getInstance().keyboard;
        boolean shift = (input.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0, word = input.hasCtrlOrCmd() || (input.modifiers() & GLFW.GLFW_MOD_ALT) != 0;
        if (input.isPaste()) type(keyboard.getClipboard());
        else if (input.isCopy() || input.isCut()) {
            if (chosen()) keyboard.setClipboard(Emoji.real(text.substring(from(), to())));
            if (chosen() && input.isCut()) type("");
        } else if (input.isSelectAll()) all();
        else if (input.isEnter()) type("\n");
        else switch (input.key()) {
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (!chosen() && word) other = start(caret);
                erase();
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (!chosen()) other = Math.min(text.length(), caret + 1);
                type("");
            }
            case GLFW.GLFW_KEY_LEFT -> put(!shift && chosen() ? from() : word ? start(caret) : caret - 1, shift);
            case GLFW.GLFW_KEY_RIGHT -> put(!shift && chosen() ? to() : word ? end(caret) : caret + 1, shift);
            case GLFW.GLFW_KEY_UP -> put(word || words.row(caret) == 0 ? 0 : beside(words, -1), shift);
            case GLFW.GLFW_KEY_DOWN -> put(word || words.row(caret) == words.rows().size() - 1 ? text.length() : beside(words, 1), shift);
            case GLFW.GLFW_KEY_HOME -> put(words.rows().get(words.row(caret))[0], shift);
            case GLFW.GLFW_KEY_END -> put(words.rows().get(words.row(caret))[1], shift);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** The place in the line above or below that's closest. */
    private int beside(Words words, int lines) {
        float[] at = words.place(caret);
        return words.at(at[0], at[1] + (lines + 0.5F) * Words.LINE * words.size());
    }

    private int start(int at) {
        while (at > 0 && Character.isWhitespace(text.charAt(at - 1))) at--;
        while (at > 0 && !Character.isWhitespace(text.charAt(at - 1))) at--;
        return at;
    }

    private int end(int at) {
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++;
        while (at < text.length() && !Character.isWhitespace(text.charAt(at))) at++;
        return at;
    }
}
