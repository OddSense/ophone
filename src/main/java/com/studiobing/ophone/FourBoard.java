package com.studiobing.ophone;

import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

/**
 * The rack of {@link Four}, seen from the front. Discs are behind it and fall through it, so they can be seen in its holes on the way down. The next one waits
 * above the column it would go into, and can be taken out again until it's sent.
 */
final class FourBoard extends Board {
    static final String RACK = "four_rack", DISCS = "four_discs";
    /** How long a disc takes to get above its column, how long it waits there when it's the other player's, and what comes after it, in milliseconds. */
    private static final int SLIDE = 110, WAIT = 350, CARRY = 420, AFTER = 450, RISE = 280, SHAKE = 320;
    /** In places a second for each second, and how much of its speed a disc keeps when it lands on something. */
    private static final float FALLS = 62, BOUNCE = 0.27F;
    /** Everything in places of the rack: how large a disc is, where one waits, and how much room all of it takes. The picture of the rack is 8 by 8. */
    private static final float DISC = 0.46F, ABOVE = -0.28F, TOP = 0.76F, LOW = 7.34F, WIDE = 7.9F, PICTURE = 8;
    private static final float BUTTONS = 14;

    /** A disc on its way down, or up again if it's taken back. */
    private record Fall(int at, float from, long since, int slide, boolean up) {
        int column() {
            return at % Four.COLUMNS;
        }
    }

    private @Nullable Fall fall;
    /** How often it has hit something, which makes a sound every time. */
    private int hits;
    private boolean replaying;
    /** Where the next disc is, in columns, and where it's going. */
    private float hand = 3;
    private int column = 3;
    private boolean held;
    private final Vector2f finger = new Vector2f();
    /** When somebody wanted to put one into a full column. */
    private long full = -SHAKE, landed;
    /** Where the picture of the rack begins, and how large a place is. */
    private float x, y, one = 1;

    FourBoard(MatchView view) {
        super(view);
        Art.ahead(RACK);
        Art.ahead(DISCS);
    }

    private Four game() {
        return (Four) view.game;
    }

    /** The last turn while that's played again, also if the player has already begun theirs. */
    private Four shown() {
        return replaying ? (Four) view.last : game();
    }

    @Override
    void show() {
        fall = null;
        replaying = held = false;
        landed = Util.getMeasuringTimeMs() - AFTER;
    }

    @Override
    boolean replay(Game last) {
        Four four = (Four) last;
        if (four.gave || four.moves.isEmpty()) return false;
        show();
        replaying = true;
        fall(new Fall(four.last(), 3, Util.getMeasuringTimeMs() + WAIT, CARRY, false));
        return true;
    }

    @Override
    boolean replays() {
        return replaying;
    }

    @Override
    void skip() {
        show();
    }

    private void fall(Fall one) {
        fall = one;
        hits = 0;
    }

    private void time() {
        if (fall == null) return;
        long now = Util.getMeasuringTimeMs();
        float since = (now - fall.since - fall.slide) / 1000F;
        if (fall.up) {
            if (now - fall.since < RISE) return;
            hand = column = fall.column();
            fall = null;
            return;
        }
        float first = first(far(fall.at));
        if (hits == 0 && since >= first) {
            hits = 1;
            Notices.sound(SoundEvents.BLOCK_WOOD_PLACE, 1.55F, 0.4F);
        }
        if (hits == 1 && since >= first * (1 + 2 * BOUNCE)) {
            hits = 2;
            landed = now;
            Notices.sound(SoundEvents.BLOCK_WOOD_PLACE, 1.75F, 0.14F);
        }
        if (hits < 2) return;
        if (!replaying) fall = null;
        else if (now - landed >= AFTER) {
            // The end of the game waits for that, so it's there for a moment before.
            fall = null;
            replaying = false;
        }
    }

    // ---------------------------------------------------------------- how discs fall

    /** How many places it's from where a disc waits down to where it ends up. */
    private static float far(int at) {
        return Four.ROWS - at / Four.COLUMNS - ABOVE;
    }

    /** How long that takes until it touches something, in seconds. */
    private static float first(float far) {
        return (float) Math.sqrt(2 * far / FALLS);
    }

