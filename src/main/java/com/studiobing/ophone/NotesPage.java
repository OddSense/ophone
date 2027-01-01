package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The list of notes, the ones that were thrown away, and one to write in. */
final class NotesPage extends Page {
    private static final float ROW = 15, SIDE = 3, BAR = Canvas.END - 14, PILL = 11, REVEAL = 15, PAPER = Canvas.TOP + 12, TEXT = 8;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM"), FULL = DateTimeFormatter.ofPattern(Canvas.HALVES ? "MMMM d, yyyy 'at' h:mm a" : "MMMM d, yyyy 'at' H:mm");

    private @Nullable Editor open;
    /** Shows what was thrown away. */
    private boolean bin;
    private final Field search = new Field(40);
    private boolean menu, format;
    private final Bloom bloom = new Bloom(), looks = new Bloom();

    /** A row that's pushed to the side to show what can be done with it. */
    private Notes.@Nullable Note swiped;
    private float slid;

    private final List<Row> rows = new ArrayList<>();
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean down, across, along, selects;
    private long tapped;
    private final Vector2f tappedAt = new Vector2f(-99, -99);

    private record Row(Notes.Note note, float y) {
    }

    NotesPage(Phone phone) {
        super(phone, App.NOTES);
        search.accent = yellow();
    }

    // ---------------------------------------------------------------- getting around

    private void show(Notes.Note note) {
        open = new Editor(phone.notes, note);
        menu = format = false;
        swiped = null;
        search.focused = false;
        keep = scroll.at;
        scroll.at = 0;
    }

    /** Where the list was. */
    private float keep;

    private void write() {
        leave();
        show(phone.notes.add());
        open.focused = true;
    }

    /** Back to the list. A note with nothing in it was never there. */
    private void leave() {
        if (open == null) return;
        if (open.note.blank()) phone.notes.forget(open.note);
        open = null;
        menu = format = false;
        phone.notes.save();
        scroll.at = keep;
    }

    @Override
    boolean back() {
        if (menu || format) menu = format = false;
        else if (open != null) leave();
        else if (bin) {
            bin = false;
            scroll.at = 0;
        } else if (search.focused || !search.text.isEmpty()) {
            search.set("", false);
            search.focused = false;
        } else return false;
        swiped = null;
        return true;
    }

    @Override
    void closed() {
        if (open != null) {
            open.focused = false;
            if (open.note.blank()) leave();
        }
        search.focused = false;
        menu = format = false;
        swiped = null;
        down = false;
        phone.notes.save();
    }

    @Override
    boolean typing() {
        return open != null ? open.focused : search.focused;
    }

    @Override
    void type(String text) {
        if (open != null) open.type(text);
        else search.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (!typing()) return false;
        if (open != null) return open.key(input);
        if (input.isEnter()) search.focused = false;
        else search.key(input);
        return true;
    }

    // ---------------------------------------------------------------- the finger

    private float paper() {
        return PAPER + TEXT - scroll.at;
    }

    @Override
    boolean touches(Vector2f at) {
        return !menu && !format && (open != null ? at.y >= PAPER && at.y < BAR : at.y >= Canvas.LARGE && at.y < BAR);
    }

    @Override
    void down(Vector2f at) {
        down = true;
        across = along = selects = false;
        start.set(at);
        last.set(at);
    }

    @Override
    void drag(Vector2f at) {
        if (!down) return;
        if (!across && !along && !selects && at.distance(start) > 2.5F) {
            // While writing, the mouse selects like everywhere else.
            if (open != null && open.focused) {
                selects = true;
                open.put(start.x, start.y - paper(), false);
            } else if (open == null && Math.abs(at.x - start.x) > Math.abs(at.y - start.y) && row(start) != null) {
                across = true;
                Notes.Note note = row(start).note;
                if (swiped != note) slid = 0;
                swiped = note;
            } else along = true;
        }
        if (selects) {
            open.put(at.x, at.y - paper(), true);
            open.moved = at.y < PAPER + 4 || at.y > BAR - 6;
        } else if (across) slid = Within.of(slid + at.x - last.x, -Canvas.WIDTH, bin ? 0 : REVEAL * 1.4F);
        else if (along) slide(last.y - at.y);
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (!down) return;
        down = false;
        if (across) {
            // All the way is the same as pressing it.
            if (slid < -Canvas.WIDTH * 0.55F) delete(swiped);
            else if (Math.abs(slid) < REVEAL * 0.5F) swiped = null;
            else slid = slid < 0 ? -REVEAL : REVEAL;
            return;
        }
        if (along || selects) return;
        if (open != null) {
            float y = at.y - paper();
            if (bin || open.check(at.x, y)) return;
            long now = Util.getMeasuringTimeMs();
            boolean twice = now - tapped < 350 && at.distance(tappedAt) < 3;
            tapped = twice ? 0 : now;
            tappedAt.set(at);
            if (twice && open.focused) open.word(at.x, y);
            else open.put(at.x, y, false);
            open.focused = true;
            return;
        }
        search.focused = false;
        Row row = row(at);
        if (swiped != null) {
            if (row != null && row.note == swiped && (slid < 0 ? at.x > Canvas.RIGHT - SIDE + slid : at.x < Canvas.X + SIDE + slid)) {
                if (slid < 0) delete(swiped);
                else phone.notes.pin(swiped);
            }
            swiped = null;
        } else if (row != null) show(row.note);
        else if (!bin && !phone.notes.deleted().isEmpty() && at.y >= binY && at.y < binY + ROW) {
            bin = true;
            scroll.at = 0;
        }
    }

