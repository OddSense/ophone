package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.far.Bit;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Posts below each other, each with who it's from, its picture or video, and what others think of it. Of the videos, the one in the middle plays. */
final class PostCards {
    private static final float HEAD = 11.5F, BAR = 9.4F, LINE = 4.3F, TEXT = 0.42F, SMALL = 0.36F, GAP = 5, LEFT = Canvas.X + 3.6F;
    private static float ROOM;

    static {
        Canvas.fit(() -> ROOM = Canvas.WIDTH - 7.2F);
    }

    private static final int ROWS = 3, TWICE = 280, BEAT = 850;
    private final CubitPage page;
    private final Feed feed;
    /** What's written below each one, which is only broken into rows once, and the ones that show all of it. */
    private final Map<String, List<OrderedText>> rows = new HashMap<>();
    private final Canvas.Width width = new Canvas.Width();
    private final Set<String> whole = new HashSet<>();
    /** The last press on a picture, which waits for another one. */
    private @Nullable String pressed;
    private long since;
    private final NameTags names = new NameTags();

    PostCards(CubitPage page) {
        this.page = page;
        feed = page.feed;
    }

    static float media(Bit post) {
        float shape = Math.clamp((float) post.shot().large().high() / post.shot().large().wide(), 0.52F, 4 / 3F);
        return Canvas.WIDTH * shape;
    }

    private List<OrderedText> rows(Bit post) {
        if (width.changed()) rows.clear();
        return rows.computeIfAbsent(post.id(), id -> post.text().isEmpty() ? List.of() : Letters.REGULAR.wrap(post.text(), ROOM / TEXT));
    }

    private int shown(Bit post) {
        int all = rows(post).size();
        return all <= ROWS + 1 || whole.contains(post.id()) ? all : ROWS;
    }

    float high(Bit post) {
        int shown = shown(post), comments = feed.comments(post.id()).size();
        return HEAD + media(post) + BAR + shown * LINE + (shown < rows(post).size() ? LINE : 0) + (comments > 0 ? LINE : 0) + GAP;
    }

    /** @param y where the first one starts
     *  @return where the last one ends */
    float draw(Canvas c, List<Bit> posts, float y, float from, float to) {
        Bit middle = null;
        float best = Float.MAX_VALUE, at = y;
        List<String> seen = new ArrayList<>();
        for (Bit post : posts) {
            float high = high(post);
            if (at + high > from && at < to) {
                seen.add(post.id());
                float far = Math.abs(at + HEAD + media(post) / 2 - (from + to) / 2);
                if (post.shot().video() && far < best && far < 60) {
                    best = far;
                    middle = post;
                }
            }
            at += high;
        }
        names.step();
        for (Bit post : posts) {
            float high = high(post);
            if (y + high > from && y < to) one(c, post, y, post == middle);
            y += high;
        }
        feed.watch(seen);
        if (pressed != null && Util.getMeasuringTimeMs() - since > TWICE) {
            // Nothing else came, so it was about the sound, or who that is.
            Bit post = feed.post(pressed);
            pressed = null;
            if (post != null && post.shot() != null && post.shot().video()) page.sound = !page.sound;
            else if (post != null) names.turn(post.id());
        }
        return y;
    }

    private void press(Bit post) {
        long now = Util.getMeasuringTimeMs();
        if (post.id().equals(pressed) && now - since <= TWICE) {
            pressed = null;
            love(post);
            return;
        }
        pressed = post.id();
        since = now;
    }

