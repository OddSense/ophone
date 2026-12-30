package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.util.Util;

import java.util.List;

/** What others like right now, and a search for players and for words. */
final class ExploreView extends CubitPage.View {
    private static final float SEARCH = Canvas.TOP + 1, FROM = SEARCH + 12.5F;
    private static final int PLAYERS = 6;
    private final Field search = new Field(40);
    /** It stays in its order while somebody's looking at it. */
    private List<Bit> shown = List.of();
    private long opened = Util.getMeasuringTimeMs(), typed;
    private String asked = "";
    private final HomeView.Older older = new HomeView.Older();

    ExploreView(CubitPage page) {
        super(page);
        search.accent = CubitPage.COLOR;
    }

    @Override
    void top() {
        super.top();
        opened = Util.getMeasuringTimeMs();
    }

    @Override
    Field field() {
        return search;
    }

    @Override
    void typed() {
        typed = Util.getMeasuringTimeMs();
        scroll.at = 0;
    }

    @Override
    boolean back() {
        if (!search.focused && search.text.isEmpty()) return false;
        search.set("", false);
        search.focused = false;
        scroll.at = 0;
        return true;
    }

    @Override
    void draw(Canvas c) {
        c.back();
        String words = search.text.strip();
        long now = Util.getMeasuringTimeMs();
        if (words.length() > 1 && !words.equals(asked) && now - typed > 350) {
            asked = words;
            feed.cubit.find(words, () -> {
            });
        }
        float from = FROM - scroll.at, y = from;
        c.clip(FROM, Canvas.BOTTOM);
        y = words.isEmpty() ? popular(c, y, now) : found(c, words, y);
        scroll.fit(y - from + Canvas.BOTTOM - CubitPage.BAR + 2, Canvas.BOTTOM - FROM);
        c.clip();
        c.rect(Canvas.X, Canvas.TOP, Canvas.WIDTH, FROM - Canvas.TOP, Canvas.BACK);
        float left = Canvas.X + 4, wide = Canvas.WIDTH - 8 - (search.focused || !words.isEmpty() ? 12 : 0);
        c.spot(left, SEARCH, wide, 10, () -> search.focused = true);
        c.box(left, SEARCH, wide, 10, 5, Canvas.FILL);
        c.mark(Canvas.Mark.SEARCH, left + 3, SEARCH + 2.5F, 5, Canvas.SOFT);
        search.draw(c, left + 6, SEARCH, wide - 8, 10, Canvas.say("cubit.search"), 0);
        if (wide < Canvas.WIDTH - 8) c.glassMark(Canvas.Mark.CROSS, Canvas.RIGHT - 9, SEARCH + 5, 9.4F, this::back);
    }

    private float popular(Canvas c, float y, long now) {
        if (now - opened < 5000 && scroll.at < 2 || shown.isEmpty()) shown = feed.popular();
        List<Bit> posts = shown.stream().filter(post -> feed.post(post.id()) != null && feed.shows(post)).toList();
        if (posts.isEmpty()) {
            if (!page.waits(c, y + 30)) page.none(c, Canvas.Mark.IMAGE, "cubit.no_posts", y + 30);
            return y;
        }
        y = grid(c, posts, y);
        if (older.go(this, feed.newest(), feed::older)) return y;
        // Whatever has come since is at the end.
        if (feed.newest().size() > shown.size()) shown = java.util.stream.Stream.concat(shown.stream(), feed.popular().stream()).distinct().toList();
        return y;
    }

    private float grid(Canvas c, List<Bit> posts, float y) {
        return PostGrid.draw(c, feed, posts, y, FROM, Canvas.BOTTOM, post -> {
            search.focused = false;
            page.go(new PostsView(page, Canvas.say("cubit.explore"), () -> posts.stream().filter(one -> feed.post(one.id()) != null && feed.shows(one)).toList(), post, null));
        });
    }

    private float found(Canvas c, String words, float y) {
        List<Feed.Person> players = feed.found(words);
        List<Bit> posts = feed.about(words);
        for (Feed.Person one : players.subList(0, Math.min(PLAYERS, players.size()))) {
            page.person(c, one.player(), y);
            y += CubitPage.ROW;
        }
        if (!posts.isEmpty()) y = grid(c, posts, y + (players.isEmpty() ? 0 : 2));
        else if (players.isEmpty()) c.lines(Canvas.say("no_results"), FROM + 26, 0.5F, Canvas.SOFT);
        return y;
    }
}
