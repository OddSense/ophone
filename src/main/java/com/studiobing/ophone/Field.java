package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

/** A line to write in. */
final class Field {
    int most;
    String text = "";
    private int caret;
    boolean focused;
    /** The color of what's chosen, or 0 for the usual blue. */
    int accent;
    /** Each emoji is one letter in it, so nothing can end up inside of one. The limit still counts what they're really made of. */
    boolean emoji;
    /** Everything's selected, so the next letter replaces it. */
    private boolean all;

    Field(int most) {
        this.most = most;
    }

    void set(String to, boolean selected) {
        text = to;
        caret = to.length();
        all = selected && !to.isEmpty();
    }

    /** What it says for everybody else. */
    String real() {
        return emoji ? Emoji.real(text) : text;
    }

    /** Where the next letter goes. */
    int caret() {
        return caret;
    }

    void type(String more) {
        if (all) set("", false);
        String clean = more.replaceAll("[\\p{Cntrl}§]+", " ");
        if (clean.isEmpty()) return;
        if (emoji) {
            // Some come in pieces, which only are one together with what's there already.
            String before = Emoji.real(text.substring(0, caret)), after = text.substring(caret);
            clean = Emoji.cut(Emoji.real(clean), Math.max(0, most - before.length() - Emoji.real(after).length()));
            String start = Emoji.show(before + clean);
            text = start + after;
            caret = start.length();
            return;
        }
        clean = clean.substring(0, Math.min(clean.length(), most - text.length()));
        text = text.substring(0, caret) + clean + text.substring(caret);
        caret += clean.length();
    }

    /** Whether everything's chosen. */
    boolean all() {
        return all;
    }

    boolean key(KeyInput input) {
        if (input.isPaste()) type(MinecraftClient.getInstance().keyboard.getClipboard());
        else if (input.isCopy()) MinecraftClient.getInstance().keyboard.setClipboard(real());
        else if (input.isSelectAll()) all = !text.isEmpty();
        else {
            boolean word = input.hasCtrlOrCmd() || (input.modifiers() & GLFW.GLFW_MOD_ALT) != 0;
            switch (input.key()) {
                case GLFW.GLFW_KEY_BACKSPACE -> erase(word);
                case GLFW.GLFW_KEY_DELETE -> {
                    if (all) set("", false);
                    else if (caret < text.length()) text = text.substring(0, caret) + text.substring(caret + Character.charCount(text.codePointAt(caret)));
                }
                case GLFW.GLFW_KEY_LEFT -> caret = word ? wordStart() : Math.max(0, caret - 1);
                case GLFW.GLFW_KEY_RIGHT -> caret = Math.min(text.length(), caret + 1);
                case GLFW.GLFW_KEY_HOME -> caret = 0;
                case GLFW.GLFW_KEY_END -> caret = text.length();
                default -> {
                    return false;
                }
            }
            all = false;
        }
        return true;
    }

    /** Takes away the letter before the caret, or whatever's chosen. */
    void erase() {
        erase(false);
        all = false;
    }

    private void erase(boolean word) {
        int from = all ? 0 : word ? wordStart() : caret - (caret > 0 ? Character.charCount(text.codePointBefore(caret)) : 0);
        text = all ? "" : text.substring(0, from) + text.substring(caret);
        caret = from;
    }

    private int wordStart() {
        int at = caret;
        while (at > 0 && text.charAt(at - 1) == ' ') at--;
        while (at > 0 && text.charAt(at - 1) != ' ') at--;
        return at;
    }

    /** Puts the caret there. */
    void put(int at) {
        caret = Math.clamp(at, 0, text.length());
        all = false;
    }

    void draw(Canvas c, float x, float y, float width, float height, String hint, int back) {
        c.box(x, y, width, height, height / 2, back);
        float size = 0.45F, inside = width - 8, ty = y + (height - 7 * size) / 2;
        if (text.isEmpty() && !focused) {
            c.text(hint, x + 4, ty, size, Canvas.SOFT);
            return;
        }
        // The end of the text up to where the writing goes on is always in sight.
        int from = 0;
        while (from < caret && c.width(text.substring(from, caret)) * size > inside - 1) from++;
        String shown = c.fit(text.substring(from), size, inside, "");
        if (all && focused) c.rect(x + 3, y + 2, Math.min(inside, c.width(shown) * size) + 2, height - 4, accent == 0 ? Canvas.BLUE : accent);
        c.text(shown, x + 4, ty, size, Canvas.INK);
        if (focused && !all && Util.getMeasuringTimeMs() / 500 % 2 == 0) c.rect(x + 4 + c.width(text.substring(from, caret)) * size, ty - 0.5F, 0.5F, 8 * size, accent == 0 ? Canvas.BLUE : accent);
    }

    /** The same at the end of a row, without a box around it. */
    void beside(Canvas c, float right, float y, float room, float size, String hint) {
        if (text.isEmpty() && !focused) {
            c.right(hint, right, y, size, Canvas.SOFT);
            return;
        }
        int from = 0;
        while (from < caret && c.width(text.substring(from)) * size > room) from++;
        String shown = c.fit(text.substring(from), size, room + 0.1F, "");
        float left = right - c.width(shown) * size;
        if (all && focused) c.box(left - 0.8F, y - 1.2F, right - left + 1.6F, 9.4F * size + 1, 0.8F, (accent == 0 ? Canvas.BLUE : accent) & 0xFFFFFF | 0x59000000);
        c.text(shown, left, y, size, focused ? Canvas.INK : Canvas.SOFT);
        if (focused && !all && Util.getMeasuringTimeMs() / 500 % 2 == 0) c.rect(left + c.width(text.substring(from, caret)) * size, y - 0.7F, 0.5F, 8.6F * size, accent == 0 ? Canvas.BLUE : accent);
    }
}
