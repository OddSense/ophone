package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.far.Bit;
import org.jspecify.annotations.Nullable;

/** Where this player goes live: first how they'd look, then everything around it while it goes on, and at the end how it was. */
final class LiveDesk extends LiveScreen {
    private final Field title = new Field(Bit.TITLE);

    LiveDesk(CubitPage page) {
        super(page);
    }

    private OnAir air() {
        return phone.air;
    }

    private boolean ready() {
        return phone.look().aired && Needs.there(phone);
    }

    @Override
    boolean night() {
        return ready() || phone.air.state() != OnAir.State.OFF;
    }

    @Override
    boolean talks() {
        return air().live();
    }

    @Override
    void say(String text) {
        air().say(text);
    }

    @Override
    @Nullable Field field() {
        return air().state() == OnAir.State.OFF && ready() ? title : super.field();
    }

    @Override
    void rest() {
        super.rest();
        title.focused = false;
    }

    @Override
    boolean back() {
        switch (air().state()) {
            case STARTING -> air().end(null);
            case LIVE -> {
                if (!writer.back()) leave();
            }
            case OVER -> {
                air().done();
                return false;
            }
            default -> {
                boolean was = title.focused;
                title.focused = false;
                return was;
            }
        }
        return true;
    }

    private void leave() {
        page.ask(Ask.sure(Canvas.say("cubit.live_end"), "", Canvas.say("end"), () -> air().end(null)));
    }

    private void begin() {
        title.focused = false;
        air().begin(com.studiobing.ophone.far.Letter.clean(title.real()));
    }

