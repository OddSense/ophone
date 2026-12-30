package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Sends a post to conversations, any number of them at once. */
final class ShareSheet {
    private static final float HIGH = 100, TOP = Canvas.BOTTOM - HIGH, HEAD = TOP + 13, TALL = 20, FACE = 12.5F, BUTTON = 12;
    private static final int ACROSS = 4;
    private final CubitPage page;
    private final Phone phone;
    private final Page.Scroll scroll = new Page.Scroll();
    private final Pull pull = new Pull();
    private final Set<String> chosen = new LinkedHashSet<>();
    private List<String> all = List.of();
    private @Nullable Bit post;
    private boolean open;

    ShareSheet(CubitPage page) {
        this.page = page;
        phone = page.phone;
    }

    /** Everybody with a conversation, the last one first, and then the other contacts. */
    void open(Bit post) {
        this.post = post;
        Set<String> names = new LinkedHashSet<>();
        for (Chats.Talk talk : phone.chats.all()) if (!talk.stranger() && (talk.group == null || !talk.group.left)) names.add(talk.name);
        for (Contacts.Contact one : phone.contacts.all()) if (!one.blocked) names.add(one.name);
        all = new ArrayList<>(names);
        chosen.clear();
        scroll.at = 0;
        open = true;
    }

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
    }

    boolean back() {
        boolean was = open;
        open = false;
        return was;
    }

    void slide(float by) {
        scroll.by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (from.y >= HEAD && (scroll.at > 0 || down < 0)) return null;
        return Page.sheet(pull, HIGH, still -> open = still);
    }

    private void send() {
        if (post == null) return;
        String link = page.feed.link(post);
        for (String name : chosen) phone.chats.send(phone.chats.talk(name), link, null);
        close();
    }

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        Sheets.draw(c, pull.part, TOP, this::close, () -> {
            boolean send = !chosen.isEmpty();
            float bottom = send ? Canvas.BOTTOM - BUTTON - 7 : Canvas.BOTTOM, wide = (Canvas.WIDTH - 6) / ACROSS;
            scroll.fit((all.size() + ACROSS - 1) / ACROSS * TALL + (send ? 3 : Pose.HOME), bottom - HEAD);
            c.clip(HEAD, bottom);
            for (int i = 0; i < all.size(); i++) {
                String name = all.get(i);
                float x = Canvas.X + 3 + i % ACROSS * wide, y = HEAD + i / ACROSS * TALL - scroll.at, middle = x + wide / 2;
                if (y + TALL < HEAD || y > bottom) continue;
                boolean on = chosen.contains(name), lit = c.lit(c.spot(x, y, wide, TALL, () -> {
                    if (!chosen.remove(name)) chosen.add(name);
                }));
                if (on) c.disc(middle, y + 1 + FACE / 2, FACE / 2 + 0.9F, CubitPage.COLOR);
                MessagesPage.avatar(c, name, middle - FACE / 2, y + 1, FACE);
                if (lit) c.disc(middle, y + 1 + FACE / 2, FACE / 2, 0x26FFFFFF);
                if (on) {
                    c.disc(middle + 4.6F, y + 11, 2.9F, CubitPage.COLOR);
                    c.mark(Canvas.Mark.CHECK, middle + 2.8F, y + 9.2F, 3.6F, Canvas.WHITE);
                }
                c.centered(c.fit(MessagesPage.title(name), 0.32F, wide - 1), middle, y + FACE + 2.8F, 0.32F, Canvas.INK);
            }
            c.clip();
            c.box(Canvas.MIDDLE - 5, TOP + 1.8F, 10, 1, 0.5F, Canvas.FAINT);
            c.boldCentered(Canvas.say("share"), Canvas.MIDDLE, TOP + 5.4F, 0.48F, Canvas.INK);
            if (send) c.button(Canvas.say("cubit.send"), Canvas.X + 5, Canvas.BOTTOM - BUTTON - 5, Canvas.WIDTH - 10, BUTTON, CubitPage.COLOR, this::send);
        });
    }
}
