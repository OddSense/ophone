package com.studiobing.ophone;

import net.minecraft.block.AbstractBannerBlock;
import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.BannerBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.CopperChestBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.HangingSignBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.SignBlock;
import net.minecraft.block.TrappedChestBlock;
import net.minecraft.block.WallBannerBlock;
import net.minecraft.block.WallHangingSignBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.TexturedRenderLayers;
import net.minecraft.client.render.block.entity.ChestBlockEntityRenderer;
import net.minecraft.client.render.block.entity.HangingSignBlockEntityRenderer.AttachmentType;
import net.minecraft.client.render.block.entity.state.ChestBlockEntityRenderState.Variant;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.SpriteIdentifier;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.RotationPropertyHelper;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chests, beds, signs, and everything else that isn't made of a block's model in the game, but is a figure like a mob, each with a texture of its own. A
 * place in Look Around is one piece with the textures of the blocks only. So these are painted: each patch of one color in their texture is a side of its
 * own here, which looks exactly the same.
 */
final class Furniture {
    /** One color of a side. @param corners three numbers for each of the four, within the block @param shade how bright it is, as it faces somewhere */
    record Patch(float[] corners, int color, float shade) {
    }

    private record Picture(int wide, int high, int[] colors) {
    }

    private static final Picture NOTHING = new Picture(0, 0, new int[0]);
    private static final float SIGN = 2 / 3F;

    private final Map<BlockState, List<Patch>> known = new ConcurrentHashMap<>();
    private final Map<Identifier, Picture> pictures = new ConcurrentHashMap<>();

    /** Everything looks different now. */
    void clear() {
        known.clear();
        pictures.clear();
    }

    /** What it's made of, or nothing if it isn't one of these. */
    List<Patch> of(BlockState state) {
        List<Patch> had = known.get(state);
        if (had != null) return had;
        List<Patch> made = new ArrayList<>();
        try {
            make(state, made);
        } catch (RuntimeException e) {
            OPhone.LOG.warn("oPhone couldn't find out what {} looks like", state, e);
            made.clear();
        }
        List<Patch> all = List.copyOf(made);
        known.put(state, all);
        return all;
    }

