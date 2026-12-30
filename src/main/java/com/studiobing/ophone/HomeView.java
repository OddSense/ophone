package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** The newest posts, either everybody's or only those of players who are followed, and what's still on its way out. */
final class HomeView extends CubitPage.View {
    private static final float SWITCH = 9.5F, SENDING = 13, LIVES = 22;
    private static final int ACROSS = 4;
    private final PostCards cards;
    private boolean following;
    private List<Bit> shown = List.of();
    private final Older everybody = new Older(), followed = new Older();

    HomeView(CubitPage page) {
        super(page);
        cards = new PostCards(page);
    }

    /** Asks for more once somebody gets near the end of what's here. */
    static final class Older {
        private long next = -1;
        private boolean asks;

        interface Asks {
            void ask(long before, java.util.function.LongConsumer done);
        }

        /** @return whether something may still come */
        boolean go(CubitPage.View view, List<Bit> have, Asks how) {
            if (next == 0) return false;
            if (asks || !view.feed.cubit.connected() || view.scroll.at < view.scroll.most - 90) return true;
            asks = true;
            long before = next > 0 ? next : have.isEmpty() ? System.currentTimeMillis() : have.getLast().time();
            how.ask(before, more -> {
                next = more;
                asks = false;
            });
            return true;
        }
    }

    private void turn(boolean to) {
        following = to;
        scroll.at = 0;
        shown = List.of();
    }

    @Override
    void draw(Canvas c) {
        c.back();
        List<Bit> now = following ? feed.following() : feed.newest();
        // Whoever has scrolled down keeps reading, and the new ones wait at the top.
        long first = scroll.at < 3 || shown.isEmpty() ? Long.MAX_VALUE : shown.getFirst().time();
        shown = first == Long.MAX_VALUE ? now : now.stream().filter(post -> post.time() <= first).toList();
        int fresh = now.size() - shown.size();

        float top = Canvas.LARGE, from = top + 1 - scroll.at, y = from;
        c.clip(top, Canvas.BOTTOM);
        choice(c, y);
        y += SWITCH + 3.5F;
        y = lives(c, y);
        for (Feed.Sending one : List.copyOf(feed.sending())) {
            sending(c, one, y);
            y += SENDING;
        }
        if (shown.isEmpty()) {
            if (!page.waits(c, y + 26)) y = following ? suggest(c, y + 8) : page.none(c, Canvas.Mark.IMAGE, "cubit.no_posts", y + 20);
        } else y = cards.draw(c, shown, y, top, Canvas.BOTTOM);
        List<UUID> whose = following ? Stream.concat(Stream.of(feed.me()), feed.followed(feed.me()).stream()).toList() : List.of();
        boolean more = !shown.isEmpty() && (following ? followed.go(this, shown, (before, done) -> feed.cubit.of(whose, before, done)) : everybody.go(this, shown, feed::older));
        if (more) {
            CubitPage.waits(c, Canvas.MIDDLE, y + 4, Canvas.SOFT);
            y += 8;
        }
        scroll.fit(y - from + Canvas.BOTTOM - CubitPage.BAR + 4, Canvas.BOTTOM - top);
        c.clip();
        c.large(Canvas.say("app.cubit"));
        head(c);
        if (fresh > 0) fresh(c);
    }

    private void head(Canvas c) {
        c.titleButton(Canvas.Mark.HEART_OUT, true, () -> page.go(new NewsView(page)));
        c.badge(feed.unread(), Canvas.RIGHT - 1.4F, Canvas.TOP - 0.6F, 0.34F);
        int judged = feed.cubit.decides() ? feed.judged().size() + feed.unknown().size() : 0;
        if (judged == 0) return;
        c.glassMark(Canvas.Mark.SHIELD, Canvas.RIGHT - 20, Canvas.TOP + 5.6F, 9.4F, () -> page.go(new ReviewView(page)));
        c.badge(judged, Canvas.RIGHT - 13.4F, Canvas.TOP - 0.6F, 0.34F);
    }

    private void choice(Canvas c, float y) {
        float left = Canvas.X + 4, wide = Canvas.WIDTH - 8, half = wide / 2;
        c.box(left, y, wide, SWITCH, SWITCH / 2, Canvas.FILL);
        for (int i = 0; i < 2; i++) {
            boolean one = i == 1, on = following == one, lit = c.lit(c.spot(left + i * half, y, half, SWITCH, () -> turn(one)));
            if (on) c.box(left + i * half + 0.8F, y + 0.8F, half - 1.6F, SWITCH - 1.6F, SWITCH / 2 - 0.8F, Canvas.isDark() ? 0xFF636366 : Canvas.WHITE);
            c.boldCentered(Canvas.say(one ? "cubit.following" : "cubit.for_you"), left + i * half + half / 2, y + SWITCH / 2 - 1.45F, 0.41F, on || lit ? Canvas.INK : Canvas.SOFT);
        }
    }