    private void one(Canvas c, Bit post, float y, boolean plays) {
        Feed.Person who = feed.person(post.player());
        c.spot(Canvas.X, y, Canvas.WIDTH - 12, HEAD, () -> page.person(post.player()));
        page.face(c, post.player(), LEFT, y + 1.6F, 8.2F);
        String ago = Feed.ago(post.time());
        c.bold(c.boldFit(who.name(), 0.44F, 40), LEFT + 10.6F, y + 2.2F, 0.44F, Canvas.INK);
        c.text(ago, LEFT + 10.6F, y + 6.6F, 0.33F, Canvas.SOFT);
        float dots = Canvas.RIGHT - 6.6F, line = y + HEAD / 2;
        boolean over = c.lit(c.spot(dots - 5, line - 5, 11, 10, () -> page.more(post, Canvas.RIGHT - 4, line)));
        c.mark(Canvas.Mark.MORE, dots - 3, line - 3, 6, over ? Canvas.INK : Canvas.SOFT);

        float top = y + HEAD, high = media(post);
        c.spot(Canvas.X, top, Canvas.WIDTH, high, () -> press(post));
        picture(c, feed, post, Canvas.X, top, Canvas.WIDTH, high, true);
        if (post.shot().video()) {
            GpuTextureView view = plays && !Canvas.bare ? page.film(post, true, page.sound) : null;
            if (view != null) fill(c, view, post, Canvas.X, top, Canvas.WIDTH, high);
            wait(c, feed, post, Canvas.MIDDLE, top + high / 2);
            c.disc(Canvas.RIGHT - 6, top + high - 6, 3.4F, 0x8C1C1C1E);
            c.mark(page.sound ? Canvas.Mark.SOUND : Canvas.Mark.MUTED, Canvas.RIGHT - 8, top + high - 8, 4, Canvas.WHITE);
        } else wait(c, feed, post, Canvas.MIDDLE, top + high / 2);
        List<Bit.Tag> tags = feed.tags(post);
        if (!tags.isEmpty()) {
            NameTags.button(c, Canvas.X + 6, top + high - 6, () -> page.tags(post));
            if (!post.shot().video()) names.draw(c, post.id(), named(NameTags.shown(tags, (float) post.shot().large().wide() / post.shot().large().high(), Canvas.WIDTH / high)), Canvas.X, top, Canvas.WIDTH, high, one -> page.person(one.player()), null);
        }
        beat(c, post, Canvas.MIDDLE, top + high / 2);

        float at = top + high, x = LEFT - 0.6F;
        boolean loved = feed.liked(post.id());
        x = button(c, loved ? Canvas.Mark.HEART : Canvas.Mark.HEART_OUT, loved ? Canvas.RED : Canvas.INK, feed.likes(post.id()), x, at, () -> feed.like(post, !loved));
        x = button(c, Canvas.Mark.COMMENT, Canvas.INK, feed.comments(post.id()).size(), x, at, () -> page.talk(post));
        button(c, Canvas.Mark.PLANE, Canvas.INK, 0, x, at, () -> page.share(post));
        at += BAR;
        List<OrderedText> rows = rows(post);
        int shown = shown(post);
        for (int i = 0; i < shown; i++, at += LINE) c.text(rows.get(i), LEFT, at, TEXT, Canvas.INK);
        if (shown < rows.size()) {
            boolean lit = c.lit(c.spot(Canvas.X, at - 1, Canvas.WIDTH, LINE + 1, () -> whole.add(post.id())));
            c.text(Canvas.say("more"), LEFT, at, TEXT, lit ? Canvas.INK : Canvas.SOFT);
            at += LINE;
        }
        int comments = feed.comments(post.id()).size();
        if (comments == 0) return;
        boolean lit = c.lit(c.spot(Canvas.X, at - 1, Canvas.WIDTH, LINE + 2, () -> page.talk(post)));
        c.text(Canvas.say(comments == 1 ? "cubit.view_one" : "cubit.view_all", comments), LEFT, at + 0.2F, SMALL + 0.02F, lit ? Canvas.INK : Canvas.SOFT);
    }

    /** By the names they have now. */
    private List<Bit.Tag> named(List<Bit.Tag> tags) {
        return tags.stream().map(one -> new Bit.Tag(one.player(), feed.person(one.player()).name(), one.x(), one.y())).toList();
    }