    private float binY = -99;

    private void delete(Notes.Note note) {
        if (bin) phone.notes.forget(note);
        else phone.notes.delete(note);
        swiped = null;
        phone.notes.save();
    }

    private @Nullable Row row(Vector2f at) {
        for (Row row : rows) if (at.y >= row.y && at.y < row.y + ROW && at.x >= Canvas.X + SIDE && at.x < Canvas.RIGHT - SIDE) return row;
        return null;
    }

    // ---------------------------------------------------------------- the list

    @Override
    void draw(Canvas c) {
        c.back();
        if (open != null) note(c, open);
        else list(c);
    }

    /** "Today", "Previous 7 Days", the month, or the year. */
    static String group(long time, LocalDate today) {
        LocalDate day = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate();
        long ago = ChronoUnit.DAYS.between(day, today);
        if (ago <= 0) return Canvas.say("today");
        if (ago == 1) return Canvas.say("yesterday");
        if (ago <= 7) return Canvas.say("last_days", 7);
        if (ago <= 30) return Canvas.say("last_days", 30);
        return day.getYear() == today.getYear() ? MONTH.format(day) : String.valueOf(day.getYear());
    }

    private void list(Canvas c) {
        boolean looks = !bin && !search.text.isBlank();
        List<Notes.Note> all = bin ? phone.notes.deleted() : phone.notes.shown().stream().filter(note -> !looks || note.has(search.text)).toList();
        LocalDate today = LocalDate.now();
        rows.clear();
        binY = -99;
        c.clip(Canvas.LARGE, Canvas.BOTTOM);
        float y = Canvas.LARGE + 5 - scroll.at, first = y;
        if (!bin && !looks && !all.isEmpty()) {
            c.text(all.size() == 1 ? Canvas.say("one_note") : Canvas.say("many_notes", all.size()), Canvas.X + 4.5F, y - 4, 0.4F, Canvas.SOFT);
            y += 3;
        }
        for (int i = 0; i < all.size(); ) {
            String group = name(all.get(i), today, looks);
            int to = i;
            while (to < all.size() && name(all.get(to), today, looks).equals(group)) to++;
            if (!group.isEmpty()) {
                c.bold(group, Canvas.X + SIDE + 2, y + 1, 0.5F, Canvas.INK);
                y += 7.5F;
            }
            card(c, all.subList(i, to), y);
            y += (to - i) * ROW + 5;
            i = to;
        }
        int gone = bin || looks ? 0 : phone.notes.deleted().size();
        if (gone > 0) {
            binY = y;
            boolean lit = c.mouse != null && !down && c.mouse.y >= y && c.mouse.y < y + ROW && c.mouse.y < BAR && c.mouse.y >= Canvas.LARGE;
            c.box(Canvas.X + SIDE, y, Canvas.WIDTH - 2 * SIDE, ROW, 5, lit ? Canvas.FILL : Canvas.CARD);
            c.mark(Canvas.Mark.TRASH, Canvas.X + SIDE + 3, y + 4.2F, 6.5F, yellow());
            c.text(Canvas.say("recently_deleted"), Canvas.X + SIDE + 12, y + 5.8F, 0.46F, Canvas.INK);
            c.right(String.valueOf(gone), Canvas.RIGHT - SIDE - 8, y + 6, 0.42F, Canvas.SOFT);
            c.mark(Canvas.Mark.NEXT, Canvas.RIGHT - SIDE - 7.4F, y + 5.1F, 4.8F, Canvas.FAINT);
            y += ROW + 5;
        }
        scroll.fit(y - first + (Canvas.BOTTOM - BAR) + 3, Canvas.BOTTOM - Canvas.LARGE);
        if (all.isEmpty()) c.lines(Canvas.say(looks ? "no_results" : "no_notes"), 82, 0.55F, Canvas.SOFT);
        c.clip();
        if (bin) {
            c.title(Canvas.say("recently_deleted"), phone::back);
            // The large title of the list isn't there.
            c.rect(Canvas.X, Canvas.LIST, Canvas.WIDTH, Canvas.LARGE - Canvas.LIST, Canvas.BACK);
            return;
        }
        c.large(Canvas.say("app.notes"));
        float wide = Canvas.WIDTH - 2 * SIDE - PILL - 3;
        c.spot(Canvas.X + SIDE, BAR, wide, PILL + 2, () -> search.focused = true);
        glass(c, Canvas.X + SIDE + 1, BAR + 1, wide, PILL);
        c.mark(Canvas.Mark.SEARCH, Canvas.X + SIDE + 4, BAR + 3.7F, 5.4F, Canvas.INK);
        search.draw(c, Canvas.X + SIDE + 7, BAR + 1, wide - (search.text.isEmpty() ? 7 : 14), PILL, Canvas.say("search"), 0);
        if (!search.text.isEmpty()) button(c, Canvas.Mark.CROSS, Canvas.X + SIDE + wide - 8, BAR + 2.5F, 8, 4.5F, Canvas.LINE, Canvas.INK, () -> search.set("", false));
        button(c, Canvas.Mark.WRITE, Canvas.RIGHT - SIDE - 1 - PILL, BAR + 1, PILL, 6.4F, Canvas.bar(false), yellow(), this::write);
    }

