package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The pictures of the map. From far away there's one for each piece of it, with two by two pixels for every block. The closer it is, the fewer blocks are on
 * each picture, until every block has as many pixels as its own texture does. Only those on the screen are ever made, in the background, and the
 * ones nobody has looked at for a while are given up again.
 */
final class Tiles {
    /** How many pixels each side of a picture has, and at how many levels that's from 2 pixels for a block up to 16. */
    private static final int WIDE = 512, FINEST = 3;
    /** How many pictures there are at once, and how many of them are made at the same time. */
    private static final int KEPT = 90, BUSY = 3;
    /** The least time between two pictures of the same place, how long one takes to come in, and how long it's kept, in milliseconds. */
    private static final int SLOWLY = 900, COMES = 220, FORGETS = 20_000;
    /** The ones from far away are also there in smaller. */
    private static final int SMALLER = 4;

    /**
     * Part of the map.
     *
     * @param glow what's lit in it at night
     * @param in   how far it has come in, from 0 to 1
     * @param x    where it starts, in places, and how many places that is
     * @param u    where that is in the picture, and how much of it
     */
    record Part(GpuTextureView day, @Nullable GpuTextureView glow, float in, double x, double v, double size, float u, float uv, float uSize) {
    }

    private static final class Tile {
        private final Atlas.Region region;
        /** How close it is, and which one of the piece it is. */
        private final int level, x, v;
        private @Nullable GpuTexture texture, glow;
        private @Nullable GpuTextureView view, glowView;
        private boolean busy;
        private int stamp = -1;
        private @Nullable Coast coast;
        private long used, drawn = -SLOWLY, came;

        private Tile(Atlas.Region region, int level, int x, int v) {
            this.region = region;
            this.level = level;
            this.x = x;
            this.v = v;
        }

        /** How many places each side of it has. */
        private int size() {
            return Atlas.SIZE >> level;
        }

        private float in(long now) {
            return view == null ? 0 : Math.min(1, (now - came) / (float) COMES);
        }
    }

    private record Key(int region, int regionV, int level, int x, int v) {
    }

    private record Wish(Tile tile, double far) {
    }

    private record Painted(Tile tile, List<NativeImage> day, @Nullable List<NativeImage> glow) {
    }

    private final Atlas atlas;
    private final Map<Key, Tile> tiles = new HashMap<>();
    private final ConcurrentLinkedQueue<Painted> painted = new ConcurrentLinkedQueue<>();
    /** How many are being made right now. */
    int busy;

    Tiles(Atlas atlas) {
        this.atlas = atlas;
    }

    // ---------------------------------------------------------------- what's on the screen

    /** @param pixels how many pixels of the screen a block is wide */
    private static int level(float pixels) {
        int level = 0;
        // A few more than are needed, as it's seen a little from the side, where they're closer together.
        while (level < FINEST && (2 << level) < pixels) level++;
        return level;
    }

    /** Everything between two places, the ones at the back first. What isn't there yet is shown as well as it can be until then. */
    List<Part> parts(double fromX, double fromV, double toX, double toV, float pixels) {
        long now = Util.getMeasuringTimeMs();
        for (Painted done; (done = painted.poll()) != null; ) upload(done, now);
        int level = level(pixels), size = Atlas.SIZE >> level;
        List<Part> parts = new ArrayList<>();
        List<Wish> wishes = new ArrayList<>();
        for (int tv = (int) Math.floor(fromV / size); tv <= Math.floor(toV / size); tv++) {
            for (int tx = (int) Math.floor(fromX / size); tx <= Math.floor(toX / size); tx++) {
                Atlas.Region region = atlas.region(tx >> level, tv >> level);
                if (region == null || !region.loaded || !region.anything(tx * size, tv * size, size)) continue;
                int x = tx & (1 << level) - 1, v = tv & (1 << level) - 1;
                Tile tile = tile(region, level, x, v, now);
                double far = Math.hypot((tx + 0.5) * size - (fromX + toX) / 2, (tv + 0.5) * size - (fromV + toV) / 2);
                if (wants(tile, now)) wishes.add(new Wish(tile, tile.view == null ? far : far + 1e6));
                float in = tile.in(now);
                if (in < 1) instead(parts, wishes, region, level, x, v, far, now);
                if (in > 0) parts.add(part(tile, in, tx * size, tv * size, size));
            }
        }
        wishes.sort(Comparator.comparingDouble(Wish::far));
        for (Wish wish : wishes) {
            if (busy >= BUSY) break;
            if (!wish.tile.busy) paint(wish.tile, now);
        }
        return parts;
    }

    /** What's shown until the picture is there: the four smaller ones of the same place, or else one of a larger place. */
    private void instead(List<Part> parts, List<Wish> wishes, Atlas.Region region, int level, int x, int v, double far, long now) {
        if (level > 0) {
            Tile whole = tile(region, 0, 0, 0, now);
            // It's the one that has all of them in it, so it comes first.
            if (whole.view == null && wants(whole, now)) wishes.add(new Wish(whole, far - 1e6));
        }
        int size = Atlas.SIZE >> level, left = region.x * Atlas.SIZE + x * size, top = region.v * Atlas.SIZE + v * size;
        if (level < FINEST) {
            Tile[] four = new Tile[4];
            boolean all = true;
            for (int i = 0; i < 4; i++) {
                four[i] = tiles.get(new Key(region.x, region.v, level + 1, x * 2 + (i & 1), v * 2 + (i >> 1)));
                all &= four[i] != null && four[i].view != null;
            }
            if (all) {
                for (int i = 0; i < 4; i++) {
                    four[i].used = now;
                    parts.add(part(four[i], 1, left + (i & 1) * size / 2, top + (i >> 1) * size / 2, size / 2));
                }
                return;
            }
        }
        for (int up = level - 1; up >= 0; up--) {
            int by = level - up;
            Tile tile = tiles.get(new Key(region.x, region.v, up, x >> by, v >> by));
            if (tile == null || tile.view == null) continue;
            tile.used = now;
            float part = 1F / (1 << by);
            parts.add(new Part(tile.view, tile.glowView, tile.in(now), left, top, size, (x & (1 << by) - 1) * part, (v & (1 << by) - 1) * part, part));
            return;
        }
    }

