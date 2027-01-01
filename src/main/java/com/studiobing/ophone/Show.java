package com.studiobing.ophone;

import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * A message that comes in with an effect, while that lasts. Where everything is comes from the time alone, so nothing has to be moved along from one picture
 * to the next, and it looks the same however fast the game runs.
 */
final class Show {
    private static final int ROUND = 36, SIDES = 56;
    private static final int[] PAPER = {0xFFFF3B30, 0xFFFF9500, 0xFFFFCC00, 0xFF34C759, 0xFF30B0FF, 0xFF5E5CE6, 0xFFFF2D88}, LIGHTS = {0xFFFF2D55, 0xFF00E5FF, 0xFF7CFF3A, 0xFFFFD60A, 0xFFBF5AF2, 0xFF2F7BFF};
    /** A heart around its middle, as high as 2, and the triangles that fill it. */
    private static final float[] HEART = new float[SIDES * 2];
    private static final int[] FILL;

    static {
        for (int i = 0; i < SIDES; i++) {
            double at = Math.PI * 2 * i / SIDES, sin = Math.sin(at);
            HEART[2 * i] = (float) (16 * sin * sin * sin / 14.5);
            HEART[2 * i + 1] = (float) ((-13 * Math.cos(at) + 5 * Math.cos(2 * at) + 2 * Math.cos(3 * at) + Math.cos(4 * at) - 2.5) / 14.5);
        }
        FILL = Form.fill(HEART);
    }

    private Chats.@Nullable Line line;
    private @Nullable Effect effect;
    private long since;

    void start(Chats.Line line, Effect effect) {
        this.line = line;
        this.effect = effect;
        since = Util.getMeasuringTimeMs();
    }

    void stop() {
        line = null;
    }

    boolean plays() {
        return line != null && (effect == Effect.INK || Util.getMeasuringTimeMs() - since < effect.length);
    }

    Chats.@Nullable Line line() {
        return plays() ? line : null;
    }

    private boolean plays(Chats.Line of, Effect what) {
        return line == of && effect == what && plays();
    }

    private float time() {
        return (Util.getMeasuringTimeMs() - since) / 1000F;
    }

    /** Always the same for the same number, and anything from 0 to 1. */
    private static float any(int which, int of) {
        int mixed = (which * 73856093 ^ of * 19349663) * 0x5bd1e995;
        mixed ^= mixed >>> 15;
        mixed *= 0x27d4eb2d;
        mixed ^= mixed >>> 13;
        return (mixed & 0xFFFF) / 65536F;
    }

    private static float smooth(float part) {
        part = Math.clamp(part, 0, 1);
        return part * part * (3 - 2 * part);
    }

    private static int see(int color, float much) {
        return Math.round((color >>> 24) * Math.clamp(much, 0, 1)) << 24 | color & 0xFFFFFF;
    }

    // ---------------------------------------------------------------- with its own bubble

    private static final float HIT = 0.24F;

    /** Where the bubble itself is while it does something, or null if it's where it always is. */
    Paint.@Nullable Shift bubble(Chats.Line of, Paint.Shift was, float x, float y, float wide, float high) {
        float time = time(), size, turn;
        if (plays(of, Effect.SLAM)) {
            float part = Math.min(1, time / HIT), after = time - HIT;
            size = part < 1 ? 1 + 1.9F * (1 - part * part) : 1 - 0.07F * (float) (Math.sin(after * 26) * Math.exp(-after * 11));
            turn = -0.16F * (1 - part);
        } else if (plays(of, Effect.LOUD)) {
            float most = Math.min(1.75F, 64 / wide), part = smooth(time / 0.3F) * (1 - smooth((time - 1.25F) / 0.35F));
            size = 1 + (most - 1) * part;
            turn = part * 0.045F * (float) Math.sin(time * 58);
        } else return null;
        // It grows away from the side that it's on.
        float middleX = of.mine ? x + wide : x, middleY = y + high * (effect == Effect.LOUD ? 1 : 0.5F);
        return new Paint.Shift(was.x() + middleX * (1 - size) * was.size(), was.y() + middleY * (1 - size) * was.size(), size * was.size(), middleX, middleY, (float) Math.cos(turn), (float) Math.sin(turn));
    }

    /** How large its words are, compared to what they'll be. */
    float words(Chats.Line of) {
        return plays(of, Effect.GENTLE) ? 0.42F + 0.58F * smooth((time() - 0.7F) / 1.7F) : 1;
    }

