package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Every emoji there is, where an iPhone has its keyboard. All kinds are in one long row that goes on to the side, five on top of each other. */
final class EmojiPanel {
    static final float HIGH = 67;
    private static final int DOWN = 5, RECENT = 30, HOLD = 380, SKINS = 6;
    private static final float CELL = 8.7F, TALL = 8, PICTURE = 6.8F, BETWEEN = 5, SIDE = 2.4F, TITLE = 11.4F, GRID = 14.6F, BAR = GRID + DOWN * TALL + 0.9F, SKIN = 9, ABC = 8.4F;
    /** The kinds, in the order an iPhone has them, and which groups of the list are in each. */
    private static final String[] KINDS = {"recent", "smileys", "animals", "food", "activity", "travel", "objects", "symbols", "flags"};
    private static final Canvas.Mark[] MARKS = {Canvas.Mark.HISTORY, Canvas.Mark.EMOJI, Canvas.Mark.PAW, Canvas.Mark.FOOD, Canvas.Mark.BALL, Canvas.Mark.CAR, Canvas.Mark.BULB, Canvas.Mark.HEART, Canvas.Mark.FLAG};

    /** One kind, and where it is in the long row. */
    private record Part(String title, List<Emoji.One> all, float from, float wide) {
    }

    private final Phone phone;
    private final Draft draft;
    /** What happens when something has been written. */
    private final Runnable typed;
    final Field search = new Field(24);
    private final Pull pull = new Pull();
    private boolean open;
    private List<Part> parts = List.of(), found = List.of();
    private String sought = "";
    /** How far the row has been moved, how fast it still moves, and where it's going on its own. */
    private float at, most, speed, goal = Float.NaN;

    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean down, moves;
    private long since, before;
    private Emoji.@Nullable One touched;
    /** The one that shows its skins, where it is, and whether the finger is still down from that. */
    private Emoji.@Nullable One held;
    private float heldX, heldY;
    private boolean fresh;

    EmojiPanel(Phone phone, Draft draft, Runnable typed) {
        this.phone = phone;
        this.draft = draft;
        this.typed = typed;
    }

    void open() {
        if (open) return;
        open = true;
        at = speed = 0;
        goal = Float.NaN;
        search.set("", false);
        parts = new ArrayList<>();
        float from = SIDE;
        for (int i = 0; i < KINDS.length; i++) {
            int kind = i;
            List<Emoji.One> all = i == 0 ? Emoji.recent(phone.look().emoji, RECENT) : Emoji.all().stream().filter(one -> kind(one.group()) == kind).toList();
            float wide = columns(all) * CELL;
            parts.add(new Part(Canvas.say("emoji." + KINDS[i]), all, from, wide));
            from += wide + BETWEEN;
        }
    }

    /** Smileys and people are two groups in the list, but not on an iPhone. */
    private static int kind(int group) {
        return group < 0 ? -1 : Math.max(1, group);
    }

    private static int columns(List<Emoji.One> all) {
        return (all.size() + DOWN - 1) / DOWN;
    }

    boolean close() {
        boolean was = open;
        open = false;
        held = null;
        down = false;
        search.focused = false;
        return was;
    }

    boolean isOpen() {
        return open;
    }

    /** One step back: first from the skins, then from looking for something. */
    boolean back() {
        if (held != null) {
            held = null;
            return true;
        }
        if (open && (search.focused || !search.text.isEmpty())) {
            quiet();
            return true;
        }
        return close();
    }

    private void quiet() {
        search.set("", false);
        search.focused = false;
        draft.field.focused = true;
        at = speed = 0;
    }

    /** How much of the glass it takes from what's above it. */
    float lift() {
        return pull.part * (HIGH - Pose.HOME);
    }

    boolean has(Vector2f at) {
        return open && at.y >= Canvas.BOTTOM - HIGH;
    }

    private List<Part> shown() {
        String what = search.text.strip();
        if (what.isEmpty()) return parts;
        if (!what.equals(sought)) {
            sought = what;
            List<Emoji.One> all = Emoji.find(what);
            found = List.of(new Part("", all, SIDE, columns(all) * CELL));
            at = speed = 0;
        }
        return found;
    }

    // ---------------------------------------------------------------- the finger

    void down(Vector2f where) {
        down = true;
        moves = fresh = false;
        goal = Float.NaN;
        speed = 0;
        start.set(where);
        last.set(where);
        since = before = Util.getMeasuringTimeMs();
        touched = held == null ? one(where) : null;
    }

    void drag(Vector2f where) {
        if (!down) return;
        if (held == null && !moves && Math.abs(where.x - start.x) > 2) moves = true;
        if (moves) {
            long now = Util.getMeasuringTimeMs();
            float by = last.x - where.x;
            at += by;
            if (now > before) speed += (by * 1000 / (now - before) - speed) * 0.5F;
            before = now;
        }
        last.set(where);
    }

