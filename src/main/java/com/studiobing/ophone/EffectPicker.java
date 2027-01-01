package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/** What comes up when the button to send is held: every effect, shown on the message itself before it's sent. */
final class EffectPicker {
    private static final float ROW = 11;

    private final Phone phone;
    private final Chats.Talk shown;
    private final Bubbles bubbles;
    private final Pull pull = new Pull();
    private Consumer<Effect> send = effect -> {
    };
    private Chats.@Nullable Line line;
    private boolean open, screen;
    /** The one that's chosen among the ones with the bubble, or none, and the one that's there on all of the glass. */
    private @Nullable Effect one;
    private Effect whole = Effect.ECHO;
    /** When the one on the glass begins again, and how far the finger has pushed it aside. */
    private long again;
    private float startX, pushed;
    private boolean held;

    EffectPicker(Phone phone, Chats.Talk talk) {
        this.phone = phone;
        shown = new Chats.Talk(talk.name);
        bubbles = new Bubbles(phone, shown);
        bubbles.bare = true;
    }

    void open(String text, boolean green, Consumer<Effect> send) {
        this.send = send;
        line = new Chats.Line(true, "", text.isBlank() ? Canvas.say("one_photo", 1) : text.strip(), System.currentTimeMillis());
        line.way = green ? Chats.Way.TEXT : Chats.Way.PHONE;
        shown.lines.clear();
        shown.lines.add(line);
        shown.version++;
        bubbles.show.stop();
        one = null;
        whole = Effect.ECHO;
        screen = held = false;
        pushed = 0;
        pull.part = 0;
        open = true;
    }

    boolean close() {
        boolean was = open;
        open = false;
        bubbles.show.stop();
        return was;
    }

    boolean isOpen() {
        return open;
    }

    private void choose(Effect effect) {
        one = effect;
        play(effect);
    }

    private void play(Effect effect) {
        line.effect = effect == Effect.INK ? effect : null;
        line.clear = 0;
        bubbles.show.start(line, effect);
        again = Util.getMeasuringTimeMs() + effect.length + 700;
    }

    private void screen(boolean to) {
        if (screen == to) return;
        screen = to;
        one = null;
        line.effect = null;
        bubbles.show.stop();
        if (to) play(whole);
    }

    private void turn(int by) {
        List<Effect> all = Effect.all(true);
        whole = all.get(Math.floorMod(all.indexOf(whole) + by, all.size()));
        play(whole);
    }

    private void go(Effect effect) {
        close();
        send.accept(effect);
    }

    // ---------------------------------------------------------------- the finger

    boolean touches() {
        return open && screen;
    }

    void down(Vector2f at) {
        held = true;
        startX = at.x;
    }

    void drag(Vector2f at) {
        if (held) pushed = at.x - startX;
    }

    void up() {
        if (held && Math.abs(pushed) > 9) turn(pushed < 0 ? 1 : -1);
        held = false;
    }

    // ---------------------------------------------------------------- how it looks