    /** A symbol with a number next to it. @return where the next one goes */
    private static float button(Canvas c, Canvas.Mark mark, int color, int count, float x, float y, Runnable action) {
        String number = count == 0 ? "" : Feed.count(count);
        float wide = 7.4F + (number.isEmpty() ? 0 : c.boldWidth(number) * 0.4F + 1.4F);
        boolean lit = c.lit(c.spot(x - 1, y, wide + 3, BAR - 0.4F, action));
        c.mark(mark, x, y + 1.3F, 6.4F, lit && color != Canvas.RED ? Canvas.SOFT : color);
        c.bold(number, x + 7.8F, y + 3.1F, 0.4F, Canvas.INK);
        return x + wide + 3.4F;
    }

    // ---------------------------------------------------------------- pictures

    /** What it looks like, in a place that may have another shape. */
    static void picture(Canvas c, Feed feed, Bit post, float x, float y, float wide, float high, boolean large) {
        c.rect(x, y, wide, high, Canvas.FILL);
        Photos.Shown shown = feed.picture(post, large);
        if (shown != null) PhotosPage.picture(c, shown, x, y, wide, high, 0);
    }

    /** A moving one, the same way. */
    static void fill(Canvas c, GpuTextureView view, Bit post, float x, float y, float wide, float high) {
        float shape = (float) post.shot().large().wide() / post.shot().large().high(), room = wide / high, u = shape > room ? room / shape : 1, v = shape > room ? 1 : shape / room;
        c.image(view, FilterMode.LINEAR, x, y, wide, high, 0, (1 - u) / 2, (1 - v) / 2, (1 + u) / 2, (1 + v) / 2);
    }

    /** How much of it is here, or that it won't come. */
    static void wait(Canvas c, Feed feed, Bit post, float x, float y) {
        Media.Shot shot = feed.shot(post, true);
        if (shot.file != null) return;
        if (shot.gone) {
            boolean lit = c.lit(c.spot(x - 7, y - 7, 14, 14, feed::again));
            c.disc(x, y, 5.6F, lit ? 0xB0000000 : 0x8C000000);
            c.mark(Canvas.Mark.RELOAD, x - 3, y - 3, 6, Canvas.WHITE);
            return;
        }
        float part = feed.part(post);
        if (part <= 0 && !shot.video) return;
        c.disc(x, y, 5.4F, 0x73000000);
        if (part > 0) c.ring(x, y, 3.4F, 0.8F, part, Canvas.WHITE);
        else CubitPage.waits(c, x, y, Canvas.WHITE);
    }

    // ---------------------------------------------------------------- the heart on a picture

    private static @Nullable String beats;
    private static long beatsAt;

    private void love(Bit post) {
        love(feed, post);
    }

    /** Twice on a picture is a heart, and it never takes one away. */
    static void love(Feed feed, Bit post) {
        feed.like(post, true);
        beats = post.id();
        beatsAt = Util.getMeasuringTimeMs();
    }

    static void beat(Canvas c, Bit post, float x, float y) {
        if (!post.id().equals(beats)) return;
        float t = (Util.getMeasuringTimeMs() - beatsAt) / (float) BEAT;
        if (t >= 1) {
            beats = null;
            return;
        }
        // It jumps up, rests for a moment, and goes away upward.
        float grow = Math.min(1, t / 0.22F), size = 21 * (float) (1 + 1.7F * Math.pow(grow - 1, 3) + 0.7F * Math.pow(grow - 1, 2)), away = Math.max(0, (t - 0.65F) / 0.35F);
        int alpha = Math.round(255 * (1 - away) * Math.min(1, t / 0.08F));
        float top = y - size / 2 - away * 7;
        c.mark(Canvas.Mark.HEART, x - size / 2, top + 0.8F, size, Math.round(alpha * 0.25F) << 24);
        c.mark(Canvas.Mark.HEART, x - size / 2, top, size, alpha << 24 | 0xFFFFFF);
    }
}
