package com.studiobing.ophone;

import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Util;
import org.joml.Vector2f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The table of {@link Pool}, standing on narrow phones and lying where there's room. A finger on the table turns the cue around the ball, the further away
 * the finer, and pulling the one next to the table back and letting go is the shot. What's seen afterwards is the simulation itself, as fast as it is.
 */
final class PoolBoard extends Board {
    private static final int AIMS = 950, PULLS = 450, STRIKES = 90, RESTS = 550, FALLS = 260;
    /** How wide the wood around the cloth is. */
    private static final float EDGE = 4.6F, COLUMN = 9.5F;
    private static final int[] COLORS = {0xFFF7F5EE, 0xFFF6C12B, 0xFF2C62D6, 0xFFE2382F, 0xFF7A3CB4, 0xFFF0782A, 0xFF1F9A52, 0xFF9B2B3C, 0xFF25262C};

    /** Where the table is on the glass, and how large an inch of it. */
    private record Lay(float x, float y, float size, boolean lies) {
        static Lay in(Area room, boolean lies) {
            float wide = (float) (lies ? Table.LONG : Table.WIDE) + 2 * EDGE, high = (float) (lies ? Table.WIDE : Table.LONG) + 2 * EDGE, size = Math.min(room.wide() / wide, room.high() / high);
            return new Lay(room.x() + (room.wide() - wide * size) / 2, room.y() + (room.high() - high * size) / 2, size, lies);
        }

        float atX(double atX, double atY) {
            return x + (EDGE + (float) (lies ? Table.LONG - atY : atX)) * size;
        }

        float atY(double atX, double atY) {
            return y + (EDGE + (float) (lies ? atX : atY)) * size;
        }

        /** The other way around. */
        Vector2f on(Vector2f at) {
            float right = (at.x - x) / size - EDGE, down = (at.y - y) / size - EDGE;
            return lies ? new Vector2f(down, (float) Table.LONG - right) : new Vector2f(right, down);
        }

        float wide() {
            return ((float) (lies ? Table.LONG : Table.WIDE) + 2 * EDGE) * size;
        }

        float high() {
            return ((float) (lies ? Table.WIDE : Table.LONG) + 2 * EDGE) * size;
        }
    }

    private record Fall(int ball, int pocket, double x, double y, long since) {
    }

    private enum Grip { NOTHING, AIM, PULL, BALL, SPIN }

    /** Where the balls are now, and the same while they roll. */
    private Table shown = new Table();
    private @Nullable Table rolling;
    private double behind;
    private final List<Fall> falls = new ArrayList<>();
    /** Which way the spot or the stripe of every ball looks, so they really roll. */
    private final float[][] axes = new float[Table.BALLS][];

    private double angle = Math.PI * 3 / 2;
    private float pulled;
    private int right, high;
    private Grip grip = Grip.NOTHING;
    private final Vector2f last = new Vector2f();
    private boolean moved;
    private final Pull spin = new Pull();
    private boolean spins;

    /** The shot that's shown, and since when: the cue goes back, then forward, and then the balls roll until they rest. */
    private Pool.@Nullable Shot shot;
    private long shotAt, restsSince, drawn;
    private boolean struck;
    /** What whoever made it had to pocket before it. */
    private int had;
    /** The turn that's played again, as it was before the shot that's next. */
    private @Nullable Pool again;
    private int next;

    private Lay lay = new Lay(0, 0, 1, false);
    private Area slider = new Area(0, 0, 0, 0), ball = new Area(0, 0, 0, 0);

    PoolBoard(MatchView view) {
        super(view);
        for (int i = 0; i < axes.length; i++) axes[i] = axis(i);
    }

    private static float[] axis(int ball) {
        double turn = ball * 2.4, up = ball > Table.BLACK ? 0.16 : 0.86, flat = Math.sqrt(1 - up * up);
        return new float[]{(float) (Math.cos(turn) * flat), (float) (Math.sin(turn) * flat), (float) up};
    }

    private Pool game() {
        return (Pool) view.game;
    }

    @Override
    void show() {
        again = null;
        rolling = null;
        shot = null;
        falls.clear();
        restsSince = 0;
        ready();
    }

