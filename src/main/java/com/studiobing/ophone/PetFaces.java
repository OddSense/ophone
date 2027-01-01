package com.studiobing.ophone;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GpuSampler;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pets from the front in a circle, flat like the faces of players on this phone. They're put together from the game's own model of the animal and the
 * picture it's made of, so every kind has one, also one from another mod.
 */
final class PetFaces {
    /** One side of a box: where it is from the front, where it is in the picture, and how much light it gets. */
    private record Side(float x1, float y1, float x2, float y2, float u1, float v1, float u2, float v2, float light, float back) {
    }

    /** @param half how much of the animal fits into the circle to each side of the middle of its head */
    private record Shape(List<Side> sides, float middleX, float middleY, float half) {
    }

    private static final Map<String, Shape> SHAPES = new HashMap<>();
    private static final Shape NONE = new Shape(List.of(), 0, 0, 1);
    /** Behind the ones without a collar. */
    private static final int[] BEHIND = {0xFF7FB06A, 0xFF6E9BD1, 0xFFD39B52, 0xFF5FA8A0, 0xFF9A7FCB, 0xFFD6806A};

    private PetFaces() {
    }

    static void draw(Canvas c, Pets.Pet pet, float x, float y, float size) {
        int color = pet.dead ? 0xFF8E8E93 : pet.collar != 0 ? 0xFF000000 | pet.collar : BEHIND[Math.floorMod(pet.kind.hashCode() >> 2, BEHIND.length)];
        c.fade(x, y, size, size, size / 2, Canvas.mix(color, Canvas.WHITE, 0.58F), Canvas.mix(color, Canvas.WHITE, 0.16F));
        Shape shape = SHAPES.computeIfAbsent(pet.kind + (pet.baby ? "_baby" : ""), key -> shape(key, pet.kind));
        Identifier picture = pet.face == null ? null : Identifier.tryParse(pet.face);
        if (shape == NONE || picture == null) {
            c.mark(Canvas.Mark.PAW, x + size * 0.2F, y + size * 0.2F, size * 0.6F, Canvas.WHITE);
            return;
        }
        var view = MinecraftClient.getInstance().getTextureManager().getTexture(picture).getGlTextureView();
        GpuSampler sampler = RenderSystem.getSamplerCache().get(FilterMode.NEAREST);
        float by = size / 2 / shape.half, left = x + size / 2 - shape.middleX * by, top = y + size / 2 - shape.middleY * by;
        for (Side side : shape.sides) {
            int light = Math.round(255 * side.light * (pet.dead ? 0.8F : 1));
            c.tile(view, sampler, 0xFF000000 | light << 16 | light << 8 | light, x, y, size, size, size / 2, left + side.x1 * by, top + side.y1 * by, left + side.x2 * by, top + side.y2 * by,
                side.u1, side.v1, side.u2, side.v2);
        }
    }

    private static Shape shape(String key, String kind) {
        ModelPart model = model(key);
        if (model == null) model = model(kind);
        if (model == null) return NONE;
        List<Side> all = new ArrayList<>();
        float[] head = {1e9F, 1e9F, -1e9F, -1e9F}, body = head.clone();
        model.forEachCuboid(new MatrixStack(), (at, path, index, box) -> {
            // Only some of them carry a chest.
            if (path.contains("chest")) return;
            for (ModelPart.Quad quad : box.sides) {
                Vector3f out = at.getNormalMatrix().transform(new Vector3f(quad.direction()));
                if (out.z > -0.08F) continue;
                Side side = side(quad, at, out);
                if (side.x2 - side.x1 < 0.005F || side.y2 - side.y1 < 0.005F) continue;
                all.add(side);
                grow(body, side);
                if (path.contains("head")) grow(head, side);
            }
        });
        if (all.isEmpty()) return NONE;
        all.sort(Comparator.comparingDouble((Side side) -> -side.back));
        float[] shown = head[0] < head[2] ? head : body;
        return new Shape(all, (shown[0] + shown[2]) / 2, (shown[1] + shown[3]) / 2, Math.max(shown[2] - shown[0], shown[3] - shown[1]) / 2 * 1.36F);
    }

    private static @Nullable ModelPart model(String kind) {
        Identifier id = Identifier.tryParse(kind);
        try {
            return id == null ? null : MinecraftClient.getInstance().getLoadedEntityModels().getModelPart(new EntityModelLayer(id, "main"));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Side side(ModelPart.Quad quad, MatrixStack.Entry at, Vector3f out) {
        float[] xs = new float[4], ys = new float[4];
        float x1 = 1e9F, y1 = 1e9F, x2 = -1e9F, y2 = -1e9F, back = 0;
        for (int i = 0; i < 4; i++) {
            ModelPart.Vertex corner = quad.vertices()[i];
            Vector3f to = at.getPositionMatrix().transformPosition(new Vector3f(corner.worldX(), corner.worldY(), corner.worldZ()));
            xs[i] = to.x;
            ys[i] = to.y;
            back += to.z / 4;
            x1 = Math.min(x1, to.x);
            x2 = Math.max(x2, to.x);
            y1 = Math.min(y1, to.y);
            y2 = Math.max(y2, to.y);
        }
        float u1 = 0, v1 = 0, u2 = 0, v2 = 0;
        for (int i = 0; i < 4; i++) {
            ModelPart.Vertex corner = quad.vertices()[i];
            if (xs[i] < (x1 + x2) / 2) u1 += corner.u() / 2;
            else u2 += corner.u() / 2;
            if (ys[i] < (y1 + y2) / 2) v1 += corner.v() / 2;
            else v2 += corner.v() / 2;
        }
        // What looks up gets the most light, and what's behind is in the shade of the head.
        return new Side(x1, y1, x2, y2, u1, v1, u2, v2, Math.clamp(0.8F - out.z * 0.2F - Math.max(0, out.y) * 0.3F, 0.4F, 1), back);
    }

    private static void grow(float[] room, Side side) {
        room[0] = Math.min(room[0], side.x1);
        room[1] = Math.min(room[1], side.y1);
        room[2] = Math.max(room[2], side.x2);
        room[3] = Math.max(room[3], side.y2);
    }
}
