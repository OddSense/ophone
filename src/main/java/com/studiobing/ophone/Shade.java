package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.web.Web;
import net.minecraft.util.Util;

import java.time.LocalDateTime;
import java.util.List;

/** What the phone itself shows on top of the apps: the clock and the battery, what's new, the controls, questions, and the apps that are open. */
final class Shade {
    enum Over { NONE, CONTROLS, APPS }

    static final int CARD = 0x8C3A3A42;
    private static final int LIT = 0xA65A5A64;
    private final Phone phone;
    Over over = Over.NONE;
    /** How far it has come down. */
    final Pull pull = new Pull();
    private Over last = Over.NONE;
    final Controls controls;
    final Deck deck;
    /** How loud it shows, on the way to how loud it is. */
    private float loud;

    Shade(Phone phone) {
        this.phone = phone;
        controls = new Controls(phone);
        deck = new Deck(phone);
    }

    void open(Over what) {
        over = what;
        if (what == Over.CONTROLS) controls.rest();
        else if (what == Over.APPS) deck.open();
    }

    /** From the top, with its lower edge right under the finger. */
    void down(Over what, float y) {
        if (!pull.held) {
            open(what);
            pull.grab();
        }
        pull.to((y - Canvas.Y) / Canvas.HEIGHT);
    }

    /** Back up, as far as the finger has gone. */
    void up(float far) {
        if (!pull.held) pull.grab();
        pull.by(-Math.max(0, far) / Canvas.HEIGHT);
    }

    /** @param speed of the finger, down */
    void let(float speed) {
        if (pull.held && !pull.let(speed)) over = Over.NONE;
    }

