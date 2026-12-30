package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** All conversations: the pinned ones as large circles, and the others below them by who wrote last. */
final class TalkList extends MessagesPage.View {
    private static final float ROW = 19.5F, LEFT = Canvas.X + 21, BAR = Canvas.END - 13, PILL = 11, PIN = 29, PINNED = 17, REVEAL = 27;
    private static final int ACROSS = 3, HOLD = 420, FOUND = 30;
    /** The way to everybody with a phone, above all conversations. */
    private static final float BROWSE = 14;

    private enum Filter {
        ALL("app.messages", Canvas.Mark.CHAT), UNREAD("unread", Canvas.Mark.MAIL), UNKNOWN("unknown_senders", Canvas.Mark.PERSON_CIRCLE);

        final String key;
        final Canvas.Mark mark;

        Filter(String key, Canvas.Mark mark) {
            this.key = key;
            this.mark = mark;
        }
    }

    /** One of them, where it is, and the line that was looked for. */
    private record Place(Chats.Talk talk, Chats.@Nullable Line line, float x, float y, float wide, float high) {
        boolean has(Vector2f at) {
            return at.x >= x && at.x < x + wide && at.y >= y && at.y < y + high;
        }
    }

    private final Page.Scroll scroll = new Page.Scroll();
    private final Field search = new Field(40);
    private final Popup popup = new Popup();
    private final List<Place> places = new ArrayList<>();
    private final long[] frame = {0};
    /** Where the way to all players is, or far away. */
    private float browse = -999;
    private Filter filter = Filter.ALL;

    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean down, along, across;
    private long since;
    /** A row that's pushed to the side to show what can be done with it, and how far. */
    private Chats.@Nullable Talk swiped;
    private float slid;

    TalkList(MessagesPage page) {
        super(page);
    }

    void rest() {
        search.set("", false);
        search.focused = false;
        popup.close();
        swiped = null;
        slid = 0;
        down = false;
        filter = Filter.ALL;
    }

    @Override
    Field field() {
        return search;
    }

    @Override
    boolean key(KeyInput input) {
        if (!search.focused) return false;
        if (input.isEnter()) search.focused = false;
        else search.key(input);
        scroll.at = 0;
        return true;
    }

    @Override
    boolean back() {
        if (popup.close()) return true;
        if (swiped != null) {
            swiped = null;
            return true;
        }
        if (search.focused || !search.text.isEmpty()) {
            search.set("", false);
            search.focused = false;
            return true;
        }
        if (filter == Filter.ALL) return false;
        filter = Filter.ALL;
        scroll.at = 0;
        return true;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        return !popup.isOpen() && at.y >= Canvas.LARGE && at.y < BAR;
    }

    private @Nullable Place place(Vector2f at) {
        for (Place place : places) if (place.has(at)) return place;
        return null;
    }

    @Override
    void down(Vector2f at) {
        down = true;
        along = across = false;
        start.set(at);
        last.set(at);
        since = Util.getMeasuringTimeMs();
    }

    @Override
    void drag(Vector2f at) {
        if (!down) return;
        if (!along && !across && at.distance(start) > 2.5F) {
            Place place = place(start);
            // Only rows can be pushed, not the circles.
            across = Math.abs(at.x - start.x) > Math.abs(at.y - start.y) && place != null && place.wide > PIN && filter != Filter.UNKNOWN && place.line == null;
            along = !across;
            if (across && swiped != place.talk) {
                swiped = place.talk;
                slid = 0;
            }
        }
        if (along) slide(last.y - at.y);
        else if (across) slid = Math.clamp(slid + at.x - last.x, -Canvas.WIDTH, REVEAL * 1.3F);
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (!down) return;
        down = false;
        if (across) {
            // All the way is the same as pressing it.
            if (slid < -Canvas.WIDTH * 0.6F && !swiped.everyone()) ask(swiped, at.y);
            else if (Math.abs(slid) < REVEAL * 0.4F) swiped = null;
            else slid = slid < 0 ? -REVEAL : REVEAL;
            return;
        }
        if (along) return;
        search.focused = false;
        Place place = place(at);
        if (swiped == null && browses(at) && browses(start)) {
            page.browse();
            return;
        }
        if (swiped != null) {
            Chats.Talk talk = swiped;
            if (place != null && place.talk == talk && (slid < 0 ? at.x > Canvas.RIGHT + slid : at.x < Canvas.X + slid)) {
                boolean outer = slid < 0 ? at.x > Canvas.RIGHT - REVEAL / 2 : at.x < Canvas.X + REVEAL / 2;
                if (slid < 0 && outer) ask(talk, at.y);
                else if (slid < 0) phone.chats.mute(talk);
                else if (outer) phone.chats.mark(talk);
                else phone.chats.pin(talk);
                if (slid < 0 && outer) return;
            }
            swiped = null;
        } else if (place != null) {
            if (place.line == null) page.show(place.talk);
            else page.show(place.talk, place.line);
        }
    }

