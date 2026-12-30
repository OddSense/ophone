package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The lock screen: the clock, a few small things below it, what's new from the bottom up, and two quick buttons. Holding it makes all of that editable.
 * It also comes down from the top left while the phone's in use.
 */
final class LockScreen {
    static final float LIST_FROM = 58, KEYS = 137, KEY = 12.5F;
    private static final float CLOCK_Y = 27.5F, SIZE = 2.25F, HIGH = Shade.HIGH_CARD, NEXT = Shade.NEXT_CARD, SHEET = 86;
    private static final int HOLD = 600, GLASS = 0x4DB4B4C8, LIT = 0x80C8C8DC;
    static final int[] COLORS = {0xFFFFFFFF, 0xFFFFD8A8, 0xFFFFB3C1, 0xFFFF8A80, 0xFFFFD54F, 0xFFA5E8B4, 0xFF9AE7F5, 0xFF9CC2FF, 0xFFCDB4FF, 0xFF1C1C1E};

    private enum Edit {
        NONE, WHOLE, CLOCK, WIDGETS, LEFT, RIGHT
    }

    private final Phone phone;
    /** How far somebody has looked through what's new. */
    final Page.Scroll scroll = new Page.Scroll();
    private final Page.Scroll list = new Page.Scroll();
    private Edit edit = Edit.NONE;
    private Edit last = Edit.CLOCK;
    private final Pull sheet = new Pull();
    private float editing;
    private long since;
    /** What's being pushed to the side, and how far. */
    private Notices.@Nullable Notice pushed;
    float side;

    LockScreen(Phone phone) {
        this.phone = phone;
    }

    // ---------------------------------------------------------------- the finger

    boolean editing() {
        return edit != Edit.NONE;
    }

    void edit() {
        edit = Edit.WHOLE;
    }

    void rest() {
        edit = Edit.NONE;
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
        if (edit == Edit.NONE) return false;
        edit = edit == Edit.WHOLE ? Edit.NONE : Edit.WHOLE;
        return true;
    }

    /** Where the list ends, above the buttons and the song. */
    float listTo() {
        return phone.player().shows() ? KEYS - 4 - MusicPage.CARD - 2 : KEYS - 3;
    }

    /** What's new under the finger. */
    Notices.@Nullable Notice at(Vector2f at) {
        List<Notices.Notice> all = phone.notices.all();
        for (int i = 0; i < all.size(); i++) {
            float[] seat = seat(i, all.size());
            if (seat[1] == 1 && at.y >= seat[0] && at.y < seat[0] + HIGH && at.x > Canvas.X + 2 && at.x < Canvas.RIGHT - 2) return all.get(i);
        }
        return null;
    }