    void up(Vector2f where) {
        if (!down) return;
        down = false;
        if (Util.getMeasuringTimeMs() - before > 90) speed = 0;
        if (held != null) {
            Emoji.One one = skin(where);
            if (one != null) {
                phone.look().skins.put(Emoji.skins(one)[0].text(), one.text());
                put(one);
            }
            // The finger that opened it may go up without choosing anything.
            if (one != null || !fresh) held = null;
        } else if (!moves && touched != null) put(dressed(touched));
        touched = null;
    }

    void slide(float by) {
        if (held != null) return;
        goal = Float.NaN;
        speed = 0;
        at += by;
    }

    private void put(Emoji.One one) {
        draft.field.type(one.text());
        if (draft.field.focused || !search.focused) draft.field.focused = !search.focused;
        List<String> used = phone.look().emoji;
        used.remove(one.text());
        used.addFirst(one.text());
        while (used.size() > RECENT) used.removeLast();
        phone.settings.changed();
        typed.run();
    }

    /** With the skin that was chosen for it. */
    private Emoji.One dressed(Emoji.One one) {
        Emoji.One[] skins = one.group() < 0 ? null : Emoji.skins(one);
        String chosen = skins == null ? null : phone.look().skins.get(skins[0].text());
        Emoji.One dressed = chosen == null ? null : Emoji.of(chosen);
        return dressed == null ? one : dressed;
    }

    private Emoji.@Nullable One one(Vector2f where) {
        float x = where.x - Canvas.X + at, y = where.y - (Canvas.BOTTOM - HIGH + GRID);
        if (y < 0 || y >= DOWN * TALL) return null;
        for (Part part : shown()) {
            if (x < part.from || x >= part.from + part.wide) continue;
            int number = (int) ((x - part.from) / CELL) * DOWN + (int) (y / TALL);
            return number < part.all.size() ? part.all.get(number) : null;
        }
        return null;
    }

    private float skinsLeft() {
        return Math.clamp(heldX - SKINS * SKIN / 2, Canvas.X + 2, Canvas.RIGHT - 2 - SKINS * SKIN);
    }

    private Emoji.@Nullable One skin(Vector2f where) {
        float x = where.x - skinsLeft(), y = where.y - (heldY - SKIN - 2.5F);
        if (held == null || x < 0 || x >= SKINS * SKIN || y < -2 || y > SKIN + 2) return null;
        return choice((int) (x / SKIN));
    }

    private Emoji.One choice(int number) {
        Emoji.One[] skins = Emoji.skins(held);
        return number == 0 ? held : skins[number - 1];
    }

