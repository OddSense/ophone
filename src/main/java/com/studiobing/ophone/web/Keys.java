package com.studiobing.ophone.web;

import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.Map;

/** What browsers call the keys that the game has numbers for. */
final class Keys {
    /** @param code by where it is, name by what it does, and number the one that older games go by */
    record Named(String code, String name, int number) {
        /** The letter it writes, or an empty text. */
        String letter() {
            return name.length() == 1 ? name : name.equals("Enter") ? "\r" : "";
        }

        JsonObject event(String type, int modifiers) {
            return Tab.json("type", type, "key", name, "code", code, "windowsVirtualKeyCode", number, "modifiers", modifiers);
        }
    }

    private static final Map<Integer, Named> SPECIAL = Map.ofEntries(
        Map.entry(GLFW.GLFW_KEY_SPACE, new Named("Space", " ", 32)), Map.entry(GLFW.GLFW_KEY_ENTER, new Named("Enter", "Enter", 13)),
        Map.entry(GLFW.GLFW_KEY_KP_ENTER, new Named("NumpadEnter", "Enter", 13)), Map.entry(GLFW.GLFW_KEY_TAB, new Named("Tab", "Tab", 9)),
        Map.entry(GLFW.GLFW_KEY_BACKSPACE, new Named("Backspace", "Backspace", 8)), Map.entry(GLFW.GLFW_KEY_DELETE, new Named("Delete", "Delete", 46)),
        Map.entry(GLFW.GLFW_KEY_LEFT, new Named("ArrowLeft", "ArrowLeft", 37)), Map.entry(GLFW.GLFW_KEY_UP, new Named("ArrowUp", "ArrowUp", 38)),
        Map.entry(GLFW.GLFW_KEY_RIGHT, new Named("ArrowRight", "ArrowRight", 39)), Map.entry(GLFW.GLFW_KEY_DOWN, new Named("ArrowDown", "ArrowDown", 40)),
        Map.entry(GLFW.GLFW_KEY_LEFT_SHIFT, new Named("ShiftLeft", "Shift", 16)), Map.entry(GLFW.GLFW_KEY_RIGHT_SHIFT, new Named("ShiftRight", "Shift", 16)),
        Map.entry(GLFW.GLFW_KEY_LEFT_CONTROL, new Named("ControlLeft", "Control", 17)), Map.entry(GLFW.GLFW_KEY_RIGHT_CONTROL, new Named("ControlRight", "Control", 17)),
        Map.entry(GLFW.GLFW_KEY_LEFT_ALT, new Named("AltLeft", "Alt", 18)), Map.entry(GLFW.GLFW_KEY_RIGHT_ALT, new Named("AltRight", "Alt", 18)),
        Map.entry(GLFW.GLFW_KEY_HOME, new Named("Home", "Home", 36)), Map.entry(GLFW.GLFW_KEY_END, new Named("End", "End", 35)),
        Map.entry(GLFW.GLFW_KEY_PAGE_UP, new Named("PageUp", "PageUp", 33)), Map.entry(GLFW.GLFW_KEY_PAGE_DOWN, new Named("PageDown", "PageDown", 34)),
        Map.entry(GLFW.GLFW_KEY_MINUS, new Named("Minus", "-", 189)), Map.entry(GLFW.GLFW_KEY_EQUAL, new Named("Equal", "=", 187)),
        Map.entry(GLFW.GLFW_KEY_COMMA, new Named("Comma", ",", 188)), Map.entry(GLFW.GLFW_KEY_PERIOD, new Named("Period", ".", 190)),
        Map.entry(GLFW.GLFW_KEY_SLASH, new Named("Slash", "/", 191)), Map.entry(GLFW.GLFW_KEY_SEMICOLON, new Named("Semicolon", ";", 186)),
        Map.entry(GLFW.GLFW_KEY_APOSTROPHE, new Named("Quote", "'", 222)), Map.entry(GLFW.GLFW_KEY_LEFT_BRACKET, new Named("BracketLeft", "[", 219)),
        Map.entry(GLFW.GLFW_KEY_RIGHT_BRACKET, new Named("BracketRight", "]", 221)), Map.entry(GLFW.GLFW_KEY_BACKSLASH, new Named("Backslash", "\\", 220)),
        Map.entry(GLFW.GLFW_KEY_GRAVE_ACCENT, new Named("Backquote", "`", 192)));

    /** @return null for a key that no website knows */
    static @Nullable Named of(int key, boolean shift) {
        if (key >= GLFW.GLFW_KEY_A && key <= GLFW.GLFW_KEY_Z) {
            char letter = (char) ('A' + key - GLFW.GLFW_KEY_A);
            return new Named("Key" + letter, String.valueOf(shift ? letter : Character.toLowerCase(letter)), letter);
        }
        if (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9) return new Named("Digit" + (key - GLFW.GLFW_KEY_0), String.valueOf(key - GLFW.GLFW_KEY_0), '0' + key - GLFW.GLFW_KEY_0);
        if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F12) return new Named("F" + (key - GLFW.GLFW_KEY_F1 + 1), "F" + (key - GLFW.GLFW_KEY_F1 + 1), 112 + key - GLFW.GLFW_KEY_F1);
        return SPECIAL.get(key);
    }

    private Keys() {
    }
}
