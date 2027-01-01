package com.studiobing.ophone;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.ProjectionMatrix2;
import net.minecraft.client.render.fog.FogRenderer;
import net.minecraft.client.render.item.KeyedItemRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Util;
import net.minecraft.util.math.Box;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pictures of items, the same ones that the inventory shows. The game can only put those flat onto its menus, and the phone is often turned, so each
 * one gets a small picture of its own that can go anywhere. They're about as large as they're seen, which keeps them clear without being heavy.
 */
final class Wares {
    /** How many of the window's pixels a picture can be wide. */
    private static final int[] SIZES = {32, 48, 64, 96, 144, 216, 320};
    private static final int MOST = 240, SHINE = 50;

    private record Key(Object model, int size) {
    }

    private static final class One {
        final GpuTexture color;
        final GpuTextureView view;
        long drawn;

        One(int size) {
            color = RenderSystem.getDevice().createTexture("oPhone item", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, TextureFormat.RGBA8, size, size, 1, 1);
            view = RenderSystem.getDevice().createTextureView(color);
        }

        void close() {
            view.close();
            color.close();
        }
    }

    private record Depth(GpuTexture texture, GpuTextureView view) {
    }

    private static final Map<Key, One> ALL = new LinkedHashMap<>(64, 0.75F, true);
    private static final Map<Integer, Depth> DEPTHS = new LinkedHashMap<>();
    /** What's no longer needed, but might still be on its way to the window in this frame. */
    private static final List<One> OLD = new ArrayList<>();
    private static @Nullable ProjectionMatrix2 projection;
    private static @Nullable GpuBuffer fog;
    private static @Nullable Object models;
    private static long swept;

    /** @param size how many of the window's pixels it's wide */
    static @Nullable GpuTextureView of(ItemStack stack, float size) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (stack.isEmpty() || client.getItemModelManager() == null) return null;
        long now = Util.getMeasuringTimeMs();
        sweep(client, now);
        KeyedItemRenderState state = new KeyedItemRenderState();
        client.getItemModelManager().clearAndUpdate(state, stack, ItemDisplayContext.GUI, client.world, client.player, 0);
        int wide = SIZES[SIZES.length - 1];
        for (int i = SIZES.length - 1; i >= 0 && SIZES[i] >= size * 0.98F; i--) wide = SIZES[i];
        Key key = new Key(state.getModelKey(), wide);
        One one = ALL.get(key);
        if (one == null) {
            one = new One(wide);
            ALL.put(key, one);
        } else if (!state.isAnimated() || now - one.drawn < SHINE) return one.view;
        one.drawn = now;
        draw(client, state, one, wide);
        return one.view;
    }

    private static void sweep(MinecraftClient client, long now) {
        // Resource packs have changed.
        Object models = client.getBakedModelManager().getMissingModel();
        if (models != Wares.models) {
            OLD.addAll(ALL.values());
            ALL.clear();
            Wares.models = models;
            swept = now;
        }
        while (ALL.size() > MOST) {
            var first = ALL.entrySet().iterator();
            OLD.add(first.next().getValue());
            first.remove();
            swept = now;
        }
        if (!OLD.isEmpty() && now - swept > 2000) {
            OLD.forEach(One::close);
            OLD.clear();
        }
    }

    private static void draw(MinecraftClient client, KeyedItemRenderState state, One one, int wide) {
        var device = RenderSystem.getDevice();
        Depth depth = DEPTHS.computeIfAbsent(wide, size -> {
            GpuTexture texture = device.createTexture("oPhone item depth", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST, TextureFormat.DEPTH32, size, size, 1, 1);
            return new Depth(texture, device.createTextureView(texture));
        });
        if (projection == null) projection = new ProjectionMatrix2("oPhone items", -1000, 1000, true);
        var stack = RenderSystem.getModelViewStack();
        GpuBufferSlice fogBefore = RenderSystem.getShaderFog(), lightsBefore = RenderSystem.getShaderLights();
        GpuTextureView colorBefore = RenderSystem.outputColorTextureOverride, depthBefore = RenderSystem.outputDepthTextureOverride;
        RenderSystem.backupProjectionMatrix();
        stack.pushMatrix();
        try {
            stack.identity();
            device.createCommandEncoder().clearColorAndDepthTextures(one.color, 0, depth.texture, 1);
            // Each size needs its own, as what has been drawn already still looks at the last one.
            RenderSystem.setProjectionMatrix(projection.set(wide, wide), ProjectionType.ORTHOGRAPHIC);
            RenderSystem.outputColorTextureOverride = one.view;
            RenderSystem.outputDepthTextureOverride = depth.view;
            RenderSystem.setShaderFog(clear());
            client.gameRenderer.getDiffuseLighting().setShaderLights(state.isSideLit() ? DiffuseLighting.Type.ITEMS_3D : DiffuseLighting.Type.ITEMS_FLAT);
            // Some, like spears, are larger than the place they get in a menu.
            Box box = state.getModelBoundingBox();
            double most = Math.max(Math.max(-box.minX, box.maxX), Math.max(-box.minY, box.maxY)) * 2;
            float size = wide / (float) Math.max(1, Math.min(most, 4));
            MatrixStack matrices = new MatrixStack();
            matrices.translate(wide / 2F, wide / 2F, 0);
            matrices.scale(size, -size, size);
            var dispatcher = client.gameRenderer.getEntityRenderDispatcher();
            state.render(matrices, dispatcher.getQueue(), LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, 0);
            dispatcher.render();
            client.getBufferBuilders().getEntityVertexConsumers().draw();
        } finally {
            RenderSystem.outputColorTextureOverride = colorBefore;
            RenderSystem.outputDepthTextureOverride = depthBefore;
            stack.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.setShaderFog(fogBefore);
            if (lightsBefore != null) RenderSystem.setShaderLights(lightsBefore);
        }
    }

    /** No fog, wherever the player is. */
    static GpuBufferSlice clear() {
        if (fog == null) {
            fog = RenderSystem.getDevice().createBuffer(() -> "oPhone items fog", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, FogRenderer.FOG_UBO_SIZE);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                float far = Float.MAX_VALUE;
                var data = Std140Builder.onStack(stack, FogRenderer.FOG_UBO_SIZE).putVec4(0, 0, 0, 0).putFloat(far).putFloat(far).putFloat(far).putFloat(far).putFloat(far).putFloat(far).get();
                RenderSystem.getDevice().createCommandEncoder().writeToBuffer(fog.slice(), data);
            }
        }
        return fog.slice();
    }

    private Wares() {
    }
}