    /** The table as it is, with the cue ball where it can be and the cue at something that should be hit. */
    private void ready() {
        shown = game().table.copy();
        pulled = 0;
        right = high = 0;
        spins = false;
        if (view.game == view.last || game().done) {
            // It was closed before the turn went out.
            if (view.game != view.last) view.finish(900);
            return;
        }
        if (game().hand != Pool.LIES) {
            double x = Table.WIDE / 2, y = Pool.HEAD + 2;
            for (int i = 0; i < 400 && !game().places(x, y); i++) {
                x = Table.round(Table.WIDE / 2 + (i % 20 - 10) * 2);
                y = Table.round(Table.LONG * 3 / 4 - i / 20 * 3);
            }
            shown.x[Table.CUE] = x;
            shown.y[Table.CUE] = y;
            shown.down[Table.CUE] = false;
        }
        aim();
    }

    private void aim() {
        int goal = game().goal(view.me), best = -1;
        double least = Double.MAX_VALUE;
        for (int i = 1; i < Table.BALLS; i++) {
            if (shown.down[i] || !(goal == Pool.SOLIDS ? Pool.solid(i) : goal == Pool.STRIPES ? Pool.stripe(i) : goal == Pool.BLACK ? i == Table.BLACK : i != Table.BLACK)) continue;
            double far = Math.hypot(shown.x[i] - shown.x[0], shown.y[i] - shown.y[0]);
            if (far < least) {
                least = far;
                best = i;
            }
        }
        if (best > 0) angle = Math.atan2(shown.y[best] - shown.y[0], shown.x[best] - shown.x[0]);
    }

    // ---------------------------------------------------------------- shots

    private void shoot() {
        int turn = (int) Math.floorMod(Math.round(angle / (2 * Math.PI) * Pool.AROUND), (long) Pool.AROUND);
        boolean placed = game().hand != Pool.LIES;
        Pool.Shot made = new Pool.Shot(turn, Within.of(Math.round(Math.pow(pulled, 1.4) * Pool.HARDEST), 15, Pool.HARDEST), right, high, placed, placed ? shown.x[0] : 0, placed ? shown.y[0] : 0);
        Table begun = game().begin(made);
        had = game().goal(view.me);
        if (!game().play(made)) return;
        // From here on it counts, also if the phone is closed.
        view.keep();
        start(begun, made, Util.getMeasuringTimeMs() - AIMS - PULLS);
    }

    private void start(Table begun, Pool.Shot made, long since) {
        shot = made;
        shotAt = since;
        struck = false;
        rolling = begun;
        behind = 0;
        shown = begun.copy();
        angle = made.angle() * 2 * Math.PI / Pool.AROUND;
    }

    @Override
    boolean replay(Game last) {
        Pool pool = (Pool) last;
        if (pool.shots.isEmpty()) return false;
        again = pool.until(0);
        next = 0;
        falls.clear();
        again();
        return true;
    }

    private void again() {
        Pool.Shot made = ((Pool) view.last).shots.get(next++);
        Table begun = again.begin(made);
        had = again.goal(again.player());
        again.play(made);
        pulled = 0;
        start(begun, made, Util.getMeasuringTimeMs());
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
        double seconds = Within.of((now - drawn) / 1000.0, 0, 0.1);
        drawn = now;
        if (shot != null && !struck) {
            long since = now - shotAt;
            float hard = (float) shot.power() / Pool.HARDEST;
            if (since < AIMS) pulled = 0;
            else if (since < AIMS + PULLS) pulled = ease((since - AIMS) / (float) PULLS) * (float) Math.pow(hard, 1 / 1.4);
            else if (since < AIMS + PULLS + STRIKES) pulled = Math.max(0, pulled - (float) seconds * 1000 / STRIKES);
            else {
                struck = true;
                pulled = 0;
                Notices.sound(SoundEvents.BLOCK_WOOD_PLACE, 1.5F, 0.15F + 0.35F * hard);
            }
        }
        if (rolling != null && struck) {
            behind += seconds * Table.STEPS;
            double knock = 0;
            int fallen = rolling.fallen.size();
            while (behind >= 1 && rolling.moves()) {
                behind--;
                rolling.step();
                knock = Math.max(knock, rolling.knock);
                for (; fallen < rolling.fallen.size(); fallen++) {
                    int ball = rolling.fallen.get(fallen);
                    falls.add(new Fall(ball, rolling.pocket[ball], rolling.x[ball], rolling.y[ball], now));
                    Notices.sound(SoundEvents.BLOCK_WOOD_PLACE, 0.6F, 0.45F);
                }
            }
            if (knock > 4) Notices.sound(SoundEvents.BLOCK_WOOD_PLACE, 1.9F, (float) Math.min(0.5, 0.05 + knock / 300));
            follow(rolling);
            if (!rolling.moves()) {
                rolling = null;
                restsSince = now;
                Pool game = again != null ? again : game();
                shown = game.table.copy();
                told(game);
            }
        }
        if (shot != null && rolling == null && now - restsSince > RESTS) {
            if (again != null) {
                // Long enough to read what happened.
                if (now - restsSince < (again.foul != null ? 1500 : 700)) return;
                if (next < ((Pool) view.last).shots.size()) again();
                else show();
                return;
            }
            shot = null;
            if (game().done) view.finish(game().foul != null ? 900 : 500);
            else ready();
        }
    }

