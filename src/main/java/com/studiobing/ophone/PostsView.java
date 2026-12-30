package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/** Posts that were opened from somewhere, like the ones of one player, beginning with the one that was pressed. */
final class PostsView extends CubitPage.View {
    private final PostCards cards;
    private final String title;
    private final Supplier<List<Bit>> posts;
    private final HomeView.@Nullable Older older;
    private final HomeView.Older.@Nullable Asks asks;
    private @Nullable Bit start;
    private final long since = Util.getMeasuringTimeMs();

    /** @param asks how to get older ones, or null if that's all */
    PostsView(CubitPage page, String title, Supplier<List<Bit>> posts, @Nullable Bit start, HomeView.Older.@Nullable Asks asks) {
        super(page);
        this.title = title;
        this.posts = posts;
        this.start = start;
        this.asks = asks;
        older = asks == null ? null : new HomeView.Older();
        cards = new PostCards(page);
    }

    @Override
    void draw(Canvas c) {
        c.back();
        List<Bit> all = posts.get();
        if (start != null) {
            float far = 0;
            for (Bit one : all) {
                if (one.id().equals(start.id())) break;
                far += cards.high(one);
            }
            // How long it is only comes out once it's drawn.
            scroll.most = Float.MAX_VALUE;
            scroll.at = far;
            start = null;
        }
        float top = Canvas.LIST, from = top + 1 - scroll.at, y = from;
        c.clip(top, Canvas.BOTTOM);
        if (all.isEmpty()) {
            if (!page.waits(c, y + 26)) {
                if (Util.getMeasuringTimeMs() - since < 7000) CubitPage.waits(c, Canvas.MIDDLE, y + 40, Canvas.SOFT);
                else page.none(c, Canvas.Mark.IMAGE, "cubit.post_gone", y + 26);
            }
        } else y = cards.draw(c, all, y, top, Canvas.BOTTOM);
        if (older != null && !all.isEmpty() && older.go(this, all, asks)) {
            CubitPage.waits(c, Canvas.MIDDLE, y + 4, Canvas.SOFT);
            y += 8;
        }
        scroll.fit(y - from + Canvas.BOTTOM - CubitPage.BAR + 4, Canvas.BOTTOM - top);
        c.clip();
        c.title(title, phone::back);
    }
}