    /** How far down a disc is after a while. It jumps up once, a little. */
    private static float down(float far, float since) {
        float first = first(far);
        if (since <= 0) return 0;
        if (since < first) return FALLS * since * since / 2;
        float after = since - first, speed = FALLS * first * BOUNCE;
        return Math.min(far, far - speed * after + FALLS * after * after / 2);
    }

    // ---------------------------------------------------------------- the finger

    private int column(float at) {
        return Within.of(Math.round((at - x) / one - 1), 0, Four.COLUMNS - 1);
    }

    /** All of the rack, and the room above it. */
    private boolean on(Vector2f at) {
        return at.x >= x && at.x < x + PICTURE * one && at.y >= y - TOP * one && at.y < y + LOW * one;
    }

    private boolean free() {
        return view.turn() && fall == null;
    }

    @Override
    boolean touches(Vector2f at) {
        return free() && on(at);
    }

    @Override
    void down(Vector2f at) {
        if (!touches(at)) return;
        held = true;
        drag(at);
    }

    @Override
    void drag(Vector2f at) {
        finger.set(at);
        if (held) column = column(at.x);
    }

    @Override
    void up(Vector2f at) {
        if (!held) return;
        held = false;
        // Whoever lets go somewhere else has changed their mind.
        if (!free() || !on(at)) return;
        column = column(at.x);
        if (!game().can(column)) {
            full = Util.getMeasuringTimeMs();
            Notices.sound(SoundEvents.BLOCK_WOOL_PLACE, 1.2F, 0.3F);
            return;
        }
        game().play(column);
        fall(new Fall(game().last(), hand, Util.getMeasuringTimeMs(), SLIDE, false));
    }

    private void undo() {
        if (view.game == view.last || !view.game.done) return;
        int at = game().last();
        view.game = view.last == null ? new Four() : view.last.next();
        show();
        fall(new Fall(at, at % Four.COLUMNS, Util.getMeasuringTimeMs(), 0, true));
    }

    // ---------------------------------------------------------------- drawing

    @Override
    String why() {
        return Canvas.say(view.last.over == 2 ? "game.four.full" : "game.four.row");
    }

    @Override
    float badge(Canvas c, int player, float right, float middle) {
        disc(c, player + 1, right - 2.4F, middle, 2.4F, 0xFF);
        return 5.2F;
    }

    @Override
    void draw(Canvas c, float seconds, Area room, @Nullable Area side) {
        time();
        float below = side == null && !view.over() ? BUTTONS : 0;
        one = Math.min(room.wide() / WIDE, (room.high() - below) / (TOP + LOW));
        x = room.x() + (room.wide() - PICTURE * one) / 2;
        y = room.y() + TOP * one + Math.max(0, room.high() - below - (TOP + LOW) * one) * 0.3F;
        Four game = shown();
        boolean free = free();
        if (free && !held && c.mouse != null && on(c.mouse)) column = column(c.mouse.x);
        hand += (column - hand) * Math.min(1, seconds * 22);
        // Where it would land.
        if (free && game.can(column)) place(c, game.player() + 1, game.high(column) * Four.COLUMNS + column, Canvas.isDark() ? 0x60 : 0x48);
        for (int i = 0; i < Four.CELLS; i++) if (game.board[i] != 0 && (fall == null || fall.at != i)) place(c, game.board[i], i, 0xFF);
        if (fall != null) falling(c, game);
        else if (free) {
            float shake = Util.getMeasuringTimeMs() - full, off = shake < SHAKE ? (float) Math.sin(shake / SHAKE * Math.PI * 5) * 0.09F * (1 - shake / SHAKE) : 0;
            disc(c, game.player() + 1, x + (1 + hand + off) * one, y + ABOVE * one, DISC * one, game.can(column) ? 0xFF : 0x70);
        }
        c.art(RACK, x, y, PICTURE * one, PICTURE * one, 0, Canvas.WHITE);
        if (fall == null && game.row != null) won(c, game.row);
        if (view.game != view.last && view.game.done && !replaying && !view.over()) {
            float wide = 34, high = 11, all = wide + high + 2, left = side == null ? Canvas.MIDDLE - all / 2 : side.x() + (side.wide() - all) / 2, top = side == null ? y + LOW * one + 3 : side.y() + 4;
            c.glassMark(Canvas.Mark.UNDO, left + high / 2, top + high / 2, high, this::undo);
            MatchView.pressed(c, Canvas.say("game.send"), left + high + 2, top, wide, high, Canvas.BLUE, view::send);
        }
    }