    /** What a shot has changed for whoever made it. */
    private void told(Pool game) {
        if (game.foul != null) view.say(Canvas.say("game.pool." + game.foul.name().toLowerCase(java.util.Locale.ROOT)));
        else if (game.over == 0 && game.player() == view.me && again == null && had == Pool.OPEN && game.kind(view.me) != Pool.OPEN) view.say(Canvas.say(game.kind(view.me) == Pool.SOLIDS ? "game.pool.solids" : "game.pool.stripes"));
    }

    /** Takes over where everything is now, and turns what has rolled. */
    private void follow(Table now) {
        for (int i = 0; i < Table.BALLS; i++) {
            if (now.down[i]) {
                shown.down[i] = true;
                continue;
            }
            float byX = (float) (now.x[i] - shown.x[i]), byY = (float) (now.y[i] - shown.y[i]), far = (float) Math.sqrt(byX * byX + byY * byY);
            shown.x[i] = now.x[i];
            shown.y[i] = now.y[i];
            if (far < 1e-5F) continue;
            byX /= far;
            byY /= far;
            float[] axis = axes[i];
            float turn = far / (float) Table.BALL, cos = (float) Math.cos(turn), sin = (float) Math.sin(turn), along = axis[0] * byX + axis[1] * byY, rolled = along * cos + axis[2] * sin;
            axis[2] = axis[2] * cos - along * sin;
            axis[0] += (rolled - along) * byX;
            axis[1] += (rolled - along) * byY;
        }
    }

    // ---------------------------------------------------------------- the finger

    private boolean free() {
        return view.turn() && shot == null;
    }

    private boolean onBall(Vector2f at) {
        if (game().hand == Pool.LIES) return false;
        Vector2f on = lay.on(at);
        return Math.hypot(on.x - shown.x[0], on.y - shown.y[0]) < Table.BALL * 3;
    }

    private Area table() {
        return new Area(lay.x, lay.y, lay.wide(), lay.high());
    }

    @Override
    boolean touches(Vector2f at) {
        return free() && (spins || table().has(at) || slider.has(at) || ball.has(at));
    }

    @Override
    void down(Vector2f at) {
        last.set(at);
        moved = false;
        if (spins) {
            grip = Grip.SPIN;
            if (at.distance(middleX(), middleY()) > large() + 2) spins = false;
            else turnSpin(at);
        } else if (ball.has(at)) {
            grip = Grip.NOTHING;
            spins = true;
        } else if (slider.has(at)) grip = Grip.PULL;
        else grip = onBall(at) ? Grip.BALL : Grip.AIM;
    }

    @Override
    void drag(Vector2f at) {
        switch (grip) {
            case SPIN -> {
                if (spins) turnSpin(at);
            }
            case PULL -> pulled = Within.of((at.y - last.y) / (slider.high() * 0.72F), 0, 1);
            case BALL -> {
                Vector2f on = lay.on(at);
                double x = Table.round(Within.of(on.x, Table.BALL, Table.WIDE - Table.BALL)), y = Table.round(Within.of(on.y, game().hand == Pool.BREAK ? Pool.HEAD : Table.BALL, Table.LONG - Table.BALL));
                if (!game().places(x, y)) return;
                shown.x[0] = x;
                shown.y[0] = y;
            }
            case AIM -> {
                if (!moved && at.distance(last) < 1) return;
                moved = true;
                angle += turn(lay.on(at)) - turn(lay.on(last));
                last.set(at);
            }
            default -> {
            }
        }
    }

