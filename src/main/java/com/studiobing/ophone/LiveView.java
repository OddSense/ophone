package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.far.Bit;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/** Somebody else's live. Pressing the picture twice gives it a heart, and every press right after that another one. */
final class LiveView extends LiveScreen {
    private static final int TWICE = 380, COMES = 8000;
    private final String id;
    private final long since = Util.getMeasuringTimeMs();
    private @Nullable UUID who;
    /** Why there's nothing more to see, once that's so. */
    @Nullable String over;
    private long tapped;

    LiveView(CubitPage page, String id) {
        super(page);
        this.id = id;
    }

    String id() {
        return id;
    }

    private @Nullable Watching now() {
        Watching now = phone.watching();
        return now != null && now.live.id().equals(id) ? now : null;
    }

    @Override
    boolean night() {
        return Needs.there(phone);
    }

    @Override
    boolean talks() {
        return over == null && now() != null && feed.able();
    }

    @Override
    void say(String text) {
        Watching now = now();
        if (now != null) now.say(text);
    }

    @Override
    boolean back() {
        return talks() && writer.back();
    }

    @Override
    void pressed(Vector2f at) {
        long time = Util.getMeasuringTimeMs();
        Watching now = now();
        if (now != null && time - tapped < TWICE) now.heart(at.x, at.y);
        tapped = time;
    }

    /** Nothing of it comes anymore. */
    private void end(String why) {
        over = why;
        writer.rest();
        phone.tune(null);
    }

    @Override
    void draw(Canvas c) {
        float seconds = MessagesPage.seconds(frame);
        Bit live = feed.live(id);
        if (live != null) who = live.player();
        feed.watch(List.of(id));
        if (over != null) {
            over(c);
            return;
        }
        if (!Needs.there(phone)) {
            Needs.draw(c, phone, App.CUBIT, phone::back);
            return;
        }
        if (live == null) {
            // It may take a moment until this phone has heard of it.
            if (Util.getMeasuringTimeMs() - since > COMES) end("cubit.live_gone");
            waits(c, null);
            return;
        }
        Watching now = now();
        if (now == null && !feed.alive(live)) {
            if (live.on() && Util.getMeasuringTimeMs() - since < COMES) waits(c, live.player());
            else end("cubit.live_over");
            return;
        }
        if (feed.hides(live) || phone.air.on()) {
            end(phone.air.on() ? "cubit.live_cannot" : "cubit.live_gone");
            return;
        }
        if (now == null) now = phone.tune(live);
        if (now == null) return;
        GpuTextureView view = now.look();
        if (now.ended() || now.broken()) {
            end(now.broken() ? "cubit.live_gone" : "cubit.live_over");
            over(c);
            return;
        }
        if (view == null) waits(c, now.paused() ? null : live.player());
        else CallsPage.fill(c, view, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0);
        shade(c);
        if (now.paused()) {
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x59000000);
            middle(c, Canvas.Mark.PAUSE, Canvas.say("cubit.live_paused"));
        } else if (view != null && now.waits()) {
            c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0x59000000);
            middle(c, null, Canvas.say("reconnecting"));
        } else if (view != null && now.begins()) CubitPage.waits(c, Canvas.MIDDLE, 90, Canvas.WHITE);
        Watching at = now;
        if (feed.able()) below(c, now.talk, seconds, () -> button(c, 0, Canvas.Mark.HEART, false, () -> at.heart(Canvas.RIGHT - 9, writer.top() - 16)), () -> button(c, 1, Canvas.Mark.PLANE, false, () -> page.share(live)),
            () -> button(c, 2, Canvas.Mark.MORE, false, () -> page.more(live, Canvas.RIGHT - 4, writer.top() - 33)));
        else below(c, now.talk, seconds);
        head(c, live.player(), now.hearts(), now.watching(), phone::back);
        tag(c, "", live.text());
    }

    /** Until the first picture is here. */
    private void waits(Canvas c, @Nullable UUID who) {
        night(c);
        if (who != null) page.face(c, who, Canvas.MIDDLE - 13, 55, 26);
        CubitPage.waits(c, Canvas.MIDDLE, 90, Canvas.WHITE);
        if (now() == null) c.glassMark(Canvas.Mark.CROSS, Canvas.RIGHT - 8, Canvas.TOP + 6.2F, 9.4F, phone::back);
    }

    private void over(Canvas c) {
        night(c);
        float y = 74;
        if (who != null) {
            UUID player = who;
            page.face(c, player, Canvas.MIDDLE - 13, 40, 26);
            c.boldCentered(c.boldFit(feed.person(player).name(), 0.5F, Canvas.WIDTH - 12), Canvas.MIDDLE, 70, 0.5F, 0xFFD5CFE6);
            y = 78;
            boolean on = feed.follows(player);
            if (phone.used() && feed.able() && !on && !feed.blocks(player) && !player.equals(feed.me())) c.button(Canvas.say("cubit.follow"), Canvas.MIDDLE - 18, 94, 36, 10.5F, CubitPage.COLOR, () -> feed.follow(player, true));
        }
        c.lines(Canvas.say(over), y, 0.66F, Canvas.WHITE);
        if (phone.used()) c.button(Canvas.say("done"), Canvas.X + 8, Canvas.BOTTOM - 24, Canvas.WIDTH - 16, 13, 0xFF2B3966, phone::back);
    }
}
