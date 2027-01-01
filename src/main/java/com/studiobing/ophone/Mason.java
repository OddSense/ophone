package com.studiobing.ophone;

import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.MapColor;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.render.BlockRenderLayer;
import net.minecraft.client.render.BlockRenderLayers;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.BlockModelPart;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.Vector2f;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.EmptyBlockView;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Builds one remembered chunk again, out of the game's own models and with its own textures, so it follows the resource pack. The game can only do that for
 * a world that's loaded, and this is only a picture of one: there's no light in it but what {@link Daylight} works out, and nobody can change anything.
 * Everything happens in the background, and what comes out of it only has to be handed to the graphics chip.
 */
final class Mason implements BlockRenderView {
    private static final Direction[] WAYS = Direction.values();
    private static final Identifier WATER = Identifier.ofVanilla("block/water_still"), FLOW = Identifier.ofVanilla("block/water_flow"), LAVA = Identifier.ofVanilla("block/lava_still"), MAGMA = Identifier.ofVanilla("block/lava_flow");
    /** What's left of the light in a corner, for each of the blocks around it. The game's own number. */
    private static final float CORNER = 0.2F;
    private static final int WHITE = 0xFFFFFF, MIDDLE = 16;

    /** What comes out: everything that's solid or has holes in it, and then what can be seen through, like water. Either can be null. */
    record Built(@Nullable BuiltBuffer firm, @Nullable BuiltBuffer clear, BufferAllocator... memory) {
        void close() {
            if (firm != null) firm.close();
            if (clear != null) clear.close();
            for (BufferAllocator one : memory) one.close();
        }
    }

    private final Looks looks;
    private final Plot[] nine;
    private final Plot plot;
    private final int cx, cz, low;
    private final Daylight sky, lamps;
    /** From 0 at a corner of the chunk where the known world ends to 1, for its four corners. */
    private final float[] there = new float[4];
    private final BlockColors colors;
    private final Random random = Random.create();
    private final BlockPos.Mutable at = new BlockPos.Mutable();
    private final BufferAllocator firmly = new BufferAllocator(1 << 18), clearly = new BufferAllocator(1 << 14);
    private @Nullable BufferBuilder firm, clear;