    private boolean browses(Vector2f at) {
        return at.y >= Math.max(browse, Canvas.LARGE) && at.y < Math.min(browse + BROWSE, BAR);
    }

    /** Whether it should really go. */
    private void ask(Chats.Talk talk, float y) {
        swiped = null;
        popup.open(Canvas.RIGHT - 3, y > 100 ? y - 4 : y + 4, y > 100, List.of(new Popup.Choice(Canvas.Mark.TRASH, "delete_talk", true, () -> phone.chats.delete(talk))));
    }

    /** The same as a row has at its sides, for the circles too. */
    private void hold(Place place) {
        down = false;
        Chats.Talk talk = place.talk;
        List<Popup.Choice> all = new ArrayList<>();
        if (!talk.stranger()) {
            all.add(new Popup.Choice(Canvas.Mark.TACK, talk.pinned ? "unpin" : "pin", () -> phone.chats.pin(talk)));
            all.add(new Popup.Choice(Canvas.Mark.MAIL, talk.unread > 0 ? "mark_read" : "mark_unread", () -> phone.chats.mark(talk)));
            all.add(new Popup.Choice(talk.muted ? Canvas.Mark.BELL : Canvas.Mark.BELL_OFF, talk.muted ? "show_alerts" : "hide_alerts", () -> phone.chats.mute(talk)));
        }
        if (!talk.lines.isEmpty()) all.add(new Popup.Choice(Canvas.Mark.TRASH, "delete", true, () -> phone.chats.delete(talk)));
        boolean above = place.y + place.high + Popup.high(all.size()) > BAR;
        popup.open(start.x > Canvas.MIDDLE ? Canvas.RIGHT - 5 : Canvas.X + 5, above ? place.y : place.y + place.high, above, all);
    }

    @Override
    void slide(float by) {
        if (!popup.isOpen()) scroll.by(by);
    }

    // ---------------------------------------------------------------- how it looks

