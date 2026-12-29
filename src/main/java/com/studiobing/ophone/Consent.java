package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/**
 * Asks before something leaves this computer in a way that nobody would expect: whether messages may go to contacts who are somewhere else, over public
 * servers, and once before the first call, as the other player's computer has to know where this one is.
 */
final class Consent {
    private static final float HIGH = 123;
    private final Phone phone;
    private final Pull pull = new Pull();
    private boolean open, calls;
    private @Nullable Runnable then;

    Consent(Phone phone) {
        this.phone = phone;
    }

    /** @param then what waits for it to be turned on */
    void ask(@Nullable Runnable then) {
        this.then = then;
        open = true;
        calls = false;
    }

    /** Before the first call. */
    void calls(Runnable then) {
        ask(then);
        calls = true;
    }

    boolean isOpen() {
        return open;
    }

    /** Going away without an answer is no. */
    boolean close() {
        if (!open) return false;
        answer(false);
        return true;
    }

    private void answer(boolean on) {
        open = false;
        if (calls) phone.look().calls = on;
        else {
            phone.look().invited = true;
            phone.look().anywhere = on;
        }
        phone.settings.changed();
        phone.chats.meet();
        Runnable waits = then;
        then = null;
        if (on && waits != null) waits.run();
    }

    Page.Sheet sheet() {
        return Page.sheet(pull, HIGH, still -> {
            if (!still) close();
        });
    }

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 12);
        if (pull.part < 0.004F) return;
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x66 * pull.part) << 24);
        float top = Canvas.BOTTOM - HIGH;
        c.lower((1 - pull.part) * HIGH, () -> {
            c.box(Canvas.X, top, Canvas.WIDTH, HIGH + 12, 8.5F, Canvas.isDark() ? 0xFF1C1C1E : Canvas.WHITE);
            c.box(Canvas.MIDDLE - 5, top + 1.8F, 10, 1, 0.5F, Canvas.FAINT);
            c.icon(calls ? App.CALLS : App.MESSAGES, Canvas.MIDDLE - 7, top + 7, 14);
            float y = c.lines(Canvas.say(calls ? "calls_first" : "message_anywhere"), top + 25, 0.58F, Canvas.INK) + 5;
            y = calls ? row(c, Canvas.Mark.LINK, "calls_direct", "calls_direct_info", y) : row(c, Canvas.Mark.GLOBE, "anywhere_reach", "anywhere_reach_info", y);
            y = row(c, Canvas.Mark.LOCK, "anywhere_private", calls ? "calls_private_info" : "anywhere_private_info", y);
            if (calls) row(c, Canvas.Mark.MIC, "microphone", "calls_microphone_info", y);
            else row(c, Canvas.Mark.ADD_PERSON, "anywhere_known", "anywhere_known_info", y);
            c.button(Canvas.say(calls ? "continue" : "turn_on"), Canvas.X + 6, Canvas.BOTTOM - 29, Canvas.WIDTH - 12, 12.5F, Canvas.BLUE, () -> answer(true));
            c.link(Canvas.say("not_now"), Canvas.BOTTOM - 12.5F, () -> answer(false));
        });
    }

    private static float row(Canvas c, Canvas.Mark mark, String title, String text, float y) {
        c.mark(mark, Canvas.X + 7, y + 0.6F, 7.4F, Canvas.BLUE);
        c.bold(Canvas.say(title), Canvas.X + 18.5F, y, 0.42F, Canvas.INK);
        float room = Canvas.WIDTH - 18.5F - 6;
        var lines = c.wrap(Canvas.say(text), 0.38F, room);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), Canvas.X + 18.5F, y + 4.6F + i * 4, 0.38F, Canvas.SOFT);
        return y + 4.6F + lines.size() * 4 + 3;
    }
}