    private Mason(Looks looks, Plot[] nine, int cx, int cz) {
        this.looks = looks;
        this.nine = nine;
        this.cx = cx;
        this.cz = cz;
        plot = nine[4];
        colors = MinecraftClient.getInstance().getBlockColors();
        low = plot.low - 2;
        int high = plot.high + 2;
        for (Plot one : nine) high = Math.max(high, one.high + 1);
        sky = new Daylight(low, high, this::dims).sky();
        lamps = new Daylight(low, high, this::dims);
        for (int i = 0; i < 9; i++) {
            Plot one = nine[i];
            for (int y = Math.max(low, one.low); y < one.high; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = one.at(x, y, z);
                        int bright = state == null ? 0 : state.getLuminance();
                        if (bright > 0) lamps.lamp(i % 3 * 16 + x, y, i / 3 * 16 + z, bright);
                    }
                }
            }
        }
        lamps.spread();
        for (int i = 0; i < 4; i++) {
            int x = i % 2, z = i / 2;
            there[i] = nine[z * 3 + x].known() && nine[z * 3 + x + 1].known() && nine[z * 3 + 3 + x].known() && nine[z * 3 + 4 + x].known() ? 1 : 0;
        }
    }

    /** @param nine the chunk in the middle of the eight around it */
    static Built build(Looks looks, Plot[] nine, int cx, int cz) {
        Mason mason = new Mason(looks, nine, cx, cz);
        try {
            mason.build();
            return new Built(mason.firm == null ? null : mason.firm.endNullable(), mason.clear == null ? null : mason.clear.endNullable(), mason.firmly, mason.clearly);
        } catch (RuntimeException e) {
            mason.firmly.close();
            mason.clearly.close();
            throw e;
        }
    }

    private int dims(int x, int y, int z) {
        return Plot.dims(state(x, y, z));
    }

    /** All nine are next to each other here, so the one in the middle goes from 16 to 32. */
    private @Nullable BlockState state(int x, int y, int z) {
        if ((x | z) < 0 || x >= Daylight.WIDE || z >= Daylight.WIDE) return null;
        Plot of = Daylight.of(nine, x, z);
        return of.known() ? of.at(x & 15, y, z & 15) : null;
    }

    private void build() {
        for (int y = plot.low; y < plot.high; y++) {
            for (int z = MIDDLE; z < MIDDLE + 16; z++) {
                for (int x = MIDDLE; x < MIDDLE + 16; x++) {
                    BlockState state = state(x, y, z);
                    if (state == null) continue;
                    if (!Plot.solid(state)) dark(x, y, z);
                    if (state.isAir()) continue;
                    FluidState fluid = state.getFluidState();
                    if (!fluid.isEmpty()) fluid(state, fluid, x, y, z);
                    block(state, x, y, z);
                }
            }
        }
    }

    private BufferBuilder into(boolean through) {
        if (through) return clear != null ? clear : (clear = new BufferBuilder(clearly, com.mojang.blaze3d.vertex.VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT));
        return firm != null ? firm : (firm = new BufferBuilder(firmly, com.mojang.blaze3d.vertex.VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT));
    }

    /** One corner. Places are within the chunk. How much there is of the color goes with how far it is to where the known world ends. */
    private void corner(BufferBuilder to, float x, float y, float z, float u, float v, int color, float bright, float sky, float lamp) {
        float px = x / 16, pz = z / 16, back = there[0] + (there[1] - there[0]) * px, front = there[2] + (there[3] - there[2]) * px, much = Math.clamp(back + (front - back) * pz, 0, 1);
        int red = Math.round((color >> 16 & 255) * bright), green = Math.round((color >> 8 & 255) * bright), blue = Math.round((color & 255) * bright);
        to.vertex(x, y - plot.low, z).color(red, green, blue, Math.round(255 * much)).texture(u, v).light(Math.round(lamp * 16), Math.round(sky * 16));
    }

    /** How bright a side is that faces there. */
    static float shade(Direction way) {
        return switch (way) {
            case UP -> 1;
            case DOWN -> 0.5F;
            case NORTH, SOUTH -> 0.8F;
            default -> 0.6F;
        };
    }

    // ---------------------------------------------------------------- blocks

    private void block(BlockState state, int x, int y, int z) {
        if (state.getRenderType() == BlockRenderType.INVISIBLE && state.getMapColor(EmptyBlockView.INSTANCE, BlockPos.ORIGIN) == MapColor.CLEAR) return;
        at.set(cx * 16 + x - MIDDLE, y, cz * 16 + z - MIDDLE);
        random.setSeed(state.getRenderingSeed(at));
        var model = MinecraftClient.getInstance().getBlockRenderManager().getModel(state);
        List<BlockModelPart> parts = model.getParts(random);
        boolean through = BlockRenderLayers.getBlockLayer(state) == BlockRenderLayer.TRANSLUCENT, leaves = state.getBlock() instanceof LeavesBlock, any = false;
        Vec3d moved = state.hasModelOffset() ? state.getModelOffset(at) : Vec3d.ZERO;
        for (Direction way : WAYS) {
            List<BakedQuad> all = null;
            for (BlockModelPart part : parts) {
                List<BakedQuad> some = part.getQuads(way);
                if (some.isEmpty()) continue;
                any = true;
                if (all == null) {
                    BlockState next = state(x + way.getOffsetX(), y + way.getOffsetY(), z + way.getOffsetZ());
                    // Between two blocks of leaves there are always more leaves, so nobody misses those, and there would be very many of them.
                    if (next == null || leaves && next.getBlock() instanceof LeavesBlock || !Block.shouldDrawSide(state, next, way)) break;
                    all = some;
                    if (leaves) inside(state, some.getFirst(), way, x, y, z);
                }
                for (BakedQuad quad : some) quad(state, quad, x, y, z, moved, through, part.useAmbientOcclusion());
            }
        }
        for (BlockModelPart part : parts) {
            for (BakedQuad quad : part.getQuads(null)) {
                any = true;
                quad(state, quad, x, y, z, moved, through, part.useAmbientOcclusion());
            }
        }
        if (any) return;
        List<Furniture.Patch> patches = looks.furniture.of(state);
        if (!patches.isEmpty()) painted(patches, x, y, z);
        else if (state.getFluidState().isEmpty()) bare(state, model.particleSprite(), x, y, z);
    }

    /** How deep into a block of leaves it's looked through the holes, and how dark it is in there. */
    private static final float DEEP = 0.27F, DARK = 0.5F;

    /** All those leaves that aren't there would be dark, so there's something dark a little behind the outer ones. At its edge a tree still has holes. */
    private void inside(BlockState state, BakedQuad quad, Direction way, int x, int y, int z) {
        int color = looks.mean(quad.sprite().getContents().getId()), tint = quad.hasTint() ? colors.getColor(state, this, at, quad.tintIndex()) : -1;
        if (tint != -1) color = (color >> 16 & 255) * (tint >> 16 & 255) / 255 << 16 | (color >> 8 & 255) * (tint >> 8 & 255) / 255 << 8 | (color & 255) * (tint & 255) / 255;
        float left = x - MIDDLE, back = z - MIDDLE, dx = way.getOffsetX() * DEEP, dy = way.getOffsetY() * DEEP, dz = way.getOffsetZ() * DEEP;
        int fx = x + way.getOffsetX(), fy = y + way.getOffsetY(), fz = z + way.getOffsetZ();
        face(into(false), sprite(Identifier.ofVanilla("block/white_concrete")), way, left - dx, y - dy, back - dz, left + 1 - dx, y + 1 - dy, back + 1 - dz, false, color, DARK * 1.2F * shade(way), sky(fx, fy, fz), lamp(fx, fy, fz));
    }

    private final float[] bright = new float[4], day = new float[4], lamp = new float[4];

    private void quad(BlockState state, BakedQuad quad, int x, int y, int z, Vec3d moved, boolean through, boolean deep) {
        Direction way = quad.face();
        int color = WHITE;
        if (quad.hasTint()) {
            int tint = colors.getColor(state, this, at, quad.tintIndex());
            if (tint != -1) color = tint & WHITE;
        }
        // At the very edge of its block it's lit by what's in front of it, and anywhere else by what's around it.
        float edge = part(quad.getPosition(0), way);
        boolean out = Math.abs(edge - (way.getDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0)) < 0.01F;
        corners(x, y, z, way, out, deep && state.getLuminance() == 0);
        float shade = quad.shade() ? shade(way) : 1;
        BufferBuilder to = into(through);
        for (int i = 0; i < 4; i++) {
            Vector3fc place = quad.getPosition(i);
            long on = quad.getTexcoords(i);
            light(way, place.x(), place.y(), place.z());
            corner(to, x - MIDDLE + place.x() + (float) moved.x, y + place.y() + (float) moved.y, z - MIDDLE + place.z() + (float) moved.z,
                Vector2f.getX(on), Vector2f.getY(on), color, shade * isBright, isDay, Math.max(isLamp, quad.lightEmission()));
        }
    }

    private static float part(Vector3fc place, Direction way) {
        return switch (way.getAxis()) {
            case X -> place.x();
            case Y -> place.y();
            case Z -> place.z();
        };
    }

    private float isBright, isDay, isLamp;

    /** Between the four corners of a side. */
    private void light(Direction way, float x, float y, float z) {
        float a = Math.clamp(way.getAxis() == Direction.Axis.X ? z : x, 0, 1), b = Math.clamp(way.getAxis() == Direction.Axis.Y ? z : y, 0, 1);
        isBright = between(bright, a, b);
        isDay = between(day, a, b);
        isLamp = between(lamp, a, b);
    }

    private static float between(float[] four, float a, float b) {
        float first = four[0] + (four[1] - four[0]) * a, second = four[2] + (four[3] - four[2]) * a;
        return first + (second - first) * b;
    }

    /** The light at the four corners of a side, the way the game does it: of the four places that meet there, and darker for each that's taken. */
    private void corners(int x, int y, int z, Direction way, boolean out, boolean deep) {
        int fx = x + (out ? way.getOffsetX() : 0), fy = y + (out ? way.getOffsetY() : 0), fz = z + (out ? way.getOffsetZ() : 0);
        float sky = sky(fx, fy, fz), lamp = lamp(fx, fy, fz);
        boolean flat = !out || !deep;
        for (int i = 0; i < 4; i++) {
            if (flat) {
                bright[i] = 1;
                day[i] = sky;
                this.lamp[i] = lamp;
                continue;
            }
            int a = (i & 1) * 2 - 1, b = (i & 2) - 1;
            int ax = way.getAxis() == Direction.Axis.X ? 0 : a, az = way.getAxis() == Direction.Axis.X ? a : 0, by = way.getAxis() == Direction.Axis.Y ? 0 : b, bz = way.getAxis() == Direction.Axis.Y ? b : 0;
            boolean one = full(fx + ax, fy, fz + az), two = full(fx, fy + by, fz + bz), both = one && two || full(fx + ax, fy + by, fz + az + bz);
            float s1 = one ? sky : sky(fx + ax, fy, fz + az), s2 = two ? sky : sky(fx, fy + by, fz + bz), s3 = both ? sky : sky(fx + ax, fy + by, fz + az + bz);
            float l1 = one ? lamp : lamp(fx + ax, fy, fz + az), l2 = two ? lamp : lamp(fx, fy + by, fz + bz), l3 = both ? lamp : lamp(fx + ax, fy + by, fz + az + bz);
            bright[i] = (1 + (one ? CORNER : 1) + (two ? CORNER : 1) + (both ? CORNER : 1)) / 4;
            day[i] = (sky + s1 + s2 + s3) / 4;
            this.lamp[i] = (lamp + l1 + l2 + l3) / 4;
        }
    }

    private boolean full(int x, int y, int z) {
        return Plot.solid(state(x, y, z));
    }

    /** No light gets into a stair, but there's light on it. */
    private float sky(int x, int y, int z) {
        return lit(sky, x, y, z);
    }

    private float lamp(int x, int y, int z) {
        return lit(lamps, x, y, z);
    }

    private float lit(Daylight of, int x, int y, int z) {
        int here = of.at(x, y, z), most = 0;
        if (here > 0 || dims(x, y, z) < 15) return here;
        for (Direction way : WAYS) most = Math.max(most, of.at(x + way.getOffsetX(), y + way.getOffsetY(), z + way.getOffsetZ()));
        return most;
    }

    /** Where nobody has ever seen what comes next, like deep in the entrance of a cave, it's just dark. */
    private void dark(int x, int y, int z) {
        for (Direction way : WAYS) {
            int nx = x + way.getOffsetX(), ny = y + way.getOffsetY(), nz = z + way.getOffsetZ();
            if (state(nx, ny, nz) != null || !Daylight.of(nine, nx, nz).known()) continue;
            Sprite sprite = sprite(Identifier.ofVanilla("block/black_concrete"));
            face(into(false), sprite, way, x - MIDDLE, y, z - MIDDLE, x - MIDDLE + 1, y + 1, z - MIDDLE + 1, true, 0x0A0B10, 1, 0, 0);
        }
    }

    // ---------------------------------------------------------------- what has no model

    private static Sprite sprite(Identifier id) {
        return ((SpriteAtlasTexture) MinecraftClient.getInstance().getTextureManager().getTexture(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE)).getSprite(id);
    }

    private float[] plain;

    /** The brightest place in the texture of snow: where it is, and its color, as everything painted with it has to be that much brighter. */
    private float[] plain() {
        if (plain != null) return plain;
        Identifier id = Identifier.ofVanilla("block/snow");
        int[] pixels = looks.texture(id);
        int best = 0;
        for (int i = 1; i < pixels.length; i++) if (least(pixels[i]) > least(pixels[best])) best = i;
        Sprite sprite = sprite(id);
        int size = (int) Math.sqrt(pixels.length);
        return plain = new float[]{sprite.getFrameU((best % size + 0.5F) / size), sprite.getFrameV((best / size + 0.5F) / size), 255F / Math.max(128, least(pixels[best]))};
    }

    private static int least(int color) {
        return Math.min(color >> 16 & 255, Math.min(color >> 8 & 255, color & 255));
    }

    private void painted(List<Furniture.Patch> patches, int x, int y, int z) {
        float sky = sky(x, y, z), lamp = lamp(x, y, z);
        float[] plain = plain();
        BufferBuilder to = into(false);
        for (Furniture.Patch one : patches) {
            int red = Math.min(255, Math.round((one.color() >> 16 & 255) * plain[2])), green = Math.min(255, Math.round((one.color() >> 8 & 255) * plain[2])), blue = Math.min(255, Math.round((one.color() & 255) * plain[2]));
            float[] at = one.corners();
            for (int i = 0; i < 4; i++) corner(to, x - MIDDLE + at[3 * i], y + at[3 * i + 1], z - MIDDLE + at[3 * i + 2], plain[0], plain[1], red << 16 | green << 8 | blue, one.shade(), sky, lamp);
        }
    }

    /** Whatever else has no model, so it's the boxes it's made of. */
    private void bare(BlockState state, Sprite sprite, int x, int y, int z) {
        var shape = state.getOutlineShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
        if (shape.isEmpty()) return;
        Sprite top = state.getBlock() instanceof BedBlock bed ? sprite(Identifier.ofVanilla("block/" + bed.getColor().asString() + "_wool")) : sprite;
        float sky = sky(x, y, z), lamp = lamp(x, y, z);
        for (Box box : shape.getBoundingBoxes()) {
            for (Direction way : WAYS) {
                face(into(false), way == Direction.UP || box.maxY > 0.3 && box.minY > 0.1 ? top : sprite, way, x - MIDDLE + (float) box.minX, y + (float) box.minY, z - MIDDLE + (float) box.minZ,
                    x - MIDDLE + (float) box.maxX, y + (float) box.maxY, z - MIDDLE + (float) box.maxZ, false, WHITE, shade(way), sky, lamp);
            }
        }
    }

    /** One side of a box. @param in whether it's looked at from inside of the box */
    private void face(BufferBuilder to, Sprite sprite, Direction way, float x1, float y1, float z1, float x2, float y2, float z2, boolean in, int color, float shade, float sky, float lamp) {
        float[][] all = switch (way) {
            case UP -> new float[][]{{x1, y2, z1}, {x1, y2, z2}, {x2, y2, z2}, {x2, y2, z1}};
            case DOWN -> new float[][]{{x1, y1, z2}, {x1, y1, z1}, {x2, y1, z1}, {x2, y1, z2}};
            case NORTH -> new float[][]{{x2, y2, z1}, {x2, y1, z1}, {x1, y1, z1}, {x1, y2, z1}};
            case SOUTH -> new float[][]{{x1, y2, z2}, {x1, y1, z2}, {x2, y1, z2}, {x2, y2, z2}};
            case WEST -> new float[][]{{x1, y2, z1}, {x1, y1, z1}, {x1, y1, z2}, {x1, y2, z2}};
            case EAST -> new float[][]{{x2, y2, z2}, {x2, y1, z2}, {x2, y1, z1}, {x2, y2, z1}};
        };
        for (int i = 0; i < 4; i++) {
            float[] one = all[in ? 3 - i : i];
            float across = way.getAxis() == Direction.Axis.X ? one[2] : one[0], down = way.getAxis() == Direction.Axis.Y ? one[2] : 1 - one[1];
            corner(to, one[0], one[1], one[2], sprite.getFrameU(within(across, way.getAxis() == Direction.Axis.X ? z1 : x1)), sprite.getFrameV(within(down, way.getAxis() == Direction.Axis.Y ? z1 : 1 - y2)), color, shade, sky, lamp);
        }
    }

    /** Where it is in its own block. @param least the other end, which decides whether a 1 is an end or the next beginning */
    private static float within(float place, float least) {
        return Math.clamp(place - (float) Math.floor(least + 1e-4F), 0, 1);
    }

    // ---------------------------------------------------------------- water and lava

    private void fluid(BlockState state, FluidState fluid, int x, int y, int z) {
        boolean water = fluid.isIn(FluidTags.WATER);
        BlockState above = state(x, y + 1, z);
        boolean covered = above != null && same(above, fluid);
        at.set(cx * 16 + x - MIDDLE, y, cz * 16 + z - MIDDLE);
        int color = water ? getColor(at, BiomeColors.WATER_COLOR) : WHITE;
        Sprite still = sprite(water ? WATER : LAVA), flow = sprite(water ? FLOW : MAGMA);
        // At the north and west corner, then toward the east, then toward the south.
        float[] high = new float[4];
        for (int i = 0; i < 4; i++) high[i] = covered ? 1 : height(fluid, x + (i & 1), y, z + (i >> 1));
        float left = x - MIDDLE, back = z - MIDDLE;
        BufferBuilder to = into(water);
        if (!covered && (above == null || !above.isOpaqueFullCube() || high[0] < 1)) {
            corners(x, y, z, Direction.UP, true, false);
            float sky = above == null ? sky(x, y, z) : sky(x, y + 1, z), lamp = water ? lamp(x, y + 1, z) : 15;
            Sprite sprite = fluid.isStill() ? still : flow;
            float part = fluid.isStill() ? 1 : 0.5F;
            corner(to, left, y + high[0], back, sprite.getFrameU(0), sprite.getFrameV(0), color, 1, sky, lamp);
            corner(to, left, y + high[2], back + 1, sprite.getFrameU(0), sprite.getFrameV(part), color, 1, sky, lamp);
            corner(to, left + 1, y + high[3], back + 1, sprite.getFrameU(part), sprite.getFrameV(part), color, 1, sky, lamp);
            corner(to, left + 1, y + high[1], back, sprite.getFrameU(part), sprite.getFrameV(0), color, 1, sky, lamp);
        }
        for (Direction way : WAYS) {
            BlockState next = state(x + way.getOffsetX(), y + way.getOffsetY(), z + way.getOffsetZ());
            if (way == Direction.UP || next == null || same(next, fluid) || next.isOpaqueFullCube()) continue;
            float sky = sky(x + way.getOffsetX(), y + way.getOffsetY(), z + way.getOffsetZ()), lamp = water ? lamp(x + way.getOffsetX(), y + way.getOffsetY(), z + way.getOffsetZ()) : 15;
            if (way == Direction.DOWN) {
                face(to, still, way, left, y, back, left + 1, y + 1, back + 1, false, color, 0.5F, sky, lamp);
                continue;
            }
            float shade = shade(way), x1, z1, x2, z2, h1, h2;
            switch (way) {
                case NORTH -> { x1 = left + 1; z1 = z2 = back; x2 = left; h1 = high[1]; h2 = high[0]; }
                case SOUTH -> { x1 = left; z1 = z2 = back + 1; x2 = left + 1; h1 = high[2]; h2 = high[3]; }
                case WEST -> { x1 = x2 = left; z1 = back; z2 = back + 1; h1 = high[0]; h2 = high[2]; }
                default -> { x1 = x2 = left + 1; z1 = back + 1; z2 = back; h1 = high[3]; h2 = high[1]; }
            }
            corner(to, x1, y + h1, z1, flow.getFrameU(0), flow.getFrameV((1 - h1) / 2), color, shade, sky, lamp);
            corner(to, x1, y, z1, flow.getFrameU(0), flow.getFrameV(0.5F), color, shade, sky, lamp);
            corner(to, x2, y, z2, flow.getFrameU(0.5F), flow.getFrameV(0.5F), color, shade, sky, lamp);
            corner(to, x2, y + h2, z2, flow.getFrameU(0.5F), flow.getFrameV((1 - h2) / 2), color, shade, sky, lamp);
        }
    }

    private static boolean same(BlockState state, FluidState fluid) {
        return fluid.getFluid().matchesType(state.getFluidState().getFluid());
    }

    /** How high it is at the corner where four blocks meet. Full ones count more, so a lake is flat up to its shore. */
    private float height(FluidState fluid, int x, int y, int z) {
        float all = 0, parts = 0;
        for (int i = 0; i < 4; i++) {
            int px = x - (i & 1), pz = z - (i >> 1);
            BlockState one = state(px, y, pz);
            if (one == null) continue;
            if (same(one, fluid)) {
                BlockState above = state(px, y + 1, pz);
                if (above != null && same(above, fluid)) return 1;
                float high = one.getFluidState().getHeight(), much = high >= 0.8F ? 10 : 1;
                all += high * much;
                parts += much;
            } else if (!one.isSolidBlock(EmptyBlockView.INSTANCE, BlockPos.ORIGIN)) parts++;
        }
        return parts == 0 ? 0.89F : all / parts;
    }

    // ---------------------------------------------------------------- as the game asks for it

    @Override
    public int getColor(BlockPos pos, ColorResolver resolver) {
        int color = resolver == BiomeColors.WATER_COLOR ? 3 : resolver == BiomeColors.DRY_FOLIAGE_COLOR ? 2 : resolver == BiomeColors.FOLIAGE_COLOR ? 1 : 0, x = pos.getX() - cx * 16 + MIDDLE, z = pos.getZ() - cz * 16 + MIDDLE;
        // Between the middles of four squares, as far as what's next to it is known.
        float fx = (x - 1.5F) / 4, fz = (z - 1.5F) / 4;
        int sx = (int) Math.floor(fx), sz = (int) Math.floor(fz);
        float red = 0, green = 0, blue = 0, all = 0;
        for (int i = 0; i < 4; i++) {
            int px = (sx + (i & 1)) * 4, pz = (sz + (i >> 1)) * 4;
            if ((px | pz) < 0 || px >= Daylight.WIDE || pz >= Daylight.WIDE) continue;
            Plot of = Daylight.of(nine, px, pz);
            if (!of.known()) continue;
            float much = ((i & 1) == 0 ? 1 - (fx - sx) : fx - sx) * (i < 2 ? 1 - (fz - sz) : fz - sz);
            int one = of.tint(px & 15, pz & 15, color);
            red += (one >> 16 & 255) * much;
            green += (one >> 8 & 255) * much;
            blue += (one & 255) * much;
            all += much;
        }
        if (all < 0.01F) return plot.tint(pos.getX() & 15, pos.getZ() & 15, color);
        return Math.round(red / all) << 16 | Math.round(green / all) << 8 | Math.round(blue / all);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        BlockState state = state(pos.getX() - cx * 16 + MIDDLE, pos.getY(), pos.getZ() - cz * 16 + MIDDLE);
        return state == null ? net.minecraft.block.Blocks.STONE.getDefaultState() : state;
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public float getBrightness(Direction direction, boolean shaded) {
        return shaded ? shade(direction) : 1;
    }

    @Override
    public LightingProvider getLightingProvider() {
        return LightingProvider.DEFAULT;
    }

    @Override
    public int getHeight() {
        return 4064;
    }

    @Override
    public int getBottomY() {
        return -2032;
    }
}
