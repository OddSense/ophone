package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** The Reminders app: the lists that fill themselves on cards, the player's own below them, and one of them from close. What's in them is kept in {@link Reminders}. */
final class RemindersPage extends Page {
    private static final float CARD = 17.5F, GAP = 2.6F, SIDE = Rows.SIDE, BAR = Canvas.END - 14, PILL = 11;
    private final Reminders reminders;
    private final ReminderTray tray;
    private final PileTray editor;
    private final ReminderList list, found;
    private final Slide slide = new Slide();
    private final Field search = new Field(40);
    private final Popup menu = new Popup();
    private boolean open, edits;
    /** How far the buttons to change the lists have come in. */
    private float room;
    private @Nullable Ask ask;
    /** The one that somebody came for, right from what it said, and how much of its buttons is there. */
    private Reminders.@Nullable Reminder told;
    private final Pull pull = new Pull();
    private long drawn;

    /** The list that's being moved, and how far it is from its place. */
    private Reminders.@Nullable Pile moves;
    private float moved, grabbed, first;

    RemindersPage(Phone phone) {
        super(phone, App.REMINDERS);
        reminders = phone.reminders;
        tray = new ReminderTray(phone);
        editor = new PileTray(reminders);
        list = new ReminderList(phone, tray);
        found = new ReminderList(phone, tray);
        found.words = "";
    }

    // ---------------------------------------------------------------- getting around

    @Override
    void start(String how) {
        if (how.equals("new")) {
            if (!open) go(reminders.piles().getFirst(), null);
            list.write();
        } else if (how.equals("today")) go(null, Reminders.Smart.TODAY);
        else for (Reminders.Pile pile : reminders.piles()) if (pile.id.equals(how)) go(pile, null);
    }

    private void go(Reminders.@Nullable Pile pile, Reminders.@Nullable Smart smart) {
        leaveSearch();
        menu.close();
        edits = false;
        told = null;
        list.show(pile, smart);
        if (!open) slide.go(true);
        open = true;
    }

    /** One of them in its list, with what can be done with it right away. */
    void show(Reminders.Reminder one) {
        if (!reminders.has(one)) return;
        tray.rest();
        editor.rest();
        ask = null;
        go(reminders.of(one), null);
        list.find(one);
        if (one.done == 0) told = one;
    }

    private void leaveSearch() {
        search.focused = false;
        search.set("", false);
        found.rest();
    }

    @Override
    boolean back() {
        if (ask != null) ask.close();
        else if (tray.back() || editor.back() || menu.close()) return true;
        else if (told != null) told = null;
        else if (open) {
            if (list.back()) return true;
            list.rest();
            open = false;
            slide.go(false);
        } else if (looks() || search.focused) {
            if (!found.back()) leaveSearch();
        } else if (edits) edits = false;
        else return false;
        return true;
    }

    @Override
    void closed() {
        tray.rest();
        editor.rest();
        list.rest();
        found.rest();
        search.focused = false;
        menu.close();
        ask = null;
        told = null;
        moves = null;
    }

    private boolean looks() {
        return !search.text.isBlank();
    }

    /** The list that's in front right now, or null for the page with all of them. */
    private @Nullable ReminderList list() {
        return open ? list : looks() ? found : null;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        if (tray.shows()) return tray.touches(at);
        if (editor.shows() || ask != null || slide.moves() || menu.isOpen() || told != null) return false;
        if (list() != null) return list().touches(at);
        return edits && handle(at) != null;
    }

    /** The list whose handle is there. */
    private Reminders.@Nullable Pile handle(Vector2f at) {
        int which = (int) Math.floor((at.y - first) / Rows.ROW);
        return at.x > Rows.RIGHT - 9 && at.x < Rows.RIGHT && at.y < BAR && which >= 0 && which < reminders.piles().size() ? reminders.piles().get(which) : null;
    }

    @Override
    void down(Vector2f at) {
        if (tray.shows()) tray.down(at);
        else if (list() != null) list().down(at);
        else {
            moves = handle(at);
            moved = 0;
            grabbed = at.y;
        }
    }