    /** How far down the others are because of the one that came down on them. @param far how far away it is */
    float shakes(Chats.Line of, float far) {
        if (line == of || effect != Effect.SLAM || !plays()) return 0;
        float after = time() - HIT - Math.abs(far) / 420;
        return after < 0 ? 0 : (float) (-3.6 * Math.sin(after * 24) * Math.exp(-after * 8) * Math.exp(-Math.abs(far) / 70));
    }

    /** What flies away from below one that came down. */
    void dust(Canvas c, Chats.Line of, float x, float y, float wide, float high) {
        float after = time() - HIT;
        if (!plays(of, Effect.SLAM) || after < 0 || after > 0.5F) return;
        float part = after / 0.5F, out = 1 - (1 - part) * (1 - part);
        for (int i = 0; i < 22; i++) {
            double angle = Math.PI * 2 * i / 22;
            float far = 3 + out * (9 + 6 * any(i, 1)), cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
            c.disc(x + wide / 2 + cos * (wide / 2 - 2 + far), y + high / 2 + sin * (high / 2 - 2 + far * 0.8F), (1 - part * 0.5F) * (1.2F + any(i, 2)), see(Canvas.isDark() ? 0x59FFFFFF : 0x40000000, 1 - part));
        }
    }

    /** Nothing that's been moved goes past the edge of the glass, which has moved the other way from there. */
    static void inside(Canvas c, Paint.Shift to, Paint.Shift was) {
        if (to.equals(was)) {
            c.sides(Canvas.X, Canvas.RIGHT);
            c.clip();
            return;
        }
        float by = was.size() / to.size(), x = (was.x() - to.x()) / to.size(), y = (was.y() - to.y()) / to.size();
        c.sides(x + Canvas.X * by, x + Canvas.RIGHT * by);
        c.clip(y + Canvas.Y * by, y + Canvas.BOTTOM * by);
    }

    // ---------------------------------------------------------------- ink

    /** How much of it is covered right now. @param clear when somebody has last wiped it away */
    static float covered(long clear) {
        long ago = Util.getMeasuringTimeMs() - clear;
        return clear == 0 ? 1 : ago < 5000 ? 1 - smooth(ago / 350F) : smooth((ago - 5000) / 900F);
    }

    /** Grains that never stay where they are, over something that can't be seen. */
    static void ink(Canvas c, float x, float y, float wide, float high, float covered, int color) {
        if (covered <= 0.01F) return;
        float time = Util.getMeasuringTimeMs() % 1_000_000 / 1000F;
        int many = Math.round(Math.clamp(wide * high * 1.1F, 40, 620));
        for (int i = 0; i < many; i++) {
            float way = any(i, 5) * 6.283F, far = (1 - covered) * 7 * any(i, 6) + 0.5F * (float) Math.sin(time * (1 + 2 * any(i, 7)) + way);
            float seen = 0.35F + 0.65F * (0.5F + 0.5F * (float) Math.sin(time * (1.5F + 4 * any(i, 8)) + 6.283F * any(i, 9)));
            c.disc(x + any(i, 1) * wide + (float) Math.cos(way) * far, y + any(i, 2) * high + (float) Math.sin(way) * far, 0.17F + 0.16F * any(i, 3), see(color, covered * seen));
        }
    }

    // ---------------------------------------------------------------- on all of the glass

    /** @param bubble draws the message where it is, which is this part of the glass */
    void glass(Canvas c, float x, float y, float wide, float high, Runnable bubble) {
        if (line == null || !effect.screen() || !plays()) return;
        float time = time(), left = effect.length / 1000F - time;
        switch (effect) {
            case ECHO -> echo(c, time, x + wide / 2, y + high / 2, bubble);
            case SPOTLIGHT -> spotlight(c, time, Math.min(smooth(time / 0.5F), smooth(left / 0.6F)), x + wide / 2, y + high / 2, wide, high, bubble);
            case BALLOONS -> balloons(c, time);
            case CONFETTI -> confetti(c, time);
            case LOVE -> love(c, time, line.mine ? x + 3 : x + wide - 3, y + 2);
            case LASERS -> lasers(c, time, Math.min(smooth(time / 0.3F), smooth(left / 0.5F)));
            case FIREWORKS -> fireworks(c, time, Math.min(smooth(time / 0.4F), smooth(left / 0.6F)));
            case CELEBRATION -> celebration(c, time, Math.min(smooth(time / 0.4F), smooth(left / 0.6F)));
            default -> {
            }
        }
    }

    private static void veil(Canvas c, float much) {
        c.rect(Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, Math.round(0xC8 * much) << 24);
    }

