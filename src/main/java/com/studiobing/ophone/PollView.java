package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** A new poll for a conversation: what it's about, and what there is to choose from. There's always an empty line for one more. */
final class PollView extends MessagesPage.View {
    private static final float ROW = 11.5F, LEFT = Canvas.X + 4;

    private final Chats.Talk talk;
    private final Field title = new Field(80);
    private final List<Field> choices = new ArrayList<>();
    private final Page.Scroll scroll = new Page.Scroll();

    PollView(MessagesPage page, Chats.Talk talk) {
        super(page);
        this.talk = talk;
        title.emoji = true;
        title.focused = true;
        fill();
        fill();
    }

    private Field fill() {
        Field field = new Field(Poll.LONGEST);
        field.emoji = true;
        choices.add(field);
        return field;
    }

    private List<String> all() {
        return choices.stream().map(one -> one.text.strip()).filter(one -> !one.isEmpty()).toList();
    }

    private void send() {
        List<String> all = all();
        if (all.size() < 2) return;
        phone.chats.ask(talk, new Poll(com.studiobing.ophone.far.Letter.clean(title.text), all));
        page.close(this);
    }

    @Override
    @Nullable Field field() {
        if (title.focused) return title;
        for (Field one : choices) if (one.focused) return one;
        return null;
    }

    private void go(Field to) {
        title.focused = false;
        for (Field one : choices) one.focused = false;
        to.focused = true;
    }

    @Override
    void type(String text) {
        super.type(text);
        if (!choices.getLast().text.isEmpty() && choices.size() < Poll.MOST) fill();
    }

    @Override
    boolean key(KeyInput input) {
        Field now = field();
        if (now == null) return false;
        int at = choices.indexOf(now), to = input.isEnter() || input.isDown() || input.key() == GLFW.GLFW_KEY_TAB && !input.hasShift() ? at + 1 : input.isUp() || input.key() == GLFW.GLFW_KEY_TAB ? at - 1 : -9;
        // Once there's nothing in the last one, that's all of them.
        if (input.isEnter() && now.text.isBlank() && at >= 2) send();
        else if (to == -9) return now.key(input);
        else if (to >= -1 && to < choices.size()) go(to == -1 ? title : choices.get(to));
        return true;
    }

    @Override
    boolean touches(Vector2f at) {
        return false;
    }

    @Override
    void slide(float by) {
        scroll.by(by);
    }

    @Override
    void draw(Canvas c) {
        c.back(Canvas.isDark() ? 0xFF1C1C1E : 0xFFF2F2F7);
        float from = Canvas.TOP + 17, wide = Canvas.WIDTH - 8;
        scroll.fit(28 + choices.size() * (ROW + 1.4F) + 20, Canvas.BOTTOM - from);
        c.clip(from - 2, Canvas.BOTTOM);
        float y = from - scroll.at;
        row(c, title, y, wide, Canvas.say("poll_question"));
        y += ROW + 5;
        c.bold(Canvas.say("choices"), LEFT + 2, y, 0.38F, Canvas.SOFT);
        y += 5;
        for (int i = 0; i < choices.size(); i++) {
            Field one = choices.get(i);
            row(c, one, y, wide - (choices.size() > 2 && !one.text.isEmpty() ? 9 : 0), Canvas.say("choice_number", i + 1));
            if (choices.size() > 2 && !one.text.isEmpty()) {
                float middle = y + ROW / 2, x = Canvas.RIGHT - 7.5F;
                boolean lit = c.lit(c.spot(x - 4, middle - 4, 8, 8, () -> drop(one)));
                c.disc(x, middle, 2.6F, lit ? Canvas.RED : Canvas.SOFT);
                c.box(x - 1.3F, middle - 0.25F, 2.6F, 0.5F, 0.25F, Canvas.WHITE);
            }
            y += ROW + 1.4F;
        }
        c.clip();
        int back = Canvas.isDark() ? 0xFF1C1C1E : 0xFFF2F2F7;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, from - Canvas.Y, 0, back, back, back, back & 0xFFFFFF);
        c.boldCentered(Canvas.say("new_poll"), Canvas.MIDDLE, Canvas.TOP + 4.2F, 0.5F, Canvas.INK);
        c.glassMark(Canvas.Mark.CROSS, Canvas.X + 8, Canvas.TOP + 6, 10, phone::back);
        boolean can = all().size() > 1, lit = c.lit(c.spot(Canvas.RIGHT - 14, Canvas.TOP, 12, 12, this::send));
        c.disc(Canvas.RIGHT - 8, Canvas.TOP + 6, 5, !can ? Canvas.GRAY : lit ? Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.2F) : Canvas.BLUE);
        c.mark(Canvas.Mark.SEND, Canvas.RIGHT - 12.4F, Canvas.TOP + 1.6F, 8.8F, can ? Canvas.WHITE : Canvas.SOFT);
    }

    private void drop(Field one) {
        choices.remove(one);
        if (!choices.getLast().text.isEmpty()) fill();
        if (field() == null) go(choices.getLast());
    }

    private void row(Canvas c, Field field, float y, float wide, String hint) {
        c.spot(LEFT, y, wide, ROW, () -> go(field));
        field.draw(c, LEFT, y, wide, ROW, hint, Canvas.isDark() ? 0xFF2C2C2E : Canvas.WHITE);
    }
}
