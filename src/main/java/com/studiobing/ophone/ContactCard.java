package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.OrderedText;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.Month;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Somebody's card: their picture in front of a color of their own, the buttons to reach them, and everything the phone knows about them. */
final class ContactCard {
    private static final DateTimeFormatter BIRTHDAY = DateTimeFormatter.ofPattern("MMMM d");
    private static final float FACE = 32, FACE_Y = Canvas.TOP + 6, TILE = 14.5F, LINE = 14.2F, SHARE_TOP = 88;

    private enum Asks { NOTHING, BLOCK, DELETE, REPORT }

    private final Phone phone;
    private final ContactsView view;
    final Page.Scroll scroll = new Page.Scroll();
    private Asks asks = Asks.NOTHING, asked = Asks.BLOCK;
    private final Pull question = new Pull();
    private boolean shares;
    private final Pull share = new Pull();
    private final PeopleRow people = new PeopleRow();
    private final int[] behind = new int[13];

    ContactCard(Phone phone, ContactsView view) {
        this.phone = phone;
        this.view = view;
    }

    void rest() {
        asks = Asks.NOTHING;
        shares = false;
    }

    /** One step back, or false if there's none in here. */
    boolean back() {
        if (asks == Asks.NOTHING && !shares) return false;
        rest();
        return true;
    }

    boolean covered() {
        return asks != Asks.NOTHING || shares;
    }

    static String birthday(int month, int day) {
        return BIRTHDAY.format(MonthDay.of(Month.of(month), day));
    }

    /** When and where they were last on the same server. */
    private static String seen(Contacts.Contact who) {
        if (Contacts.here(who) != null) return Canvas.say("online");
        String when = Canvas.when(who.seen);
        return who.where.isBlank() ? when : Canvas.say("seen_at", when, who.where);
    }

    void draw(Canvas c, Contacts.Contact who, float seconds) {
        question.go(asks != Asks.NOTHING, seconds * 15);
        if (asks != Asks.NOTHING) asked = asks;
        share.go(shares, seconds * 15);
        boolean me = who == phone.contacts.me(), known = phone.contacts.has(who);
        int above = Canvas.mix(phone.contacts.faces.color(who), Canvas.BLACK, 0.34F);
        c.back(Canvas.GROUND);
        for (int i = 0; i < behind.length; i++) {
            // Softly at both ends, so nobody sees where it starts.
            float part = Math.clamp((i / (behind.length - 1F) - 0.42F) / 0.58F, 0, 1);
            behind[i] = Canvas.mix(above, Canvas.GROUND, part * part * (3 - 2 * part));
        }
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, 122, 0, behind);
        phone.stripe = behind;
        phone.stripeHigh = 122;

        float from = FACE_Y - scroll.at, y = from;
        phone.contacts.faces.portrait(c, who, Canvas.MIDDLE - FACE / 2, y, FACE);
        c.rim(Canvas.MIDDLE - FACE / 2, y, FACE, FACE, FACE / 2, 0.5F);
        y += FACE + 3.6F;
        float size = Math.clamp((Canvas.WIDTH - 10) / Math.max(1, c.boldWidth(who.title())), 0.46F, 0.74F), title = y;
        c.boldCentered(c.boldFit(who.title(), size, Canvas.WIDTH - 9), Canvas.MIDDLE, y + (0.74F - size) * 4, size, Canvas.WHITE);
        y += 7.6F;
        String under = me ? Canvas.say("my_contact") : who.nickname.isBlank() ? "" : who.name;
        if (!under.isEmpty()) {
            c.centered(under, Canvas.MIDDLE, y, 0.4F, 0xCCFFFFFF);
            y += 5;
        }
        y += 1.6F;
        if (!me) {
            tile(c, Canvas.Mark.CHAT, "contact_message", 0, y, () -> phone.talk(who));
            tile(c, Canvas.Mark.CALL, "contact_call", 1, y, () -> phone.call(who.name, false));
            tile(c, Canvas.Mark.VIDEO, "contact_video", 2, y, () -> phone.call(who.name));
            y += TILE + 4.4F;
        }

