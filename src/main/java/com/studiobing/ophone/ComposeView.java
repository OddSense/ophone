package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The last step before a photo or a video is posted: a few words for it. */
final class ComposeView extends CubitPage.View {
    private final Path photo;
    private final Writer writer;
    /** Who the phone has noticed in it, without whoever was taken out again. */
    private final List<Bit.Tag> tags;
    private final NameTags names = new NameTags();

    ComposeView(CubitPage page, Path photo) {
        super(page);
        this.photo = photo;
        writer = new Writer(phone, Bit.CAPTION, CubitPage.COLOR);
        writer.draft.bare = true;
        writer.draft.field.focused = true;
        tags = new ArrayList<>(phone.photos.facts.of(photo).tags());
        names.turn("");
    }

    @Override
    boolean bar() {
        return false;
    }

    @Override
    Field field() {
        return writer.field();
    }

    @Override
    boolean key(KeyInput input) {
        return writer.key(input, () -> writer.draft.field.focused = false);
    }

    @Override
    boolean back() {
        return writer.back();
    }

    @Override
    void rest() {
        writer.rest();
    }

    @Override
    boolean touches(Vector2f at) {
        return writer.has(at);
    }

    @Override
    void down(Vector2f at) {
        writer.down(at);
    }

    @Override
    void drag(Vector2f at) {
        writer.drag(at);
    }

    @Override
    void up(Vector2f at) {
        writer.up(at);
    }

    @Override
    void wheel(Vector2f at, double down) {
        writer.wheel(at, down);
    }

    private void share() {
        feed.post(photo, writer.text(), tags);
        page.posted();
    }

    @Override
    void draw(Canvas c) {
        c.back();
        c.title(Canvas.say("cubit.new_post"), phone::back);
        String text = Canvas.say("cubit.post_it");
        float wide = Math.max(15, c.boldWidth(text) * 0.42F + 7);
        c.button(text, Canvas.RIGHT - 3.2F - wide, Canvas.TOP + 1.2F, wide, 8.8F, CubitPage.COLOR, this::share);
        Photos.Shown shown = phone.photos.large(photo);
        if (shown == null) shown = phone.photos.small(photo);
        float from = Canvas.LIST + 2, room = writer.top() - 4 - from;
        if (shown != null) {
            float shape = (float) shown.width() / shown.height(), across = Math.min(Canvas.WIDTH - 12, room * shape), high = across / shape;
            float x = Canvas.MIDDLE - across / 2, y = from + (room - high) / 2;
            boolean video = Photos.video(photo);
            PhotosPage.picture(c, shown, x, y, across, high, 4.6F);
            names.step();
            if (!tags.isEmpty()) {
                if (!video) c.spot(x, y, across, high, () -> names.turn(""));
                NameTags.button(c, x + 6, y + high - 6, () -> page.tags(video, () -> tags, tags::remove));
                if (!video) names.draw(c, "", tags, x, y, across, high, one -> {
                }, tags::remove);
            }
            if (video) {
                c.disc(Canvas.MIDDLE, y + high / 2, 6, 0x73000000);
                c.mark(Canvas.Mark.PLAY, Canvas.MIDDLE - 2.8F, y + high / 2 - 3.2F, 6.4F, Canvas.WHITE);
            }
        }
        writer.draw(c, MessagesPage.seconds(frame), Canvas.say("cubit.caption"), () -> {
        });
    }
}
