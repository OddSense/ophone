package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.time.Month;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Where a contact is made or changed, on a sheet that comes up from below. */
final class ContactForm {
    private static final float TOP = 18, FROM = TOP + 14, ROW = Rows.ROW, NOTE = 0.42F, LINE = 4.6F;
    /** How long nothing has to be written before the phone looks whether there's a player with that name. */
    private static final int PAUSE = 500;

    private enum Found { NOTHING, LOOKS, YES, NO }

    private final Phone phone;
    private final ContactsView view;
    private boolean open;
    private final Pull pull = new Pull();
    private final Page.Scroll scroll = new Page.Scroll();
    /** Whose card is being changed, or null for a new one. */
    private Contacts.@Nullable Contact of;
    private final Field name = new Field(16), nickname = new Field(24), note = new Field(240);
    private @Nullable Field focused;
    /** The account that goes with the name, once it's known. */
    private @Nullable UUID uuid;
    private Found found = Found.NOTHING;
    private String looked = "";
    private long typed;
    private int month, day;
    /** What's behind them, or 0 for the usual one. */
    private int color;
    private boolean picks;
    /** The picture of them, which only counts once this is done. */
    private @Nullable String photo;
    private final FaceChoice choice;

    ContactForm(Phone phone, ContactsView view) {
        this.phone = phone;
        this.view = view;
        choice = new FaceChoice(phone, face -> {
            leave();
            photo = phone.contacts.faces.keep(face);
        });
    }

    /** One that was chosen here and isn't wanted after all. */
    private void leave() {
        if (photo != null && (of == null || !photo.equals(of.photo))) phone.contacts.faces.forget(photo);
        photo = null;
    }

    static int days(int month) {
        return Month.of(month).maxLength();
    }

    boolean isOpen() {
        return open;
    }

    /** @param who to be changed, or null to make a new one */
    void edit(Contacts.@Nullable Contact who) {
        open = true;
        of = who;
        name.set(who == null ? "" : who.name, false);
        nickname.set(who == null ? "" : who.nickname, false);
        note.set(who == null ? "" : who.note, false);
        month = who == null ? 0 : who.month;
        day = who == null ? 0 : who.day;
        color = who == null ? 0 : who.color;
        photo = who == null ? null : who.photo;
        choice.shut();
        uuid = who == null ? null : who.uuid;
        found = Found.NOTHING;
        looked = "";
        picks = false;
        scroll.at = 0;
        focus(who == null ? name : null);
    }

    /** For somebody who's known but not a contact yet. */
    void create(Contacts.Contact who) {
        edit(null);
        take(who.uuid, who.name);
    }

    private void take(@Nullable UUID uuid, String name) {
        this.name.set(name, false);
        this.uuid = uuid;
        looked = name;
        found = Found.YES;
        focus(nickname);
    }

    private void focus(@Nullable Field on) {
        name.focused = nickname.focused = note.focused = false;
        focused = on;
        if (on != null) on.focused = true;
    }

    void close() {
        if (open) leave();
        choice.shut();
        open = false;
        focus(null);
    }

    /** Only what's on top of it. */
    boolean back() {
        return choice.close();
    }

    boolean typing() {
        return open && focused != null && !choice.covers();
    }

    void type(String text) {
        if (focused == null) return;
        focused.type(text);
        written();
    }

    void key(KeyInput input) {
        if (focused == null) return;
        if (input.isEnter() || input.key() == GLFW.GLFW_KEY_TAB) {
            if (focused == name) focus(nickname);
            else if (focused == nickname) focus(input.isEnter() ? null : note);
            else focus(null);
            return;
        }
        focused.key(input);
        written();
    }

    private void written() {
        if (focused != name || name.text.equals(looked)) return;
        uuid = null;
        found = Found.NOTHING;
        looked = "";
        typed = Util.getMeasuringTimeMs();
    }

    /** Finds the account with that name: somebody who's here, or anybody else who plays. */
    private void look() {
        String text = name.text.strip();
        if (of != null || found != Found.NOTHING || !Contacts.PLAYER.matcher(text).matches()) return;
        var here = Chats.player(text);
        if (here != null) {
            uuid = here.getProfile().id();
            looked = text;
            found = Found.YES;
            return;
        }
        if (Util.getMeasuringTimeMs() - typed < PAUSE || !phone.online()) return;
        found = Found.LOOKS;
        looked = text;
        phone.contacts.faces.source.account(text).whenComplete((account, trouble) -> net.minecraft.client.MinecraftClient.getInstance().execute(() -> {
            if (found != Found.LOOKS || !looked.equals(text)) return;
            found = account == null ? trouble == null ? Found.NO : Found.NOTHING : Found.YES;
            if (trouble != null) typed = Util.getMeasuringTimeMs() + 10_000;
            if (account == null) return;
            uuid = account.uuid();
            // The way they write it themselves.
            if (name.text.equalsIgnoreCase(account.name())) name.text = looked = account.name();
        }));
    }

