package com.studiobing.ophone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import org.jspecify.annotations.Nullable;

/**
 * Emergency SOS at the top of the game's screen, larger than anything else that comes in there, and red. It's there while the phone is away or only in the
 * hand, as that never comes up by itself: somebody else who needs help with an arrow toward them, or this player's own countdown with the key that stops it.
 */
final class SosBanner {
    private static final float FROM = 12, WIDE = 86, HIGH = 26, ROUND = 7.5F, SCALE = 1.42F, FAST = 12;
    private final Phone phone;
    private final Sos sos;
    private float part;
    private @Nullable Look last;
    /** For how long it says that somebody was called. */
    private static final long SHOWN = 5000;

    /** What's on it, so it can still be read on its way out. */
    private sealed interface Look {
    }

    private record Counts() implements Look {
    }

    private record Says(int color, String title, String text) implements Look {
    }

    private record Calls(Sos.Alarm who) implements Look {
    }

    SosBanner(Phone phone, Sos sos) {
        this.phone = phone;
        this.sos = sos;
    }

    void hide() {
        part = 0;
    }

    /** How far down it pushes everything else that comes in from there. */
    float room() {
        return part * (HIGH * SCALE + 2);
    }

    private @Nullable Look now() {
        if (phone.battery.dead()) return null;
        long since = System.currentTimeMillis() - sos.since();
        if (sos.state() == Sos.State.COUNTS) return new Counts();
        if (sos.state() == Sos.State.NOBODY) return new Says(0xE63A3A3E, Canvas.say("sos.title"), Canvas.say("sos.nobody"));
        if (sos.state() == Sos.State.ON && since < SHOWN) {
            long told = sos.helpers().stream().filter(one -> one.how != Sos.How.GONE).count();
            return new Says(0xE6D01226, Canvas.say("sos.active"), told == 1 ? Canvas.say("sos.told_one") : Canvas.say("sos.told", told));
        }
        Sos.Alarm one = sos.alarm();
        // Whoever has pressed that away doesn't need it in front of them anymore, except for how it ended.
        return one == null || one.seen && one.end == null && !one.comes ? null : new Calls(one);
    }

    void draw(DrawContext context, float seconds) {
        Look now = now();
        if (now != null) last = now;
        part = Phone.toward(part, now != null ? 1 : 0, seconds * FAST);
        if (part == 0 || last == null) return;
        MinecraftClient client = MinecraftClient.getInstance();
        float width = client.getWindow().getFramebufferWidth(), height = client.getWindow().getFramebufferHeight(), scale = Math.min(height * 0.0062F * SCALE, width * 0.92F / WIDE);
        Canvas.dress(true);
        Canvas.look = phone.look();
        Canvas.wall = Canvas.shine = Canvas.behind = null;
        Canvas c = new Canvas(new Paint(context, new Pose(width / 2, Banner.top(client) + (Pose.MIDDLE_Y - FROM) * scale, scale, 0, 0, 0)), null);
        c.loose();
        float y = FROM - (1 - part) * (HIGH + 6);
        switch (last) {
            case Counts it -> counts(c, y);
            case Says it -> says(c, y, it);
            case Calls it -> calls(c, y, it.who);
        }
        c.paint.finish();
    }

    private static float left() {
        return Canvas.MIDDLE - wide() / 2;
    }

    /** The same with every phone, as it isn't on its glass. */
    private static float wide() {
        return WIDE;
    }

    /** It has to be seen on everything, so there's more color in it than in other glass. */
    private static void glass(Canvas c, float y, int color) {
        for (int i = 4; i > 0; i--) c.box(left() - i * 0.4F, y - i * 0.4F + 0.4F, wide() + i * 0.8F, HIGH + i * 0.8F, ROUND + i * 0.4F, 0x0E000000);
        c.box(left(), y, wide(), HIGH, ROUND, color);
        c.rim(left(), y, wide(), HIGH, ROUND, 0.8F);
    }

