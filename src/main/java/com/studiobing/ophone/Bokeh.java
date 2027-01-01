package com.studiobing.ophone;

import net.minecraft.client.texture.NativeImage;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Makes a portrait out of a sharp picture. Every dot is spread over a circle that's as large as a real lens would make it, from how far away it was, and
 * whatever's sharp never gets into what's soft behind it. Then comes the light. {@link Darkroom} does the same on the graphics chip while somebody's still
 * looking through the camera, so what they see is what they get.
 */
final class Bokeh {
    /** How many dots go into one, and how many of the finished pixels are one of the soft ones across. */
    private static final int MOST = 150, LEAST = 14;
    private static final float GOLDEN = 2.39996323F;
    private static final int THREADS = 3;
    private static final ExecutorService WORK = Executors.newFixedThreadPool(THREADS, task -> {
        Thread thread = new Thread(task, "oPhone portrait");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });

    private Bokeh() {
    }

    private interface Rows {
        void work(int from, int to);
    }

    /** A few rows after the other on every thread. */
    private static void each(int high, Rows rows) {
        List<Future<?>> all = new ArrayList<>();
        int step = Math.max(8, high / (THREADS * 4));
        for (int y = 0; y < high; y += step) {
            int from = y, to = Math.min(high, y + step);
            all.add(WORK.submit(() -> rows.work(from, to)));
        }
        try {
            for (Future<?> one : all) one.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException("A portrait didn't work out", e);
        }
    }

    /** One of several sizes of the picture, each half as large as the one before. Light is squared in it, as bright dots have to win over dark ones. */
    private static final class Level {
        final int wide, high;
        final float[] red, green, blue, spread, over;

        Level(int wide, int high) {
            this.wide = wide;
            this.high = high;
            red = new float[wide * high];
            green = new float[wide * high];
            blue = new float[wide * high];
            spread = new float[wide * high];
            over = new float[wide * high];
        }

        /** Four become one. What's sharp counts for almost nothing, or its color would be in everything around it. */
        Level half() {
            Level to = new Level(Math.max(1, wide / 2), Math.max(1, high / 2));
            for (int y = 0; y < to.high; y++) {
                for (int x = 0; x < to.wide; x++) {
                    float all = 0, r = 0, g = 0, b = 0, s = 0, o = 0;
                    for (int i = 0; i < 4; i++) {
                        int at = Math.min(high - 1, y * 2 + (i >> 1)) * wide + Math.min(wide - 1, x * 2 + (i & 1));
                        float much = 0.002F + Math.min(1, spread[at]);
                        all += much;
                        r += red[at] * much;
                        g += green[at] * much;
                        b += blue[at] * much;
                        s += spread[at] * much;
                        o += over[at] * much;
                    }
                    int at = y * to.wide + x;
                    to.red[at] = r / all;
                    to.green[at] = g / all;
                    to.blue[at] = b / all;
                    to.spread[at] = s / all;
                    to.over[at] = o / all;
                }
            }
            return to;
        }
    }

    /**
     * The finished one. The other stays as it is.
     *
     * @param depth how far away everything was, for a picture of the same shape
     */
    static NativeImage make(NativeImage from, Depth depth, Portrait how, Portrait.Style style) {
        int wide = from.getWidth(), high = from.getHeight();
        Depth far = depth.fit(wide, high);
        float strong = how.strong(style.f()) * high, most = Portrait.MOST * high, least = how.least(), closest = how.most();
        // By how many pixels each one is spread.
        float[] spread = new float[wide * high];
        long source = from.imageId();
        each(high, (first, last) -> {
            for (int i = first * wide; i < last * wide; i++) {
                float over = far.over[i], off = over < least ? least - over : over > closest ? over - closest : 0;
                spread[i] = far.who[i] > 0.5F ? 0 : Math.min(most, off * strong);
            }
        });
        Level soft = soft(source, far, spread, wide, high);
        NativeImage to = new NativeImage(wide, high, false);
        long into = to.imageId();
        Lamp lamp = new Lamp(how, how.light(style));
        each(high, (first, last) -> {
            float[] color = new float[3];
            for (int y = first; y < last; y++) {
                for (int x = 0; x < wide; x++) {
                    int at = y * wide + x, sharp = MemoryUtil.memGetInt(source + at * 4L);
                    for (int i = 0; i < 3; i++) color[i] = (sharp >> i * 8 & 255) / 255F;
                    mix(soft, color, (x + 0.5F) / 2 - 0.5F, (y + 0.5F) / 2 - 0.5F, spread[at], far.over[at]);
                    lamp.shine(color, (x + 0.5F) / wide, (y + 0.5F) / high, lamp.light == Portrait.Light.NATURAL ? 0 : edge(far, x, y));
                    int out = 0xFF000000;
                    for (int i = 0; i < 3; i++) out |= Math.clamp(Math.round(color[i] * 255), 0, 255) << i * 8;
                    MemoryUtil.memPutInt(into + at * 4L, out);
                }
            }
        });
        return to;
    }

