package com.studiobing.ophone;

import com.studiobing.ophone.far.Letter;
import net.minecraft.client.input.KeyInput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Everything about a group: what it's called, who's in it, and the ways to call them or to leave. */
final class GroupView extends MessagesPage.View {
    private static final float FACE = 30, TILE = 14, LINE = 13;
    private final Chats.Talk talk;
    private final Field name = new Field(Letter.Group.TITLE);
    private final Page.Scroll scroll = new Page.Scroll();
    private final Popup popup = new Popup();
    private final Pull question = new Pull();
    private boolean asks, renames;
    private final long[] frame = {0};

    GroupView(MessagesPage page, Chats.Talk talk) {
        super(page);
        this.talk = talk;
        name.set(talk.group.title, false);
    }

    private Group group() {
        return talk.group;
    }

    @Override
    Field field() {
        return name;
    }

    @Override
    boolean key(KeyInput input) {
        if (!name.focused) return false;
        if (!input.isEnter()) return name.key(input);
        named();
        return true;
    }

    private void named() {
        name.focused = renames = false;
        phone.chats.groups.rename(talk, name.text);
        name.set(group().title, false);
    }

    @Override
    boolean back() {
        if (popup.close()) return true;
        if (asks) {
            asks = false;
            return true;
        }
        if (renames) named();
        return false;
    }

    @Override
    void slide(float by) {
        if (!popup.isOpen() && !asks) scroll.by(by);
    }

    @Override
    void draw(Canvas c) {
        float seconds = MessagesPage.seconds(frame);
        // Somewhere else was pressed, which is also a way to be done with it.
        if (renames && !name.focused) named();
        if (!renames && !name.text.equals(group().title)) name.set(group().title, false);
        renames = name.focused;
        question.go(asks, seconds * 15);
        Group group = group();
        boolean in = !group.left;
        c.back(Canvas.GROUND);
        float from = Canvas.TOP + 6 - scroll.at, y = from;
        MessagesPage.avatar(c, talk.name, Canvas.MIDDLE - FACE / 2, y, FACE);
        y += FACE + 3.4F;
        String title = Groups.title(group);
        float size = Math.clamp((Canvas.WIDTH - 10) / Math.max(1, c.boldWidth(title)), 0.46F, 0.68F), at = y;
        c.boldCentered(c.boldFit(title, size, Canvas.WIDTH - 9), Canvas.MIDDLE, y + (0.68F - size) * 4, size, Canvas.INK);
        y += 7;
        c.centered(Canvas.say("talks.count", group.members.size() + (in ? 1 : 0)), Canvas.MIDDLE, y, 0.4F, Canvas.SOFT);
        y += 7;
        if (in) {
            tile(c, Canvas.Mark.CALL, "contact_call", 0, y, () -> phone.call(talk.name, false));
            tile(c, Canvas.Mark.VIDEO, "contact_video", 1, y, () -> phone.call(talk.name));
            y += TILE + 4.4F;
        }

        Rows r = new Rows(c, y);
        if (in) {
            r.tall(Rows.ROW);
            c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, () -> name.focused = true);
            float text = 0.42F, line = r.y + (Rows.ROW - 7 * text) / 2 + 0.1F, wide = c.width(Canvas.say("talks.name")) * text;
            c.text(Canvas.say("talks.name"), Rows.LEFT + 3.6F, line, text, Canvas.INK);
            name.beside(c, Rows.RIGHT - 3.6F, line, Rows.WIDE - wide - 10.5F, 0.4F, Canvas.say("talks.no_name"));
            r.end();
        }
        boolean more = in && group.members.size() < Groups.OTHERS;
        r.tall(group.members.size() * LINE + (more ? LINE : 0));
        y = r.y;
        for (Letter.Member one : group.members) {
            float top = y;
            boolean lit = c.lit(c.spot(Rows.LEFT, top, Rows.WIDE, LINE, () -> press(one, top)));
            if (lit) c.box(Rows.LEFT + 1, top + 1, Rows.WIDE - 2, LINE - 2, Rows.ROUND - 1, Canvas.GRAY);
            Contacts.face(c, one.name(), Rows.LEFT + 2.8F, top + 2, 9);
            c.text(c.fit(Contacts.name(one.name()), 0.44F, Rows.WIDE - 24), Rows.LEFT + 14.5F, top + LINE / 2 - 1.5F, 0.44F, Canvas.INK);
            c.mark(Canvas.Mark.MORE, Rows.RIGHT - 7.6F, top + LINE / 2 - 2.5F, 5, Canvas.FAINT);
            y += LINE;
            if (y < r.y + group.members.size() * LINE - 0.1F || more) c.rect(Rows.LEFT + 14.5F, y - 0.12F, Rows.WIDE - 14.5F, 0.24F, Canvas.LINE);
        }
        if (more) {
            float top = y;
            boolean lit = c.lit(c.spot(Rows.LEFT, top, Rows.WIDE, LINE, () -> page.add(talk)));
            if (lit) c.box(Rows.LEFT + 1, top + 1, Rows.WIDE - 2, LINE - 2, Rows.ROUND - 1, Canvas.GRAY);
            c.disc(Rows.LEFT + 7.3F, top + LINE / 2, 4.5F, Canvas.FILL);
            c.mark(Canvas.Mark.PLUS, Rows.LEFT + 4.8F, top + LINE / 2 - 2.5F, 5, Canvas.BLUE);
            c.text(Canvas.say("talks.add"), Rows.LEFT + 14.5F, top + LINE / 2 - 1.5F, 0.44F, Canvas.BLUE);
        }
        r.end();
        if (in) {
            r.card(1).toggle(null, 0, Canvas.say("hide_alerts"), talk.muted, () -> phone.chats.mute(talk)).end();
            r.card(1).act(Canvas.say("talks.leave"), Canvas.RED, () -> asks = true).end();
        }
        scroll.fit(r.y - from + Pose.HOME + 4, Canvas.BOTTOM - Canvas.TOP - 6);

