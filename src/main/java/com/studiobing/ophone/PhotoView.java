package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** One photo or video from a conversation, as large as the glass. The others in there are next to it. */
final class PhotoView extends MessagesPage.View {
    private static final float MOST = 5, BAR = Canvas.END - 13, MIDDLE = 83.5F;
    private final Chats.Talk talk;
    private Chats.Line line;
    /** The buttons go away for the picture. */
    private boolean bare;
    private float zoom = 1, x, y;
    private final Vector2f start = new Vector2f(), last = new Vector2f();
    private boolean down, along, across;
    private float aside, lower;

    PhotoView(MessagesPage page, Chats.Talk talk, Chats.Line line) {
        super(page);
        this.talk = talk;
        this.line = line;
    }

    private List<Chats.Line> all() {
        return talk.lines.stream().filter(one -> one.shot != null && one.shot.speech == null && !one.shot.sticker && one.shot.file != null && !one.shot.hidden).toList();
    }

    private boolean go(int by) {
        List<Chats.Line> all = all();
        int to = all.indexOf(line) + by;
        if (to < 0 || to >= all.size()) return false;
        line = all.get(to);
        zoom = 1;
        x = y = 0;
        return true;
    }

    @Override
    boolean night() {
        return true;
    }

    @Override
    boolean touches(Vector2f at) {
        return true;
    }

    @Override
    void down(Vector2f at) {
        down = true;
        along = across = false;
        start.set(at);
        last.set(at);
    }

    @Override
    void drag(Vector2f at) {
        if (!down) return;
        if (zoom > 1) {
            x += at.x - last.x;
            y += at.y - last.y;
            across = across || at.distance(start) > 2.5F;
        } else {
            if (!along && !across && at.distance(start) > 2.5F) {
                across = Math.abs(at.x - start.x) > Math.abs(at.y - start.y);
                along = !across;
            }
            if (across) aside = at.x - start.x;
            if (along) lower = Math.max(0, at.y - start.y);
        }
        last.set(at);
    }

    @Override
    void up(Vector2f at) {
        if (!down) return;
        down = false;
        if (zoom == 1 && across && Math.abs(aside) > 14) go(aside < 0 ? 1 : -1);
        if (along && lower > 18) page.close(this);
        if (!along && !across) bare = !bare;
        aside = lower = 0;
    }

    @Override
    void wheel(Vector2f at, double by) {
        float before = zoom;
        zoom = Within.of(zoom * (float) Math.pow(1.18, -by), 1, MOST);
        // What's under the mouse stays there.
        x = (x + Canvas.MIDDLE - at.x) * zoom / before - Canvas.MIDDLE + at.x;
        y = (y + MIDDLE - at.y) * zoom / before - MIDDLE + at.y;
        if (zoom == 1) x = y = 0;
    }

    @Override
    boolean key(KeyInput input) {
        if (!input.isLeft() && !input.isRight()) return false;
        go(input.isRight() ? 1 : -1);
        return true;
    }

    @Override
    void draw(Canvas c) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        Media.Shot shot = line.shot;
        Photos.@Nullable Shown seen = phone.chats.media.shown(shot, true);
        if (seen != null) {
            float shape = (float) seen.width() / seen.height(), wide = Math.min(Canvas.WIDTH, 116 * shape) * zoom, high = wide / shape;
            float roomX = Math.max(0, (wide - Canvas.WIDTH) / 2), roomY = Math.max(0, (high - Canvas.HEIGHT) / 2);
            x = Within.of(x, -roomX, roomX);
            y = Within.of(y, -roomY, roomY);
            float size = 1 - Math.min(0.3F, lower / 200), left = Canvas.MIDDLE + x + aside - wide * size / 2, top = MIDDLE + y + lower - high * size / 2;
            c.image(PhotosPage.view(seen), FilterMode.LINEAR, left, top, wide * size, high * size, 0, 0, 0, 1, 1);
        }
        if (shot.video) c.glassButton(Canvas.Mark.PLAY, "play", Canvas.MIDDLE, 74, 15, false, () -> phone.open(App.PHOTOS, "show:" + phone.chats.media.file(shot.file)));
        if (bare) return;
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, 26, 0, 0xB0000000, 0x90000000, 0);
        c.fade(Canvas.X, BAR - 5, Canvas.WIDTH, Canvas.BOTTOM - BAR + 5, 0, 0, 0x90000000, 0xB0000000);
        c.glassMark(Canvas.Mark.BACK, Canvas.X + 8, Canvas.TOP + 5.6F, 9.4F, () -> page.close(this));
        c.boldCentered(c.boldFit(line.mine ? Canvas.say("me") : ContactsLink.title(line.from), 0.44F, 44), Canvas.MIDDLE, Canvas.TOP + 2.2F, 0.44F, Canvas.WHITE);
        c.centered(Canvas.when(line.time), Canvas.MIDDLE, Canvas.TOP + 7, 0.34F, 0xFFB8B8BE);
        c.glassMark(Canvas.Mark.SHARE, Canvas.X + 9, BAR + 6, 11, () -> page.forward(phone.chats.media.file(shot.file)));
        if (!line.mine) c.glassMark(shot.saved ? Canvas.Mark.CHECK : Canvas.Mark.DOWNLOAD, Canvas.MIDDLE, BAR + 6, 11, () -> phone.chats.media.save(shot));
        c.glassMark(Canvas.Mark.TRASH, Canvas.RIGHT - 9, BAR + 6, 11, () -> {
            Chats.Line gone = line;
            if (!go(1) && !go(-1)) page.close(this);
            phone.chats.remove(talk, gone);
        });
    }
}
