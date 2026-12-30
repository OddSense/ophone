package com.studiobing.ophone;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.far.Air;
import com.studiobing.ophone.far.Bit;
import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.web.Broadcast;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Somebody else's live, for as long as somebody looks at it. */
final class Watching {
    /** How often this phone says that somebody's still there, and how long hearts are collected before they go out. */
    private static final int STAYS = 12_000, SOON = 3000, COLLECTS = 1500, GONE = 1500;
    /** Nothing comes this fast behind the last word of a live. */
    private static final int BEHIND = 14_000;

    final Bit live;
    final AirTalk talk;
    private final Phone phone;
    private final Faraway film = new Faraway();
    private final Broadcast in;
    private final Set<UUID> seen = new HashSet<>();
    private Set<UUID> away = Set.of();
    private long drawn = Util.getMeasuringTimeMs(), told = drawn, over, first;
    private int watching, given;
    private long hearts;
    private boolean paused, broken, closed, again, runs;

    Watching(Phone phone, Bit live) {
        this.phone = phone;
        this.live = live;
        talk = new AirTalk(phone);
        in = phone.web.broadcast(new Broadcast.Ear() {
            @Override
            public void picture(byte[] jpeg) {
                film.next(jpeg);
            }

            @Override
            public void broken() {
                MinecraftClient.getInstance().execute(() -> broken = true);
            }
        });
        phone.feed.cubit.tune(live, in::take);
    }

    /** @return whether it's still being watched */
    boolean tick() {
        long now = Util.getMeasuringTimeMs();
        if (now - drawn > GONE || !phone.online()) return false;
        in.loud(phone.settings.loudness());
        // The first time can get lost, as a connection may only just be there.
        if (given > 0 && now - told > COLLECTS || now - told > (again ? STAYS : SOON)) {
            told = now;
            again = true;
            phone.feed.cubit.air(Air.What.HERE, live.id(), "", Math.min(given, Air.HEARTS));
            given = 0;
        }
        if (over == 0 && !phone.feed.alive(live)) over = now;
        if (first == 0 && film.moves()) first = now;
        // The first picture is there a moment before the rest of it.
        if (first > 0 && now - first > 2000 && film.moves()) runs = true;
        return true;
    }

    /** What it looks like, or null as long as nothing has come. Only while drawing. */
    @Nullable GpuTextureView look() {
        drawn = Util.getMeasuringTimeMs();
        return film.last();
    }

    /** Whoever is live has ended it, and this phone has shown what there was until then. */
    boolean ended() {
        return over > 0 && (!film.moves() || Util.getMeasuringTimeMs() - over > BEHIND) && Util.getMeasuringTimeMs() - over > 1200;
    }

    /** It can't be shown on this computer. */
    boolean broken() {
        return broken;
    }

    /** It rests, and so does what's to be seen of it. */
    boolean paused() {
        return paused && !film.moves();
    }

    /** Nothing has come for a moment that should have. */
    boolean waits() {
        return runs && !paused && over == 0 && !film.moves();
    }

    /** The first picture is there already, but it doesn't move yet. */
    boolean begins() {
        return !runs && !paused && over == 0 && !film.moves();
    }

    int watching() {
        return Math.max(1, watching);
    }

    long hearts() {
        return hearts;
    }

    void heart(float x, float y) {
        if (!phone.feed.able()) return;
        given++;
        hearts++;
        talk.pop(x, y);
        talk.hearts(1);
    }

    void say(String text) {
        String clean = Letter.clean(text);
        if (clean.isEmpty() || !phone.feed.able()) return;
        if (clean.length() > Bit.WORDS) clean = clean.substring(0, Bit.WORDS);
        phone.feed.cubit.air(Air.What.SAY, live.id(), clean, 0);
        talk.say(phone.feed.me(), clean);
    }

    void take(Air air) {
        if (closed || !air.live().equals(live.id())) return;
        if (air.state() != null) {
            Air.State state = air.state();
            watching = state.watching();
            // One's own hearts were counted at once, and never go back.
            if (state.hearts() > hearts) hearts = state.hearts();
            paused = state.paused();
            Set<UUID> now = Set.copyOf(state.away());
            for (UUID one : now) if (!away.contains(one)) talk.hide(one);
            away = now;
            if (state.over() && over == 0) over = Util.getMeasuringTimeMs();
            return;
        }
        UUID who = air.player();
        Feed feed = phone.feed;
        if (who.equals(feed.me()) || away.contains(who) || feed.blocks(who) || feed.banned(who)) return;
        if (air.what() == Air.What.HERE && seen.add(who) && !who.equals(live.player())) talk.join(who);
        if (air.hearts() > 0) talk.hearts(air.hearts());
        if (air.what() == Air.What.SAY) talk.say(who, air.text());
    }

    void close() {
        if (closed) return;
        closed = true;
        phone.feed.cubit.leave();
        in.close();
        film.close();
    }

    /** For when the game closes. */
    void cut() {
        in.cut();
    }
}