    private void falling(Canvas c, Four game) {
        long now = Util.getMeasuringTimeMs();
        float far = far(fall.at), since = now - fall.since;
        int whose = fall.up ? game.player() + 1 : game.board[fall.at];
        if (fall.up) {
            float part = ease(since / RISE);
            disc(c, whose, x + (1 + fall.column()) * one, y + (ABOVE + far * (1 - part)) * one, DISC * one, 0xFF);
            return;
        }
        // The one of the other player comes in first.
        int alpha = replaying ? Within.of(Math.round(255 * (since + WAIT) / 160), 0, 255) : 255;
        float aside = fall.from + (fall.column() - fall.from) * ease(since / fall.slide);
        disc(c, whose, x + (1 + aside) * one, y + (ABOVE + down(far, (since - fall.slide) / 1000)) * one, DISC * one, alpha);
    }

    /** A ring around each of them, which gets a little brighter again and again. They come out of their holes for that, into the light. */
    private void won(Canvas c, int[] row) {
        float since = Util.getMeasuringTimeMs() - landed, shown = ease(since / 260), pulse = (float) (0.5 - 0.5 * Math.cos(since / 420));
        for (int at : row) c.glow(x + (1 + at % Four.COLUMNS) * one, y + (Four.ROWS - at / Four.COLUMNS) * one, one * 1.05F, Math.round(255 * shown * (0.35F + 0.5F * pulse)) << 24 | 0xFFFFFF);
        for (int at : row) {
            place(c, game().board[at], at, Math.round(255 * shown));
            ring(c, x, y, one, at, shown * (0.82F + 0.18F * pulse));
        }
    }

    private static void ring(Canvas c, float x, float y, float one, int at, float strong) {
        float middleX = x + (1 + at % Four.COLUMNS) * one, middleY = y + (Four.ROWS - at / Four.COLUMNS) * one, far = 0.455F * one;
        c.band(middleX - far, middleY - far, 2 * far, 2 * far, far, 0.085F * one, Math.round(255 * strong) << 24 | 0xFFFFFF);
    }

    private void place(Canvas c, int whose, int at, int alpha) {
        disc(c, whose, x + (1 + at % Four.COLUMNS) * one, y + (Four.ROWS - at / Four.COLUMNS) * one, DISC * one, alpha);
    }

    // ---------------------------------------------------------------- also for the small picture

    /** @param whose 1 for the one who began, and 2 for the other one */
    static void disc(Canvas c, int whose, float middleX, float middleY, float radius, int alpha) {
        // There's a little room around it in its picture.
        float size = radius / 0.46F, from = (whose - 1) / 2F;
        c.tile(Art.view(DISCS), Art.smooth(), alpha << 24 | 0xFFFFFF, middleX - size / 2, middleY - size / 2, size, size, 0, middleX - size / 2, middleY - size / 2, middleX + size / 2, middleY + size / 2, from, 0, from + 0.5F, 1);
    }

    static void small(Canvas c, Four game, float x, float y, float wide, float high) {
        float one = Math.min(wide / WIDE, high / (LOW - 0.2F)), left = x + (wide - PICTURE * one) / 2, top = y + (high - (LOW + 0.2F) * one) / 2;
        for (int i = 0; i < Four.CELLS; i++) if (game.board[i] != 0) disc(c, game.board[i], left + (1 + i % Four.COLUMNS) * one, top + (Four.ROWS - i / Four.COLUMNS) * one, DISC * one, 0xFF);
        c.art(RACK, left, top, PICTURE * one, PICTURE * one, 0, Canvas.WHITE);
        int last = game.last();
        if (game.row != null) for (int at : game.row) ring(c, left, top, one, at, 1);
        else if (last >= 0) ring(c, left, top, one, last, 0.75F);
    }
}
