package com.studiobing.ophone;

import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * How phones tell each other that they're out, and in what color, on servers that don't have oPhone. All there is for that is the one mark in the skin's
 * settings, see {@link Everyone#MARK}, which every server passes on to whoever's near:
 * <ul>
 * <li>It's always there: a phone that's put away.
 * <li>It's gone, but comes back in a pattern now and then: a phone that's out. The pattern is the number of its color, so whoever has just come near
 * knows after a few seconds too.
 * <li>It's gone for good: no phone.
 * </ul>
 * In the pattern every part of the number is once with and once without the mark, so it never looks like one of the others, and it doesn't matter when
 * something's a little late.
 */
final class Signals {
    /** Ticks for one piece of the pattern, and how often it comes. */
    static final int PIECE = 5, EVERY = 300;
    private static final int PARTS = 5, START = 3, LONG = START + 2 * PARTS, AWAY = 16, FORGET = EVERY + LONG * PIECE + 60;

    /** What a server with oPhone or the pattern says about somebody's phone. */
    record State(boolean out, int body) {
    }

    // ---------------------------------------------------------------- telling others

    private boolean out;
    private int body, since;

    /** @return whether the mark is there now */
    boolean marked() {
        if (!out) return true;
        int piece = since % EVERY / PIECE - 2;
        return piece >= 0 && piece < LONG && piece(body, piece);
    }

    /** @return whether the mark has changed, so the server has to know */
    boolean tick(boolean out, int body) {
        boolean before = marked();
        if (out != this.out || body != this.body) {
            this.out = out;
            this.body = body;
            since = 0;
        } else since++;
        return marked() != before;
    }

    /** Two pieces with the mark and one without, and then two for each part of the number and one that says whether the rest is right. */
    private static boolean piece(int body, int at) {
        if (at < START) return at < 2;
        int part = (at - START) / 2;
        boolean one = part < PARTS - 1 ? (body >> part & 1) != 0 : Integer.bitCount(body & 15) % 2 != 0;
        return one == ((at - START) % 2 == 0);
    }

    // ---------------------------------------------------------------- understanding others

    private static final class Watch {
        boolean mark, phone, out;
        int body, changed, marked = -FORGET, started = -FORGET, read, seen;
    }

    private final Map<UUID, Watch> all = new HashMap<>();
    private final Map<UUID, State> told = new HashMap<>();
    private int now;

    /** Once a tick, after that everybody who's near is looked at. */
    void next() {
        now++;
        if (now % 1200 == 0) for (Iterator<Watch> each = all.values().iterator(); each.hasNext(); ) if (now - each.next().seen > 1200) each.remove();
    }

    void see(UUID who, boolean mark) {
        Watch watch = all.get(who);
        if (watch == null) {
            // Nobody without a phone has to be watched.
            all.put(who, watch = new Watch());
            watch.mark = mark;
            watch.changed = now;
        }
        watch.seen = now;
        if (mark != watch.mark) {
            watch.mark = mark;
            if (mark && now - watch.started > LONG * PIECE) {
                watch.started = now;
                watch.read = 0;
            }
            watch.changed = now;
        }
        if (mark) {
            watch.marked = now;
            watch.phone = true;
        } else if (now - watch.marked > FORGET) watch.phone = watch.out = false;

        // In the middle of each piece.
        int far = now - watch.started;
        if (far < LONG * PIECE && far % PIECE == PIECE / 2 && mark) watch.read |= 1 << far / PIECE;
        if (far == LONG * PIECE) read(watch);
        if (mark && now - watch.changed >= AWAY) watch.out = false;
        else if (!mark && watch.phone && now - watch.changed >= AWAY) watch.out = true;
    }

    private static void read(Watch watch) {
        for (int body = 0; body < 16; body++) {
            int whole = 0;
            for (int i = 0; i < LONG; i++) if (piece(body, i)) whole |= 1 << i;
            if (whole == watch.read) {
                watch.body = body;
                watch.out = true;
            }
        }
    }

    /** What a server with oPhone says, which is better than any pattern. */
    void told(UUID who, State state) {
        told.put(who, state);
    }

    /** @return whether they have a phone, or null as long as nobody knows */
    @Nullable Boolean has(UUID who) {
        Watch watch = all.get(who);
        return watch == null || !watch.phone && now - watch.changed < FORGET ? null : watch.phone;
    }

    @Nullable State of(UUID who) {
        State state = told.get(who);
        if (state != null) return state;
        Watch watch = all.get(who);
        return watch == null || !watch.phone ? null : new State(watch.out, watch.body);
    }

    void clear() {
        all.clear();
        told.clear();
    }
}
