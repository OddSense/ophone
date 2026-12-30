package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The black pill around the camera, which is also where everything that's going on shows itself: a call, a timer, a song, a recording, the lock, and
 * short news like a nearly empty battery. It's as large as what it shows, and opens up when it's held.
 */
final class Island {
    /** Something that goes on in the background. The first one that's on gets the pill, and the next one a small circle beside it. */
    interface Live {
        boolean on();

        App app();

        /** The small thing on the left, in a square of this size. */
        void lead(Canvas c, float x, float y, float size);

        /** The small thing on the right, which ends there. */
        void trail(Canvas c, float right, float y, float high);

        /** How wide the small thing on the right is. */
        default float room(Canvas c) {
            return 4.2F;
        }

        /** How much room it takes when it's open, or 0 if there's nothing more to see. */
        default float high() {
            return 0;
        }

        /** Everything about it, with buttons. */
        default void large(Canvas c, float x, float y, float wide, float high) {
        }

        /** Whether it can already be seen on that page. */
        default boolean seen(@Nullable Page page) {
            return page != null && page.app == app();
        }

        default void tap(Phone phone) {
            phone.open(app());
        }

        /** How wide it is when it's open, and how round. */
        default float wide() {
            return LARGE;
        }

        default float round() {
            return 9;
        }

        /** Whether it's still open. Most are until somebody closes them. */
        default boolean stays() {
            return on();
        }

        /** Whether it can be moved around in and pressed without closing, and a finger next to it does what it always does. */
        default boolean free() {
            return false;
        }

        default void drag(float byX, float byY) {
        }

        default void let() {
        }
    }

    private record News(Canvas.Mark mark, int color, String text, long since) {
    }

    /** The bare pill, one with something on both sides, and how far from the top it is. */
    private static final float SMALL = 21, WIDE = 30.5F, HIGH = 6.6F, UP = 2.6F, LARGE = Canvas.WIDTH - 5;
    /** How far to the right of the middle the camera is. */
    private static final float LENS = 6.9F;
    private static final int SHOWN = 1700, OPENED = 700, HOLD = 330;

    private final Phone phone;
    private final List<Live> lives = new ArrayList<>();
    private @Nullable News news;
    private @Nullable Live open;
    /** How large it is, on its way to how large it should be, and how fast that goes. */
    private final float[] size = {SMALL, HIGH}, speed = new float[2];
    private long unlocked = -OPENED, pressed;
    private float beside;

    Island(Phone phone) {
        this.phone = phone;
    }

    /** More important ones come first. */
    void add(Live live) {
        lives.add(live);
    }

    /** Shows something short, like that the sound is off now. */
    void tell(Canvas.Mark mark, int color, String text) {
        news = new News(mark, color, text, Util.getMeasuringTimeMs());
    }

    void unlock() {
        unlocked = Util.getMeasuringTimeMs();
    }

    /** The finger is on it. */
    void press() {
        pressed = Util.getMeasuringTimeMs();
    }

    void release() {
        pressed = 0;
        if (open != null) open.let();
    }

    boolean isOpen() {
        return open != null;
    }

    boolean open(Live live) {
        return open == live;
    }

    /** Whether the finger moves what's open. */
    boolean grabs(float x, float y) {
        return open != null && open.free() && has(x, y);
    }

    /** Whether what's next to it can be used while it's open. */
    boolean free() {
        return open != null && open.free();
    }

    void drag(float byX, float byY) {
        if (open != null) open.drag(byX, byY);
    }

    /** Opens by itself for something that can't wait. */
    void show() {
        for (Live live : lives) if (live.on() && live.high() > 0) {
            show(live);
            return;
        }
    }

    void show(Live live) {
        news = null;
        open = live;
    }

    void shut() {
        if (open != null) open.let();
        open = null;
    }

    /** Below this, nothing of it is in the way. */
    float bottom() {
        return Canvas.Y + UP + size[1];
    }

    /** Everything between those belongs to it. */
    float left() {
        return Canvas.MIDDLE - size[0] / 2;
    }

    float right() {
        return Canvas.MIDDLE + size[0] / 2 + beside * (HIGH + 1.2F);
    }

    boolean has(float x, float y) {
        return Math.abs(x - Canvas.MIDDLE) < size[0] / 2 + 1 && y < bottom() + 1;
    }

    private static boolean since(long when, int howLong) {
        return Util.getMeasuringTimeMs() - when < howLong;
    }

