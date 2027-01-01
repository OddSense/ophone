package com.studiobing.ophone;

import com.studiobing.ophone.far.Letter;
import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;

/** Where a group gets another name or another picture, on a sheet that comes up from below. Nothing of it counts before it's done. */
final class GroupForm {
    private static final float TOP = 18, FROM = TOP + 14, FACE = 34;
    private final Phone phone;
    private final Chats.Talk talk;
    private final Field name = new Field(Letter.Group.TITLE);
    private final FaceChoice choice;
    private final Pull pull = new Pull();
    private final Page.Scroll scroll = new Page.Scroll();
    private boolean open;
    /** The one that was chosen just now, and what it's called until it's the group's. */
    private @Nullable BufferedImage chosen;
    private @Nullable String shown;
    private boolean removed;

    GroupForm(Phone phone, Chats.Talk talk) {
        this.phone = phone;
        this.talk = talk;
        choice = new FaceChoice(phone, false, face -> {
            leave();
            chosen = Prints.picture(face);
            shown = phone.contacts.faces.keep(face);
            removed = false;
        });
    }

    /** One that was chosen here and isn't wanted after all, or is the group's by now. */
    private void leave() {
        if (shown != null) phone.contacts.faces.forget(shown);
        shown = null;
        chosen = null;
    }

    void open() {
        leave();
        open = true;
        removed = false;
        scroll.at = 0;
        name.set(talk.group.title, false);
        name.focused = false;
        choice.shut();
    }

    void close() {
        leave();
        choice.shut();
        open = name.focused = false;
    }

    /** Whatever's on top goes first. */
    boolean back() {
        if (choice.close()) return true;
        boolean was = open;
        close();
        return was;
    }

    boolean covers() {
        return open || pull.part > 0;
    }

    /** Where the writing goes, if there's any. */
    @Nullable Field field() {
        return open && !choice.covers() ? name : null;
    }

    boolean key(KeyInput input) {
        if (field() == null || !name.focused) return false;
        if (!input.isEnter()) return name.key(input);
        done();
        return true;
    }

    private void done() {
        phone.chats.groups.rename(talk, name.text);
        if (chosen != null) phone.chats.groups.photos.choose(talk, chosen);
        else if (removed) phone.chats.groups.photo(talk, "", null);
        close();
    }

    // ---------------------------------------------------------------- the finger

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
        pull.go(open, seconds * 15);
        Sheets.draw(c, pull.part, TOP, this::close, () -> {
            c.clip(FROM, Canvas.BOTTOM);
            float y = FROM + 3 - scroll.at, from = y;
            y = fields(c, y);
            scroll.fit(y - from + Pose.HOME + 2, Canvas.BOTTOM - FROM);
            c.clip();
            float line = TOP + 7;
            c.boldCentered(Canvas.say("talks.form"), Canvas.MIDDLE, line - 1.7F, 0.5F, Canvas.INK);
            c.glassMark(Canvas.Mark.CROSS, Canvas.X + 8.4F, line, 9, this::close);
            boolean lit = c.lit(c.spot(Canvas.RIGHT - 14, line - 5.5F, 11, 11, this::done));
            c.disc(Canvas.RIGHT - 8.4F, line, 4.5F, lit ? Canvas.mix(Canvas.BLUE, Canvas.WHITE, 0.2F) : Canvas.BLUE);
            c.mark(Canvas.Mark.CHECK, Canvas.RIGHT - 8.4F - 2.7F, line - 2.7F, 5.4F, Canvas.WHITE);
        });
        choice.draw(c, seconds);
    }

    private float fields(Canvas c, float y) {
        Group group = talk.group;
        boolean photo = shown != null || !removed && group.pictured();
        float x = Canvas.MIDDLE - FACE / 2;
        c.spot(x, y, FACE, FACE, choice::open);
        if (shown == null || !phone.contacts.faces.photo(c, shown, x, y, FACE)) {
            if (photo) Groups.face(c, talk.name, x, y, FACE);
            else Groups.faces(c, group, x, y, FACE);
        }
        y += FACE + 2.5F;
        if (photo) {
            ContactForm.link(c, "change_photo", Canvas.MIDDLE - 15.5F, y, choice::open);
            ContactForm.link(c, "remove_photo", Canvas.MIDDLE + 15.5F, y, () -> {
                leave();
                removed = true;
            });
        } else ContactForm.link(c, "add_photo", Canvas.MIDDLE, y, choice::open);
        y += 11;
        Rows r = new Rows(c, y).card(1);
        c.spot(Rows.LEFT, r.y, Rows.WIDE, Rows.ROW, () -> name.focused = true);
        name.draw(c, Rows.LEFT - 0.4F, r.y, Rows.WIDE, Rows.ROW, Canvas.say("talks.name"), 0);
        // What belongs there stays until there's something, as nothing else says so.
        if (name.focused && name.text.isEmpty()) c.text(Canvas.say("talks.name"), Rows.LEFT + 4.4F, r.y + (Rows.ROW - 7 * 0.45F) / 2, 0.45F, Canvas.FAINT);
        return r.end().y;
    }
}