    /** The same message over and over, away from where it is. */
    private static void echo(Canvas c, float time, float middleX, float middleY, Runnable bubble) {
        Paint.Shift was = c.paint.shift();
        for (int i = 0; i < 44; i++) {
            float since = time - i * 0.045F, part = since / (1.1F + 0.5F * any(i, 1));
            if (part <= 0 || part >= 1) continue;
            double way = -Math.PI * (0.02 + 0.96 * any(i, 2));
            float far = part * (110 + 90 * any(i, 3)), size = (0.28F + 0.5F * any(i, 4)) * Math.min(1, part * 5), sway = (float) Math.sin(part * 7 + 6 * any(i, 5)) * 7;
            float right = (float) Math.cos(way) * far * 0.62F + sway, down = (float) Math.sin(way) * far;
            Paint.Shift to = new Paint.Shift(was.x() + (middleX * (1 - size) + right) * was.size(), was.y() + (middleY * (1 - size) + down) * was.size(), size * was.size());
            c.paint.shift(to);
            inside(c, to, was);
            bubble.run();
        }
        c.paint.shift(was);
        inside(c, was, was);
    }

    /** Everything else is dark, and the light finds it after a moment. */
    private static void spotlight(Canvas c, float time, float much, float middleX, float middleY, float wide, float high, Runnable bubble) {
        veil(c, much * 1.05F);
        float off = (float) Math.cos(time * 3.4F) * 15 * (1 - smooth(time / 1.5F)), x = middleX + off, half = Math.max(17, wide / 2 + 7), tall = Math.max(11, high / 2 + 6), top = Canvas.TOP - 1.9F, lamp = Canvas.MIDDLE;
        int weak = see(0x66FFFFFF, much), strong = see(0x1FFFFFFF, much);
        c.shape(new float[]{lamp - 1.5F, lamp + 1.5F, x + half, x - half}, new float[]{top, top, middleY, middleY}, weak, strong);
        c.shape(new float[]{lamp - 0.7F, lamp + 0.7F, x + half * 0.7F, x - half * 0.7F}, new float[]{top, top, middleY, middleY}, weak, see(0x12FFFFFF, much));
        oval(c, x, middleY, half, tall, see(0x3DFFFFFF, much), see(0x3DFFFFFF, much));
        oval(c, x, middleY, half * 0.84F, tall * 0.84F, see(0x26FFFFFF, much), see(0x26FFFFFF, much));
        bubble.run();
    }

    private static void oval(Canvas c, float x, float y, float wide, float high, int above, int below) {
        float[] xs = new float[ROUND], ys = new float[ROUND];
        for (int i = 0; i < xs.length; i++) {
            double at = Math.PI * 2 * i / xs.length;
            xs[i] = x + (float) Math.cos(at) * wide;
            ys[i] = y + (float) Math.sin(at) * high;
        }
        c.shape(xs, ys, above, below);
    }

    private static void balloons(Canvas c, float time) {
        for (int i = 0; i < 20; i++) {
            float since = time - 1.5F * any(i, 1), size = 6.5F + 4.5F * any(i, 2);
            if (since <= 0) continue;
            float x = Canvas.X + Canvas.WIDTH * (0.06F + 0.88F * any(i, 3)) + (float) Math.sin(since * 1.7F + 6 * any(i, 4)) * 2.6F, y = Canvas.BOTTOM + size * 1.5F - since * (44 + 24 * any(i, 5)) - since * since * 4;
            if (y < Canvas.Y - size * 5) continue;
            int color = PAPER[i % PAPER.length];
            float lean = (float) Math.cos(since * 1.7F + 6 * any(i, 4));
            c.path(new float[]{x, y + size * 1.25F, x - lean * 1.2F, y + size * 2, x + lean * 0.8F, y + size * 2.8F, x - lean, y + size * 3.6F}, 0.3F, false, Canvas.isDark() ? 0x99FFFFFF : 0x80606068);
            c.shape(new float[]{x, x + 1.3F, x - 1.3F}, new float[]{y + size * 1.13F, y + size * 1.34F, y + size * 1.34F}, Canvas.mix(color, 0xFF000000, 0.25F));
            oval(c, x, y, size, size * 1.18F, see(Canvas.mix(color, Canvas.WHITE, 0.28F), 0.95F), see(Canvas.mix(color, 0xFF000000, 0.2F), 0.95F));
            oval(c, x - size * 0.34F, y - size * 0.5F, size * 0.24F, size * 0.34F, 0x8CFFFFFF, 0x1AFFFFFF);
        }
    }