    /** @param locked whether the phone waits to be unlocked, which it shows here */
    void draw(Canvas c, float seconds, boolean locked, @Nullable Page page) {
        List<Live> on = new ArrayList<>();
        for (Live live : lives) if (live.on() && !live.seen(page)) on.add(live);
        // What's open is in front of everything else that's on.
        if (open != null && !open.stays()) shut();
        if (open != null) {
            on.remove(open);
            on.addFirst(open);
        }
        Live first = on.isEmpty() ? null : on.getFirst(), second = on.size() > 1 ? on.get(1) : null;
        if (news != null && !since(news.since, SHOWN)) news = null;
        boolean lock = locked || since(unlocked, OPENED);
        if (pressed != 0 && !since(pressed, HOLD) && first != null && first.high() > 0 && news == null) {
            show(first);
            pressed = 0;
        }
        boolean both = news != null || lock || first != null;
        // The camera stays between both sides, so what's on the right starts after it, and after the light of somebody who listens or looks.
        float needs = (dots() ? 0.8F : 0) + (news != null ? c.boldWidth(news.text) * 0.36F : first != null ? first.room(c) : 0);
        float wide = open != null ? open.wide() : both ? Math.max(WIDE, 2 * (LENS + 2.4F + needs + 1.9F)) : SMALL, high = open != null ? open.high() : HIGH;
        // A finger on it makes it a little larger, so it can be felt.
        if (open == null && both && c.mouse != null && has(c.mouse.x, c.mouse.y)) {
            wide += 1.6F;
            high += 0.5F;
        }
        spring(0, wide, seconds);
        spring(1, high, seconds);
        beside = Phone.toward(beside, open == null && second != null && news == null && !lock ? 1 : 0, seconds * 12);

        float w = size[0], h = size[1], x = Canvas.MIDDLE - w / 2, y = Canvas.Y + UP, round = Math.min(h / 2, open == null ? 9 : open.round());
        if (beside > 0 && second != null) {
            // It comes out of the pill.
            float middle = x + w - HIGH / 2 + beside * (HIGH + 1.2F);
            c.disc(middle, y + HIGH / 2, HIGH / 2 * (0.5F + beside / 2), Canvas.BLACK);
            if (beside > 0.7F) second.lead(c, middle - 2.1F, y + HIGH / 2 - 2.1F, 4.2F);
            Live other = second;
            c.spot(middle - 4, y - 2, 8, HIGH + 4, () -> other.tap(phone));
        }
        c.box(x, y, w, h, round, Canvas.BLACK);
        lens(c, y + HIGH / 2, open != null ? 0.35F : 1);
        dot(c, y);
        if (open != null && h > open.high() * 0.72F && w > open.wide() * 0.9F) {
            Live live = open;
            // Next to it closes it again.
            if (!live.free()) c.spot(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, this::shut);
            c.spot(x, y, w, h, () -> {
                if (!live.free()) shut();
                live.tap(phone);
            });
            live.large(c, x, y, w, h);
            return;
        }
        // Only what there's already room for.
        float fits = (w - SMALL) / (WIDE - SMALL);
        if (open != null || fits < 0.72F) {
            return;
        }
        float in = x + 1.6F, line = y + (h - 4.2F) / 2, end = x + w - 1.7F;
        if (news != null) {
            c.mark(news.mark, in, line, 4.2F, news.color);
            c.boldRight(news.text, end, y + h / 2 - 1.25F, 0.36F, news.color);
        } else if (lock) {
            float part = Math.min(1, (Util.getMeasuringTimeMs() - unlocked) / 220F);
            c.mark(locked ? Canvas.Mark.LOCK : Canvas.Mark.UNLOCK, in, line - (locked ? 0 : (float) Math.sin(part * Math.PI) * 0.7F), 4.2F, Canvas.WHITE);
            // Something that's going on can still be seen next to the lock.
            if (first != null) first.trail(c, end, line, 4.2F);
            // The flashlight also works without unlocking the phone.
            if (first != null && first.free()) {
                Live live = first;
                c.spot(x, y - 1, w, h + 2, () -> live.tap(phone));
            }
        } else if (first != null) {
            first.lead(c, in, line, 4.2F);
            first.trail(c, end, line, 4.2F);
            Live live = first;
            c.spot(x, y - 1, w, h + 2, () -> live.tap(phone));
        }
    }

