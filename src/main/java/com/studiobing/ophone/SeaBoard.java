package com.studiobing.ophone;

import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.Random;

/**
 * Both seas of {@link Sea}: the one that's being shot at is large, and the other one small. Ships of the other player are only ever drawn once they're sunk,
 * or when it's over.
 */
final class SeaBoard extends Board {
    private static final int FALLS = 420, SHOWN = 420, AGAIN = 950, FIRST = 700;
    private static final float GAP = 4;

    private final Random random = new Random();
    /** The own ships until they're sent, which can still be moved. */
    private Sea.@Nullable Fleet placing;
    private int carried = -1, part;
    private boolean moved;
    private final Vector2f start = new Vector2f(), finger = new Vector2f();
    /** How each ship of those is turned, on its way to that. */
    private final float[] turned = new float[Sea.LONG.length];

    /** What's known about the large sea, which is a little behind while a shot is in the air. */
    private int[] known = new int[Sea.CELLS];
    /** The shot that's in the air or has just come down. */
    private int cell = -1;
    private long shotAt;
    private boolean down;
    /** The turn that's played again, and which of its shots is next. */
    private @Nullable Sea again;
    private int next;
    private long nextAt;
    private float x, y, size = 1;

    SeaBoard(MatchView view) {
        super(view);
    }

    private Sea game() {
        return (Sea) view.game;
    }

    /** Whose sea is the large one. */
    private int large() {
        if (again != null) return 1 - again.player();
        return placing != null || game().fleets[1 - view.me] == null || game().turn == 1 ? view.me : 1 - view.me;
    }

    @Override
    void show() {
        again = null;
        cell = -1;
        placing = null;
        if (view.game != view.last && game().fleets[view.me] == null && !game().gave) {
            placing = Sea.Fleet.random(random);
            for (int i = 0; i < turned.length; i++) turned[i] = placing.down[i] ? 1 : 0;
        }
        known = game().shot[large()].clone();
        // It was closed before the turn went out.
        if (view.game != view.last && game().done) view.finish(900);
    }

    @Override
    boolean replay(Game last) {
        Sea sea = (Sea) last;
        if (sea.turn == 1 || sea.count() == sea.before) return false;
        again = sea;
        next = sea.before;
        nextAt = Util.getMeasuringTimeMs() + FIRST;
        cell = -1;
        known = sea.until(0).shot[1 - sea.player()].clone();
        return true;
    }

    @Override
    boolean replays() {
        return again != null;
    }

    @Override
    void skip() {
        show();
    }

    private void time() {
        long now = Util.getMeasuringTimeMs();
        if (cell >= 0 && !down && now - shotAt >= FALLS) {
            down = true;
            known = (again != null ? again.until(next - again.before) : game()).shot[large()].clone();
            int what = known[cell];
            Notices.sound(what == Sea.MISS ? SoundEvents.BLOCK_WOOL_PLACE : what == Sea.SUNK ? SoundEvents.BLOCK_NOTE_BLOCK_BELL.value() : SoundEvents.BLOCK_WOOD_PLACE, what == Sea.SUNK ? 0.8F : 0.7F, 0.4F);
            if (what == Sea.SUNK) view.say(Canvas.say("game.sea.sunk"));
            if (again == null && game().done) view.finish(1200);
        }
        if (cell >= 0 && down && now - shotAt >= FALLS + SHOWN && again == null && !game().done) cell = -1;
        if (again == null || now < nextAt) return;
        if (next >= again.count()) {
            show();
            return;
        }
        cell = again.shot(next++);
        shotAt = now;
        down = false;
        nextAt = now + AGAIN + (next == again.count() ? 500 : 0);
    }

    // ---------------------------------------------------------------- the finger

    private int cell(Vector2f at) {
        float column = (at.x - x) / size * Sea.SIZE, row = (at.y - y) / size * Sea.SIZE;
        return column < 0 || row < 0 || column >= Sea.SIZE || row >= Sea.SIZE ? -1 : (int) row * Sea.SIZE + (int) column;
    }

    @Override
    boolean touches(Vector2f at) {
        if (!view.turn()) return false;
        return cell(at) >= 0 && (placing != null ? placing.on(cell(at)) >= 0 : cell < 0 && game().can(cell(at)));
    }

    @Override
    void down(Vector2f at) {
        if (!view.turn()) return;
        start.set(at);
        finger.set(at);
        moved = false;
        int there = cell(at);
        if (placing == null || there < 0) return;
        carried = placing.on(there);
        for (int i = 0; carried >= 0 && i < Sea.LONG[carried]; i++) if (placing.cell(carried, i) == there) part = i;
    }

    @Override
    void drag(Vector2f at) {
        finger.set(at);
        moved |= at.distance(start) > 1.5F;
    }