    private void counts(Canvas c, float y) {
        glass(c, y, 0xF0D01226);
        float middle = y + HIGH / 2, x = left() + 13;
        SosScreen.ring(c, x, middle, 8, 1.5F, sos.state() == Sos.State.COUNTS ? sos.left() : 0);
        c.boldCentered(String.valueOf(Math.max(1, sos.count())), x, middle - 3.55F * 1.15F, 1.15F, Canvas.WHITE);
        float room = wide() - 29, size = Math.min(0.54F, room / c.boldWidth(Canvas.say("sos.title")));
        c.bold(Canvas.say("sos.title"), left() + 25, middle - 5.4F, size, Canvas.WHITE);
        String key = OPhone.key == null ? "" : OPhone.key.getBoundKeyLocalizedText().getString();
        c.text(c.fit(Canvas.say("sos.cancels", key), 0.44F, room), left() + 25, middle + 1.4F, 0.44F, 0xFFFFD9DC);
    }

    private static void says(Canvas c, float y, Says it) {
        glass(c, y, it.color);
        float middle = y + HIGH / 2, room = wide() - 29;
        c.disc(left() + 13, middle, 8, Canvas.WHITE);
        c.mark(Canvas.Mark.SOS, left() + 13 - 5.4F, middle - 5.4F, 10.8F, it.color | 0xFF000000);
        c.bold(c.boldFit(it.title, 0.54F, room), left() + 25, middle - 5.4F, 0.54F, Canvas.WHITE);
        c.text(c.fit(it.text, 0.42F, room), left() + 25, middle + 1.4F, 0.42F, 0xFFFFE3E5);
    }

    private static void calls(Canvas c, float y, Sos.Alarm one) {
        boolean safe = one.end == Sos.End.SAFE;
        glass(c, y, safe ? 0xF02AA84D : one.end != null ? 0xF03A3A3E : 0xF0D01226);
        float middle = y + HIGH / 2, x = left(), right = x + wide();
        // It beats like a heart, so it's noticed out of the corner of an eye.
        float beat = one.end != null ? 0 : (float) Math.max(0, Math.sin(System.currentTimeMillis() % 1000 / 1000.0 * Math.PI * 2));
        c.disc(x + 13, middle, 8.6F + beat * 0.8F, 0x60FFFFFF);
        c.disc(x + 13, middle, 8.4F, Canvas.WHITE);
        Contacts.face(c, one.from, x + 13 - 7.6F, middle - 7.6F, 15.2F);
        float from = x + 25, room = right - from - (one.end != null ? 4 : 21);
        c.bold(c.boldFit(Canvas.say(one.end == null ? "sos.needs" : "sos.title").toUpperCase(java.util.Locale.ROOT), 0.3F, room), from, middle - 8.4F, 0.3F, 0xFFFFDADD);
        c.bold(c.boldFit(one.title(), 0.6F, room), from, middle - 4.7F, 0.6F, Canvas.WHITE);
        if (one.end != null) {
            c.text(c.fit(SosScreen.end(one.end), 0.44F, room), from, middle + 2.8F, 0.44F, 0xFFF4F4F6);
            return;
        }
        SosScreen.state(c, one, from, middle + 3.2F, 0.4F, room, false, Canvas.WHITE);
        Toward way = one.way();
        float at = right - 11.4F;
        if (way == null) {
            c.mark(Canvas.Mark.GLOBE, at - 4.4F, middle - 7.6F, 8.8F, Canvas.WHITE);
            String where = new Pin(0, null, 0, one.world).where();
            c.boldCentered(c.boldFit(where, 0.32F, 19), at, middle + 4.6F, 0.32F, Canvas.WHITE);
            return;
        }
        Toward.arrow(c, at, middle - 3, 11, way.turn(), Canvas.WHITE);
        String far = way.blocks();
        c.boldCentered(far, at, middle + 5, Math.min(0.36F, 18 / c.boldWidth(far)), Canvas.WHITE);
    }
}
