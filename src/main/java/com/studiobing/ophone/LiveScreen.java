package com.studiobing.ophone;

import com.studiobing.ophone.far.Bit;
import net.minecraft.client.input.KeyInput;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** What a live looks like for whoever is live and for everybody who watches: the picture on all of the glass, and what everybody says and gives on top of it. */
abstract class LiveScreen extends CubitPage.View {
    /** The second one is for small words over a picture, which can be bright or dark. */
    static final int RED = 0xFFFF2D55, SOFT = 0xE0F2F2F7;
    private static final float TALK = 56, HEAD = 10.4F, TAG = 5.2F;
    final Writer writer;

    LiveScreen(CubitPage page) {
        super(page);
        writer = new Writer(phone, Bit.WORDS, CubitPage.COLOR);
        writer.draft.soft = SOFT;
    }

    /** Whether something can be said right now. */
    abstract boolean talks();

    abstract void say(String text);

    @Override
    boolean bar() {
        return false;
    }

    // ---------------------------------------------------------------- the line to write in

    @Override
    @Nullable Field field() {
        return talks() ? writer.field() : null;
    }

    @Override
    boolean key(KeyInput input) {
        return talks() && writer.key(input, this::send);
    }

    private void send() {
        if (writer.draft.empty()) return;
        say(writer.text());
        writer.draft.clear();
    }

    @Override
    void rest() {
        writer.rest();
    }

    @Override
    boolean touches(Vector2f at) {
        return talks() && phone.used();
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
        if (writer.has(at)) writer.up(at);
        else if (at.x >= Canvas.X) {
            // The first press next to it only puts it away.
            if (writer.field().focused || writer.top() < Canvas.BOTTOM - 30) writer.rest();
            else pressed(at);
        }
    }

    /** The picture itself. */
    void pressed(Vector2f at) {
    }

    @Override
    void wheel(Vector2f at, double down) {
        writer.wheel(at, down);
    }

    // ---------------------------------------------------------------- how it looks