        Rows r = new Rows(c, y);
        boolean met = !me && (who.seen > 0 || Contacts.here(who) != null);
        r.tall((1 + (met ? 1 : 0) + (who.birthday() ? 1 : 0)) * LINE);
        y = line(c, r.y, "minecraft_name", who.name, Canvas.BLUE, () -> copy(who.name));
        if (met) {
            between(c, y);
            boolean here = Contacts.here(who) != null;
            line(c, y, "last_seen", seen(who), Canvas.INK, null);
            if (here) c.disc(Rows.RIGHT - 5.4F, y + LINE / 2, 1.5F, Canvas.GREEN);
            y += LINE;
        }
        if (who.birthday()) {
            between(c, y);
            line(c, y, "birthday", birthday(who.month, who.day), Canvas.INK, null);
        }
        r.end();
        if (!who.note.isBlank()) {
            List<OrderedText> lines = c.wrap(who.note, 0.42F, Rows.WIDE - 7.2F);
            r.tall(9.6F + lines.size() * 4.6F);
            c.text(Canvas.say("app.notes"), Rows.LEFT + 3.6F, r.y + 2.9F, 0.33F, Canvas.SOFT);
            for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), Rows.LEFT + 3.6F, r.y + 7.2F + i * 4.6F, 0.42F, Canvas.INK);
            r.end();
        }
        if (!me && !who.blocked && phone.lines.reaches(who.name)) r.card(1).act(Canvas.say("new_trade"), Canvas.BLUE, () -> phone.open(App.WALLET, "with:" + who.name)).end();
        Runnable sharing = () -> shares = true;
        if (me) r.card(1).act(Canvas.say("share_contact"), Canvas.BLUE, sharing).end();
        else if (!known) r.card(2).act(Canvas.say("create_contact"), Canvas.BLUE, () -> view.create(who)).act(Canvas.say("share_contact"), Canvas.BLUE, sharing).end();
        else r.card(2).act(Canvas.say("share_contact"), Canvas.BLUE, sharing).act(Canvas.say(who.favorite ? "remove_favorite" : "add_favorite"), Canvas.BLUE, () -> {
            who.favorite = !who.favorite;
            phone.contacts.changed();
        }).end();
        if (!me) {
            boolean theirs = who.photo == null && phone.profiles.of(who) != null;
            r.card((known ? 2 : 1) + (theirs ? 1 : 0));
            if (theirs) r.act(Canvas.say("report_photo"), Canvas.RED, () -> asks = Asks.REPORT);
            if (who.blocked) r.act(Canvas.say("unblock_contact"), Canvas.BLUE, () -> phone.contacts.block(who, false));
            else r.act(Canvas.say("block_contact"), Canvas.RED, () -> asks = Asks.BLOCK);
            if (known) r.act(Canvas.say("delete_contact"), Canvas.RED, () -> asks = Asks.DELETE);
            r.end();
        }
        scroll.fit(r.y - from + (FACE_Y - Canvas.Y) + Pose.HOME, Canvas.HEIGHT);

        // It goes away under the buttons.
        if (scroll.at > 0) c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.LIST - Canvas.Y + 3, 0, above, above, above, above, above & 0xFFFFFF);
        float room = Canvas.WIDTH - 41, small = Math.clamp(room / Math.max(1, c.boldWidth(who.title())), 0.42F, 0.52F);
        if (title < Canvas.TOP + 1) c.boldCentered(c.boldFit(who.title(), small, room), Canvas.MIDDLE, Canvas.TOP + 5.6F - 3.5F * small, small, Canvas.WHITE);
        Canvas.always(true, () -> {
            c.titleButton(Canvas.Mark.BACK, false, phone::back);
            if (me || known) pill(c, Canvas.say("edit"), () -> view.edit(who));
        });
        share(c, who);
        ask(c, who);
    }

    /** A button in the bar at the top that's a word. */
    private static void pill(Canvas c, String text, Runnable action) {
        float wide = c.boldWidth(text) * 0.42F + 7, x = Canvas.RIGHT - 3.3F - wide, y = Canvas.TOP + 0.9F;
        boolean lit = c.lit(c.spot(x - 1, y - 1, wide + 2, 11.4F, action));
        c.glass(x, y, wide, 9.4F, 4.7F, Canvas.bar(lit));
        c.boldCentered(text, x + wide / 2, y + 3.2F, 0.42F, Canvas.INK);
    }

    private static void tile(Canvas c, Canvas.Mark mark, String key, int at, float y, Runnable action) {
        float gap = 2.4F, wide = (Rows.WIDE - 2 * gap) / 3, x = Rows.LEFT + at * (wide + gap);
        boolean lit = c.lit(c.spot(x, y, wide, TILE, action));
        c.box(x, y, wide, TILE, 5, lit ? 0x59FFFFFF : 0x33FFFFFF);
        c.rim(x, y, wide, TILE, 5, 0.55F);
        c.mark(mark, x + wide / 2 - 3, y + 2.3F, 6, Canvas.WHITE);
        c.centered(Canvas.say(key), x + wide / 2, y + 9.7F, 0.33F, Canvas.WHITE);
    }

    /** What it is in small, and below that what it says. Returns where the next one goes. */
    private static float line(Canvas c, float y, String key, String value, int color, @Nullable Runnable action) {
        if (action != null && c.lit(c.spot(Rows.LEFT, y, Rows.WIDE, LINE, action))) c.box(Rows.LEFT, y, Rows.WIDE, LINE, Rows.ROUND, Canvas.GRAY);
        c.text(Canvas.say(key), Rows.LEFT + 3.6F, y + 2.9F, 0.33F, Canvas.SOFT);
        c.text(c.fit(value, 0.44F, Rows.WIDE - 13), Rows.LEFT + 3.6F, y + 7.3F, 0.44F, color);
        return y + LINE;
    }

    private static void between(Canvas c, float y) {
        c.rect(Rows.LEFT + 3.6F, y - 0.12F, Rows.WIDE - 3.6F, 0.24F, Canvas.LINE);
    }

    private void copy(String name) {
        MinecraftClient.getInstance().keyboard.setClipboard(name);
        phone.island.tell(Canvas.Mark.COPY, Canvas.WHITE, Canvas.say("copied"));
    }

    private void ask(Canvas c, Contacts.Contact who) {
        Runnable no = () -> asks = Asks.NOTHING;
        if (asked == Asks.REPORT) {
            List<Sheets.Choice> all = new java.util.ArrayList<>();
            for (String why : CubitPage.REASONS) all.add(new Sheets.Choice(Canvas.say("cubit.why." + why), Canvas.RED, () -> {
                no.run();
                phone.profiles.report(who, why);
            }));
            Sheets.choose(c, question.part, Canvas.say("report_photo"), no, all);
            return;
        }
        if (asked == Asks.DELETE) Sheets.choose(c, question.part, "", no, List.of(new Sheets.Choice(Canvas.say("delete_contact"), Canvas.RED, () -> {
            no.run();
            phone.back();
            phone.contacts.remove(who);
        })));
        else Sheets.choose(c, question.part, Canvas.say("block_info"), no, List.of(new Sheets.Choice(Canvas.say("block_contact"), Canvas.RED, () -> {
            no.run();
            phone.contacts.block(who, true);
            phone.calls.without(who.name);
        })));
    }

    // ---------------------------------------------------------------- telling others about them

    /** Whose card it is, everybody to send it to, and what else can be done with it. */
    private void share(Canvas c, Contacts.Contact who) {
        people.gone();
        Sheets.draw(c, share.part, SHARE_TOP, () -> shares = false, () -> {
            float y = SHARE_TOP + 5;
            phone.contacts.faces.portrait(c, who, Rows.LEFT, y, 11);
            c.bold(c.boldFit(who.title(), 0.48F, 36), Rows.LEFT + 14, y + 1.8F, 0.48F, Canvas.INK);
            c.text(Canvas.say("contact"), Rows.LEFT + 14, y + 7, 0.36F, Canvas.SOFT);
            c.glassMark(Canvas.Mark.CROSS, Canvas.RIGHT - 8, y + 4.4F, 8.4F, () -> shares = false);
            y += 15;
            c.rect(Rows.LEFT, y, Rows.WIDE, 0.24F, Canvas.LINE);
            y += 4;
            List<String> here = view.here().stream().filter(one -> !one.equals(who.name)).toList();
            if (!here.isEmpty()) {
                people.draw(c, here, y, Canvas.RIGHT, Canvas.GROUND);
                y += PeopleRow.HIGH + 3.5F;
            }
            new Rows(c, y).card(1).more(Canvas.Mark.COPY, 0xFF8E8E93, Canvas.say("copy_name"), "", () -> {
                shares = false;
                copy(who.name);
            });
        });
    }

    boolean touches(Vector2f at) {
        return shares && people.has(at);
    }

    void down(Vector2f at) {
        people.down(at);
    }

    void drag(Vector2f at) {
        people.drag(at);
    }

    void up(Vector2f at, Contacts.Contact who) {
        String to = people.up(at);
        if (to == null) return;
        shares = false;
        phone.chats.send(to, Canvas.say("contact_text", who.name));
        phone.island.tell(Canvas.Mark.CHECK, 0xFF30D158, Canvas.say("sent"));
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return shares && down > 0 && from.y >= SHARE_TOP ? Page.sheet(share, Canvas.BOTTOM - SHARE_TOP, open -> shares = open) : null;
    }

    void slide(float by) {
        if (!covered()) scroll.by(by);
    }
}