    // ---------------------------------------------------------------- how it looks

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        if (pull.part < 0.004F) return;
        List<Part> all = shown();
        Part end = all.getLast();
        most = Math.max(0, end.from + end.wide + SIDE - Canvas.WIDTH);
        if (!down) {
            if (!Float.isNaN(goal)) {
                at = Phone.toward(at, Math.min(goal, most), seconds * 14);
                if (Math.abs(at - Math.min(goal, most)) < 0.05F) goal = Float.NaN;
            } else if (Math.abs(speed) > 2) {
                at += speed * seconds;
                speed *= (float) Math.exp(-3.2F * seconds);
            }
        }
        at = Math.clamp(at, 0, most);
        if (down && !moves && held == null && touched != null && touched.group() >= 0 && Emoji.skins(touched) != null && Util.getMeasuringTimeMs() - since > HOLD) hold();
        float top = Canvas.BOTTOM - HIGH;
        c.lower((1 - pull.part) * HIGH, () -> {
            c.box(Canvas.X, top, Canvas.WIDTH, HIGH + 12, 7, Canvas.isDark() ? 0xFF232326 : 0xFFDFE0E6);
            search(c, top + 2.2F);
            for (Part part : all) part(c, part, top);
            if (end.all.isEmpty()) c.centered(Canvas.say("emoji.none"), Canvas.MIDDLE, top + GRID + 17, 0.46F, Canvas.SOFT);
            bar(c, top + BAR);
        });
        if (held != null) skins(c);
    }

    private void search(Canvas c, float y) {
        float x = Canvas.X + 3, wide = Canvas.WIDTH - 6, high = 7.4F;
        c.spot(x, y, wide, high, () -> {
            search.focused = true;
            draft.field.focused = false;
        });
        boolean on = search.focused || !search.text.isEmpty();
        search.draw(c, x, y, wide, high, "", Canvas.isDark() ? 0x33FFFFFF : 0x99FFFFFF);
        if (on) {
            float middle = x + wide - 4;
            boolean lit = c.lit(c.spot(middle - 3.7F, y, 7.4F, high, this::quiet));
            c.disc(middle, y + high / 2, 2.1F, lit ? Canvas.INK : Canvas.SOFT);
            c.mark(Canvas.Mark.CROSS, middle - 1.2F, y + high / 2 - 1.2F, 2.4F, Canvas.isDark() ? 0xFF232326 : Canvas.WHITE);
            return;
        }
        String hint = Canvas.say("emoji.search");
        float size = 0.43F, words = c.width(hint) * size, from = Canvas.MIDDLE - (words + 4.6F) / 2;
        c.mark(Canvas.Mark.SEARCH, from, y + 1.9F, 3.6F, Canvas.SOFT);
        c.text(hint, from + 4.6F, y + 2.2F, size, Canvas.SOFT);
    }

    private void part(Canvas c, Part part, float top) {
        float x = Canvas.X + part.from - at;
        if (x > Canvas.RIGHT || x + part.wide + BETWEEN < Canvas.X) return;
        if (!part.title.isEmpty()) {
            // It stays at the left until the next one pushes it away.
            float wide = c.boldWidth(part.title) * 0.34F;
            c.bold(part.title, Math.min(Math.max(x + 0.8F, Canvas.X + SIDE + 0.8F), x + Math.max(part.wide, wide) - wide), top + TITLE, 0.34F, Canvas.SOFT);
        }
        int from = Math.max(0, (int) ((Canvas.X - x) / CELL)), to = Math.min(columns(part.all), (int) Math.ceil((Canvas.RIGHT - x) / CELL));
        for (int i = from * DOWN; i < Math.min(part.all.size(), to * DOWN); i++) {
            Emoji.One one = part.all.get(i);
            float left = x + i / DOWN * CELL, y = top + GRID + i % DOWN * TALL;
            boolean lit = held == null && !moves && c.mouse != null && open && c.mouse.x >= left && c.mouse.x < left + CELL && c.mouse.y >= y && c.mouse.y < y + TALL;
            if (lit || one == held) c.box(left + 0.3F, y, CELL - 0.6F, TALL, 1.8F, Canvas.FILL);
            c.emoji(dressed(one), left + CELL / 2, y + TALL / 2, PICTURE);
        }
    }

    private void hold() {
        List<Part> all = shown();
        for (Part part : all) {
            int number = part.all.indexOf(touched);
            float x = Canvas.X + part.from - at + (number / DOWN + 0.5F) * CELL;
            if (number < 0 || Math.abs(x - start.x) > CELL) continue;
            held = touched;
            fresh = true;
            heldX = x;
            heldY = Canvas.BOTTOM - HIGH + GRID + number % DOWN * TALL;
            return;
        }
    }

    private void skins(Canvas c) {
        float x = skinsLeft(), y = heldY - SKIN - 2.5F;
        int back = Canvas.isDark() ? 0xFF3A3A3E : Canvas.WHITE;
        c.box(x - 0.9F, y - 0.7F, SKINS * SKIN + 1.8F, SKIN + 2, 3, 0x33000000);
        c.box(x - 0.6F, y - 0.6F, SKINS * SKIN + 1.2F, SKIN + 1.2F, 2.8F, back);
        c.shape(new float[]{heldX - 1.8F, heldX + 1.8F, heldX}, new float[]{y + SKIN + 0.5F, y + SKIN + 0.5F, y + SKIN + 2.3F}, back);
        for (int i = 0; i < SKINS; i++) {
            float left = x + i * SKIN;
            if (c.mouse != null && c.mouse.x >= left && c.mouse.x < left + SKIN && c.mouse.y >= y - 2 && c.mouse.y < y + SKIN + 2) c.box(left + 0.3F, y + 0.3F, SKIN - 0.6F, SKIN - 0.6F, 2, Canvas.BLUE);
            c.emoji(choice(i), left + SKIN / 2, y + SKIN / 2, 7);
        }
    }

    /** All kinds at once, with the keyboard on the left and what takes away the last letter on the right. */
    private void bar(Canvas c, float y) {
        float each = (Canvas.WIDTH - 2 * SIDE - ABC) / (KINDS.length + 1), middle = y + 3;
        c.bold("ABC", Canvas.X + SIDE + 0.6F, middle - 1.2F, 0.34F, c.lit(c.spot(Canvas.X, y - 1, SIDE + ABC, 8, this::close)) ? Canvas.INK : Canvas.SOFT);
        boolean looks = !search.text.isBlank();
        int now = 0;
        for (int i = 0; i < parts.size(); i++) if (!looks && parts.get(i).from - at < 12) now = i;
        for (int i = 0; i < KINDS.length; i++) {
            float x = Canvas.X + SIDE + ABC + (i + 0.5F) * each;
            int number = i;
            boolean lit = c.lit(c.spot(x - each / 2, y - 1, each, 8, () -> {
                if (!search.text.isEmpty()) quiet();
                speed = 0;
                goal = number == 0 ? 0 : parts.get(number).from - SIDE;
            }));
            if (!looks && i == now) c.disc(x, middle, 3, Canvas.isDark() ? 0x33FFFFFF : 0x26000000);
            c.mark(MARKS[i], x - 2.1F, middle - 2.1F, 4.2F, lit || !looks && i == now ? Canvas.INK : Canvas.SOFT);
        }
        float x = Canvas.RIGHT - SIDE - each / 2;
        boolean lit = c.lit(c.spot(x - each / 2, y - 1, each, 8, () -> (search.focused ? search : draft.field).erase()));
        c.mark(Canvas.Mark.ERASE, x - 2.3F, middle - 2.3F, 4.6F, lit ? Canvas.INK : Canvas.SOFT);
    }
}