    private double turn(Vector2f on) {
        return Math.atan2(on.y - shown.y[0], on.x - shown.x[0]);
    }

    @Override
    void up(Vector2f at) {
        Grip was = grip;
        grip = Grip.NOTHING;
        // A click is where it should go.
        if (was == Grip.AIM && !moved && !onBall(at)) angle = turn(lay.on(at));
        if (was == Grip.BALL) aim();
        if (was != Grip.PULL) return;
        if (pulled > 0.06F && view.turn()) shoot();
        else pulled = 0;
    }

    @Override
    void wheel(Vector2f at, double down) {
        if (free() && !spins) angle += down * 0.0035;
    }

    private float middleX() {
        return lay.x + lay.wide() / 2;
    }

    private float middleY() {
        return lay.y + lay.high() / 2;
    }

    /** How large the ball is for choosing where to hit it. */
    private float large() {
        return Math.min(19, Math.min(lay.wide(), lay.high()) * 0.36F);
    }

    private void turnSpin(Vector2f at) {
        float most = large() * 0.62F, x = (at.x - middleX()) / most, y = (at.y - middleY()) / most, far = Math.max(1, (float) Math.sqrt(x * x + y * y));
        right = Math.round(x / far * Pool.SPIN);
        high = Math.round(-y / far * Pool.SPIN);
        // Almost the middle is the middle.
        if (Math.abs(right) < 3) right = 0;
        if (Math.abs(high) < 3) high = 0;
    }