    /** How much of a pixel is them, softer than yes or no. */
    private static float edge(Depth far, int x, int y) {
        float sum = 0;
        for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) sum += far.who[Within.of(y + j, 0, far.height - 1) * far.width + Within.of(x + i, 0, far.width - 1)];
        return sum / 9;
    }

    /** All of it as soft as it gets, half as large. */
    private static Level soft(long source, Depth far, float[] spread, int wide, int high) {
        Level first = new Level((wide + 1) / 2, (high + 1) / 2);
        each(first.high, (from, to) -> {
            for (int y = from; y < to; y++) {
                for (int x = 0; x < first.wide; x++) {
                    // The pixels on one side of an edge aren't mixed with the ones on the other.
                    int main = Math.min(high - 1, y * 2) * wide + Math.min(wide - 1, x * 2), at = y * first.wide + x, count = 0;
                    float r = 0, g = 0, b = 0;
                    for (int i = 0; i < 4; i++) {
                        int one = Math.min(high - 1, y * 2 + (i >> 1)) * wide + Math.min(wide - 1, x * 2 + (i & 1));
                        if (Math.abs(spread[one] - spread[main]) > 1.5F) continue;
                        int color = MemoryUtil.memGetInt(source + one * 4L);
                        r += (color & 255) * (color & 255);
                        g += (color >> 8 & 255) * (color >> 8 & 255);
                        b += (color >> 16 & 255) * (color >> 16 & 255);
                        count++;
                    }
                    float whole = 1 / (65025F * count);
                    first.red[at] = r * whole;
                    first.green[at] = g * whole;
                    first.blue[at] = b * whole;
                    first.spread[at] = spread[main] / 2;
                    first.over[at] = far.over[main];
                }
            }
        });
        List<Level> levels = new ArrayList<>(List.of(first));
        while (levels.size() < 5) levels.add(levels.getLast().half());
        float[] reach = reach(first);
        Level to = new Level(first.wide, first.high);
        each(first.high, (from, end) -> {
            for (int y = from; y < end; y++) for (int x = 0; x < first.wide; x++) gather(first, levels, to, x, y, reach[(y / TILE) * tiles(first.wide) + x / TILE]);
        });
        return even(to);
    }

    private static final int TILE = 16;

    private static int tiles(int size) {
        return (size + TILE - 1) / TILE;
    }

    /** How far the most spread one around each square of pixels gets, so where everything's sharp nothing has to be done. */
    private static float[] reach(Level of) {
        int across = tiles(of.wide), down = tiles(of.high);
        float[] own = new float[across * down], all = new float[across * down];
        for (int y = 0; y < of.high; y++) for (int x = 0; x < of.wide; x++) {
            int tile = y / TILE * across + x / TILE;
            own[tile] = Math.max(own[tile], of.spread[y * of.wide + x]);
        }
        for (int y = 0; y < down; y++) for (int x = 0; x < across; x++) {
            float most = 0;
            for (int j = 0; j < down; j++) for (int i = Math.max(0, x - 5); i < Math.min(across, x + 6); i++) {
                if (Math.abs(j - y) > 5) continue;
                // Only as far as it can get from there.
                float away = (Math.max(Math.abs(i - x), Math.abs(j - y)) - 1) * TILE, there = own[j * across + i];
                if (there > away) most = Math.max(most, there);
            }
            all[y * across + x] = most;
        }
        return all;
    }

    /** How much more one that's in front can count, as it's spread less than what's behind it. */
    private static final float THICKEST = 12;

    /**
     * Looks at dots around one in a spiral, from the middle on. One that's spread far enough to get here is in it, and one behind it at most as far as this one
     * is spread itself, or what's sharp in front would get dirty. What's in front is on a layer of its own, which covers as much of the rest as it would in a
     * real lens. So it ends as softly outside of its edge as it does inside.
     */
    private static void gather(Level first, List<Level> levels, Level to, int x, int y, float reach) {
        int at = y * first.wide + x;
        float own = first.spread[at], here = first.over[at], r = first.red[at], g = first.green[at], b = first.blue[at], all = 1, front = 0, red = 0, green = 0, blue = 0, cover = 0;
        if (reach > 0.6F) {
            int count = Within.of(Math.round(reach * reach * 0.9F), LEAST, MOST);
            // The fewer dots there are for all of it, the larger ones they are.
            float apart = (float) Math.sqrt(Math.PI * reach * reach / count);
            Level level = levels.get(Within.of(Math.round((float) (Math.log(Math.max(1, apart)) / Math.log(2)) + 0.2F), 0, levels.size() - 1));
            float scale = (float) level.wide / first.wide, turn = ((x * 13 + y * 7) & 15) * 0.13F;
            for (int i = 1; i <= count; i++) {
                float away = reach * (float) Math.sqrt((i - 0.5F) / count), angle = i * GOLDEN + turn;
                int u = Within.of((int) ((x + 0.5F + (float) Math.cos(angle) * away) * scale), 0, level.wide - 1), v = Within.of((int) ((y + 0.5F + (float) Math.sin(angle) * away) * scale), 0, level.high - 1), one = v * level.wide + u;
                float there = level.spread[one], over = level.over[one], much = Within.of((over < here * 0.985F ? Math.min(there, own) : there) - away + 0.5F, 0, 1);
                if (over > here * 1.015F) {
                    much *= Math.min(THICKEST, reach * reach / Math.max(1, there * there));
                    front += much;
                    red += level.red[one] * much;
                    green += level.green[one] * much;
                    blue += level.blue[one] * much;
                    much = 0;
                }
                r += level.red[one] * much + r / all * (1 - much);
                g += level.green[one] * much + g / all * (1 - much);
                b += level.blue[one] * much + b / all * (1 - much);
                all++;
            }
            cover = Math.min(1, front / count);
        }
        float behind = (1 - cover) / all, before = front > 0 ? cover / front : 0;
        to.red[at] = (float) Math.sqrt(r * behind + red * before);
        to.green[at] = (float) Math.sqrt(g * behind + green * before);
        to.blue[at] = (float) Math.sqrt(b * behind + blue * before);
        to.spread[at] = own;
        to.over[at] = cover;
    }

    /** How well two dots next to each other go together. What's sharp stays out of what's soft, but between two soft things there'd be a line. */
    private static float alike(float one, float other) {
        float least = Math.min(one, other), both = Math.min(1, least / 4), off = (one - other) / (1 + least);
        return both + (1 - both) / (1 + 8 * off * off);
    }

    /** Dots next to each other looked into other directions, sixteen in all. This mixes as many, so nothing of that can be seen. */
    private static Level even(Level from) {
        Level to = new Level(from.wide, from.high);
        each(from.high, (first, last) -> {
            for (int y = first; y < last; y++) {
                for (int x = 0; x < from.wide; x++) {
                    int at = y * from.wide + x;
                    float own = from.spread[at], all = 0, r = 0, g = 0, b = 0, cover = 0;
                    int far = own > 0.6F || from.over[at] > 0 ? 2 : 0;
                    for (int j = -far; j <= far; j++) for (int i = -far; i <= far; i++) {
                        int one = Within.of(y + j, 0, from.high - 1) * from.wide + Within.of(x + i, 0, from.wide - 1);
                        float much = (Math.abs(i) == 2 ? 0.5F : 1) * (Math.abs(j) == 2 ? 0.5F : 1) * alike(from.spread[one], own);
                        all += much;
                        r += from.red[one] * much;
                        g += from.green[one] * much;
                        b += from.blue[one] * much;
                        cover += from.over[one] * much;
                    }
                    to.red[at] = r / all;
                    to.green[at] = g / all;
                    to.blue[at] = b / all;
                    to.spread[at] = own;
                    to.over[at] = cover / all;
                }
            }
        });
        return to;
    }

    /** The soft picture instead of the sharp one, as much as this pixel is spread. */
    private static void mix(Level soft, float[] color, float x, float y, float spread, float over) {
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        float right = x - left, down = y - top, all = 0, r = 0, g = 0, b = 0, spilled = 0;
        for (int i = 0; i < 4; i++) {
            int one = Within.of(top + (i >> 1), 0, soft.high - 1) * soft.wide + Within.of(left + (i & 1), 0, soft.wide - 1);
            float part = ((i & 1) == 0 ? 1 - right : right) * (i < 2 ? 1 - down : down), much = part * (0.0005F + alike(soft.spread[one] * 2, spread));
            all += much;
            r += soft.red[one] * much;
            g += soft.green[one] * much;
            b += soft.blue[one] * much;
            spilled += soft.over[one] * part;
        }
        float part = Within.of((spread - 0.5F) / 1.6F, 0, 1);
        // Something soft in front comes over the edge of what's sharp.
        part = Math.max(part * part * (3 - 2 * part), Math.min(1, spilled * 2));
        if (part <= 0 || all <= 0) return;
        color[0] += (r / all - color[0]) * part;
        color[1] += (g / all - color[1]) * part;
        color[2] += (b / all - color[2]) * part;
    }

    /** The light on somebody. The same numbers are in the shader that shows it before. */
    static final class Lamp {
        final Portrait.Light light;
        private final float middle, half, top, high;

        Lamp(Portrait how, Portrait.@Nullable Light light) {
            this.light = light == null ? Portrait.Light.NATURAL : light;
            middle = (how.left() + how.right()) / 2;
            half = Math.max(0.02F, (how.right() - how.left()) / 2);
            top = how.top();
            high = Math.max(0.05F, how.bottom() - how.top());
        }

        private static float step(float from, float to, float x) {
            float part = Within.of((x - from) / (to - from), 0, 1);
            return part * part * (3 - 2 * part);
        }

        /**
         * @param color changed right where it is
         * @param them  how much of it is them
         */
        void shine(float[] color, float x, float y, float them) {
            if (light == Portrait.Light.NATURAL) return;
            float side = (x - middle) / half, down = (y - top) / high;
            float gray = color[0] * 0.3F + color[1] * 0.59F + color[2] * 0.11F, off = Math.min(1.6F, Math.abs(side));
            for (int i = 0; i < 3; i++) {
                float own = color[i], behind = own;
                switch (light) {
                    // Light from everywhere, so there are hardly any shadows on a face.
                    case STUDIO -> {
                        own = 1 - (float) Math.pow(1 - Math.min(1, own), 1.55);
                        behind = own * 0.3F + behind * 0.7F;
                    }
                    // Only from the front, so whatever's at the side gets dark.
                    case CONTOUR -> {
                        float lit = 1.16F - 0.72F * step(0.12F, 1.05F, off);
                        own = own * lit;
                        own = own + (own * own * (3 - 2 * Math.min(1, own)) - own) * 0.45F;
                        behind = behind * 0.62F;
                    }
                    case STAGE, STAGE_MONO -> {
                        own = (light == Portrait.Light.STAGE ? own : gray) * (1.18F - 0.42F * step(0.35F, 1.25F, off)) * (1 - 0.78F * step(0.3F, 0.95F, down));
                        behind = 0;
                    }
                    case HIGH_KEY -> {
                        own = 1 - (float) Math.pow(1 - Math.min(1, gray), 1.3);
                        behind = 0.965F;
                    }
                    default -> {
                    }
                }
                color[i] = Math.min(1, own) * them + behind * (1 - them);
            }
        }
    }
}
