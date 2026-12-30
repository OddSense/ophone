package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;

/** The popups on a photo that say who's in it: a dark bubble with a name for everybody, and an arrow that points at them. They come and go with a press on the photo. */
final class NameTags {
    private static final float HIGH = 6.9F, ROUND = 1.2F, SIDE = 1.9F, TEXT = 0.42F, WIDE = 3.7F, TIP = 1.35F, EDGE = 1, AWAY = 4.2F;
    private static final int BACK = 0xF0101012;
    /** How far a bubble goes to the side to make room for another one, as a part of what its arrow allows. */
    private static final float[] ASIDE = {0, -0.3F, 0.3F, -0.65F, 0.65F, -1, 1};

    /** Where a bubble goes, and where its arrow points. */
    record Place(Bit.Tag tag, float tipX, float tipY, float left, float top, float wide, boolean above) {
        /** How much of another one it would cover. */
        private float covers(Place other) {
            float across = Math.min(left + wide, other.left + other.wide) - Math.max(left, other.left), down = Math.min(top + HIGH, other.top + HIGH) - Math.max(top, other.top);
            return across > 0 && down > 0 ? across * down : 0;
        }

        private boolean covers(float x, float y) {
            return x > left && x < left + wide && y > top && y < top + HIGH;
        }
    }

    private final Set<String> open = new HashSet<>();
    private final Map<String, Pull> parts = new HashMap<>();
    private final long[] frame = {0};
    private float seconds;

    /** Once before each picture. */
    void step() {
        seconds = MessagesPage.seconds(frame);
    }

    void turn(String photo) {
        if (!open.remove(photo)) open.add(photo);
    }

    /**
     * Finds a place for all of them on the photo. A bubble hangs below the player, so their face can be seen, or is above them if there's no room.
     *
     * @param wide how much room a name needs
     */
    static List<Place> lay(List<Bit.Tag> tags, ToDoubleFunction<String> wide, float x, float y, float width, float height) {
        List<Bit.Tag> all = tags.stream().filter(Bit.Tag::placed).sorted(Comparator.comparingDouble(Bit.Tag::y)).toList();
        List<Place> done = new ArrayList<>();
        for (Bit.Tag tag : all) {
            float room = Math.min(width - 2 * EDGE, (float) wide.applyAsDouble(tag.name())), half = WIDE / 2 + ROUND, tipX = Math.clamp(x + tag.x() * width, x + EDGE + half, x + width - EDGE - half);
            float tipY = Math.clamp(y + tag.y() * height, y + EDGE, y + height - EDGE);
            Place best = null;
            float least = Float.MAX_VALUE;
            for (boolean above : new boolean[]{false, true}) {
                float top = above ? tipY - TIP - HIGH : tipY + TIP;
                float bad = (above ? 3 : 0) + (top < y + EDGE || top + HIGH > y + height - EDGE ? 10_000 : 0);
                for (float aside : ASIDE) {
                    float left = Math.clamp(tipX - room / 2 + aside * (room / 2 - half), x + EDGE, x + width - EDGE - room);
                    Place one = new Place(tag, tipX, tipY, left, top, room, above);
                    float much = bad + Math.abs(aside) * 2;
                    for (Place other : done) {
                        float covered = one.covers(other);
                        if (covered > 0) much += 20 + covered;
                        if (other.covers(tipX, tipY + (above ? -0.5F : 0.5F))) much += 5;
                    }
                    for (Bit.Tag other : all) if (other != tag && one.covers(x + other.x() * width, y + other.y() * height)) much += 6;
                    if (much >= least) continue;
                    least = much;
                    best = one;
                }
            }
            if (best != null) done.add(best);
        }
        return done;
    }

    /** The same people on a photo that's only shown as far as its place goes. Whoever is beyond that isn't pointed at. */
    static List<Bit.Tag> shown(List<Bit.Tag> tags, float shape, float room) {
        float u = shape > room ? room / shape : 1, v = shape > room ? 1 : shape / room;
        if (u == 1 && v == 1) return tags;
        return tags.stream().filter(Bit.Tag::placed).map(one -> new float[]{0.5F + (one.x() - 0.5F) / u, 0.5F + (one.y() - 0.5F) / v, tags.indexOf(one)})
            .filter(at -> at[0] >= 0 && at[0] <= 1 && at[1] >= 0 && at[1] <= 1).map(at -> tags.get((int) at[2]).at(at[0], at[1])).toList();
    }

