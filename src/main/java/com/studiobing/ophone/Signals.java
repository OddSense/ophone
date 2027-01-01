package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * How phones tell each other that they're out, and in what color, on servers that don't have oPhone. All there is for that is the one mark in the skin's
 * settings, see {@link Phones#MARK}, which every server passes on to whoever's near:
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
    static final int PIECE = 5, EVERY = 360;
    private static final int PARTS = 5, START = 3, LONG = START + 2 * PARTS, AWAY = 16;
    /** Which iPhone it is comes after its color, for those that aren't like the first one. Each part of that has three pieces, so older phones never take it for the start of a color.
     * If even that doesn't say its color, that comes last, in the same way. All of it together has as many pieces as a long has bits. */
    private static final int MORE = Wear.BITS - Wear.PLAIN + 1, WHOLE = LONG + 3 * MORE, TINT = Wear.TINT + 1, FULL = WHOLE + 3 * TINT, FORGET = EVERY + FULL * PIECE + 60;
    private static final int MODEL = (1 << Wear.BITS) - 1;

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
        if (piece < 0) return false;
        if (piece < LONG) return piece(body, piece);
        int model = (body & MODEL) >> Wear.PLAIN, tint = body >> Wear.BITS;
        return piece < WHOLE ? model != 0 && more(model, piece - LONG, MORE) : piece < FULL && tint != 0 && more(tint, piece - WHOLE, TINT);
    }

    /** @return whether the mark has changed, so the server has to know */
    boolean tick(boolean out, int body) {
        boolean before = marked();
        // A color that has begun is finished first, as nobody could read half of one and half of another.
        boolean begun = out && this.out && since % EVERY / PIECE < 2 + LONG;
        // What comes after the color can still be another one.
        if (begun && (body & 15) == (this.body & 15)) this.body = body;
        if (out != this.out || body != this.body && !begun) {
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

    /** One piece with the mark in the first or the second place, and never one in the third. The last part says whether the rest is right. */
    private static boolean more(int rest, int at, int parts) {
        int part = at / 3;
        boolean one = part < parts - 1 ? (rest >> part & 1) != 0 : Integer.bitCount(rest) % 2 != 0;
        return at % 3 == (one ? 0 : 1);
    }

    // ---------------------------------------------------------------- understanding others

    private static final class Watch {
        boolean mark, phone, out;
        int body, changed, marked = -FORGET, started = -FORGET, seen;
        long read;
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
            if (mark && now - watch.started > FULL * PIECE) {
                watch.started = now;
                watch.read = 0;
            }
            watch.changed = now;
        }
        // After the color it's never there for two pieces in a row, unless something new begins.
        if (mark && now - watch.changed == 2 * PIECE - 3 && watch.changed - watch.started > LONG * PIECE) {
            watch.started = watch.changed;
            watch.read = 1;
        }
        if (mark) {
            watch.marked = now;
            watch.phone = true;
        } else if (now - watch.marked > FORGET) watch.phone = watch.out = false;

        // In the middle of each piece.
        int far = now - watch.started;
        if (far < FULL * PIECE && far % PIECE == PIECE / 2 && mark) watch.read |= 1L << far / PIECE;
        if (far == LONG * PIECE) read(watch);
        if (far == WHOLE * PIECE) more(watch);
        if (far == FULL * PIECE) tint(watch);
        if (mark && now - watch.changed >= AWAY) watch.out = false;
        else if (!mark && watch.phone && now - watch.changed >= AWAY) watch.out = true;
    }

    private static void read(Watch watch) {
        for (int body = 0; body < 16; body++) {
            long whole = 0;
            for (int i = 0; i < LONG; i++) if (piece(body, i)) whole |= 1L << i;
            if (whole == watch.read) {
                // Which one it is comes in a moment, and it's still the last one until then.
                watch.body = watch.body & ((watch.body & 15) == body ? ~15 : MODEL & ~15) | body;
                watch.out = true;
            }
        }
    }

    private static void more(Watch watch) {
        int model = rest(watch.read >>> LONG, MORE);
        // Its color only stays the same if the rest does too, until that's been said again.
        if (model >= 0 && model != (watch.body & MODEL) >> Wear.PLAIN) watch.body = watch.body & 15 | model << Wear.PLAIN;
    }

    private static void tint(Watch watch) {
        int tint = rest(watch.read >>> WHOLE, TINT);
        if (tint >= 0) watch.body = watch.body & MODEL | tint << Wear.BITS;
    }

    /** What these parts say, which is 0 if there was nothing, or -1 if it wasn't heard right. */
    private static int rest(long read, int parts) {
        read &= (1L << 3 * parts) - 1;
        if (read == 0) return 0;
        int rest = 0;
        for (int part = 0; part < parts - 1; part++) if ((read >> part * 3 & 1) != 0) rest |= 1 << part;
        long whole = 0;
        for (int i = 0; i < 3 * parts; i++) if (more(rest, i, parts)) whole |= 1L << i;
        return whole == read ? rest : -1;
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

    /** How far open somebody's is, on its way there. */
    private static final class Fold {
        float open;
        long last;
    }

    private final Map<UUID, Fold> folds = new HashMap<>();

    /** Theirs doesn't jump from one shape to the other either. */
    float open(UUID who, boolean opened) {
        Fold fold = folds.computeIfAbsent(who, one -> new Fold());
        long now = Util.getMeasuringTimeMs();
        float to = opened ? 1 : 0;
        // After a while of not being seen there's nothing to watch.
        fold.open = now - fold.last > 1000 ? to : Phone.toward(fold.open, to, (now - fold.last) / 1000F * 7);
        fold.last = now;
        return fold.open;
    }

    @Nullable State of(UUID who) {
        State state = told.get(who);
        if (state != null) return state;
        Watch watch = all.get(who);
        return watch == null || !watch.phone ? null : new State(watch.out, watch.body);
    }

    void clear() {
        folds.clear();
        all.clear();
        told.clear();
    }
}
