package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/**
 * Emergency SOS over everything else on the glass: what can be slid while the key is held, the countdown, who has heard it so far, and somebody else who
 * needs help. All of it can be read at a glance, so there's never more on it than one large thing.
 */
final class SosScreen {
    static final int RED = 0xFFE8192C, DEEP = 0xFFA50E1E, GREEN = 0xFF30B255, LEAF = 0xFF1D7F3B;
    private static final float TRACK = 17, KNOB = 14.2F;
    private final Phone phone;
    private final Sos sos;
    private final Pull pull = new Pull();
    private float slid, from;
    private boolean drags;

    SosScreen(Phone phone, Sos sos) {
        this.phone = phone;
        this.sos = sos;
    }

    private Sos.@Nullable Alarm alarm() {
        Sos.Alarm one = sos.alarm();
        return one == null || one.seen ? null : one;
    }

    /** Whether nothing else on the glass can be used right now. */
    boolean covers() {
        return !phone.battery.dead() && !phone.sideways() && (sos.opened() || alarm() != null);
    }

    boolean back() {
        if (!covers()) return false;
        if (sos.state() == Sos.State.ON) sos.opened(false);
        else if (sos.opened()) sos.cancel();
        else sos.dismiss(alarm());
        return true;
    }

    // ---------------------------------------------------------------- the finger

    private static float left() {
        return Canvas.MIDDLE - wide() / 2;
    }

    private static float wide() {
        return Math.min(Canvas.WIDTH - 10, 80);
    }

    private static float line() {
        return Canvas.TOP + 21;
    }

    private static float way() {
        return wide() - KNOB - 2.8F;
    }

    boolean grabs(Vector2f at) {
        if (sos.state() != Sos.State.SLIDES || at.y < line() - 2 || at.y > line() + TRACK + 2 || at.x < left() + slid * way() - 2 || at.x > left() + slid * way() + KNOB + 6) return false;
        drags = true;
        from = at.x - slid * way();
        return true;
    }

    void drag(Vector2f at) {
        if (drags) slid = Math.clamp((at.x - from) / way(), 0, 1);
    }

