package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

/**
 * Asks before something leaves this computer in a way that nobody would expect: whether messages may go to contacts who are somewhere else, over public
 * servers, whether everybody can find this player there, and once before the first call, as the other player's computer has to know where this one is.
 */
final class Consent {
    private static final float HIGH = 123;
    private final Phone phone;
    private final Pull pull = new Pull();
    private boolean open;
    private Kind kind = Kind.ANYWHERE;
    /** Whether the call is with somebody who isn't a contact. */
    private boolean strange;

    private enum Kind { ANYWHERE, LIST, CALLS, UNKNOWN, PHOTO }

    private @Nullable Runnable then;

    Consent(Phone phone) {
        this.phone = phone;
    }

    /** @param then what waits for it to be turned on */
    void ask(@Nullable Runnable then) {
        ask(Kind.ANYWHERE, then);
    }

    private void ask(Kind kind, @Nullable Runnable then) {
        this.kind = kind;
        this.then = then;
        open = true;
    }

    /** For whoever has said yes to messages from anywhere before there was a list of all players. */
    void list() {
        ask(Kind.LIST, null);
    }

    /** For whoever has chosen a picture of themselves before others could see it. */
    void photo() {
        ask(Kind.PHOTO, null);
    }

    /**
     * @param first   whether it's the first call of all
     * @param strange whether it's with somebody who isn't a contact
     */
    void calls(boolean first, boolean strange, Runnable then) {
        ask(first ? Kind.CALLS : Kind.UNKNOWN, then);
        this.strange = strange;
    }

    boolean isOpen() {
        return open;
    }

    /** Going away without an answer is no. Only the list and the picture ask again another time. */
    boolean close() {
        if (!open) return false;
        if (kind == Kind.LIST || kind == Kind.PHOTO) open = false;
        else answer(false);
        return true;
    }

    private void answer(boolean on) {
        open = false;
        Look look = phone.look();
        switch (kind) {
            case ANYWHERE -> {
                look.invited = true;
                look.anywhere = on;
                look.toldListed |= on;
            }
            case LIST -> {
                look.toldListed = true;
                look.listed = on;
            }
            case CALLS -> {
                look.calls = on;
                look.callsUnknown |= on && strange;
            }
            case UNKNOWN -> look.callsUnknown = on;
            case PHOTO -> {
                // There's no picture that others don't see, so without that it goes.
                if (!on) phone.contacts.photo(phone.contacts.me(), null);
                phone.profiles.show();
            }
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
            boolean calls = kind == Kind.CALLS || kind == Kind.UNKNOWN;
            if (kind == Kind.PHOTO) phone.contacts.faces.portrait(c, phone.contacts.me(), Canvas.MIDDLE - 8, top + 6, 16);
            else c.icon(calls ? App.CALLS : App.MESSAGES, Canvas.MIDDLE - 7, top + 7, 14);
            float y = c.lines(Canvas.say(switch (kind) {
                case ANYWHERE -> "message_anywhere";
                case LIST -> "player_list";
                case CALLS -> "calls_first";
                case UNKNOWN -> "not_contact";
                case PHOTO -> "share_photo_ask";
            }), top + 25, 0.58F, Canvas.INK) + 5;
            switch (kind) {
                case ANYWHERE -> {
                    y = row(c, Canvas.Mark.GLOBE, "anywhere_reach", "anywhere_reach_info", y);
                    y = row(c, Canvas.Mark.LOCK, "anywhere_private", "anywhere_private_info", y);
                    row(c, Canvas.Mark.PEOPLE, "player_list", "player_list_info", y);
                }
                case LIST -> {
                    y = row(c, Canvas.Mark.PEOPLE, "list_everyone", "list_everyone_info", y);
                    y = row(c, Canvas.Mark.CHAT, "list_open", "list_open_info", y);
                    row(c, Canvas.Mark.BELL, "app.settings", "list_settings_info", y);
                }
                case PHOTO -> row(c, Canvas.Mark.PEOPLE, "list_everyone", "share_photo_info", y);
                default -> {
                    y = row(c, Canvas.Mark.LINK, "calls_direct", "calls_direct_info", y);
                    y = row(c, Canvas.Mark.LOCK, "anywhere_private", "calls_private_info", y);
                    if (kind == Kind.CALLS) row(c, Canvas.Mark.MIC, "microphone", "calls_microphone_info", y);
                }
            }
            c.button(Canvas.say(kind == Kind.ANYWHERE ? "turn_on" : kind == Kind.PHOTO ? "share" : "continue"), Canvas.X + 6, Canvas.BOTTOM - 29, Canvas.WIDTH - 12, 12.5F, Canvas.BLUE, () -> answer(true));
            c.link(Canvas.say(kind == Kind.LIST ? "stay_hidden" : kind == Kind.PHOTO ? "remove_photo" : "not_now"), Canvas.BOTTOM - 12.5F, () -> answer(false));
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