    @Override
    boolean back() {
        if (!spins) return false;
        spins = false;
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    @Nullable String status() {
        return view.turn() && shot == null && game().hand == Pool.ANYWHERE ? Canvas.say("game.pool.hand") : null;
    }

    @Override
    String why() {
        Pool pool = (Pool) view.last;
        return Canvas.say(pool.over == 1 ? "game.pool.in" : pool.foul == Pool.Foul.POCKETED ? "game.pool.both" : "game.pool.early");
    }

    @Override
    float badge(Canvas c, int player, float right, float middle) {
        // Not before it can be seen.
        int kind = (again != null ? again : game()).kind(player);
        if (kind == Pool.OPEN || rolling != null && had == Pool.OPEN) return 0;
        int left = 0;
        for (int i = 1; i < Table.BALLS; i++) if (!shown.down[i] && (kind == Pool.SOLIDS ? Pool.solid(i) : Pool.stripe(i))) left++;
        float radius = 2.1F;
        int one = left == 0 ? Table.BLACK : kind == Pool.SOLIDS ? 3 : 11;
        if (one == Table.BLACK) c.disc(right - radius, middle, radius + 0.35F, 0xFF8A8D99);
        ball(c, right - radius, middle, radius, one, new float[]{0.25F, one > Table.BLACK ? 0.95F : -0.3F, one > Table.BLACK ? 0.16F : 0.9F}, 14);
        String text = "" + Math.max(1, left);
        float size = 0.42F, wide = c.boldWidth(text) * size;
        c.bold(text, right - 2 * radius - 1 - wide, middle - 3.5F * size, size, Canvas.INK);
        return 2 * radius + 2 + wide;
    }

    @Override
    void draw(Canvas c, float seconds, Area room, @Nullable Area side) {
        time();
        boolean lies = room.wide() > room.high(), over = view.over() && again == null;
        float column = side != null || over ? 0 : COLUMN + 1.5F;
        lay = Lay.in(new Area(room.x(), room.y(), room.wide() - column, room.high()), lies);
        if (side == null) {
            // Both together in the middle.
            float all = lay.wide() + column, left = room.x() + (room.wide() - all) / 2;
            lay = new Lay(left, lay.y, lay.size, lies);
            ball = new Area(left + lay.wide() + 1.5F, lay.y, COLUMN, COLUMN);
            slider = new Area(ball.x(), lay.y + COLUMN + 2.5F, COLUMN, Math.min(lay.high() - COLUMN - 2.5F, 92));
        } else {
            float middle = side.x() + side.wide() / 2;
            ball = new Area(middle - 16, side.y() + 4, 14, 14);
            slider = new Area(middle + 4, side.y() + 2, 12, Math.max(20, side.high() - 4));
        }
        table(c, lay);
        boolean turn = view.turn() && shot == null, hand = turn && game().hand != Pool.LIES;
        if (hand && game().hand == Pool.BREAK) line(c, 0, Pool.HEAD, Table.WIDE, Pool.HEAD, 0.35F, 0x40FFFFFF);
        balls(c, lay, shown, axes, 18, 1);
        falls(c);
        if (hand) {
            float x = lay.atX(shown.x[0], shown.y[0]), y = lay.atY(shown.x[0], shown.y[0]), pulse = (float) (0.5 + 0.5 * Math.sin(Util.getMeasuringTimeMs() / 260.0)), far = lay.size * (2.3F + 0.5F * pulse);
            c.band(x - far, y - far, 2 * far, 2 * far, far, 0.45F, 0xC0FFFFFF);
        }
        if (turn && grip != Grip.BALL) way(c);
        if (turn && grip != Grip.BALL || shot != null && !struck) cue(c);
        if (!over) {
            controls(c, turn);
            spin(c, seconds);
        }
    }

    private void line(Canvas c, double x1, double y1, double x2, double y2, float wide, int color) {
        c.line(lay.atX(x1, y1), lay.atY(x1, y1), lay.atX(x2, y2), lay.atY(x2, y2), wide, color);
    }

    /** Where the ball would go, and the first one it hits. */
    private void way(Canvas c) {
        double x = shown.x[0], y = shown.y[0], toX = Math.cos(angle), toY = Math.sin(angle), far = Double.MAX_VALUE;
        int hit = -1;
        for (int i = 1; i < Table.BALLS; i++) {
            if (shown.down[i]) continue;
            double atX = shown.x[i] - x, atY = shown.y[i] - y, along = atX * toX + atY * toY, aside = atX * atX + atY * atY - along * along, room = 4 * Table.BALL * Table.BALL - aside;
            if (along <= 0 || room <= 0) continue;
            double at = along - Math.sqrt(room);
            if (at < far) {
                far = at;
                hit = i;
            }
        }
        double edgeX = toX > 0 ? (Table.WIDE - Table.BALL - x) / toX : toX < 0 ? (Table.BALL - x) / toX : Double.MAX_VALUE, edgeY = toY > 0 ? (Table.LONG - Table.BALL - y) / toY : toY < 0 ? (Table.BALL - y) / toY : Double.MAX_VALUE;
        if (Math.min(edgeX, edgeY) < far) {
            far = Math.max(0, Math.min(edgeX, edgeY));
            hit = -1;
        }
        double ghostX = x + toX * far, ghostY = y + toY * far;
        if (far > 2 * Table.BALL) line(c, x + toX * Table.BALL * 1.3, y + toY * Table.BALL * 1.3, ghostX - toX * Table.BALL, ghostY - toY * Table.BALL, 0.4F, 0xB0FFFFFF);
        float radius = (float) Table.BALL * lay.size;
        c.band(lay.atX(ghostX, ghostY) - radius, lay.atY(ghostX, ghostY) - radius, 2 * radius, 2 * radius, radius, 0.35F, 0xD0FFFFFF);
        if (hit < 0) return;
        double outX = (shown.x[hit] - ghostX) / (2 * Table.BALL), outY = (shown.y[hit] - ghostY) / (2 * Table.BALL), straight = outX * toX + outY * toY;
        int goal = game().goal(view.me);
        boolean wrong = game().hand != Pool.BREAK && (goal == Pool.OPEN ? hit == Table.BLACK : goal == Pool.BLACK ? hit != Table.BLACK : goal == Pool.SOLIDS ? !Pool.solid(hit) : !Pool.stripe(hit));
        int color = wrong ? 0xFFFF6A5A : 0xE0FFFFFF;
        // Further for the one that gets more of it, but not over the wood.
        double way = Math.min(Table.BALL + 2 + 11 * straight, Math.min(out(shown.x[hit], outX, Table.WIDE), out(shown.y[hit], outY, Table.LONG)));
        if (way > Table.BALL) line(c, shown.x[hit] + outX * Table.BALL, shown.y[hit] + outY * Table.BALL, shown.x[hit] + outX * way, shown.y[hit] + outY * way, 0.45F, color);
        double restX = toX - outX * straight, restY = toY - outY * straight, rest = Math.sqrt(restX * restX + restY * restY);
        if (rest > 0.08) line(c, ghostX + restX / rest * Table.BALL, ghostY + restY / rest * Table.BALL, ghostX + restX / rest * (Table.BALL + 9 * rest), ghostY + restY / rest * (Table.BALL + 9 * rest), 0.35F, 0x80FFFFFF);
    }

    /** How far it is from there to an edge of the cloth. */
    private static double out(double from, double way, double size) {
        return way > 0 ? (size - from) / way : way < 0 ? -from / way : Double.MAX_VALUE;
    }

    /** Behind the ball, as far as it's pulled back. */
    private void cue(Canvas c) {
        double x = shown.x[0], y = shown.y[0], toX = -Math.cos(angle), toY = -Math.sin(angle), from = Table.BALL + 0.7 + pulled * 11;
        part(c, x, y, toX, toY, from + 0.5, from + 44, 0.62, 1.15, 0x30000000, 0.5F);
        part(c, x, y, toX, toY, from, from + 0.7, 0.42, 0.44, 0xFF3C86C8, 0);
        part(c, x, y, toX, toY, from + 0.7, from + 2, 0.44, 0.47, 0xFFF8F4EA, 0);
        part(c, x, y, toX, toY, from + 2, from + 28, 0.47, 0.84, 0xFFE3BE84, 0);
        part(c, x, y, toX, toY, from + 28, from + 29, 0.84, 0.86, 0xFFF8F4EA, 0);
        part(c, x, y, toX, toY, from + 29, from + 44, 0.86, 1.1, 0xFF3A2A26, 0);
    }

    private void part(Canvas c, double x, double y, double toX, double toY, double from, double to, double thin, double thick, int color, float lower) {
        float[] at = new float[8];
        double[][] corners = {{from, -thin}, {to, -thick}, {to, thick}, {from, thin}};
        for (int i = 0; i < 4; i++) {
            double atX = x + toX * corners[i][0] - toY * corners[i][1], atY = y + toY * corners[i][0] + toX * corners[i][1];
            at[2 * i] = lay.atX(atX, atY) + lower * 0.5F;
            at[2 * i + 1] = lay.atY(atX, atY) + lower;
        }
        shape(c, color, at);
    }

    private void falls(Canvas c) {
        long now = Util.getMeasuringTimeMs();
        falls.removeIf(one -> now - one.since > FALLS);
        for (Fall one : falls) {
            float part = (now - one.since) / (float) FALLS;
            double[] to = Table.POCKETS[one.pocket];
            double x = one.x + (to[0] - one.x) * Math.min(1, part * 1.6), y = one.y + (to[1] - one.y) * Math.min(1, part * 1.6);
            ball(c, lay.atX(x, y), lay.atY(x, y), (float) Table.BALL * lay.size * (1 - 0.35F * part), one.ball, turned(axes[one.ball], lay.lies), 14);
            c.disc(lay.atX(x, y), lay.atY(x, y), (float) Table.BALL * lay.size * (1 - 0.3F * part), Math.round(255 * part) << 24 | 0x101014);
        }
    }

    /** What's next to the table: where the ball is hit, and how hard. */
    private void controls(Canvas c, boolean turn) {
        float fade = turn || shot != null ? 1 : 0.4F;
        float radius = ball.wide() / 2, x = ball.x() + radius, y = ball.y() + radius;
        c.glass(ball.x(), ball.y(), ball.wide(), ball.high(), radius, Canvas.bar(turn && c.mouse != null && ball.has(c.mouse)));
        hitBall(c, x, y, radius - 1.3F, fade);
        float wide = slider.wide(), middle = slider.x() + wide / 2, top = slider.y(), high = slider.high();
        c.glass(slider.x(), top, wide, high, wide / 2, Canvas.bar(turn && c.mouse != null && slider.has(c.mouse) || grip == Grip.PULL));
        float way = high * 0.72F, down = pulled * way;
        if (pulled > 0.01F) c.fade(slider.x() + 1, top + 1, wide - 2, Math.max(wide - 2, down + wide / 2), wide / 2 - 1, 0xFF4CC8FF, hard(pulled / 2), hard(pulled));
        // The cue, pulled down.
        float from = top + 3 + down, to = top + high - 3;
        int alpha = Math.round(255 * fade) << 24;
        if (to - from > 1) {
            shape(c, alpha | 0xE3BE84, middle - 0.7F, from + 1.6F, middle + 0.7F, from + 1.6F, middle + 1.25F, to, middle - 1.25F, to);
            float butt = Math.max(from + 2, top + high * 0.74F + down * 0.25F);
            if (to - butt > 1) shape(c, alpha | 0x3A2A26, middle - 1.1F, butt, middle + 1.1F, butt, middle + 1.25F, to, middle - 1.25F, to);
            c.rect(middle - 0.7F, from + 0.7F, 1.4F, 0.9F, alpha | (Canvas.isDark() ? 0xF8F4EA : 0xC9BFA8));
            c.box(middle - 0.7F, from, 1.4F, 1, 0.4F, alpha | 0x3C86C8);
        }
    }

    /** From blue over yellow to red. */
    private static int hard(float part) {
        return part < 0.5F ? Canvas.mix(0xFF4CC8FF, 0xFFFFD23C, part * 2) : Canvas.mix(0xFFFFD23C, 0xFFFF4B36, part * 2 - 1);
    }

    private void hitBall(Canvas c, float x, float y, float radius, float fade) {
        int alpha = Math.round(255 * fade) << 24;
        c.fade(x - radius, y - radius, 2 * radius, 2 * radius, radius, alpha | 0xFFFFFF, alpha | 0xD9D6CC);
        float dot = Math.max(0.9F, radius * 0.17F);
        c.disc(x + right * radius * 0.62F / Pool.SPIN, y - high * radius * 0.62F / Pool.SPIN, dot, alpha | 0xE2382F);
    }

    /** The large one, for choosing where exactly. */
    private void spin(Canvas c, float seconds) {
        spin.go(spins, seconds * 18);
        if (spin.part < 0.02F) return;
        float part = spin.part, radius = large(), x = middleX(), y = middleY();
        c.box(lay.x, lay.y, lay.wide(), lay.high(), 4 * lay.size, Math.round(0x50 * part) << 24);
        Paint.Shift was = c.paint.shift();
        float size = 0.6F + 0.4F * part;
        c.paint.shift(was.larger(x, y, size));
        c.fade(x - radius, y - radius, 2 * radius, 2 * radius, radius, 0xFFFFFFFF, 0xFFD5D2C8);
        float most = radius * 0.62F;
        c.band(x - most, y - most, 2 * most, 2 * most, most, 0.3F, 0x30000000);
        c.line(x - most, y, x + most, y, 0.3F, 0x22000000);
        c.line(x, y - most, x, y + most, 0.3F, 0x22000000);
        c.disc(x + right * most / Pool.SPIN, y - high * most / Pool.SPIN, radius * 0.12F, 0xFFE2382F);
        c.paint.shift(was);
    }

    // ---------------------------------------------------------------- also for the small picture

    private static void table(Canvas c, Lay lay) {
        float size = lay.size, wide = lay.wide(), high = lay.high();
        c.box(lay.x + 0.2F * size, lay.y + 0.9F * size, wide, high, 5 * size, 0x28000000);
        c.fade(lay.x, lay.y, wide, high, 5 * size, 0xFF8C5A3C, 0xFF6A3F29);
        float inner = 2.1F;
        c.fade(lay.x + inner * size, lay.y + inner * size, wide - 2 * inner * size, high - 2 * inner * size, 2 * size, 0xFF25936B, 0xFF17775A);
        // The cloth, a little lighter than the cushions around it.
        c.fade(lay.x + EDGE * size, lay.y + EDGE * size, wide - 2 * EDGE * size, high - 2 * EDGE * size, 0, 0xFF35B184, 0xFF219269);
        for (double[] at : Table.POCKETS) {
            c.disc(lay.atX(at[0], at[1]), lay.atY(at[0], at[1]), (float) (at[2] - (at[1] == Table.LONG / 2 ? 0.4 : 0)) * size, 0xFF0E1013);
        }
        // Over the pockets, as they're between the ends of the cushions.
        for (int i = 0; i + 2 < Table.CUSHIONS.length; i += 3) {
            double[] one = Table.CUSHIONS[i], two = Table.CUSHIONS[i + 1], three = Table.CUSHIONS[i + 2];
            shape(c, 0xFF1B8262, lay.atX(one[0], one[1]), lay.atY(one[0], one[1]), lay.atX(one[2], one[3]), lay.atY(one[2], one[3]), lay.atX(three[2], three[3]), lay.atY(three[2], three[3]), lay.atX(two[2], two[3]), lay.atY(two[2], two[3]));
        }
        if (size > 0.7F) for (int i = 1; i < 8; i++) for (int side = 0; side < 2; side++) {
            double x = side == 0 ? -3.1 : Table.WIDE + 3.1, y = i * Table.LONG / 8;
            if (i != 4) c.disc(lay.atX(x, y), lay.atY(x, y), 0.34F * size, 0xB0F4E6CC);
            if (i < 4) c.disc(lay.atX(i * Table.WIDE / 4, side == 0 ? -3.1 : Table.LONG + 3.1), lay.atY(i * Table.WIDE / 4, side == 0 ? -3.1 : Table.LONG + 3.1), 0.34F * size, 0xB0F4E6CC);
        }
    }

    private static void balls(Canvas c, Lay lay, Table table, float[] @Nullable [] axes, int corners, float larger) {
        float radius = (float) Table.BALL * lay.size * larger;
        for (int i = 0; i < Table.BALLS; i++) if (!table.down[i]) c.disc(lay.atX(table.x[i], table.y[i]) + radius * 0.18F, lay.atY(table.x[i], table.y[i]) + radius * 0.34F, radius * 1.04F, 0x45052018);
        for (int i = 0; i < Table.BALLS; i++) if (!table.down[i]) ball(c, lay.atX(table.x[i], table.y[i]), lay.atY(table.x[i], table.y[i]), radius, i, turned(axes == null ? axis(i) : axes[i], lay.lies), corners);
    }

    private static float[] turned(float[] axis, boolean lies) {
        return lies ? new float[]{-axis[1], axis[0], axis[2]} : axis;
    }

    /** A ball from above. What's painted on it is where its axis points, on both of its ends. */
    private static void ball(Canvas c, float x, float y, float radius, int ball, float[] axis, int corners) {
        int color = ball <= Table.BLACK ? COLORS[ball] : COLORS[ball - Table.BLACK], white = 0xFFF8F6EF;
        c.fade(x - radius, y - radius, 2 * radius, 2 * radius, radius, Canvas.mix(color, 0xFFFFFFFF, 0.14F), Canvas.mix(color, 0xFF000000, 0.16F));
        if (ball != Table.CUE) for (int end = -1; end <= 1; end += 2) {
            if (ball > Table.BLACK) cap(c, x, y, radius, axis, end, 0.74F, white, corners);
            else cap(c, x, y, radius, axis, end, 0.42F, white, corners);
        }
        c.disc(x - radius * 0.34F, y - radius * 0.38F, radius * 0.2F, 0x90FFFFFF);
    }

    /** The round end of a ball, as much of it as can be seen from above. @param wide the sine of how far it goes around */
    private static void cap(Canvas c, float x, float y, float radius, float[] axis, int end, float wide, int color, int corners) {
        float ax = axis[0] * end, ay = axis[1] * end, az = axis[2] * end;
        if (az < -wide) return;
        float deep = (float) Math.sqrt(1 - wide * wide), flat = (float) Math.sqrt(ax * ax + ay * ay);
        // Two directions across it.
        float ux = flat < 0.001F ? 1 : -ay / flat, uy = flat < 0.001F ? 0 : ax / flat, vx = -az * uy, vy = az * ux, vz = ax * uy - ay * ux;
        float[] at = new float[2 * corners];
        boolean seen = false;
        for (int i = 0; i < corners; i++) {
            double turn = 2 * Math.PI * i / corners;
            float cos = (float) Math.cos(turn) * wide, sin = (float) Math.sin(turn) * wide;
            float px = ax * deep + ux * cos + vx * sin, py = ay * deep + uy * cos + vy * sin, pz = az * deep + vz * sin;
            if (pz < 0) {
                // Behind the edge, which is where it ends from here.
                float far = (float) Math.sqrt(px * px + py * py);
                px /= far;
                py /= far;
            } else seen = true;
            at[2 * i] = x + px * radius * 0.985F;
            at[2 * i + 1] = y + py * radius * 0.985F;
        }
        if (seen) shape(c, color, at);
    }

    static void small(Canvas c, Pool game, Area room) {
        Lay lay = Lay.in(room, room.wide() > room.high());
        table(c, lay);
        // A little larger than they are, as they'd hardly be seen otherwise.
        balls(c, lay, game.table, null, 10, 1.35F);
    }
}