        int ground = Canvas.GROUND;
        if (scroll.at > 0) c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.LIST - Canvas.Y + 3, 0, ground, ground, ground, ground, ground & 0xFFFFFF);
        if (at < Canvas.TOP + 1) c.boldCentered(c.boldFit(title, 0.46F, Canvas.WIDTH - 38), Canvas.MIDDLE, Canvas.TOP + 4, 0.46F, Canvas.INK);
        c.titleButton(Canvas.Mark.BACK, false, phone::back);
        popup.draw(c, seconds, true);
        Sheets.choose(c, question.part, Canvas.say("talks.leave_info"), () -> asks = false, List.of(new Sheets.Choice(Canvas.say("talks.leave"), Canvas.RED, () -> {
            asks = false;
            if (phone.calls.busy() && phone.calls.name().equals(talk.name)) phone.calls.hangUp();
            phone.chats.groups.leave(talk);
            phone.back();
        })));
    }

    private void press(Letter.Member who, float y) {
        List<Popup.Choice> all = new ArrayList<>();
        all.add(new Popup.Choice(Canvas.Mark.PERSON_CIRCLE, "talks.show", () -> phone.chats.contacts.show(who.name())));
        all.add(new Popup.Choice(Canvas.Mark.CHAT, "message", () -> page.show(who.name())));
        if (!group().left && group().members.size() > 1) all.add(new Popup.Choice(Canvas.Mark.CROSS, "talks.remove", true, () -> phone.chats.groups.remove(talk, who)));
        boolean above = y > 90;
        popup.open(Rows.RIGHT, above ? y + 1 : y + LINE - 1, above, all);
    }

    private static void tile(Canvas c, Canvas.Mark mark, String key, int at, float y, Runnable action) {
        float gap = 2.4F, wide = (Rows.WIDE - gap) / 2, x = Rows.LEFT + at * (wide + gap);
        boolean lit = c.lit(c.spot(x, y, wide, TILE, action));
        c.box(x, y, wide, TILE, 5, lit ? Canvas.GRAY : Canvas.CARD);
        c.mark(mark, x + wide / 2 - 3, y + 2.1F, 6, Canvas.BLUE);
        c.centered(Canvas.say(key), x + wide / 2, y + 9.4F, 0.33F, Canvas.BLUE);
    }
}