    /** Whoever is live right now. The last place is for everybody else if there are more. */
    private float lives(Canvas c, float y) {
        List<Bit> all = following ? feed.lives().stream().filter(one -> feed.follows(one.player())).toList() : feed.lives();
        if (all.isEmpty()) return y;
        float wide = (Canvas.WIDTH - 5) / ACROSS, size = 11.2F;
        boolean more = all.size() > ACROSS;
        for (int i = 0; i < Math.min(ACROSS, all.size()); i++) {
            float x = Canvas.X + 2.5F + i * wide, middle = x + wide / 2;
            if (more && i == ACROSS - 1) {
                boolean lit = c.lit(c.spot(x, y, wide, LIVES, () -> page.go(new PeopleView(page, Canvas.say("cubit.lives"), () -> feed.lives().stream().map(Bit::player).toList(), Canvas.say("cubit.watch"), who -> {
                    Bit live = feed.live(who);
                    if (live != null) page.live(live);
                }))));
                c.disc(middle, y + 2 + size / 2, size / 2 + 0.6F, lit ? Canvas.GRAY : Canvas.FILL);
                c.boldCentered("+" + (all.size() - ACROSS + 1), middle, y + 2 + size / 2 - 1.75F, 0.5F, Canvas.INK);
                continue;
            }
            Bit one = all.get(i);
            c.spot(x, y, wide, LIVES, () -> page.live(one));
            LiveScreen.ring(c, page, one.player(), middle - size / 2, y + 2, size);
            c.centered(c.fit(feed.person(one.player()).name(), 0.31F, wide - 1.5F), middle, y + size + 4.4F, 0.31F, Canvas.INK);
        }
        return y + LIVES;
    }

    private void fresh(Canvas c) {
        String text = Canvas.say("cubit.new_posts");
        float wide = c.boldWidth(text) * 0.4F + 13, y = Canvas.LARGE + 2.5F, x = Canvas.MIDDLE - wide / 2;
        boolean lit = c.lit(c.spot(x, y, wide, 9, this::top));
        c.box(x, y, wide, 9, 4.5F, lit ? Canvas.mix(CubitPage.COLOR, Canvas.WHITE, 0.15F) : CubitPage.COLOR);
        c.mark(Canvas.Mark.UP, x + 3, y + 2.6F, 3.8F, Canvas.WHITE);
        c.bold(text, x + 8.4F, y + 3.1F, 0.4F, Canvas.WHITE);
    }

    /** One of this phone's own, on its way or not. */
    private void sending(Canvas c, Feed.Sending one, float y) {
        float x = Canvas.X + 4;
        Path photo = phone.photos.named(one.photo);
        Photos.@Nullable Shown small = photo == null ? null : phone.photos.small(photo);
        c.box(x, y, 9.5F, 9.5F, 2.4F, Canvas.FILL);
        if (small != null) PhotosPage.picture(c, small, x, y, 9.5F, 9.5F, 2.4F);
        if (one.busy) {
            c.bold(Canvas.say("cubit.posting"), x + 13, y + 1.2F, 0.4F, Canvas.INK);
            float wide = Canvas.RIGHT - 5 - x - 13;
            c.box(x + 13, y + 6.4F, wide, 1.2F, 0.6F, Canvas.FILL);
            c.box(x + 13, y + 6.4F, Math.max(1.2F, wide * feed.part(one)), 1.2F, 0.6F, CubitPage.COLOR);
            return;
        }
        c.bold(Canvas.say("cubit.not_posted"), x + 13, y + 3.3F, 0.4F, Canvas.INK);
        c.glassMark(Canvas.Mark.RELOAD, Canvas.RIGHT - 19, y + 4.75F, 8, () -> feed.send(one));
        c.glassMark(Canvas.Mark.CROSS, Canvas.RIGHT - 8.5F, y + 4.75F, 8, () -> feed.forget(one));
    }

    /** Players who others follow, for whoever doesn't follow anybody. */
    private float suggest(Canvas c, float y) {
        y = c.lines(Canvas.say("cubit.follow_some"), y + 6, 0.5F, Canvas.SOFT) + 5;
        for (UUID one : feed.suggested()) {
            page.person(c, one, y);
            y += CubitPage.ROW;
        }
        return y;
    }
}