    @Override
    void up(Vector2f at) {
        if (placing != null) {
            if (carried < 0) return;
            boolean tall = placing.down[carried];
            if (moved) {
                // Where its first square is now, which doesn't have to be in the water.
                float column = (at.x - start.x) / size * Sea.SIZE + placing.at[carried] % Sea.SIZE, row = (at.y - start.y) / size * Sea.SIZE + placing.at[carried] / Sea.SIZE;
                put(carried, tall, column, row);
            } else {
                // Around the part that was clicked.
                int pivot = placing.cell(carried, part);
                put(carried, !tall, pivot % Sea.SIZE - (tall ? part : 0), pivot / Sea.SIZE - (tall ? 0 : part));
            }
            Notices.sound(SoundEvents.BLOCK_WOOL_PLACE, 1.2F, 0.3F);
            carried = -1;
            return;
        }
        int there = cell(at);
        if (moved || there < 0 || cell >= 0 || !view.turn() || !game().can(there)) return;
        game().shoot(there);
        view.keep();
        cell = there;
        shotAt = Util.getMeasuringTimeMs();
        down = false;
    }

    /** As close to there as the other ships leave room for it. */
    private void put(int ship, boolean tall, float column, float row) {
        Sea.Fleet best = null;
        float least = Float.MAX_VALUE;
        for (int at = 0; at < Sea.CELLS; at++) {
            float far = (at % Sea.SIZE - column) * (at % Sea.SIZE - column) + (at / Sea.SIZE - row) * (at / Sea.SIZE - row);
            if (far >= least) continue;
            Sea.Fleet one = placing.copy();
            one.at[ship] = at;
            one.down[ship] = tall;
            if (!one.fits()) continue;
            best = one;
            least = far;
        }
        // There's nowhere for it to lie that way, so it stays.
        if (best != null) placing = best;
    }

    private void shuffle() {
        placing = Sea.Fleet.random(random);
        Notices.sound(SoundEvents.BLOCK_WOOL_PLACE, 1.4F, 0.3F);
    }

    private void placed() {
        game().place(placing);
        placing = null;
        if (game().done) {
            view.send();
            return;
        }
        view.keep();
        known = game().shot[large()].clone();
    }

    // ---------------------------------------------------------------- drawing

    @Override
    @Nullable String status() {
        return placing != null ? Canvas.say("game.sea.place") : null;
    }

    @Override
    String why() {
        return Canvas.say("game.sea.end");
    }

    @Override
    float badge(Canvas c, int player, float right, float middle) {
        // The same as what can be seen, so nobody knows before the shot is down.
        int left = 0;
        Sea sea = again != null ? again : game();
        if (sea.fleets[player] == null) left = Sea.LONG.length;
        else for (int i = 0; i < Sea.LONG.length; i++) if ((player == large() ? known : sea.shot[player])[sea.fleets[player].at[i]] != Sea.SUNK) left++;
        String text = "" + left;
        float size = 0.42F, wide = c.boldWidth(text) * size;
        c.bold(text, right - wide, middle - 3.5F * size, size, Canvas.INK);
        c.mark(Canvas.Mark.BOAT, right - wide - 5.6F, middle - 2.6F, 5, Canvas.SOFT);
        return wide + 6.5F;
    }

