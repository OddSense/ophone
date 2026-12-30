package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.far.Bit;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Videos on all of the glass, one after the other, with a finger that pushes them up. */
final class ReelsView extends CubitPage.View {
    private static final int TWICE = 280;
    private static final float ROW = 15.5F, TEXT = 0.4F, LINE = 4.1F;
    private final Pager pager = new Pager(Canvas.HEIGHT * 0.8F);
    private List<Bit> all = List.of();
    private int at;
    private boolean paused, whole;
    private final Vector2f start = new Vector2f();
    private boolean down, moves;
    private long tapped, turned;
    private float turns;
    private final HomeView.Older older = new HomeView.Older();

    ReelsView(CubitPage page) {
        super(page);
    }

    @Override
    boolean night() {
        return true;
    }

    /** They stay in their order, and new ones come at the end. */
    private void refresh() {
        List<Bit> now = feed.videos();
        Bit seen = at < all.size() ? all.get(at) : null;
        List<Bit> next = new ArrayList<>(all.stream().filter(now::contains).toList());
        for (Bit one : now) if (!next.contains(one)) next.add(one);
        all = next;
        int still = seen == null ? -1 : all.indexOf(seen);
        at = still >= 0 ? still : Math.clamp(at, 0, Math.max(0, all.size() - 1));
    }

    private int version = -1;

    @Override
    void top() {
        all = feed.videos();
        at = 0;
        paused = whole = false;
    }

    private void turn(int by) {
        if (at + by < 0 || at + by >= all.size()) return;
        at += by;
        pager.turn(by);
        paused = whole = false;
    }

    // ---------------------------------------------------------------- the finger

    @Override
    boolean touches(Vector2f at) {
        return !all.isEmpty();
    }

    @Override
    void down(Vector2f at) {
        down = true;
        moves = false;
        start.set(at);
    }

    @Override
    void drag(Vector2f where) {
        if (!down) return;
        if (!moves && Math.abs(where.y - start.y) > 2.5F) {
            moves = true;
            pager.grab(start.y);
        }
        if (moves) pager.drag(where.y);
    }

    @Override
    void up(Vector2f where) {
        if (!down) return;
        down = false;
        if (moves) {
            int by = pager.let();
            if (by == 0) return;
            if (at + by < 0 || at + by >= all.size()) pager.turn(-by);
            else {
                at += by;
                paused = whole = false;
            }
            return;
        }
        if (where.x < Canvas.X) return;
        long now = Util.getMeasuringTimeMs();
        if (now - tapped < TWICE) {
            tapped = 0;
            PostCards.love(feed, all.get(at));
        } else tapped = now;
    }

    @Override
    void slide(float by) {
        long now = Util.getMeasuringTimeMs();
        if (now - turned < 420) return;
        turns = now - turned > 1500 ? by : turns + by;
        if (Math.abs(turns) < 10) return;
        turned = now;
        turn(turns > 0 ? 1 : -1);
        turns = 0;
    }

    @Override
    boolean key(KeyInput input) {
        if (!input.isUp() && !input.isDown()) return false;
        turn(input.isDown() ? 1 : -1);
        return true;
    }

    // ---------------------------------------------------------------- how it looks

    @Override
    void draw(Canvas c) {
        float seconds = MessagesPage.seconds(frame);
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        if (version != feed.version) refresh();
        version = feed.version;
        pager.go(seconds);
        if (tapped > 0 && Util.getMeasuringTimeMs() - tapped > TWICE) {
            tapped = 0;
            paused = !paused;
        }
        scroll.at = scroll.most = at >= all.size() - 3 ? 1000 : 0;
        if (scroll.at == 0) scroll.most = 1000;
        boolean more = older.go(this, feed.newest(), feed::older);
        if (all.isEmpty()) {
            if (!page.waits(c, 60)) {
                if (more) CubitPage.waits(c, Canvas.MIDDLE, 74, Canvas.SOFT);
                else page.none(c, Canvas.Mark.FILM, "cubit.no_reels", 54);
            }
            title(c);
            return;
        }
        for (int i = -1; i <= 1; i++) {
            float far = (i - pager.part()) * Canvas.HEIGHT;
            if (Math.abs(far) >= Canvas.HEIGHT - 0.01F || at + i < 0 || at + i >= all.size()) continue;
            Bit post = all.get(at + i);
            boolean now = i == 0;
            if (far == 0) {
                one(c, post, now);
                continue;
            }
            Paint.Shift was = c.paint.shift();
            c.paint.shift(new Paint.Shift(was.x(), was.y() + far * was.size(), was.size()));
            c.window(Math.max(Canvas.Y, Canvas.Y - far), Math.min(Canvas.BOTTOM, Canvas.BOTTOM - far), 0);
            one(c, post, now);
            c.whole();
            c.paint.shift(was);
        }
        // The next one is here before somebody gets there.
        if (at + 1 < all.size()) feed.bring(all.get(at + 1), true);
        feed.watch(all.subList(at, Math.min(all.size(), at + 3)).stream().map(Bit::id).toList());
        title(c);
    }

    private void title(Canvas c) {
        c.bold(Canvas.say("cubit.reels"), Canvas.X + 4, Canvas.TOP + 4, 0.72F, Canvas.WHITE);
    }

