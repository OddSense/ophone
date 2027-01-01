package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.List;

/** Emergency SOS in Settings. Before anybody is chosen there's nothing else to set, as nothing could be called. */
final class SosView {
    private static final int RED = 0xFFFF3B30;
    private final Phone phone;
    private final Runnable open;
    /** The server or world whose contacts are being chosen, or null for all that have none of their own. */
    private @Nullable String place;

    /** @param open goes to the page with the contacts */
    SosView(Phone phone, Runnable open) {
        this.phone = phone;
        this.open = open;
    }

    String title() {
        return place == null ? Canvas.say("sos.default") : phone.sos.title(place);
    }

    private Runnable set(Runnable what) {
        return () -> {
            what.run();
            phone.settings.changed();
        };
    }

    void draw(Rows r) {
        Look look = phone.look();
        String here = phone.sos.here();
        List<String> others = phone.sos.places();
        r.head(Canvas.say("sos.contacts")).card(here == null ? 1 : 2);
        if (here != null) place(r, here);
        place(r, null);
        r.end();
        under(r, "sos.info");
        if (!others.isEmpty()) {
            r.head(Canvas.say("sos.other_places")).card(others.size());
            for (String one : others) place(r, one);
            r.end();
        }
        if (phone.sos.anybody()) {
            r.card(1).toggle(Canvas.Mark.LOCK, 0xFF8E8E93, Canvas.say("sos.hold_to"), look.sosHold, set(() -> look.sosHold = !look.sosHold)).end();
            under(r, "sos.hold_info");
            r.card(look.sosLow ? 2 : 1).toggle(Canvas.Mark.HEART, RED, Canvas.say("sos.auto"), look.sosLow, set(() -> look.sosLow = !look.sosLow));
            if (look.sosLow) hearts(r, look);
            r.end();
            under(r, "sos.auto_info");
            r.card(1).toggle(Canvas.Mark.CHAT, 0xFF34C759, Canvas.say("sos.others"), look.sosTexts, set(() -> look.sosTexts = !look.sosTexts)).end();
            under(r, "sos.others_info");
        }
        r.card(1).toggle(Canvas.Mark.BELL, RED, Canvas.say("sos.alerts"), look.sosAlerts, set(() -> look.sosAlerts = !look.sosAlerts)).end();
        under(r, "sos.alerts_info");
    }

    /** Closer to its card than the next one is. */
    private static void under(Rows r, String key) {
        r.y -= 3.4F;
        r.foot(Canvas.say(key));
        r.y += 1.6F;
    }

    /** A server or a world, with how many are called there. */
    private void place(Rows r, @Nullable String which) {
        int count = phone.sos.chosen(which).size();
        String value = which != null && !phone.sos.own(which) ? Canvas.say("sos.default") : count == 0 ? Canvas.say("sos.none") : String.valueOf(count);
        boolean server = which != null && which.startsWith("server_");
        r.more(which == null ? Canvas.Mark.PEOPLE : server ? Canvas.Mark.GLOBE : Canvas.Mark.CUBE, which == null ? RED : server ? 0xFF0A84FF : 0xFF34C759, which == null ? Canvas.say("sos.default") : phone.sos.title(which), value, () -> {
            place = which;
            open.run();
        });
    }

    /** Who's called in one of them. */
    void contacts(Rows r) {
        String on = place;
        boolean own = phone.sos.own(on);
        if (on != null) r.card(1).check(Canvas.say("sos.use_default"), !own, () -> phone.sos.usual(on)).end();
        List<Contacts.Contact> all = phone.contacts.all().stream().filter(one -> one.uuid != null && !one.blocked).toList();
        if (all.isEmpty()) r.card(1).act(Canvas.say("sos.add"), Canvas.BLUE, () -> phone.open(App.CONTACTS)).end();
        else {
            r.head(Canvas.say("sos.contacts")).card(all.size());
            for (int i = 0; i < all.size(); i++) person(r, all.get(i), i == all.size() - 1, on == null || own);
            r.end();
        }
        under(r, on == null ? "sos.default_info" : "sos.place_info");
    }

    private void person(Rows r, Contacts.Contact one, boolean last, boolean own) {
        Canvas c = r.c;
        float y = r.y, x = Rows.LEFT + 12.8F;
        boolean on = phone.sos.chosen(place).contains(one);
        c.spot(Rows.LEFT, y, Rows.WIDE, Rows.ROW, () -> phone.sos.choose(place, one));
        phone.contacts.faces.portrait(c, one, Rows.LEFT + 2.4F, y + 1.7F, 8.2F);
        c.text(c.fit(one.title(), 0.42F, Rows.RIGHT - x - 11), x, y + Rows.ROW / 2 - 3.5F * 0.42F, 0.42F, Canvas.INK);
        if (on) c.mark(Canvas.Mark.CHECK, Rows.RIGHT - 8, y + (Rows.ROW - 5) / 2, 5, own ? Canvas.BLUE : Canvas.FAINT);
        r.skip();
        if (!last) c.rect(x, r.y - 0.12F, Rows.RIGHT - x, 0.24F, Canvas.LINE);
    }

    /** How few there have to be, with a button on each side of the number. */
    private void hearts(Rows r, Look look) {
        Canvas c = r.c;
        float y = r.y + Rows.ROW / 2, right = Rows.RIGHT - 3;
        c.text(Canvas.say("sos.hearts_left"), Rows.LEFT + 12.8F, y - 3.5F * 0.42F, 0.42F, Canvas.INK);
        step(c, Canvas.Mark.PLUS, right - 3.6F, y, look.sosHearts < 9, set(() -> look.sosHearts++));
        c.boldCentered(String.valueOf(look.sosHearts), right - 11, y - 3.5F * 0.46F, 0.46F, Canvas.INK);
        step(c, Canvas.Mark.MINUS, right - 18.4F, y, look.sosHearts > 1, set(() -> look.sosHearts--));
        r.skip();
    }

    private static void step(Canvas c, Canvas.Mark mark, float x, float y, boolean works, Runnable action) {
        boolean lit = works && c.lit(c.spot(x - 4.4F, y - 5, 8.8F, 10, action));
        c.disc(x, y, 3.6F, lit ? Canvas.GRAY : Canvas.FILL);
        c.mark(mark, x - 2, y - 2, 4, works ? Canvas.INK : Canvas.FAINT);
    }
}
