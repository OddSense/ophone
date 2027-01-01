package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;

import java.util.List;
import java.util.function.Consumer;

/** Posts as small pictures, three next to each other, or more where there's room. */
final class PostGrid {
    static final float GAP = 0.8F;
    static int ACROSS;
    static float WIDE, TALL;

    static {
        Canvas.fit(() -> {
            ACROSS = Canvas.columns(3);
            WIDE = (Canvas.WIDTH - (ACROSS - 1) * GAP) / ACROSS;
            TALL = WIDE * 4 / 3;
        });
    }

    private PostGrid() {
    }

    /** @return where the last ones end */
    static float draw(Canvas c, Feed feed, List<Bit> posts, float y, float from, float to, Consumer<Bit> pick) {
        for (int i = 0; i < posts.size(); i++) {
            float x = Canvas.X + i % ACROSS * (WIDE + GAP), top = y + i / ACROSS * (TALL + GAP);
            if (top + TALL < from || top > to) continue;
            Bit post = posts.get(i);
            boolean lit = c.lit(c.spot(x, top, WIDE, TALL, () -> pick.accept(post)));
            PostCards.picture(c, feed, post, x, top, WIDE, TALL, false);
            if (lit) c.rect(x, top, WIDE, TALL, 0x26FFFFFF);
            if (post.shot().video()) c.mark(Canvas.Mark.PLAY, x + WIDE - 5.6F, top + 1.6F, 4, Canvas.WHITE);
        }
        return y + (posts.size() + ACROSS - 1) / ACROSS * (TALL + GAP);
    }
}