    private void one(Canvas c, Bit post, boolean now) {
        float shape = (float) post.shot().large().wide() / post.shot().large().high(), wide = Canvas.WIDTH, high = Canvas.HEIGHT;
        // A wide one would lose too much of itself.
        if (shape > 0.72F) high = Canvas.WIDTH / shape;
        float top = Canvas.Y + (Canvas.HEIGHT - high) / 2;
        GpuTextureView view = now && !Canvas.bare ? page.film(post, !paused && !pager.held(), true) : null;
        if (view == null) PostCards.picture(c, feed, post, Canvas.X, top, wide, high, true);
        else PostCards.fill(c, view, post, Canvas.X, top, wide, high);
        PostCards.wait(c, feed, post, Canvas.MIDDLE, 78);
        if (now && paused) {
            c.disc(Canvas.MIDDLE, 78, 8, 0x73000000);
            c.mark(Canvas.Mark.PLAY, Canvas.MIDDLE - 3.8F, 73.8F, 8.4F, Canvas.WHITE);
        }
        PostCards.beat(c, post, Canvas.MIDDLE, 78);
        c.fade(Canvas.X, 92, Canvas.WIDTH, Canvas.BOTTOM - 92, 0, 0, 0x66000000, 0xA6000000);
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, 34, 0, 0x8C000000, 0);

        boolean loved = feed.liked(post.id());
        float x = Canvas.RIGHT - 8, y = CubitPage.BAR - 4 * ROW - 1;
        side(c, loved ? Canvas.Mark.HEART : Canvas.Mark.HEART_OUT, loved ? 0xFFFF453A : Canvas.WHITE, feed.likes(post.id()), x, y, () -> feed.like(post, !loved));
        side(c, Canvas.Mark.COMMENT, Canvas.WHITE, feed.comments(post.id()).size(), x, y + ROW, () -> page.talk(post));
        side(c, Canvas.Mark.PLANE, Canvas.WHITE, 0, x, y + 2 * ROW, () -> page.share(post));
        float dots = y + 3 * ROW;
        side(c, Canvas.Mark.MORE, Canvas.WHITE, 0, x, dots, () -> page.more(post, Canvas.RIGHT - 4, dots));
        words(c, post);
        if (now && view != null) {
            c.rect(Canvas.X, CubitPage.BAR - 2.5F, Canvas.WIDTH, 0.5F, 0x40FFFFFF);
            c.rect(Canvas.X, CubitPage.BAR - 2.5F, Canvas.WIDTH * page.filmed(), 0.5F, Canvas.WHITE);
        }
    }

    private static void side(Canvas c, Canvas.Mark mark, int color, int count, float middle, float y, Runnable action) {
        boolean lit = c.lit(c.spot(middle - 7, y - 1, 15, ROW - 1, action));
        c.mark(mark, middle - 4 + 0.2F, y + 0.4F, 8, 0x40000000);
        c.mark(mark, middle - 4, y, 8, lit && color == Canvas.WHITE ? 0xFFC8C8CE : color);
        if (count > 0) c.label(Feed.count(count), middle, y + 9.2F, 0.36F);
    }

    private void words(Canvas c, Bit post) {
        float room = Canvas.WIDTH - 24;
        List<OrderedText> rows = post.text().isEmpty() ? List.of() : Letters.REGULAR.wrap(post.text(), room / TEXT);
        int shown = Math.min(rows.size(), whole ? 9 : 2);
        List<Bit.Tag> tags = feed.tags(post);
        float left = Canvas.X + 4, y = CubitPage.BAR - 6 - shown * LINE - 9.5F - (tags.isEmpty() ? 0 : LINE + 1);
        String name = feed.person(post.player()).name();
        page.face(c, post.player(), left, y, 7.6F);
        String fits = c.boldFit(name, 0.42F, 24);
        c.spot(left - 2, y - 1, 12 + c.boldWidth(fits) * 0.42F, 10, () -> page.person(post.player()));
        c.bold(fits, left + 9.6F, y + 2.4F, 0.42F, Canvas.WHITE);
        if (!feed.mine(post) && !feed.follows(post.player()) && feed.able()) {
            String text = Canvas.say("cubit.follow");
            float x = left + 9.6F + c.boldWidth(fits) * 0.42F + 3, wide = c.boldWidth(text) * 0.36F + 6;
            boolean lit = c.lit(c.spot(x - 1, y - 1, wide + 2, 10, () -> feed.follow(post.player(), true)));
            c.glass(x, y + 0.6F, wide, 6.6F, 3.3F, Canvas.bar(lit));
            c.boldCentered(text, x + wide / 2, y + 2.65F, 0.36F, Canvas.WHITE);
        }
        y += 10;
        if (rows.size() > 2) c.spot(left, y - 1, room, shown * LINE + 2, () -> whole = !whole);
        for (int i = 0; i < shown; i++) c.text(i == shown - 1 && shown < rows.size() ? Letters.REGULAR.of(c.fit(Canvas.plain(rows.get(i)) + "…", TEXT, room, "…")) : rows.get(i), left, y + i * LINE, TEXT, Canvas.WHITE);
        if (tags.isEmpty()) return;
        y += shown * LINE + 0.8F;
        String who = tags.size() == 1 ? feed.person(tags.getFirst().player()).name() : Canvas.say("many_players", tags.size());
        boolean lit = c.lit(c.spot(left - 1, y - 1.2F, 7 + c.width(who) * TEXT, LINE + 2, () -> page.tags(post)));
        c.mark(Canvas.Mark.PERSON, left, y - 0.4F, 3.6F, lit ? 0xFFC8C8CE : Canvas.WHITE);
        c.text(who, left + 4.6F, y, TEXT, lit ? 0xFFC8C8CE : Canvas.WHITE);
    }
}
