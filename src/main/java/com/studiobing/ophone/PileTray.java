package com.studiobing.ophone;

import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/** The sheet that adds a list or changes one: its name, its color, and its symbol. */
final class PileTray {
    private static final float ROUND = 3.7F;
    private static final int ACROSS = 6;
    private final Reminders reminders;
    private final Tray tray = new Tray();
    private final Field name = new Field(40);
    private final Page.Scroll scroll = new Page.Scroll();
    private Reminders.@Nullable Pile of;
    private int color;
    private Canvas.Mark mark = Canvas.Mark.LIST;

    PileTray(Reminders reminders) {
        this.reminders = reminders;
        name.emoji = true;
    }

    /** @param pile or null for a new one */
    void open(Reminders.@Nullable Pile pile) {
        of = pile;
        Reminders.Pile as = pile == null ? new Reminders.Pile() : pile;
        color = as.color;
        mark = as.mark;
        name.set(Emoji.show(as.name), false);
        name.focused = pile == null;
        scroll.at = 0;
        tray.open();
    }

    void rest() {
        tray.gone();
        name.focused = false;
    }

    boolean shows() {
        return tray.shows();
    }

    private void close() {
        name.focused = false;
        tray.close();
    }

    boolean back() {
        if (!tray.isOpen()) return false;
        close();
        return true;
    }

    private void keep() {
        Reminders.Pile pile = of == null ? new Reminders.Pile() : of;
        pile.name = name.real().strip();
        pile.color = color;
        pile.mark = mark;
        reminders.set(pile);
        close();
    }

    // ---------------------------------------------------------------- the finger and the keys

    void slide(float by) {
        scroll.by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return tray.sheet(from, down, from.y > Tray.LIST && scroll.at > 0);
    }

    boolean typing() {
        return tray.isOpen() && name.focused;
    }

    void type(String text) {
        name.type(text);
    }

    boolean key(KeyInput input) {
        if (!typing()) return false;
        if (input.isEnter()) name.focused = false;
        else name.key(input);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    /** The symbol of a list on its color. */
    static void sign(Canvas c, Reminders.Pile pile, float middleX, float middleY, float radius) {
        sign(c, pile.mark, pile.color, middleX, middleY, radius);
    }

    static void sign(Canvas c, Canvas.Mark mark, int color, float middleX, float middleY, float radius) {
        c.disc(middleX, middleY, radius, color);
        float size = radius * 1.24F;
        c.mark(mark, middleX - size / 2, middleY - size / 2, size, Canvas.WHITE);
    }

    void draw(Canvas c, float seconds) {
        if (!tray.shows()) return;
        tray.draw(c, seconds, () -> {
            c.clip(Tray.LIST - 1, Canvas.BOTTOM);
            float start = Tray.LIST + 1 - scroll.at;
            Rows r = new Rows(c, start);
            r.tall(38);
            sign(c, mark, color, Canvas.MIDDLE, r.y + 12.5F, 8.4F);
            float y = r.y + 25;
            c.spot(Rows.LEFT, y - 2, Rows.WIDE, 14, () -> name.focused = true);
            c.box(Rows.LEFT + 3, y, Rows.WIDE - 6, 10, 4.2F, Canvas.FILL);
            name(c, y + 5);
            r.end();
            choices(r, Reminders.COLORS.length, (i, middle, line) -> {
                int one = Reminders.COLORS[i];
                ring(c, one == color, middle, line);
                boolean lit = c.lit(c.spot(middle - 5, line - 5, 10, 10, () -> color = one));
                c.disc(middle, line, ROUND, lit ? Canvas.mix(one, Canvas.WHITE, 0.2F) : one);
            });
            choices(r, Reminders.MARKS.length, (i, middle, line) -> {
                Canvas.Mark one = Reminders.MARKS[i];
                ring(c, one == mark, middle, line);
                boolean lit = c.lit(c.spot(middle - 5, line - 5, 10, 10, () -> mark = one));
                c.disc(middle, line, ROUND, lit ? Canvas.GRAY : Canvas.mix(Canvas.CARD, Canvas.INK, 0.08F));
                c.mark(one, middle - 2.3F, line - 2.3F, 4.6F, Canvas.mix(Canvas.INK, Canvas.CARD, 0.25F));
            });
            scroll.fit(r.y - start + 5, Canvas.BOTTOM - Tray.LIST);
            c.clip();
            tray.bar(c, Canvas.say(of == null ? "new_list" : "list_info"), Canvas.Mark.CROSS, this::close, !name.text.isBlank(), Canvas.BLUE, this::keep);
        });
    }

    /** In the middle and in the color of the list. */
    private void name(Canvas c, float line) {
        float size = 0.52F, wide = c.boldWidth(name.text), room = Rows.WIDE - 14;
        size = Math.min(size, room / Math.max(1, wide));
        float y = line - 3.5F * size;
        if (name.text.isEmpty()) c.boldCentered(name.focused ? "" : Canvas.say("list_name"), Canvas.MIDDLE, y, size, Canvas.FAINT);
        c.boldCentered(name.text, Canvas.MIDDLE, y, size, color);
        if (name.focused && net.minecraft.util.Util.getMeasuringTimeMs() / 500 % 2 == 0)
            c.rect(Canvas.MIDDLE - wide * size / 2 + c.boldWidth(name.text.substring(0, name.caret())) * size, y - 0.7F, 0.5F, 8.6F * size, color);
    }

    private interface Choice {
        void draw(int which, float middle, float line);
    }

    private static void choices(Rows r, int count, Choice each) {
        int across = Canvas.columns(ACROSS);
        float step = (Rows.WIDE - 3) / across, row = 10.4F;
        r.tall((count + across - 1) / across * row + 3);
        for (int i = 0; i < count; i++) each.draw(i, Rows.LEFT + 1.5F + (i % across + 0.5F) * step, r.y + 1.5F + (i / across + 0.5F) * row);
        r.end();
    }

    private static void ring(Canvas c, boolean on, float middle, float line) {
        if (!on) return;
        c.disc(middle, line, ROUND + 1.2F, Canvas.FAINT);
        c.disc(middle, line, ROUND + 0.6F, Canvas.CARD);
    }
}