    /** All the way calls right away. Anything less goes back. */
    void let() {
        boolean was = drags;
        drags = false;
        if (was && slid > 0.92F && sos.state() == Sos.State.SLIDES) sos.call();
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds) {
        boolean on = covers();
        pull.go(on, seconds * 14);
        if (!drags) slid = Phone.toward(slid, 0, seconds * 14);
        if (!on) return;
        c.cover();
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> {
        });
        Canvas.always(true, () -> {
            switch (sos.opened() ? sos.state() : Sos.State.NONE) {
                case SLIDES -> slides(c);
                case COUNTS -> counts(c);
                case ON -> on(c);
                case NOBODY -> nobody(c);
                case NONE -> alarm(c, alarm());
            }
        });
    }

    private static void away(Canvas c, String text, Runnable action) {
        float y = Canvas.BOTTOM - 27;
        boolean lit = c.lit(c.spot(Canvas.MIDDLE - 9, y - 9, 18, 24, action));
        c.disc(Canvas.MIDDLE, y, 7.6F, lit ? 0x70FFFFFF : 0x40FFFFFF);
        c.rim(Canvas.MIDDLE - 7.6F, y - 7.6F, 15.2F, 15.2F, 7.6F, 0.6F);
        c.mark(Canvas.Mark.CROSS, Canvas.MIDDLE - 3.6F, y - 3.6F, 7.2F, Canvas.WHITE);
        c.boldCentered(text, Canvas.MIDDLE, y + 10, 0.4F, Canvas.WHITE);
    }

    /** How much there's left of something, or how much there is already. */
    static void ring(Canvas c, float x, float y, float radius, float wide, float part) {
        c.arc(x, y, radius, wide, 0, 1, 0x40FFFFFF, 0x40FFFFFF);
        if (part <= 0) return;
        c.arc(x, y, radius, wide, 0, part, Canvas.WHITE, Canvas.WHITE);
        for (float end : new float[]{0, part}) c.disc(x + (float) Math.sin(Math.PI * 2 * end) * radius, y - (float) Math.cos(Math.PI * 2 * end) * radius, wide / 2, Canvas.WHITE);
    }

    private void slides(Canvas c) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0xDC * pull.part) << 24);
        float x = left(), y = line(), wide = wide();
        c.box(x, y, wide, TRACK, TRACK / 2, 0x42FFFFFF);
        c.rim(x, y, wide, TRACK, TRACK / 2, 0.6F);
        int seen = Math.round(0xE6 * Math.max(0, 1 - slid * 2.2F));
        String title = Canvas.say("sos.title");
        float room = wide - KNOB - 9, size = Math.min(0.5F, room / c.boldWidth(title));
        if (seen > 6) c.boldCentered(title, x + KNOB + 2 + (wide - KNOB - 4) / 2, y + TRACK / 2 - 3.5F * size, size, seen << 24 | 0xFFFFFF);
        float knob = x + 1.4F + slid * way() + KNOB / 2;
        c.disc(knob, y + TRACK / 2, KNOB / 2, 0xFFFF3B30);
        c.mark(Canvas.Mark.SOS, knob - 4.8F, y + TRACK / 2 - 4.8F, 9.6F, Canvas.WHITE);
        float part = sos.holds();
        if (part > 0) {
            float middle = Canvas.Y + Canvas.HEIGHT * 0.52F;
            ring(c, Canvas.MIDDLE, middle, 11, 1.7F, part);
            c.boldCentered(Canvas.say("sos.hold"), Canvas.MIDDLE, middle + 16.4F, 0.44F, 0xFFD6D6DC);
        }
        away(c, Canvas.say("cancel"), sos::cancel);
    }

    private void counts(Canvas c) {
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, RED, DEEP);
        String title = Canvas.say("sos.title");
        c.boldCentered(title, Canvas.MIDDLE, Canvas.TOP + 12, Math.min(0.62F, (Canvas.WIDTH - 10) / c.boldWidth(title)), Canvas.WHITE);
        float middle = Canvas.Y + Canvas.HEIGHT * 0.46F;
        ring(c, Canvas.MIDDLE, middle, 23, 2.4F, sos.left());
        c.boldCentered(String.valueOf(sos.count()), Canvas.MIDDLE, middle - 3.55F * 3.6F, 3.6F, Canvas.WHITE);
        away(c, Canvas.say("cancel"), sos::cancel);
    }

    private void nobody(Canvas c) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0xF0101012);
        float middle = Canvas.Y + Canvas.HEIGHT * 0.38F;
        c.disc(Canvas.MIDDLE, middle, 11, 0xFF48484A);
        c.mark(Canvas.Mark.SOS, Canvas.MIDDLE - 7.4F, middle - 7.4F, 14.8F, Canvas.WHITE);
        c.lines(Canvas.say("sos.nobody"), middle + 18, 0.56F, Canvas.WHITE);
        away(c, Canvas.say("done"), sos::cancel);
    }

    /** Rings that go out from it. */
    private static void waves(Canvas c, float middle, float radius, int color) {
        for (int i = 0; i < 3; i++) {
            float part = (Util.getMeasuringTimeMs() / 2400F + i / 3F) % 1;
            c.disc(Canvas.MIDDLE, middle, radius + 13 * part, Math.round(0x58 * (1 - part)) << 24 | color & 0xFFFFFF);
        }
    }

    private void on(Canvas c) {
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0xFF3A0A10, 0xFF101012, 0xFF101012);
        float middle = Canvas.TOP + 25;
        waves(c, middle, 9.4F, 0xFFFF3B30);
        c.disc(Canvas.MIDDLE, middle, 9.4F, 0xFFFF3B30);
        c.mark(Canvas.Mark.SOS, Canvas.MIDDLE - 6.4F, middle - 6.4F, 12.8F, Canvas.WHITE);
        c.boldCentered(Canvas.say("sos.active"), Canvas.MIDDLE, middle + 17.5F, 0.62F, Canvas.WHITE);
        c.centered(CallsPage.length((int) ((System.currentTimeMillis() - sos.since()) / 1000)), Canvas.MIDDLE, middle + 24, 0.42F, 0xFFB4B4BA);
        float x = Rows.LEFT, wide = Rows.WIDE, y = middle + 32, row = 12.4F;
        int most = Math.min(4, sos.helpers().size());
        c.box(x, y, wide, most * row, 5.6F, 0xFF2A2A2D);
        for (int i = 0; i < most; i++) {
            Sos.Helper one = sos.helpers().get(i);
            float at = y + i * row;
            Contacts.face(c, one.name, x + 3, at + 1.9F, 8.6F);
            String how = Canvas.say("sos." + one.how.name().toLowerCase(java.util.Locale.ROOT));
            int color = one.how == Sos.How.COMING ? 0xFF30D158 : one.how == Sos.How.SEEN ? Canvas.WHITE : 0xFF98989F;
            float needs = c.width(how) * 0.37F;
            c.right(how, x + wide - 4, at + row / 2 - 1.3F, 0.37F, color);
            c.text(c.fit(Contacts.name(one.name), 0.44F, wide - 21 - needs), x + 14.4F, at + row / 2 - 3.5F * 0.44F, 0.44F, Canvas.WHITE);
            if (i > 0) c.rect(x + 14.4F, at - 0.1F, wide - 14.4F, 0.2F, 0xFF3E3E42);
        }
        float to = Canvas.END - 18;
        pill(c, Canvas.say("sos.safe"), to, Canvas.WHITE, Canvas.BLACK, sos::safe);
        float corner = Canvas.RIGHT - 9;
        boolean lit = c.lit(c.spot(corner - 6, Canvas.TOP - 1, 12, 12, () -> sos.opened(false)));
        c.disc(corner, Canvas.TOP + 5, 4.6F, lit ? 0x60FFFFFF : 0x30FFFFFF);
        c.mark(Canvas.Mark.DOWN, corner - 2.5F, Canvas.TOP + 2.6F, 5, Canvas.WHITE);
    }

    private static void pill(Canvas c, String text, float y, int color, int ink, Runnable action) {
        float wide = Math.min(Canvas.WIDTH - 10, 76), x = Canvas.MIDDLE - wide / 2, high = 14;
        boolean lit = c.lit(c.spot(x, y, wide, high, action));
        c.box(x, y, wide, high, high / 2, lit ? Canvas.mix(color, 0xFF808080, 0.2F) : color);
        if (color >>> 24 < 200) c.rim(x, y, wide, high, high / 2, 0.6F);
        c.boldCentered(c.boldFit(text, 0.5F, wide - 8), Canvas.MIDDLE, y + high / 2 - 1.8F, 0.5F, ink);
    }

    /** Hearts, and who's attacking if that's known. */
    static float state(Canvas c, Sos.Alarm one, float x, float y, float size, float room, boolean middle, int color) {
        String hearts = one.hearts(), by = one.attacker();
        float mark = size * 9.5F, wide = mark + 1 + c.boldWidth(hearts) * size;
        String attacker = by == null ? "" : c.fit(by, size, room - wide - 7);
        float all = wide + (by == null ? 0 : 7 + c.width(attacker) * size), at = middle ? x - all / 2 : x;
        c.mark(Canvas.Mark.HEART, at, y - size * 1.4F, mark, color);
        c.bold(hearts, at + mark + 1, y, size, color);
        if (by == null) return all;
        c.mark(Canvas.Mark.SWORD, at + wide + 2, y - size * 0.7F, mark * 0.86F, color);
        c.text(attacker, at + wide + 7, y, size, color);
        return all;
    }

    static String end(Sos.End how) {
        return Canvas.say(switch (how) {
            case SAFE -> "sos.safe_now";
            case DIED -> "find.died";
            case OVER -> "sos.over";
            case LOST -> "sos.lost";
        });
    }

    private void alarm(Canvas c, Sos.@Nullable Alarm one) {
        if (one == null) return;
        boolean safe = one.end == Sos.End.SAFE, over = one.end != null && !safe;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, safe ? GREEN : over ? 0xFF3A3A3E : RED, safe ? LEAF : over ? 0xFF1C1C1F : DEEP);
        c.boldCentered(Canvas.say("sos.title"), Canvas.MIDDLE, Canvas.TOP + 5, 0.44F, 0xFFFFE3E5);
        float middle = Canvas.TOP + 25;
        if (one.end == null) waves(c, middle, 11.4F, Canvas.WHITE);
        c.disc(Canvas.MIDDLE, middle, 11.4F, Canvas.WHITE);
        Contacts.face(c, one.from, Canvas.MIDDLE - 10.4F, middle - 10.4F, 20.8F);
        c.boldCentered(c.boldFit(one.title(), 0.78F, Canvas.WIDTH - 10), Canvas.MIDDLE, middle + 16, 0.78F, Canvas.WHITE);
        if (one.end != null) {
            c.boldCentered(end(one.end), Canvas.MIDDLE, middle + 25, 0.52F, Canvas.WHITE);
            pill(c, Canvas.say("done"), Canvas.END - 18, Canvas.WHITE, Canvas.BLACK, () -> sos.dismiss(one));
            return;
        }
        state(c, one, Canvas.MIDDLE, middle + 25.4F, 0.46F, Canvas.WIDTH - 12, true, Canvas.WHITE);
        Toward way = one.way();
        float low = middle + 47;
        if (way == null) {
            c.mark(Canvas.Mark.GLOBE, Canvas.MIDDLE - 9, low - 9, 18, Canvas.WHITE);
            c.boldCentered(new Pin(0, null, 0, one.world).where(), Canvas.MIDDLE, low + 15.4F, 0.56F, Canvas.WHITE);
        } else {
            if (way.here()) c.mark(Canvas.Mark.CHECK, Canvas.MIDDLE - 9, low - 8, 18, Canvas.WHITE);
            else Toward.arrow(c, Canvas.MIDDLE, low, 22, way.turn(), Canvas.WHITE);
            c.boldCentered(way.here() ? way.words() : way.blocks(), Canvas.MIDDLE, low + 15.4F, 0.56F, Canvas.WHITE);
        }
        pill(c, Canvas.say("directions"), Canvas.END - 34, Canvas.WHITE, 0xFFC5101F, () -> sos.goes(one));
        pill(c, Canvas.say("sos.dismiss"), Canvas.END - 18, 0x38FFFFFF, Canvas.WHITE, () -> sos.dismiss(one));
    }
}
