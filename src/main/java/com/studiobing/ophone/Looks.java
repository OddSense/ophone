package com.studiobing.ophone;

import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.MapColor;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.SnowBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.BlockModelPart;
import net.minecraft.client.render.model.BlockStateModel;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.Vector2f;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.EmptyBlockView;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What blocks look like on the map: the game's own models with their own textures, seen from the south and from above. So a fence is a fence, every block is
 * turned the way it is in the world, and all of it follows the resource pack. Used by the game and by what draws the map in the background.
 */
final class Looks {
    enum Kind {
        NOTHING, SOLID,
        /** Lies flat on what's below, like a carpet. */
        THIN,
        /** Stands on what's below without filling the block, like a flower. */
        PLANT,
        WATER
    }

    /** How many pixels each side of a place has, which is as many as the game's textures have. */
    static final int FINE = 16;
    private static final int ALL = FINE * FINE;

    /**
     * Half of a block. From here the upper half is its top and the lower one its south side, unless it doesn't fill the whole block.
     *
     * @param tints  which of the look's colors goes on each pixel, or -1
     * @param full   whether nothing behind it can be seen
     * @param covers how much of it isn't empty
     */
    record Half(int[] colors, byte[] tints, boolean full, float covers) {
    }

    /**
     * @param shades whether it's big enough to take the light from what's next to it
     * @param tints  which of the block's own colors are on it
     * @param halves the upper and the lower one of each of its models
     * @param ways   which of those it is, or null if there's only one
     */
    record Look(Kind kind, boolean shades, int glow, int[] tints, Half[][] halves, @Nullable Map<List<BlockModelPart>, Integer> ways) {
    }

    private static final Half EMPTY = new Half(new int[ALL], new byte[ALL], false, 0);
    private static final Look NOTHING = new Look(Kind.NOTHING, false, 0, new int[0], new Half[][]{{EMPTY, EMPTY}}, null);
    private static final Identifier WATER = Identifier.ofVanilla("block/water_still"), LAVA = Identifier.ofVanilla("block/lava_still");
    /** The sides are this much darker than what's on top. */
    private static final float SOUTH = 0.755F, ACROSS = 0.87F;
    private static final int WAYS = 64, PICTURES = 20_000;

    private final Map<BlockState, Look> looks = new ConcurrentHashMap<>();
    private final Map<Identifier, int[]> textures = new ConcurrentHashMap<>();
    private final Map<Face, int[][]> pictures = new ConcurrentHashMap<>();
    final Furniture furniture = new Furniture();
    /** Goes up whenever the textures are other ones than before. */
    int version;
    private @Nullable BlockStateModel known;
    private final Random random = Random.create();

    /** @return whether everything looks different now, as another resource pack has other textures */
    boolean check() {
        BlockStateModel now = MinecraftClient.getInstance().getBlockRenderManager().getModel(Blocks.STONE.getDefaultState());
        if (now == known) return false;
        known = now;
        looks.clear();
        textures.clear();
        pictures.clear();
        furniture.clear();
        version++;
        return true;
    }

    Look of(BlockState state) {
        if (state.isAir()) return NOTHING;
        Look look = looks.get(state);
        if (look == null) looks.put(state, look = make(state));
        return look;
    }

    /** Which of its models a block has there. It's the same one that the game itself picks. */
    int way(BlockState state, Look look, BlockPos at) {
        if (look.ways == null) return 0;
        random.setSeed(state.getRenderingSeed(at));
        return look.ways.getOrDefault(MinecraftClient.getInstance().getBlockRenderManager().getModel(state).getParts(random), 0);
    }

