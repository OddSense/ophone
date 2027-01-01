package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The lock screen: the clock, a few small things below it, what's new from the bottom up, and two quick buttons. Holding it makes all of that editable.
 * It also comes down from the top left while the phone's in use.
 */
final class LockScreen {
    static final float LIST_FROM = 55, KEYS = 137, KEY = 12.5F;
    /** Where the date and the widgets are, and how much closer the date and how much farther away the widgets are while they're changed. */
    static final float LINE_Y = 18.4F, WIDGETS_Y = 43.8F, LINE_UP = 2.2F, WIDGETS_DOWN = 3.1F;
    private static final float HIGH = Shade.HIGH_CARD, NEXT = Shade.NEXT_CARD;
    private static final int HOLD = 600, GLASS = 0x66505064, LIT = 0x80C8C8DC;
    private final Phone phone;
    /** How far somebody has looked through what's new. */
    final Page.Scroll scroll = new Page.Scroll();
    final Posters posters;
    final LockEdit edits;
    private long since;
    /** What's being pushed to the side, and how far. */
    private Notices.@Nullable Notice pushed;
    float side;

    LockScreen(Phone phone) {
        this.phone = phone;
        posters = new Posters(phone);
        edits = new LockEdit(phone, this);
    }

    // ---------------------------------------------------------------- the finger

    boolean editing() {
        return edits.on();
    }

    void edit() {
        edits.whole();
    }

    void rest() {
        edits.rest();
        scroll.at = 0;
        since = 0;
        pushed = null;
        side = 0;
    }

    /** The finger is down on nothing that can be pressed. */
    void hold() {
        since = Util.getMeasuringTimeMs();
    }

    void let() {
        since = 0;
    }

    /** One step back, or false if there's none. */
    boolean back() {
        return edits.back();
    }

    /** Where the list ends, above the buttons and the song. */
    float listTo() {
        return cardsTo() - phone.goings.room();
    }

    /** Where the cards of what goes on in the game end. */
    private float cardsTo() {
        if (phone.look().dial.low && !phone.look().widgets.isEmpty()) return lowest(phone.look().widgets) - 3.5F;
        return phone.player().shows() ? KEYS - 4 - MusicPage.CARD - 2 : KEYS - 3;
    }

    /** How much further down everything below the time is, for one that's higher than usual. */
    static float taller(Dial dial) {
        return (dial.tall() - 1) * TimeGlass.HIGH;
    }

    /** Where the widgets are when they're at the bottom, above the buttons and the song. */
    private float lowest(List<LockWidget> all) {
        float y = (phone.player().shows() && !editing() ? KEYS - 4 - MusicPage.CARD : KEYS) - 14;
        // Next to the upper one of two buttons there's only room for a few.
        return stacked() && LockWidget.spots(all) > 3 ? Math.min(y, KEYS - KEY - 3 - 12) : y;
    }

    /** Where the list starts at the earliest. */
    private float from() {
        return LIST_FROM + taller(phone.look().dial);
    }

    /** What's new under the finger. */
    Notices.@Nullable Notice at(Vector2f at) {
        List<Notices.Notice> all = phone.notices.all();
        for (int i = 0; i < all.size(); i++) {
            float[] seat = seat(i, all.size());
            if (seat[1] == 1 && at.y >= seat[0] && at.y < seat[0] + HIGH && at.x > Shade.CARD_X - 0.5F && at.x < Shade.CARD_X + Shade.CARD_WIDE + 0.5F) return all.get(i);
        }
        return null;
    }

    boolean looksThrough(Vector2f at) {
        return !editing() && !phone.notices.all().isEmpty() && at.y >= first() - 2 && at.y < listTo() + 2;
    }

    void push(Notices.@Nullable Notice what, float far) {
        pushed = what;
        side = Math.min(0, far);
    }

    /** Far enough to the side, it's gone. */
    void letPushed() {
        if (pushed != null && side < -22) phone.notices.remove(pushed);
        pushed = null;
        side = 0;
    }