    @Override
    void draw(Canvas c) {
        float seconds = MessagesPage.seconds(frame);
        c.back();
        places.clear();
        browse = -999;
        if (down && !along && !across && swiped == null && Util.getMeasuringTimeMs() - since > HOLD) {
            Place place = held;
            if (place != null) hold(place);
        }
        c.clip(Canvas.LARGE, Canvas.BOTTOM);
        float from = Canvas.LARGE - scroll.at, y = from;
        String wanted = search.text.strip();
        if (!wanted.isEmpty()) y = found(c, wanted.toLowerCase(Locale.ROOT), y);
        else {
            List<Chats.Talk> all = new ArrayList<>(filter == Filter.UNKNOWN ? phone.chats.strangers() : phone.chats.all());
            if (filter == Filter.UNREAD) all.removeIf(talk -> talk.unread == 0);
            if (filter == Filter.ALL) y = pinned(c, all, players(c, y));
            for (Chats.Talk talk : all) {
                row(c, talk, null, y);
                y += ROW;
            }
            if (all.isEmpty() && y == from + (filter == Filter.ALL ? BROWSE : 0)) c.lines(Canvas.say("no_messages"), 80, 0.55F, Canvas.SOFT);
        }
        scroll.fit(y - from + Canvas.BOTTOM - BAR + 3, Canvas.BOTTOM - Canvas.LARGE);
        c.clip();
        held = down ? place(start) : null;

        int clear = Canvas.BACK & 0xFFFFFF;
        c.fade(Canvas.X, BAR - 6, Canvas.WIDTH, Canvas.BOTTOM - BAR + 6, 0, clear, Canvas.mix(clear, Canvas.BACK, 0.8F), Canvas.BACK, Canvas.BACK);
        if (filter == Filter.ALL) c.large(Canvas.say("app.messages"));
        else {
            c.rect(Canvas.X, Canvas.TOP, Canvas.WIDTH, Canvas.LARGE - Canvas.TOP, Canvas.BACK);
            c.boldCentered(Canvas.say(filter.key), Canvas.MIDDLE, Canvas.TOP + 3.8F, 0.46F, Canvas.INK);
            c.titleButton(Canvas.Mark.BACK, false, phone::back);
        }
        c.titleButton(Canvas.Mark.FILTER, true, this::filters);
        if (filter == Filter.ALL && !phone.look().unknownMessages && phone.chats.strangers().stream().anyMatch(talk -> talk.unread > 0)) c.disc(Canvas.RIGHT - 4.3F, Canvas.TOP + 1.9F, 1.5F, Canvas.BLUE);
        float left = Canvas.X + 4, wide = Canvas.WIDTH - 8 - PILL - 2;
        c.spot(left - 1, BAR, wide + 1, PILL + 2, () -> search.focused = true);
        c.glass(left, BAR + 0.5F, wide, PILL, PILL / 2, Canvas.bar(false));
        c.mark(Canvas.Mark.SEARCH, left + 3.5F, BAR + 3.3F, 5.4F, Canvas.INK);
        search.draw(c, left + 7, BAR + 0.5F, wide - (search.text.isEmpty() ? 8 : 15), PILL, Canvas.say("search"), 0);
        if (!search.text.isEmpty()) {
            boolean lit = c.lit(c.spot(left + wide - 10, BAR, 10, PILL + 2, () -> search.set("", false)));
            c.disc(left + wide - 5.5F, BAR + 6, 2.5F, lit ? Canvas.INK : Canvas.SOFT);
            c.mark(Canvas.Mark.CROSS, left + wide - 6.9F, BAR + 4.6F, 2.8F, Canvas.BACK);
        }
        c.glassMark(Canvas.Mark.WRITE, Canvas.RIGHT - 4 - PILL / 2, BAR + 0.5F + PILL / 2, PILL, page::write);
        popup.draw(c, seconds, true);
    }

    private @Nullable Place held;

    private void filters() {
        List<Popup.Choice> all = new ArrayList<>();
        for (Filter one : Filter.values()) all.add(new Popup.Choice(one == filter ? Canvas.Mark.CHECK : one.mark, one.key, () -> {
            filter = one;
            scroll.at = 0;
        }));
        popup.open(Canvas.RIGHT - 3, Canvas.TOP + 12, false, all);
    }

