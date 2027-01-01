package com.studiobing.ophone;

import net.minecraft.block.BlockState;
import net.minecraft.block.LeavesBlock;
import net.minecraft.registry.tag.BlockTags;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * Where somebody could stand around a place. Look Around is only ever done from the ground: not from a roof, a treetop, or out of the air. What the ground
 * is can be told from whether it's possible to walk away from there, as a roof is a little island that's far above everything around it.
 */
final class Footing {
    /** How many chunks it knows to each side of the one in the middle. */
    static final int CHUNKS = 3;
    private static final int WIDE = (2 * CHUNKS + 1) * 16, ACROSS = 2 * CHUNKS + 1;
    /** From this many blocks on it's ground even if nobody can walk away from it. */
    private static final int ISLAND = 600;
    private static final float STEP = 1.01F, WET = 0.89F;
    /** What a dry place is worth, as how far away it can be, times itself. */
    private static final int SHORE = 90;
    /** How far it's looked for the ground next to a place, and how many ways there are to look from it. */
    private static final int AROUND = 24, WAYS = 32, FAR = 40;
    static final float EYE = 1.7F;

    private final Plot[] plots;
    private final int left, back;
    /** How high it is there, or NaN where nobody can stand. */
    private final float[] floors = new float[WIDE * WIDE];
    private final boolean[] good = new boolean[WIDE * WIDE], wet = new boolean[WIDE * WIDE];

    /**
     * @param plots all of them, going along x and then z
     * @param near  about how high, for a world that has more than one ground, or null for whatever is on top
     */
    Footing(Plot[] plots, int cx, int cz, @Nullable Integer near) {
        this.plots = plots;
        left = (cx - CHUNKS) * 16;
        back = (cz - CHUNKS) * 16;
        for (int z = 0; z < WIDE; z++) for (int x = 0; x < WIDE; x++) floors[z * WIDE + x] = floor(x, z, near);
        islands();
    }

    private Plot plot(int x, int z) {
        return plots[(z >> 4) * ACROSS + (x >> 4)];
    }

    /** What's there in the world, or null if that's hidden, or nobody knows. */
    @Nullable BlockState at(int x, int y, int z) {
        int px = x - left, pz = z - back;
        if ((px | pz) < 0 || px >= WIDE || pz >= WIDE) return null;
        Plot plot = plot(px, pz);
        return plot.known() ? plot.at(px & 15, y, pz & 15) : null;
    }

    boolean known(int x, int z) {
        int px = x - left, pz = z - back;
        return (px | pz) >= 0 && px < WIDE && pz < WIDE && plot(px, pz).known();
    }

    boolean rough(int x, int z) {
        return known(x, z) && plot(x - left, z - back).rough;
    }

    private static boolean grows(BlockState state) {
        return state.getBlock() instanceof LeavesBlock || state.isIn(BlockTags.LOGS) || state.isIn(BlockTags.FENCES) || state.isIn(BlockTags.WALLS);
    }

    private float floor(int x, int z, @Nullable Integer near) {
        Plot plot = plot(x, z);
        if (!plot.known()) return Float.NaN;
        float best = Float.NaN;
        int room = 2;
        for (int y = plot.high - 1; y >= plot.low; y--) {
            BlockState state = plot.at(x & 15, y, z & 15);
            if (state == null) {
                // In an open world there's nothing but rock from here on.
                if (near == null) break;
                room = 0;
                continue;
            }
            float up = Plot.stands(state);
            boolean wet = up == 0 && !state.getFluidState().isEmpty();
            if (up == 0 && !wet) {
                room++;
                continue;
            }
            if (room >= 2 && !grows(state)) {
                float floor = y + (wet ? WET : up);
                if (near == null || Float.isNaN(best) || Math.abs(floor - near) < Math.abs(best - near)) {
                    best = floor;
                    this.wet[z * WIDE + x] = wet;
                }
                if (near == null) return best;
            }
            room = 0;
        }
        return best;
    }

    private void islands() {
        boolean[] done = new boolean[floors.length];
        int[] line = new int[floors.length];
        boolean any = false;
        for (int start = 0; start < floors.length; start++) {
            if (done[start] || Float.isNaN(floors[start])) continue;
            int last = 0;
            boolean away = false;
            line[last++] = start;
            done[start] = true;
            for (int first = 0; first < last; first++) {
                int at = line[first], x = at % WIDE, z = at / WIDE;
                for (int i = 0; i < 4; i++) {
                    int nx = x + (i == 0 ? -1 : i == 1 ? 1 : 0), nz = z + (i == 2 ? -1 : i == 3 ? 1 : 0), next = nz * WIDE + nx;
                    if ((nx | nz) < 0 || nx >= WIDE || nz >= WIDE || !plot(nx, nz).known()) {
                        away = true;
                        continue;
                    }
                    if (done[next] || Float.isNaN(floors[next]) || Math.abs(floors[next] - floors[at]) > STEP) continue;
                    done[next] = true;
                    line[last++] = next;
                }
            }
            if (!away && last < ISLAND) continue;
            any = true;
            for (int i = 0; i < last; i++) good[line[i]] = true;
        }
        if (!any) Arrays.fill(good, true);
    }

