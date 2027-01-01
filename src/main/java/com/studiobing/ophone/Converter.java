package com.studiobing.ophone;

import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;

/** The part of the calculator that turns one unit into another: two amounts above the keys. Either can be put in, and the other one follows. */
final class Converter {
    private static final float FIRST = Canvas.TOP + 12, ROW = 19.5F, CHIPS = Tray.LIST - 1, LIST = CHIPS + 11.5F, LINE = 9.4F, HEADING = 8.6F;
    private static float RIGHT;

    static {
        Canvas.fit(() -> RIGHT = Canvas.RIGHT - 5.5F);
    }

    private static final int SOFT = 0xFF8E8E93;

    final Sums sums = new Sums();
    private final Units.Unit[] units = new Units.Unit[2];
    /** Which one is being put in, and which one another unit is being chosen for. */
    private int edits, chooses;
    private final Tray tray = new Tray();
    private final Page.Scroll list = new Page.Scroll();
    private final Runnable changed;

    /** @param changed told when another unit was chosen */
    Converter(@Nullable String from, @Nullable String to, Runnable changed) {
        this.changed = changed;
        units[0] = Units.of(from, "items");
        units[1] = Units.of(to, "stacks");
        if (units[1].group() != units[0].group()) units[1] = Units.partner(units[0]);
        sums.digit('1');
    }

    String unit(int which) {
        return units[which].key();
    }

    boolean shows() {
        return tray.shows();
    }

    void rest() {
        tray.gone();
    }

    boolean back() {
        if (!tray.isOpen()) return false;
        tray.close();
        return true;
    }

    void slide(float by) {
        list.by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return tray.sheet(from, down, from.y > LIST && list.at > 0);
    }

    private @Nullable BigDecimal other() {
        BigDecimal value = sums.value();
        return value == null ? null : Units.convert(value, units[edits], units[1 - edits]);
    }

    /** What the other one is. */
    String shown() {
        BigDecimal other = other();
        return other == null ? "–" : Sums.write(other);
    }

    private void edit(int which) {
        if (which == edits) return;
        BigDecimal value = other();
        edits = which;
        sums.clear();
        if (value != null) sums.put(new BigDecimal(Sums.write(value).replace(",", "").replace("e", "E")));
    }

    private void swap() {
        Units.Unit first = units[0];
        units[0] = units[1];
        units[1] = first;
        changed.run();
    }

    void draw(Canvas c) {
        for (int i = 0; i < 2; i++) {
            int one = i;
            float y = FIRST + i * ROW;
            String text = i == edits ? sums.shown() : shown();
            float size = 1.3F, wide = 49;
            size = Within.of(wide / Math.max(1, Script.width(c, text)), 0.6F, size);
            int color = i == edits ? Canvas.WHITE : SOFT;
            if (c.lit(c.spot(Canvas.X + 18, y, RIGHT - Canvas.X - 18, 12, () -> edit(one))) && i != edits) color = 0xFFC7C7CC;
            Script.right(c, Script.end(c, text, wide / size), RIGHT, y + 11.2F - 7 * size, size, color);
            // Its unit is a button.
            String name = units[i].title();
            float small = 0.42F, long_ = c.width(name) * small;
            boolean lit = c.lit(c.spot(RIGHT - long_ - 7, y + 12.2F, long_ + 9, 6.6F, () -> choose(one)));
            int orange = lit ? 0xFFFFC266 : 0xFFFF9F0A;
            c.text(name, RIGHT - 4.4F - long_, y + 14, small, orange);
            c.mark(Canvas.Mark.UP, RIGHT - 3.2F, y + 12.8F, 3, orange);
            c.mark(Canvas.Mark.DOWN, RIGHT - 3.2F, y + 14.9F, 3, orange);
        }
        c.rect(Canvas.X + 18, FIRST + ROW, RIGHT - Canvas.X - 18, 0.25F, 0xFF3A3A3C);
        c.glassMark(Canvas.Mark.SORT, Canvas.X + 9.6F, FIRST + ROW, 10, this::swap);
    }