    /**
     * Draws the ones of a photo, as far as they're there.
     *
     * @param press what a press on one of them does
     * @param away  takes somebody out of it, with a cross next to the name, or null if that's not possible
     */
    void draw(Canvas c, String photo, List<Bit.Tag> tags, float x, float y, float width, float height, Consumer<Bit.Tag> press, @Nullable Consumer<Bit.Tag> away) {
        boolean on = open.contains(photo);
        Pull pull = parts.get(photo);
        if (pull == null) {
            if (!on) return;
            parts.put(photo, pull = new Pull());
        }
        pull.go(on, seconds * 17);
        if (pull.part < 0.02F) {
            if (!on) parts.remove(photo);
            return;
        }
        float extra = away == null ? 0 : AWAY;
        for (Place one : lay(tags, name -> c.boldWidth(name) * TEXT + 2 * SIDE + extra, x, y, width, height)) bubble(c, one, on, pull.part, extra, press, away);
    }

    private static void bubble(Canvas c, Place one, boolean on, float part, float extra, Consumer<Bit.Tag> press, @Nullable Consumer<Bit.Tag> away) {
        // It jumps out of its tip, a little too far at first.
        float size = on ? part + 0.16F * (float) Math.sin(part * Math.PI) : 0.7F + 0.3F * part;
        int seen = Math.round(255 * Math.min(1, part * 1.6F));
        Paint.Shift was = c.paint.shift();
        if (part < 1) c.paint.shift(new Paint.Shift(was.x() + one.tipX * (1 - size) * was.size(), was.y() + one.tipY * (1 - size) * was.size(), size * was.size()));
        boolean lit = on && part > 0.9F && c.lit(c.spot(one.left, one.top - (one.above ? 0 : TIP), one.wide - extra, HIGH + TIP, () -> press.accept(one.tag)));
        int back = faded(lit ? 0xF02C2C30 : BACK, seen);
        float base = one.above ? one.top + HIGH - 0.1F : one.top + 0.1F, tip = one.tipY, half = WIDE / 2;
        c.box(one.left, one.top, one.wide, HIGH, ROUND, back);
        // The very tip is a little round.
        if (one.above) c.shape(new float[]{one.tipX - half, one.tipX + half, one.tipX + 0.35F, one.tipX - 0.35F}, new float[]{base, base, tip, tip}, back);
        else c.shape(new float[]{one.tipX - 0.35F, one.tipX + 0.35F, one.tipX + half, one.tipX - half}, new float[]{tip, tip, base, base}, back);
        c.bold(c.boldFit(one.tag.name(), TEXT, one.wide - 2 * SIDE - extra + 0.5F), one.left + SIDE, one.top + HIGH / 2 - 3.5F * TEXT, TEXT, faded(Canvas.WHITE, seen));
        if (away != null) {
            float middle = one.left + one.wide - SIDE - 1.5F;
            boolean over = on && part > 0.9F && c.lit(c.spot(one.left + one.wide - extra - 0.6F, one.top - 1, extra + 1.6F, HIGH + 2, () -> away.accept(one.tag)));
            c.mark(Canvas.Mark.CROSS, middle - 1.7F, one.top + HIGH / 2 - 1.7F, 3.4F, faded(over ? 0xFFC8C8CE : Canvas.WHITE, seen));
        }
        c.paint.shift(was);
    }

    private static int faded(int color, int seen) {
        return (color >>> 24) * seen / 255 << 24 | color & 0xFFFFFF;
    }

    /** The round button in a corner of a photo or a video that has somebody in it. */
    static void button(Canvas c, float middleX, float middleY, Runnable action) {
        boolean lit = c.lit(c.spot(middleX - 5, middleY - 5, 10, 10, action));
        c.disc(middleX, middleY, 3.4F, lit ? 0xB03A3A3C : 0x8C1C1C1E);
        c.mark(Canvas.Mark.PERSON_CIRCLE, middleX - 2.1F, middleY - 2.1F, 4.2F, Canvas.WHITE);
    }
}