    @Override
    void draw(Canvas c) {
        float seconds = MessagesPage.seconds(frame);
        OnAir.State state = air().state();
        if (state == OnAir.State.OVER) {
            over(c);
            return;
        }
        if (state == OnAir.State.OFF && !phone.look().aired) {
            welcome(c);
            return;
        }
        if (state == OnAir.State.OFF && !Needs.there(phone)) {
            Needs.draw(c, phone, App.CUBIT, phone::back);
            return;
        }
        if (!phone.locked()) air().look();
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Canvas.BLACK);
        GpuTextureView view = phone.cameras.live();
        if (view != null) c.film(view, air().shows == Calls.Shows.FRONT, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0);
        shade(c);
        switch (state) {
            case OFF -> before(c);
            case STARTING -> counts(c);
            default -> live(c, seconds);
        }
    }

    // ---------------------------------------------------------------- before

    private void before(Canvas c) {
        float x = Canvas.X + 3, y = Canvas.TOP + 1, high = 10.4F, wide = Canvas.WIDTH - 19;
        c.spot(x, y, wide, high, () -> title.focused = true);
        c.glass(x, y, wide, high, high / 2, Canvas.bar(title.focused));
        page.face(c, feed.me(), x + 1.2F, y + 1.2F, high - 2.4F);
        title.draw(c, x + 7.6F, y, wide - 8, high, "", 0);
        if (title.text.isEmpty() && !title.focused) c.text(Canvas.say("cubit.live_title"), x + 11.6F, y + (high - 7 * 0.45F) / 2, 0.45F, SOFT);
        c.glassMark(Canvas.Mark.CROSS, Canvas.RIGHT - 8, y + high / 2, 9.4F, phone::back);
        if (!phone.used()) return;
        String trouble = air().trouble();
        float row = Canvas.BOTTOM - 46;
        boolean muted = air().muted();
        c.glassButton(Canvas.Mark.FLIP, "flip", Canvas.MIDDLE - 11, row, 12.5F, air().shows == Calls.Shows.BACK, air()::flip);
        c.glassButton(muted ? Canvas.Mark.MIC_OFF : Canvas.Mark.MIC, "mute", Canvas.MIDDLE + 11, row, 12.5F, muted, air()::mute);
        if (trouble != null) c.label(Canvas.say(trouble), Canvas.MIDDLE, Canvas.BOTTOM - 19, 0.44F);
        else c.button(Canvas.say("cubit.go_live"), Canvas.X + 8, Canvas.BOTTOM - 24, Canvas.WIDTH - 16, 13, RED, this::begin);
    }

    /** What somebody has to know before they do it for the first time. */
    private void welcome(Canvas c) {
        c.back();
        float middle = Canvas.MIDDLE, top = Canvas.TOP + 15;
        c.disc(middle, top, 8.5F, RED);
        c.mark(Canvas.Mark.VIDEO, middle - 5, top - 5, 10, Canvas.WHITE);
        float y = c.lines(Canvas.say("cubit.go_live"), top + 13, 0.72F, Canvas.INK) + 4;
        y = row(c, Canvas.Mark.GLOBE, "cubit.live_public", y);
        y = row(c, Canvas.Mark.MIC, "cubit.live_voice", y);
        y = row(c, Canvas.Mark.CLOUD, "cubit.live_free", y);
        row(c, Canvas.Mark.FLAG, "cubit.live_reports", y);
        c.button(Canvas.say("continue"), Canvas.X + 6, Canvas.BOTTOM - 30, Canvas.WIDTH - 12, 12.5F, RED, () -> {
            phone.look().aired = true;
            phone.settings.changed();
        });
        c.link(Canvas.say("not_now"), Canvas.BOTTOM - 13.5F, RED, phone::back);
    }

    private static float row(Canvas c, Canvas.Mark mark, String key, float y) {
        c.mark(mark, Canvas.X + 7, y + 0.4F, 7, RED);
        c.bold(Canvas.say(key), Canvas.X + 18.5F, y, 0.41F, Canvas.INK);
        var lines = c.wrap(Canvas.say(key + "_info"), 0.36F, Canvas.WIDTH - 18.5F - 5);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), Canvas.X + 18.5F, y + 4.4F + i * 3.8F, 0.36F, Canvas.SOFT);
        return y + 4.4F + lines.size() * 3.8F + 3.2F;
    }

    private void counts(Canvas c) {
        float left = air().left(), part = left % 1;
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x40000000);
        c.glassMark(Canvas.Mark.CROSS, Canvas.RIGHT - 8, Canvas.TOP + 6.2F, 9.4F, () -> air().end(null));
        if (left <= 0) {
            CubitPage.waits(c, Canvas.MIDDLE, 78, Canvas.WHITE);
            return;
        }
        // Every number jumps in and gets smaller until it's the next one's turn.
        float age = 1 - part, size = 3.4F + 1.8F * (float) Math.exp(-age * 9) - 0.4F * age;
        int seen = Math.round(255 * Math.min(1, Math.min(age * 8, part * 5)));
        String number = String.valueOf((int) Math.ceil(left));
        c.boldCentered(number, Canvas.MIDDLE + 0.5F, 78 - 3.5F * size + 0.6F, size, seen / 3 << 24);
        c.boldCentered(number, Canvas.MIDDLE, 78 - 3.5F * size, size, seen << 24 | 0xFFFFFF);
    }

    // ---------------------------------------------------------------- while it goes on

    private void live(Canvas c, float seconds) {
        OnAir air = air();
        feed.watch(java.util.List.of(air.id()));
        boolean muted = air.muted();
        below(c, air.talk, seconds, () -> button(c, 0, Canvas.Mark.FLIP, false, air::flip), () -> button(c, 1, muted ? Canvas.Mark.MIC_OFF : Canvas.Mark.MIC, muted, air::mute), () -> button(c, 2, Canvas.Mark.PLANE, false, () -> {
            Bit live = feed.live(air.id());
            if (live != null) page.share(live);
        }));
        head(c, feed.me(), air.hearts(), air.watching(), this::leave);
        tag(c, CallsPage.length(air.time() / 1000), air.title());
        if (air.weak()) c.label(Canvas.say("reconnecting"), Canvas.MIDDLE, 40, 0.42F);
        else if (air.deaf()) c.label(Canvas.say("no_microphone"), Canvas.MIDDLE, 40, 0.42F);
    }

    // ---------------------------------------------------------------- afterwards

    private void over(Canvas c) {
        night(c);
        OnAir.Summary how = air().summary();
        if (how == null) return;
        page.face(c, feed.me(), Canvas.MIDDLE - 12, Canvas.TOP + 9, 24);
        // It has never begun.
        boolean none = how.seconds() == 0 && how.why() != null;
        if (none) c.lines(Canvas.say(how.why()), Canvas.TOP + 41, 0.62F, Canvas.WHITE);
        else c.boldCentered(Canvas.say("cubit.live_over"), Canvas.MIDDLE, Canvas.TOP + 39, 0.72F, Canvas.WHITE);
        if (how.why() != null && !none) c.centered(Canvas.say(how.why()), Canvas.MIDDLE, Canvas.TOP + 46.5F, 0.42F, 0xFFB9B4C9);
        String[] keys = {"cubit.length", "cubit.viewers", "cubit.likes", "cubit.new_followers"};
        String[] values = {CallsPage.length(how.seconds()), Feed.count(how.viewers()), Feed.count((int) Math.min(how.hearts(), Integer.MAX_VALUE)), Feed.count(how.followers())};
        float x = Canvas.X + 5, wide = (Canvas.WIDTH - 10 - 2.5F) / 2, high = 19, y = Canvas.TOP + 55;
        for (int i = 0; i < 4 && !none; i++) {
            float left = x + i % 2 * (wide + 2.5F), top = y + i / 2 * (high + 2.5F);
            c.box(left, top, wide, high, 5, 0x1FFFFFFF);
            c.boldCentered(values[i], left + wide / 2, top + 4.2F, 0.74F, Canvas.WHITE);
            c.centered(Canvas.say(keys[i]), left + wide / 2, top + 12.4F, 0.36F, 0xFFB9B4C9);
        }
        if (phone.used()) c.button(Canvas.say("done"), Canvas.X + 8, Canvas.BOTTOM - 24, Canvas.WIDTH - 16, 13, CubitPage.COLOR, phone::back);
    }
}