    private boolean fine() {
        if (of != null) return true;
        String text = name.text.strip();
        return Contacts.PLAYER.matcher(text).matches() && !text.equalsIgnoreCase(phone.contacts.me().name) && phone.contacts.of(text) == null;
    }

    private void done() {
        if (!fine()) return;
        Contacts.Contact who = of != null ? of : phone.contacts.add(uuid, name.text.strip());
        who.nickname = nickname.text.strip();
        who.note = note.text.strip();
        who.month = month;
        who.day = day;
        who.color = color;
        phone.contacts.photo(who, photo);
        photo = null;
        phone.contacts.changed();
        close();
        if (of == null) view.show(who);
    }

    // ---------------------------------------------------------------- the finger

    boolean covers() {
        return open || pull.part > 0;
    }

    boolean touches() {
        return choice.touches();
    }

    void down(Vector2f at) {
        choice.down(at);
    }

    void drag(Vector2f at) {
        choice.drag(at);
    }

    void slide(float by) {
        if (choice.covers()) choice.slide(by);
        else scroll.by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (choice.covers()) return choice.sheet(from, down);
        if (down < 0 || from.y < TOP || from.y > FROM && scroll.at > 0) return null;
        return Page.sheet(pull, Canvas.BOTTOM - TOP, stays -> {
            if (!stays) close();
        });
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        if (open) look();
        pull.go(open, seconds * 15);
        Sheets.draw(c, pull.part, TOP, this::close, () -> {
            c.clip(FROM, Canvas.BOTTOM);
            float y = FROM + 1 - scroll.at, from = y;
            y = fields(c, y);
            scroll.fit(y - from + Pose.HOME + 2, Canvas.BOTTOM - FROM);
            c.clip();
            head(c);
        });
        choice.draw(c, seconds);
    }