    void draw(Canvas c, float seconds, int color) {
        pull.go(open, seconds * 16);
        if (pull.part < 0.01F || line == null) return;
        if (!held) pushed = Phone.toward(pushed, 0, seconds * 15);
        float part = pull.part;
        if (open) c.cover();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round((Canvas.isDark() ? 0xF7 : 0xF8) * part) << 24 | (Canvas.isDark() ? 0x0A0A0C : 0xF4F4F7));
        if (part < 0.5F) return;
        if (screen && open && Util.getMeasuringTimeMs() > again) play(whole);
        bubbles.refresh();
        float high = bubbles.high(), list = Canvas.END - 16 - ROW * 4, top = screen ? Canvas.END - 36 - high : Math.max(Canvas.TOP + 20, list - 8 - Math.min(high, list - Canvas.TOP - 28));
        if (screen) c.paint.shift(new Paint.Shift(c.paint.shift().x() + pushed * 0.5F * c.paint.shift().size(), c.paint.shift().y(), c.paint.shift().size()));
        Paint.Shift moved = c.paint.shift();
        bubbles.draw(c, top, Canvas.Y, Canvas.BOTTOM, 0);
        Bubbles.Piece piece = bubbles.piece(line);
        if (piece != null) bubbles.show.glass(c, piece.x, top + piece.y, piece.wide, piece.high, () -> bubbles.one(c, piece, 0, top + piece.y));
        if (screen) c.paint.shift(new Paint.Shift(moved.x() - pushed * 0.5F * moved.size(), moved.y(), moved.size()));
        c.boldCentered(Canvas.say("send_with"), Canvas.MIDDLE, Canvas.TOP + 1.5F, 0.5F, dark() ? Canvas.WHITE : Canvas.INK);
        halves(c, Canvas.TOP + 8);
        if (screen) glass(c, color);
        else list(c, list, color);
        float x = Canvas.RIGHT - 9, y = Canvas.END - 7;
        boolean lit = c.lit(c.spot(x - 6, y - 6, 12, 12, this::close));
        c.disc(x, y, 4.2F, lit ? 0xFF8E8E93 : 0xFF6A6A70);
        c.mark(Canvas.Mark.CROSS, x - 2.1F, y - 2.1F, 4.2F, Canvas.WHITE);
    }

    /** Whether what's behind the words is dark because of the effect. */
    private boolean dark() {
        return Canvas.isDark() || screen && bubbles.show.plays() && (whole == Effect.SPOTLIGHT || whole == Effect.LASERS || whole == Effect.FIREWORKS || whole == Effect.CELEBRATION);
    }

    private void halves(Canvas c, float y) {
        float wide = 46, high = 8, x = Canvas.MIDDLE - wide / 2;
        c.box(x, y, wide, high, high / 2, dark() ? 0x33FFFFFF : 0x1F000000);
        for (int i = 0; i < 2; i++) {
            boolean second = i == 1, on = screen == second;
            float left = x + i * wide / 2;
            c.spot(left, y - 1, wide / 2, high + 2, () -> screen(second));
            if (on) c.box(left + 0.7F, y + 0.7F, wide / 2 - 1.4F, high - 1.4F, high / 2 - 0.7F, dark() ? 0xFF6A6A70 : Canvas.WHITE);
            c.boldCentered(Canvas.say(second ? "effect.screen" : "effect.bubble"), left + wide / 4, y + 2.6F, 0.4F, dark() ? Canvas.WHITE : Canvas.INK);
        }
    }

    private void list(Canvas c, float y, int color) {
        float x = Canvas.RIGHT - 9;
        for (Effect effect : Effect.all(false)) {
            float middle = y + ROW / 2;
            boolean on = effect == one;
            String title = effect.title();
            float wide = c.boldWidth(title) * 0.42F;
            boolean lit = c.lit(c.spot(x - 12 - wide, y, wide + 18, ROW, () -> {
                if (on) go(effect);
                else choose(effect);
            }));
            if (on) {
                c.bold(title, x - 8 - wide, middle - 1.5F, 0.42F, Canvas.INK);
                arrow(c, x, middle, lit, color);
            } else {
                c.text(title, x - 6 - c.width(title) * 0.42F, middle - 1.5F, 0.42F, lit ? Canvas.INK : Canvas.SOFT);
                c.disc(x, middle, 1.5F, lit ? Canvas.INK : Canvas.SOFT);
            }
            y += ROW;
        }
    }

    private static void arrow(Canvas c, float x, float y, boolean lit, int color) {
        c.disc(x, y, 4.5F, lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
        c.mark(Canvas.Mark.SEND, x - 4, y - 4, 8, Canvas.WHITE);
    }

    private void glass(Canvas c, int color) {
        List<Effect> all = Effect.all(true);
        c.centered(Canvas.say("sent_with", whole.title()), Canvas.MIDDLE, Canvas.TOP + 19, 0.44F, dark() ? 0xCCFFFFFF : Canvas.SOFT);
        float y = Canvas.END - 7, each = 3.6F, x = Canvas.MIDDLE - each * (all.size() - 1) / 2;
        for (int i = 0; i < all.size(); i++) c.disc(x + i * each, y, 0.95F, all.get(i) == whole ? dark() ? Canvas.WHITE : Canvas.INK : dark() ? 0x59FFFFFF : 0x40000000);
        boolean lit = c.lit(c.spot(Canvas.RIGHT - 15, Canvas.END - 25, 12, 12, () -> go(whole)));
        arrow(c, Canvas.RIGHT - 9, Canvas.END - 19, lit, color);
    }
}