    private String name(Notes.Note note, LocalDate today, boolean looks) {
        return looks || bin ? "" : note.pinned ? Canvas.say("pinned") : group(note.changed, today);
    }

    /** On white, the usual one could hardly be seen. */
    private static int yellow() {
        return Canvas.isDark() ? Canvas.YELLOW : 0xFFE0A100;
    }

    private static void glass(Canvas c, float x, float y, float wide, float high) {
        c.glass(x, y, wide, high, Math.min(high / 2, 6), Canvas.bar(false));
    }

    /** A round one made of glass. */
    private static void button(Canvas c, Canvas.Mark mark, float x, float y, float size, float inside, int color, int markColor, Runnable action) {
        boolean lit = c.lit(c.spot(x - 1, y - 1, size + 2, size + 2, action));
        c.glass(x, y, size, size, size / 2, !lit ? color : color >>> 24 < 250 ? Canvas.bar(true) : Canvas.mix(color, Canvas.INK, 0.14F));
        c.mark(mark, x + (size - inside) / 2, y + (size - inside) / 2, inside, markColor);
    }

    private void card(Canvas c, List<Notes.Note> notes, float top) {
        float left = Canvas.X + SIDE, wide = Canvas.WIDTH - 2 * SIDE, name = 0.46F, small = 0.38F;
        c.box(left, top, wide, notes.size() * ROW, 5, Canvas.CARD);
        for (int i = 0; i < notes.size(); i++) {
            Notes.Note note = notes.get(i);
            float y = top + i * ROW, by = note == swiped ? slid : 0;
            rows.add(new Row(note, y));
            boolean lit = c.mouse != null && !down && swiped == null && c.mouse.y >= y && c.mouse.y < y + ROW && c.mouse.y < BAR && c.mouse.y >= Canvas.LARGE && c.mouse.x >= left && c.mouse.x < left + wide;
            if (by != 0) {
                float room = Math.abs(by), x = by < 0 ? left + wide - room : left;
                int color = by < 0 ? Canvas.RED : Canvas.ORANGE;
                c.box(x, y, room, ROW, 5, color);
                float size = 6.5F;
                if (room > size) c.mark(by < 0 ? Canvas.Mark.TRASH : Canvas.Mark.TACK, by < 0 ? Math.max(x + (Math.min(room, REVEAL) - size) / 2, x) : x + (room - size) / 2, y + (ROW - size) / 2, size, Canvas.WHITE);
            }
            float x = left + by;
            c.sides(by > 0 ? left + by : left, by < 0 ? left + wide + by : left + wide);
            if (lit) c.box(left, y, wide, ROW, notes.size() == 1 ? 5 : i == 0 || i == notes.size() - 1 ? 5 : 0, Canvas.FILL);
            c.bold(c.boldFit(note.title(), name, wide - 8), x + 4, y + 3.2F, name, Canvas.INK);
            String when = when(bin ? note.deleted : note.changed), rest = note.rest().replace('\n', ' ');
            c.text(when, x + 4, y + 8.9F, small, Canvas.SOFT);
            float after = c.width(when) * small + 2.5F;
            c.text(c.fit(rest.isEmpty() ? Canvas.say("no_more_text") : rest, small, wide - 8 - after), x + 4 + after, y + 8.9F, small, Canvas.SOFT);
            if (i < notes.size() - 1) c.rect(x + 4, y + ROW - 0.25F, wide - 4, 0.25F, Canvas.LINE);
            c.sides(Canvas.X, Canvas.RIGHT);
        }
    }