    void draw(Canvas c, float seconds) {
        if (over != Over.NONE) last = over;
        // Those are drawn with the app.
        boolean down = last != Over.APPS;
        pull.go(over != Over.NONE && down, down ? seconds * 16 : 9);
        if (pull.part == 0 || !down) {
            if (over != Over.CONTROLS && controls.editing()) controls.rest();
            return;
        }
        c.cover();
        // It comes down as a whole, like the lock screen on the other side, with its lower edge under the finger. What's behind it stays where it is and is soft.
        float up = (1 - pull.part) * Canvas.HEIGHT;
        phone.below.take(phone.scene(), phone.moves() ? 0 : 60, phone::scene);
        c.paint.shift(new Paint.Shift(0, -up, 1));
        c.window(Canvas.Y + up, Canvas.BOTTOM, Canvas.ROUND);
        c.frost(phone.below.soft(), Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.WHITE);
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x8C08080E);
        GpuTextureView was = Canvas.behind;
        // Everything below the controls is soft already.
        Canvas.behind = null;
        controls.draw(c, seconds);
        Canvas.behind = was;
        if (up > 0) c.rim(Canvas.X, Canvas.Y + up, Canvas.WIDTH, Canvas.HEIGHT - up, Canvas.ROUND, 0.5F * Math.min(1, up / 6));
        c.whole();
        c.paint.shift(Paint.Shift.NONE);
    }

    // ---------------------------------------------------------------- always there

    void status(Canvas c, boolean locked) {
        float size = 0.43F, x = Canvas.RIGHT - 11.7F, y = Canvas.Y + 4.5F;
        Look look = phone.look();
        int color = locked || !phone.pale() ? Canvas.WHITE : Canvas.BLACK;
        if (!locked) {
            String time = Canvas.TIME.format(LocalDateTime.now());
            float left = Canvas.X + 6.2F, end = left + c.boldWidth(time) * size;
            if (phone.island.left() > end) c.bold(time, left, y - 0.15F, size, color);
            if (phone.settings.quiet() && phone.island.left() > end + 4) c.mark(Canvas.Mark.MOON, end + 0.9F, y - 0.4F, 3.2F, color);
        }
        // Whatever the island needs the room of is gone for as long.
        float from = phone.island.right() + 0.4F;
        if (x > from) battery(c, x, y, false, color);
        x -= 4.3F;
        if (x > from && look.airplane) c.mark(Canvas.Mark.AIRPLANE, x, y - 0.4F, 3.6F, color);
        else if (x > from && look.wifi) c.mark(Canvas.Mark.WIFI, x, y - 0.35F, 3.5F, color);
        if (!look.airplane && (look.wifi ? x - 4.6F : x - 1) > from) bars(c, look.wifi ? x - 4.6F : x - 1, y + 0.1F, look.cellular ? 4 : 0, color);
    }

    static void bars(Canvas c, float x, float y, int on) {
        bars(c, x, y, on, Canvas.WHITE);
    }

    private static void bars(Canvas c, float x, float y, int on, int color) {
        for (int i = 0; i < 4; i++) c.box(x + i * 1.08F, y + 2F - i * 0.62F, 0.76F, 0.9F + i * 0.62F, 0.25F, i < on ? color : color & 0xFFFFFF | 0x59000000);
    }

    void battery(Canvas c, float x, float y, boolean bare) {
        battery(c, x, y, bare, Canvas.WHITE);
    }

    /** As full as it is, with the number inside if somebody wants that. */
    private void battery(Canvas c, float x, float y, boolean bare, int color) {
        Look look = phone.look();
        float wide = 5.7F, high = 2.9F, full = wide * Math.clamp(look.charge / 100, 0, 1);
        int fill = look.saver ? 0xFFFFCC00 : phone.battery.charging() ? 0xFF34C759 : look.charge <= 20 ? 0xFFFF3B30 : color;
        c.box(x, y, wide, high, 1, color & 0xFFFFFF | 0x66000000);
        if (full > 0.1F) c.part(x, y, wide, high, 1, x, y, x + full, y + high, fill);
        c.box(x + wide + 0.3F, y + 0.9F, 0.45F, 1.1F, 0.22F, look.charge > 99 ? fill : color & 0xFFFFFF | 0x66000000);
        if (bare || !look.percent) return;
        String text = String.valueOf(Math.round(look.charge));
        c.boldCentered(text, x + wide / 2, y + 0.52F, 0.26F, fill == color ? color == Canvas.WHITE ? Canvas.BLACK : Canvas.WHITE : fill == 0xFFFFCC00 ? Canvas.BLACK : Canvas.WHITE);
    }

    /** The line at the bottom that goes home. */
    void line(Canvas c, boolean lit) {
        int color = phone.paleBelow() ? 0x000000 : 0xFFFFFF;
        c.box(Canvas.MIDDLE - 13, Canvas.BOTTOM - 2.9F, 26, 1, 0.5F, (lit ? 0xFF000000 : 0xD8000000) | color);
    }

    void volume(Canvas c, float seconds) {
        loud = Phone.toward(loud, phone.settings.muted() ? 0 : phone.settings.volume(), seconds * 20);
        float x = Canvas.X + 2.5F, y = 37, wide = 6.6F, height = 42, full = height * loud;
        c.glass(x, y, wide, height, wide / 2, 0x59303038);
        if (full > 0.02F) c.part(x, y, wide, height, wide / 2, x, y + height - full, x + wide, y + height, 0xF5FFFFFF);
        c.mark(phone.settings.muted() ? Canvas.Mark.MUTED : Canvas.Mark.SOUND, x + 1.2F, y + height - 6, 4.2F, full > 4 ? 0xFF6E6E73 : Canvas.WHITE);
    }

    // ---------------------------------------------------------------- what's new

    /** One on top of whatever's open. */
    void banner(Canvas c) {
        Notices.Notice notice = phone.notices.banner();
        if (notice == null || over != Over.NONE) return;
        float slide = phone.notices.bannerPart();
        over(() -> card(c, notice, Canvas.TOP + 1 - (1 - slide) * Notices.AWAY - phone.notices.pushed, CARD, true, true));
    }

    /** Glass on top of whatever's open. */
    void over(Runnable what) {
        GpuTextureView was = Canvas.behind;
        // On the lock screen it's the wallpaper, which is there already.
        if (phone.lift > 0.5F) {
            phone.below.take(phone.scene(), 90, phone::scene);
            Canvas.behind = phone.below.soft();
        }
        what.run();
        Canvas.behind = was;
    }

    static final float HIGH_CARD = 18.5F, NEXT_CARD = HIGH_CARD + 1.5F;

    void card(Canvas c, Notices.Notice notice, float y, int color, boolean uses, boolean text) {
        float x = Canvas.X + 2.5F, wide = Canvas.WIDTH - 5, name = 0.41F, size = 0.38F, left = x + 15.4F, room = wide - 18.4F;
        boolean lit = uses && c.lit(c.spot(x, y, wide, HIGH_CARD, () -> {
            over = Over.NONE;
            phone.notices.open(notice);
        }));
        c.glass(x, y, wide, HIGH_CARD, 6, lit ? color == CARD ? LIT : 0x80C8C8DC : color);
        if (!text) return;
        c.icon(notice.app(), x + 3, y + (HIGH_CARD - 10) / 2, 10);
        String when = System.currentTimeMillis() - notice.time() < 60_000 ? Canvas.say("now") : Canvas.when(notice.time());
        // Whoever sees the locked phone doesn't have to see what it says.
        boolean secret = phone.locked() && !phone.look().previews;
        var lines = c.wrap(secret ? Canvas.say("notification") : notice.text(), size, room);
        // With less than two lines, what's there is still in the middle.
        float top = y + (2 - Math.min(2, lines.size())) * 2.05F;
        c.right(when, x + wide - 3.4F, top + 3.6F, 0.3F, 0xA0FFFFFF);
        c.bold(c.boldFit(secret ? notice.app().title() : notice.title(), name, room - c.width(when) * 0.3F - 2), left, top + 3.2F, name, Canvas.WHITE);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            float at = top + 7.9F + i * 4.1F;
            if (i == 0 || lines.size() < 3) c.text(lines.get(i), left, at, size, 0xFFE8E8EC);
            else c.text(c.fit(Canvas.plain(lines.get(i)) + " " + Canvas.plain(lines.get(2)), size, room), left, at, size, 0xFFE8E8EC);
        }
    }

    /** Something an app wants to be allowed, on top of everything. */
    void question(Canvas c, Phone.Question question) {
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x66000000);
        float x = Canvas.X + 4, wide = Canvas.WIDTH - 8, size = 0.52F;
        var lines = Letters.SEMIBOLD.wrap(Canvas.say(question.wish() == Web.Wish.CAMERA ? "allow_camera" : "allow_microphone", question.who()), (wide - 10) / size);
        float high = 35 + lines.size() * 6, y = 81 - high / 2;
        c.glass(x, y, wide, high, 8, 0xB82A2A30);
        c.mark(question.wish() == Web.Wish.CAMERA ? Canvas.Mark.VIDEO : Canvas.Mark.MIC, Canvas.MIDDLE - 4, y + 5, 8, Canvas.WHITE);
        for (int i = 0; i < lines.size(); i++) c.centered(lines.get(i), Canvas.MIDDLE, y + 16 + i * 6, size, Canvas.WHITE);
        float half = (wide - 9) / 2;
        choice(c, "dont_allow", x + 3, y + high - 14, half, 0x5CB8B8C8, () -> phone.answer(false));
        choice(c, "allow", x + 6 + half, y + high - 14, half, Canvas.BLUE, () -> phone.answer(true));
    }

    static void choice(Canvas c, String key, float x, float y, float wide, int color, Runnable action) {
        boolean lit = c.lit(c.spot(x, y, wide, 11, action));
        c.box(x, y, wide, 11, 5.5F, lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
        c.boldCentered(Canvas.say(key), x + wide / 2, y + 4, 0.43F, Canvas.WHITE);
    }

    // ---------------------------------------------------------------- the apps that are open

    /** Whether the app is a card right now, or there's a list of them. */
    boolean cards() {
        return deck.shows();
    }

    static boolean recentlyShown(long since, int howLong) {
        return Util.getMeasuringTimeMs() - since < howLong;
    }
}
