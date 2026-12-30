package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;

/** The line at the bottom to write something in, together with its emoji, for whatever isn't a conversation. */
final class Writer {
    final Draft draft;
    private final Phone phone;
    private final EmojiPanel emoji;
    private boolean faces;

    Writer(Phone phone, int most, int color) {
        this.phone = phone;
        draft = new Draft(most, false);
        draft.color = color;
        emoji = new EmojiPanel(phone, draft, () -> {
        });
    }

    Field field() {
        return emoji.search.focused ? emoji.search : draft.field;
    }

    String text() {
        return draft.field.real();
    }

    boolean key(KeyInput input, Runnable send) {
        if (emoji.search.focused) return emoji.search.key(input);
        if (!draft.field.focused) return false;
        if (!input.isEnter()) return draft.key(input);
        send.run();
        return true;
    }

    boolean back() {
        return emoji.back();
    }

    void rest() {
        draft.field.focused = false;
        emoji.close();
    }

    /** Where it starts, with the emoji below it. */
    float top() {
        return draft.top();
    }

    boolean has(Vector2f at) {
        return emoji.has(at) || draft.has(at);
    }

    void down(Vector2f at) {
        faces = emoji.has(at);
        if (faces) emoji.down(at);
    }

    void drag(Vector2f at) {
        if (faces) emoji.drag(at);
    }

    void up(Vector2f at) {
        if (faces) emoji.up(at);
        else if (draft.has(at)) draft.touch(at);
        faces = false;
    }

    /** The wheel over the emoji. */
    boolean wheel(Vector2f at, double down) {
        if (!emoji.has(at)) return false;
        emoji.slide((float) down * 14);
        return true;
    }

    private void faces() {
        if (emoji.close()) return;
        emoji.open();
        draft.field.focused = true;
    }

    void draw(Canvas c, float seconds, String hint, Runnable send) {
        draft.lift = emoji.lift();
        draft.draw(c, phone, hint, false, () -> {
        }, send, this::faces, emoji.isOpen());
        emoji.draw(c, seconds);
    }
}
