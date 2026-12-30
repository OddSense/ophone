package com.studiobing.ophone;

import com.studiobing.ophone.far.Pass;
import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;

/** The few words below the player's own name. */
final class BioView extends CubitPage.View {
    private final Writer writer;

    BioView(CubitPage page) {
        super(page);
        writer = new Writer(phone, Pass.BIO, CubitPage.COLOR);
        writer.draft.bare = true;
        writer.draft.field.set(Emoji.show(feed.person(feed.me()).bio()), false);
        writer.draft.field.focused = true;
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
        return writer.key(input, this::save);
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

    private void save() {
        feed.bio(writer.text());
        writer.rest();
        phone.back();
    }

    @Override
    void draw(Canvas c) {
        c.back();
        c.title(Canvas.say("cubit.edit_profile"), phone::back);
        c.glassMark(Canvas.Mark.CHECK, Canvas.RIGHT - 8, Canvas.TOP + 5.6F, 9.4F, this::save);
        page.face(c, feed.me(), Canvas.MIDDLE - 14, Canvas.LIST + 6, 28);
        c.boldCentered(feed.person(feed.me()).name(), Canvas.MIDDLE, Canvas.LIST + 38, 0.56F, Canvas.INK);
        writer.draw(c, MessagesPage.seconds(frame), Canvas.say("cubit.bio"), this::save);
    }
}