    void wheel(Vector2f at, float up, float sideways) {
        if (editing()) edits.wheel(at, -up, -sideways);
        else scroll.by(-up * 14);
    }

    void slide(float by) {
        edits.list.by(by);
    }

    /** Whether the finger is on the sheet at the bottom. */
    boolean onSheet(Vector2f at) {
        return edits.onSheet(at);
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        return edits.sheet(from, down);
    }

    // ---------------------------------------------------------------- the list, which grows from the bottom

    private float first() {
        List<Notices.Notice> all = phone.notices.all();
        float room = Math.min(all.size(), 2) * NEXT + (all.size() > 2 ? 4 : 0);
        return Math.max(from(), listTo() - room - scroll.at);
    }

    /** How high one is, and how large. Those that don't fit are on a pile at the bottom, like cards. */
    private float[] seat(int i, int count) {
        float y = listTo() - Math.min(count, 2) * NEXT - (count > 2 ? 4 : 0) - scroll.at + i * NEXT, end = listTo() - HIGH - (count > 2 ? 4 : 0) - 1.5F;
        if (y <= end + 0.01F) return new float[]{y, 1};
        float below = (y - end) / NEXT;
        return new float[]{end + Math.min(2, below) * 2, 1 - Math.min(3, below) * 0.055F, below};
    }

    private void list(Canvas c) {
        List<Notices.Notice> all = List.copyOf(phone.notices.all());
        if (all.isEmpty()) return;
        float room = Math.min(all.size(), 2) * NEXT + (all.size() > 2 ? 4 : 0), clip = clipFrom();
        scroll.fit(all.size() * NEXT + (all.size() > 2 ? 4 : 0), Math.max(room, 1));
        c.clip(clip, Canvas.BOTTOM);
        for (int i = all.size() - 1; i >= 0; i--) {
            float[] seat = seat(i, all.size());
            if (seat[0] < clip - HIGH || seat[1] < 0.88F) continue;
            Notices.Notice notice = all.get(i);
            Paint.Shift was = c.paint.shift();
            float size = seat[1], right = notice == pushed ? side : 0;
            c.paint.shift(new Paint.Shift(was.x() + (Canvas.MIDDLE * (1 - size) + right) * was.size(), was.y() + (seat[0] + HIGH) * (1 - size) * was.size(), was.size() * size));
            c.aside(right);
            phone.shade.card(c, notice, seat[0], GLASS, size == 1 && right == 0, size == 1);
            c.aside(0);
            c.paint.shift(was);
            if (right < -9) {
                float wide = -right - 2.5F, x = Shade.CARD_X + Shade.CARD_WIDE - wide;
                c.glass(x, seat[0], wide, HIGH, 5, right < -22 ? 0xE6FF453A : 0x80FF453A);
                if (wide > 7) c.mark(Canvas.Mark.CROSS, x + wide / 2 - 2.4F, seat[0] + HIGH / 2 - 2.4F, 4.8F, Canvas.WHITE);
            }
        }
        c.clip();
        // All of them at once, once somebody looks through them.
        float head = first() - 8;
        if (scroll.at < 3 || head < from() - 4) return;
        c.bold(Canvas.say("notices"), Shade.CARD_X + 2.5F, head, 0.48F, Canvas.WHITE);
        float x = Shade.CARD_X + Shade.CARD_WIDE - 5, y = head + 1.6F;
        boolean lit = c.lit(c.spot(x - 5, y - 4, 10, 8, phone.notices::clear));
        c.disc(x, y, 3, lit ? 0x80FFFFFF : 0x4DFFFFFF);
        c.mark(Canvas.Mark.CROSS, x - 1.7F, y - 1.7F, 3.4F, Canvas.WHITE);
    }