    private float players(Canvas c, float y) {
        browse = y;
        int count = phone.roster.all().size();
        boolean lit = c.mouse != null && !popup.isOpen() && c.mouse.x >= Canvas.X && c.mouse.x < Canvas.RIGHT && browses(c.mouse);
        if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, BROWSE, Canvas.isDark() ? 0xFF1C1C1E : 0xFFF0F0F3);
        c.fade(Canvas.X + 7.4F, y + 2, 10, 10, 5, 0xFF4DA3FF, Canvas.BLUE);
        c.mark(Canvas.Mark.PEOPLE, Canvas.X + 8.8F, y + 3.4F, 7.2F, Canvas.WHITE);
        c.tight(count < 2 ? Canvas.say("browse_players") : Canvas.say("browse_all", count), LEFT, y + 5.3F, 0.46F, Canvas.RIGHT - 8 - LEFT, Canvas.INK);
        c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - 6.1F, y + 5.3F, 3.4F, Canvas.FAINT);
        c.rect(LEFT, y + BROWSE - 0.2F, Canvas.RIGHT - LEFT, 0.2F, Canvas.LINE);
        return y + BROWSE;
    }

    /** Takes the pinned ones out of the others. */
    private float pinned(Canvas c, List<Chats.Talk> all, float y) {
        List<Chats.Talk> pins = all.stream().filter(talk -> talk.pinned).toList();
        if (pins.isEmpty()) return y;
        // What somebody has said last is above their picture.
        y += 3;
        all.removeAll(pins);
        float part = Canvas.WIDTH / (float) ACROSS;
        for (int i = 0; i < pins.size(); i++) {
            Chats.Talk talk = pins.get(i);
            int row = i / ACROSS, count = Math.min(ACROSS, pins.size() - row * ACROSS);
            // What isn't a full row is in the middle.
            float middle = Canvas.MIDDLE + (i % ACROSS - (count - 1) / 2F) * part, top = y + 1 + row * PIN;
            places.add(new Place(talk, null, middle - part / 2, top, part, PIN));
            MessagesPage.avatar(c, talk.name, middle - PINNED / 2F, top + 1, PINNED);
            String name = c.fit(MessagesPage.title(talk.name), 0.37F, part - 6);
            float wide = c.width(name) * 0.37F, x = middle - wide / 2 + (talk.unread > 0 ? 1.8F : 0);
            if (talk.unread > 0) c.disc(x - 2.6F, top + 21.8F, 1.3F, Canvas.BLUE);
            c.text(name, x, top + 20.5F, 0.37F, talk.unread > 0 ? Canvas.INK : Canvas.SOFT);
            if (talk.unread > 0 && !talk.lines.isEmpty() && !talk.lines.getLast().mine) said(c, talk, middle, top);
        }
        return y + (pins.size() + ACROSS - 1) / ACROSS * PIN + 1;
    }

    /** What somebody new wrote is in a small bubble at their picture. */
    private void said(Canvas c, Chats.Talk talk, float middle, float top) {
        String text = c.fit(Chats.words(talk.lines.getLast()), 0.33F, 17);
        float wide = c.width(text) * 0.33F + 4;
        c.box(middle - wide / 2 - 0.4F, top - 1.2F, wide + 0.8F, 6.4F, 3.2F, Canvas.BACK);
        c.box(middle - wide / 2, top - 0.8F, wide, 5.6F, 2.8F, Bubbles.theirs());
        c.text(text, middle - wide / 2 + 2, top + 0.85F, 0.33F, Canvas.INK);
    }

    private float found(Canvas c, String wanted, float y) {
        int count = 0;
        List<Chats.Talk> all = phone.chats.all();
        for (Chats.Talk talk : all) {
            if (!MessagesPage.title(talk.name).toLowerCase(Locale.ROOT).contains(wanted) && !talk.name.toLowerCase(Locale.ROOT).contains(wanted)) continue;
            row(c, talk, null, y);
            y += ROW;
            count++;
        }
        for (Chats.Talk talk : all) {
            for (Chats.Line line : talk.lines.reversed()) {
                if (line.note || line.text.isEmpty() || count >= FOUND || !line.text.toLowerCase(Locale.ROOT).contains(wanted)) continue;
                row(c, talk, line, y);
                y += ROW;
                count++;
            }
        }
        if (count == 0) c.lines(Canvas.say("no_results"), 80, 0.55F, Canvas.SOFT);
        return y;
    }

    /** @param line what was found, or null for the newest one */
    private void row(Canvas c, Chats.Talk talk, Chats.@Nullable Line line, float y) {
        if (y > Canvas.BOTTOM || y + ROW < Canvas.LARGE) return;
        places.add(new Place(talk, line, Canvas.X, y, Canvas.WIDTH, ROW));
        float by = 0;
        if (talk == swiped && line == null) {
            by = slid;
            behind(c, talk, y);
        }
        boolean lit = by == 0 && c.mouse != null && !popup.isOpen() && c.mouse.x >= Canvas.X && c.mouse.x < Canvas.RIGHT && c.mouse.y >= Math.max(y, Canvas.LARGE) && c.mouse.y < Math.min(y + ROW, BAR);
        if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, ROW, Canvas.isDark() ? 0xFF1C1C1E : 0xFFF0F0F3);
        else if (by != 0) c.box(Canvas.X + by, y, Canvas.WIDTH, ROW, 5, Canvas.BACK);
        if (by != 0) c.sides(Canvas.X + Math.max(0, by), Canvas.RIGHT + Math.min(0, by));
        float name = 0.46F, small = 0.38F, left = LEFT + by, right = Canvas.RIGHT - 3.5F + by, wide = right - left;
        if (talk.unread > 0) c.disc(Canvas.X + 3.2F + by, y + ROW / 2 - 0.3F, 1.5F, Canvas.BLUE);
        MessagesPage.avatar(c, talk.name, Canvas.X + 6.2F + by, y + 3.4F, 12.4F);
        Chats.Line shown = line != null ? line : talk.lines.isEmpty() ? null : talk.lines.getLast();
        float end = right;
        if (shown != null) {
            c.mark(Canvas.Mark.NEXT, end - 2.6F, y + 3.1F, 3.4F, Canvas.FAINT);
            end -= 3.4F;
            String when = Canvas.when(shown.time);
            c.right(when, end, y + 3.2F, 0.36F, Canvas.SOFT);
            end -= c.width(when) * 0.36F + 2;
        }
        if (talk.muted) {
            c.mark(Canvas.Mark.BELL_OFF, end - 3.4F, y + 3, 3.4F, Canvas.SOFT);
            end -= 4.6F;
        }
        c.bold(c.boldFit(MessagesPage.title(talk.name), name, end - left - 1), left, y + 2.9F, name, Canvas.INK);
        String text = shown == null ? Canvas.say("no_messages") : talk.many() && !shown.mine && !shown.note ? ContactsLink.title(shown.from) + ": " + Chats.words(shown) : Chats.words(shown);
        List<OrderedText> rows = c.wrap(text.length() > 160 ? text.substring(0, 160) : text, small, wide - 2);
        if (!rows.isEmpty()) c.text(rows.getFirst(), left, y + 8.5F, small, Canvas.SOFT);
        if (rows.size() == 2) c.text(rows.get(1), left, y + 12.6F, small, Canvas.SOFT);
        else if (rows.size() > 2) c.text(c.fit(Canvas.plain(rows.get(1)) + " " + Canvas.plain(rows.get(2)), small, wide - 2), left, y + 12.6F, small, Canvas.SOFT);
        c.rect(left, y + ROW - 0.2F, Canvas.RIGHT - LEFT, 0.2F, Canvas.LINE);
        if (by != 0) c.sides(Canvas.X, Canvas.RIGHT);
    }

    /** Two round buttons on the side that it's pushed away from. */
    private void behind(Canvas c, Chats.Talk talk, float y) {
        float room = Math.abs(slid), part = Math.min(1, room / REVEAL), middle = y + ROW / 2;
        boolean left = slid > 0;
        for (int i = 0; i < 2; i++) {
            boolean outer = i == 0;
            float x = (outer ? 7.5F : 20) * part, size = 5.4F * part;
            int color;
            Canvas.Mark mark;
            if (left) {
                color = outer ? Canvas.BLUE : Canvas.ORANGE;
                mark = outer ? Canvas.Mark.MAIL : Canvas.Mark.TACK;
            } else {
                color = outer ? Canvas.RED : Canvas.PURPLE;
                mark = outer ? Canvas.Mark.TRASH : talk.muted ? Canvas.Mark.BELL : Canvas.Mark.BELL_OFF;
            }
            float at = left ? Canvas.X + x : Canvas.RIGHT - x;
            // Pushed further, the one at the end gets longer.
            float more = outer ? Math.max(0, room - REVEAL) : 0;
            c.box(left ? at - size : at - size - more, middle - size, size * 2 + more, size * 2, size, color);
            if (part > 0.4F) c.mark(mark, at - 2.9F * part - (left ? 0 : more), middle - 2.9F * part, 5.8F * part, Canvas.WHITE);
        }
    }
}
