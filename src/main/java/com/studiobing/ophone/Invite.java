package com.studiobing.ophone;

import net.minecraft.client.network.PlayerListEntry;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The sheet for sharing where this player is: first with whom, then for how long. Nothing's shared until that has been chosen too. */
final class Invite {
    private static final float MOST = 122, ROW = 12.4F, HEAD = 21, TIMES = 4 * 11.2F + 16;
    private final Phone phone;
    private final Consumer<String> done;
    private final Pull pull = new Pull();
    private final Page.Scroll scroll = new Page.Scroll();
    private boolean open;
    private @Nullable String who;
    private float high = 80;

    /** @param done gets the name of whoever that was about */
    Invite(Phone phone, Consumer<String> done) {
        this.phone = phone;
        this.done = done;
    }

    /** @param who it's about, or null if that has to be chosen first */
    void open(@Nullable String who) {
        this.who = who;
        scroll.at = 0;
        open = true;
    }

    boolean isOpen() {
        return open;
    }

    boolean close() {
        boolean was = open;
        open = false;
        return was;
    }

    void slide(float by) {
        scroll.by(by);
    }

    Page.@Nullable Sheet sheet(float down) {
        return scroll.at > 0 || down < 0 ? null : Page.sheet(pull, high, still -> open = still);
    }

    /** Contacts, and whoever's here, but only those whose account is known. */
    private List<String> everybody() {
        List<String> all = new ArrayList<>();
        for (Contacts.Contact one : phone.contacts.all()) if (one.uuid != null && !one.blocked) all.add(one.name);
        for (PlayerListEntry one : Chats.others()) {
            String name = one.getProfile().name();
            if (!all.contains(name) && phone.contacts.of(one.getProfile().id()) == null && !phone.contacts.blocks(name) && phone.lines.reaches(name)) all.add(name);
        }
        return all;
    }

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        if (pull.part < 0.004F) return;
        List<String> all = who == null ? everybody() : List.of();
        float needs = who == null ? HEAD + Math.max(1, all.size()) * ROW + 13 : HEAD + TIMES;
        high = Within.of(needs, 60, MOST);
        scroll.fit(needs, high);
        float top = Canvas.BOTTOM - high;
        Sharing.sheet(c, pull.part, high, this::close, () -> {
            c.clip(top + HEAD - 2, Canvas.BOTTOM);
            if (who == null) people(c, all, top + HEAD - scroll.at);
            else durations(c, who, top + HEAD - scroll.at);
            c.clip();
            if (who != null) Contacts.face(c, who, Canvas.X + 5, top + 6, 11);
            else c.bold(c.boldFit(Canvas.say("find.share_mine"), 0.54F, Canvas.WIDTH - 22), Canvas.X + 5, top + 9.2F, 0.54F, Canvas.INK);
            Sharing.head(c, top, who == null ? "" : Contacts.name(who), who == null ? "" : Canvas.say("find.share_mine"), this::close);
        });
    }

    private void people(Canvas c, List<String> all, float y) {
        if (all.isEmpty()) {
            c.centered(Canvas.say("find.no_contacts"), Canvas.MIDDLE, y + 6, 0.46F, Canvas.SOFT);
            return;
        }
        float x = Canvas.X + 3.4F, wide = Canvas.WIDTH - 6.8F, tall = all.size() * ROW;
        c.box(x, y, wide, tall, 5.6F, card());
        for (int i = 0; i < all.size(); i++) {
            String name = all.get(i);
            float at = y + i * ROW;
            if (c.lit(c.spot(x, at, wide, ROW, () -> {
                who = name;
                scroll.at = 0;
            }))) c.part(x, y, wide, tall, 5.6F, x, at, x + wide, at + ROW, Canvas.GRAY);
            Contacts.face(c, name, x + 3, at + 1.9F, 8.6F);
            c.text(c.fit(Contacts.name(name), 0.45F, wide - 24), x + 14.4F, at + ROW / 2 - 3.5F * 0.45F, 0.45F, Canvas.INK);
            c.mark(Canvas.Mark.NEXT, x + wide - 6, at + ROW / 2 - 2, 4, Canvas.FAINT);
            if (i > 0) c.rect(x + 14.4F, at - 0.1F, wide - 14.4F, 0.2F, Canvas.LINE);
        }
    }

    private static int card() {
        return Canvas.isDark() ? 0xFF2C2C2E : 0xFFFFFFFF;
    }

    private void durations(Canvas c, String name, float y) {
        Sharing.card(c, List.of(new Sharing.Row(Canvas.Mark.CLOCK, Canvas.say("find.hour"), () -> share(name, System.currentTimeMillis() + 3_600_000)),
            new Sharing.Row(Canvas.Mark.MOON, Canvas.say("find.day"), () -> share(name, FindMy.endOfDay())),
            new Sharing.Row(Canvas.Mark.REPEAT, Canvas.say("find.always"), () -> share(name, FindMy.FOREVER)),
            new Sharing.Row(Canvas.Mark.PERSON, Canvas.say("find.ask"), () -> over(phone.findmy.ask(name), name, "find.asked"))), y);
    }

    private void share(String name, long until) {
        over(phone.findmy.share(name, until), name, "find.shared");
    }

    private void over(boolean worked, String name, String key) {
        open = false;
        if (!worked) {
            phone.island.tell(Canvas.Mark.CROSS, 0xFFFF453A, Canvas.say("find.cannot"));
            return;
        }
        phone.island.tell(Canvas.Mark.CHECK, 0xFF30D158, Canvas.say(key));
        done.accept(name);
    }
}
