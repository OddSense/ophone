package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What players say about a post, on a sheet from below, with a line to say something too. */
final class CommentSheet {
    private static final float TOP = Canvas.Y + 40, HIGH = Canvas.BOTTOM - TOP, HEAD = TOP + 12.5F, TEXT = 0.4F, LINE = 4.1F, LEFT = Canvas.X + 14;
    private static float ROOM;

    static {
        Canvas.fit(() -> ROOM = Canvas.RIGHT - 11 - LEFT);
    }

    private final CubitPage page;
    private final Feed feed;
    private final Bit post;
    private final Writer writer;
    private final Page.Scroll scroll = new Page.Scroll();
    private final Pull pull = new Pull();
    private boolean open = true;
    private int count = -1;
    private final Map<String, List<OrderedText>> rows = new HashMap<>();
    private final Canvas.Width width = new Canvas.Width();

    CommentSheet(CubitPage page, Bit post) {
        this.page = page;
        this.post = post;
        feed = page.feed;
        writer = new Writer(page.phone, Bit.WORDS, CubitPage.COLOR);
        writer.draft.field.focused = feed.able();
    }

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
        writer.rest();
    }

    boolean gone() {
        return !open && pull.part < 0.004F;
    }

    boolean back() {
        if (!open) return false;
        if (!writer.back()) close();
        return true;
    }

    @Nullable Field field() {
        return feed.able() ? writer.field() : null;
    }

    boolean key(KeyInput input) {
        return feed.able() && writer.key(input, this::send);
    }

    private void send() {
        if (writer.draft.empty()) return;
        feed.comment(post, writer.text());
        writer.draft.clear();
        count = -2;
    }

    boolean touches(Vector2f at) {
        return feed.able() && writer.has(at);
    }

    void down(Vector2f at) {
        writer.down(at);
    }

    void drag(Vector2f at) {
        writer.drag(at);
    }

    void up(Vector2f at) {
        writer.up(at);
    }

    void slide(float by) {
        scroll.by(by);
    }

    void wheel(Vector2f at, double down) {
        if (!writer.wheel(at, down)) slide((float) down * 14);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (from.y >= HEAD && (scroll.at > 0 || down < 0)) return null;
        return Page.sheet(pull, HIGH, still -> {
            if (!still) close();
        });
    }

    void draw(Canvas c, float seconds) {
        pull.go(open, seconds * 15);
        Sheets.draw(c, pull.part, TOP, this::close, () -> {
            List<Bit> all = feed.comments(post.id());
            // One's own is always to be seen.
            if (count == -2 && scroll.most > 0) scroll.at = Float.MAX_VALUE;
            count = all.size();
            float bottom = feed.able() ? writer.top() - 1.5F : Canvas.BOTTOM, from = HEAD - scroll.at, y = from;
            c.clip(HEAD, bottom);
            for (Bit one : all) {
                float high = high(one);
                if (y + high > HEAD && y < bottom) row(c, one, y);
                y += high;
            }
            if (all.isEmpty()) y = c.lines(Canvas.say("cubit.no_comments"), HEAD + 20, 0.5F, Canvas.SOFT);
            c.clip();
            scroll.fit(y - from + (feed.able() ? 1 : Pose.HOME), bottom - HEAD);
            c.box(Canvas.MIDDLE - 5, TOP + 1.8F, 10, 1, 0.5F, Canvas.FAINT);
            c.boldCentered(Canvas.say("cubit.comments"), Canvas.MIDDLE, TOP + 5.2F, 0.48F, Canvas.INK);
            if (feed.able()) writer.draw(c, seconds, Canvas.say("cubit.add_comment"), this::send);
        });
    }

    private List<OrderedText> rows(Bit one) {
        if (width.changed()) rows.clear();
        return rows.computeIfAbsent(one.id(), id -> Letters.REGULAR.wrap(one.text(), ROOM / TEXT));
    }

    private float high(Bit one) {
        return 6.4F + rows(one).size() * LINE + 3.4F;
    }

    private void row(Canvas c, Bit one, float y) {
        String name = feed.person(one.player()).name(), ago = Feed.ago(one.time());
        c.spot(Canvas.X, y, 13, 11, () -> page.person(one.player()));
        page.face(c, one.player(), Canvas.X + 3.6F, y + 1.2F, 7.8F);
        String shown = c.boldFit(name, 0.38F, ROOM - 12);
        c.bold(shown, LEFT, y + 1.6F, 0.38F, Canvas.INK);
        c.text(ago, LEFT + c.boldWidth(shown) * 0.38F + 2, y + 1.8F, 0.34F, Canvas.SOFT);
        List<OrderedText> rows = rows(one);
        for (int i = 0; i < rows.size(); i++) c.text(rows.get(i), LEFT, y + 6 + i * LINE, TEXT, Canvas.INK);
        float dots = Canvas.RIGHT - 6.2F, line = y + 3;
        boolean over = c.lit(c.spot(dots - 4.5F, line - 4, 10, 9, () -> page.more(one, Canvas.RIGHT - 4, line)));
        c.mark(Canvas.Mark.MORE, dots - 2.5F, line - 2.5F, 5, over ? Canvas.INK : Canvas.SOFT);
    }
}