    @Override
    void drag(Vector2f at) {
        if (tray.shows()) tray.drag(at);
        else if (list() != null) list().drag(at);
        else if (moves != null) {
            moved = at.y - grabbed;
            int from = reminders.piles().indexOf(moves), to = Within.of(from + Math.round(moved / Rows.ROW), 0, reminders.piles().size() - 1);
            if (to == from) return;
            reminders.move(moves, to);
            grabbed += (to - from) * Rows.ROW;
            moved = at.y - grabbed;
        }
    }

    @Override
    void up(Vector2f at) {
        if (tray.shows()) tray.up(at);
        else if (list() != null) list().up(at);
        moves = null;
    }

    @Override
    void slide(float by) {
        if (tray.shows()) tray.slide(by);
        else if (editor.shows()) editor.slide(by);
        else if (list() != null) list().scroll.by(by);
        else scroll.by(by);
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (tray.shows()) tray.wheel(at, down);
        else slide((float) down * 14);
    }

    @Override
    @Nullable Sheet sheet(Vector2f from, float down) {
        if (editor.shows()) return editor.sheet(from, down);
        return tray.sheet(from, down);
    }

    // ---------------------------------------------------------------- the keys

    @Override
    boolean typing() {
        return ask != null && ask.typing() || tray.typing() || editor.typing() || !tray.shows() && !editor.shows() && (open ? list.typing() : search.focused || found.typing());
    }

    @Override
    void type(String text) {
        if (tray.typing()) tray.type(text);
        else if (editor.typing()) editor.type(text);
        else if (open) list.type(text);
        else search.type(text);
    }

