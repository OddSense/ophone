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
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.EmptyBlockView;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** What blocks look like on the map: their own textures from above and from the south, made as small as two by two pixels. So it follows the resource pack. */
final class Looks {
    enum Kind {
        NOTHING, SOLID,
        /** Lies flat on what's below, like a carpet. */
        THIN,
        /** Stands on what's below without filling the block, like a flower. */
        PLANT,
        WATER
    }

    /** One texture: its four parts from the top left, and which of the block's own colors goes on it, or -1. */
    private record Layer(int[] parts, int tint) {
    }

    record Look(Kind kind, boolean shades, int glow, List<Layer> top, List<Layer> south) {
    }

    private static final Look NOTHING = new Look(Kind.NOTHING, false, 0, List.of(), List.of());
    private static final Identifier WATER = Identifier.ofVanilla("block/water_still"), LAVA = Identifier.ofVanilla("block/lava_still");

    private final Map<BlockState, Look> looks = new IdentityHashMap<>();
    private final Map<Identifier, int[]> pictures = new HashMap<>();
    private @Nullable BlockStateModel known;

    /** Another resource pack has other textures. */
    void check() {
        BlockStateModel now = MinecraftClient.getInstance().getBlockRenderManager().getModel(Blocks.STONE.getDefaultState());
        if (now == known) return;
        known = now;
        looks.clear();
        pictures.clear();
    }

    Look of(BlockState state) {
        if (state.isAir()) return NOTHING;
        Look look = looks.get(state);
        if (look == null) looks.put(state, look = make(state));
        return look;
    }

