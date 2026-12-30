package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;

/** What can be changed about Cubit, and the way out of it. */
final class CubitOptions extends CubitPage.View {
    CubitOptions(CubitPage page) {
        super(page);
    }

    @Override
    void draw(Canvas c) {
        c.grouped();
        c.clip(Canvas.LIST, Canvas.BOTTOM);
        float from = Canvas.LIST + 2 - scroll.at;
        Rows rows = new Rows(c, from);
        Look look = phone.look();
        rows.card(2);
        rows.toggle(Canvas.Mark.BELL, Canvas.RED, Canvas.say("cubit.news"), look.cubitNews, () -> {
            look.cubitNews = !look.cubitNews;
            phone.settings.changed();
        });
        rows.more(Canvas.Mark.EYE_OFF, Canvas.SOFT, Canvas.say("cubit.blocked_players"), String.valueOf(feed.blocked().size()),
            () -> page.go(new PeopleView(page, Canvas.say("cubit.blocked_players"), feed::blocked, Canvas.say("cubit.unblock"), one -> feed.block(one, false))));
        rows.end();
        if (feed.cubit.decides()) {
            rows.card(2);
            rows.more(Canvas.Mark.SHIELD, Canvas.BLUE, Canvas.say("cubit.reviews"), String.valueOf(feed.judged().size() + feed.unknown().size()), () -> page.go(new ReviewView(page)));
            rows.more(Canvas.Mark.PERSON, Canvas.SOFT, Canvas.say("cubit.banned_players"), String.valueOf(feed.banned().size()),
                () -> page.go(new PeopleView(page, Canvas.say("cubit.banned_players"), feed::banned, Canvas.say("cubit.unban"), one -> feed.rule(one.toString(), Bit.KEPT))));
            rows.end();
        }
        rows.card(1);
        rows.act(Canvas.say("cubit.turn_off"), Canvas.RED, () -> page.ask(Ask.sure(Canvas.say("cubit.turn_off") + "?", Canvas.say("cubit.turn_off_info"), Canvas.say("turn_off"), () -> page.turn(false))));
        rows.end();
        scroll.fit(rows.y - from + Canvas.BOTTOM - CubitPage.BAR + 2, Canvas.BOTTOM - Canvas.LIST);
        c.clip();
        c.title(Canvas.say("app.settings"), phone::back);
    }
}