    boolean looksThrough(Vector2f at) {
        return edit == Edit.NONE && !phone.notices.all().isEmpty() && at.y >= first() - 2 && at.y < listTo() + 2;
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

    void wheel(float up) {
        if (edit != Edit.NONE) list.by(-up * 14);
        else scroll.by(-up * 14);
    }

    void slide(float by) {
        list.by(by);
    }

    /** Whether the finger is on the sheet at the bottom. */
    boolean onSheet(Vector2f at) {
        return edit != Edit.NONE && edit != Edit.WHOLE && at.y > SHEET;
    }

    Page.@Nullable Sheet sheet(Vector2f from, float down) {
        if (!onSheet(from) || down < 0 || from.y > SHEET + 11 && list.at > 0) return null;
        return Page.sheet(sheet, Canvas.BOTTOM - SHEET, open -> {
            if (!open) edit = Edit.WHOLE;
        });
    }

    // ---------------------------------------------------------------- the list, which grows from the bottom

    private float first() {
        List<Notices.Notice> all = phone.notices.all();
        float room = Math.min(all.size(), 2) * NEXT + (all.size() > 2 ? 4 : 0);
        return Math.max(LIST_FROM, listTo() - room - scroll.at);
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
                float wide = -right - 2.5F, x = Canvas.RIGHT - 2.5F - wide;
                c.glass(x, seat[0], wide, HIGH, 5, right < -22 ? 0xE6FF453A : 0x80FF453A);
                if (wide > 7) c.mark(Canvas.Mark.CROSS, x + wide / 2 - 2.4F, seat[0] + HIGH / 2 - 2.4F, 4.8F, Canvas.WHITE);
            }
        }
        c.clip();
        // All of them at once, once somebody looks through them.
        float head = first() - 8;
        if (scroll.at < 3 || head < LIST_FROM - 4) return;
        c.bold(Canvas.say("notices"), Canvas.X + 5, head, 0.48F, Canvas.WHITE);
        float x = Canvas.RIGHT - 7.5F, y = head + 1.6F;
        boolean lit = c.lit(c.spot(x - 5, y - 4, 10, 8, phone.notices::clear));
        c.disc(x, y, 3, lit ? 0x80FFFFFF : 0x4DFFFFFF);
        c.mark(Canvas.Mark.CROSS, x - 1.7F, y - 1.7F, 3.4F, Canvas.WHITE);
    }

    private float clipFrom() {
        return phone.look().widgets.isEmpty() ? LIST_FROM - 11 : LIST_FROM;
    }

    // ---------------------------------------------------------------- drawing

    void draw(Canvas c, float seconds, boolean uses) {
        Look look = phone.look();
        if (since != 0 && edit == Edit.NONE && Util.getMeasuringTimeMs() - since > HOLD) {
            since = 0;
            edit = Edit.WHOLE;
            phone.holdsLock = false;
        }
        editing = Phone.toward(editing, edit == Edit.NONE ? 0 : 1, seconds * 14);
        boolean open = edit != Edit.NONE && edit != Edit.WHOLE;
        if (open) last = edit;
        sheet.go(open, seconds * 15);
        phone.home.wallpaper(c);
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, 0x4D000000, 0x26000000, 0x0D000000, 0x40000000);

        LocalDateTime now = LocalDateTime.now();
        int color = look.color, soft = color & 0xFFFFFF | 0xE6000000;
        c.clearCentered(Letters.SEMIBOLD.of(Canvas.DAY.format(now)), Canvas.MIDDLE, 20.5F, 0.44F, color, 0.08F);
        clock(c, now, look.font, Canvas.MIDDLE, CLOCK_Y, SIZE, color);
        widgets(c, look, soft);
        if (edit == Edit.NONE) list(c);
        if (phone.player().shows() && edit == Edit.NONE) MusicPage.card(c, phone, Canvas.X + 2.5F, KEYS - 4 - MusicPage.CARD, Canvas.WIDTH - 5, GLASS);
        key(c, look.left, Canvas.X + 13.5F, uses && edit == Edit.NONE);
        key(c, look.right, Canvas.RIGHT - 13.5F, uses && edit == Edit.NONE);
        if (editing > 0) edits(c, look);
        if (edit == Edit.NONE && phone.clock.rings()) phone.ringing.whole(c);
    }

    static void clock(Canvas c, LocalDateTime now, int font, float middle, float y, float size, int color) {
        Letters letters = Letters.CLOCKS[Math.clamp(font, 0, Letters.CLOCKS.length - 1)];
        String time = Canvas.TIME.format(now);
        float wide = letters.width(time) * size, most = Canvas.WIDTH - 12;
        if (letters == Letters.TALL) size *= 1.25F;
        else if (wide > most) size *= most / wide;
        c.clearCentered(letters.of(time), middle, y + (letters == Letters.TALL ? -1 : 0), size, color, 0.09F * size);
    }

    private void key(Canvas c, Control what, float middle, boolean uses) {
        Controls.key(c, phone, what, middle - KEY / 2, KEYS, KEY, KEY, uses);
    }

    private static final float BESIDE = 15;

    private void widgets(Canvas c, Look look, int color) {
        int count = look.widgets.size();
        for (int i = 0; i < count; i++) widget(c, look.widgets.get(i), Canvas.MIDDLE + (i - (count - 1) / 2F) * BESIDE, 47.5F, color);
    }

    /** A number with its symbol, or a ring with something in it. */
    void widget(Canvas c, LockWidget what, float middle, float y, int color) {
        var player = MinecraftClient.getInstance().player;
        int faint = color & 0xFFFFFF | 0x40000000;
        switch (what) {
            case WEATHER -> {
                Weather w = phone.weather.now();
                gauge(c, middle, y, w.high == w.low ? 0.5F : (float) ((w.warm - w.low) / (w.high - w.low)), color, faint);
                c.boldCentered(phone.degrees(w.warm), middle + 0.3F, y + 3.6F, 0.38F, color);
            }
            case BATTERY -> {
                gauge(c, middle, y, phone.look().charge / 100, color, faint);
                c.boldCentered(String.valueOf(Math.round(phone.look().charge)), middle, y + 3.6F, 0.38F, color);
            }
            case RINGS -> Rings.plain(c, middle, y + 4.6F, 4.8F, phone.fitness.rings(), color);
            case STEPS -> number(c, Canvas.Mark.STEPS, short0(phone.fitness.steps()), middle, y, color);
            case CALENDAR -> {
                LocalDateTime now = LocalDateTime.now();
                c.boldCentered(now.format(java.time.format.DateTimeFormatter.ofPattern("EEE")).toUpperCase(java.util.Locale.getDefault()), middle, y + 0.6F, 0.25F, color);
                c.boldCentered(String.valueOf(now.getDayOfMonth()), middle, y + 3.4F, 0.66F, color);
            }
            case COMPASS -> number(c, Canvas.Mark.ARROW, player == null ? "-" : heading(player.getYaw()), middle, y, color);
            case HEIGHT -> number(c, Canvas.Mark.UP, player == null ? "-" : String.valueOf(player.getBlockY()), middle, y, color);
            case DAYS -> number(c, Canvas.Mark.SUN, player == null ? "-" : short0((int) (player.getEntityWorld().getTimeOfDay() / 24000)), middle, y, color);
        }
    }

    private static String short0(int number) {
        return number < 10_000 ? String.valueOf(number) : number / 1000 + "K";
    }

    /** North, northeast, and so on, in short. */
    static String heading(float yaw) {
        return Canvas.say("way." + Math.floorMod(Math.round(yaw / 45), 8));
    }

    private static void number(Canvas c, Canvas.Mark mark, String text, float middle, float y, int color) {
        c.mark(mark, middle - 2.2F, y + 0.2F, 4.4F, color);
        c.boldCentered(text, middle, y + 6, 0.4F, color);
    }

    /** Most of a circle, open at the bottom. */
    private static void gauge(Canvas c, float middle, float y, float part, int color, int faint) {
        int count = 30;
        float r = 4.3F, line = y + 4.8F;
        for (int i = 0; i < count; i++) {
            double from = Math.PI * (1.25 - 1.5 * i / count), to = Math.PI * (1.25 - 1.5 * (i + 1.1) / count);
            c.line(middle + (float) Math.cos(from) * r, line - (float) Math.sin(from) * r, middle + (float) Math.cos(to) * r, line - (float) Math.sin(to) * r, 0.95F, i < part * count ? color : faint);
        }
    }

    // ---------------------------------------------------------------- editing

    private void edits(Canvas c, Look look) {
        c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0x40 * editing) << 24);
        boolean whole = edit == Edit.WHOLE;
        frame(c, 18.5F, 27, 8, Edit.CLOCK, true);
        frame(c, 45.5F, 12.5F, 6, Edit.WIDGETS, true);
        for (Edit side : new Edit[]{Edit.LEFT, Edit.RIGHT}) {
            float middle = side == Edit.LEFT ? Canvas.X + 13.5F : Canvas.RIGHT - 13.5F, line = KEYS + KEY / 2;
            c.spot(middle - 8, line - 8, 16, 16, () -> to(side));
            c.paint.rim(middle - KEY / 2 - 1.3F, KEYS - 1.3F, KEY + 2.6F, KEY + 2.6F, new float[]{8, 8, 8, 8}, 0.5F, edit == side ? 1.6F : 0.9F, Paint.Room.ALL);
        }
        pill(c, "wallpaper", Canvas.MIDDLE, KEYS + 2, 22, whole, () -> phone.wallpapers());
        pill(c, "done", Canvas.RIGHT - 11.4F, Canvas.Y + 3, 15, true, () -> edit = Edit.NONE);
        if (sheet.part > 0) c.lower((1 - sheet.part) * (Canvas.BOTTOM - SHEET), () -> panel(c, look));
    }

    private void to(Edit what) {
        if (edit != what) list.at = 0;
        edit = what;
    }

    private void frame(Canvas c, float y, float high, float round, Edit what, boolean uses) {
        float x = Canvas.X + 5, wide = Canvas.WIDTH - 10;
        boolean lit = uses && c.lit(c.spot(x, y, wide, high, () -> to(what)));
        c.box(x, y, wide, high, round, Math.round((lit || edit == what ? 0x26 : 0x12) * editing) << 24 | 0xFFFFFF);
        c.rim(x, y, wide, high, round, (edit == what ? 1.4F : 0.8F) * editing);
    }

    private static void pill(Canvas c, String key, float middle, float y, float wide, boolean uses, Runnable action) {
        boolean lit = uses && c.lit(c.spot(middle - wide / 2, y - 1, wide, 10, action));
        c.glass(middle - wide / 2, y, wide, 8, 4, lit ? 0x73C8C8DC : 0x4DB4B4C8);
        c.boldCentered(Canvas.say(key), middle, y + 2.6F, 0.4F, Canvas.WHITE);
    }

    private void panel(Canvas c, Look look) {
        c.box(Canvas.X, SHEET, Canvas.WIDTH, Canvas.BOTTOM - SHEET, 9, 0xF2242428);
        c.spot(Canvas.X, SHEET, Canvas.WIDTH, Canvas.BOTTOM - SHEET, () -> {
        });
        c.box(Canvas.MIDDLE - 5, SHEET + 1.6F, 10, 1, 0.5F, 0x66FFFFFF);
        c.boldCentered(Canvas.say(last == Edit.CLOCK ? "font_color" : last == Edit.WIDGETS ? "widgets" : "quick_button"), Canvas.MIDDLE, SHEET + 4.6F, 0.48F, Canvas.WHITE);
        float from = SHEET + 12, x = Canvas.X + 4, wide = Canvas.WIDTH - 8;
        boolean uses = edit == last;
        switch (last) {
            case CLOCK -> {
                LocalDateTime now = LocalDateTime.now();
                float each = wide / 3;
                for (int i = 0; i < Look.FONTS; i++) {
                    int font = i;
                    float left = x + i % 3 * each, y = from + i / 3 * 16;
                    boolean lit = uses && c.lit(c.spot(left, y, each, 15.5F, () -> {
                        look.font = font;
                        phone.settings.changed();
                    }));
                    c.box(left + 0.8F, y, each - 1.6F, 14.5F, 4, i == look.font ? 0x4DFFFFFF : lit ? 0x33FFFFFF : 0x1AFFFFFF);
                    if (i == look.font) c.rim(left + 0.8F, y, each - 1.6F, 14.5F, 4, 1.2F);
                    Letters letters = Letters.CLOCKS[i];
                    String time = Canvas.TIME.format(now);
                    float size = Math.min(0.78F, (each - 5) / letters.width(time));
                    c.centered(letters.of(time), left + each / 2, y + 7.2F - 3.5F * size, size, Canvas.WHITE);
                }
                float step = wide / COLORS.length;
                for (int i = 0; i < COLORS.length; i++) {
                    int color = COLORS[i];
                    float middle = x + (i + 0.5F) * step, y = from + 37.5F;
                    c.spot(middle - step / 2, y - 4, step, 8, () -> {
                        look.color = color;
                        phone.settings.changed();
                    });
                    if (color == look.color) c.disc(middle, y, 3.1F, Canvas.WHITE);
                    if (color == look.color) c.disc(middle, y, 2.65F, 0xFF242428);
                    c.disc(middle, y, 2.2F, color);
                    if (color == 0xFF1C1C1E) c.rim(middle - 2.2F, y - 2.2F, 4.4F, 4.4F, 2.2F, 1);
                }
            }
            case WIDGETS -> {
                LockWidget[] all = LockWidget.values();
                float each = wide / 4;
                for (int i = 0; i < all.length; i++) {
                    LockWidget one = all[i];
                    boolean on = look.widgets.contains(one);
                    float left = x + i % 4 * each, y = from + i / 4 * 21;
                    boolean lit = uses && c.lit(c.spot(left, y, each, 20, () -> {
                        if (!look.widgets.remove(one) && look.widgets.size() < LockWidget.MOST) look.widgets.add(one);
                        phone.settings.changed();
                    }));
                    c.box(left + 0.7F, y, each - 1.4F, 13, 3.6F, on ? 0x59FFFFFF : lit ? 0x33FFFFFF : 0x1AFFFFFF);
                    if (on) c.rim(left + 0.7F, y, each - 1.4F, 13, 3.6F, 1.2F);
                    widget(c, one, left + each / 2, y + 1.9F, Canvas.WHITE);
                    c.centered(c.fit(one.title(), 0.28F, each), left + each / 2, y + 14.6F, 0.28F, 0xE6FFFFFF);
                }
            }
            default -> {
                List<Control> all = java.util.Arrays.stream(Control.values()).filter(Control::key).toList();
                float each = wide / 5, row = 17;
                Control now = last == Edit.LEFT ? look.left : look.right;
                list.fit((all.size() + 4) / 5 * row + 5, Canvas.BOTTOM - from);
                c.clip(from - 1, Canvas.BOTTOM);
                for (int i = 0; i < all.size(); i++) {
                    Control one = all.get(i);
                    float left = x + i % 5 * each, y = from + i / 5 * row - list.at;
                    if (y > Canvas.BOTTOM || y + row < from) continue;
                    boolean lit = uses && c.lit(c.spot(left, y, each, row, () -> {
                        if (last == Edit.LEFT) look.left = one;
                        else look.right = one;
                        phone.settings.changed();
                    }));
                    c.disc(left + each / 2, y + 5, 4.6F, one == now ? 0xE6FFFFFF : lit ? 0x59FFFFFF : 0x26FFFFFF);
                    c.mark(one.mark, left + each / 2 - 2.3F, y + 2.7F, 4.6F, one == now ? 0xFF1C1C1E : Canvas.WHITE);
                    c.under(one.title(), left + each / 2, y + 10.6F, 0.25F, each - 0.6F, 0xE6FFFFFF);
                }
                c.clip();
            }
        }
    }
}
