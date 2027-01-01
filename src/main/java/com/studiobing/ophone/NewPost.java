package com.studiobing.ophone;

import java.nio.file.Path;
import java.util.List;

/** What can be posted: everything on this phone that was made in the game, and a way to the camera. */
final class NewPost extends CubitPage.View {
    private static final float GAP = PostGrid.GAP;
    private static int ACROSS;
    private static float WIDE, TALL;

    static {
        Canvas.fit(() -> {
            ACROSS = PostGrid.ACROSS;
            WIDE = PostGrid.WIDE;
            TALL = PostGrid.TALL;
        });
    }

    private List<Path> from = List.of(), all = List.of();

    NewPost(CubitPage page) {
        super(page);
        phone.photos.refresh();
    }

    @Override
    void top() {
        super.top();
        phone.photos.refresh();
    }

    /** Takes one, and comes back with it. */
    private void camera() {
        List<Path> had = List.copyOf(phone.photos.all());
        long[] taken = {0};
        phone.open(App.CAMERA);
        phone.chats.waits = () -> {
            if (!(phone.page() instanceof CameraPage)) {
                phone.chats.waits = null;
                return;
            }
            Path now = phone.photos.all().stream().findFirst().orElse(null);
            if (now == null || had.contains(now)) return;
            // Long enough to see what has been taken.
            if (taken[0]++ < 14) return;
            phone.chats.waits = null;
            phone.open(App.CUBIT, "new:" + now.getFileName());
        };
    }

    @Override
    void draw(Canvas c) {
        c.back();
        float top = Canvas.LARGE, y = top + 1 - scroll.at;
        List<Path> now = phone.photos.all();
        if (now != from) {
            from = now;
            all = now.stream().filter(feed::game).toList();
        }
        boolean full = feed.full();
        c.clip(top, Canvas.BOTTOM);
        if (!feed.able() || full) c.lines(Canvas.say(!feed.able() ? "cubit.cannot_post" : "cubit.full"), top + 40, 0.5F, Canvas.SOFT);
        else {
            for (int i = 0; i <= all.size() + 1; i++) {
                float x = Canvas.X + i % ACROSS * (WIDE + GAP), high = y + i / ACROSS * (TALL + GAP);
                if (high + TALL < top || high > Canvas.BOTTOM) continue;
                if (i <= 1) {
                    boolean lit = c.lit(c.spot(x, high, WIDE, TALL, i == 0 ? this::camera : page::desk));
                    c.rect(x, high, WIDE, TALL, lit ? Canvas.GRAY : Canvas.FILL);
                    c.mark(i == 0 ? Canvas.Mark.CAMERA : Canvas.Mark.VIDEO, x + WIDE / 2 - 4.5F, high + TALL / 2 - 6.5F, 9, i == 0 ? Canvas.INK : LiveScreen.RED);
                    c.boldCentered(Canvas.say(i == 0 ? "camera" : "cubit.go_live"), x + WIDE / 2, high + TALL / 2 + 4.5F, 0.36F, Canvas.INK);
                    continue;
                }
                Path photo = all.get(i - 2);
                boolean lit = c.lit(c.spot(x, high, WIDE, TALL, () -> page.go(new ComposeView(page, photo))));
                c.rect(x, high, WIDE, TALL, Canvas.FILL);
                Photos.Shown small = phone.photos.small(photo);
                if (small != null) PhotosPage.picture(c, small, x, high, WIDE, TALL, 0);
                if (lit) c.rect(x, high, WIDE, TALL, 0x26FFFFFF);
                if (Photos.video(photo)) c.mark(Canvas.Mark.PLAY, x + WIDE - 5.6F, high + 1.6F, 4, Canvas.WHITE);
            }
            scroll.fit((all.size() + 1 + ACROSS) / ACROSS * (TALL + GAP) + Canvas.BOTTOM - CubitPage.BAR + 3, Canvas.BOTTOM - top);
        }
        c.clip();
        c.large(Canvas.say("cubit.new_post"));
    }
}