    private Look make(BlockState state) {
        var fluid = state.getFluidState();
        boolean stands = !state.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN, ShapeContext.absent()).isEmpty();
        int glow = state.getLuminance();
        if (!fluid.isEmpty() && !stands) {
            boolean water = fluid.isIn(FluidTags.WATER);
            List<Layer> one = List.of(new Layer(picture(water ? WATER : LAVA), -1));
            return new Look(water ? Kind.WATER : Kind.SOLID, false, water ? glow : 15, one, one);
        }
        boolean snow = state.getBlock() instanceof SnowBlock;
        if (state.getRenderType() == BlockRenderType.INVISIBLE && state.getMapColor(EmptyBlockView.INSTANCE, BlockPos.ORIGIN) == MapColor.CLEAR || state.isReplaceable() && !snow) return NOTHING;
        VoxelShape shape = state.getOutlineShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN, ShapeContext.absent());
        double high = shape.isEmpty() ? 1 : shape.getMax(Direction.Axis.Y);
        Kind kind = high <= 0.26 ? Kind.THIN : stands ? Kind.SOLID : Kind.PLANT;
        return new Look(kind, kind == Kind.SOLID && (state.isOpaque() || state.getBlock() instanceof LeavesBlock), glow, side(state, Direction.UP), side(state, Direction.SOUTH));
    }

    // ---------------------------------------------------------------- from the game's models

    private List<Layer> side(BlockState state, Direction side) {
        List<Layer> layers = new ArrayList<>();
        BlockStateModel model = MinecraftClient.getInstance().getBlockRenderManager().getModel(state);
        List<BakedQuad> facing = new ArrayList<>(), all = new ArrayList<>();
        for (BlockModelPart part : model.getParts(Random.create(42))) {
            for (Direction one : Direction.values()) all.addAll(part.getQuads(one));
            all.addAll(part.getQuads(null));
        }
        for (BakedQuad quad : all) if (quad.face() == side) facing.add(quad);
        boolean up = side == Direction.UP;
        // The ones that are farthest out are on top.
        facing.sort(Comparator.comparingDouble(quad -> up ? quad.position0().y() : quad.position0().z()));
        for (BakedQuad quad : facing) {
            int[] picture = picture(quad.sprite().getContents().getId()), parts = new int[4];
            boolean any = false;
            for (int i = 0; i < 4; i++) {
                if (!covers(quad, up, 0.25F + 0.5F * (i & 1), up ? 0.25F + 0.5F * (i >> 1) : 0.75F - 0.5F * (i >> 1))) continue;
                parts[i] = picture[i];
                any = true;
            }
            if (any) layers.add(new Layer(parts, quad.tintIndex()));
        }
        // Flowers have no side that faces anywhere.
        if (layers.isEmpty()) for (BakedQuad quad : all) if (layers.isEmpty()) layers.add(new Layer(even(picture(quad.sprite().getContents().getId())), quad.tintIndex()));
        if (layers.isEmpty()) {
            // Beds and chests aren't made of models.
            MapColor color = state.getMapColor(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
            if (color == MapColor.CLEAR) layers.add(new Layer(picture(model.particleSprite().getContents().getId()), -1));
            else layers.add(new Layer(even(new int[]{0xFF000000 | color.color, 0, 0, 0}), -1));
        }
        return layers;
    }

    private static boolean covers(BakedQuad quad, boolean up, float a, float b) {
        float left = 9, right = -9, low = 9, high = -9;
        for (int i = 0; i < 4; i++) {
            Vector3fc at = quad.getPosition(i);
            float other = up ? at.z() : at.y();
            left = Math.min(left, at.x());
            right = Math.max(right, at.x());
            low = Math.min(low, other);
            high = Math.max(high, other);
        }
        return a > left && a < right && b > low && b < high;
    }

    /** The same everywhere, from all that can be seen of it. */
    private static int[] even(int[] parts) {
        int one = mean(parts) | 0xFF000000;
        return new int[]{one, one, one, one};
    }

    /** Weighed by how much of each can be seen. */
    private static int mean(int[] parts) {
        int alpha = 0, red = 0, green = 0, blue = 0;
        for (int one : parts) {
            int a = one >>> 24;
            alpha += a;
            red += (one >> 16 & 255) * a;
            green += (one >> 8 & 255) * a;
            blue += (one & 255) * a;
        }
        return alpha == 0 ? 0 : alpha / parts.length << 24 | red / alpha << 16 | green / alpha << 8 | blue / alpha;
    }

    /** The four parts of a texture, where how see-through each one is says how much of it isn't empty. */
    private int[] picture(Identifier id) {
        return pictures.computeIfAbsent(id, one -> {
            int[] parts = new int[4];
            var resource = MinecraftClient.getInstance().getResourceManager().getResource(one.withPath(path -> "textures/" + path + ".png"));
            if (resource.isEmpty()) return parts;
            try (var in = resource.get().getInputStream(); NativeImage image = NativeImage.read(in)) {
                // Moving ones have their pictures below each other.
                int size = Math.min(image.getWidth(), image.getHeight()), half = Math.max(1, size / 2), step = Math.max(1, half / 16);
                for (int i = 0; i < 4; i++) {
                    long alpha = 0, red = 0, green = 0, blue = 0, count = 0;
                    for (int y = 0; y < half; y += step) {
                        for (int x = 0; x < half; x += step) {
                            int color = image.getColorArgb(Math.min(size - 1, x + (i & 1) * half), Math.min(size - 1, y + (i >> 1) * half)), a = color >>> 24;
                            count++;
                            alpha += a;
                            red += (long) (color >> 16 & 255) * a;
                            green += (long) (color >> 8 & 255) * a;
                            blue += (long) (color & 255) * a;
                        }
                    }
                    if (alpha > 0) parts[i] = (int) (alpha / count) << 24 | (int) (red / alpha) << 16 | (int) (green / alpha) << 8 | (int) (blue / alpha);
                }
            } catch (IOException e) {
                OPhone.LOG.warn("oPhone couldn't read a block's texture for the map", e);
            }
            return parts;
        });
    }

    // ---------------------------------------------------------------- with the colors of the place

    private static final int GLASS = 0xFFC4DCE4;

    /** The four parts of a block as it looks there. */
    void colors(BlockState state, Look look, boolean top, ClientWorld world, BlockPos at, int[] to) {
        java.util.Arrays.fill(to, 0);
        for (Layer layer : top ? look.top : look.south) {
            // Close shades count as the same, or every block next to another biome would have its own.
            int tint = layer.tint < 0 ? -1 : MinecraftClient.getInstance().getBlockColors().getColor(state, world, at, layer.tint);
            if (tint != -1) tint = tint & 0xF8F8F8 | 0x040404;
            for (int i = 0; i < 4; i++) {
                int color = layer.parts[i], alpha = color >>> 24;
                if (alpha == 0) continue;
                if (tint != -1) color = color & 0xFF000000 | times(color >> 16, tint >> 16) << 16 | times(color >> 8, tint >> 8) << 8 | times(color, tint);
                int below = to[i], had = below >>> 24;
                to[i] = Canvas.mix(had == 0 ? color : below, color, had == 0 ? 1 : alpha / 255F) & 0xFFFFFF | Math.min(255, had + alpha) << 24;
            }
        }
        int mean = mean(to);
        for (int i = 0; i < 4; i++) {
            int alpha = to[i] >>> 24;
            if (alpha == 0) to[i] = mean;
            // The holes between leaves are dark, and the ones in glass aren't.
            alpha = to[i] >>> 24;
            if (alpha < 250 && look.kind == Kind.SOLID) to[i] = Canvas.mix(look.shades ? Canvas.mix(to[i], 0xFF000000, 0.45F) : GLASS, to[i], alpha / 255F);
            to[i] |= 0xFF000000;
        }
    }

    private static int times(int a, int b) {
        return (a & 255) * (b & 255) / 255;
    }

    /** Water with what's on the ground below it, which can be seen less the deeper it is. */
    void water(ClientWorld world, BlockPos at, int[] ground, int deep, int[] to) {
        int tint = net.minecraft.client.color.world.BiomeColors.getWaterColor(world, at) & 0xF8F8F8 | 0x040404;
        int[] picture = picture(WATER);
        float hides = 0.5F + 0.45F * (1 - (float) Math.exp(-deep / 4.5F));
        for (int i = 0; i < 4; i++) {
            int color = 0xFF000000 | Math.min(255, times(picture[i] >> 16, tint >> 16) * 5 / 4) << 16 | Math.min(255, times(picture[i] >> 8, tint >> 8) * 5 / 4) << 8 | Math.min(255, times(picture[i], tint) * 5 / 4);
            to[i] = Canvas.mix(ground[i], color, hides) | 0xFF000000;
        }
    }
}
