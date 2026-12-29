package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/** Columns next to each other that spin under the finger, to choose a time or a date. They always come to rest on one of their values. */
final class Wheels {
    static final float ROW = 7.6F, HIGH = 37;
    /** How far one value is turned away from the next, and how large the drum is that they're on. */
    private static final double TURN = 0.41;
    private static final float DRUM = (float) (ROW / TURN), SIZE = 0.58F;

    /** One column. Its values are counted from 0. */
    static final class Column {
        final int count;
        /** The first one comes after the last one again. */
        final boolean around;
        final float wide;
        final IntFunction<String> name;
        /** What stays next to the number, like "min". */
        final String unit;
        /** Where it is, and where it goes. */
        private float at, goal, rest;

        private Column(int count, boolean around, float wide, IntFunction<String> name, String unit) {
            this.count = count;
            this.around = around;
            this.wide = wide;
            this.name = name;
            this.unit = unit;
        }

        int value() {
            int value = Math.round(goal);
            return around ? Math.floorMod(value, count) : Math.clamp(value, 0, count - 1);
        }

        void set(int value) {
            at = goal = value;
            rest = 0;
        }

        /** Turns there the short way. */
        void spin(int value) {
            int by = value - value();
            if (around && Math.abs(by) > count / 2) by -= Integer.signum(by) * count;
            goal = Math.round(goal) + by;
        }

        private void go(float to) {
            goal = around ? Math.round(to) : Math.clamp(Math.round(to), 0, count - 1);
        }
    }

    final List<Column> columns = new ArrayList<>();
    private float x, y = -1000, wide, room = 1;
    private @Nullable Column held;
    private float start, last, speed;
    private long before;
    private boolean moved;

    Column add(int count, boolean around, float wide, IntFunction<String> name, String unit) {
        Column column = new Column(count, around, wide, name, unit);
        columns.add(column);
        room = 0;
        for (Column one : columns) room += one.wide;
        return column;
    }

    /** It wasn't drawn this time, so no finger can be on it. */
    void gone() {
        y = -1000;
    }

    // ---------------------------------------------------------------- the finger

    boolean has(Vector2f at) {
        return at.y >= y && at.y < y + HIGH && at.x >= x && at.x < x + wide;
    }

    boolean held() {
        return held != null;
    }

    private @Nullable Column under(float at) {
        float from = x;
        for (Column column : columns) {
            from += column.wide / room * wide;
            if (at < from) return column;
        }
        return columns.isEmpty() ? null : columns.getLast();
    }

    void down(Vector2f at) {
        held = under(at.x);
        if (held != null) held.goal = held.at;
        start = last = at.y;
        speed = 0;
        moved = false;
        before = Util.getMeasuringTimeMs();
    }

    void drag(Vector2f at) {
        if (held == null) return;
        if (Math.abs(at.y - start) > 1.2F) moved = true;
        long now = Util.getMeasuringTimeMs();
        float by = (last - at.y) / ROW;
        if (now > before) {
            speed += (by / (now - before) - speed) * 0.5F;
            before = now;
        }
        held.at += by;
        // Past the last one it only gives way a little.
        if (!held.around) held.at = Math.clamp(held.at, -0.45F, held.count - 0.55F);
        held.goal = held.at;
        last = at.y;
    }

    void up(Vector2f at) {
        if (held == null) return;
        if (!moved) held.go(Math.round(held.at) + Math.round((at.y - y - HIGH / 2) / ROW));
        else held.go(held.at + (Util.getMeasuringTimeMs() - before > 90 ? 0 : Math.clamp(speed * 260, -count(held), count(held))));
        held = null;
    }

    private static float count(Column of) {
        return Math.max(12, of.count * 0.8F);
    }

    /** @param down in notches */
    void wheel(Vector2f at, double down) {
        Column column = under(at.x);
        if (column == null) return;
        column.rest += (float) down;
        int by = (int) column.rest;
        column.rest -= by;
        column.go(Math.round(column.goal) + by);
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float x, float y, float wide, float seconds) {
        this.x = x;
        this.y = y;
        this.wide = wide;
        float middle = y + HIGH / 2, from = x;
        c.box(x, middle - ROW / 2 - 0.3F, wide, ROW + 0.6F, 3.6F, Canvas.isDark() ? 0x1FFFFFFF : 0x12000000);
        for (Column column : columns) {
            float room = column.wide / this.room * wide;
            if (column != held) {
                column.at = Phone.toward(column.at, column.goal, seconds * 11);
                // So it never gets too large to be exact.
                if (column.around && column.at == column.goal) column.at = column.goal = Math.floorMod(Math.round(column.at), column.count);
            }
            column(c, column, from, room, middle);
            from += room;
        }
    }

    private static void column(Canvas c, Column column, float x, float room, float middle) {
        boolean unit = !column.unit.isEmpty();
        // Numbers with a unit end where it starts.
        float small = 0.42F, end = x + room / 2 - (unit ? 0.6F : 0);
        int first = (int) Math.floor(column.at) - 3;
        for (int i = first; i <= first + 7; i++) {
            if (!column.around && (i < 0 || i >= column.count)) continue;
            double turn = (i - column.at) * TURN;
            if (Math.abs(turn) > 1.45) continue;
            float near = (float) Math.cos(turn), size = SIZE * (0.7F + 0.3F * near), far = Math.abs(i - column.at);
            float strong = far < 0.5F ? 1 - far * 0.9F : 0.55F * near * near;
            int color = Math.round(255 * Math.clamp(strong, 0, 1)) << 24 | Canvas.INK & 0xFFFFFF;
            float y = middle + (float) Math.sin(turn) * DRUM - 3.5F * size;
            String text = column.name.apply(Math.floorMod(i, column.count));
            if (unit) Digits.right(c, Letters.REGULAR, text, end, y, size, color);
            else c.centered(text, end, y, size, color);
        }
        if (unit) c.bold(column.unit, end + 1.4F, middle - 3.5F * small + 0.4F, small, Canvas.INK);
    }
}