    private Look make(BlockState state) {
        var fluid = state.getFluidState();
        boolean stands = !state.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN, ShapeContext.absent()).isEmpty();
        int glow = state.getLuminance();
        if (!fluid.isEmpty() && !stands) {
            if (fluid.isIn(FluidTags.WATER)) return new Look(Kind.WATER, false, glow, new int[0], NOTHING.halves, null);
            Pen pen = new Pen();
            pen.box(new Box(0, 0, 0, 1, 1, 1), texture(LAVA));
            return new Look(Kind.SOLID, false, 15, new int[0], new Half[][]{pen.halves(false)}, null);
        }
        boolean snow = state.getBlock() instanceof SnowBlock;
        if (state.getRenderType() == BlockRenderType.INVISIBLE && state.getMapColor(EmptyBlockView.INSTANCE, BlockPos.ORIGIN) == MapColor.CLEAR || state.isReplaceable() && !snow) return NOTHING;
        VoxelShape shape = state.getOutlineShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN, ShapeContext.absent());
        double high = shape.isEmpty() ? 1 : shape.getMax(Direction.Axis.Y);
        Kind kind = high <= 0.26 ? Kind.THIN : stands ? Kind.SOLID : Kind.PLANT;
        boolean leaves = state.getBlock() instanceof LeavesBlock;

        BlockStateModel model = MinecraftClient.getInstance().getBlockRenderManager().getModel(state);
        Map<List<BlockModelPart>, Integer> ways = new HashMap<>();
        List<List<BlockModelPart>> all = new ArrayList<>();
        Random dice = Random.create();
        // Always in the same order, as that's what's saved.
        for (int i = 0; i < 240 && all.size() < WAYS; i++) {
            dice.setSeed(i * 0x9E3779B97F4A7C15L);
            List<BlockModelPart> parts = model.getParts(dice);
            if (ways.putIfAbsent(parts, all.size()) == null) all.add(parts);
        }
        TreeSet<Integer> tints = new TreeSet<>();
        for (List<BlockModelPart> parts : all) for (BakedQuad quad : quads(parts)) if (quad.tintIndex() >= 0) tints.add(quad.tintIndex());
        int[] own = tints.stream().mapToInt(Integer::intValue).limit(8).toArray();
        Half[][] halves = new Half[all.size()][];
        for (int i = 0; i < halves.length; i++) {
            Pen pen = new Pen();
            List<BakedQuad> quads = quads(all.get(i));
            // The ones in front come last.
            quads.sort(Comparator.comparingDouble(quad -> {
                double near = 0;
                for (int j = 0; j < 4; j++) near += quad.getPosition(j).y() + quad.getPosition(j).z();
                return near;
            }));
            for (BakedQuad quad : quads) pen.quad(quad, Arrays.binarySearch(own, quad.tintIndex()));
            if (pen.empty()) bare(pen, state, model, shape);
            halves[i] = pen.halves(leaves);
        }
        // A fence lets most of the light by, so there's no shadow as wide as a block around it.
        boolean wide = halves[0][0].covers() + halves[0][1].covers() > 1.2F;
        return new Look(kind, kind == Kind.SOLID && wide && (state.isOpaque() || leaves), glow, own, halves, all.size() > 1 ? ways : null);
    }

    private static List<BakedQuad> quads(List<BlockModelPart> parts) {
        List<BakedQuad> all = new ArrayList<>();
        for (BlockModelPart part : parts) {
            all.addAll(part.getQuads(null));
            for (Direction one : Direction.values()) all.addAll(part.getQuads(one));
        }
        return all;
    }

    /** Beds and chests aren't made of models, so it's the boxes they're made of. */
    private void bare(Pen pen, BlockState state, BlockStateModel model, VoxelShape shape) {
        MapColor color = state.getMapColor(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
        int[] texture = color == MapColor.CLEAR ? texture(model.particleSprite().getContents().getId()) : new int[ALL];
        if (color != MapColor.CLEAR) Arrays.fill(texture, 0xFF000000 | color.color);
        List<Box> boxes = new ArrayList<>(shape.isEmpty() ? List.of(new Box(0, 0, 0, 1, 1, 1)) : shape.getBoundingBoxes());
        boxes.sort(Comparator.comparingDouble(box -> box.maxY + box.maxZ));
        for (Box box : boxes) pen.box(box, texture);
    }

    // ---------------------------------------------------------------- drawing a model

    /** Draws one block, a place wide and two places high. */
    private final class Pen {
        private final int[] colors = new int[ALL * 2], last = new int[ALL * 2];
        private final byte[] tints = new byte[ALL * 2];
        /** How near everything is that's been drawn. */
        private final float[] near = new float[ALL * 2];
        private int count;

        private Pen() {
            Arrays.fill(near, -99);
            Arrays.fill(tints, (byte) -1);
        }

        private boolean empty() {
            for (int color : colors) if (color != 0) return false;
            return true;
        }

        private void quad(BakedQuad quad, int tint) {
            Vector3f way = new Vector3f(quad.getPosition(1)).sub(quad.getPosition(0)).cross(new Vector3f(quad.getPosition(2)).sub(quad.getPosition(0)));
            // Nobody sees it from here.
            if (way.y + way.z < 1e-4F) return;
            way.normalize();
            float light = quad.shade() ? way.y * way.y + way.z * way.z * SOUTH + way.x * way.x * ACROSS : 1;
            Sprite sprite = quad.sprite();
            int[] texture = texture(sprite.getContents().getId());
            float[] x = new float[4], y = new float[4], z = new float[4], u = new float[4], v = new float[4];
            for (int i = 0; i < 4; i++) {
                var at = quad.getPosition(i);
                x[i] = at.x() * FINE;
                y[i] = (at.z() - at.y() + 1) * FINE;
                z[i] = at.y() + at.z();
                u[i] = (Vector2f.getX(quad.getTexcoords(i)) - sprite.getMinU()) / (sprite.getMaxU() - sprite.getMinU()) * FINE;
                v[i] = (Vector2f.getY(quad.getTexcoords(i)) - sprite.getMinV()) / (sprite.getMaxV() - sprite.getMinV()) * FINE;
            }
            count++;
            half(x, y, z, u, v, 1, 2, texture, light, tint);
            half(x, y, z, u, v, 2, 3, texture, light, tint);
        }

        /** The top and the south side of a box, a little darker around the edge, so it's one. */
        private void box(Box box, int[] texture) {
            float x1 = (float) box.minX * FINE, x2 = (float) box.maxX * FINE;
            float top = (float) (box.minZ - box.maxY + 1) * FINE, edge = (float) (box.maxZ - box.maxY + 1) * FINE, end = (float) (box.maxZ - box.minY + 1) * FINE;
            for (int j = Math.max(0, Math.round(top)); j < Math.min(FINE * 2, Math.round(end)); j++) {
                for (int i = Math.max(0, Math.round(x1)); i < Math.min(FINE, Math.round(x2)); i++) {
                    boolean side = j >= Math.round(edge), line = x2 - x1 < 15.5F && (i < x1 + 1 || i >= x2 - 1 || j < top + 1 || j >= end - 1);
                    int at = j * FINE + i;
                    colors[at] = dim(texture[(j & 15) * FINE + i], (side ? SOUTH : 1) * (line ? 0.72F : 1));
                    tints[at] = -1;
                }
            }
        }

        /** One of the two triangles. */
        private void half(float[] x, float[] y, float[] z, float[] u, float[] v, int b, int c, int[] texture, float light, int tint) {
            float all = (x[b] - x[0]) * (y[c] - y[0]) - (x[c] - x[0]) * (y[b] - y[0]);
            if (Math.abs(all) < 1e-4F) return;
            int left = Math.max(0, (int) Math.floor(Math.min(x[0], Math.min(x[b], x[c])))), right = Math.min(FINE, (int) Math.ceil(Math.max(x[0], Math.max(x[b], x[c]))));
            int top = Math.max(0, (int) Math.floor(Math.min(y[0], Math.min(y[b], y[c])))), bottom = Math.min(FINE * 2, (int) Math.ceil(Math.max(y[0], Math.max(y[b], y[c]))));
            for (int j = top; j < bottom; j++) {
                for (int i = left; i < right; i++) {
                    float px = i + 0.5F - x[0], py = j + 0.5F - y[0];
                    float second = (px * (y[c] - y[0]) - (x[c] - x[0]) * py) / all, third = ((x[b] - x[0]) * py - px * (y[b] - y[0])) / all, first = 1 - second - third;
                    int at = j * FINE + i;
                    if (first < -1e-4F || second < -1e-4F || third < -1e-4F || last[at] == count) continue;
                    float far = z[0] * first + z[b] * second + z[c] * third;
                    if (far < near[at] - 1e-3F) continue;
                    int tu = Math.clamp((int) Math.floor(u[0] * first + u[b] * second + u[c] * third), 0, FINE - 1), tv = Math.clamp((int) Math.floor(v[0] * first + v[b] * second + v[c] * third), 0, FINE - 1);
                    int color = texture[tv * FINE + tu], alpha = color >>> 24, had = colors[at] >>> 24;
                    last[at] = count;
                    if (alpha == 0) continue;
                    color = dim(color, light);
                    near[at] = far;
                    if (alpha >= had / 2) tints[at] = (byte) tint;
                    if (alpha == 255 || had == 0) {
                        colors[at] = color;
                        continue;
                    }
                    int together = alpha + had * (255 - alpha) / 255;
                    colors[at] = Canvas.mix(colors[at] | 0xFF000000, color | 0xFF000000, alpha / (float) together) & 0xFFFFFF | together << 24;
                }
            }
        }

        /** @param dense whether the holes in it are only dark, like the ones between leaves */
        private Half[] halves(boolean dense) {
            if (dense) {
                int mean = mean(colors, 0, colors.length);
                byte tint = -1;
                for (byte one : tints) if (one >= 0) tint = one;
                for (int i = 0; i < colors.length; i++) {
                    if (colors[i] >>> 24 >= 250) continue;
                    colors[i] = dim(mean, i < ALL ? 0.5F : 0.5F * SOUTH) | 0xFF000000;
                    tints[i] = tint;
                }
            }
            return new Half[]{one(0), one(ALL)};
        }

        private Half one(int from) {
            int[] own = Arrays.copyOfRange(colors, from, from + ALL);
            boolean full = true;
            float covers = 0;
            for (int color : own) {
                full &= color >>> 24 >= 250;
                covers += color >>> 24;
            }
            return covers == 0 ? EMPTY : new Half(own, Arrays.copyOfRange(tints, from, from + ALL), full, covers / 255 / ALL);
        }
    }

    private static int dim(int color, float light) {
        return color & 0xFF000000 | Math.round((color >> 16 & 255) * light) << 16 | Math.round((color >> 8 & 255) * light) << 8 | Math.round((color & 255) * light);
    }

    /** Weighed by how much of each can be seen. */
    private static int mean(int[] colors, int from, int to) {
        long alpha = 0, red = 0, green = 0, blue = 0;
        for (int i = from; i < to; i++) {
            int one = colors[i], a = one >>> 24;
            alpha += a;
            red += (long) (one >> 16 & 255) * a;
            green += (long) (one >> 8 & 255) * a;
            blue += (long) (one & 255) * a;
        }
        return alpha == 0 ? 0 : (int) (alpha / (to - from)) << 24 | (int) (red / alpha) << 16 | (int) (green / alpha) << 8 | (int) (blue / alpha);
    }

    /** The color of all of a texture together, without what's see-through in it. */
    int mean(Identifier id) {
        int[] pixels = texture(id);
        return mean(pixels, 0, pixels.length) & 0xFFFFFF;
    }

    /** A texture with 16 by 16 pixels, whatever it has in the resource pack. */
    int[] texture(Identifier id) {
        int[] had = textures.get(id);
        if (had != null) return had;
        int[] pixels = new int[ALL];
        var resource = MinecraftClient.getInstance().getResourceManager().getResource(id.withPath(path -> "textures/" + path + ".png"));
        if (resource.isPresent()) try (var in = resource.get().getInputStream(); NativeImage image = NativeImage.read(in)) {
            // Moving ones have their pictures below each other.
            int size = Math.min(image.getWidth(), image.getHeight()), step = Math.max(1, size / FINE);
            int[] part = new int[step * step];
            for (int i = 0; i < ALL; i++) {
                int x = (i % FINE) * size / FINE, y = i / FINE * size / FINE;
                for (int j = 0; j < part.length; j++) part[j] = image.getColorArgb(Math.min(size - 1, x + j % step), Math.min(size - 1, y + j / step));
                pixels[i] = mean(part, 0, part.length);
            }
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't read a block's texture for the map", e);
        }
        textures.put(id, pixels);
        return pixels;
    }

    // ---------------------------------------------------------------- what's at a place, as a picture

    /** With 16 by 16 pixels, then with 8 by 8, 4 by 4, and 2 by 2. */
    int[][] picture(Face face) {
        int[][] had = pictures.get(face);
        if (had != null) return had;
        int[][] all = new int[4][];
        all[0] = draw(face);
        for (int i = 1; i < 4; i++) all[i] = half(all[i - 1], FINE >> i);
        // Nobody has walked that far without the map forgetting the beginning of it.
        if (pictures.size() > PICTURES) pictures.clear();
        pictures.put(face, all);
        return all;
    }

    static int[] half(int[] from, int size) {
        int[] to = new int[size * size];
        for (int i = 0; i < to.length; i++) {
            int at = i / size * 2 * size * 2 + i % size * 2, a = from[at], b = from[at + 1], c = from[at + size * 2], d = from[at + size * 2 + 1];
            to[i] = 0xFF000000 | (a >> 16 & 255) + (b >> 16 & 255) + (c >> 16 & 255) + (d >> 16 & 255) + 2 >> 2 << 16 | (a >> 8 & 255) + (b >> 8 & 255) + (c >> 8 & 255) + (d >> 8 & 255) + 2 >> 2 << 8 | (a & 255) + (b & 255) + (c & 255) + (d & 255) + 2 >> 2;
        }
        return to;
    }

    private int[] draw(Face face) {
        int[] to = new int[ALL];
        int[] plain = face.plain();
        if (plain != null) {
            for (int i = 0; i < ALL; i++) to[i] = plain[(i / FINE >= FINE / 2 ? 2 : 0) + (i % FINE >= FINE / 2 ? 1 : 0)] | 0xFF000000;
            return to;
        }
        float[] red = new float[ALL], green = new float[ALL], blue = new float[ALL], clear = new float[ALL];
        Arrays.fill(clear, 1);
        for (int i = 0; i < face.count(); i++) {
            int[] tints = face.tints(i);
            int deep = face.deep(i);
            Look look = of(face.block(i));
            Half[] halves = look.halves[Math.min(face.way(i), look.halves.length - 1)];
            Half half = halves[face.lower(i) ? 1 : 0];
            int[] water = deep > 0 ? texture(WATER) : null;
            // What's below the water can be seen less the deeper it is.
            float hides = deep == 15 ? 1 : 0.5F + 0.45F * (1 - (float) Math.exp(-deep / 4.5F));
            for (int p = 0; p < ALL; p++) {
                if (clear[p] < 0.01F) continue;
                int color = water != null ? water[p] : half.colors[p], tint = water != null ? 0 : half.tints[p];
                float part = clear[p] * (water != null ? hides : (color >>> 24) / 255F);
                if (part == 0) continue;
                int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255;
                if (tint >= 0 && tint < tints.length) {
                    r = r * (tints[tint] >> 16 & 255) / 255;
                    g = g * (tints[tint] >> 8 & 255) / 255;
                    b = b * (tints[tint] & 255) / 255;
                }
                if (water != null) {
                    float light = face.lower(i) ? 1.25F * SOUTH : 1.25F;
                    r = Math.min(255, Math.round(r * light));
                    g = Math.min(255, Math.round(g * light));
                    b = Math.min(255, Math.round(b * light));
                }
                red[p] += r * part;
                green[p] += g * part;
                blue[p] += b * part;
                clear[p] -= part;
            }
        }
        float r = 0, g = 0, b = 0, all = 0;
        for (int p = 0; p < ALL; p++) {
            r += red[p];
            g += green[p];
            b += blue[p];
            all += 1 - clear[p];
        }
        // Where there's still nothing it's too dark to see what it is.
        float dark = all == 0 ? 0 : 0.5F / all;
        for (int p = 0; p < ALL; p++) {
            float rest = Math.max(0, clear[p]) * dark;
            to[p] = 0xFF000000 | Math.min(255, Math.round(red[p] + r * rest)) << 16 | Math.min(255, Math.round(green[p] + g * rest)) << 8 | Math.min(255, Math.round(blue[p] + b * rest));
        }
        return to;
    }
}