    private void head(Canvas c) {
        float y = TOP + 7;
        c.boldCentered(Canvas.say(of == null ? "new_contact" : "edit_contact"), Canvas.MIDDLE, y - 1.7F, 0.5F, Canvas.INK);
        c.glassMark(Canvas.Mark.CROSS, Canvas.X + 8.4F, y, 9, this::close);
        boolean fine = fine(), lit = fine && c.lit(c.spot(Canvas.RIGHT - 14, y - 5.5F, 11, 11, this::done));
        c.disc(Canvas.RIGHT - 8.4F, y, 4.5F, fine ? lit ? Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.2F) : Canvas.BLUE : Canvas.FILL);
        c.mark(Canvas.Mark.CHECK, Canvas.RIGHT - 8.4F - 2.7F, y - 2.7F, 5.4F, fine ? Canvas.WHITE : Canvas.FAINT);
    }

    private float fields(Canvas c, float y) {
        float face = 22;
        String text = name.text.strip();
        Contacts.Contact shown = of;
        if (shown == null) {
            shown = new Contacts.Contact(uuid, text);
            shown.nickname = found == Found.YES ? "" : text;
        }
        c.spot(Canvas.MIDDLE - face / 2, y, face, face, choice::open);
        if (photo == null || !phone.contacts.faces.photo(c, photo, Canvas.MIDDLE - face / 2, y, face)) {
            if (of == null && found != Found.YES) c.face((net.minecraft.util.Identifier) null, Canvas.MIDDLE - face / 2, y, face);
            else phone.contacts.faces.portrait(c, shown, Canvas.MIDDLE - face / 2, y, face, color == 0 ? phone.contacts.faces.usual(shown, photo) : color);
        }
        y += face + 2;
        if (photo == null) link(c, "add_photo", Canvas.MIDDLE, y, choice::open);
        else {
            link(c, "change_photo", Canvas.MIDDLE - 15.5F, y, choice::open);
            link(c, "remove_photo", Canvas.MIDDLE + 15.5F, y, this::leave);
        }
        y += 8;
        if (of != null) {
            c.centered(of.name, Canvas.MIDDLE, y - 1, 0.42F, Canvas.SOFT);
            y += 5.6F;
        }

        Rows r = new Rows(c, y);
        r.tall(of == null ? 2 * ROW : ROW);
        if (of == null) {
            write(c, name, "minecraft_name", r.y);
            if (found == Found.YES) c.mark(Canvas.Mark.CHECKED, Rows.RIGHT - 8.4F, r.y + 3.2F, 5.2F, Canvas.GREEN);
            r.y += ROW;
            c.rect(Rows.LEFT + 3.6F, r.y - 0.12F, Rows.WIDE - 3.6F, 0.24F, Canvas.LINE);
        }
        write(c, nickname, "nickname", r.y);
        r.end();
        if (of == null) {
            if (phone.contacts.of(text) != null) r.gap(-4).foot(Canvas.say("already_contact")).gap(1.5F);
            else if (found == Found.NO) r.gap(-4).foot(Canvas.say("player_not_found")).gap(1.5F);
            if (found != Found.YES) near(c, r, text);
        }
        colors(c, r, shown);
        birthday(c, r);
        note(c, r);
        if (of != null && of != phone.contacts.me()) r.card(1).act(Canvas.say("delete_contact"), Canvas.RED, () -> {
            Contacts.Contact gone = of;
            close();
            phone.back();
            phone.contacts.remove(gone);
        }).end();
        return r.y;
    }

    private static void link(Canvas c, String key, float middle, float y, Runnable action) {
        String text = Canvas.say(key);
        float wide = c.boldWidth(text) * 0.4F + 4;
        boolean lit = c.lit(c.spot(middle - wide / 2, y - 0.5F, wide, 6.4F, action));
        c.boldCentered(text, middle, y + 1, 0.4F, lit ? Canvas.mix(Canvas.BLUE, Canvas.INK, 0.3F) : Canvas.BLUE);
    }

    private void write(Canvas c, Field field, String key, float y) {
        c.spot(Rows.LEFT, y, Rows.WIDE, ROW, () -> focus(field));
        field.draw(c, Rows.LEFT - 0.4F, y, Rows.WIDE - (field == name ? 7 : 0), ROW, Canvas.say(key), 0);
        // What belongs there stays until there's something, as nothing else says so.
        if (field.focused && field.text.isEmpty()) c.text(Canvas.say(key), Rows.LEFT + 4.4F, y + (ROW - 7 * 0.45F) / 2, 0.45F, Canvas.FAINT);
    }

    /** Players on the same server, to pick one without writing. */
    private void near(Canvas c, Rows r, String text) {
        List<String> near = view.here().stream().filter(one -> phone.contacts.of(one) == null && one.toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT))).limit(4).toList();
        if (near.isEmpty()) return;
        r.head(Canvas.say("here_now"));
        r.tall(near.size() * ROW);
        for (int i = 0; i < near.size(); i++) {
            String one = near.get(i);
            float y = r.y + i * ROW;
            boolean lit = c.lit(c.spot(Rows.LEFT, y, Rows.WIDE, ROW, () -> {
                var here = Chats.player(one);
                take(here == null ? null : here.getProfile().id(), one);
            }));
            if (lit) c.part(Rows.LEFT, r.y, Rows.WIDE, near.size() * ROW, Rows.ROUND, Rows.LEFT, y, Rows.RIGHT, y + ROW, Canvas.GRAY);
            Contacts.face(c, one, Rows.LEFT + 3, y + 2, 7.6F);
            c.text(c.fit(one, 0.44F, Rows.WIDE - 26), Rows.LEFT + 13.4F, y + 4.2F, 0.44F, Canvas.INK);
            c.mark(Canvas.Mark.PLUS, Rows.RIGHT - 8.4F, y + 3.2F, 5.2F, Canvas.BLUE);
            if (i > 0) c.rect(Rows.LEFT + 13.4F, y - 0.12F, Rows.WIDE - 13.4F, 0.24F, Canvas.LINE);
        }
        r.end();
    }

    /** What's behind them on their profile. The first one is the color they have by themselves. */
    private void colors(Canvas c, Rows r, Contacts.Contact who) {
        int count = Faces.COLORS.length + 1, across = 6;
        float step = (Rows.WIDE - 5) / across, high = 9.4F;
        r.tall(9 + (count + across - 1) / across * high + 1);
        c.text(Canvas.say("color"), Rows.LEFT + 3.6F, r.y + 3, 0.34F, Canvas.SOFT);
        for (int i = 0; i < count; i++) {
            int one = i == 0 ? 0 : Faces.COLORS[i - 1], shown = i == 0 ? phone.contacts.faces.usual(who, photo) : one;
            float x = Rows.LEFT + 2.5F + (i % across + 0.5F) * step, y = r.y + 9 + (i / across + 0.5F) * high;
            boolean lit = c.lit(c.spot(x - step / 2, y - high / 2, step, high, () -> color = one));
            if (one == color) {
                c.disc(x, y, 4, Canvas.mix(shown, Canvas.INK, 0.15F));
                c.disc(x, y, 3.4F, Canvas.CARD);
            }
            c.disc(x, y, one == color ? 2.8F : lit ? 3.5F : 3.2F, shown);
        }
        r.end();
    }

    /** The month with its days, which opens below the row. */
    private void birthday(Canvas c, Rows r) {
        float cell = (Rows.WIDE - 6) / 7, high = 7.6F, more = picks ? 10 + 5 * high + 2 : 0;
        r.tall(ROW + more);
        float y = r.y;
        if (c.lit(c.spot(Rows.LEFT, y, Rows.WIDE - 10, ROW, () -> {
            picks = !picks;
            focus(null);
            if (picks && month == 0) month = 1;
            if (!picks && day == 0) month = 0;
        }))) c.part(Rows.LEFT, y, Rows.WIDE, ROW + more, Rows.ROUND, Rows.LEFT, y, Rows.RIGHT, y + ROW, Canvas.GRAY);
        c.text(Canvas.say("birthday"), Rows.LEFT + 3.6F, y + 4.3F, 0.45F, Canvas.INK);
        boolean set = month > 0 && day > 0;
        c.right(set ? ContactCard.birthday(month, day) : Canvas.say("none"), Rows.RIGHT - (set ? 10 : 3.6F), y + 4.5F, 0.42F, set || picks ? Canvas.BLUE : Canvas.SOFT);
        if (set) {
            boolean lit = c.lit(c.spot(Rows.RIGHT - 9.6F, y, 9.6F, ROW, () -> {
                month = day = 0;
                picks = false;
            }));
            c.disc(Rows.RIGHT - 5.4F, y + ROW / 2, 2.3F, lit ? Canvas.SOFT : Canvas.FAINT);
            c.mark(Canvas.Mark.CROSS, Rows.RIGHT - 5.4F - 1.5F, y + ROW / 2 - 1.5F, 3, Canvas.CARD);
        }
        if (picks) {
            float line = y + ROW;
            c.rect(Rows.LEFT + 3.6F, line - 0.12F, Rows.WIDE - 3.6F, 0.24F, Canvas.LINE);
            c.boldCentered(Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()), Canvas.MIDDLE, line + 3.6F, 0.45F, Canvas.INK);
            turn(c, Canvas.Mark.BACK, Rows.LEFT + 7, line + 5, -1);
            turn(c, Canvas.Mark.NEXT, Rows.RIGHT - 7, line + 5, 1);
            for (int i = 0; i < days(month); i++) {
                int number = i + 1;
                float x = Rows.LEFT + 3 + (i % 7 + 0.5F) * cell, at = line + 10 + (i / 7 + 0.5F) * high;
                boolean lit = c.lit(c.spot(x - cell / 2, at - high / 2, cell, high, () -> day = number));
                if (day == number) c.disc(x, at, 3.5F, Canvas.BLUE);
                else if (lit) c.disc(x, at, 3.5F, Canvas.GRAY);
                c.centered(String.valueOf(number), x, at - 1.6F, 0.44F, day == number ? Canvas.WHITE : Canvas.INK);
            }
        }
        r.end();
    }

    private void turn(Canvas c, Canvas.Mark mark, float x, float y, int by) {
        boolean lit = c.lit(c.spot(x - 5, y - 5, 10, 10, () -> {
            month = Math.floorMod(month - 1 + by, 12) + 1;
            day = Math.min(day, days(month));
        }));
        c.mark(mark, x - 2.4F, y - 2.4F, 4.8F, lit ? Canvas.INK : Canvas.BLUE);
    }

    /** As many lines as it takes. */
    private void note(Canvas c, Rows r) {
        float room = Rows.WIDE - 7.2F, x = Rows.LEFT + 3.6F;
        List<int[]> lines = Letters.REGULAR.rows(note.text, room / NOTE);
        r.tall(10.2F + Math.max(2, lines.size()) * LINE);
        float y = r.y, all = 10.2F + Math.max(2, lines.size()) * LINE;
        c.spot(Rows.LEFT, y, Rows.WIDE, all, () -> focus(note));
        c.text(Canvas.say("app.notes"), x, y + 3, 0.34F, Canvas.SOFT);
        y += 7.6F;
        int caret = note.caret();
        for (int i = 0; i < lines.size(); i++) {
            int from = lines.get(i)[0], to = Math.min(lines.get(i)[1], note.text.length());
            String line = note.text.substring(from, to);
            c.text(line, x, y + i * LINE, NOTE, Canvas.INK);
            boolean here = caret >= from && (i == lines.size() - 1 || caret < lines.get(i + 1)[0]);
            if (note.focused && here && Util.getMeasuringTimeMs() / 500 % 2 == 0) c.rect(x + c.width(note.text.substring(from, Math.clamp(caret, from, to))) * NOTE, y + i * LINE - 0.5F, 0.5F, 8 * NOTE, Canvas.BLUE);
        }
        r.end();
    }
}
