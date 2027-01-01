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
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RawProjectionMatrix;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.fog.FogRenderer;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

/** The phone's model by itself, in a picture of its own, to look at it from every side. */
final class Turntable {
    private static final float NEAR = 0.05F, AWAY = 10;
    /** Only once something is drawn: a phone is made before the game has any graphics, and this one wants them right away. */
    private @Nullable RawProjectionMatrix lens;
    private final BufferAllocator memory = new BufferAllocator(256 * 1024);
    private @Nullable GpuBuffer fog;
    private @Nullable GpuTexture color, depth;
    private @Nullable GpuTextureView colorView, depthView;

    /** What was drawn last. It's upside down, like everything the graphics chip draws. */
    @Nullable GpuTextureView view() {
        return colorView;
    }

    @Nullable GpuTexture picture() {
        return color;
    }

    /** How far its edge gets from its middle. A lid that's half open sticks out the farthest. */
    private static float reach(Model model, float open) {
        float wide = model.wide(open) / 2;
        return model.openWide > model.wide ? Math.max(wide, model.wide * MathHelper.sin(open * MathHelper.PI)) : wide;
    }

    /** How far away it's looked at from. A wide one's edge would come too close from as near as the others. */
    private static float away(float reach) {
        return Math.max(AWAY, 6 * reach);
    }

    /** How much of the picture's height a phone can have without its edge leaving the picture while it's turning. */
    static float fits(Model model, float open, float tilt) {
        float x = reach(model, open), away = away(x), y = model.high / 2, cos = MathHelper.cos(tilt * MathHelper.RADIANS_PER_DEGREE), sin = MathHelper.sin(tilt * MathHelper.RADIANS_PER_DEGREE);
        // It's the highest when it's seen from its side, where one edge is as near as it gets.
        float below = (y * cos + x * sin) / (away + y * sin - x * cos), above = (y * cos - x * sin) / (away - y * sin - x * cos);
        return 0.95F * y / away / Math.max(below, above);
    }

    /**
     * @param turn how far it's turned to the right, and tilt how far toward the front, in degrees
     * @param size how much of the picture's height the phone has
     */
    void draw(int width, int height, float turn, float tilt, float roll, float size, Wear wear, float open, boolean lit, @Nullable Mirror mirror) {
        prepare(width, height);
        MinecraftClient client = MinecraftClient.getInstance();
        Model model = Model.of(wear.what());
        float away = away(reach(model, open)), tall = (float) (2 * Math.atan(model.high / 2 / size / away));
        Matrix4f place = new Matrix4f().translation(0, 0, -away).rotateX((float) Math.toRadians(tilt)).rotateY((float) Math.toRadians(turn)).rotateZ((float) Math.toRadians(roll));
        var stack = RenderSystem.getModelViewStack();
        GpuBufferSlice fogBefore = RenderSystem.getShaderFog(), lightsBefore = RenderSystem.getShaderLights();
        GpuTextureView colorBefore = RenderSystem.outputColorTextureOverride, depthBefore = RenderSystem.outputDepthTextureOverride;
        RenderSystem.backupProjectionMatrix();
        stack.pushMatrix();
        try {
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(color, 0, depth, 1);
            if (lens == null) lens = new RawProjectionMatrix("oPhone model");
            RenderSystem.setProjectionMatrix(lens.set(new Matrix4f().setPerspective(tall, (float) width / height, NEAR, 2 * away)), ProjectionType.PERSPECTIVE);
            stack.identity();
            RenderSystem.outputColorTextureOverride = colorView;
            RenderSystem.outputDepthTextureOverride = depthView;
            RenderSystem.setShaderFog(clear().slice());
            client.gameRenderer.getDiffuseLighting().setShaderLights(DiffuseLighting.Type.LEVEL);
            RenderLayer live = mirror == null ? null : mirror.layer(0);
            part(HeldPhone.large(), place, wear, open, lit, live == null, true);
            if (live != null) part(live, place, wear, open, lit, true, false);
        } finally {
            RenderSystem.outputColorTextureOverride = colorBefore;
            RenderSystem.outputDepthTextureOverride = depthBefore;
            stack.popMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.setShaderFog(fogBefore);
            if (lightsBefore != null) RenderSystem.setShaderLights(lightsBefore);
        }
    }

    private void part(RenderLayer layer, Matrix4f place, Wear wear, float open, boolean lit, boolean screen, boolean rest) {
        BufferBuilder corners = new BufferBuilder(memory, layer.getDrawMode(), layer.getVertexFormat());
        HeldPhone.draw(place, corners, LightmapTextureManager.MAX_LIGHT_COORDINATE, wear, open, lit, true, screen, rest);
        layer.draw(corners.end());
    }

    /** No fog at all. */
    private GpuBuffer clear() {
        if (fog != null) return fog;
        fog = RenderSystem.getDevice().createBuffer(() -> "oPhone model fog", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, FogRenderer.FOG_UBO_SIZE);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            float far = Float.MAX_VALUE;
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(fog.slice(),
                Std140Builder.onStack(stack, FogRenderer.FOG_UBO_SIZE).putVec4(0, 0, 0, 0).putFloat(far).putFloat(far).putFloat(far).putFloat(far).putFloat(far).putFloat(far).get());
        }
        return fog;
    }

    private void prepare(int width, int height) {
        if (color != null && (color.getWidth(0) != width || color.getHeight(0) != height)) close();
        if (color != null) return;
        var device = RenderSystem.getDevice();
        color = device.createTexture("oPhone model", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST, TextureFormat.RGBA8, width, height, 1, 1);
        depth = device.createTexture("oPhone model depth", GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST, TextureFormat.DEPTH32, width, height, 1, 1);
        colorView = device.createTextureView(color);
        depthView = device.createTextureView(depth);
    }

    void close() {
        if (color == null) return;
        colorView.close();
        depthView.close();
        color.close();
        depth.close();
        color = depth = null;
        colorView = depthView = null;
    }
}