    @Override
    void draw(Canvas c, float seconds, Area room, @Nullable Area side) {
        time();
        boolean over = view.over() && again == null;
        float below = side != null || over ? 0 : 34;
        size = Math.min(room.wide(), room.high() - below - (below == 0 ? 0 : GAP));
        float all = size + (below == 0 ? 0 : GAP + below);
        x = room.x() + (room.wide() - size) / 2;
        y = room.y() + Math.max(0, room.high() - all) * 0.35F;
        Sea sea = again != null ? again : game();
        int shown = large();
        water(c, x, y, size);
        if (placing != null) place(c, seconds);
        else {
            Sea.Fleet fleet = sea.fleets[shown];
            for (int i = 0; fleet != null && i < Sea.LONG.length; i++) {
                boolean sunk = known[fleet.at[i]] == Sea.SUNK;
                if (shown == view.me || sunk || over) ship(c, x, y, size, fleet.at[i], fleet.down[i], Sea.LONG[i], sunk ? 2 : shown == view.me ? 0 : 1);
            }
            shots(c, x, y, size, known);
        }
        if (view.turn() && placing == null && cell < 0 && c.mouse != null && game().can(cell(c.mouse))) {
            float one = size / Sea.SIZE;
            int at = cell(c.mouse);
            c.box(x + at % Sea.SIZE * one + 0.3F, y + at / Sea.SIZE * one + 0.3F, one - 0.6F, one - 0.6F, one * 0.2F, 0x50FFFFFF);
        }
        if (cell >= 0) shot(c);
        if (over) return;
        float top = side == null ? y + size + GAP : side.y() + 2, left = side == null ? x : side.x(), wide = side == null ? size : side.wide();
        if (placing != null) {
            float one = (wide - 2) / 2, high = 11.5F, at = side == null ? top + 3 : top;
            MatchView.pressed(c, Canvas.say("shuffle"), left, at, one, high, Canvas.INK, this::shuffle);
            MatchView.pressed(c, Canvas.say(game().turn == 1 ? "game.send" : "game.start"), left + one + 2, at, one, high, Canvas.BLUE, this::placed);
            return;
        }
        // Nobody has shot at anything yet.
        int other = 1 - shown;
        Sea.Fleet fleet = sea.fleets[shown];
        if (sea.fleets[other] == null || fleet == null) return;
        float little = 34;
        water(c, left, top, little);
        for (int i = 0; i < Sea.LONG.length; i++) {
            boolean sunk = sea.sunk(other, i);
            if (other == view.me || sunk) ship(c, left, top, little, sea.fleets[other].at[i], sea.fleets[other].down[i], Sea.LONG[i], sunk ? 2 : 0);
        }
        shots(c, left, top, little, sea.shot[other]);
        // Which ships are left in the large one.
        float from = left + little + 5, one = Math.min(4.2F, (left + wide - from) / 5.4F);
        c.text(c.fit(Canvas.say(shown == view.me ? "game.sea.mine" : "game.sea.theirs"), 0.36F, left + wide - from), from, top + 0.5F, 0.36F, Canvas.SOFT);
        for (int i = 0; i < Sea.LONG.length; i++) {
            boolean sunk = known[fleet.at[i]] == Sea.SUNK;
            hull(c, from, top + 5 + i * 5.9F, one, Sea.LONG[i], false, sunk ? 3 : 1);
            if (sunk) c.line(from, top + 5 + i * 5.9F + one / 2, from + Sea.LONG[i] * one, top + 5 + i * 5.9F + one / 2, 0.5F, Canvas.RED);
        }
    }