    // ---------------------------------------------------------------- choosing a unit

    private void choose(int which) {
        chooses = which;
        list.at = 0;
        // A little above the one that's chosen now.
        list.most = 10_000;
        list.at = Math.max(0, place(units[which]) - 30);
        tray.open();
    }

    private static float place(Units.Unit of) {
        float y = 0;
        for (Units.Group group : Units.Group.values()) {
            y += HEADING;
            for (Units.Unit unit : group.units) {
                if (unit == of) return y;
                y += LINE;
            }
        }
        return 0;
    }

    private void take(Units.Unit unit) {
        units[chooses] = unit;
        if (units[1 - chooses].group() != unit.group()) units[1 - chooses] = Units.partner(unit);
        tray.close();
        changed.run();
    }

    void above(Canvas c, float seconds) {
        if (!tray.shows()) return;
        tray.draw(c, seconds, () -> {
            c.clip(LIST, Canvas.BOTTOM);
            float y = LIST - list.at, first = y;
            Units.Group at = Units.Group.ITEMS;
            for (Units.Group group : Units.Group.values()) {
                if (y < LIST + 20) at = group;
                c.bold(group.title(), Canvas.X + 4, y + 3.4F, 0.42F, Canvas.SOFT);
                y += HEADING;
                for (Units.Unit unit : group.units) {
                    if (y < Canvas.BOTTOM && y + LINE > LIST) line(c, unit, y);
                    y += LINE;
                }
            }
            list.fit(y - first + Pose.HOME + 2, Canvas.BOTTOM - LIST);
            c.clip();
            tray.bar(c, Canvas.say("units"), Canvas.Mark.CROSS, null, false, 0, null);
            c.rect(Canvas.X, CHIPS - 0.1F, Canvas.WIDTH, LIST - CHIPS, Canvas.GROUND);
            chips(c, at);
        });
    }

    private void line(Canvas c, Units.Unit unit, float y) {
        boolean on = unit == units[chooses];
        c.row(Canvas.X, y, Canvas.WIDTH, LINE, () -> take(unit));
        float size = 0.43F, line = y + LINE / 2 - 3.5F * size;
        c.text(unit.title(), Canvas.X + 4, line, size, on ? Canvas.ORANGE : Canvas.INK);
        if (on) c.mark(Canvas.Mark.CHECK, Canvas.RIGHT - 9, y + LINE / 2 - 2.4F, 4.8F, Canvas.ORANGE);
        else c.right(unit.symbol(), Canvas.RIGHT - 4, line, 0.4F, Canvas.SOFT);
        c.rect(Canvas.X + 4, y + LINE - 0.12F, Canvas.WIDTH - 4, 0.24F, Canvas.LINE);
    }

    /** One symbol for each group, to jump there. */
    private void chips(Canvas c, Units.Group at) {
        Units.Group[] all = Units.Group.values();
        float x = Canvas.X + 4, each = (Canvas.WIDTH - 8) / all.length;
        c.box(x, CHIPS, Canvas.WIDTH - 8, 9.4F, 4.7F, Canvas.FILL);
        for (Units.Group group : all) {
            boolean lit = c.lit(c.spot(x, CHIPS - 0.5F, each, 10.4F, () -> list.at = Within.of(place(group.units.getFirst()) - HEADING, 0, list.most)));
            if (group == at) c.box(x + 0.4F, CHIPS + 0.6F, each - 0.8F, 8.2F, 3.8F, Canvas.GRAY);
            c.mark(group.mark, x + each / 2 - 2.3F, CHIPS + 2.4F, 4.6F, group == at ? Canvas.ORANGE : lit ? Canvas.INK : Canvas.SOFT);
            x += each;
        }
    }
}