    private void make(BlockState state, List<Patch> to) {
        MatrixStack at = new MatrixStack();
        switch (state.getBlock()) {
            case ChestBlock chest -> {
                ChestType type = state.get(ChestBlock.CHEST_TYPE);
                Variant variant = chest instanceof CopperChestBlock copper ? switch (copper.getOxidationLevel()) {
                    case UNAFFECTED -> Variant.COPPER_UNAFFECTED;
                    case EXPOSED -> Variant.COPPER_EXPOSED;
                    case WEATHERED -> Variant.COPPER_WEATHERED;
                    case OXIDIZED -> Variant.COPPER_OXIDIZED;
                } : ChestBlockEntityRenderer.isAroundChristmas() ? Variant.CHRISTMAS : chest instanceof TrappedChestBlock ? Variant.TRAPPED : Variant.REGULAR;
                turned(at, -state.get(ChestBlock.FACING).getPositiveHorizontalDegrees());
                part(type == ChestType.SINGLE ? EntityModelLayers.CHEST : type == ChestType.LEFT ? EntityModelLayers.DOUBLE_CHEST_LEFT : EntityModelLayers.DOUBLE_CHEST_RIGHT,
                    TexturedRenderLayers.getChestTextureId(variant, type), at, -1, to);
            }
            case EnderChestBlock chest -> {
                turned(at, -state.get(EnderChestBlock.FACING).getPositiveHorizontalDegrees());
                part(EntityModelLayers.CHEST, TexturedRenderLayers.getChestTextureId(Variant.ENDER_CHEST, ChestType.SINGLE), at, -1, to);
            }
            case BedBlock bed -> {
                at.translate(0, 0.5625F, 0);
                at.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90));
                at.translate(0.5F, 0.5F, 0.5F);
                at.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(180 + state.get(BedBlock.FACING).getPositiveHorizontalDegrees()));
                at.translate(-0.5F, -0.5F, -0.5F);
                part(state.get(BedBlock.PART) == BedPart.HEAD ? EntityModelLayers.BED_HEAD : EntityModelLayers.BED_FOOT, TexturedRenderLayers.getBedTextureId(bed.getColor()), at, -1, to);
            }
            case AbstractSignBlock sign -> {
                boolean hangs = sign instanceof HangingSignBlock || sign instanceof WallHangingSignBlock;
                at.translate(0.5F, hangs ? 0.9375F : 0.5F, 0.5F);
                at.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-sign.getRotationDegrees(state)));
                if (hangs) {
                    at.translate(0, -0.3125F, 0);
                    at.scale(1, -1, -1);
                    part(EntityModelLayers.createHangingSign(sign.getWoodType(), AttachmentType.from(state)), TexturedRenderLayers.getHangingSignTextureId(sign.getWoodType()), at, -1, to);
                    return;
                }
                boolean stands = sign instanceof SignBlock;
                if (!stands) at.translate(0, -0.3125F, -0.4375F);
                at.scale(SIGN, -SIGN, -SIGN);
                part(stands ? EntityModelLayers.createStandingSign(sign.getWoodType()) : EntityModelLayers.createWallSign(sign.getWoodType()), TexturedRenderLayers.getSignTextureId(sign.getWoodType()), at, -1, to);
            }
            case ShulkerBoxBlock box -> {
                at.translate(0.5F, 0.5F, 0.5F);
                at.multiply(state.get(ShulkerBoxBlock.FACING).getRotationQuaternion());
                at.scale(1, -1, -1);
                at.translate(0, -1, 0);
                part(EntityModelLayers.SHULKER_BOX, box.getColor() == null ? TexturedRenderLayers.SHULKER_TEXTURE_ID : TexturedRenderLayers.getShulkerBoxTextureId(box.getColor()), at, -1, to);
            }
            case AbstractBannerBlock banner -> {
                boolean stands = banner instanceof BannerBlock;
                at.translate(0.5F, 0, 0.5F);
                at.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(stands ? -RotationPropertyHelper.toDegrees(state.get(BannerBlock.ROTATION)) : -state.get(WallBannerBlock.FACING).getPositiveHorizontalDegrees()));
                at.scale(SIGN, -SIGN, -SIGN);
                // What's painted on one isn't part of its block, so it's only as good as its color.
                part(stands ? EntityModelLayers.STANDING_BANNER : EntityModelLayers.WALL_BANNER, Identifier.ofVanilla("entity/banner_base"), at, -1, to);
                part(stands ? EntityModelLayers.STANDING_BANNER_FLAG : EntityModelLayers.WALL_BANNER_FLAG, Identifier.ofVanilla("entity/banner_base"), at, banner.getColor().getEntityColor(), to);
            }
            default -> {
            }
        }
    }

    private static void turned(MatrixStack at, float degrees) {
        at.translate(0.5F, 0.5F, 0.5F);
        at.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(degrees));
        at.translate(-0.5F, -0.5F, -0.5F);
    }

    private void part(EntityModelLayer layer, SpriteIdentifier picture, MatrixStack at, int tint, List<Patch> to) {
        part(layer, picture.getTextureId(), at, tint, to);
    }

    private void part(EntityModelLayer layer, Identifier id, MatrixStack at, int tint, List<Patch> to) {
        Picture picture = pictures.computeIfAbsent(id, Furniture::read);
        if (picture == NOTHING) return;
        ModelPart model = MinecraftClient.getInstance().getLoadedEntityModels().getModelPart(layer);
        model.forEachCuboid(at, (place, path, index, box) -> {
            for (ModelPart.Quad quad : box.sides) side(quad, place, picture, tint, to);
        });
    }

    /** Takes a side apart into patches of one color that are as large as possible. */
    private static void side(ModelPart.Quad quad, MatrixStack.Entry at, Picture picture, int tint, List<Patch> to) {
        Vector3f[] ends = new Vector3f[4];
        float[] u = new float[4], v = new float[4];
        for (int i = 0; i < 4; i++) {
            ModelPart.Vertex one = quad.vertices()[i];
            ends[i] = at.getPositionMatrix().transformPosition(new Vector3f(one.worldX(), one.worldY(), one.worldZ()));
            u[i] = one.u() * picture.wide;
            v[i] = one.v() * picture.high;
        }
        int left = Math.round(Math.min(Math.min(u[0], u[1]), Math.min(u[2], u[3]))), right = Math.round(Math.max(Math.max(u[0], u[1]), Math.max(u[2], u[3])));
        int top = Math.round(Math.min(Math.min(v[0], v[1]), Math.min(v[2], v[3]))), bottom = Math.round(Math.max(Math.max(v[0], v[1]), Math.max(v[2], v[3])));
        int wide = right - left, high = bottom - top;
        if (wide <= 0 || high <= 0 || left < 0 || top < 0 || right > picture.wide || bottom > picture.high) return;
        // Which corner is which in the texture, so any place on it is between those.
        Vector3f[] by = new Vector3f[4];
        boolean[] far = new boolean[4], low = new boolean[4];
        for (int i = 0; i < 4; i++) {
            far[i] = u[i] > (left + right) / 2F;
            low[i] = v[i] > (top + bottom) / 2F;
            by[(low[i] ? 2 : 0) + (far[i] ? 1 : 0)] = ends[i];
        }
        for (Vector3f one : by) if (one == null) return;
        Vector3f out = at.getNormalMatrix().transform(new Vector3f(quad.direction())).normalize();
        float shade = out.x * out.x * 0.6F + out.z * out.z * 0.8F + out.y * out.y * (out.y > 0 ? 1 : 0.5F);
        boolean[] done = new boolean[wide * high];
        for (int y = 0; y < high; y++) {
            for (int x = 0; x < wide; x++) {
                int color = picture.colors[(top + y) * picture.wide + left + x];
                if (done[y * wide + x] || color >>> 24 < 128) continue;
                int more = 1, down = 1;
                while (x + more < wide && !done[y * wide + x + more] && picture.colors[(top + y) * picture.wide + left + x + more] == color) more++;
                grow:
                for (; y + down < high; down++) for (int i = 0; i < more; i++) if (done[(y + down) * wide + x + i] || picture.colors[(top + y + down) * picture.wide + left + x + i] != color) break grow;
                for (int j = 0; j < down; j++) for (int i = 0; i < more; i++) done[(y + j) * wide + x + i] = true;
                float[] corners = new float[12];
                for (int i = 0; i < 4; i++) {
                    float a = (x + (far[i] ? more : 0)) / (float) wide, b = (y + (low[i] ? down : 0)) / (float) high;
                    Vector3f up = new Vector3f(by[0]).lerp(by[1], a), place = up.lerp(new Vector3f(by[2]).lerp(by[3], a), b);
                    corners[3 * i] = place.x;
                    corners[3 * i + 1] = place.y;
                    corners[3 * i + 2] = place.z;
                }
                if (tint != -1) color = (color >> 16 & 255) * (tint >> 16 & 255) / 255 << 16 | (color >> 8 & 255) * (tint >> 8 & 255) / 255 << 8 | (color & 255) * (tint & 255) / 255;
                to.add(new Patch(corners, color & 0xFFFFFF, shade));
            }
        }
    }

    private static Picture read(Identifier id) {
        var resource = MinecraftClient.getInstance().getResourceManager().getResource(id.withPath(path -> "textures/" + path + ".png"));
        if (resource.isPresent()) try (var in = resource.get().getInputStream(); NativeImage image = NativeImage.read(in)) {
            return new Picture(image.getWidth(), image.getHeight(), image.copyPixelsArgb());
        } catch (IOException e) {
            OPhone.LOG.warn("oPhone couldn't read the texture {}", id, e);
        }
        return NOTHING;
    }
}