    private void place(Canvas c, float seconds) {
        float one = size / Sea.SIZE;
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < Sea.LONG.length; i++) {
            if (i == carried != (pass == 1)) continue;
            turned[i] = Phone.toward(turned[i], placing.down[i] ? 1 : 0, seconds * 18);
            float atX = x + placing.at[i] % Sea.SIZE * one, atY = y + placing.at[i] / Sea.SIZE * one;
            if (i == carried && moved) {
                atX += finger.x - start.x;
                atY += finger.y - start.y;
                c.glow(atX + (placing.down[i] ? one / 2 : one * Sea.LONG[i] / 2F), atY + (placing.down[i] ? one * Sea.LONG[i] / 2F : one / 2), one * 2.4F, 0x60FFFFFF);
            }
            hull(c, atX, atY, one, Sea.LONG[i], placing.down[i], 0);
        }
    }

    /** One that falls, and what comes of it. */
    private void shot(Canvas c) {
        float one = size / Sea.SIZE, atX = x + (cell % Sea.SIZE + 0.5F) * one, atY = y + (cell / Sea.SIZE + 0.5F) * one, since = Util.getMeasuringTimeMs() - shotAt;
        if (since < FALLS) {
            float part = ease(since / FALLS), far = one * (2.6F - 2 * part);
            int color = Canvas.mix(0x00FFFFFF, 0xFFFFFFFF, Math.min(1, part * 2));
            c.band(atX - far, atY - far, 2 * far, 2 * far, far, 0.4F, color);
            c.disc(atX, atY, one * (0.5F - 0.3F * part), color);
            return;
        }
        float part = (since - FALLS) / SHOWN;
        if (part >= 1) return;
        boolean hit = known[cell] != Sea.MISS;
        int fade = Math.round(255 * (1 - part)) << 24;
        if (hit) c.glow(atX, atY, one * (1.2F + 2.2F * part), fade | 0xFF8A1E);
        for (int i = 0; i < 2; i++) {
            float far = one * (0.5F + (1.3F + i * 0.7F) * ease(part));
            c.band(atX - far, atY - far, 2 * far, 2 * far, far, 0.35F, fade | (hit ? 0xFFC060 : 0xFFFFFF));
        }
    }

    // ---------------------------------------------------------------- also for the small picture

    static void water(Canvas c, float x, float y, float size) {
        boolean dark = Canvas.isDark();
        float one = size / Sea.SIZE, round = Math.min(4, one * 0.55F);
        c.fade(x, y, size, size, round, dark ? 0xFF1F6FA8 : 0xFF49A9E6, dark ? 0xFF123F73 : 0xFF2374C6);
        for (int i = 1; i < Sea.SIZE; i++) {
            c.rect(x + i * one - 0.1F, y, 0.2F, size, 0x30FFFFFF);
            c.rect(x, y + i * one - 0.1F, size, 0.2F, 0x30FFFFFF);
        }
    }

    private static void ship(Canvas c, float x, float y, float size, int at, boolean down, int length, int look) {
        float one = size / Sea.SIZE;
        hull(c, x + at % Sea.SIZE * one, y + at / Sea.SIZE * one, one, length, down, look);
    }

    /** A ship from above, with its bow on the right or at the bottom. @param look 0 for an own one, 1 for the other one's, 2 for one that's sunk, 3 for one that's gone from a list */
    static void hull(Canvas c, float x, float y, float one, int length, boolean down, int look) {
        float from = one * 0.1F, to = length * one - one * 0.08F, half = one * 0.35F, bow = Math.min(one * 1.15F, (to - from) * 0.45F);
        int steps = 6;
        float[] outline = new float[4 * (steps + 1) + 8];
        int count = 0;
        // Along the one side to the tip, and back on the other one.
        for (int side = -1; side <= 1; side += 2) for (int i = 0; i <= steps; i++) {
            float part = side < 0 ? i / (float) steps : 1 - i / (float) steps;
            count = corner(outline, count, to - bow + bow * part, side * half * (float) Math.sqrt(Math.max(0, 1 - part * part * part)));
        }
        count = corner(outline, count, from + half * 0.35F, half);
        count = corner(outline, count, from, half * 0.55F);
        count = corner(outline, count, from, -half * 0.55F);
        corner(outline, count, from + half * 0.35F, -half);
        int color = switch (look) {
            case 0 -> 0xFFEDF1F6;
            case 1 -> Canvas.isDark() ? 0xFFAEB6C4 : 0xFF9AA4B5;
            case 2 -> 0xFF4A4F5C;
            default -> Canvas.isDark() ? 0xFF3C3F48 : 0xFFD3D7DF;
        };
        if (look != 3) shape(c, 0x38001C40, place(outline, x + one * 0.05F, y + one * 0.1F, one, down));
        shape(c, color, place(outline, x, y, one, down));
        if (look == 3) return;
        // A deck, a bridge and a few towers.
        int deck = look == 2 ? 0xFF383C47 : Canvas.mix(color, 0xFF39455C, 0.22F), dot = look == 2 ? 0xFF2B2E37 : Canvas.mix(color, 0xFF39455C, 0.55F);
        float middle = one / 2, deckFrom = from + one * 0.22F, deckTo = to - bow * 0.55F, thin = half * 0.5F;
        if (down) c.box(x + middle - thin, y + deckFrom, 2 * thin, deckTo - deckFrom, thin, deck);
        else c.box(x + deckFrom, y + middle - thin, deckTo - deckFrom, 2 * thin, thin, deck);
        for (int i = 0; i < length - 1; i++) {
            float along = one * (i + 0.72F), radius = one * (i == (length - 1) / 2 ? 0.15F : 0.1F);
            c.disc(x + (down ? middle : along), y + (down ? along : middle), radius, dot);
        }
    }

    private static int corner(float[] to, int count, float along, float across) {
        to[count] = along;
        to[count + 1] = across;
        return count + 2;
    }

    private static float[] place(float[] outline, float x, float y, float one, boolean down) {
        float[] at = new float[outline.length];
        for (int i = 0; i < at.length; i += 2) {
            at[i] = x + (down ? one / 2 + outline[i + 1] : outline[i]);
            at[i + 1] = y + (down ? outline[i] : one / 2 + outline[i + 1]);
        }
        return at;
    }

    static void shots(Canvas c, float x, float y, float size, int[] known) {
        float one = size / Sea.SIZE;
        for (int i = 0; i < Sea.CELLS; i++) {
            if (known[i] == Sea.NOTHING) continue;
            float atX = x + (i % Sea.SIZE + 0.5F) * one, atY = y + (i / Sea.SIZE + 0.5F) * one;
            if (known[i] == Sea.MISS) {
                c.disc(atX, atY, one * 0.17F, 0xD8FFFFFF);
                continue;
            }
            c.disc(atX, atY, one * 0.3F, 0xFFFF4B33);
            c.disc(atX, atY, one * 0.15F, 0xFFFFC14A);
        }
    }

    static void small(Canvas c, Sea game, int me, float x, float y, float size) {
        water(c, x, y, size);
        int shown = game.fleets[1 - me] == null || game.turn == 1 ? me : 1 - me;
        Sea.Fleet fleet = game.fleets[shown];
        if (fleet == null) return;
        for (int i = 0; i < Sea.LONG.length; i++) {
            boolean sunk = game.sunk(shown, i);
            if (shown == me || sunk || game.over != 0) ship(c, x, y, size, fleet.at[i], fleet.down[i], Sea.LONG[i], sunk ? 2 : shown == me ? 0 : 1);
        }
        shots(c, x, y, size, game.shot[shown]);
    }
}
