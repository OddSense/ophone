package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Everybody who can be seen in a photo or a video, on a sheet from below. */
final class TagSheet {
    private static final float HEAD = 13, MOST = 108;
    private final CubitPage page;
    private final String title;
    private final Supplier<List<Bit.Tag>> tags;
    private final @Nullable Consumer<Bit.Tag> away;
    private final Page.Scroll scroll = new Page.Scroll();
    private final Pull pull = new Pull();
    private boolean open = true;
    private float high = MOST;

    /** @param away takes somebody out of it, or null for the button to follow them */
    TagSheet(CubitPage page, boolean video, Supplier<List<Bit.Tag>> tags, @Nullable Consumer<Bit.Tag> away) {
        this.page = page;
        title = Canvas.say(video ? "cubit.in_reel" : "cubit.in_photo");
        this.tags = tags;
        this.away = away;
    }

    boolean isOpen() {
        return open;
    }

    boolean close() {
        boolean was = open;
        open = false;
        return was;
    }

    boolean gone() {
        return !open && pull.part < 0.004F;
    }

    void slide(float by) {
        scroll.by(by);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (from.y >= Canvas.BOTTOM - high + HEAD && (scroll.at > 0 || down < 0)) return null;
        return Page.sheet(pull, high, still -> {
            if (!still) close();
        });
    }

    void draw(Canvas c, float seconds) {
        List<Bit.Tag> all = tags.get();
        if (all.isEmpty()) close();
        // It doesn't get smaller on its way out.
        if (open) high = Math.min(MOST, HEAD + all.size() * CubitPage.ROW + Pose.HOME + 3);
        float top = Canvas.BOTTOM - high, head = top + HEAD;
        pull.go(open, seconds * 15);
        Sheets.draw(c, pull.part, top, this::close, () -> {
            c.clip(head, Canvas.BOTTOM);
            float y = head - scroll.at;
            for (Bit.Tag one : all) {
                if (y + CubitPage.ROW > head && y < Canvas.BOTTOM) {
                    if (away == null) page.person(c, one.player(), y);
                    else page.person(c, one.player(), one.name(), y, Canvas.say("cubit.remove"), Canvas.FILL, () -> away.accept(one));
                }
                y += CubitPage.ROW;
            }
            c.clip();
            scroll.fit(all.size() * CubitPage.ROW + Pose.HOME, Canvas.BOTTOM - head);
            c.box(Canvas.MIDDLE - 5, top + 1.8F, 10, 1, 0.5F, Canvas.FAINT);
            c.boldCentered(title, Canvas.MIDDLE, top + 5.2F, 0.48F, Canvas.INK);
        });
    }
}