    /** Goes a little too far and comes back, like everything about it. */
    private void spring(int which, float to, float seconds) {
        for (float left = Math.min(seconds, 0.1F); left > 0; left -= 0.008F) {
            float step = Math.min(left, 0.008F);
            speed[which] += ((to - size[which]) * 300 - speed[which] * 27) * step;
            size[which] += speed[which] * step;
        }
        if (Math.abs(to - size[which]) < 0.02F && Math.abs(speed[which]) < 0.2F) {
            size[which] = to;
            speed[which] = 0;
        }
    }

    /** Somebody can see or hear what's going on, which an iPhone always shows. */
    private boolean dots() {
        return sees() || phone.web.listening() || phone.hears();
    }

    private boolean sees() {
        return phone.web.filming() || phone.calls.state() == Calls.State.TALKING && phone.calls.shown() != Calls.Shows.NOTHING || phone.films.filming() || phone.air.films();
    }

    /** Right next to the camera, whatever else is there. */
    private void dot(Canvas c, float y) {
        if (!dots()) return;
        c.disc(Canvas.MIDDLE + SMALL / 2 - 2.2F, y + HIGH / 2, 0.75F, sees() ? 0xFF30D158 : 0xFFFF9F0A);
        phone.films.seen();
    }

    // ---------------------------------------------------------------- without the phone

    private static final float ALONE = 21, SIDE = 1.7F;

    /** In a corner of the window, on top of the game and as large as it would be on the phone. */
    static void alone(DrawContext context, int side, Live live) {
        MinecraftClient client = MinecraftClient.getInstance();
        float width = client.getWindow().getFramebufferWidth(), height = client.getWindow().getFramebufferHeight(), scale = Pose.hand(width, height, side).scale();
        float far = (ALONE / 2 + SIDE) * scale;
        Canvas c = new Canvas(new Paint(context, new Pose(side < 0 ? far : width - far, height - (HIGH / 2 + SIDE) * scale, scale, 0, 0, 0)), null);
        // Its middle is the middle of the phone that isn't there.
        float x = Pose.WIDTH / 2F - ALONE / 2, y = Pose.HEIGHT / 2F - HIGH / 2;
        c.box(x, y, ALONE, HIGH, HIGH / 2, Canvas.BLACK);
        live.lead(c, x + 2, y + 1.2F, 4.2F);
        live.trail(c, x + ALONE - 2.4F, y + 1.2F, 4.2F);
        c.paint.finish();
    }

    /** The camera's glass: a dark ring, a lens that's deep blue and violet inside, and the light that's caught on it. It's a real thing, so it never moves. */
    private static void lens(Canvas c, float middleY, float strong) {
        float x = Canvas.MIDDLE + LENS;
        int seen = Math.round(255 * strong) << 24;
        c.disc(x, middleY, 1.95F, seen | 0x0B0B0E);
        c.fade(x - 1.72F, middleY - 1.72F, 3.44F, 3.44F, 1.72F, seen | 0x1B1C22, seen | 0x050507);
        c.fade(x - 1.42F, middleY - 1.42F, 2.84F, 2.84F, 1.42F, seen | 0x05060B, seen | 0x10152C);
        c.fade(x - 1.08F, middleY - 1.08F, 2.16F, 2.16F, 1.08F, seen | 0x0B1030, seen | 0x25418C);
        c.fade(x - 0.78F, middleY - 0.78F, 1.56F, 1.56F, 0.78F, seen | 0x1A1240, seen | 0x0A1C4C);
        c.disc(x, middleY + 0.05F, 0.42F, seen | 0x030308);
        // What it reflects: the sky above, something green from its coating, and one bright point.
        int soft = Math.round(110 * strong) << 24, faint = Math.round(70 * strong) << 24;
        c.box(x - 0.85F, middleY - 0.98F, 1.1F, 0.42F, 0.21F, soft | 0x8FA8FF);
        c.box(x + 0.1F, middleY + 0.55F, 0.72F, 0.26F, 0.13F, faint | 0x5BE0B8);
        c.disc(x - 0.42F, middleY - 0.45F, 0.17F, Math.round(230 * strong) << 24 | 0xFFFFFF);
    }

    // ---------------------------------------------------------------- pieces for the ones that go on

    /** A round button when it's open. */
    static void button(Canvas c, Canvas.Mark mark, float middleX, float middleY, float size, int color, int markColor, Runnable action) {
        boolean lit = c.lit(c.spot(middleX - size / 2, middleY - size / 2, size, size, action));
        c.disc(middleX, middleY, size / 2, lit ? Canvas.mix(color, Canvas.WHITE, 0.2F) : color);
        c.mark(mark, middleX - size * 0.27F, middleY - size * 0.27F, size * 0.54F, markColor);
    }
}