    private float clipFrom() {
        return phone.look().widgets.isEmpty() || phone.look().dial.low ? from() - 12 : from();
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds, boolean uses) {
        if (since != 0 && !editing() && Util.getMeasuringTimeMs() - since > HOLD) {
            since = 0;
            edits.gallery();
            phone.holdsLock = false;
        }
        edits.move(c, seconds);
        if (edits.small()) edits.drawGallery(c);
        else {
            Poster now = posters.now();
            face(c, now, Wallpaper.now(phone), edits.opened(), edits.low(now.dial), 1, uses && !editing());
            if (!editing()) {
                list(c);
                phone.goings.cards(c, listTo() + 0.5F);
                if (phone.player().shows()) MusicPage.card(c, phone, Shade.CARD_X, KEYS - 4 - MusicPage.CARD, Shade.CARD_WIDE, GLASS);
            }
        }
        edits.draw(c, seconds);
        if (!editing() && phone.clock.rings()) phone.ringing.whole(c);
    }

    /**
     * Everything that belongs to the lock screen itself, also to one that isn't in use.
     *
     * @param open how far it's ready to be changed, and {@code keys} how much there is of the two buttons
     * @param low  how far down the widgets are, from right below the time to right above the buttons
     * @param uses whether those can be pressed
     */
    void face(Canvas c, Poster what, String wallpaper, float open, float low, float keys, boolean uses) {
        float leanX = what.deep ? edits.leanX : 0, leanY = what.deep ? edits.leanY : 0;
        if (what.deep) {
            // A little larger, so there's something to see on every side.
            float more = 0.06F, wide = Canvas.WIDTH * (1 + 2 * more), high = Canvas.HEIGHT * (1 + 2 * more);
            Wallpaper.draw(c, phone, wallpaper, Canvas.X - Canvas.WIDTH * more - leanX * Canvas.WIDTH * more, Canvas.Y - Canvas.HEIGHT * more - leanY * Canvas.WIDTH * more, wide, high, 0, Canvas.WHITE);
        } else Wallpaper.draw(c, phone, wallpaper, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0x4D000000, 0x26000000, 0x0D000000, 0x40000000);
        int own = Wallpaper.own(phone, wallpaper), color = what.dial.ink(own, false), soft = what.dial.ink(own, true) & 0xFFFFFF | 0xF2000000;
        float x = leanX * 0.9F, y = leanY * 0.9F;
        what.line.draw(c, phone, Canvas.MIDDLE + x, LINE_Y - LINE_UP * open + y, 0.4F, color, false);
        TimeGlass.draw(c, what.dial, TimeGlass.now(), Canvas.MIDDLE + x, TimeGlass.FROM + y, TimeGlass.HIGH, Canvas.WIDTH - 12, own, new float[]{Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT});
        float below = WIDGETS_Y + WIDGETS_DOWN * open + taller(what.dial), above = lowest(what.widgets);
        // While it's changed, the wallpaper and the rest of it have a row of their own down there.
        above += (Math.min(above, LockEdit.LOW + 3.6F) - above) * open;
        widgets(c, what.widgets, x, below + (above - below) * low + y, soft);
        if (keys <= 0) return;
        for (boolean right : new boolean[]{false, true}) {
            Control key = right ? what.right : what.left;
            if (key != null) Controls.key(c, phone, key, keyX(right) - KEY / 2, keyY(right), KEY, KEY, uses);
        }
    }

    /** The middle of one of the two buttons. Where the camera is in the corner, both are below it, one above the other. */
    float keyX(boolean right) {
        return stacked() ? Canvas.RIGHT - Bezel.HOLE_X - 0.6F : right ? Canvas.RIGHT - 13.5F : Canvas.X + 13.5F;
    }

    float keyY(boolean right) {
        return stacked() && !right ? KEYS - KEY - 3 : KEYS;
    }

    boolean stacked() {
        return phone.look().front() == Handset.Front.HOLE;
    }

    private void widgets(Canvas c, List<LockWidget> all, float right, float y, int color) {
        float x = Canvas.MIDDLE + right - LockWidget.spots(all) * LockWidgets.SPOT / 2;
        for (LockWidget one : all) {
            float wide = one.spots() * LockWidgets.SPOT;
            LockWidgets.draw(c, phone, one, x + wide / 2, y, color);
            x += wide;
        }
    }
}
