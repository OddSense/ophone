package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A list of players, like everybody who follows somebody. */
final class PeopleView extends CubitPage.View {
    private final String title, does;
    private final Supplier<List<UUID>> who;
    private final @Nullable Consumer<UUID> action;

    /** @param does what the button next to each one says, or nothing for the one to follow them */
    PeopleView(CubitPage page, String title, Supplier<List<UUID>> who, String does, @Nullable Consumer<UUID> action) {
        super(page);
        this.title = title;
        this.who = who;
        this.does = does;
        this.action = action;
    }

    @Override
    void draw(Canvas c) {
        c.back();
        float top = Canvas.LIST, from = top + 1 - scroll.at, y = from;
        c.clip(top, Canvas.BOTTOM);
        List<UUID> all = who.get();
        for (UUID one : all) {
            if (y + CubitPage.ROW > top && y < Canvas.BOTTOM) {
                if (action == null) page.person(c, one, y);
                else page.person(c, one, y, does, Canvas.FILL, () -> action.accept(one));
            }
            y += CubitPage.ROW;
        }
        if (all.isEmpty()) c.lines(Canvas.say("cubit.nobody"), top + 34, 0.5F, Canvas.SOFT);
        scroll.fit(y - from + Canvas.BOTTOM - CubitPage.BAR + 2, Canvas.BOTTOM - top);
        c.clip();
        c.title(title, phone::back);
    }
}