    private static void confetti(Canvas c, float time) {
        float[] xs = new float[4], ys = new float[4];
        for (int i = 0; i < 230; i++) {
            float since = time - 1.3F * any(i, 1);
            if (since <= 0) continue;
            float x = Canvas.X + Canvas.WIDTH * (any(i, 2) * 1.1F - 0.05F) + (float) Math.sin(since * 2.4F + 6.283F * any(i, 3)) * 3.5F, y = Canvas.Y - 4 + since * (46 + 34 * any(i, 4));
            if (y > Canvas.BOTTOM + 3) continue;
            double turn = since * (3 + 6 * any(i, 5)) + 6.283 * any(i, 6);
            // It tumbles, so from the front it's sometimes only an edge.
            float flip = (float) Math.cos(since * (4 + 7 * any(i, 7)) + 6.283F * any(i, 8)), wide = 1.4F + 0.9F * any(i, 9), high = (2 + 1.2F * any(i, 10)) * Math.max(0.12F, Math.abs(flip)), cos = (float) Math.cos(turn), sin = (float) Math.sin(turn);
            for (int k = 0; k < 4; k++) {
                float right = k == 1 || k == 2 ? wide / 2 : -wide / 2, down = k > 1 ? high / 2 : -high / 2;
                xs[k] = x + right * cos - down * sin;
                ys[k] = y + right * sin + down * cos;
            }
            int color = PAPER[i % PAPER.length];
            c.shape(xs, ys, flip < 0 ? Canvas.mix(color, 0xFF000000, 0.28F) : color);
        }
    }

    /** One large heart that comes out of the bubble and flies away. */
    private static void love(Canvas c, float time, float fromX, float fromY) {
        float grown = smooth(time / 0.9F), pulse = 1 + 0.07F * (float) Math.sin(Math.max(0, time - 0.9F) * 7.5F), away = smooth((time - 2.7F) / 1.3F), size = 25 * (0.04F + 0.96F * grown) * pulse * (1 - 0.35F * away);
        float x = fromX + (Canvas.MIDDLE - fromX) * grown + (float) Math.sin(time * 2.1F) * 3 * grown, y = fromY + (Canvas.Y + Canvas.HEIGHT * 0.42F - fromY) * grown - away * 120;
        heart(c, x, y + 0.9F, size * 1.03F, (float) Math.sin(time * 2.1F) * 0.1F, 0x40000000);
        heart(c, x, y, size, (float) Math.sin(time * 2.1F) * 0.1F, 0xFFF3123F);
        heart(c, x - size * 0.03F, y - size * 0.05F, size * 0.86F, (float) Math.sin(time * 2.1F) * 0.1F, 0xFFFF2D55);
        heart(c, x - size * 0.06F, y - size * 0.1F, size * 0.66F, (float) Math.sin(time * 2.1F) * 0.1F, 0xFFFF4A6C);
        oval(c, x - size * 0.5F, y - size * 0.5F, size * 0.17F, size * 0.13F, 0xB3FFFFFF, 0x4DFFFFFF);
        for (int i = 0; i < 12; i++) {
            float since = time - 1 - 0.14F * i;
            if (since <= 0 || since > 1.6F) continue;
            heart(c, x + (any(i, 1) - 0.5F) * size * 2.4F + (float) Math.sin(since * 4 + i) * 2, y - since * 42, 1.6F + 1.6F * any(i, 2), (any(i, 3) - 0.5F) * 0.8F, see(0xFFFF4A6C, Math.min(1, (1.6F - since) * 2)));
        }
    }

    /** @param size half of how high it is */
    private static void heart(Canvas c, float x, float y, float size, float turn, int color) {
        float[] at = new float[HEART.length];
        float cos = (float) Math.cos(turn) * size, sin = (float) Math.sin(turn) * size;
        for (int i = 0; i < at.length; i += 2) {
            at[i] = x + HEART[i] * cos - HEART[i + 1] * sin;
            at[i + 1] = y + HEART[i] * sin + HEART[i + 1] * cos;
        }
        c.mesh(at, FILL, color);
    }

    private static void lasers(Canvas c, float time, float much) {
        veil(c, much * 0.85F);
        for (int i = 0; i < 12; i++) {
            boolean above = i % 2 == 0;
            float from = Canvas.X + Canvas.WIDTH * (i % 4 < 2 ? 0.16F : 0.84F), top = above ? Canvas.Y - 1 : Canvas.BOTTOM + 1;
            double angle = Math.sin(time * (1.3 + any(i, 1)) + 6.283 * any(i, 2)) * 1.05;
            float far = 210, x = from + (float) Math.sin(angle) * far, y = top + (float) Math.cos(angle) * (above ? far : -far), on = much * (0.55F + 0.45F * (float) Math.sin(time * (7 + 5 * any(i, 3)) + i));
            int color = LIGHTS[(i + (int) (time * 1.6F)) % LIGHTS.length];
            c.line(from, top, x, y, 3.4F, see(color, 0.16F * on));
            c.line(from, top, x, y, 1.5F, see(color, 0.42F * on));
            c.line(from, top, x, y, 0.5F, see(Canvas.mix(color, Canvas.WHITE, 0.7F), on));
            c.glow(from, top, 15, see(color, 0.5F * on));
        }
    }