    private static String when(long time) {
        LocalDateTime at = LocalDateTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault());
        return at.toLocalDate().equals(LocalDate.now()) ? Canvas.HOUR.format(at) : Canvas.DATE.format(at);
    }

    // ---------------------------------------------------------------- one note

    private void note(Canvas c, Editor editor) {
        float room = BAR - PAPER, top;
        scroll.fit(editor.high() + TEXT + 6, room);
        if (editor.moved) {
            editor.moved = false;
            float[] caret = editor.caretAt();
            float above = caret[0] + TEXT;
            if (above - 2 < scroll.at) scroll.at = above - 2;
            if (above + caret[1] + 3 > scroll.at + room) scroll.at = above + caret[1] + 3 - room;
            scroll.fit(editor.high() + TEXT + 6, room);
        }
        top = paper();
        c.clip(PAPER, Canvas.BOTTOM);
        c.centered(FULL.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(editor.note.changed), ZoneId.systemDefault())), Canvas.MIDDLE, PAPER + 1 - scroll.at, 0.36F, Canvas.SOFT);
        editor.draw(c, top);
        c.clip();
        // The buttons are on top of the text, so it fades out under them.
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, PAPER - Canvas.Y + 2, 0, Canvas.BACK, Canvas.BACK, Canvas.BACK, Canvas.BACK, Canvas.BACK, 0);
        c.fade(Canvas.X, BAR - 6, Canvas.WIDTH, Canvas.BOTTOM - BAR + 6, 0, 0, Canvas.BACK, Canvas.BACK, Canvas.BACK);

        float y = Canvas.TOP + 0.5F, size = 9.5F, right = Canvas.RIGHT - SIDE - 1 - size;
        int back = Canvas.bar(false);
        button(c, Canvas.Mark.BACK, Canvas.X + SIDE + 1, y, size, 6, back, yellow(), () -> {
            menu = format = false;
            leave();
        });
        if (editor.note.deleted > 0) {
            float half = (Canvas.WIDTH - 2 * SIDE - 5) / 2;
            c.button(Canvas.say("recover"), Canvas.X + SIDE + 1, BAR + 1, half, PILL, Canvas.GRAY, () -> {
                phone.notes.recover(editor.note);
                bin = false;
                leave();
            });
            c.button(Canvas.say("delete"), Canvas.X + SIDE + 4 + half, BAR + 1, half, PILL, Canvas.RED, () -> {
                phone.notes.forget(editor.note);
                leave();
            });
            return;
        }
        if (editor.focused) {
            button(c, Canvas.Mark.CHECK, right, y, size, 6, yellow(), Canvas.BLACK, () -> {
                editor.focused = false;
                format = false;
            });
            right -= size + 2;
        }
        button(c, Canvas.Mark.MORE, right, y, size, 6, back, yellow(), () -> menu = true);
        Bloom.Plate more = new Bloom.Plate(right, y, size, size, size / 2);
        if (editor.canUndo()) button(c, Canvas.Mark.UNDO, right - size - 2, y, size, 5.6F, back, yellow(), () -> editor.undo(false));

        float wide = 26;
        glass(c, Canvas.X + SIDE + 1, BAR + 1, wide, PILL);
        tool(c, Canvas.Mark.LETTERS, Canvas.X + SIDE + 1, wide / 2, format, () -> {
            format = !format;
            editor.focused = true;
        });
        tool(c, Canvas.Mark.CHECKLIST, Canvas.X + SIDE + 1 + wide / 2, wide / 2, false, () -> {
            editor.focused = true;
            editor.kind(Notes.Kind.OPEN);
        });
        button(c, Canvas.Mark.WRITE, Canvas.RIGHT - SIDE - 1 - PILL, BAR + 1, PILL, 6.4F, back, yellow(), this::write);
        if (looks.go(format)) format(c, editor);
        if (bloom.go(menu)) menu(c, editor.note, more);
    }

    private static void tool(Canvas c, Canvas.Mark mark, float x, float wide, boolean on, Runnable action) {
        boolean lit = c.lit(c.spot(x, BAR, wide, PILL + 2, action));
        c.mark(mark, x + wide / 2 - 3.2F, BAR + 3.3F, 6.4F, on ? Canvas.WHITE : lit ? 0xFFFFE873 : yellow());
    }

    /** How the lines look, each word in its own. */
    private void format(Canvas c, Editor editor) {
        float x = Canvas.X + SIDE + 1, wide = Canvas.WIDTH - 2 * SIDE - 2, high = 26, y = BAR - high - 1;
        // The next letter still goes into the note, so only what's under it is covered.
        if (format) c.spot(Canvas.X, Canvas.TOP + 11, Canvas.WIDTH, BAR - Canvas.TOP - 11, () -> format = false);
        looks.draw(c, new Bloom.Plate(x, BAR + 1, 13, PILL, PILL / 2), new Bloom.Plate(x, y, wide, high, 6), Canvas.sheet(), false, null, on -> formats(on, editor, x, y, wide));
    }

    private void formats(Canvas c, Editor editor, float x, float y, float wide) {
        Notes.Kind now = editor.kind();
        Notes.Kind[] looks = {Notes.Kind.TITLE, Notes.Kind.HEADING, Notes.Kind.BODY}, lists = {Notes.Kind.BULLET, Notes.Kind.NUMBER, Notes.Kind.OPEN};
        String[] names = {"title", "heading", "body"};
        float part = (wide - 4) / 3, at = x + 2;
        for (int i = 0; i < 3; i++) {
            Notes.Kind look = looks[i], list = lists[i];
            float size = Math.min(Editor.size(look) * 0.9F, (part - 4) / Editor.letters(look).width(Canvas.say(names[i])));
            boolean on = chip(c, at + i * part, y + 2, part, now == look, () -> editor.kind(look));
            c.centered(Editor.letters(look).of(Canvas.say(names[i])), at + (i + 0.5F) * part, y + 7.3F - 3.5F * size, size, on ? Canvas.BLACK : Canvas.INK);
            on = chip(c, at + i * part, y + 13.5F, part, now == list || list == Notes.Kind.OPEN && now == Notes.Kind.DONE, () -> editor.kind(list));
            int color = on ? Canvas.BLACK : Canvas.INK;
            float middle = at + (i + 0.5F) * part;
            if (list == Notes.Kind.NUMBER) {
                c.boldCentered("1.", middle - 3, y + 17, 0.5F, color);
                c.box(middle, y + 18.4F, 5.5F, 0.7F, 0.35F, color);
            } else c.mark(list == Notes.Kind.BULLET ? Canvas.Mark.LIST : Canvas.Mark.CHECKLIST, middle - 3.4F, y + 15.4F, 6.8F, color);
        }
    }

    private static boolean chip(Canvas c, float x, float y, float wide, boolean on, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, 10.5F, action));
        c.box(x + 0.5F, y, wide - 1, 10.5F, 4, on ? yellow() : lit ? Canvas.GRAY : Canvas.FILL);
        return on;
    }

    private void menu(Canvas c, Notes.Note note, Bloom.Plate button) {
        float wide = 44, row = 12, x = Canvas.RIGHT - SIDE - 1 - wide, y = Canvas.TOP + 12;
        String pin = note.pinned ? "unpin_note" : "pin_note";
        bloom.draw(c, button, new Bloom.Plate(x, y, wide, 2 * row, 6), Canvas.sheet(), false, () -> menu = false, on -> {
            choice(on, Canvas.Mark.TACK, pin, x, y, wide, row, Canvas.INK, phone.notes::pin);
            on.rect(x + 4, y + row, wide - 8, 0.25F, Canvas.LINE);
            choice(on, Canvas.Mark.TRASH, "delete", x, y + row, wide, row, Canvas.RED, gone -> {
                phone.notes.delete(gone);
                leave();
            });
        });
    }

    private void choice(Canvas c, Canvas.Mark mark, String key, float x, float y, float wide, float high, int color, Consumer<Notes.Note> action) {
        boolean lit = c.lit(c.spot(x, y, wide, high, () -> {
            menu = false;
            if (open != null) action.accept(open.note);
        }));
        if (lit) c.box(x + 1.5F, y + 1, wide - 3, high - 2, 4, Canvas.GRAY);
        c.mark(mark, x + 4, y + high / 2 - 2.8F, 5.6F, color);
        c.text(Canvas.say(key), x + 12.5F, y + high / 2 - 1.6F, 0.45F, color);
    }
}
