package com.studiobing.ophone;

import net.minecraft.text.OrderedText;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** What goes on over the picture of a live: comments that push each other up, whoever has just come, and hearts that float away. */
final class AirTalk {
    private static final int MOST = 60, CAME = 3200, FLIES = 2600, POP = 700;
    private static final float TEXT = 0.38F, LINE = 3.9F, NAME = 0.33F, GAP = 1.1F;
    /** Everybody's hearts in a few colors, as long as they fit to each other. */
    private static final int[] COLORS = {0xFF2D55, 0xFF5E7A, 0x7F9BFF, 0x4169E1, 0xFF8FB1, 0xFF9F5A};

    private record Said(UUID who, List<OrderedText> rows, long since) {
        float high() {
            return 6.6F + rows.size() * LINE;
        }
    }

    private record Heart(long since, float x, float sway, float size, int color) {
    }

    private record Pop(float x, float y, long since) {
    }

    interface Press {
        void on(UUID who, float y);
    }

    private final Phone phone;
    private final List<Said> all = new ArrayList<>();
    private final List<Heart> hearts = new ArrayList<>();
    private final List<Pop> pops = new ArrayList<>();
    private @Nullable UUID came;
    private long cameAt;
    /** How far the last ones still have to go up. */
    private float slide;
    private float room = Canvas.WIDTH - 32;

    AirTalk(Phone phone) {
        this.phone = phone;
    }

    void say(UUID who, String text) {
        Said one = new Said(who, Letters.REGULAR.wrap(text, room / TEXT), Util.getMeasuringTimeMs());
        all.add(one);
        slide += one.high() + GAP;
        if (all.size() > MOST) all.removeFirst();
    }

    void join(UUID who) {
        came = who;
        cameAt = Util.getMeasuringTimeMs();
    }

    /** They come up one after the other, and not all of many. */
    void hearts(int many) {
        long now = Util.getMeasuringTimeMs();
        for (int i = 0; i < Math.min(many, 12) && hearts.size() < 40; i++) {
            hearts.add(new Heart(now + i * 130L, (float) Math.random(), (float) (Math.random() * 2 - 1), 4.4F + (float) Math.random() * 2.4F, COLORS[(int) (Math.random() * COLORS.length)]));
        }
    }

    /** A large one where the finger was. */
    void pop(float x, float y) {
        pops.add(new Pop(x, y, Util.getMeasuringTimeMs()));
        if (pops.size() > 6) pops.removeFirst();
    }

    /** Nobody wants to read anything of them anymore. */
    void hide(UUID who) {
        all.removeIf(one -> one.who.equals(who));
        if (who.equals(came)) came = null;
    }

    /**
     * @param bottom where the last one ends
     * @param high how much room there is for all of them
     */
    void draw(Canvas c, CubitPage page, float bottom, float high, float seconds, @Nullable Press press) {
        long now = Util.getMeasuringTimeMs();
        all.removeIf(one -> phone.feed.blocks(one.who));
        slide *= (float) Math.exp(-seconds * 13);
        if (slide < 0.05F) slide = 0;
        float left = Canvas.X + 3.5F, top = bottom - high, y = bottom + slide;
        if (came != null && now - cameAt < CAME) {
            float seen = Math.min(1, Math.min((now - cameAt) / 180F, (CAME - now + cameAt) / 400F));
            String text = Canvas.say("cubit.joined", phone.feed.person(came).name());
            text = c.boldFit(text, NAME, room);
            y -= 5.4F;
            bottom -= 5.4F;
            c.box(left, y, c.boldWidth(text) * NAME + 5, 5, 2.5F, part(CubitPage.COLOR, 0.72F * seen));
            c.bold(text, left + 2.5F, y + 1.35F, NAME, part(Canvas.WHITE, seen));
            y -= GAP;
        }
        for (int i = all.size() - 1; i >= 0 && y > top; i--) {
            Said one = all.get(i);
            y -= one.high();
            // New ones come from below, and the oldest ones fade away at the top.
            float seen = Math.clamp(Math.min((bottom - y) / one.high(), (y - top) / 7), 0, 1);
            if (seen > 0) row(c, page, one, left, y, seen, press);
            y -= GAP;
        }
        float right = Canvas.RIGHT - 9;
        hearts.removeIf(heart -> now - heart.since > FLIES);
        for (Heart heart : hearts) {
            float t = (now - heart.since) / (float) FLIES;
            if (t < 0) continue;
            float grow = Math.min(1, t * 9), size = heart.size * grow, x = right + (heart.x - 0.5F) * 6 + (float) Math.sin(t * 7 + heart.x * 6) * 3 * heart.sway, at = Canvas.BOTTOM - 28 - 62 * t;
            c.mark(Canvas.Mark.HEART, x - size / 2, at - size / 2, size, part(0xFF000000 | heart.color, Math.min(1, (1 - t) * 2.2F)));
        }
        pops.removeIf(pop -> now - pop.since > POP);
        for (Pop pop : pops) {
            float t = (now - pop.since) / (float) POP, grow = Math.min(1, t / 0.25F), size = 15 * (float) (1 + 1.7F * Math.pow(grow - 1, 3) + 0.7F * Math.pow(grow - 1, 2)), away = Math.max(0, (t - 0.5F) / 0.5F);
            c.mark(Canvas.Mark.HEART, pop.x - size / 2, pop.y - size / 2 - away * 9, size, part(LiveScreen.RED, 1 - away));
        }
    }

    private void row(Canvas c, CubitPage page, Said one, float x, float y, float seen, @Nullable Press press) {
        String name = phone.feed.person(one.who).name();
        float wide = c.boldWidth(c.boldFit(name, NAME, room)) * NAME;
        for (OrderedText text : one.rows) wide = Math.max(wide, Letters.REGULAR.width(Canvas.plain(text)) * TEXT);
        float high = one.high();
        boolean lit = press != null && c.lit(c.spot(x, y, wide + 13, high, () -> press.on(one.who, y)));
        c.box(x, y, wide + 13, high, 3.4F, part(lit ? 0xFF3A3A44 : Canvas.BLACK, 0.36F * seen));
        if (seen > 0.35F) page.face(c, one.who, x + 1.6F, y + 1.6F, 6.4F);
        c.bold(c.boldFit(name, NAME, room), x + 9.8F, y + 1.7F, NAME, part(one.who.equals(phone.feed.me()) ? 0xFFA9BEFF : 0xFFC9C9D2, seen));
        for (int i = 0; i < one.rows.size(); i++) c.text(one.rows.get(i), x + 9.8F, y + 5.3F + i * LINE, TEXT, part(Canvas.WHITE, seen));
    }

    /** That much of a color. */
    static int part(int color, float seen) {
        return Math.round((color >>> 24) * Math.clamp(seen, 0, 1)) << 24 | color & 0xFFFFFF;
    }
}
