package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;

import java.util.List;

/** What players have reported, for the one who decides about it: whether it stays, goes away for everybody, or takes whoever it's from along. */
final class ReviewView extends CubitPage.View {
    private static final float ROW = 43;

    ReviewView(CubitPage page) {
        super(page);
    }

    @Override
    void draw(Canvas c) {
        c.back();
        feed.unknown().forEach(feed::want);
        List<Bit> all = feed.judged();
        float top = Canvas.LIST, from = top + 1 - scroll.at, y = from;
        c.clip(top, Canvas.BOTTOM);
        for (Bit one : all) {
            if (y + ROW > top && y < Canvas.BOTTOM) row(c, one, y);
            y += ROW;
        }
        if (all.isEmpty() && !page.waits(c, y + 26)) page.none(c, Canvas.Mark.SHIELD, "cubit.no_reports", y + 26);
        scroll.fit(y - from + Canvas.BOTTOM - CubitPage.BAR + 2, Canvas.BOTTOM - top);
        c.clip();
        c.title(Canvas.say("cubit.reviews"), phone::back);
    }

    private void row(Canvas c, Bit one, float y) {
        boolean post = one.kind() == Bit.Kind.POST, photo = one.kind() == Bit.Kind.MEMBER;
        float left = Canvas.X + 4, x = post || photo ? left + 21 : left, room = Canvas.RIGHT - 4 - x;
        if (post) {
            c.spot(left, y + 2, 18.5F, 24.6F, () -> page.go(new PostsView(page, Canvas.say("cubit.post"), () -> List.of(one), one, null)));
            PostCards.picture(c, feed, one, left, y + 2, 18.5F, 24.6F, false);
            if (one.shot().video()) c.mark(Canvas.Mark.PLAY, left + 13, y + 3.4F, 4, Canvas.WHITE);
        }
        if (photo) phone.profiles.draw(c, one, left, y + 3, 18.5F);
        c.spot(x, y + 1, room, 6, () -> page.person(one.player()));
        String name = c.boldFit(feed.person(one.player()).name(), 0.44F, room - 16);
        c.bold(name, x, y + 2.6F, 0.44F, Canvas.INK);
        if (one.kind() == Bit.Kind.LIVE) c.link(Canvas.say("cubit.watch"), x + c.boldWidth(name) * 0.44F + 4, y + 2.8F, 0.4F, LiveScreen.RED, () -> page.live(one));
        int count = feed.reported(one.id());
        float line = y + 7.4F;
        c.text(Canvas.say(count == 1 ? "cubit.one_report" : "cubit.many_reports", count), x, line, 0.35F, Canvas.RED);
        for (var why : c.wrap(feed.reasons(one.id()), 0.35F, room)) if (line < y + 14) c.text(why, x, line += 3.7F, 0.35F, Canvas.SOFT);
        line += 4.6F;
        var rows = c.wrap(one.text(), 0.38F, room);
        for (int i = 0; i < rows.size() && line < y + 25; i++, line += 3.9F) c.text(rows.get(i), x, line, 0.38F, Canvas.INK);
        // As wide as their words need it.
        String[] words = {Canvas.say("cubit.keep"), Canvas.say("cubit.remove"), Canvas.say("cubit.ban")};
        Runnable[] does = {() -> feed.rule(one.id(), Bit.KEPT), () -> page.remove(one), () -> page.ban(one.player())};
        float size = 0.44F, more = Canvas.WIDTH - 8 - 3, at = y + 30, next = left;
        for (String word : words) more -= c.boldWidth(word) * size;
        for (int i = 0; i < words.length; i++) {
            float wide = c.boldWidth(words[i]) * size + more / words.length;
            boolean lit = c.lit(c.spot(next, at, wide, 8.6F, does[i]));
            c.box(next, at, wide, 8.6F, 4.3F, lit ? Canvas.mix(Canvas.FILL, Canvas.INK, 0.16F) : Canvas.FILL);
            c.boldCentered(words[i], next + wide / 2, at + 2.75F, size, i == 0 ? Canvas.INK : Canvas.RED);
            next += wide + 1.5F;
        }
        c.rect(Canvas.X, y + ROW - 0.8F, Canvas.WIDTH, 0.24F, Canvas.LINE);
    }
}
