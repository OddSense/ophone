package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * All of the glass for one thing that's close: a large arrow toward it, how far it still is, and which way in words. The glass turns green once the player
 * looks the right way, so it can be read out of the corner of an eye while running with the phone in the hand.
 */
final class Nearby {
    /**
     * @param where which way it is, or null while nobody knows
     * @param sound makes it be heard, or null for something that has no sound
     */
    record Goal(String title, Supplier<@Nullable Toward> where, @Nullable Runnable sound, Supplier<Boolean> sounds) {
    }

    private static final int GREEN = 0xFF2FB650, DEEP = 0xFF1F9440, DARK = 0xFF0C0C0E;
    private @Nullable Goal goal;
    private final Pull pull = new Pull();
    /** Where the arrow points right now, on its way to where it should, and how green it is. */
    private float turn, green;

    void open(Goal goal) {
        this.goal = goal;
        green = 0;
        Toward now = goal.where.get();
        turn = now == null ? 0 : now.turn();
    }

    boolean close() {
        boolean was = goal != null;
        goal = null;
        return was;
    }

    boolean isOpen() {
        return goal != null;
    }

    private @Nullable Goal shown;

    void draw(Canvas c, float seconds) {
        pull.go(goal != null, seconds * 12);
        if (goal != null) shown = goal;
        if (pull.part < 0.01F || shown == null) return;
        Goal it = shown;
        c.cover();
        c.lower((1 - pull.part) * Canvas.HEIGHT, () -> Canvas.always(true, () -> all(c, it, seconds)));
    }

    private void all(Canvas c, Goal it, float seconds) {
        Toward way = it.where.get();
        boolean right = way != null && (way.ahead() || way.here());
        green = Phone.toward(green, right ? 1 : 0, seconds * 9);
        if (way != null) {
            float by = ((way.turn() - turn) % 360 + 540) % 360 - 180;
            turn += by * (1 - (float) Math.exp(-seconds * 16));
        }
        c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, () -> {
        });
        c.fade(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, Canvas.mix(DARK, GREEN, green), Canvas.mix(DARK, DEEP, green));
        c.bold(Canvas.say("find.finding"), Canvas.X + 5.5F, Canvas.TOP + 5, 0.4F, Canvas.mix(0xFF98989F, 0xFFC9F2D3, green));
        c.bold(c.boldFit(it.title, 0.74F, Canvas.WIDTH - 11), Canvas.X + 5.5F, Canvas.TOP + 9.4F, 0.74F, Canvas.WHITE);
        float middle = Canvas.Y + Canvas.HEIGHT * 0.46F;
        if (way == null) searching(c, middle);
        else if (way.here()) {
            float beat = (float) (Util.getMeasuringTimeMs() % 1600) / 1600;
            c.disc(Canvas.MIDDLE, middle, 13 + 13 * beat, Math.round(0x70 * (1 - beat)) << 24 | 0xFFFFFF);
            c.disc(Canvas.MIDDLE, middle, 13, Canvas.WHITE);
            c.mark(Canvas.Mark.CHECK, Canvas.MIDDLE - 7.5F, middle - 7.5F, 15, GREEN);
        } else Toward.arrow(c, Canvas.MIDDLE, middle, 40, turn, Canvas.WHITE);
        // The number's large and what it counts is small, as on every iPhone.
        float low = Canvas.BOTTOM - 49;
        String words = way == null ? Canvas.say("find.searching") : way.words();
        if (way != null && !way.here()) {
            String many = String.valueOf(Math.round(way.far()));
            c.bold(many, Canvas.X + 5.5F, low, 1.5F, Canvas.WHITE);
            c.bold(Canvas.say(many.equals("1") ? "find.block_word" : "find.blocks_word"), Canvas.X + 7.5F + c.boldWidth(many) * 1.5F, low + 4.4F, 0.74F, Canvas.mix(0xFFB4B4BA, 0xFFE2F8E7, green));
            low += 12.6F;
        } else low += 7;
        c.bold(c.boldFit(words, 0.66F, Canvas.WIDTH - 11), Canvas.X + 5.5F, low, 0.66F, Canvas.mix(0xFFB4B4BA, 0xFFE2F8E7, green));
        button(c, Canvas.Mark.CROSS, Canvas.X + 13, false, this::close);
        if (it.sound != null) button(c, Canvas.Mark.SOUND, Canvas.RIGHT - 13, it.sounds.get(), it.sound);
    }

    private static void button(Canvas c, Canvas.Mark mark, float middle, boolean on, Runnable action) {
        float y = Canvas.BOTTOM - 19;
        boolean lit = c.lit(c.spot(middle - 8, y - 8, 16, 16, action));
        c.disc(middle, y, 7, on ? Canvas.WHITE : lit ? 0x66FFFFFF : 0x3AFFFFFF);
        c.rim(middle - 7, y - 7, 14, 14, 7, 0.6F);
        c.mark(mark, middle - 3.7F, y - 3.7F, 7.4F, on ? 0xFF1C1C1E : Canvas.WHITE);
    }

    /** Dots that go around, as long as nobody knows where it is. */
    private static void searching(Canvas c, float middle) {
        double at = Util.getMeasuringTimeMs() / 1400.0 * Math.PI * 2;
        for (int i = 0; i < 28; i++) {
            double turn = Math.PI * 2 * i / 28, off = (at - turn) % (Math.PI * 2);
            float strong = (float) (1 - (off < 0 ? off + Math.PI * 2 : off) / (Math.PI * 2));
            c.disc(Canvas.MIDDLE + (float) Math.sin(turn) * 20, middle - (float) Math.cos(turn) * 20, 0.8F + strong * 0.8F, Math.round(60 + 195 * strong) << 24 | 0xFFFFFF);
        }
    }
}