    /** Makes room for everything on it. */
    static void shade(Canvas c) {
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, 40, 0, 0x99000000, 0x4D000000, 0);
        c.fade(Canvas.X, 86, Canvas.WIDTH, Canvas.BOTTOM - 86, 0, 0, 0x40000000, 0x99000000);
    }

    /** Who it is, how many hearts there are, and how many watch. */
    void head(Canvas c, UUID who, long hearts, int watching, Runnable leave) {
        float y = Canvas.TOP + 1, x = Canvas.X + 3, middle = y + HEAD / 2;
        boolean mine = who.equals(feed.me()), can = !mine && feed.able() && !feed.follows(who);
        String name = c.boldFit(feed.person(who).name(), 0.38F, can ? 17 : 23), count = Feed.count((int) Math.min(hearts, Integer.MAX_VALUE));
        float words = Math.max(c.boldWidth(name) * 0.38F, 3.6F + c.width(count) * 0.3F), wide = 10.8F + words + (can ? 11 : 4);
        if (can) {
            float plus = x + wide - 5.2F;
            c.spot(plus - 5, y, 10, HEAD, () -> feed.follow(who, true));
        }
        boolean lit = !mine && c.lit(c.spot(x, y, wide - (can ? 11 : 0), HEAD, () -> page.person(who)));
        c.glass(x, y, wide, HEAD, HEAD / 2, Canvas.bar(lit));
        page.face(c, who, x + 1.2F, y + 1.2F, HEAD - 2.4F);
        c.bold(name, x + 10.8F, y + 2, 0.38F, Canvas.WHITE);
        c.mark(Canvas.Mark.HEART, x + 10.6F, y + 5.8F, 2.9F, 0xFFFF7A92);
        c.text(count, x + 14.3F, y + 6.1F, 0.3F, 0xFFE6E6EC);
        if (can) {
            float plus = x + wide - 5.2F;
            c.disc(plus, middle, 3.7F, CubitPage.COLOR);
            c.mark(Canvas.Mark.PLUS, plus - 2.3F, middle - 2.3F, 4.6F, Canvas.WHITE);
        }
        c.glassMark(Canvas.Mark.CROSS, Canvas.RIGHT - 8, middle, 9.4F, leave);
        String there = Feed.count(watching);
        float room = c.boldWidth(there) * 0.38F + 7.6F, left = Canvas.RIGHT - 14.6F - room;
        c.glass(left, middle - 3.7F, room, 7.4F, 3.7F, Canvas.bar(false));
        c.mark(Canvas.Mark.PERSON, left + 1.7F, middle - 1.9F, 3.8F, Canvas.WHITE);
        c.bold(there, left + 5.8F, middle - 1.35F, 0.38F, Canvas.WHITE);
    }

    /** That it's live, and since when or what it's about. */
    static void tag(Canvas c, String length, String title) {
        float x = Canvas.X + 3.6F, y = Canvas.TOP + HEAD + 3.6F, size = 0.32F;
        String live = Canvas.say("cubit.live_tag") + (length.isEmpty() ? "" : "  " + length);
        float wide = c.boldWidth(live) * size + 4;
        c.box(x, y, wide, TAG, 1.6F, RED);
        c.bold(live, x + 2, y + TAG / 2 - 1.12F, size, Canvas.WHITE);
        if (title.isEmpty()) return;
        String text = c.boldFit(title, 0.36F, Canvas.RIGHT - 5 - x - wide - 2.4F);
        c.bold(text, x + wide + 2.6F, y + TAG / 2 - 1.05F, 0.36F, 0x66000000);
        c.bold(text, x + wide + 2.4F, y + TAG / 2 - 1.25F, 0.36F, Canvas.WHITE);
    }

    /** What's said, the hearts, the buttons on the right from below up, and the line to write in. */
    void below(Canvas c, AirTalk talk, float seconds, Runnable... buttons) {
        boolean used = phone.used(), writes = used && talks();
        float bottom = writes ? writer.top() - 2.5F : Canvas.BOTTOM - Pose.HOME - 3;
        talk.draw(c, page, bottom, Math.min(TALK, bottom - Canvas.TOP - 24), seconds, used ? (who, y) -> about(who, y) : null);
        if (used) for (int i = 0; i < buttons.length; i++) buttons[i].run();
        if (writes) writer.draw(c, seconds, Canvas.say("cubit.add_comment"), this::send);
    }

    /** One of the buttons on the right, the lowest one is the first. */
    void button(Canvas c, int at, Canvas.Mark mark, boolean on, Runnable action) {
        float x = Canvas.RIGHT - 8.4F, y = (talks() ? writer.top() : Canvas.BOTTOM - Pose.HOME) - 8 - at * 12.6F, size = 10.6F;
        if (!on) {
            c.glassMark(mark, x, y, size, action);
            return;
        }
        boolean lit = c.lit(c.spot(x - size / 2 - 1, y - size / 2 - 1, size + 2, size + 2, action));
        c.disc(x, y, size / 2, lit ? 0xFFDCDCE2 : Canvas.WHITE);
        c.mark(mark, x - 3.1F, y - 3.1F, 6.2F, Canvas.BLACK);
    }

    /** What can be done about whoever has said something. */
    private void about(UUID who, float y) {
        if (who.equals(feed.me())) return;
        List<Popup.Choice> all = new ArrayList<>();
        // Whoever is live would leave their own live with it.
        if (!phone.air.on()) all.add(new Popup.Choice(Canvas.Mark.PERSON_CIRCLE, "cubit.profile", () -> page.person(who)));
        all.add(new Popup.Choice(Canvas.Mark.EYE_OFF, "cubit.block", true, () -> page.block(who)));
        page.popup.open(Canvas.X + 46, y - 2, true, all);
    }

    /** Behind everything that isn't a picture. */
    static void night(Canvas c) {
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0xFF1D3070, 0xFF101A3C, 0xFF090B14);
    }

    /** Something in the middle, like that it rests. */
    static void middle(Canvas c, Canvas.@Nullable Mark mark, String text) {
        if (mark != null) {
            c.disc(Canvas.MIDDLE, 72, 8, 0x73000000);
            c.mark(mark, Canvas.MIDDLE - 4, 68, 8, Canvas.WHITE);
        }
        c.label(text, Canvas.MIDDLE, 84, 0.5F);
    }

    /** Somebody's face with a red ring around it, for wherever they can be seen while they're live. */
    static void ring(Canvas c, CubitPage page, UUID who, float x, float y, float size) {
        float middle = x + size / 2, line = y + size / 2, wide = size * 0.04F + 0.25F, gap = size / 2 + wide * 0.9F;
        // It breathes a little. All of it is solid, as the edges would show where one color goes over another.
        float wave = 0.5F + 0.5F * (float) Math.sin(net.minecraft.util.Util.getMeasuringTimeMs() / 420.0);
        c.disc(middle, line, gap + wide * (1.2F + 1.3F * wave), Canvas.mix(Canvas.BACK, RED, 0.38F - 0.2F * wave));
        c.disc(middle, line, gap + wide, RED);
        c.disc(middle, line, gap, Canvas.BACK);
        page.face(c, who, x, y, size);
        String text = Canvas.say("cubit.live_tag");
        float letters = Math.clamp(size * 0.021F, 0.24F, 0.36F), room = c.boldWidth(text) * letters + 2.6F, high = letters * 7 + 1.8F, top = y + size - high * 0.55F;
        c.box(middle - room / 2 - 0.5F, top - 0.5F, room + 1, high + 1, 1.7F, Canvas.BACK);
        c.box(middle - room / 2, top, room, high, 1.3F, RED);
        c.boldCentered(text, middle, top + (high - 7 * letters) / 2, letters, Canvas.WHITE);
    }
}
