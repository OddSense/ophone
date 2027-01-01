package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.text.OrderedText;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What others did with this player's posts, and who follows them now. */
final class NewsView extends CubitPage.View {
    private static final float ROW = 14, LEFT = Canvas.X + 16;
    /** Everything after that is new. */
    private final long since;
    private final Map<Bit, List<OrderedText>> rows = new HashMap<>();
    private final Canvas.Width width = new Canvas.Width();

    NewsView(CubitPage page) {
        super(page);
        since = feed.looked();
    }

    @Override
    void draw(Canvas c) {
        c.back();
        List<Bit> all = feed.news();
        if (feed.unread() > 0) feed.looked();
        float top = Canvas.LIST, from = top + 1 - scroll.at, y = from;
        c.clip(top, Canvas.BOTTOM);
        boolean fresh = false, before = false;
        for (Bit one : all) {
            boolean now = one.time() > since;
            if (now && !fresh || !now && !before && fresh) {
                c.bold(Canvas.say(now ? "cubit.new" : "cubit.earlier"), Canvas.X + 4, y + 2, 0.44F, Canvas.INK);
                y += 7.5F;
            }
            fresh |= now;
            before |= !now;
            if (y + ROW > top && y < Canvas.BOTTOM) row(c, one, y);
            y += ROW;
        }
        if (all.isEmpty() && !page.waits(c, y + 26)) page.none(c, Canvas.Mark.HEART_OUT, "cubit.no_news", y + 26);
        scroll.fit(y - from + Canvas.BOTTOM - CubitPage.BAR + 2, Canvas.BOTTOM - top);
        c.clip();
        c.title(Canvas.say("cubit.news"), phone::back);
    }

    private void row(Canvas c, Bit one, float y) {
        Bit post = one.kind() == Bit.Kind.FOLLOW ? null : feed.post(one.about());
        boolean lit = c.lit(c.spot(Canvas.X, y, Canvas.WIDTH, ROW, () -> {
            if (post == null) page.person(one.player());
            else page.post(post);
        }));
        if (lit) c.rect(Canvas.X, y, Canvas.WIDTH, ROW, Canvas.FILL);
        page.face(c, one.player(), Canvas.X + 4, y + 2.2F, 9.6F);
        float room = Canvas.RIGHT - (post == null ? 4 : 14) - LEFT;
        if (width.changed()) this.rows.clear();
        List<OrderedText> rows = this.rows.computeIfAbsent(one, bit -> Letters.REGULAR.wrap(Feed.words(feed, bit), room / 0.38F));
        int shown = Math.min(2, rows.size());
        float at = y + (shown == 1 ? 3 : 1.4F);
        for (int i = 0; i < shown; i++, at += 3.9F) c.text(i == 1 && rows.size() > 2 ? Letters.REGULAR.of(c.fit(Canvas.plain(rows.get(1)) + "…", 0.38F, room, "…")) : rows.get(i), LEFT, at, 0.38F, Canvas.INK);
        c.text(Feed.ago(one.time()), LEFT, at + 0.2F, 0.32F, Canvas.SOFT);
        if (post != null) PostCards.picture(c, feed, post, Canvas.RIGHT - 12, y + 1.6F, 8, 10.6F, false);
    }
}