    private static Part part(Tile tile, float in, double x, double v, double size) {
        return new Part(tile.view, tile.glowView, in, x, v, size, 0, 0, 1);
    }

    private Tile tile(Atlas.Region region, int level, int x, int v, long now) {
        Key key = new Key(region.x, region.v, level, x, v);
        Tile tile = tiles.get(key);
        // The piece it's from can have been given up and read again since.
        if (tile != null && tile.region != region) {
            forget(tile);
            tile = null;
        }
        if (tile == null) tiles.put(key, tile = new Tile(region, level, x, v));
        tile.used = now;
        return tile;
    }

    /** Whether there's something else to be seen on it by now. */
    private boolean wants(Tile tile, long now) {
        if (tile.busy || now - tile.drawn < SLOWLY) return false;
        Coast coast = atlas.coast(tile.region);
        if (tile.coast != coast) {
            if (tile.coast == null || !coast.same(tile.coast, tile.x * tile.size(), tile.v * tile.size(), tile.size())) return true;
            tile.coast = coast;
        }
        return tile.stamp != tile.region.stamp(tile.x * tile.size(), tile.v * tile.size(), tile.size());
    }

    private void paint(Tile tile, long now) {
        tile.busy = true;
        tile.drawn = now;
        tile.coast = atlas.coast(tile.region);
        tile.stamp = tile.region.stamp(tile.x * tile.size(), tile.v * tile.size(), tile.size());
        busy++;
        Painter painter = new Painter(atlas, tile.region, tile.coast, tile.x * tile.size(), tile.v * tile.size(), tile.size(), WIDE);
        atlas.work.execute(() -> {
            try {
                painter.paint();
            } catch (RuntimeException e) {
                OPhone.LOG.warn("oPhone couldn't draw a piece of the map", e);
            }
            painted.add(new Painted(tile, sizes(painter.day, tile.level), painter.glow == null ? null : sizes(painter.glow, tile.level)));
        });
    }

    private static List<NativeImage> sizes(NativeImage first, int level) {
        List<NativeImage> all = new ArrayList<>(List.of(first));
        while (all.size() < smaller(level)) all.add(Art.half(all.getLast()));
        return all;
    }

    private static int smaller(int level) {
        return level == 0 ? SMALLER : 1;
    }

    // ---------------------------------------------------------------- on the graphics chip

    private void upload(Painted done, long now) {
        Tile tile = done.tile;
        tile.busy = false;
        busy--;
        // It was given up in the meantime.
        if (tiles.get(new Key(tile.region.x, tile.region.v, tile.level, tile.x, tile.v)) == tile) {
            if (tile.texture == null) {
                tile.texture = texture(tile.level);
                tile.view = RenderSystem.getDevice().createTextureView(tile.texture);
                tile.came = now;
            }
            write(tile.texture, done.day);
            if (done.glow != null) {
                if (tile.glow == null) {
                    tile.glow = texture(tile.level);
                    tile.glowView = RenderSystem.getDevice().createTextureView(tile.glow);
                }
                write(tile.glow, done.glow);
            } else if (tile.glow != null) {
                // The last lamp is gone.
                close(tile.glowView, tile.glow);
                tile.glow = null;
                tile.glowView = null;
            }
        }
        done.day.forEach(NativeImage::close);
        if (done.glow != null) done.glow.forEach(NativeImage::close);
    }

    private static GpuTexture texture(int level) {
        return RenderSystem.getDevice().createTexture("oPhone map", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, TextureFormat.RGBA8, WIDE, WIDE, 1, smaller(level));
    }

    private static void write(GpuTexture texture, List<NativeImage> sizes) {
        for (int i = 0; i < sizes.size(); i++) RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, sizes.get(i), i, 0, 0, 0, WIDE >> i, WIDE >> i, 0, 0);
    }

    /** Gives up what nobody looks at. */
    void tidy() {
        long now = Util.getMeasuringTimeMs();
        List<Tile> old = new ArrayList<>(tiles.values());
        old.removeIf(tile -> tile.busy || now - tile.used < 1000);
        old.sort(Comparator.comparingLong(tile -> tile.used));
        int over = tiles.size() - KEPT;
        for (Tile tile : old) if (over-- > 0 || now - tile.used > FORGETS) drop(tile);
    }

    void forget(Atlas.Region region) {
        for (Iterator<Tile> all = tiles.values().iterator(); all.hasNext(); ) {
            Tile tile = all.next();
            if (tile.region != region) continue;
            forget(tile);
            all.remove();
        }
    }

    private void drop(Tile tile) {
        forget(tile);
        tiles.remove(new Key(tile.region.x, tile.region.v, tile.level, tile.x, tile.v));
    }

    private static void forget(Tile tile) {
        close(tile.view, tile.glowView, tile.texture, tile.glow);
        tile.view = tile.glowView = null;
        tile.texture = tile.glow = null;
    }

    private static void close(@Nullable AutoCloseable... all) {
        for (AutoCloseable one : all) {
            try {
                if (one != null) one.close();
            } catch (Exception e) {
                OPhone.LOG.warn("oPhone couldn't give up a piece of the map", e);
            }
        }
    }
}