    @Override
    boolean key(KeyInput input) {
        if (!typing()) return false;
        if (tray.typing()) return tray.key(input);
        if (editor.typing()) return editor.key(input);
        if (open) list.key(input);
        else if (input.isEnter()) search.focused = false;
        else search.key(input);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    void draw(Canvas c) {
        long time = Util.getMeasuringTimeMs();
        float seconds = Math.min((time - drawn) / 1000F, 0.1F);
        if (!Canvas.bare) drawn = time;
        room = Phone.toward(room, edits ? 1 : 0, seconds * 16);
        slide.draw(c, () -> page(c, !open, seconds), () -> page(c, open, seconds));
        told(c, seconds);
        tray.draw(c, seconds);
        editor.draw(c, seconds);
        if (list.clears) {
            list.clears = false;
            ask = Ask.sure(Canvas.say("clear_completed"), "", Canvas.say("clear"), () -> reminders.clear(reminders.in(Reminders.Smart.DONE)));
        }
        if (ask == null) return;
        ask.draw(c, seconds);
        if (ask.gone()) ask = null;
    }

    private void page(Canvas c, boolean one, float seconds) {
        if (one) one(c, seconds);
        else all(c, seconds);
    }

    private void one(Canvas c, float seconds) {
        c.back();
        list.covered = told == null ? 0 : TOLD - 12;
        list.draw(c, Head.LIST, Head.UNDER - 6, seconds);
        Head.over(c, list.pile != null ? list.pile.name : list.smart == null ? "" : list.smart.title(), list.scroll.at, Canvas.BACK);
        Head.below(c, Canvas.BOTTOM - 16, Canvas.BACK);
        c.titleButton(Canvas.Mark.BACK, false, () -> {
            while (list.back()) if (!list.writes()) break;
            told = null;
            list.rest();
            open = false;
            slide.go(false);
        });
        if (list.writes()) Pieces.yes(c, Canvas.RIGHT - 8, Pieces.LINE, true, list.color(), list::back);
        else if (list.pile != null) c.titleButton(Canvas.Mark.MORE, true, () -> menu.open(Canvas.RIGHT - 4, Pieces.LINE + 6, false, choices(list.pile)));
        if (told == null) list.over(c, seconds);
        menu.draw(c, seconds, true);
    }

    private List<Popup.Choice> choices(Reminders.Pile pile) {
        List<Popup.Choice> all = new ArrayList<>();
        all.add(new Popup.Choice(Canvas.Mark.INFO, "list_info", () -> editor.open(pile)));
        all.add(new Popup.Choice(pile.all ? Canvas.Mark.EYE_OFF : Canvas.Mark.EYE, pile.all ? "hide_completed" : "show_completed", () -> {
            pile.all = !pile.all;
            reminders.set(pile);
        }));
        if (reminders.piles().size() > 1) all.add(new Popup.Choice(Canvas.Mark.TRASH, "delete_list", true, () -> delete(pile)));
        return all;
    }

    private void delete(Reminders.Pile pile) {
        Runnable gone = () -> {
            if (open && list.pile == pile) {
                list.show(null, Reminders.Smart.ALL);
                open = false;
                slide.go(false);
            }
            reminders.remove(pile);
        };
        if (reminders.in(pile).isEmpty()) gone.run();
        else ask = Ask.sure(Canvas.say("delete_list_ask", pile.name), Canvas.say("delete_list_info"), Canvas.say("delete"), gone);
    }

    // ---------------------------------------------------------------- all of them

    private void all(Canvas c, float seconds) {
        c.grouped();
        if (looks()) {
            c.back();
            found.words = search.text;
            found.draw(c, Head.UNDER + 1, Head.UNDER - 6, seconds);
            Head.over(c, Canvas.Y, Canvas.BACK);
        } else lists(c, seconds);
        Head.below(c, Canvas.BOTTOM - 16, looks() ? Canvas.BACK : Canvas.GROUND);
        bar(c);
        if (edits) Pieces.yes(c, Canvas.RIGHT - 8, Pieces.LINE, true, Canvas.BLUE, () -> edits = false);
        else if (!looks()) c.titleButton(Canvas.Mark.MORE, true, () -> menu.open(Canvas.RIGHT - 4, Pieces.LINE + 6, false, List.of(
            new Popup.Choice(Canvas.Mark.PLUS, "new_list", () -> editor.open(null)), new Popup.Choice(Canvas.Mark.PENCIL, "edit_lists", () -> edits = true))));
        if (!looks()) menu.draw(c, seconds, true);
        else found.over(c, seconds);
    }

    /** Words to look for, and the button for a new one. */
    private void bar(Canvas c) {
        float x = Canvas.X + SIDE + 0.6F, wide = Canvas.WIDTH - 2 * SIDE - PILL - 3.6F, y = BAR + 0.5F;
        c.spot(x, y - 1, wide, PILL + 2, () -> search.focused = true);
        c.glass(x, y, wide, PILL, PILL / 2, Canvas.bar(false));
        c.mark(Canvas.Mark.SEARCH, x + 3, y + PILL / 2 - 2.6F, 5.2F, Canvas.INK);
        search.draw(c, x + 6.4F, y, wide - (search.text.isEmpty() ? 7 : 14), PILL, Canvas.say("search"), 0);
        if (!search.text.isEmpty() || search.focused) {
            c.spot(x + wide - 9, y, 9, PILL, this::leaveSearch);
            c.disc(x + wide - 5.4F, y + PILL / 2, 2.7F, Canvas.FAINT);
            c.mark(Canvas.Mark.CROSS, x + wide - 7, y + PILL / 2 - 1.6F, 3.2F, Canvas.isDark() ? Canvas.BLACK : Canvas.WHITE);
        }
        float right = Canvas.RIGHT - SIDE - 0.6F - PILL;
        boolean lit = c.lit(c.spot(right - 1, y - 1, PILL + 2, PILL + 2, () -> start("new")));
        c.glass(right, y, PILL, PILL, PILL / 2, Canvas.bar(lit));
        c.mark(Canvas.Mark.PLUS, right + PILL / 2 - 3.2F, y + PILL / 2 - 3.2F, 6.4F, Canvas.BLUE);
    }

    private void lists(Canvas c, float seconds) {
        c.clip(Head.UNDER - 6, Canvas.BOTTOM);
        float top = Head.UNDER + 1.5F - scroll.at, y = top;
        int across = Canvas.columns(2);
        float wide = (Rows.WIDE - (across - 1) * GAP) / across;
        Reminders.Smart[] all = Reminders.Smart.values();
        for (int i = 0; i < all.length; i++) card(c, all[i], Rows.LEFT + i % across * (wide + GAP), y + i / across * (CARD + GAP), wide);
        y += (all.length + across - 1) / across * (CARD + GAP) + 3.4F;
        c.bold(Canvas.say("my_lists"), Rows.LEFT + 1.6F, y, 0.56F, Canvas.INK);
        y += 7;
        List<Reminders.Pile> piles = reminders.piles();
        Rows r = new Rows(c, y);
        r.card(piles.size());
        first = r.y;
        for (int i = 0; i < piles.size(); i++) if (piles.get(i) != moves) pile(c, piles.get(i), first + i * Rows.ROW, i < piles.size() - 1);
        if (moves != null) {
            float at = first + piles.indexOf(moves) * Rows.ROW + moved;
            for (float soft = 0.5F; soft < 3; soft += 0.6F) c.box(Rows.LEFT - soft, at - soft + 0.6F, Rows.WIDE + 2 * soft, Rows.ROW + 2 * soft, Rows.ROUND + soft, 0x08000000);
            c.box(Rows.LEFT, at, Rows.WIDE, Rows.ROW, Rows.ROUND, Canvas.isDark() ? Canvas.GRAY : Canvas.CARD);
            pile(c, moves, at, false);
        }
        r.end();
        scroll.fit(r.y - top + 18, Canvas.BOTTOM - Head.UNDER);
        c.clip();
        Head.over(c, Canvas.Y, Canvas.GROUND);
    }

    private void card(Canvas c, Reminders.Smart smart, float x, float y, float wide) {
        if (y > Canvas.BOTTOM || y + CARD < Canvas.Y) return;
        boolean lit = c.lit(c.spot(x, y, wide, CARD, () -> go(null, smart)));
        c.box(x, y, wide, CARD, Rows.ROUND, lit ? Canvas.GRAY : Canvas.CARD);
        PileTray.sign(c, smart.mark, smart.color, x + 6.5F, y + 6.2F, 3.9F);
        if (smart == Reminders.Smart.TODAY) {
            // The day's own number is on it.
            c.disc(x + 6.5F, y + 6.2F, 3.9F, smart.color);
            c.box(x + 4.1F, y + 3.9F, 4.8F, 4.7F, 1.1F, Canvas.WHITE);
            c.part(x + 4.1F, y + 3.9F, 4.8F, 4.7F, 1.1F, x + 4.1F, y + 3.9F, x + 9, y + 5, Canvas.mix(smart.color, Canvas.WHITE, 0.55F));
            c.boldCentered(String.valueOf(LocalDate.now().getDayOfMonth()), x + 6.5F, y + 5.6F, 0.32F, smart.color);
        }
        if (smart != Reminders.Smart.DONE) c.boldRight(String.valueOf(reminders.count(smart)), x + wide - 3.4F, y + 3.4F, 0.8F, Canvas.INK);
        c.bold(c.boldFit(smart.title(), 0.42F, wide - 5), x + 3, y + 12.2F, 0.42F, Canvas.SOFT);
    }

    private void pile(Canvas c, Reminders.Pile pile, float y, boolean line) {
        if (y > Canvas.BOTTOM || y + Rows.ROW < Canvas.Y) return;
        boolean lit = c.lit(c.spot(Rows.LEFT, y, Rows.WIDE - (edits ? 9 : 0), Rows.ROW, () -> {
            if (edits) editor.open(pile);
            else go(pile, null);
        }));
        if (lit && moves == null) c.box(Rows.LEFT + 1, y + 0.7F, Rows.WIDE - 2, Rows.ROW - 1.4F, 4.5F, Canvas.GRAY);
        float x = Rows.LEFT + room * 8, middle = y + Rows.ROW / 2, size = 0.42F, text = x + 12.6F;
        if (room > 0.02F && reminders.piles().size() > 1) Pieces.minus(c, Rows.LEFT - 4 + room * 9.4F, middle, () -> delete(pile));
        PileTray.sign(c, pile, x + 6.4F, middle, 3.7F);
        c.text(c.fit(pile.name, size, Rows.RIGHT - text - 15), text, middle - 3.5F * size + 0.1F, size, Canvas.INK);
        if (room < 0.5F) {
            c.right(String.valueOf(reminders.in(pile).size()), Rows.RIGHT - 7.4F, middle - 1.4F, 0.4F, Canvas.SOFT);
            c.mark(Canvas.Mark.NEXT, Rows.RIGHT - 6.2F, middle - 2, 4, Canvas.FAINT);
        } else {
            c.mark(Canvas.Mark.INFO, Rows.RIGHT - 15, middle - 2.6F, 5.2F, Canvas.BLUE);
            for (int i = -1; i <= 1; i++) c.box(Rows.RIGHT - 7.4F, middle + i * 1.4F - 0.25F, 4.8F, 0.5F, 0.25F, Canvas.FAINT);
        }
        if (line) c.rect(text, y + Rows.ROW - 0.12F, Rows.RIGHT - text, 0.24F, Canvas.LINE);
    }

    // ---------------------------------------------------------------- the one that somebody came for

    /** The one that's still on its way out. */
    private Reminders.@Nullable Reminder last;
    /** How high its card is. */
    private static final float TOLD = 43;

    private void told(Canvas c, float seconds) {
        if (told != null && (told.done > 0 || !reminders.has(told))) told = null;
        if (told != null) last = told;
        pull.go(told != null, seconds * 15);
        if (pull.part < 0.02F || last == null) return;
        Reminders.Reminder one = last;
        float high = TOLD, x = Canvas.X + 3, wide = Canvas.WIDTH - 6, y = Canvas.BOTTOM - 3 - high, room = wide - 21;
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> told = null);
        c.lower((1 - pull.part) * (high + 6), () -> {
            for (float soft = 0.6F; soft < 4; soft += 0.7F) c.box(x - soft, y - soft, wide + 2 * soft, high + 2 * soft, 9 + soft, 0x06000000);
            c.glass(x, y, wide, high, 9, Canvas.sheet());
            c.spot(x, y, wide, high, () -> {
            });
            c.bold(c.boldFit(one.title, 0.5F, room), x + 5, y + 5, 0.5F, Canvas.INK);
            String when = reminders.when(one, Reminders.now());
            c.text(c.fit(when.isEmpty() ? reminders.of(one).name : when, 0.38F, room), x + 5, y + 11, 0.38F, Canvas.SOFT);
            c.glassMark(Canvas.Mark.CROSS, x + wide - 8.5F, y + 8.5F, 8.4F, () -> told = null);
            choice(c, Canvas.Mark.CHECKED, "mark_completed", x + 4, y + 17.5F, wide - 8, Canvas.INK, () -> {
                told = null;
                list.check(one);
            });
            choice(c, Canvas.Mark.CLOCK, "remind_hour", x + 4, y + 29.5F, wide - 8, Canvas.INK, () -> {
                told = null;
                reminders.later(one, 60);
                phone.island.tell(Canvas.Mark.CLOCK, Canvas.WHITE, Canvas.HOUR.format(Calendar.time(one.later)));
            });
        });
        if (pull.part < 0.98F && told == null) c.cover();
    }

    private static void choice(Canvas c, Canvas.Mark mark, String key, float x, float y, float wide, int ink, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, 10.4F, action));
        c.box(x, y, wide, 10.4F, 5.2F, lit ? Canvas.mix(Canvas.FILL, Canvas.INK, 0.1F) : Canvas.FILL);
        c.mark(mark, x + 4, y + 2.6F, 5.2F, ink);
        c.text(Canvas.say(key), x + 12, y + 3.8F, 0.42F, ink);
    }
}