    private static void fireworks(Canvas c, float time, float much) {
        veil(c, much);
        for (int i = 0; i < 9; i++) {
            float since = time - 0.25F - i * 0.43F, x = Canvas.X + Canvas.WIDTH * (0.16F + 0.68F * any(i, 1)), y = Canvas.Y + Canvas.HEIGHT * (0.14F + 0.42F * any(i, 2));
            if (since <= 0 || since > 2.1F) continue;
            int color = LIGHTS[i % LIGHTS.length];
            if (since < 0.45F) {
                float part = since / 0.45F, up = Canvas.BOTTOM + (y - Canvas.BOTTOM) * (1 - (1 - part) * (1 - part)), before = Math.max(0, part - 0.16F), down = Canvas.BOTTOM + (y - Canvas.BOTTOM) * (1 - (1 - before) * (1 - before));
                c.line(x, down, x, up, 0.5F, see(0xFFFFE3A8, 0.8F * much));
                continue;
            }
            float burst = since - 0.45F, fade = much * (1 - smooth((burst - 0.55F) / 1.05F));
            if (burst < 0.3F) c.glow(x, y, 30, see(Canvas.mix(color, Canvas.WHITE, 0.5F), (0.3F - burst) / 0.3F * 0.8F * much));
            for (int k = 0; k < 58; k++) {
                double way = Math.PI * 2 * (k + any(k, 3)) / 58;
                // As if it were a ball, so not all of them go equally far.
                float speed = (17 + 9 * any(i, 4)) * (float) Math.sqrt(0.15 + 0.85 * any(k + 60 * i, 5)), now = 1 - (float) Math.exp(-3.1F * burst), then = 1 - (float) Math.exp(-3.1F * Math.max(0, burst - 0.11F)), falls = burst * burst * 6, fell = Math.max(0, burst - 0.11F) * Math.max(0, burst - 0.11F) * 6;
                float cos = (float) Math.cos(way) * speed, sin = (float) Math.sin(way) * speed, seen = fade * (burst > 0.8F ? 0.5F + 0.5F * (float) Math.sin(time * 34 + k * 2.1F) : 1);
                int spark = k % 3 == 0 ? Canvas.mix(color, Canvas.WHITE, 0.6F) : color;
                c.line(x + cos * then, y + sin * then + fell, x + cos * now, y + sin * now + falls, 0.42F, see(spark, seen * 0.75F));
                c.disc(x + cos * now, y + sin * now + falls, 0.38F, see(Canvas.mix(spark, Canvas.WHITE, 0.5F), seen));
            }
        }
    }

    /** Gold that's thrown over the glass from its upper corner. */
    private static void celebration(Canvas c, float time, float much) {
        veil(c, much * 0.55F);
        float fromX = Canvas.RIGHT + 1, fromY = Canvas.Y + 12;
        c.glow(fromX - 2, fromY, 30, see(0xFFFFC44D, 0.75F * much * smooth((3.4F - time) / 0.6F)));
        for (int i = 0; i < 300; i++) {
            float since = time - 2.9F * i / 300, life = 1.1F + 0.5F * any(i, 1);
            if (since <= 0 || since > life) continue;
            double way = Math.PI * (0.86 + 0.24 * (any(i, 2) - 0.35));
            float speed = 48 + 70 * any(i, 3), right = (float) Math.cos(way) * speed, down = -(float) Math.sin(way) * speed * 0.75F, before = Math.max(0, since - 0.07F);
            float x = fromX + right * since, y = fromY + down * since + 62 * since * since, seen = much * (1 - since / life) * (0.6F + 0.4F * (float) Math.sin(time * 30 + i));
            int color = i % 4 == 0 ? 0xFFFFF3C9 : i % 3 == 0 ? 0xFFFFA928 : 0xFFFFD25E;
            c.line(fromX + right * before, fromY + down * before + 62 * before * before, x, y, 0.5F, see(color, seen * 0.7F));
            c.disc(x, y, 0.3F + 0.35F * any(i, 4), see(color, seen));
        }
    }
}