    /** The ground that's the closest to a place. @param y how high that is, or NaN if only the place matters */
    @Nullable Vector3f ground(double x, double z, float y) {
        int px = (int) Math.floor(x) - left, pz = (int) Math.floor(z) - back, best = -1;
        double least = Double.MAX_VALUE;
        for (int j = Math.max(0, pz - AROUND); j <= Math.min(WIDE - 1, pz + AROUND); j++) {
            for (int i = Math.max(0, px - AROUND); i <= Math.min(WIDE - 1, px + AROUND); i++) {
                int at = j * WIDE + i;
                if (!good[at] || Float.isNaN(floors[at])) continue;
                double far = (i - px) * (i - px) + (j - pz) * (j - pz), up = Float.isNaN(y) ? 0 : floors[at] - y;
                // Somebody who can choose stays out of the water.
                far += up * up + (wet[at] ? SHORE : 0);
                if (far >= least) continue;
                least = far;
                best = at;
            }
        }
        return best < 0 ? null : new Vector3f(best % WIDE + left + 0.5F, floors[best], best / WIDE + back + 0.5F);
    }

    /** How far to walk back from something to see all of it, and how close what's seen has to be to it. */
    private static final int[] BACK = {15, 18, 12, 9};
    private static final double CLOSE = 5.5;

    /**
     * Where to look at a place from: x, y, z, and which way, both in degrees. Whatever nobody can stand on, like a house, is looked at from some steps away,
     * and not from right in front of its wall.
     *
     * @return null if there's no ground around
     */
    float @Nullable [] view(double x, double z) {
        Vector3f near = ground(x, z, Float.NaN);
        if (near == null) return null;
        if (Math.hypot(x - near.x, z - near.z) < 2) return new float[]{near.x, near.y, near.z, way(near), 4};
        int px = (int) Math.floor(x) - left, pz = (int) Math.floor(z) - back;
        float top = (px | pz) < 0 || px >= WIDE || pz >= WIDE || Float.isNaN(floors[pz * WIDE + px]) ? near.y + 3 : floors[pz * WIDE + px], middle = Math.max(near.y + 1, (top + near.y) / 2 + 0.5F);
        for (int far : BACK) {
            for (int i = 0; i < 16; i++) {
                // A little from the side shows more of it than straight from the front.
                double turn = Math.PI * 2 * (i + 1) / 16, wantX = x + Math.sin(turn) * far, wantZ = z + Math.cos(turn) * far;
                Vector3f from = ground(wantX, wantZ, near.y);
                if (from == null || Math.hypot(from.x - wantX, from.z - wantZ) > 2.5) continue;
                Vector3f eye = new Vector3f(from).add(0, EYE, 0), way = new Vector3f((float) x, middle, (float) z).sub(eye), hit = hit(eye, new Vector3f(way).normalize(), 2 * far);
                if (hit == null || Math.hypot(hit.x - x, hit.z - z) > CLOSE) continue;
                return new float[]{from.x, from.y, from.z, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), Math.clamp((float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))), -25, 15)};
            }
        }
        return new float[]{near.x, near.y, near.z, (float) Math.toDegrees(Math.atan2(near.x - x, z - near.z)), 0};
    }

    /** To where there's the most to see, in degrees. */
    private float way(Vector3f from) {
        float[] far = new float[WAYS];
        for (int i = 0; i < WAYS; i++) far[i] = free(from, 360F * i / WAYS);
        float most = -1;
        int best = 0;
        for (int i = 0; i < WAYS; i++) {
            float all = 0;
            for (int j = -3; j <= 3; j++) all += far[Math.floorMod(i + j, WAYS)] * (4 - Math.abs(j));
            if (all <= most) continue;
            most = all;
            best = i;
        }
        return 360F * best / WAYS;
    }

    private float free(Vector3f from, float yaw) {
        float dx = -(float) Math.sin(Math.toRadians(yaw)), dz = (float) Math.cos(Math.toRadians(yaw));
        for (float far = 0.5F; far < FAR; far += 0.5F) {
            int x = (int) Math.floor(from.x + dx * far), y = (int) Math.floor(from.y + EYE), z = (int) Math.floor(from.z + dz * far);
            // There's less to see where the known world ends.
            if (!known(x, z)) return far * 0.6F;
            BlockState state = at(x, y, z);
            if (state == null || Plot.stands(state) > 0) return far;
        }
        return FAR;
    }

    /** What a ray hits first that isn't just a plant, or null for the sky. */
    @Nullable Vector3f hit(Vector3f from, Vector3f way, float most) {
        int x = (int) Math.floor(from.x), y = (int) Math.floor(from.y), z = (int) Math.floor(from.z);
        int sx = way.x < 0 ? -1 : 1, sy = way.y < 0 ? -1 : 1, sz = way.z < 0 ? -1 : 1;
        float ex = Math.abs(1 / way.x), ey = Math.abs(1 / way.y), ez = Math.abs(1 / way.z);
        float nx = (sx > 0 ? x + 1 - from.x : from.x - x) * ex, ny = (sy > 0 ? y + 1 - from.y : from.y - y) * ey, nz = (sz > 0 ? z + 1 - from.z : from.z - z) * ez, at = 0;
        while (at < most) {
            if (nx <= ny && nx <= nz) {
                at = nx;
                nx += ex;
                x += sx;
            } else if (ny <= nz) {
                at = ny;
                ny += ey;
                y += sy;
            } else {
                at = nz;
                nz += ez;
                z += sz;
            }
            if (!known(x, z)) return null;
            BlockState state = at(x, y, z);
            if (state == null || Plot.stands(state) > 0 || !state.getFluidState().isEmpty()) return new Vector3f(way).mul(at).add(from);
        }
        return null;
    }
}
